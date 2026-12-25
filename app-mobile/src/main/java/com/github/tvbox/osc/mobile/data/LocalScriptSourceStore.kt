package com.github.tvbox.osc.mobile.data

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.github.tvbox.osc.mobile.ui.local.LocalConfig
import com.github.tvbox.osc.util.LocalConfigSources
import com.github.tvbox.osc.util.MD5
import com.orhanobut.hawk.Hawk
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** 自定义站源的本地脚本聚合存储。 */
object LocalScriptSourceStore {
    private const val STORAGE_KEY = "cmvideo_local_script_sources"
    private const val LEGACY_STORAGE_KEY = "koreplay_local_script_sources"
    private const val FOLDER_KEY = "cmvideo_imported_source_folders"
    private const val FOLDER_ALIAS_KEY = "cmvideo_folder_aliases"
    /** 已从列表删除的源文件路径：只清列表不删原文件，同步时不再自动加回来；重新导入才恢复。 */
    private const val EXCLUDED_KEY = "cmvideo_excluded_source_paths"
    private const val CUSTOM_CONFIG_NAME = "自定义站源"
    private val gson = Gson()

    data class Record(
        val id: String,
        val name: String,
        val key: String,
        val path: String,
        val type: String,
        val apiUrl: String? = null,
        val siteType: Int? = null,
        val ext: String? = null,
        val header: String? = null,
        val sourceId: String? = null,
        /** 来源：folder 文件夹 / single 单源 / managed 托管目录 / http 自定义站源 */
        val origin: String? = null,
        val folderPath: String? = null,
    )

    data class SyncResult(
        val readable: Boolean,
        val added: Int = 0,
        val removed: Int = 0,
        val total: Int = 0,
    ) {
        val changed: Boolean get() = added > 0 || removed > 0
    }

    fun aggregateApi(): String = LocalConfigSources.SCRIPT_CATALOG_URL

    /** 每个文件夹、每个单源各自一条接口，不再混进同一个聚合接口。 */
    fun folderApi(folder: File): String =
        "clan://localhost/" + LocalConfigSources.SCRIPT_DIRECTORY + "/folder-" + digest(canonicalPathOf(folder)).take(12) + ".json"

    fun singleApi(record: Record): String =
        "clan://localhost/" + LocalConfigSources.SCRIPT_DIRECTORY + "/single-" + record.id + ".json"

    fun isCatalog(url: String): Boolean {
        val u = url.trim()
        return u == aggregateApi() || u == LocalConfigSources.LEGACY_SCRIPT_CATALOG_URL ||
            u.startsWith("clan://localhost/" + LocalConfigSources.SCRIPT_DIRECTORY + "/folder-") ||
            u.startsWith("clan://localhost/" + LocalConfigSources.SCRIPT_DIRECTORY + "/single-")
    }

    /** 自定义站源聚合只装托管目录脚本和 HTTP 站源。 */
    fun customRecords(): List<Record> = records().filter { it.origin == "managed" || it.origin == "http" }

    /**
     * 聚合接口线显示名：加过文件夹接口就显示所选文件夹名（原样，不改名），
     * 多个文件夹按导入顺序并列；没有文件夹源时才是「自定义站源」。
     * 根因修复：以前这里写死「自定义站源」，文件夹加上去也只显示这个名字。
     */
    fun configName(): String = CUSTOM_CONFIG_NAME

    /** 已导入且确有源记录在里面的文件夹名（原样）；空文件夹/已删文件夹不占名。 */
    fun folderNames(): List<String> {
        val folders = importedFolders()
        if (folders.isEmpty()) return emptyList()
        val paths = records().mapNotNull { it.path.takeIf { p -> p.isNotBlank() } }
            .map { canonicalPathOf(File(it)) }
        return folders.filter { folder ->
            val root = canonicalPathOf(folder).trimEnd(File.separatorChar)
            paths.any { it.startsWith(root + File.separatorChar) }
        }.map { folderDisplayName(it) }
    }

    fun managedDirectory(): File = File(Environment.getExternalStorageDirectory(), LocalConfigSources.SCRIPT_DIRECTORY)

    fun records(): List<Record> {
        var raw = Hawk.get(STORAGE_KEY, "[]") ?: "[]"
        if (raw.isBlank() || raw.trim() == "[]") {
            val legacy = Hawk.get(LEGACY_STORAGE_KEY, "") ?: ""
            if (legacy.isNotBlank() && legacy.trim() != "[]") {
                raw = legacy.replace("/CMVideo/peekpro_sources/", "/CMVideo/cmvideo_sources/")
                    .replace("/Koreplay/peekpro_sources/", "/CMVideo/cmvideo_sources/")
                Hawk.put(STORAGE_KEY, raw)
            }
        }
        if (Hawk.contains(LEGACY_STORAGE_KEY)) Hawk.delete(LEGACY_STORAGE_KEY)
        val list = runCatching {
            gson.fromJson(raw, Array<Record>::class.java)?.toList().orEmpty()
        }.getOrDefault(emptyList())
        // 老记录没有 origin，按路径推断来源，文件夹/单源才能分开显示
        val folders = importedFolders().map { canonicalPathOf(it).trimEnd(File.separatorChar) }
        val managedRoot = canonicalPathOf(managedDirectory()).trimEnd(File.separatorChar)
        return list.map { record ->
            val inFolder = record.path.takeIf { it.isNotBlank() }?.let { canonicalPathOf(File(it)) }
                ?.let { path -> importedFolders().firstOrNull { path.startsWith(canonicalPathOf(it).trimEnd(File.separatorChar) + File.separatorChar) } }
            if (inFolder != null && record.origin != "folder") {
                record.copy(origin = "folder", folderPath = inFolder.absolutePath)
            } else if (record.origin != null) record else {
                val path = record.path.takeIf { it.isNotBlank() }?.let { canonicalPathOf(File(it)) }
                when {
                    path == null -> record.copy(origin = "http")
                    folders.any { path.startsWith(it + File.separatorChar) } -> record.copy(
                        origin = "folder",
                        folderPath = importedFolders().firstOrNull {
                            path.startsWith(canonicalPathOf(it).trimEnd(File.separatorChar) + File.separatorChar)
                        }?.absolutePath,
                    )
                    path.startsWith(managedRoot + File.separatorChar) -> record.copy(origin = "managed")
                    else -> record.copy(origin = "single")
                }
            }
        }
    }

    fun folderDisplayName(folder: File): String =
        folderAliases()[folder.absolutePath]?.takeIf { it.isNotBlank() }
            ?: folder.name.ifBlank { folder.absolutePath }

    private fun folderAliases(): Map<String, String> =
        (Hawk.get(FOLDER_ALIAS_KEY, "") ?: "").split('\n').mapNotNull { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank()) parts[0] to parts[1] else null
        }.toMap()

    /** 文件夹改名只改显示名，不动磁盘文件夹。名字为空恢复文件夹原名。 */
    @Synchronized
    fun renameFolder(folder: File, name: String) {
        val aliases = folderAliases().toMutableMap()
        if (name.isBlank()) aliases.remove(folder.absolutePath) else aliases[folder.absolutePath] = name.trim()
        Hawk.put(FOLDER_ALIAS_KEY, aliases.entries.joinToString("\n") { it.key + "\t" + it.value })
    }

    fun folderRecords(folder: File): List<Record> {
        val root = canonicalPathOf(folder).trimEnd(File.separatorChar)
        return records().filter {
            it.origin == "folder" && (it.folderPath == folder.absolutePath ||
                (it.path.isNotBlank() && canonicalPathOf(File(it.path)).startsWith(root + File.separatorChar)))
        }
    }

    /** 单源类：只显示用户一个个添加的单源，文件夹/托管/HTTP 不混进来。 */
    fun singleRecords(): List<Record> = records().filter { it.origin == "single" }

    /**
     * 删除一个文件夹接口：只删登记和它扫出的源记录，原文件夹和原文件不动。
     * 返回剩余源总数。
     */
    @Synchronized
    fun removeFolder(folder: File, deleteFiles: Boolean = false): Int {
        val root = canonicalPathOf(folder).trimEnd(File.separatorChar)
        if (deleteFiles) {
            records().filter {
                it.origin == "folder" && (it.folderPath == folder.absolutePath ||
                    (it.path.isNotBlank() && canonicalPathOf(File(it.path)).startsWith(root + File.separatorChar)))
            }.forEach { if (it.path.isNotBlank()) runCatching { File(it.path).delete() } }
        }
        val remainingFolders = importedFolders().filter { it.absolutePath != folder.absolutePath }
        Hawk.put(FOLDER_KEY, remainingFolders.joinToString("\n") { it.absolutePath })
        renameFolder(folder, "")
        // 删整个文件夹接口后重新导入应全部回来，清掉该文件夹下的删除记录
        clearExclusions { it.startsWith(root + File.separatorChar) }
        val kept = records().filterNot {
            it.origin == "folder" && (it.folderPath == folder.absolutePath ||
                (it.path.isNotBlank() && canonicalPathOf(File(it.path)).startsWith(root + File.separatorChar)))
        }
        if (kept.isEmpty()) {
            Hawk.put(STORAGE_KEY, "[]"); Hawk.delete(LEGACY_STORAGE_KEY)
            rebuildAggregate(emptyList())
        } else {
            saveRecords(kept)
            rebuildAggregate(kept)
        }
        return kept.size
    }

    /** 删除一条源记录，只删记录，永不删原文件。返回剩余源总数，-1=没找到。 */
    @Synchronized
    fun deleteRecordOnly(id: String, deleteFile: Boolean = false): Int {
        val current = records()
        val target = current.firstOrNull { it.id == id } ?: return -1
        if (target.path.isNotBlank()) {
            if (deleteFile) {
                runCatching { File(target.path).delete() }
                clearExclusions { it == canonicalPathOf(File(target.path)) }
            } else excludePath(target.path)
        }
        val kept = current.filterNot { it.id == id }
        if (kept.isEmpty()) {
            Hawk.put(STORAGE_KEY, "[]"); Hawk.delete(LEGACY_STORAGE_KEY)
            rebuildAggregate(emptyList())
        } else {
            saveRecords(kept)
            rebuildAggregate(kept)
        }
        return kept.size
    }

    /**
     * 扫描 /storage/emulated/0/CMVideo/cmvideo_sources/ 目录，双向同步本地 .py/.js 文件：
     * - 目录里新增的 .py/.js 自动登记进自定义站源并重建 sources.json；
     * - 目录里已删除的 .py/.js 自动从记录和 sources.json 中移除；
     * - HTTP/T4 自定义站源和现有脚本的自定义名称/ext/header 原样保留；
     * - 目录不可读（如缺少存储权限）时不做任何破坏性变更。
     */
    @Synchronized
    fun syncDirectory(directory: File = managedDirectory()): SyncResult {
        val current = records()
        val diskFiles = listReadableScripts(directory)
            ?: return SyncResult(readable = false, total = current.size)
        val managedRoot = canonicalPathOf(directory)
        val excluded = excludedPaths()
        val byCanonical = LinkedHashMap<String, File>(diskFiles.size)
        for (file in diskFiles) {
            val canonical = canonicalPathOf(file)
            if (canonical !in excluded) byCanonical[canonical] = file
        }

        val kept = mutableListOf<Record>()
        val matched = mutableSetOf<String>()
        var removed = 0
        for (record in current) {
            if (record.path.isBlank()) {
                kept += record
                continue
            }
            val file = File(record.path)
            val canonical = canonicalPathOf(file)
            val diskFile = byCanonical[canonical]
            when {
                diskFile != null -> {
                    matched += canonical
                    val ext = extension(diskFile.name) ?: record.type
                    val normalized = if (record.path != diskFile.absolutePath || record.type != ext) {
                        record.copy(path = diskFile.absolutePath, type = ext)
                    } else record
                    kept += normalized
                }
                isInside(canonical, managedRoot) -> removed++
                file.isFile -> kept += record
                else -> removed++
            }
        }

        var added = 0
        for ((canonical, file) in byCanonical) {
            if (canonical in matched) continue
            val ext = extension(file.name) ?: continue
            kept += newRecord(file, ext, digest(canonical), kept, origin = "managed")
            added++
        }

        val catalog = File(directory, LocalConfigSources.SCRIPT_CATALOG_NAME)
        val needRebuild = added > 0 || removed > 0 || (kept.isNotEmpty() && !catalog.isFile)
        if (needRebuild) {
            val persisted = runCatching {
                if (kept.isEmpty()) {
                    Hawk.put(STORAGE_KEY, "[]"); Hawk.delete(LEGACY_STORAGE_KEY)
                    catalog.delete()
                } else {
                    rebuildAggregate(kept, directory)
                    saveRecords(kept)
                }
            }.isSuccess
            if (!persisted) {
                return SyncResult(readable = false, total = current.size)
            }
        }
        return SyncResult(readable = true, added = added, removed = removed, total = kept.size)
    }

    /** 文件夹导入：选文件夹导全部 py/js，直接读原文件夹不复制，刷新时一起扫。 */
    @Synchronized
    fun importFolder(directory: File): Int {
        if (!directory.isDirectory) return 0
        val folders = importedFolders().map { it.absolutePath }.toMutableList()
        if (directory.absolutePath !in folders) folders += directory.absolutePath
        Hawk.put(FOLDER_KEY, folders.joinToString("\n"))
        val root = canonicalPathOf(directory).trimEnd(File.separatorChar)
        clearExclusions { it.startsWith(root + File.separatorChar) }
        return syncFolder(directory).added
    }

    /**
     * 单源导入：登记单个 py/js 原文件路径，直接读原文件不复制。
     * 返回 1=新增，0=已在列表里，-1=文件不可用（不存在或不是 py/js）。
     */
    @Synchronized
    fun importSingleFile(file: File): Int {
        val ext = extension(file.name) ?: return -1
        if (!file.isFile) return -1
        clearExclusions { it == canonicalPathOf(file) }
        val current = records().toMutableList()
        val canonical = canonicalPathOf(file)
        val existing = current.indexOfFirst { it.path.isNotBlank() && canonicalPathOf(File(it.path)) == canonical }
        if (existing >= 0) {
            if (current[existing].origin != "single") {
                current[existing] = current[existing].copy(origin = "single", folderPath = null)
                saveRecords(current)
                rebuildAggregate(current)
            }
            return 0
        }
        current += newRecord(file, ext, digest(canonical), current, origin = "single")
        saveRecords(current)
        rebuildAggregate(current)
        return 1
    }

    fun importedFolders(): List<File> =
        (Hawk.get(FOLDER_KEY, "") ?: "").split('\n').filter { it.isNotBlank() }.map { File(it) }

    @Synchronized
    fun syncImportedFolders(): SyncResult {
        var added = 0; var removed = 0; var total = records().size; var readable = true
        for (folder in importedFolders()) {
            val result = syncFolder(folder)
            added += result.added; removed += result.removed; total = result.total
            if (!result.readable) readable = false
        }
        return SyncResult(readable = readable, added = added, removed = removed, total = total)
    }

    private fun syncFolder(directory: File): SyncResult {
        val files = directory.walkTopDown().maxDepth(3)
            .filter { it.isFile && !it.name.startsWith(".") && extension(it.name) != null }
            .sortedBy { it.absolutePath.lowercase() }.toList()
        if (files.isEmpty() && !directory.canRead()) return SyncResult(readable = false, total = records().size)
        val current = records().toMutableList()
        val known = current.map { canonicalPathOf(File(it.path)) }.toSet()
        var added = 0
        var reclassified = 0
        for (i in current.indices) {
            val r = current[i]
            if (r.path.isNotBlank() && canonicalPathOf(File(r.path)).startsWith(canonicalPathOf(directory).trimEnd(File.separatorChar) + File.separatorChar) && r.origin != "folder") {
                current[i] = r.copy(origin = "folder", folderPath = directory.absolutePath); reclassified++
            }
        }
        val excluded = excludedPaths()
        for (file in files) {
            if (canonicalPathOf(file) in known || canonicalPathOf(file) in excluded) continue
            val ext = extension(file.name) ?: continue
            current += newRecord(file, ext, digest(canonicalPathOf(file)), current, origin = "folder", folderPath = directory.absolutePath)
            added++
        }
        if (added > 0 || reclassified > 0) {
            rebuildAggregate(current)
            saveRecords(current)
        }
        return SyncResult(readable = true, added = added, total = current.size)
    }

    fun importUris(context: Context, uris: List<Uri>): Int = importSources(uris) { uri ->
        val name = displayName(context, uri) ?: return@importSources null
        val identity = if (uri.scheme == "file") uri.path?.let { File(it).canonicalPath } else uri.toString()
        ScriptInput(name, identity ?: return@importSources null) { context.contentResolver.openInputStream(uri) }
    }

    fun importFiles(files: List<File>): Int = importSources(files) { file ->
        if (file.isFile) ScriptInput(file.name, file.canonicalPath) { file.inputStream() } else null
    }

    private data class ScriptInput(val name: String, val identity: String, val open: () -> InputStream?)

    @Synchronized
    private fun <T> importSources(sources: List<T>, describe: (T) -> ScriptInput?): Int {
        val directory = managedDirectory().apply { mkdirs() }
        syncDirectory(directory)
        val merged = records().toMutableList()
        var imported = 0
        for (source in sources) {
            val input = runCatching { describe(source) }.getOrNull() ?: continue
            val ext = extension(input.name) ?: continue
            val sourceId = digest(input.identity)
            val known = merged.firstOrNull { it.sourceId == sourceId }
            val record = runCatching {
                val temp = File.createTempFile(".import-", ".tmp", directory)
                try {
                    val stream = input.open() ?: return@runCatching null
                    stream.use { temp.outputStream().use(it::copyTo) }
                    // Legacy records have no source ID. Never overwrite a different script just because its name matches.
                    val old = known ?: merged.firstOrNull {
                        val file = File(it.path)
                        it.sourceId == null && file.name.equals(input.name, ignoreCase = true) && file.isFile &&
                            file.length() == temp.length() && MD5.getFileMd5(file).let { it.isNotEmpty() && it == MD5.getFileMd5(temp) }
                    }
                    val target = File(directory, old?.let { File(it.path).name } ?: uniqueFileName(directory, input.name))
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    old?.copy(sourceId = sourceId) ?: newRecord(target, ext, sourceId, merged, origin = "managed")
                } finally { temp.delete() }
            }.getOrNull() ?: continue
            if (record.path.isNotBlank()) clearExclusions { it == canonicalPathOf(File(record.path)) }
            val index = merged.indexOfFirst { it.id == record.id }
            if (index >= 0) merged[index] = record else merged.add(record)
            imported++
        }
        if (imported > 0) {
            saveRecords(merged)
            rebuildAggregate(merged, directory)
        }
        return imported
    }

    @Synchronized
    fun addHttpSource(
        name: String,
        key: String,
        apiUrl: String,
        siteType: Int,
        ext: String? = null,
        header: String? = null,
    ): Boolean {
        val cleanUrl = apiUrl.trim()
        if (name.isBlank() || key.isBlank() || cleanUrl.isBlank()) return false
        val merged = records().toMutableList()
        val record = Record(
            id = digest("http|$cleanUrl|$key").take(16),
            name = name.trim(),
            key = key.trim(),
            path = "",
            type = "t4",
            apiUrl = cleanUrl,
            siteType = siteType,
            ext = ext?.trim()?.takeIf { it.isNotBlank() },
            header = header?.trim()?.takeIf { it.isNotBlank() },
            origin = "http",
        )
        val index = merged.indexOfFirst { it.id == record.id || it.key == record.key || it.apiUrl == cleanUrl }
        if (index >= 0) merged[index] = record else merged += record
        saveRecords(merged)
        rebuildAggregate(merged)
        return true
    }

    @Synchronized
    fun updateRecord(record: Record): Boolean {
        val cleanName = record.name.trim()
        val cleanKey = record.key.trim()
        val cleanUrl = record.apiUrl?.trim().orEmpty()
        if (cleanName.isBlank() || cleanKey.isBlank()) return false
        if (record.path.isBlank() && cleanUrl.isBlank()) return false
        val merged = records().toMutableList()
        val index = merged.indexOfFirst { it.id == record.id }
        if (index < 0) return false
        if (merged.withIndex().any { it.index != index && it.value.key == cleanKey }) return false
        merged[index] = record.copy(
            name = cleanName,
            key = cleanKey,
            apiUrl = cleanUrl.takeIf { it.isNotBlank() },
            ext = record.ext?.trim()?.takeIf { it.isNotBlank() },
            header = record.header?.trim()?.takeIf { it.isNotBlank() },
        )
        saveRecords(merged)
        rebuildAggregate(merged)
        return true
    }

    @Synchronized
    fun deleteRecord(id: String, directory: File = managedDirectory()): Boolean {
        val current = records()
        val target = current.firstOrNull { it.id == id } ?: return false
        // 只清除列表记录，永不删除原文件；记下路径免得同步自动加回来
        if (target.path.isNotBlank()) excludePath(target.path)
        val merged = current.filterNot { it.id == id }
        if (merged.isEmpty()) {
            Hawk.put(STORAGE_KEY, "[]"); Hawk.delete(LEGACY_STORAGE_KEY)
            rebuildAggregate(emptyList(), directory)
        } else {
            saveRecords(merged)
            rebuildAggregate(merged, directory)
        }
        return true
    }

    @Synchronized
    fun deleteRecordByKey(key: String, directory: File = managedDirectory()): Boolean {
        val target = records().firstOrNull { it.key == key } ?: return false
        return deleteRecord(target.id, directory)
    }

    /** 按 key 删源：只清列表记录，不删原文件。 */
    @Synchronized
    fun deleteRecordByKeyOnly(key: String, deleteFile: Boolean = false): Boolean {
        val target = records().firstOrNull { it.key == key } ?: return false
        return deleteRecordOnly(target.id, deleteFile) >= 0
    }

    /** 删除「自定义站源」接口：只清托管/HTTP 记录，不动文件夹和单源，不删原文件。返回剩余源总数。 */
    @Synchronized
    fun deleteCustomRecordsOnly(deleteFiles: Boolean = false): Int {
        val current = records()
        current.filter { (it.origin == "managed" || it.origin == "http") && it.path.isNotBlank() }
            .forEach {
                if (deleteFiles) {
                    runCatching { File(it.path).delete() }
                    clearExclusions { p -> p == canonicalPathOf(File(it.path)) }
                } else excludePath(it.path)
            }
        val kept = current.filterNot { it.origin == "managed" || it.origin == "http" }
        if (kept.isEmpty()) {
            Hawk.put(STORAGE_KEY, "[]"); Hawk.delete(LEGACY_STORAGE_KEY)
            rebuildAggregate(emptyList())
        } else {
            saveRecords(kept)
            rebuildAggregate(kept)
        }
        return kept.size
    }

    /** 修改源名字：renameFile=false 只改列表显示名；true 连同源文件一起改名并同步记录路径。 */
    @Synchronized
    fun renameRecordByKey(key: String, name: String, renameFile: Boolean = false): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        val merged = records().toMutableList()
        val index = merged.indexOfFirst { it.key == key }
        if (index < 0) return false
        val record = merged[index]
        if (renameFile && record.path.isNotBlank()) {
            val oldFile = File(record.path)
            if (oldFile.isFile) {
                val base = clean.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim().trim('.')
                if (base.isBlank()) return false
                val ext = oldFile.extension
                val newFile = File(oldFile.parentFile, if (ext.isBlank()) base else "$base.$ext")
                if (canonicalPathOf(newFile) != canonicalPathOf(oldFile)) {
                    if (newFile.exists()) return false
                    val moved = runCatching {
                        Files.move(oldFile.toPath(), newFile.toPath())
                        true
                    }.getOrDefault(false)
                    if (!moved) return false
                    clearExclusions { it == canonicalPathOf(oldFile) || it == canonicalPathOf(newFile) }
                    merged[index] = record.copy(
                        name = clean,
                        path = newFile.absolutePath,
                        type = extension(newFile.name) ?: record.type,
                        sourceId = digest(canonicalPathOf(newFile)),
                    )
                    saveRecords(merged)
                    rebuildAggregate(merged)
                    return true
                }
            }
        }
        merged[index] = record.copy(name = clean)
        saveRecords(merged)
        rebuildAggregate(merged)
        return true
    }

    private fun excludedPaths(): Set<String> =
        (Hawk.get(EXCLUDED_KEY, "") ?: "").split('\n').filter { it.isNotBlank() }.toSet()

    private fun excludePath(path: String) {
        val paths = excludedPaths().toMutableSet()
        paths += canonicalPathOf(File(path))
        Hawk.put(EXCLUDED_KEY, paths.joinToString("\n"))
    }

    private fun clearExclusions(match: (String) -> Boolean) {
        val paths = excludedPaths()
        val kept = paths.filterNot(match)
        if (kept.size != paths.size) Hawk.put(EXCLUDED_KEY, kept.joinToString("\n"))
    }

    fun recordByKey(key: String): Record? = records().firstOrNull { it.key == key }

    fun isLocalScriptByKey(key: String): Boolean = recordByKey(key)?.path?.isNotBlank() == true

    @Synchronized
    fun reorderRecordsByKeys(orderedKeys: List<String>, directory: File = managedDirectory()): Boolean {
        val current = records()
        val reordered = reorderByKeys(current, orderedKeys)
        if (reordered.map { it.id } == current.map { it.id }) return false
        saveRecords(reordered)
        rebuildAggregate(reordered, directory)
        return true
    }

    @Synchronized
    fun pinRecordByKey(key: String, directory: File = managedDirectory()): Boolean {
        val current = records()
        val pinned = pinByKey(current, key)
        if (pinned.map { it.id } == current.map { it.id }) return false
        saveRecords(pinned)
        rebuildAggregate(pinned, directory)
        return true
    }

    @Synchronized
    fun moveRecord(fromIndex: Int, toIndex: Int, directory: File = managedDirectory()): Boolean {
        val current = records()
        val moved = moveRecordAt(current, fromIndex, toIndex)
        if (moved.map { it.id } == current.map { it.id }) return false
        saveRecords(moved)
        rebuildAggregate(moved, directory)
        return true
    }

    internal fun reorderByKeys(current: List<Record>, orderedKeys: List<String>): List<Record> {
        if (current.size <= 1 || orderedKeys.isEmpty()) return current
        val byKey = current.associateBy { it.key }
        val reordered = ArrayList<Record>(current.size)
        val seen = HashSet<String>(current.size)
        for (key in orderedKeys) {
            val record = byKey[key] ?: continue
            if (seen.add(record.key)) reordered += record
        }
        for (record in current) {
            if (seen.add(record.key)) reordered += record
        }
        return reordered
    }

    internal fun pinByKey(current: List<Record>, key: String): List<Record> {
        val index = current.indexOfFirst { it.key == key }
        if (index <= 0) return current
        val result = ArrayList<Record>(current.size)
        result += current[index]
        current.forEachIndexed { i, record -> if (i != index) result += record }
        return result
    }

    internal fun moveRecordAt(current: List<Record>, fromIndex: Int, toIndex: Int): List<Record> {
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return current
        val result = current.toMutableList()
        val moved = result.removeAt(fromIndex)
        result.add(toIndex, moved)
        return result
    }

    @Synchronized
    fun deleteAll(): Boolean {
        val changed = records().isNotEmpty() || managedDirectory().exists()
        Hawk.put(STORAGE_KEY, "[]"); Hawk.delete(LEGACY_STORAGE_KEY)
        // 文件夹登记一并清掉，否则下次同步又把已清除的文件夹源加回来
        Hawk.put(FOLDER_KEY, "")
        Hawk.put(FOLDER_ALIAS_KEY, "")
        Hawk.put(EXCLUDED_KEY, "")
        managedDirectory().deleteRecursively()
        return changed
    }

    fun isAggregate(url: String): Boolean = isCatalog(url)

    private fun newRecord(
        file: File,
        extension: String,
        sourceId: String,
        existing: List<Record>,
        origin: String? = null,
        folderPath: String? = null,
    ): Record {
        val path = file.absolutePath
        val baseId = digest(path).take(16)
        val type = extension.lowercase()
        val prefix = if (type == "py") "py_" else "js_"
        val baseKey = prefix + digest(path).take(12)
        val usedIds = existing.mapTo(HashSet()) { it.id }
        val usedKeys = existing.mapTo(HashSet()) { it.key }
        var id = baseId
        var idSuffix = 2
        while (id in usedIds) {
            id = "${baseId}_$idSuffix"
            idSuffix++
        }
        var key = baseKey
        var keySuffix = 2
        while (key in usedKeys) {
            key = "${baseKey}_$keySuffix"
            keySuffix++
        }
        return Record(
            id = id,
            name = file.nameWithoutExtension,
            key = key,
            path = path,
            type = type,
            sourceId = sourceId,
            origin = origin,
            folderPath = folderPath,
        )
    }

    private fun rebuildAggregate(items: List<Record>, directory: File = managedDirectory()) {
        directory.mkdirs()
        val desired = mutableMapOf<String, List<Record>>()
        val custom = items.filter { it.origin == "managed" || it.origin == "http" }
        if (custom.isNotEmpty()) desired[LocalConfigSources.SCRIPT_CATALOG_NAME] = custom
        for (folder in importedFolders()) {
            val root = canonicalPathOf(folder).trimEnd(File.separatorChar)
            val recs = items.filter { it.origin == "folder" && (it.folderPath == folder.absolutePath ||
                (it.path.isNotBlank() && canonicalPathOf(File(it.path)).startsWith(root + File.separatorChar))) }
            if (recs.isNotEmpty()) desired["folder-" + digest(canonicalPathOf(folder)).take(12) + ".json"] = recs
        }
        for (record in items.filter { it.origin == "single" }) {
            desired["single-" + record.id + ".json"] = listOf(record)
        }
        for ((name, recs) in desired) writeCatalog(File(directory, name), recs)
        // 清掉已不存在的分组目录文件，避免旧聚合残留
        directory.listFiles()?.forEach { file ->
            if ((file.name.startsWith("folder-") || file.name.startsWith("single-") ||
                file.name == LocalConfigSources.SCRIPT_CATALOG_NAME) && file.name !in desired) file.delete()
        }
    }

    private fun writeCatalog(output: File, items: List<Record>) {
        val sites = JsonArray()
        items.forEach { item ->
            val site = JsonObject()
            site.addProperty("key", item.key)
            site.addProperty("name", item.name)
            site.addProperty("type", item.siteType ?: 3)
            site.addProperty("api", item.apiUrl ?: (LocalConfig.toApi(File(item.path)) ?: item.path))
            addFlexibleProperty(site, "ext", item.ext)
            addFlexibleProperty(site, "header", item.header)
            site.addProperty("searchable", 1)
            site.addProperty("quickSearch", 1)
            site.addProperty("changeable", 1)
            sites.add(site)
        }
        val root = JsonObject().apply { add("sites", sites) }
        output.parentFile?.mkdirs()
        output.writeText(gson.toJson(root), Charsets.UTF_8)
    }

    private fun listReadableScripts(directory: File): List<File>? {
        val externalRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val underExternal = externalRoot != null && isInside(canonicalPathOf(directory), canonicalPathOf(externalRoot))
        if (underExternal && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            // Android 11+ 未授予所有文件访问权限时，listFiles() 会隐藏其他应用放入的文件，必须视为不可读
            return null
        }
        if (directory.isDirectory) {
            val listed = directory.listFiles() ?: return null
            return listed
                .filter { it.isFile && !it.name.startsWith(".") && extension(it.name) != null }
                .sortedBy { it.name.lowercase() }
        }
        if (directory.exists()) return null
        val storageReadable = if (underExternal) {
            Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED &&
                (directory.parentFile?.listFiles() != null || externalRoot.listFiles() != null)
        } else {
            directory.parentFile?.listFiles() != null
        }
        return if (storageReadable) emptyList() else null
    }

    private fun canonicalPathOf(file: File): String = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }

    private fun isInside(childCanonical: String, parentCanonical: String): Boolean {
        val normalizedParent = parentCanonical.trimEnd(File.separatorChar)
        return childCanonical.startsWith(normalizedParent + File.separatorChar)
    }

    private fun addFlexibleProperty(target: JsonObject, name: String, raw: String?) {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return
        val json = runCatching { JsonParser.parseString(value) }.getOrNull()
        if (json != null && !json.isJsonNull) target.add(name, json) else target.addProperty(name, value)
    }

    private fun saveRecords(items: List<Record>) {
        Hawk.put(STORAGE_KEY, gson.toJson(items))
        Hawk.delete(LEGACY_STORAGE_KEY)
    }

    private fun extension(name: String): String? = when {
        name.endsWith(".py", ignoreCase = true) -> "py"
        name.endsWith(".js", ignoreCase = true) -> "js"
        else -> null
    }

    private fun uniqueFileName(directory: File, original: String): String {
        val clean = original.substringAfterLast('/').substringAfterLast('\\').ifBlank { "source.js" }
        val base = clean.substringBeforeLast('.', clean)
        val suffix = clean.substringAfterLast('.', "js")
        var candidate = clean
        var index = 2
        while (File(directory, candidate).exists()) {
            candidate = "$base-$index.$suffix"
            index++
        }
        return candidate
    }

    private fun displayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.path?.substringAfterLast('/')
        val cursor: Cursor? = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        }.getOrNull()
        cursor?.use { if (it.moveToFirst()) return it.getString(0) }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun digest(value: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(value.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
