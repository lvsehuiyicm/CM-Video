package com.github.tvbox.osc.mobile.ui.settings

import com.github.tvbox.osc.mobile.ui.adaptive.adaptivePage
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Api
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Refresh
import kotlinx.coroutines.launch
import com.github.tvbox.osc.mobile.data.ApiConfigViewModel
import com.github.tvbox.osc.mobile.data.ApiLine
import com.github.tvbox.osc.mobile.data.ApiStatus
import kotlin.math.roundToInt
import com.github.tvbox.osc.mobile.node.NodeJsApiStore
import com.github.tvbox.osc.mobile.data.LocalScriptSourceStore
import com.github.tvbox.osc.mobile.ui.component.ChoiceOptionsDialog
import com.github.tvbox.osc.mobile.ui.component.rememberReorderableLazyListState
import com.github.tvbox.osc.mobile.ui.component.reorderDragHandle
import com.github.tvbox.osc.mobile.ui.local.LocalConfig
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField

/** 接口配置页，对应 T4ApiConfigPage */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ApiConfigScreen(
    onBack: () -> Unit,
    onApplied: () -> Unit,
    vm: ApiConfigViewModel = viewModel(),
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val activity = context as Activity
    val clipboard = LocalClipboardManager.current
    var cacheSettings by remember { mutableStateOf<ApiLine?>(null) }
    var clearingCache by remember { mutableStateOf<ApiLine?>(null) }
    val lines by vm.lines.collectAsStateWithLifecycle()
    val activeUrl by vm.activeUrl.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()

    var editing by remember { mutableStateOf<ApiLine?>(null) }
    var showEdit by remember { mutableStateOf(false) }
    var editKind by remember { mutableStateOf<ApiEditKind?>(null) }
    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var selectedKind by remember { mutableStateOf(ApiKindTab.ONLINE) }
    var localRevision by remember { mutableIntStateOf(0) }
    var renamingFolder by remember { mutableStateOf<java.io.File?>(null) }
    var renamingRecord by remember { mutableStateOf<LocalScriptSourceStore.Record?>(null) }
    var deletingFolder by remember { mutableStateOf<java.io.File?>(null) }
    var deletingRecord by remember { mutableStateOf<LocalScriptSourceStore.Record?>(null) }
    var showValidatePicker by remember { mutableStateOf(false) }
    var validatingApi by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deletingFolderFiles by remember { mutableStateOf<java.io.File?>(null) }
    var deletingRecordFile by remember { mutableStateOf<LocalScriptSourceStore.Record?>(null) }
    var renameText by remember { mutableStateOf("") }

    fun openAdd(kind: ApiEditKind) {
        editing = null
        editKind = kind
        showEdit = true
    }
    var deleting by remember { mutableStateOf<ApiLine?>(null) }
    var failMessage by remember { mutableStateOf<String?>(null) }
    var failedUrl by remember { mutableStateOf<String?>(null) }
    val nodeState by com.github.tvbox.osc.mobile.node.NodeJsSpiderService.state
        .collectAsStateWithLifecycle()

    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragDelta by remember { mutableFloatStateOf(0f) }
    var cardHeight by remember { mutableIntStateOf(0) }
    var showCustomSourceDialog by remember { mutableStateOf(false) }
    var showCustomSourcesDialog by remember { mutableStateOf(false) }
    var showScriptStoragePermission by remember { mutableStateOf(false) }
    var pendingScriptSyncCallback by remember { mutableStateOf<((LocalScriptSourceStore.SyncResult) -> Unit)?>(null) }

    fun syncLocalScripts(
        activateIfAvailable: Boolean = true,
        reloadIfActive: Boolean = true,
        showFeedback: Boolean = true,
        onDone: (LocalScriptSourceStore.SyncResult) -> Unit = {},
    ) {
        val wasAggregateActive = LocalScriptSourceStore.isCatalog(vm.activeUrl.value)
        vm.syncLocalScriptSources(
            activity = activity,
            activateIfAvailable = activateIfAvailable,
            reloadIfActive = reloadIfActive,
        ) { result ->
            if (!result.readable && showFeedback) {
                pendingScriptSyncCallback = onDone
                showScriptStoragePermission = true
                return@syncLocalScriptSources
            }
            val isAggregateActive = LocalScriptSourceStore.isCatalog(vm.activeUrl.value)
            val switchedOrReloaded = (reloadIfActive && isAggregateActive) ||
                (result.changed && (isAggregateActive || wasAggregateActive)) ||
                (wasAggregateActive != isAggregateActive)
            if (switchedOrReloaded) {
                onApplied()
            }
            localRevision++
            if (showFeedback) {
                Toast.makeText(context, formatScriptSyncMessage(result), Toast.LENGTH_SHORT).show()
            }
            onDone(result)
        }
    }

    fun afterStoragePermission() {
        showScriptStoragePermission = false
        val callback = pendingScriptSyncCallback.also { pendingScriptSyncCallback = null }
        val action = pendingPermissionAction.also { pendingPermissionAction = null }
        if (LocalConfig.hasStoragePermission(context)) {
            if (action != null) action() else syncLocalScripts(onDone = callback ?: {})
        } else {
            Toast.makeText(context, "未开启文件访问权限，无法直接读取原文件", Toast.LENGTH_SHORT).show()
        }
    }
    val storageSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { afterStoragePermission() }
    val storagePermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { afterStoragePermission() }

    fun guideStoragePermission(retry: () -> Unit) {
        pendingPermissionAction = retry
        showScriptStoragePermission = true
    }

    /** 点添加先给文件访问权限，给完直接进选择器，只选一次。 */
    fun requireStorage(action: () -> Unit) {
        if (LocalConfig.hasStoragePermission(context)) action()
        else guideStoragePermission(action)
    }

    val pickSingleSourceHolder = remember {
        arrayOfNulls<(android.net.Uri) -> Unit>(1)
    }
    // 单源接口：选单个 py/js/json 文件，直接读原文件不复制。
    // py/js 登记进自定义站源聚合；json 是单个配置文件，登记成一条本地接口线。
    fun processSingleSource(uri: android.net.Uri) {
        run {
            LocalConfig.takePersistable(context, uri)
            val file = LocalConfig.fromContentUri(context, uri)?.let { java.io.File(it) }
            when {
                file != null && !file.canRead() && !LocalConfig.hasStoragePermission(context) ->
                    guideStoragePermission {
                        // 已选好文件，授权后直接读选好的，不重选
                        pickSingleSourceHolder[0]?.invoke(uri)
                    }
                file == null -> Toast.makeText(
                    context, "读不到这个文件的真实路径，请从手机存储里选择原文件", Toast.LENGTH_SHORT,
                ).show()
                file.extension.lowercase() in setOf("py", "js") ->
                    vm.importSingleScriptFile(activity, file) { result ->
                        if (result >= 0) {
                            localRevision++
                            onApplied()
                        }
                        Toast.makeText(
                            context,
                            when (result) {
                                1 -> "已添加单源「${file.nameWithoutExtension}」，直接读原文件"
                                0 -> "单源「${file.nameWithoutExtension}」已在列表里"
                                else -> "这个文件不可用，请选 py/js/json 文件"
                            },
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                file.extension.equals("json", ignoreCase = true) -> {
                    val api = LocalConfig.toApi(file)
                    if (api == null) {
                        Toast.makeText(context, "这个文件不在手机存储目录中，请从手机存储里选择", Toast.LENGTH_SHORT).show()
                    } else {
                        vm.save(null, "", api, activity, kind = "single") {
                            localRevision++
                            onApplied()
                            Toast.makeText(context, "已添加单源「${file.nameWithoutExtension}」，直接读原文件", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                else -> Toast.makeText(context, "单源只支持 py/js/json 文件", Toast.LENGTH_SHORT).show()
            }
        }
    }
    pickSingleSourceHolder[0] = ::processSingleSource
    val pickSingleSource = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result -> result.data?.data?.let { processSingleSource(it) } }
    var incognitoApis by remember {
        mutableStateOf((com.orhanobut.hawk.Hawk.get("cmvideo_incognito_apis", "") ?: "")
            .split("\n").filter { it.isNotBlank() }.toSet())
    }
    fun toggleIncognito(url: String) {
        incognitoApis = if (url in incognitoApis) incognitoApis - url else incognitoApis + url
        com.orhanobut.hawk.Hawk.put("cmvideo_incognito_apis", incognitoApis.joinToString("\n"))
        Toast.makeText(context, if (url in incognitoApis) "已闭眼：这个接口不记播放历史" else "已睁眼：这个接口记播放历史", Toast.LENGTH_SHORT).show()
    }
    val pickSourceFolderHolder = remember {
        arrayOfNulls<(android.net.Uri) -> Unit>(1)
    }
    fun processSourceFolder(uri: android.net.Uri) {
        run {
            LocalConfig.takePersistable(context, uri)
            val folder = LocalConfig.fromTreeUri(context, uri)
            if (folder != null && folder.listFiles() == null && !LocalConfig.hasStoragePermission(context)) {
                guideStoragePermission { pickSourceFolderHolder[0]?.invoke(uri) }
            } else if (folder != null) {
                vm.importFolderInterface(activity, folder) { added, total ->
                    localRevision++
                    if (total > 0) onApplied()
                    Toast.makeText(
                        context,
                        if (total > 0) {
                            "已添加文件夹「${folder.name}」，新增 $added 个 py/js 源，直接读原文件夹"
                        } else {
                            "文件夹「${folder.name}」里没有 py/js 源"
                        },
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } else {
                Toast.makeText(context, "读不到这个文件夹的真实路径，请从手机存储里选择原目录", Toast.LENGTH_SHORT).show()
            }
        }
    }
    pickSourceFolderHolder[0] = ::processSourceFolder
    val pickSourceFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result -> result.data?.data?.let { processSourceFolder(it) } }

    // 本地包：点添加直接选文件，选完就添加，不再弹确认框（以前弹窗+选择器弹两次）
    val pickLocalPackageHolder = remember { arrayOfNulls<(android.net.Uri) -> Unit>(1) }
    fun processLocalPackage(uri: android.net.Uri) {
        LocalConfig.takePersistable(context, uri)
        val file = LocalConfig.fromContentUri(context, uri)?.let { java.io.File(it) }
        when {
            file != null && !file.canRead() && !LocalConfig.hasStoragePermission(context) ->
                guideStoragePermission { pickLocalPackageHolder[0]?.invoke(uri) }
            file == null -> Toast.makeText(context, "读不到这个文件的真实路径，请从手机存储里选择原文件", Toast.LENGTH_SHORT).show()
            else -> {
                val api = LocalConfig.toApi(file)
                if (api == null) {
                    Toast.makeText(context, "这个文件不在手机存储目录中，请从手机存储里选择", Toast.LENGTH_SHORT).show()
                } else {
                    vm.save(null, "", api, activity, kind = "local") {
                        localRevision++
                        onApplied()
                        Toast.makeText(context, "已添加本地包「${file.nameWithoutExtension}」", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    pickLocalPackageHolder[0] = ::processLocalPackage
    val pickLocalPackage = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result -> result.data?.data?.let { processLocalPackage(it) } }

    LaunchedEffect(Unit) {
        vm.refresh()
        syncLocalScripts(activateIfAvailable = false, reloadIfActive = false, showFeedback = false)
    }

    LaunchedEffect(status) {
        val current = status
        if (current is ApiStatus.Fail) {
            failMessage = current.message
            vm.clearStatus()
        } else if (current is ApiStatus.Ok && current.message.isNotBlank()) {
            Toast.makeText(context, current.message, Toast.LENGTH_SHORT).show()
            vm.clearStatus()
        }
    }

    // 横屏/平板：让开挖孔，整页限宽居中
    Column(Modifier.fillMaxSize().adaptivePage()) {
        SettingsTopBar(title = "接口配置", onBack = onBack) {
            SettingsTopIcon(Icons.Rounded.Refresh, "刷新本地 py/js 站源") { syncLocalScripts() }
        }

        // 上面四个图标一个颜色，点哪个哪个变色，下边只显示那个类的全部接口
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
            ApiKindRow(selected = selectedKind, onSelect = { selectedKind = it })
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    selectedKind.label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showValidatePicker = true }) {
                    Text("源校验", fontSize = 13.sp)
                }
                if (selectedKind == ApiKindTab.ONLINE) {
                    TextButton(onClick = { showCustomSourceDialog = true }) {
                        Text("HTTP 单站", fontSize = 13.sp)
                    }
                }
                Button(onClick = {
                    when (selectedKind) {
                        ApiKindTab.ONLINE -> openAdd(ApiEditKind.ONLINE)
                        ApiKindTab.LOCAL -> requireStorage { pickLocalPackage.launch(LocalConfig.documentIntent(context)) }
                        ApiKindTab.FOLDER -> requireStorage { pickSourceFolder.launch(LocalConfig.treeIntent(context)) }
                        ApiKindTab.SINGLE -> requireStorage { pickSingleSource.launch(LocalConfig.documentIntent(context)) }
                    }
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("添加")
                }
            }
        }

        val folders = remember(localRevision, lines) { LocalScriptSourceStore.importedFolders() }
        val folderCounts = remember(localRevision, lines) {
            folders.associate { it.absolutePath to LocalScriptSourceStore.folderRecords(it).size }
        }
        val singleRecords = remember(localRevision, lines) { LocalScriptSourceStore.singleRecords() }
        val visibleLines = lines.filter { line ->
            !LocalScriptSourceStore.isCatalog(line.url) && when (selectedKind) {
                ApiKindTab.ONLINE -> line.kind == "online"
                ApiKindTab.LOCAL -> line.kind == "local"
                ApiKindTab.SINGLE -> line.kind == "single"
                ApiKindTab.FOLDER -> false
            }
        }
        val isEmpty = when (selectedKind) {
            ApiKindTab.FOLDER -> folders.isEmpty()
            ApiKindTab.SINGLE -> singleRecords.isEmpty() && visibleLines.isEmpty()
            else -> visibleLines.isEmpty()
        }
        if (isEmpty) {
            SettingsEmpty(
                icon = Icons.Outlined.Api,
                title = "暂无${selectedKind.label}",
                detail = when (selectedKind) {
                    ApiKindTab.ONLINE -> "点添加，填接口链接"
                    ApiKindTab.LOCAL -> "点添加，选本地配置文件，直接读原文件"
                    ApiKindTab.FOLDER -> "点添加，选文件夹，里边的 py/js 源直接读原文件夹"
                    ApiKindTab.SINGLE -> "点添加，选单个 py/js/json 文件，直接读原文件"
                },
                modifier = Modifier.padding(top = 24.dp),
            )
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            ) {
                SettingsIntro("点一下切换接口，眼睛闭上不记历史，编辑、刷新、删除、源文件删除在 ⋮ 菜单里。")
                Spacer(Modifier.height(12.dp))
                if (selectedKind == ApiKindTab.FOLDER) {
                    folders.forEach { folder ->
                        val count = folderCounts[folder.absolutePath] ?: 0
                        val folderUrl = LocalScriptSourceStore.folderApi(folder)
                        LocalInterfaceCard(
                            name = LocalScriptSourceStore.folderDisplayName(folder),
                            subtitle = "$count 个源 · ${folder.absolutePath}",
                            current = activeUrl == folderUrl,
                            folderIcon = true,
                            onSelect = {
                                vm.activateFolder(activity, folder) {
                                    onApplied()
                                    Toast.makeText(context, "已切换到文件夹接口", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onRename = {
                                renameText = LocalScriptSourceStore.folderDisplayName(folder)
                                renamingFolder = folder
                            },
                            onRefresh = { syncLocalScripts() },
                            onDelete = { deletingFolder = folder },
                            onDeleteFiles = { deletingFolderFiles = folder },
                            incognito = folderUrl in incognitoApis,
                            onToggleIncognito = { toggleIncognito(folderUrl) },
                        )
                    }
                }
                if (selectedKind == ApiKindTab.SINGLE) {
                    singleRecords.forEach { record ->
                        val singleUrl = LocalScriptSourceStore.singleApi(record)
                        LocalInterfaceCard(
                            name = record.name,
                            subtitle = record.path.ifBlank { com.github.tvbox.osc.mobile.ui.local.LocalConfig.display(record.apiUrl.orEmpty()) },
                            current = activeUrl == singleUrl,
                            folderIcon = false,
                            onSelect = {
                                vm.activateSingle(activity, record) {
                                    onApplied()
                                    Toast.makeText(context, "已切换到单源接口", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onRename = {
                                renameText = record.name
                                renamingRecord = record
                            },
                            onRefresh = { syncLocalScripts() },
                            onDelete = { deletingRecord = record },
                            onDeleteFiles = if (record.path.isNotBlank()) ({ deletingRecordFile = record }) else null,
                            incognito = singleUrl in incognitoApis,
                            onToggleIncognito = { toggleIncognito(singleUrl) },
                        )
                    }
                }
                visibleLines.forEachIndexed { visibleIndex, line ->
                    val index = lines.indexOf(line)
                    val current = line.url == activeUrl
                    ApiConfigCard(
                        line = line,
                        current = current,
                        onSelect = {
                            failedUrl = line.url
                            vm.apply(line, activity) {
                                onApplied()
                                Toast.makeText(context, "已切换到\"${line.name}\"", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onEdit = {
                            editing = line
                            editKind = null
                            showEdit = true
                        },
                        onRefreshScripts = {
                            failedUrl = line.url
                            vm.apply(line, activity, force = true) {
                                onApplied()
                                Toast.makeText(context, "已刷新\"${line.name}\"", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onCopy = {
                            clipboard.setText(AnnotatedString(com.github.tvbox.osc.mobile.ui.local.LocalConfig.display(line.url)))
                            Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
                        },
                        onDelete = { deleting = line },
                        onNodeCacheSettings = { cacheSettings = line },
                        incognito = line.url in incognitoApis,
                        onToggleIncognito = { toggleIncognito(line.url) },
                        modifier = Modifier
                            .zIndex(if (index == draggingIndex) 1f else 0f)
                            .graphicsLayer {
                                if (index == draggingIndex) translationY = dragDelta
                            }
                            .onSizeChanged { if (visibleIndex == 0) cardHeight = it.height },
                        dragHandle = {
                            Icon(
                                Icons.Rounded.DragIndicator,
                                contentDescription = "拖动排序",
                                tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .size(22.dp)
                                    .pointerInput(line.raw) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingIndex = index
                                                dragDelta = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragDelta += amount.y
                                            },
                                            onDragEnd = {
                                                val steps = if (cardHeight > 0) {
                                                    (dragDelta / cardHeight).roundToInt()
                                                } else {
                                                    0
                                                }
                                                val targetVisible = (visibleIndex + steps)
                                                    .coerceIn(0, visibleLines.lastIndex)
                                                val target = lines.indexOf(visibleLines[targetVisible])
                                                draggingIndex = -1
                                                dragDelta = 0f
                                                if (target >= 0) vm.move(index, target)
                                            },
                                            onDragCancel = {
                                                draggingIndex = -1
                                                dragDelta = 0f
                                            },
                                        )
                                    },
                            )
                        },
                    )
                }
            }
        }
    }

    if (showEdit) {
        ApiEditDialog(
            original = editing,
            kind = editKind,
            onDismiss = { showEdit = false },
            onConfirm = { name, url ->
                val target = editing
                showEdit = false
                failedUrl = url
                vm.save(
                    target, name, url, activity,
                    kind = when {
                        target != null -> null
                        editKind == ApiEditKind.LOCAL_PACKAGE -> "local"
                        editKind == ApiEditKind.ONLINE -> "online"
                        else -> null
                    },
                ) {
                    onApplied()
                    Toast.makeText(
                        context,
                        if (target == null) "已添加接口" else "已更新接口",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )
    }

    if (showCustomSourceDialog) {
        CustomHttpSourceDialog(
            onDismiss = { showCustomSourceDialog = false },
            onConfirm = { name, key, url, type, ext, header ->
                showCustomSourceDialog = false
                vm.addCustomHttpSource(activity, name, key, url, type, ext, header) { ok ->
                    if (ok) onApplied()
                    Toast.makeText(
                        context,
                        if (ok) "已添加自定义站源" else "自定义站源参数无效或已存在",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )
    }

    if (showCustomSourcesDialog) {
        CustomSourcesManagerDialog(
            onDismiss = { showCustomSourcesDialog = false },
            onRefresh = { showFeedback, done ->
                syncLocalScripts(
                    activateIfAvailable = showFeedback,
                    reloadIfActive = showFeedback,
                    showFeedback = showFeedback,
                    onDone = done,
                )
            },
            onUpdate = { record, done ->
                vm.updateCustomSource(activity, record) { ok ->
                    if (ok) onApplied()
                    done(ok)
                }
            },
            onDelete = { record, deleteFile, done ->
                vm.deleteCustomSource(activity, record.id, deleteFile) { ok ->
                    if (ok) onApplied()
                    done(ok)
                }
            },
            onReorder = { orderedKeys, done ->
                vm.reorderCustomSources(orderedKeys) { ok ->
                    if (ok && LocalScriptSourceStore.isCatalog(vm.activeUrl.value)) onApplied()
                    done(ok)
                }
            },
        )
    }

    if (showScriptStoragePermission) {
        BaseThemeOverlay {
            val dialogScheme = MaterialTheme.colorScheme
            AlertDialog(
                onDismissRequest = {
                    showScriptStoragePermission = false
                    pendingScriptSyncCallback = null
                    pendingPermissionAction = null
                },
                containerColor = dialogScheme.surface,
                title = { Text("需要文件访问权限", color = dialogScheme.onSurface) },
                text = {
                    Text(
                        "开启文件访问权限后，应用可直接读取你选的原文件夹/原文件，并扫描 ${LocalScriptSourceStore.managedDirectory().absolutePath} 中的 .py/.js 站源，不复制文件。",
                        color = dialogScheme.onSurfaceVariant,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            runCatching {
                                storageSettingsLauncher.launch(
                                    Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            }.recoverCatching {
                                storageSettingsLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                            }.onFailure {
                                showScriptStoragePermission = false
                                pendingScriptSyncCallback = null
                                pendingPermissionAction = null
                                Toast.makeText(context, "无法打开权限设置页，请在系统设置中开启文件访问权限", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            storagePermissionsLauncher.launch(
                                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                            )
                        }
                    }) { Text("去授权") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showScriptStoragePermission = false
                        pendingScriptSyncCallback = null
                        pendingPermissionAction = null
                    }) { Text("取消") }
                },
            )
        }
    }

    deleting?.let { line ->
        BaseThemeOverlay {
            ChoiceOptionsDialog(
                firstLabel = "只删列表接口",
                secondLabel = "连同源文件一起删",
                onFirst = {
                    deleting = null
                    vm.remove(line, activity, false) {
                        onApplied()
                        Toast.makeText(context, "已删除接口，原文件未动", Toast.LENGTH_SHORT).show()
                    }
                },
                onSecond = {
                    deleting = null
                    vm.remove(line, activity, true) {
                        onApplied()
                        Toast.makeText(context, "已删除接口和源文件", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { deleting = null },
            )
        }
    }

    renamingFolder?.let { folder ->
        BaseThemeOverlay {
            val dialogScheme = MaterialTheme.colorScheme
            AlertDialog(
                onDismissRequest = { renamingFolder = null },
                containerColor = dialogScheme.surface,
                title = { Text("编辑", color = dialogScheme.onSurface) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = renameText,
                            onValueChange = { renameText = it },
                            label = { Text("接口名字") },
                            placeholder = { Text("不写用文件夹名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(folder.absolutePath, fontSize = 12.sp, color = dialogScheme.onSurfaceVariant)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        vm.renameFolderInterface(folder, renameText)
                        renamingFolder = null
                        localRevision++
                        Toast.makeText(context, "已编辑", Toast.LENGTH_SHORT).show()
                    }) { Text("保存") }
                },
                dismissButton = {
                    TextButton(onClick = { renamingFolder = null }) { Text("取消") }
                },
            )
        }
    }

    renamingRecord?.let { record ->
        BaseThemeOverlay {
            val dialogScheme = MaterialTheme.colorScheme
            AlertDialog(
                onDismissRequest = { renamingRecord = null },
                containerColor = dialogScheme.surface,
                title = { Text("编辑", color = dialogScheme.onSurface) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = renameText,
                            onValueChange = { renameText = it },
                            label = { Text("接口名字") },
                            placeholder = { Text("不写用文件名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(record.path, fontSize = 12.sp, color = dialogScheme.onSurfaceVariant)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val fallback = java.io.File(record.path).nameWithoutExtension.ifBlank { record.name }
                        vm.updateCustomSource(
                            activity,
                            record.copy(name = renameText.trim().ifBlank { fallback }),
                        ) { ok ->
                            if (ok) {
                                localRevision++
                                onApplied()
                            }
                            Toast.makeText(context, if (ok) "已编辑" else "编辑失败", Toast.LENGTH_SHORT).show()
                        }
                        renamingRecord = null
                    }) { Text("保存") }
                },
                dismissButton = {
                    TextButton(onClick = { renamingRecord = null }) { Text("取消") }
                },
            )
        }
    }

    deletingFolder?.let { folder ->
        BaseThemeOverlay {
            ChoiceOptionsDialog(
                firstLabel = "只删列表接口",
                secondLabel = "连同源文件一起删",
                onFirst = {
                    deletingFolder = null
                    vm.removeFolderInterface(activity, folder, false) {
                        localRevision++
                        onApplied()
                        Toast.makeText(context, "已删除接口，原文件还在", Toast.LENGTH_SHORT).show()
                    }
                },
                onSecond = {
                    deletingFolder = null
                    vm.removeFolderInterface(activity, folder, true) {
                        localRevision++
                        onApplied()
                        Toast.makeText(context, "已删除接口和源文件", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { deletingFolder = null },
            )
        }
    }

    deletingRecord?.let { record ->
        BaseThemeOverlay {
            ChoiceOptionsDialog(
                firstLabel = "只删列表接口",
                secondLabel = "连同源文件一起删",
                onFirst = {
                    deletingRecord = null
                    vm.deleteSingleRecord(activity, record.id, false) { ok ->
                        if (ok) { localRevision++; onApplied() }
                        Toast.makeText(context, if (ok) "已删除接口，原文件还在" else "删除失败", Toast.LENGTH_SHORT).show()
                    }
                },
                onSecond = {
                    deletingRecord = null
                    vm.deleteSingleRecord(activity, record.id, true) { ok ->
                        if (ok) { localRevision++; onApplied() }
                        Toast.makeText(context, if (ok) "已删除接口和源文件" else "删除失败", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { deletingRecord = null },
            )
        }
    }


    deletingFolderFiles?.let { folder ->
        BaseThemeOverlay {
            val dialogScheme = MaterialTheme.colorScheme
            val count = LocalScriptSourceStore.folderRecords(folder).size
            AlertDialog(
                onDismissRequest = { deletingFolderFiles = null },
                containerColor = dialogScheme.surface,
                title = { Text("源文件删除", color = dialogScheme.onSurface) },
                text = {
                    Text(
                        "将真删「${LocalScriptSourceStore.folderDisplayName(folder)}」里已登记的 $count 个源文件，并删除这个文件夹接口。文件夹里的其他文件不动。删了不能恢复，确定吗？",
                        color = dialogScheme.onSurfaceVariant,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val paths = LocalScriptSourceStore.folderRecords(folder).map { it.path }.filter { it.isNotBlank() }
                        deletingFolderFiles = null
                        vm.removeFolderInterface(activity, folder, true) {
                            localRevision++
                            onApplied()
                            val left = paths.count { java.io.File(it).exists() }
                            Toast.makeText(
                                context,
                                if (left == 0) "已删除接口和源文件" else "接口已删，$left 个源文件没删掉（可能没权限）",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }) { Text("删除源文件", color = dialogScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { deletingFolderFiles = null }) { Text("取消") }
                },
            )
        }
    }

    deletingRecordFile?.let { record ->
        BaseThemeOverlay {
            val dialogScheme = MaterialTheme.colorScheme
            AlertDialog(
                onDismissRequest = { deletingRecordFile = null },
                containerColor = dialogScheme.surface,
                title = { Text("源文件删除", color = dialogScheme.onSurface) },
                text = {
                    Text(
                        "将真删源文件「${java.io.File(record.path).name}」，并删除这个单源接口。删了不能恢复，确定吗？\n${record.path}",
                        color = dialogScheme.onSurfaceVariant,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        deletingRecordFile = null
                        vm.deleteSingleRecord(activity, record.id, true) { ok ->
                            if (ok) { localRevision++; onApplied() }
                            val gone = !java.io.File(record.path).exists()
                            Toast.makeText(
                                context,
                                when {
                                    !ok -> "删除失败"
                                    gone -> "已删除接口和源文件"
                                    else -> "接口已删，源文件没删掉（可能没权限）"
                                },
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }) { Text("删除源文件", color = dialogScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { deletingRecordFile = null }) { Text("取消") }
                },
            )
        }
    }

    if (showValidatePicker) {
        BaseThemeOverlay {
            val dialogScheme = MaterialTheme.colorScheme
            AlertDialog(
                onDismissRequest = { showValidatePicker = false },
                containerColor = dialogScheme.surface,
                title = { Text("源校验", color = dialogScheme.onSurface) },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        Text("选要校验的接口，选了会先切到这个接口再测。", fontSize = 12.sp, color = dialogScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        lines.filter { !LocalScriptSourceStore.isCatalog(it.url) }.forEach { line ->
                            TextButton(onClick = {
                                showValidatePicker = false
                                if (line.url == activeUrl) {
                                    validatingApi = line.url to line.name
                                } else {
                                    vm.apply(line, activity) {
                                        onApplied()
                                        validatingApi = line.url to line.name
                                    }
                                }
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(line.name + if (line.url == activeUrl) "（当前）" else "", modifier = Modifier.fillMaxWidth())
                            }
                        }
                        LocalScriptSourceStore.importedFolders().forEach { folder ->
                            val url = LocalScriptSourceStore.folderApi(folder)
                            val name = LocalScriptSourceStore.folderDisplayName(folder)
                            TextButton(onClick = {
                                showValidatePicker = false
                                if (url == activeUrl) validatingApi = url to name
                                else vm.activateFolder(activity, folder) { onApplied(); validatingApi = url to name }
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(name + if (url == activeUrl) "（当前）" else "", modifier = Modifier.fillMaxWidth())
                            }
                        }
                        LocalScriptSourceStore.singleRecords().forEach { record ->
                            val url = LocalScriptSourceStore.singleApi(record)
                            TextButton(onClick = {
                                showValidatePicker = false
                                if (url == activeUrl) validatingApi = url to record.name
                                else vm.activateSingle(activity, record) { onApplied(); validatingApi = url to record.name }
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(record.name + if (url == activeUrl) "（当前）" else "", modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { showValidatePicker = false }) { Text("取消") } },
            )
        }
    }

    validatingApi?.let { (apiUrl, apiName) ->
        SourceValidateDialog(
            apiUrl = apiUrl,
            apiName = apiName,
            onDismiss = { validatingApi = null },
            onDeleted = { localRevision++; onApplied() },
        )
    }

    cacheSettings?.let { line ->
        val duration = NodeJsApiStore.cacheDurationMinutes(line.url)
        var pending by remember(line.url) { mutableIntStateOf(duration) }
        val options = remember {
            listOf(
                0 to "不缓存",
                5 to "5 分钟",
                15 to "15 分钟",
                30 to "30 分钟",
                60 to "1 小时",
                360 to "6 小时",
                1440 to "1 天",
            )
        }
        BaseThemeOverlay {
        val scheme = MaterialTheme.colorScheme
        val sheetColor = if (scheme.background.luminance() < 0.5f) scheme.surface else Color.White
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val maxSheetHeight = com.github.tvbox.osc.mobile.ui.adaptive.adaptiveSheetHeight(0.5f, 0.78f) - 64.dp
        ModalBottomSheet(
            onDismissRequest = { cacheSettings = null },
            sheetState = sheetState,
            containerColor = sheetColor,
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = maxSheetHeight)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Text(
                        "Node.js 缓存",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "启动时复用 index.js 与远程 MD5 校验结果",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                ) {
                    SettingsChoices(
                        options = options,
                        selected = pending,
                        onSelect = { pending = it },
                        columns = 4,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        nodeCacheHint(pending),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            cacheSettings = null
                            clearingCache = line
                        },
                    ) {
                        Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(16.dp), tint = scheme.error)
                        Spacer(Modifier.width(4.dp))
                        Text("清空缓存", fontSize = 13.sp, color = scheme.error)
                    }
                    Spacer(Modifier.weight(1f))
                    SettingsPrimaryButton(
                        text = "完成",
                        onClick = {
                            NodeJsApiStore.setCacheDurationMinutes(line.url, pending)
                            cacheSettings = null
                            Toast.makeText(context, "Node.js 缓存设置已保存", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.width(120.dp),
                    )
                }
            }
        }
        }
    }
    clearingCache?.let { line ->
        BaseThemeOverlay {
        val scheme = MaterialTheme.colorScheme
        AlertDialog(
            onDismissRequest = { clearingCache = null },
            title = { Text("清空 Node.js 缓存？") },
            text = { Text("将删除当前接口缓存目录内的全部文件，包括接口自行保存的 JSON 数据。此操作不可恢复。") },
            confirmButton = { TextButton(onClick = {
                clearingCache = null
                vm.clearNodeCache(line, activity, onFailed = {
                    Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                }) {
                    Toast.makeText(context, "已清空当前接口缓存", Toast.LENGTH_SHORT).show()
                }
            }) { Text("清空", color = scheme.error) } },
            dismissButton = { TextButton(onClick = { clearingCache = null }) { Text("取消") } },
        )
        }
    }
    if (status is ApiStatus.Loading) {
        val loading = status as ApiStatus.Loading
        val nodeStep = nodeState.step
        val stepText = if (
            (nodeState.phase == com.github.tvbox.osc.mobile.node.NodePhase.Preparing ||
                nodeState.phase == com.github.tvbox.osc.mobile.node.NodePhase.Starting) &&
            nodeStep.isNotBlank()
        ) nodeStep else loading.step
        com.github.tvbox.osc.mobile.ui.node.NodeLoadingDialog(stepText)
    }

    failMessage?.let { message ->
        BaseThemeOverlay {
            val scheme = MaterialTheme.colorScheme
            AlertDialog(
                onDismissRequest = {
                    failMessage = null
                    vm.refresh()
                },
                containerColor = scheme.surface,
                title = { Text("切换失败", color = scheme.onSurface) },
                text = {
                    Column(
                        Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(message, color = scheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val target = lines.firstOrNull { it.url == (failedUrl ?: activeUrl) }
                            failMessage = null
                            if (target != null) {
                                vm.apply(target, activity, force = true) {
                                    onApplied()
                                    Toast.makeText(context, "已切换到\"${target.name}\"", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    ) {
                        Text("重试", color = scheme.primary)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        failMessage = null
                        vm.refresh()
                    }) { Text("关闭") }
                },
            )
        }
    }
}

/** 四个接口类：在线 / 本地包 / 文件夹 / 单源 */
enum class ApiKindTab(val key: String, val label: String) {
    ONLINE("online", "在线接口"),
    LOCAL("local", "本地包接口"),
    FOLDER("folder", "文件夹接口"),
    SINGLE("single", "单源接口"),
}

/**
 * 上面四个图标一个颜色，点哪个哪个变色（青底白图），下边只显示那个类的全部接口。
 * 本地包是收纳盒样子：白盖 + 白盒身 + 中间小把手。
 */
@Composable
private fun ApiKindRow(selected: ApiKindTab, onSelect: (ApiKindTab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    SettingsSurface {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ApiKindTab.values().forEach { kind ->
                val isSelected = kind == selected
                val circleColor = if (isSelected) SettingsTint.Teal else scheme.surfaceVariant
                val glyphColor = if (isSelected) Color.White else scheme.onSurfaceVariant
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(kind) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(circleColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (kind == ApiKindTab.LOCAL) {
                            StorageBoxIcon(glyphColor = glyphColor, holeColor = circleColor)
                        } else {
                            Icon(
                                when (kind) {
                                    ApiKindTab.ONLINE -> Icons.Rounded.Link
                                    ApiKindTab.FOLDER -> Icons.Rounded.FolderOpen
                                    else -> Icons.Rounded.Description
                                },
                                contentDescription = kind.label,
                                tint = glyphColor,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        kind.label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) SettingsTint.Teal else scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 收纳盒图标：盖子 + 盒身 + 中间小把手 */
@Composable
private fun StorageBoxIcon(glyphColor: Color, holeColor: Color) {
    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .width(28.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(glyphColor),
            )
            Spacer(Modifier.height(2.dp))
            Box(
                Modifier
                    .width(24.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                    .background(glyphColor),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(9.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(holeColor),
                )
            }
        }
    }
}

/** 文件夹 / 单源行：编辑、刷新、删除、源文件删除都在 ⋮ 菜单里 */
@Composable
private fun LocalInterfaceCard(
    name: String,
    subtitle: String,
    current: Boolean,
    folderIcon: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
    onDeleteFiles: (() -> Unit)? = null,
    incognito: Boolean,
    onToggleIncognito: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    SettingsSurface(
        selected = current,
        onClick = onSelect,
        modifier = Modifier.padding(bottom = 10.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsIconTile(
                icon = if (folderIcon) Icons.Rounded.FolderOpen else Icons.Rounded.Description,
                color = SettingsTint.Teal,
                size = 38.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (current) {
                        Spacer(Modifier.width(8.dp))
                        SettingsBadge("当前使用")
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            IconButton(onClick = onToggleIncognito) {
                Icon(
                    if (incognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (incognito) "无痕已开，点一下记历史" else "点一下无痕，不记历史",
                    tint = if (incognito) scheme.primary else scheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作", tint = scheme.onSurfaceVariant)
                }
                BaseThemeOverlay {
                    val menuScheme = MaterialTheme.colorScheme
                    DropdownMenu(
                        expanded = menu,
                        onDismissRequest = { menu = false },
                        containerColor = menuScheme.surfaceContainerHigh,
                    ) {
                        DropdownMenuItem(
                            text = { Text("编辑", color = menuScheme.onSurface) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = menuScheme.onSurfaceVariant) },
                            onClick = { menu = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text("刷新", color = menuScheme.onSurface) },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, tint = menuScheme.onSurfaceVariant) },
                            onClick = { menu = false; onRefresh() },
                        )
                        DropdownMenuItem(
                            text = { Text("删除", color = menuScheme.error) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = menuScheme.error) },
                            onClick = { menu = false; onDelete() },
                        )
                        if (onDeleteFiles != null) DropdownMenuItem(
                            text = { Text("源文件删除", color = menuScheme.error) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = menuScheme.error) },
                            onClick = { menu = false; onDeleteFiles() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ApiConfigCard(
    line: ApiLine,
    current: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onRefreshScripts: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onNodeCacheSettings: () -> Unit,
    incognito: Boolean = false,
    onToggleIncognito: () -> Unit = {},
    modifier: Modifier = Modifier,
    dragHandle: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val aggregate = LocalScriptSourceStore.isCatalog(line.url)
    val isFolderLine = line.url.contains("/folder-")
    SettingsSurface(
        selected = current,
        onClick = onSelect,
        modifier = modifier.padding(bottom = 10.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsIconTile(
                icon = when {
                    isFolderLine -> Icons.Rounded.FolderOpen
                    aggregate -> Icons.Rounded.Code
                    line.isNode -> Icons.Rounded.Hub
                    else -> Icons.Rounded.Link
                },
                color = if (line.kind == "online") SettingsTint.Blue else SettingsTint.Teal,
                size = 38.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = line.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (current) {
                        Spacer(Modifier.width(8.dp))
                        SettingsBadge("当前使用")
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = when {
                        isFolderLine -> "文件夹接口 · 直接读原文件夹"
                        aggregate -> "本地 py/js 单源"
                        line.isNode -> "Node.js 接口 · " + com.github.tvbox.osc.mobile.ui.local.LocalConfig.display(line.url)
                        else -> com.github.tvbox.osc.mobile.ui.local.LocalConfig.display(line.url)
                    },
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            IconButton(onClick = onToggleIncognito) {
                Icon(
                    if (incognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (incognito) "无痕已开，点一下记历史" else "点一下无痕，不记历史",
                    tint = if (incognito) scheme.primary else scheme.onSurfaceVariant,
                )
            }
            Box(Modifier.padding(horizontal = 4.dp)) { dragHandle() }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作", tint = scheme.onSurfaceVariant)
                }
                BaseThemeOverlay {
                    val scheme = MaterialTheme.colorScheme
                    DropdownMenu(
                        expanded = menu,
                        onDismissRequest = { menu = false },
                        containerColor = scheme.surfaceContainerHigh,
                    ) {
                        if (line.isNode) DropdownMenuItem(
                            text = { Text("Node.js 缓存设置", color = scheme.onSurface) },
                            leadingIcon = { Icon(Icons.Rounded.Cached, null, tint = scheme.onSurfaceVariant) },
                            onClick = { menu = false; onNodeCacheSettings() },
                        )
                        DropdownMenuItem(
                            text = { Text("刷新", color = scheme.onSurface) },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, tint = scheme.onSurfaceVariant) },
                            onClick = { menu = false; onRefreshScripts() },
                        )
                        DropdownMenuItem(
                            text = { Text("编辑", color = scheme.onSurface) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = scheme.onSurfaceVariant) },
                            onClick = { menu = false; onEdit() },
                        )
                        DropdownMenuItem(
                            text = { Text("复制链接", color = scheme.onSurface) },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = scheme.onSurfaceVariant) },
                            onClick = { menu = false; onCopy() },
                        )
                        DropdownMenuItem(
                            text = { Text("删除", color = scheme.error) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = scheme.error) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
        }
    }
}

private fun nodeCacheHint(minutes: Int): String = when (minutes) {
    0 -> "每次启动都会检查远程 MD5，最稳，但启动稍慢。"
    5 -> "5 分钟内复用本地缓存，重启较快。"
    15 -> "推荐：启动快，15 分钟后重新校验远程 MD5。"
    30 -> "30 分钟内复用本地缓存，兼顾启动速度和更新。"
    60 -> "1 小时内复用，启动很快，接口更新最多延迟 1 小时。"
    360 -> "6 小时内复用，启动最快，接口更新可能延迟。"
    else -> "1 天内复用，启动最快，接口更新可能延迟 1 天。"
}

private fun formatScriptSyncMessage(result: LocalScriptSourceStore.SyncResult): String = when {
    !result.readable -> "无法读取本地脚本目录，请开启文件访问权限"
    result.added > 0 && result.removed > 0 -> "已同步本地脚本：新增 ${result.added} 个，移除 ${result.removed} 个"
    result.added > 0 -> "已读取 ${result.added} 个新增本地脚本"
    result.removed > 0 && result.total == 0 -> "已移除 ${result.removed} 个本地脚本，目录已清空"
    result.removed > 0 -> "已移除 ${result.removed} 个已删除的本地脚本"
    result.total > 0 -> "已刷新本地脚本目录（共 ${result.total} 个站源）"
    else -> "CMVideo/cmvideo_sources 目录中暂无 .py/.js 文件"
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun CustomSourcesManagerDialog(
    onDismiss: () -> Unit,
    onRefresh: (Boolean, (LocalScriptSourceStore.SyncResult) -> Unit) -> Unit,
    onUpdate: (LocalScriptSourceStore.Record, (Boolean) -> Unit) -> Unit,
    onDelete: (LocalScriptSourceStore.Record, Boolean, (Boolean) -> Unit) -> Unit,
    onReorder: (List<String>, (Boolean) -> Unit) -> Unit,
) {
    var records by remember { mutableStateOf(LocalScriptSourceStore.records()) }
    var editing by remember { mutableStateOf<LocalScriptSourceStore.Record?>(null) }
    var deleting by remember { mutableStateOf<LocalScriptSourceStore.Record?>(null) }
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(
        listState = listState,
        items = records,
        keyOf = { it.id },
        onCommit = { reordered ->
            records = reordered
            onReorder(reordered.map { it.key }) {
                records = LocalScriptSourceStore.records()
            }
        },
    )

    LaunchedEffect(Unit) {
        onRefresh(false) { records = LocalScriptSourceStore.records() }
    }

    BaseThemeOverlay {
        val scheme = MaterialTheme.colorScheme
        val sheetColor = if (scheme.background.luminance() < 0.5f) scheme.surface else Color.White
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val maxSheetHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.85f)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = sheetColor,
            // 默认 insets 会随面板位置增减顶部留白，高面板回弹时高度与锚点互相触发导致无限跳动
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = maxSheetHeight)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "自定义站源",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                        )
                        Spacer(Modifier.width(8.dp))
                        if (records.isNotEmpty()) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(scheme.primaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    "${records.size}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = scheme.onPrimaryContainer,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = {
                                onRefresh(true) { records = LocalScriptSourceStore.records() }
                            },
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "刷新本地目录",
                                tint = scheme.primary,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "目录：${LocalScriptSourceStore.managedDirectory().absolutePath}（按住右侧手柄拖动排序，放入或删除 .py/.js 后点右上角刷新）",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                }
                if (records.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Outlined.Api,
                            null,
                            tint = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("暂无已添加的自定义站源", fontSize = 14.sp, color = scheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(reorderState.workingItems, key = { it.id }) { record ->
                            val dragging = reorderState.isDragging(record.id)
                            CustomSourceRow(
                                record = record,
                                onEdit = { editing = record },
                                onDelete = { deleting = record },
                                dragging = dragging,
                                modifier = Modifier
                                    .then(if (!dragging) Modifier.animateItem() else Modifier)
                                    .zIndex(if (dragging) 1f else 0f)
                                    .graphicsLayer {
                                        if (dragging) {
                                            translationY = reorderState.dragOffsetY
                                            scaleX = 1.02f
                                            scaleY = 1.02f
                                            shadowElevation = 10f
                                        }
                                    },
                                dragModifier = Modifier.reorderDragHandle(reorderState, record.id),
                            )
                        }
                    }
                }
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.height(46.dp).width(120.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("完成", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        editing?.let { record ->
            CustomSourceEditDialog(
                record = record,
                onDismiss = { editing = null },
                onConfirm = { updated ->
                    onUpdate(updated) { ok ->
                        if (ok) {
                            records = LocalScriptSourceStore.records()
                            editing = null
                            Toast.makeText(context, "已更新自定义站源", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "保存失败，key 可能与其他站源重复", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            )
        }

        deleting?.let { record ->
            ChoiceOptionsDialog(
                firstLabel = "只删列表源",
                secondLabel = "连同源文件一起删",
                onFirst = {
                    onDelete(record, false) { ok ->
                        deleting = null
                        if (ok) {
                            records = LocalScriptSourceStore.records()
                            Toast.makeText(context, "已删除自定义站源，原文件未动", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onSecond = {
                    onDelete(record, true) { ok ->
                        deleting = null
                        if (ok) {
                            records = LocalScriptSourceStore.records()
                            Toast.makeText(context, "已删除自定义站源和源文件", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onDismiss = { deleting = null },
            )
        }
    }
}

/** 自定义站源列表中的单条卡片。 */
@Composable
private fun CustomSourceRow(
    record: LocalScriptSourceStore.Record,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    dragging: Boolean = false,
    modifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isHttp = record.path.isBlank()
    val badge = when {
        !isHttp && record.type.equals("py", ignoreCase = true) -> "PY"
        !isHttp -> "JS"
        else -> "T${record.siteType ?: 4}"
    }
    Surface(
        color = if (dragging) scheme.surfaceContainerHighest else scheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.then(
            if (dragging) Modifier.border(1.5.dp, scheme.primary.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
            else Modifier,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        when (badge) {
                            "PY" -> SettingsTint.Blue
                            "JS" -> SettingsTint.Amber
                            else -> SettingsTint.Teal
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(badge, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    record.name,
                    color = scheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "key · ${record.key}",
                    color = scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (isHttp) record.apiUrl.orEmpty() else record.path,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!record.ext.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "ext · ${record.ext}",
                        color = scheme.primary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Edit, "编辑", tint = scheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Delete, "删除", tint = scheme.error, modifier = Modifier.size(19.dp))
            }
            Box(
                modifier = Modifier
                    .size(width = 34.dp, height = 42.dp)
                    .then(dragModifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.DragIndicator,
                    contentDescription = "拖动排序",
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun CustomSourceEditDialog(
    record: LocalScriptSourceStore.Record,
    onDismiss: () -> Unit,
    onConfirm: (LocalScriptSourceStore.Record) -> Unit,
) {
    val context = LocalContext.current
    var name by remember(record.id) { mutableStateOf(record.name) }
    var key by remember(record.id) { mutableStateOf(record.key) }
    var api by remember(record.id) { mutableStateOf(record.apiUrl.orEmpty()) }
    var ext by remember(record.id) { mutableStateOf(record.ext.orEmpty()) }
    var header by remember(record.id) { mutableStateOf(record.header.orEmpty()) }
    var type by remember(record.id) { mutableIntStateOf(record.siteType ?: 4) }
    val isHttp = record.path.isBlank()

    SourceFormSheet(
        title = "编辑自定义站源",
        subtitle = if (isHttp) "修改接口地址与扩展参数" else "本地脚本仅可修改名称与参数",
        confirmLabel = "保存",
        onDismiss = onDismiss,
        onConfirm = {
            if (name.isBlank() || key.isBlank() || (isHttp && api.isBlank())) {
                Toast.makeText(context, "名称、key 和接口地址不能为空", Toast.LENGTH_SHORT).show()
            } else {
                onConfirm(
                    record.copy(
                        name = name.trim(),
                        key = key.trim(),
                        apiUrl = if (isHttp) api.trim() else null,
                        siteType = if (isHttp) type else record.siteType,
                        ext = ext.trim().takeIf { it.isNotBlank() },
                        header = header.trim().takeIf { it.isNotBlank() },
                    ),
                )
            }
        },
    ) {
        SourceField(
            label = "源名称",
            icon = Icons.Rounded.Dns,
            value = name,
            onValueChange = { name = it },
            placeholder = "给站源起一个名字",
        )
        SourceField(
            label = "源 key",
            icon = Icons.Rounded.Key,
            value = key,
            onValueChange = { key = it },
            placeholder = "唯一标识，不可与其它站源重复",
        )
        SourceField(
            label = if (isHttp) "站源 API" else "脚本文件",
            icon = Icons.Rounded.Link,
            value = if (isHttp) api else record.path,
            onValueChange = { if (isHttp) api = it },
            placeholder = "https://...",
            readOnly = !isHttp,
            singleLine = isHttp,
            minLines = if (isHttp) 1 else 2,
            maxLines = 3,
        )
        if (isHttp) {
            SourceTypeSelector(selected = type, onSelect = { type = it })
        }
        SourceField(
            label = "ext 扩展参数",
            icon = Icons.Rounded.Tune,
            value = ext,
            onValueChange = { ext = it },
            placeholder = "可填 JSON 或文本参数",
            singleLine = false,
            minLines = 2,
            maxLines = 4,
            optional = true,
        )
        SourceField(
            label = "header 请求头",
            icon = Icons.Outlined.Api,
            value = header,
            onValueChange = { header = it },
            placeholder = "{\"User-Agent\":\"...\"}",
            singleLine = false,
            minLines = 2,
            maxLines = 4,
            optional = true,
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun CustomHttpSourceDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, Int, String?, String?) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var type by remember { mutableIntStateOf(4) }
    var ext by remember { mutableStateOf("") }
    var header by remember { mutableStateOf("") }

    SourceFormSheet(
        title = "添加自定义站源",
        subtitle = "填写一个 HTTP 接口地址，支持 T0 / T1 / T4",
        confirmLabel = "添加",
        onDismiss = onDismiss,
        onConfirm = {
            if (name.isBlank() || key.isBlank() || url.isBlank()) {
                Toast.makeText(context, "请填写名称、key 和接口地址", Toast.LENGTH_SHORT).show()
            } else {
                onConfirm(
                    name.trim(),
                    key.trim(),
                    url.trim(),
                    type,
                    ext.trim().takeIf { it.isNotBlank() },
                    header.trim().takeIf { it.isNotBlank() },
                )
            }
        },
    ) {
        SourceField(
            label = "源名称",
            icon = Icons.Rounded.Dns,
            value = name,
            onValueChange = { name = it },
            placeholder = "给站源起一个名字",
        )
        SourceField(
            label = "源 key",
            icon = Icons.Rounded.Key,
            value = key,
            onValueChange = { key = it },
            placeholder = "唯一标识，不可与其它站源重复",
        )
        SourceField(
            label = "站源 API",
            icon = Icons.Rounded.Link,
            value = url,
            onValueChange = { url = it },
            placeholder = "https://...",
        )
        SourceTypeSelector(selected = type, onSelect = { type = it })
        SourceField(
            label = "ext 扩展参数",
            icon = Icons.Rounded.Tune,
            value = ext,
            onValueChange = { ext = it },
            placeholder = "可填 JSON 或文本参数",
            singleLine = false,
            minLines = 2,
            maxLines = 4,
            optional = true,
        )
        SourceField(
            label = "header 请求头",
            icon = Icons.Outlined.Api,
            value = header,
            onValueChange = { header = it },
            placeholder = "{\"User-Agent\":\"...\"}",
            singleLine = false,
            minLines = 2,
            maxLines = 4,
            optional = true,
        )
    }
}

/** 自定义站源表单的底部弹出容器：标题、可滚动内容、固定底部操作栏。 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SourceFormSheet(
    title: String,
    subtitle: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit,
) {
    BaseThemeOverlay {
        val scheme = MaterialTheme.colorScheme
        val sheetColor = if (scheme.background.luminance() < 0.5f) scheme.surface else Color.White
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val maxSheetHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.85f)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = sheetColor,
            // 默认 insets 会随面板位置增减顶部留白，高面板回弹时高度与锚点互相触发导致无限跳动
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = maxSheetHeight)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Text(
                        title,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                }
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    content()
                    Spacer(Modifier.height(4.dp))
                }
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Text("取消", fontSize = 14.sp, color = scheme.onSurfaceVariant)
                    }
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(confirmLabel, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

/** 带区段标签与图标的输入框。 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SourceField(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    optional: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = scheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface)
            if (optional) {
                Spacer(Modifier.width(6.dp))
                Text("可选", fontSize = 11.sp, color = scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, fontSize = 13.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.6f)) },
            readOnly = readOnly,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 站源类型选择器：T0 / T1 / T4。 */
@Composable
private fun SourceTypeSelector(selected: Int, onSelect: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Api, null, tint = scheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("站源类型", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(0, "T0", "XML"),
                Triple(1, "T1", "JSON"),
                Triple(4, "T4", "HTTP"),
            ).forEach { (value, title, desc) ->
                val active = selected == value
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) scheme.primary else scheme.onSurface.copy(alpha = 0.05f))
                        .border(
                            1.dp,
                            if (active) scheme.primary else scheme.outlineVariant.copy(alpha = 0.7f),
                            RoundedCornerShape(12.dp),
                        )
                        .clickable { onSelect(value) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) scheme.onPrimary else scheme.onSurface,
                    )
                    Text(
                        desc,
                        fontSize = 11.sp,
                        color = if (active) scheme.onPrimary.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 源校验：逐源真测首页/分类/详情/播放地址，实时勾叉，结果落盘；一键删不能用的两选项。 */
@Composable
private fun SourceValidateDialog(
    apiUrl: String,
    apiName: String,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var sources by remember(apiUrl) {
        mutableStateOf(com.github.tvbox.osc.api.ApiConfig.get().sourceBeanList)
    }
    var results by remember(apiUrl) {
        mutableStateOf(com.github.tvbox.osc.mobile.data.SourceValidator.loadResults(apiUrl))
    }
    var running by remember { mutableStateOf(false) }
    var showDeleteChoice by remember { mutableStateOf(false) }
    var confirmDeleteFiles by remember { mutableStateOf(false) }
    val failedKeys = sources.map { it.key }.filter { results[it]?.ok == false }
    val doneCount = sources.count { results.containsKey(it.key) }
    val okCount = sources.count { results[it.key]?.ok == true }

    fun startValidate() {
        if (running || sources.isEmpty()) return
        running = true
        results = emptyMap()
        scope.launch {
            com.github.tvbox.osc.mobile.data.SourceValidator.validate(apiUrl, sources) { r ->
                results = results + (r.key to r)
            }
            running = false
        }
    }

    BaseThemeOverlay {
        AlertDialog(
            onDismissRequest = { if (!running) onDismiss() },
            containerColor = scheme.surface,
            title = { Text("源校验 · $apiName", color = scheme.onSurface) },
            text = {
                Column {
                    Text(
                        when {
                            sources.isEmpty() -> "这个接口没有源"
                            running -> "正在测 $doneCount/${sources.size}，可用 $okCount"
                            doneCount == 0 -> "共 ${sources.size} 个源，点开始校验逐个真测首页、分类、详情、播放地址"
                            else -> "测完 $doneCount/${sources.size}，可用 $okCount，不能用 ${failedKeys.size}"
                        },
                        fontSize = 13.sp, color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(sources, key = { it.key }) { src ->
                            val r = results[src.key]
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    when { r == null -> if (running) "…" else "·"; r.ok -> "✓"; else -> "✗" },
                                    fontSize = 16.sp,
                                    color = when { r == null -> scheme.onSurfaceVariant; r.ok -> Color(0xFF2E9E5B); else -> scheme.error },
                                    modifier = Modifier.width(24.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(src.name, fontSize = 14.sp, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (r != null && !r.ok) {
                                        Text("卡在${r.step}：${r.message}", fontSize = 11.sp, color = scheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    if (!running && failedKeys.isNotEmpty()) {
                        TextButton(onClick = { showDeleteChoice = true }) {
                            Text("一键删不能用的（${failedKeys.size}）", color = scheme.error)
                        }
                    }
                    TextButton(onClick = { startValidate() }, enabled = !running && sources.isNotEmpty()) {
                        Text(if (doneCount == 0) "开始校验" else "重新校验")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss, enabled = !running) { Text("关闭") }
            },
        )
    }

    if (showDeleteChoice) {
        BaseThemeOverlay {
            ChoiceOptionsDialog(
                firstLabel = "只删列表",
                secondLabel = "连文件一起删",
                onFirst = {
                    showDeleteChoice = false
                    scope.launch {
                        val (n, _, _) = withContextIO {
                            com.github.tvbox.osc.mobile.data.SourceValidator.deleteFailed(apiUrl, failedKeys, false)
                        }
                        results = com.github.tvbox.osc.mobile.data.SourceValidator.loadResults(apiUrl)
                        sources = com.github.tvbox.osc.api.ApiConfig.get().sourceBeanList
                        onDeleted()
                        Toast.makeText(context, "已删 $n 个不能用的源，原文件没动", Toast.LENGTH_SHORT).show()
                    }
                },
                onSecond = {
                    showDeleteChoice = false
                    confirmDeleteFiles = true
                },
                onDismiss = { showDeleteChoice = false },
            )
        }
    }

    if (confirmDeleteFiles) {
        val fileCount = com.github.tvbox.osc.mobile.data.SourceValidator.failedFileCount(failedKeys)
        BaseThemeOverlay {
            AlertDialog(
                onDismissRequest = { confirmDeleteFiles = false },
                containerColor = scheme.surface,
                title = { Text("连文件一起删", color = scheme.onSurface) },
                text = {
                    Text(
                        "将删 ${failedKeys.size} 个不能用的源，其中 $fileCount 个源文件真删。删了不能恢复，确定吗？",
                        color = scheme.onSurfaceVariant,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDeleteFiles = false
                        scope.launch {
                            val (n, files, left) = withContextIO {
                                com.github.tvbox.osc.mobile.data.SourceValidator.deleteFailed(apiUrl, failedKeys, true)
                            }
                            results = com.github.tvbox.osc.mobile.data.SourceValidator.loadResults(apiUrl)
                            sources = com.github.tvbox.osc.api.ApiConfig.get().sourceBeanList
                            onDeleted()
                            Toast.makeText(
                                context,
                                if (left == 0) "已删 $n 个源和 $files 个源文件"
                                else "已删 $n 个源，$left 个源文件没删掉（可能没权限）",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }) { Text("删除", color = scheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirmDeleteFiles = false }) { Text("取消") } },
            )
        }
    }
}

private suspend fun <T> withContextIO(block: () -> T): T =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { block() }
