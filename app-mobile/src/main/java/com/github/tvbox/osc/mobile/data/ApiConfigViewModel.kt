package com.github.tvbox.osc.mobile.data

import android.app.Activity
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.mobile.data.live.LiveConfigStore
import com.github.tvbox.osc.mobile.node.NodeJsApiStore
import com.github.tvbox.osc.mobile.node.NodeJsSpiderService
import com.github.tvbox.osc.mobile.ui.local.LocalConfig
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

sealed interface ApiStatus {
    data object Idle : ApiStatus
    data class Loading(val step: String = "正在切换接口...") : ApiStatus
    data class Ok(val message: String) : ApiStatus
    data class Fail(val message: String) : ApiStatus
}

/** 一条已保存的接口，存储格式同 core：名字 + 制表符 + 地址 */
data class ApiLine(val name: String, val url: String, val raw: String, val kind: String = "online") {
    val isNode: Boolean get() = NodeJsApiStore.isNodeUrl(url)
}

/** 接口配置列表；node 接口与普通接口共用一份列表 */
class ApiConfigViewModel : ViewModel() {
    // Shared across page/view-model recreation. A late stop/rollback must never
    // tear down a service started by a subsequent selection.
    companion object { private val activationMutex = Mutex() }

    private val _lines = MutableStateFlow<List<ApiLine>>(emptyList())
    val lines: StateFlow<List<ApiLine>> = _lines.asStateFlow()

    private val _activeUrl = MutableStateFlow("")
    val activeUrl: StateFlow<String> = _activeUrl.asStateFlow()

    private val _status = MutableStateFlow<ApiStatus>(ApiStatus.Idle)
    val status: StateFlow<ApiStatus> = _status.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _activeUrl.value = Hawk.get(HawkConfig.API_URL, "")
        _lines.value = readLines().map {
            val url = HistoryHelper.getApiLineUrl(it)
            ApiLine(HistoryHelper.getApiLineName(it), url, it, kindOf(url))
        }
    }

    /** 接口分类：online 在线 / local 本地包 / single 单源。旁路存，不改 core 的名字+地址格式。 */
    fun kindOf(url: String): String {
        kindTags()[url]?.let { return it }
        return if (url.startsWith("clan://") || url.startsWith("file://")) "local" else "online"
    }

    private fun kindTags(): Map<String, String> =
        (Hawk.get("cmvideo_api_kinds", "") ?: "").split('\n').mapNotNull { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank()) parts[0] to parts[1] else null
        }.toMap()

    private fun setKindTag(url: String, kind: String?) {
        val tags = kindTags().toMutableMap()
        if (kind == null) tags.remove(url) else tags[url] = kind
        Hawk.put("cmvideo_api_kinds", tags.entries.joinToString("\n") { it.key + "\t" + it.value })
    }

    /** 名字没写自动补：本地文件用文件名，在线用域名。 */
    fun autoName(name: String, url: String): String {
        if (name.isNotBlank()) return name.trim()
        val clean = url.trim()
        val local = com.github.tvbox.osc.mobile.ui.local.LocalConfig.fromApi(clean)
        if (local != null) return local.nameWithoutExtension.ifBlank { "本地接口" }
        val host = runCatching { java.net.URI(clean).host }.getOrNull()
        if (!host.isNullOrBlank()) return host
        return clean.substringAfterLast('/').substringBefore('?').ifBlank { "接口" }
    }

    /** 批量导入本地 py/js，并生成聚合的“自定义站源”接口。 */
    fun importLocalScripts(
        activity: Activity,
        uris: List<Uri>,
        onDone: (Int) -> Unit = {},
    ) {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                LocalScriptSourceStore.importUris(activity.applicationContext, uris)
            }
            if (count <= 0) {
                onDone(0)
                return@launch
            }
            ensureCustomSourceLine()
            activate(activity, LocalScriptSourceStore.aggregateApi()) {
                onDone(count)
            }
        }
    }

    /**
     * 文件夹接口：登记所选文件夹（直接读原文件夹不复制），同步后切到聚合线，
     * 线名显示所选文件夹名。onDone(本次新增源数, 聚合源总数)。
     */
    fun importFolderInterface(
        activity: Activity,
        folder: java.io.File,
        onDone: (added: Int, total: Int) -> Unit = { _, _ -> },
    ) {
        viewModelScope.launch {
            val (added, total) = withContext(Dispatchers.IO) {
                val added = LocalScriptSourceStore.importFolder(folder)
                LocalScriptSourceStore.syncDirectory()
                added to LocalScriptSourceStore.records().size
            }
            if (total <= 0) {
                onDone(added, 0)
                return@launch
            }
            ensureCustomSourceLine()
            activate(activity, LocalScriptSourceStore.folderApi(folder)) {
                onDone(added, total)
            }
        }
    }

    /** 单源接口：登记单个 py/js 原文件（直接读原文件），切到聚合线。onDone 同 store 返回码。 */
    fun importSingleScriptFile(
        activity: Activity,
        file: java.io.File,
        onDone: (Int) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { LocalScriptSourceStore.importSingleFile(file) }
            if (result < 0) {
                onDone(result)
                return@launch
            }
            ensureCustomSourceLine()
            val rec = LocalScriptSourceStore.records().firstOrNull {
                it.path.isNotBlank() && java.io.File(it.path).canonicalPath == file.canonicalPath
            }
            activate(activity, rec?.let { LocalScriptSourceStore.singleApi(it) } ?: LocalScriptSourceStore.aggregateApi()) {
                onDone(result)
            }
        }
    }

    /** 清除聚合自定义站源及其接口记录。 */
    fun removeCustomSources(activity: Activity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val wasActive = LocalScriptSourceStore.isCatalog(_activeUrl.value)
            withContext(Dispatchers.IO) { LocalScriptSourceStore.deleteAll() }
            val remaining = readLines().filter {
                !LocalScriptSourceStore.isCatalog(HistoryHelper.getApiLineUrl(it))
            }
            Hawk.put(HawkConfig.API_LINE_LIST, ArrayList(remaining))
            refresh()
            if (wasActive) {
                val next = remaining.firstOrNull()?.let { HistoryHelper.getApiLineUrl(it) }
                if (next.isNullOrBlank()) {
                    Hawk.put(HawkConfig.API_URL, "")
                    ApiConfig.get().clearNodeSites()
                    onDone()
                } else {
                    activate(activity, next, onDone)
                }
            } else {
                onDone()
            }
        }
    }

    fun activateAggregate(activity: Activity, onDone: () -> Unit = {}) {
        ensureCustomSourceLine(preservePosition = true)
        activate(activity, LocalScriptSourceStore.aggregateApi(), onDone)
    }

    fun activateFolder(activity: Activity, folder: java.io.File, onDone: () -> Unit = {}) {
        ensureCustomSourceLine(preservePosition = true)
        activate(activity, LocalScriptSourceStore.folderApi(folder), onDone)
    }

    fun activateSingle(activity: Activity, record: LocalScriptSourceStore.Record, onDone: () -> Unit = {}) {
        ensureCustomSourceLine(preservePosition = true)
        activate(activity, LocalScriptSourceStore.singleApi(record), onDone)
    }

    /** 删除一个文件夹接口，只删登记和源记录，不动原文件夹。 */
    fun removeFolderInterface(activity: Activity, folder: java.io.File, deleteFiles: Boolean = false, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val remaining = withContext(Dispatchers.IO) { LocalScriptSourceStore.removeFolder(folder, deleteFiles) }
            afterAggregateShrink(activity, remaining, onDone)
        }
    }

    /** 删除一条单源，只删记录，不动原文件。 */
    fun deleteSingleRecord(activity: Activity, id: String, deleteFile: Boolean = false, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val remaining = withContext(Dispatchers.IO) { LocalScriptSourceStore.deleteRecordOnly(id, deleteFile) }
            if (remaining < 0) {
                onDone(false)
                return@launch
            }
            afterAggregateShrink(activity, remaining) { onDone(true) }
        }
    }

    fun renameFolderInterface(folder: java.io.File, name: String) {
        LocalScriptSourceStore.renameFolder(folder, name)
        if (LocalScriptSourceStore.records().isNotEmpty()) ensureCustomSourceLine(preservePosition = true)
        refresh()
    }

    /** 分组源变少后：当前接口还在就刷新，没了就切到下一条。 */
    private fun afterAggregateShrink(activity: Activity, remaining: Int, onDone: () -> Unit) {
        ensureCustomSourceLine(preservePosition = true)
        val active = _activeUrl.value
        val stillThere = readLines().any { HistoryHelper.getApiLineUrl(it) == active }
        if (stillThere) {
            if (LocalScriptSourceStore.isCatalog(active)) activate(activity, active, onDone) else { refresh(); onDone() }
            return
        }
        val next = readLines().firstOrNull()?.let { HistoryHelper.getApiLineUrl(it) }
        if (next.isNullOrBlank()) {
            Hawk.put(HawkConfig.API_URL, "")
            ApiConfig.get().clearNodeSites()
            refresh()
            onDone()
        } else {
            activate(activity, next, onDone)
        }
    }

    fun addCustomHttpSource(
        activity: Activity,
        name: String,
        key: String,
        apiUrl: String,
        siteType: Int = 4,
        ext: String? = null,
        header: String? = null,
        onDone: (Boolean) -> Unit = {},
    ) {
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                LocalScriptSourceStore.addHttpSource(name, key, apiUrl, siteType, ext, header)
            }
            if (!added) {
                onDone(false)
                return@launch
            }
            ensureCustomSourceLine()
            activate(activity, LocalScriptSourceStore.aggregateApi()) {
                onDone(true)
            }
        }
    }

    fun updateCustomSource(
        activity: Activity,
        record: LocalScriptSourceStore.Record,
        onDone: (Boolean) -> Unit = {},
    ) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                LocalScriptSourceStore.updateRecord(record)
            }
            if (!updated) {
                onDone(false)
                return@launch
            }
            ensureCustomSourceLine()
            activate(activity, LocalScriptSourceStore.aggregateApi()) {
                onDone(true)
            }
        }
    }

    fun deleteCustomSource(
        activity: Activity,
        id: String,
        deleteFile: Boolean = false,
        onDone: (Boolean) -> Unit = {},
    ) {
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) { LocalScriptSourceStore.deleteRecordOnly(id, deleteFile) >= 0 }
            if (!deleted) {
                onDone(false)
                return@launch
            }
            afterAggregateShrink(activity, LocalScriptSourceStore.records().size) { onDone(true) }
        }
    }

    fun reorderCustomSources(
        orderedKeys: List<String>,
        onDone: (Boolean) -> Unit = {},
    ) {
        viewModelScope.launch {
            val changed = withContext(Dispatchers.IO) {
                LocalScriptSourceStore.reorderRecordsByKeys(orderedKeys)
            }
            if (changed && LocalScriptSourceStore.isCatalog(_activeUrl.value)) {
                ApiConfig.get().reorderSources(orderedKeys)
            }
            onDone(changed)
        }
    }

    /** 扫描本地目录并同步；每个文件夹/单源各自一条接口线。 */
    fun syncLocalScriptSources(
        activity: Activity,
        activateIfAvailable: Boolean = false,
        reloadIfActive: Boolean = true,
        onDone: (LocalScriptSourceStore.SyncResult) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { LocalScriptSourceStore.syncDirectory().also { LocalScriptSourceStore.syncImportedFolders() } }
            if (!result.readable) {
                onDone(result)
                return@launch
            }
            val wasActive = LocalScriptSourceStore.isCatalog(_activeUrl.value)
            ensureCustomSourceLine(preservePosition = true)
            val active = _activeUrl.value
            val stillThere = readLines().any { HistoryHelper.getApiLineUrl(it) == active }
            when {
                wasActive && !stillThere -> {
                    val next = readLines().firstOrNull()?.let { HistoryHelper.getApiLineUrl(it) }
                    if (next.isNullOrBlank()) {
                        Hawk.put(HawkConfig.API_URL, "")
                        ApiConfig.get().clearNodeSites()
                        refresh()
                        onDone(result)
                    } else activate(activity, next) { onDone(result) }
                }
                wasActive && (reloadIfActive || result.changed) -> activate(activity, active) { onDone(result) }
                activateIfAvailable && active.isBlank() && readLines().isNotEmpty() ->
                    activate(activity, HistoryHelper.getApiLineUrl(readLines().first())) { onDone(result) }
                else -> onDone(result)
            }
        }
    }

    /** 接口线与分组目录对齐：文件夹一条、单源一条、自定义站源一条，互不混合。 */
    private fun ensureCustomSourceLine(preservePosition: Boolean = false) {
        val desired = mutableListOf<String>()
        for (folder in LocalScriptSourceStore.importedFolders()) {
            if (LocalScriptSourceStore.folderRecords(folder).isNotEmpty()) {
                desired += HistoryHelper.buildApiLine(
                    LocalScriptSourceStore.folderDisplayName(folder),
                    LocalScriptSourceStore.folderApi(folder),
                )
            }
        }
        for (record in LocalScriptSourceStore.singleRecords()) {
            desired += HistoryHelper.buildApiLine(record.name, LocalScriptSourceStore.singleApi(record))
        }
        if (LocalScriptSourceStore.customRecords().isNotEmpty()) {
            desired += HistoryHelper.buildApiLine(
                LocalScriptSourceStore.configName(), LocalScriptSourceStore.aggregateApi(),
            )
        }
        writeLines { list ->
            if (!preservePosition) {
                list.removeAll { LocalScriptSourceStore.isCatalog(HistoryHelper.getApiLineUrl(it)) }
                list.addAll(0, desired)
                return@writeLines
            }
            // 保留用户长按拖好的顺序（含与在线接口交错的位置）：已有的目录线原地更新名字，
            // 没了的删掉，新出现的插到第一条目录线处（一条都没有就放最前）。
            val desiredByUrl = desired.associateBy { HistoryHelper.getApiLineUrl(it) }
            val keptUrls = mutableSetOf<String>()
            val merged = mutableListOf<String>()
            for (raw in list) {
                val url = HistoryHelper.getApiLineUrl(raw)
                if (!LocalScriptSourceStore.isCatalog(url)) {
                    merged += raw
                } else {
                    val updated = desiredByUrl[url]
                    if (updated != null && keptUrls.add(url)) merged += updated
                }
            }
            val fresh = desired.filter { HistoryHelper.getApiLineUrl(it) !in keptUrls }
            if (fresh.isNotEmpty()) {
                val at = merged.indexOfFirst {
                    LocalScriptSourceStore.isCatalog(HistoryHelper.getApiLineUrl(it))
                }.let { if (it >= 0) it else 0 }
                merged.addAll(at, fresh)
            }
            list.clear()
            list.addAll(merged)
        }
    }

    /** original 为空是新增，否则是编辑那条 */
    fun save(
        original: ApiLine?,
        name: String,
        url: String,
        activity: Activity,
        kind: String? = null,
        onDone: () -> Unit,
    ) {
        val finalName = autoName(name, url)
        val wasActive = original != null && original.url == _activeUrl.value
        if (original != null && original.url != url && original.isNode && NodeJsApiStore.isNodeUrl(url)) {
            NodeJsApiStore.setCacheDurationMinutes(url, NodeJsApiStore.cacheDurationMinutes(original.url))
        }
        writeLines { list ->
            val line = HistoryHelper.buildApiLine(finalName, url)
            if (original == null) {
                list.removeAll { HistoryHelper.getApiLineUrl(it) == url }
                list.add(0, line)
            } else {
                val index = list.indexOfFirst { it == original.raw }
                if (index >= 0) list[index] = line else list.add(0, line)
            }
        }
        // 重新添加/编辑接口 = 重新导入：清掉源校验记下的排除，删空的接口能恢复
        Hawk.put(SourceValidator.excludedKey(url), "")
        if (kind != null) setKindTag(url, kind)
        else if (original != null && original.url != url) setKindTag(url, kindOf(original.url))
        if (original != null && original.url != url) setKindTag(original.url, null)
        refresh()
        if (original == null || wasActive) activate(activity, url, onDone) else onDone()
    }

    /** 切换到某条已保存的接口；force 用于失败后原地重试 */
    fun apply(line: ApiLine, activity: Activity, force: Boolean = false, onDone: () -> Unit) {
        if (LocalScriptSourceStore.isCatalog(line.url)) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    LocalScriptSourceStore.syncDirectory()
                    LocalScriptSourceStore.syncImportedFolders()
                }
                ensureCustomSourceLine(preservePosition = true)
                if (readLines().any { HistoryHelper.getApiLineUrl(it) == line.url }) {
                    activate(activity, line.url, onDone)
                } else {
                    val next = readLines().firstOrNull()?.let { HistoryHelper.getApiLineUrl(it) }
                    if (next.isNullOrBlank()) {
                        Hawk.put(HawkConfig.API_URL, "")
                        ApiConfig.get().clearNodeSites()
                        refresh()
                        onDone()
                    } else activate(activity, next, onDone)
                }
            }
            return
        }
        if (line.url == _activeUrl.value && !force) {
            // 当前源被源校验删掉后首页源为空/指向已删源时，点当前接口必须真重载，
            // 不能当“已是当前”直接跳过（xu 反馈点接口没反应）。
            val homeKey = ApiConfig.get().homeSourceBean?.key.orEmpty()
            val broken = ApiConfig.get().sourceBeanList.isEmpty() ||
                ApiConfig.get().getSource(homeKey) == null
            if (broken) {
                activate(activity, line.url, onDone)
            } else if (line.isNode &&
                NodeJsSpiderService.state.value.phase != com.github.tvbox.osc.mobile.node.NodePhase.Ready
            ) {
                activate(activity, line.url, onDone)
            }
            else onDone()
            return
        }
        activate(activity, line.url, onDone)
    }

    /**
     * 源校验一键删源后收尾：接口线与剩余源对齐。
     * 当前接口还在且有源 -> 重载它（首页源已自动切到剩余第一个）；
     * 当前接口被删空/线没了 -> 切到下一条接口；一条不剩 -> 清空当前接口，
     * 首页走空态可重新导入。点击接口始终有反应，不留指向已删源的死状态。
     */
    fun afterValidateDelete(activity: Activity, apiUrl: String, onDone: () -> Unit = {}) {
        ensureCustomSourceLine(preservePosition = true)
        refresh()
        val active = _activeUrl.value
        if (active.isBlank()) { onDone(); return }
        val urls = readLines().map { HistoryHelper.getApiLineUrl(it) }
        val activeGone = active !in urls
        val activeEmptied = apiUrl == active && ApiConfig.get().sourceBeanList.isEmpty()
        when {
            activeGone || activeEmptied -> {
                val next = urls.firstOrNull { it != active }
                if (next.isNullOrBlank()) {
                    Hawk.put(HawkConfig.API_URL, "")
                    Hawk.put(HawkConfig.HOME_API, "")
                    NodeJsApiStore.clearActive()
                    ApiConfig.get().clearAllSources()
                    refresh()
                    _status.value = ApiStatus.Ok("这个接口的源已删空，点添加可重新导入")
                    onDone()
                } else {
                    activate(activity, next, onDone)
                }
            }
            apiUrl == active -> activate(activity, active, onDone)
            else -> onDone()
        }
    }

    /** 源改名后让单源接口线名字跟着变。 */
    fun refreshCatalogLines() {
        ensureCustomSourceLine(preservePosition = true)
        refresh()
    }

    /**
     * 从切换接口列表删除一条接口：只清除列表记录，永不删除原文件。
     * 文件夹/单源/自定义站源删的是登记记录（同步不会再加回来），
     * 在线/本地包删的是接口线本身。删的是当前接口就切到下一条。
     */
    fun deleteLine(line: ApiLine, activity: Activity, deleteFile: Boolean = false, onDone: () -> Unit = {}) {
        val url = line.url
        when {
            url.contains("/folder-") -> {
                val folder = LocalScriptSourceStore.importedFolders()
                    .firstOrNull { LocalScriptSourceStore.folderApi(it) == url }
                if (folder != null) removeFolderInterface(activity, folder, deleteFile, onDone)
                else remove(line, activity, deleteFile, onDone)
            }
            url.contains("/single-") -> {
                val id = url.substringAfterLast("/single-").removeSuffix(".json")
                deleteSingleRecord(activity, id, deleteFile) { ok ->
                    if (!ok) remove(line, activity, deleteFile, onDone) else onDone()
                }
            }
            LocalScriptSourceStore.isCatalog(url) -> {
                // 自定义站源聚合：只清托管/HTTP 记录，文件夹和单源不动
                val wasActive = url == _activeUrl.value
                viewModelScope.launch {
                    withContext(Dispatchers.IO) { LocalScriptSourceStore.deleteCustomRecordsOnly(deleteFile) }
                    ensureCustomSourceLine(preservePosition = true)
                    if (!wasActive) {
                        refresh(); onDone(); return@launch
                    }
                    val next = readLines().firstOrNull()?.let { HistoryHelper.getApiLineUrl(it) }
                    if (next.isNullOrBlank()) {
                        Hawk.put(HawkConfig.API_URL, "")
                        ApiConfig.get().clearNodeSites()
                        refresh(); onDone()
                    } else activate(activity, next, onDone)
                }
            }
            else -> remove(line, activity, deleteFile, onDone)
        }
    }

    fun remove(line: ApiLine, activity: Activity, deleteFile: Boolean = false, onDone: () -> Unit) {
        if (deleteFile && !LocalScriptSourceStore.isCatalog(line.url)) {
            runCatching { LocalConfig.fromApi(line.url)?.takeIf { it.isFile }?.delete() }
        }
        setKindTag(line.url, null)
        val remaining = mutableListOf<String>()
        writeLines { list ->
            list.remove(line.raw)
            remaining += list
        }
        if (line.url == _activeUrl.value) {
            val next = remaining.firstOrNull()
            if (next == null) {
                Hawk.put(HawkConfig.API_URL, "")
                NodeJsApiStore.clearActive()
                ApiConfig.get().clearNodeSites()
                viewModelScope.launch {
                    activationMutex.withLock {
                        deactivateNode()
                        refresh()
                        onDone()
                    }
                }
                return
            }
            activate(activity, HistoryHelper.getApiLineUrl(next), onDone)
            return
        }
        if (line.isNode) {
            // 删掉的是非当前 node 接口：只清它的运行缓存，不动当前服务
            viewModelScope.launch {
                runCatching { NodeJsSpiderService.clearCache(activity, line.url) }
            }
        }
        refresh()
        onDone()
    }

    /** 长按拖动排序：按新顺序落盘，列表里没提到的线保持原相对顺序跟在后面。 */
    fun reorderLines(orderedRaws: List<String>) {
        writeLines { list ->
            val remaining = list.toMutableList()
            val reordered = mutableListOf<String>()
            for (raw in orderedRaws) {
                if (remaining.remove(raw)) reordered += raw
            }
            reordered += remaining
            list.clear()
            list.addAll(reordered)
        }
    }

    /** 拖拽排序，结果立即落盘 */
    fun move(from: Int, to: Int) {
        val list = _lines.value
        if (from !in list.indices || to !in list.indices || from == to) return
        writeLines { raw ->
            val moved = raw.removeAt(from)
            raw.add(to, moved)
        }
    }

    fun clearStatus() {
        _status.value = ApiStatus.Idle
    }

    private fun readLines(): MutableList<String> =
        Hawk.get(HawkConfig.API_LINE_LIST, ArrayList<String>())
            .filter { it.isNotBlank() }
            .toMutableList()

    private fun writeLines(block: (MutableList<String>) -> Unit) {
        val list = readLines()
        block(list)
        Hawk.put(HawkConfig.API_LINE_LIST, ArrayList(list))
        refresh()
    }

    private fun activate(activity: Activity, target: String, onDone: () -> Unit) {
        viewModelScope.launch {
          withContext(NonCancellable) { activationMutex.withLock {
            val previous = Hawk.get(HawkConfig.API_URL, "").orEmpty().trim()
            rememberHome(previous)
            restoreHome(target)
            val isNode = NodeJsApiStore.isNodeUrl(target)
            _status.value = ApiStatus.Loading(if (isNode) "正在准备 Node 服务..." else "正在切换接口...")
            Hawk.put(HawkConfig.API_URL, target)
            HistoryHelper.setApiHistory(target)
            refresh()

            val result = if (isNode) activateNodeJs(activity, target) else activateTraditional(activity)
            if (result.first) {
                _status.value = ApiStatus.Ok(result.second.trim())
                onDone()
            } else {
                _status.value = ApiStatus.Loading("正在恢复上一个接口...")
                restorePrevious(activity, previous, target)
                _status.value = ApiStatus.Fail(result.second)
            }
          } }
        }
    }

    /** 返回 (成功, 失败原因) */
    private suspend fun activateNodeJs(activity: Activity, target: String): Pair<Boolean, String> {
        return try {
            NodeJsApiStore.setActive(target)
            val count = NodeJsSpiderService.fetchAndMergeSites(activity)
            NodeJsApiStore.preferredSource()?.let { ApiConfig.get().setSourceBean(it) }
            true to ""
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            android.util.Log.w("ApiConfigVM", "node activate failed", error)
            false to (error.message ?: "Node 服务启动失败")
        }
    }

    private suspend fun activateTraditional(activity: Activity): Pair<Boolean, String> {
        ApiConfig.get().clearNodeSites()
        NodeJsApiStore.clearActive()
        deactivateNode()
        val ok = suspendCancellableCoroutine { cont ->
            ApiConfig.get().loadConfig(true, object : ApiConfig.LoadConfigCallback {
                override fun success() {
                    if (cont.isActive) cont.resume(true)
                }

                override fun error(msg: String) {
                    if (cont.isActive) cont.resume(false)
                }

                override fun notice(msg: String) = Unit
            }, activity)
        }
        if (!ok) return false to "加载失败，检查地址或网络"
        // 纯直播接口（无点播源但有 lives）不算删空
        if (ApiConfig.get().sourceBeanList.isEmpty() &&
            (ApiConfig.get().configLives?.size() ?: 0) == 0) {
            return false to "这个接口没有源了（可能源校验删空了）。重新添加这个接口可以恢复，或换其他接口"
        }
        val spider = ApiConfig.get().spider.orEmpty()
        var jarWarning = ""
        if (spider.isNotEmpty()) {
            val jarReady = suspendCancellableCoroutine { cont ->
                ApiConfig.get().loadJar(true, spider, object : ApiConfig.LoadConfigCallback {
                    override fun success() { if (cont.isActive) cont.resume(true) }
                    override fun error(msg: String) { if (cont.isActive) cont.resume(false) }
                    override fun notice(msg: String) { jarWarning = msg }
                })
            }
            if (!jarReady) return false to "站源 Jar 加载失败"
        }
        // 接口自带 lives 时自动登记成直播源
        LiveConfigStore.syncFromApiConfig()
        return true to jarWarning
    }

    private suspend fun deactivateNode() = withContext(Dispatchers.IO) {
        // Switching to a traditional source only releases the active binding.
        // Keep already-started Node workers alive so returning to them is instant.
        NodeJsSpiderService.deactivateActive()
    }

    fun clearNodeCache(line: ApiLine, activity: Activity, onFailed: (String) -> Unit, onCleared: () -> Unit) {
        if (!line.isNode) return
        viewModelScope.launch {
            activationMutex.withLock {
                try {
                    NodeJsSpiderService.clearCache(activity, line.url, resetProfile = true)
                    onCleared()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    onFailed("清空缓存失败：${error.message.orEmpty()}")
                }
            }
        }
    }

    private fun rememberHome(url: String) {
        if (url.isNotEmpty()) Hawk.put("api_home_${NodeJsApiStore.md5(url)}", Hawk.get(HawkConfig.HOME_API, ""))
    }

    private fun restoreHome(url: String) {
        Hawk.put(HawkConfig.HOME_API, Hawk.get("api_home_${NodeJsApiStore.md5(url)}", ""))
    }

    /**
     * 切换失败：把当前接口恢复成上一个，并尽量把上一个 node 的缓存站点铺回去，
     * 首页不会因为一次失败切到空列表。
     */
    private suspend fun restorePrevious(activity: Activity, previous: String, failed: String) {
        if (previous.isEmpty() || previous == failed) return
        // 编辑当前接口时旧 URL 已被替换掉，回滚会指向列表里不存在的条目
        val stillListed = readLines().any { HistoryHelper.getApiLineUrl(it) == previous }
        if (!stillListed) return
        Hawk.put(HawkConfig.API_URL, previous)
        restoreHome(previous)
        refresh()
        if (NodeJsApiStore.isNodeUrl(previous)) {
            NodeJsApiStore.setActive(previous)
            runCatching { NodeJsSpiderService.applyCachedSites(activity) }
            runCatching { NodeJsSpiderService.fetchAndMergeSites(activity) }
        } else {
            NodeJsApiStore.clearActive()
            activateTraditional(activity)
        }
    }
}
