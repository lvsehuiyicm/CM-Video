@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.github.tvbox.osc.mobile.ui

import com.github.tvbox.osc.mobile.ui.player.rememberFullscreenRotation
import com.github.tvbox.osc.mobile.ui.adaptive.*
import com.github.tvbox.osc.mobile.ui.navigation.NavigationItem
import com.github.tvbox.osc.mobile.ui.navigation.SharedNavigationBar
import com.github.tvbox.osc.mobile.ui.navigation.navigationBarHeight
import com.github.tvbox.osc.mobile.ui.theme.NavPosition
import com.github.tvbox.osc.mobile.ui.theme.NavLayout
import com.github.tvbox.osc.mobile.ui.theme.NavQuickAction
import com.github.tvbox.osc.mobile.ui.theme.NavMotion
import com.github.tvbox.osc.mobile.ui.theme.MotionSpeed
import com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig
import com.github.tvbox.osc.mobile.ui.theme.isDarkTone
import com.github.tvbox.osc.mobile.ui.theme.UiStyle
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import com.github.tvbox.osc.mobile.ui.anim.AppMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.tvbox.osc.mobile.MainActivity
import com.github.tvbox.osc.mobile.extension.ExtensionPage
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.mobile.data.HistoryItem
import com.github.tvbox.osc.mobile.data.HistoryResume
import com.github.tvbox.osc.mobile.data.ApiConfigViewModel
import com.github.tvbox.osc.mobile.data.DetailViewModel
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.data.HomeViewModel
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.ui.detail.DetailScreen
import com.github.tvbox.osc.mobile.ui.glass.GlassSurface
import com.github.tvbox.osc.mobile.ui.home.HomeScreen
import com.github.tvbox.osc.mobile.ui.settings.ApiConfigScreen
import com.github.tvbox.osc.mobile.ui.settings.ApiPickerDialog
import com.github.tvbox.osc.mobile.ui.settings.SettingsScreen
import com.github.tvbox.osc.mobile.ui.live.LiveConfigScreen
import com.github.tvbox.osc.mobile.ui.live.LiveScreen
import com.github.tvbox.osc.mobile.ui.theme.GlassBase
import com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperBackground
import com.github.tvbox.osc.mobile.ui.wallpaper.isActive
import com.github.tvbox.osc.mobile.ui.wallpaper.useLightText
import com.github.tvbox.osc.mobile.ui.theme.NavInactive
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.text.style.TextOverflow
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/**
 * 底部/侧边导航的一项。本体自带的用伴生常量，扩展插件登记的 [NavTab] 包成 [extension]；
 * 按 [key] 比较，状态保存（rememberSaveable）也按 key。
 */
private class Tab private constructor(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val activeIcon: ImageVector,
    val order: Int,
    val extension: com.github.tvbox.osc.mobile.extension.NavTab? = null,
) {
    override fun equals(other: Any?) = other is Tab && other.key == key
    override fun hashCode() = key.hashCode()

    companion object {
        val Home = Tab("home", "主页", Icons.Outlined.Home, Icons.Rounded.Home, 0)
        val Channel = Tab("channel", "频道", Icons.Outlined.LiveTv, Icons.Rounded.LiveTv, 30)
        val Settings = Tab("settings", "设置", Icons.Outlined.Settings, Icons.Rounded.Settings, 100)
        private val builtins = listOf(Home, Channel, Settings)

        fun of(tab: com.github.tvbox.osc.mobile.extension.NavTab) =
            Tab("ext:" + tab.id, tab.label, tab.icon, tab.activeIcon, tab.order, tab)

        /** 本体自带 + 已装扩展的全部 tab，按 order 排 */
        val all: List<Tab> by lazy {
            builtins.sortedBy { it.order }
        }
    }
}

private enum class Page { Tabs, Detail, ApiList, LiveConfig, Extension, ThemeSetting, NavigationSetting, DanmakuStyleSetting, PlaybackSetting, ParseManage, ProxySetting, EpisodeRuleSetting, WallpaperSetting, CacheManage, LogSettings, BackupSync, WallpaperLibrary, NodeWebview, Search, Favorite, History, SourceFolder }

@Composable
fun MobileRoot() {
    val hazeState = rememberHazeState()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val backupActions = com.github.tvbox.osc.mobile.ui.settings.rememberBackupActions()
    val navigationConfig = LocalThemeConfig.current.navigation

    var page by remember { mutableStateOf(Page.Tabs) }
    // 每页的 rememberSaveable 状态（列表滚动位置等）：切换 page 后是否保留记忆。
    // 页面用 when(page) 手写栈，返回上一级时 composable 会离开组合再重建，
    // 没有这个 holder 的话上一页的 rememberLazyListState / rememberScrollState 全部丢失、回到顶部。
    val pageStateHolder = rememberSaveableStateHolder()
    // Tab 切换（首页/推荐/设置…）同理：切走再切回要保留该 tab 的滚动位置
    val tabStateHolder = rememberSaveableStateHolder()
    // 扩展 tab 可以要求启动时直接进入
    val startupNavigationKey = remember {
        val requested = if (navigationConfig.enabled) navigationConfig.startupKey else ""
        if (requested == "last") Hawk.get<String>("navigationLastTab", "home") else requested
    }
    var startupNavigationResolved by remember { mutableStateOf(startupNavigationKey.isEmpty()) }
    var tab by remember {
        val preferred = Tab.all.firstOrNull { it.key == startupNavigationKey && it.key !in navigationConfig.hidden &&
            runCatching { it.extension?.visible() ?: true }.getOrDefault(false) }
        mutableStateOf(
            preferred ?: Tab.all.firstOrNull { t ->
                (!navigationConfig.enabled || t.key !in navigationConfig.hidden) &&
                    runCatching { t.extension?.let { it.visible() && it.openAtStartup() } == true }.getOrDefault(false)
            } ?: Tab.Home,
        )
    }
    LaunchedEffect(tab.key) { Hawk.put("navigationLastTab", tab.key) }
    // 扩展登记的整页（设置项打开的配置页等）
    var extensionPage by remember { mutableStateOf<String?>(null) }
    var liveFullscreen by remember { mutableStateOf(false) }
    /** 首页主题打开了二级分类页：这时不显示底部导航 */
    var homeSubPage by remember { mutableStateOf(false) }
    var showApiPicker by remember { mutableStateOf(false) }
    var showPush by rememberSaveable { mutableStateOf(false) }
    var pendingLocalVideo by rememberSaveable { mutableStateOf<String?>(null) }
    // NodeJS：配置页 + 内置 WebView（配置中心）
    var nodeWebviewUrl by remember { mutableStateOf<String?>(null) }
    var nodeWebviewTitle by remember { mutableStateOf<String?>(null) }
    var detailItem by remember { mutableStateOf<VodItem?>(null) }
    // 详情页的来路：从搜索结果/收藏/历史点进去的，返回时回那一页
    var detailOrigin by remember { mutableStateOf(Page.Tabs) }
    // 配置中心 WebView 的来路
    var webviewOrigin by remember { mutableStateOf(Page.Tabs) }
    // 页面切换方向：进/退场与 Page 序号无关，显式记录
    var navForward by remember { mutableStateOf(true) }

    // 简介超链接的分类页：站源 + 链接
    var vodLinkCategory by remember { mutableStateOf<Pair<String, com.github.tvbox.osc.mobile.ui.detail.VodLinkSpan>?>(null) }
    // 从链接列表点进详情：详情盖在列表上，返回先回列表，不退到首页
    var vodLinkUnderDetail by remember { mutableStateOf(false) }
    // 文件夹浏览页（搜索结果里的文件夹等）：返回时回到来的那页
    var browseOrigin by remember { mutableStateOf(Page.Search) }

    val enterDetail: () -> Unit = {
        if (page != Page.Detail) detailOrigin = page
        navForward = true
        page = Page.Detail
    }

    val enterWebview: (String, String?) -> Unit = { url, title ->
        if (page != Page.NodeWebview) webviewOrigin = page
        nodeWebviewUrl = url
        nodeWebviewTitle = title
        navForward = true
        page = Page.NodeWebview
    }

    val homeVm: HomeViewModel = viewModel()
    val homeState by homeVm.state.collectAsStateWithLifecycle()
    // 首页的提示（刷新失败、站源扩展动作的 msg 等）：之前没人接，提示一直发不出来
    val homeActionMessage by homeVm.actionMessage.collectAsStateWithLifecycle()
    LaunchedEffect(homeActionMessage) {
        homeActionMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            homeVm.clearActionMessage()
        }
    }
    val configurationReady by homeVm.configurationReady.collectAsStateWithLifecycle()
    // 缓存：内存吃紧时放掉内存层；首页起来后再做每天一次的维护
    LaunchedEffect(Unit) {
        com.github.tvbox.osc.mobile.cache.CacheCenter.install(context)
        kotlinx.coroutines.delay(20_000)
        runCatching { com.github.tvbox.osc.mobile.cache.CacheCenter.maintainIfDue(context) }
    }
    val detailVm: DetailViewModel = viewModel()
    val detailState by detailVm.state.collectAsStateWithLifecycle()
    val openingItem by detailVm.openingItem.collectAsStateWithLifecycle()
    val apiVm: ApiConfigViewModel = viewModel()
    val apiLines by apiVm.lines.collectAsStateWithLifecycle()
    val activeApiUrl by apiVm.activeUrl.collectAsStateWithLifecycle()
    val nodeState by com.github.tvbox.osc.mobile.node.NodeJsSpiderService.state.collectAsStateWithLifecycle()
    val searchVm: com.github.tvbox.osc.mobile.data.SearchViewModel = viewModel()
    val libraryVm: com.github.tvbox.osc.mobile.data.LibraryViewModel = viewModel()
    LaunchedEffect(activeApiUrl) { libraryVm.loadHistory(activeApiUrl.trim()) }
    val vodLinkVm: com.github.tvbox.osc.mobile.data.VodLinkCategoryViewModel = viewModel()
    val vodLinkState by vodLinkVm.state.collectAsStateWithLifecycle()
    val browseVm: com.github.tvbox.osc.mobile.data.FolderBrowseViewModel = viewModel()
    val browseState by browseVm.state.collectAsStateWithLifecycle()

    val navigationItems = Tab.all.map { entry ->
        val available = runCatching { entry.extension?.visible() ?: true }.getOrDefault(false)
        NavigationItem(entry.key, entry.label, entry.icon, entry.activeIcon, available,
            if (available) null else "请先启用对应插件功能")
    }
    LaunchedEffect(configurationReady, navigationItems.map { it.key to it.available }) {
        if (configurationReady && !startupNavigationResolved) {
            startupNavigationResolved = true
            navigationItems.firstOrNull { it.action == null && it.key == startupNavigationKey && it.available && it.key !in navigationConfig.hidden }
                ?.let { item -> Tab.all.firstOrNull { it.key == item.key }?.let { tab = it } }
        }
    }
    LaunchedEffect(navigationItems.map { it.key to it.available }, navigationConfig.hidden, navigationConfig.enabled, tab.key) {
        if (navigationItems.none { it.key == tab.key && it.available } ||
            navigationConfig.enabled && tab.key in navigationConfig.hidden) tab = Tab.Home
    }

    LaunchedEffect(Unit) {
        if (activity != null) homeVm.load(activity)
    }

    // 扩展插件的开机回调（比如 Node.js 项目的「开软件自启」）
    LaunchedEffect(Unit) {
        runCatching { com.github.tvbox.osc.mobile.extension.MobileExtensions.registry.runAppStart(context) }
    }

    // 其它应用通过“打开方式”把 .py/.js 交给 CM Video 时，直接进入
    // 自定义站源聚合导入流程，不要求用户先手动打开接口配置页。
    LaunchedEffect(activity) {
        val host = activity ?: return@LaunchedEffect
        MainActivity.externalScriptUris.collect { uris ->
            page = Page.ApiList
            apiVm.importLocalScripts(host, uris) { count ->
                if (count > 0) homeVm.load(host)
                Toast.makeText(
                    context,
                    if (count > 0) "已快速添加 $count 个自定义站源" else "未找到可导入的 .py/.js 文件",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    // node 源推来的 openInternalWebview：配置中心里的「通用配置/弹幕服务」会再推一次，
    // 已经在 WebView 页时原地跳转，不能吞掉。
    LaunchedEffect(Unit) {
        com.github.tvbox.osc.mobile.node.NodeUiEvents.webviewRequests.collect { url ->
            if (page == Page.NodeWebview) {
                if (nodeWebviewUrl != url) {
                    nodeWebviewUrl = url
                    nodeWebviewTitle = null
                }
            } else {
                enterWebview(url, null)
            }
        }
    }

    // node 站点合并完成：刷新首页源列表并切到第一个 node 源
    LaunchedEffect(Unit) {
        com.github.tvbox.osc.mobile.node.NodeUiEvents.sitesMerged.collect {
            homeVm.onNodeSitesMerged()
        }
    }

    DisposableEffect(activity, detailVm) {
        val host = activity as? MainActivity
        val handler: () -> Boolean = {
            when {
                detailVm.cancelOpening() -> true
                page == Page.Detail -> {
                    detailVm.close()
                    vodLinkUnderDetail = false
                    page = detailOrigin
                    detailOrigin = Page.Tabs
                    true
                }
                else -> false
            }
        }
        host?.onSpiderFinish = handler
        onDispose {
            host?.let { if (it.onSpiderFinish === handler) it.onSpiderFinish = null }
            detailVm.cancelOpening()
        }
    }

    // 用户离开详情页/换 tab/换源时，取消进行中的详情请求（防止迟到回包自动起播）。
    // 秒进流程下「进详情页」也改 page，不能跟着取消，只在不在详情页时取消。
    LaunchedEffect(page, tab, homeState.sourceKey, homeState.selectedTypeId) {
        if (page != Page.Detail) detailVm.cancelOpening()
    }

    // 搜索只在搜索页跑：进详情/离开就暂停，回来续跑
    LaunchedEffect(page) {
        if (page == Page.Search) searchVm.resumeSearch() else searchVm.pauseSearch()
    }

    val openVodDetail: (VodItem) -> Unit = { item ->
        // 进详情先让搜索让路，详情才有车道
        searchVm.pauseSearch()
        // 秒进：立刻进详情页（页面自身显示加载态），数据到了再填
        detailItem = item
        enterDetail()
        detailVm.open(
            item,
            detailVm.sourceNameOf(item.sourceKey),
            onReady = {},
            onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
        )
    }

    fun openPlaybackItem(item: VodItem) {
        vodLinkCategory = null
        showApiPicker = false
        searchVm.pauseSearch()
        detailItem = item
        enterDetail()
        detailVm.open(
            item, detailVm.sourceNameOf(item.sourceKey), onReady = {},
            onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
            requestedAutoplay = true,
        )
    }

    // 输入链接后自动交给当前接口的推送解析器，没有解析器时使用内置播放。
    fun playPush(content: String) {
        val value = content.trim()
        if (value.isEmpty()) {
            Toast.makeText(context, "请输入播放链接或分享内容", Toast.LENGTH_SHORT).show()
            return
        }
        if (!configurationReady) {
            MainActivity.enqueuePush(value)
            Toast.makeText(context, "正在加载线路，完成后继续推送", Toast.LENGTH_SHORT).show()
            return
        }
        openPlaybackItem(VodItem(
            id = value, name = "推送播放", pic = "", note = "", year = 0,
            type = "", area = "", sourceKey = com.github.tvbox.osc.api.ApiConfig.get().pushSourceBean.key, tag = "",
        ))
    }

    // 注册在弹窗之外，系统文件选择器返回/Activity 重建后仍能收到结果。
    val localVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingLocalVideo = uri.toString()
    }
    // 关闭弹窗即取消读取；保存 URI 让系统重建 Activity 后能继续打开文件。
    LaunchedEffect(pendingLocalVideo) {
        val uri = pendingLocalVideo ?: return@LaunchedEffect
        val item = try {
            withContext(Dispatchers.IO) {
                com.github.tvbox.osc.mobile.data.push.localVideoItem(context, android.net.Uri.parse(uri))
            }
        } catch (error: java.io.IOException) {
            if (pendingLocalVideo != uri) return@LaunchedEffect
            pendingLocalVideo = null
            Toast.makeText(context, error.message ?: "无法打开视频，请重新选择文件", Toast.LENGTH_SHORT).show()
            return@LaunchedEffect
        }
        if (pendingLocalVideo != uri) return@LaunchedEffect
        pendingLocalVideo = null
        showPush = false
        // 本地文件始终直接播放，不依赖接口加载或远端推送解析器。
        openPlaybackItem(item)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val latestPlayPush by rememberUpdatedState<(String) -> Unit>({ playPush(it) })
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            MainActivity.pendingPush.filterNotNull().collectLatest { request ->
                // 冷启动先加载线路，避免先用内置源吃掉应由网盘推送源解析的分享。
                snapshotFlow { configurationReady }.first { it }
                latestPlayPush(request.content)
                MainActivity.consumePush(request)
            }
        }
    }

    fun openLibraryDetail(item: VodItem, resume: HistoryResume?) {
        detailItem = item
        enterDetail()
        detailVm.open(
            item, detailVm.sourceNameOf(item.sourceKey), onReady = {},
            onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
            resumeFlag = resume?.flag,
            resumeIndex = resume?.index ?: -1,
            requestedAutoplay = if (resume != null) true else null,
        )
    }

    // Opening is owned by the library page; a second tap replaces an outstanding lookup.
    var libraryRequest by remember { mutableStateOf<Pair<VodItem, HistoryItem?>?>(null) }
    fun openLibraryItem(item: VodItem, history: HistoryItem? = null) {
        if (history != null && history.historyApi != RoomDataManger.currentHistoryApi()) return
        val source = com.github.tvbox.osc.api.ApiConfig.get().getSource(item.sourceKey)
        if (item.sourceKey.isNotEmpty() && source == null) {
            libraryRequest = null
            navForward = true
            searchVm.onInput(item.name)
            searchVm.search(item.name)
            page = Page.Search
            return
        }
        libraryRequest = item to history
    }

    LaunchedEffect(libraryRequest, page, activeApiUrl) {
        val (item, history) = libraryRequest ?: return@LaunchedEffect
        val origin = if (history == null) Page.Favorite else Page.History
        fun stillOnEntry() = page == origin && (history == null || history.historyApi == RoomDataManger.currentHistoryApi())
        if (stillOnEntry()) {
            val fixed = if (item.id.isBlank() && item.name.isNotBlank()) {
                val id = kotlinx.coroutines.withTimeoutOrNull(15_000) {
                    searchVm.quickSearch(item.name, item.sourceKey).firstOrNull()?.id
                }
                if (id.isNullOrBlank()) item else item.copy(id = id)
            } else item
            ensureActive()
            if (stillOnEntry()) {
                openLibraryDetail(fixed, history?.let { HistoryResume(it.historyApi, it.vodInfo) })
            }
        }
        libraryRequest = null
    }

    /** 长按卡片快搜：带片名直接进搜索页开搜 */
    val openQuickSearch: (VodItem) -> Unit = { item ->
        if (item.name.isNotBlank()) {
            searchVm.onInput(item.name)
            searchVm.search(item.name)
            navForward = true
            page = Page.Search
        }
    }

    // 扩展插件拿到的跳转能力：只暴露这几个动作，界面插件内部结构不对扩展公开
    val extensionNavigator = remember {
        object : com.github.tvbox.osc.mobile.extension.ExtensionNavigator {
            override fun openPage(id: String) {
                if (com.github.tvbox.osc.mobile.extension.MobileExtensions.registry.page(id) == null) return
                extensionPage = id
                navForward = true
                page = Page.Extension
            }

            override fun back() {
                if (page == Page.Extension) {
                    navForward = false
                    page = Page.Tabs
                }
            }

            override fun openSearch(keyword: String) {
                searchVm.onInput(keyword)
                searchVm.search(keyword)
                navForward = true
                page = Page.Search
            }

            override fun openVod(sourceKey: String, vodId: String, name: String, pic: String) {
                val item = VodItem(
                    id = vodId,
                    name = name,
                    pic = pic,
                    note = "",
                    year = 0,
                    type = "",
                    area = "",
                    sourceKey = sourceKey,
                    tag = "",
                    action = null,
                )
                searchVm.pauseSearch()
                detailItem = item
                if (page != Page.Detail) detailOrigin = page
                navForward = true
                page = Page.Detail
                detailVm.open(
                    item,
                    detailVm.sourceNameOf(item.sourceKey),
                    onReady = {},
                    onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
                )
            }
        }
    }

    /** 文件夹浏览页：按条目自己的站源拉分类，返回回到来的那页 */
    val openFolderPage: (VodItem) -> Unit = { item ->
        if (item.id.isNotBlank()) {
            browseOrigin = page
            browseVm.open(
                com.github.tvbox.osc.mobile.data.FolderLevel(
                    sourceKey = item.sourceKey.ifEmpty { homeState.sourceKey },
                    categoryId = item.id,
                    title = item.name,
                ),
            )
            navForward = true
            page = Page.SourceFolder
        }
    }

    /** onFolder 决定文件夹条目在哪下钻：首页分类列表里原地进，其它列表新开一层 */
    fun openVodItem(
        item: VodItem,
        onFolder: (VodItem) -> Unit = openFolderPage,
    ) {
        android.util.Log.i(
            "MobileVodClick",
            "tap source=${item.sourceKey} id=${item.id} name=${item.name} tag=${item.tag} action=${item.action}",
        )
        val configPage = com.github.tvbox.osc.mobile.node.NodeConfigNavigation.itemUrl(
            item.sourceKey.ifEmpty { homeState.sourceKey }, item.pic, item.id,
        )
        when {
            // Resolve baseset QR/proxy pictures before action, folder, or search handling.
            configPage != null -> {
                detailVm.cancelOpening()
                enterWebview(configPage, item.name)
            }
            com.github.tvbox.osc.mobile.data.action.MobileActionHandler.isActionItem(
                item,
                com.github.tvbox.osc.api.ApiConfig.get().getSource(item.sourceKey.ifEmpty { homeState.sourceKey }),
            ) -> {
                detailVm.cancelOpening()
                val actionSource = com.github.tvbox.osc.api.ApiConfig.get()
                    .getSource(item.sourceKey.ifEmpty { homeState.sourceKey })
                if (actionSource != null) {
                    com.github.tvbox.osc.mobile.data.action.MobileActionHandler.handle(
                        item = item,
                        source = actionSource,
                        onRefresh = { homeVm.refresh() },
                        onOpenWebview = { url, title ->
                            enterWebview(url, title)
                        },
                        onNavigateDetail = { ids, skey ->
                            val key = skey?.takeIf { it.isNotBlank() } ?: item.sourceKey
                            openVodDetail(item.copy(id = ids, name = ids, sourceKey = key, action = null, tag = ""))
                        },
                        onNavigateSearch = { keyword, _ ->
                            searchVm.onInput(keyword)
                            searchVm.search(keyword)
                            navForward = true
                            page = Page.Search
                        },
                    )
                }
            }
            item.isCategoryEntry -> {
                detailVm.cancelOpening()
                onFolder(item)
            }
            // indexs=1 的源专门用来搜索，msearch: 项同理，点一下直接跳搜索
            item.id.contains("msearch:") ||
                com.github.tvbox.osc.api.ApiConfig.get()
                    .getSource(item.sourceKey)?.indexs == 1 -> openQuickSearch(item)
            else -> {
                android.util.Log.i("MobileVodClick", "dispatch=detail-request id=${item.id} name=${item.name}")
                openVodDetail(item)
            }
        }
    }

    val openItem: (VodItem) -> Unit = { openVodItem(it) }

    /** 关配置中心时重新拉 /config：页面里改了站点开关/排序要立刻反映到源列表 */
    val closeNodeWebview: () -> Unit = {
        navForward = false
        page = webviewOrigin
        webviewOrigin = Page.Tabs
        scope.launch {
            runCatching {
                com.github.tvbox.osc.mobile.node.NodeJsSpiderService.refreshConfig(context)
            }
        }
    }

    // 简介超链接：有分类 id 走该站源的分类列表（带 extend 筛选），只有名字才退回关键词搜索
    fun openVodLink(span: com.github.tvbox.osc.mobile.ui.detail.VodLinkSpan) {
        // 简介面板是独立弹窗窗口，点链接先收起来，不然列表页被压在它下面
        if (detailVm.state.value.summaryExpanded) detailVm.toggleSummary()
        if (span.categoryId.isBlank()) {
            searchVm.onInput(span.categoryName)
            searchVm.search(span.categoryName)
            navForward = true
            page = Page.Search
            return
        }
        val sourceKey = detailVm.state.value.info?.sourceKey.orEmpty()
        if (sourceKey.isBlank()) {
            Toast.makeText(context, "当前影片没有关联站源", Toast.LENGTH_SHORT).show()
            return
        }
        vodLinkVm.open(sourceKey, span)
        vodLinkCategory = sourceKey to span
        vodLinkUnderDetail = false
    }

    // 系统返回：取消加载 → 退详情页、文件夹，最后回首页 tab
    LaunchedEffect(page) { if (page != Page.Detail) vodLinkUnderDetail = false }
    val homeLoadInProgress = page == Page.Tabs && tab == Tab.Home &&
        (homeState.phase == LoadPhase.Loading ||
            homeState.phase == LoadPhase.Ready && homeState.listPhase == LoadPhase.Loading)
    BackHandler(
        enabled = vodLinkCategory != null || openingItem != null ||
            page != Page.Tabs || homeState.canGoBack || tab != Tab.Home || homeLoadInProgress,
    ) {
        when {
            vodLinkCategory != null && !vodLinkUnderDetail -> vodLinkCategory = null
            detailVm.cancelOpening() -> Unit
            homeLoadInProgress -> homeVm.cancelHomeLoading()
            page == Page.WallpaperLibrary -> {
                navForward = false
                page = Page.WallpaperSetting
            }
            page == Page.EpisodeRuleSetting -> {
                navForward = false
                page = Page.PlaybackSetting
            }
            page == Page.NavigationSetting -> {
                navForward = false
                page = Page.Tabs
            }
            page == Page.NodeWebview -> closeNodeWebview()
            page == Page.ApiList ||
                page == Page.LiveConfig ||
                page == Page.Extension ||
                page == Page.WallpaperSetting || page == Page.ThemeSetting || page == Page.DanmakuStyleSetting || page == Page.PlaybackSetting ||
                page == Page.CacheManage || page == Page.LogSettings || page == Page.BackupSync ||
                page == Page.ParseManage || page == Page.ProxySetting ||
                page == Page.Search || page == Page.Favorite || page == Page.History -> {
                navForward = false
                page = Page.Tabs
            }
            page == Page.Detail -> {
                navForward = false
                detailVm.close()
                vodLinkUnderDetail = false
                page = detailOrigin
                detailOrigin = Page.Tabs
            }
            page == Page.SourceFolder -> {
                // 先在文件夹里退一层，退完了才关页面
                if (!browseVm.back()) {
                    navForward = false
                    page = browseOrigin
                }
            }
            homeState.canGoBack -> homeVm.closeFolder()
            // 只在 tab 页才回首页；内页漏登记时也不能把底下 tab 改掉，
            // 否则内页点返回箭头会落到首页而不是进来的那一页（解析管理实测）
            else -> if (page == Page.Tabs) tab = Tab.Home
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        com.github.tvbox.osc.mobile.extension.LocalExtensionNavigator provides extensionNavigator,
    ) {
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                // WebView 在滑动/淡入动画里会白屏、错位或纹理不刷新，浏览器页直接切
                if (targetState == Page.NodeWebview || initialState == Page.NodeWebview) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (navForward) {
                    AppMotion.pageForward()
                } else {
                    AppMotion.pageBackward()
                }
            },
            label = "page",
        ) { current ->
            // 用 SaveableStateProvider 按 page 归档每页状态，返回上一级时滚动位置等自动恢复
            pageStateHolder.SaveableStateProvider(current) {
            when (current) {
                // 主壳子包壁纸层
            Page.Tabs -> WallpaperBackground(
                Modifier.fillMaxSize(),
                hazeState = hazeState,
            ) {
                // 横屏：底栏换成左侧竖向导航，Tab 页内容整体右移让出导航栏（背景仍铺满）
                val shellWindow = windowLayout()
                val customNav = navigationConfig.enabled
                val shellLandscape = if (!customNav) shellWindow.landscape else when (navigationConfig.position) {
                    NavPosition.AUTO -> shellWindow.landscape || shellWindow.wide
                    NavPosition.BOTTOM -> false
                    NavPosition.SIDE -> shellWindow.wide || shellWindow.landscape
                }
                var hideAppNavigation by remember(tab.key) { mutableStateOf(false) }
                val setAppNavigationHidden: (Boolean) -> Unit = remember(tab.key) {
                    { hidden -> hideAppNavigation = hidden }
                }
                val density = LocalDensity.current
                val imeVisible = WindowInsets.ime.getBottom(density) > 0
                val showNav = !liveFullscreen && !imeVisible &&
                    !(homeSubPage && tab == Tab.Home) && !hideAppNavigation
                val endRail = customNav && navigationConfig.railOnRight
                val railSize = if (customNav) navigationConfig.railWidthDp.dp else NavRailWidth
                val railInset = if (shellLandscape && showNav && !endRail) railSize + safeStartInset(ignoreVisibility = true) else 0.dp
                val railEndInset = if (shellLandscape && showNav && endRail) railSize + safeEndInset(ignoreVisibility = true) else 0.dp
                // 首页一直保留在详情下方，安全区不随覆盖层隐藏/显示系统栏而跳变。
                val systemBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
                val actualBarHeight = navigationBarHeight(navigationConfig)
                val navigationBottomGap = if (navigationConfig.layout == NavLayout.DOCKED) 0.dp else navigationConfig.bottomGapDp.dp
                val bottomInset = if (!customNav) null else if (!showNav || shellLandscape) {
                    systemBottom + 16.dp
                } else actualBarHeight + navigationBottomGap + systemBottom + 16.dp
                var navScrolledAway by remember(tab.key, showNav, shellLandscape, navigationConfig.hideOnScroll) { mutableStateOf(false) }
                val touchExploration = (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)
                    ?.isTouchExplorationEnabled == true
                val hideOnScroll = customNav && navigationConfig.hideOnScroll && !shellLandscape && !touchExploration
                val scrollThreshold = with(density) { 32.dp.toPx() }
                val navScrollConnection = remember(hideOnScroll, scrollThreshold, tab.key, showNav, shellLandscape) {
                    object : NestedScrollConnection {
                        var distance = 0f
                        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                            if (!hideOnScroll || source != NestedScrollSource.UserInput) return Offset.Zero
                            if (available.y != 0f && consumed.y == 0f) {
                                navScrolledAway = false
                                distance = 0f
                            } else if (consumed.y != 0f) {
                                if (distance * consumed.y < 0f) distance = 0f
                                distance += consumed.y
                                if (kotlin.math.abs(distance) > scrollThreshold) {
                                    navScrolledAway = distance < 0f
                                    distance = 0f
                                }
                            }
                            return Offset.Zero
                        }
                        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                            if (available.y != 0f) navScrolledAway = false
                            return Velocity.Zero
                        }
                    }
                }
                val selectNavigation: (String) -> Unit = { key ->
                    startupNavigationResolved = true
                    Tab.all.firstOrNull { it.key == key }?.let { target ->
                        if (target == tab && customNav && navigationConfig.reselectScrollTop) {
                            NavigationScrollRequests.request(key)
                        } else tab = target
                        navScrolledAway = false
                    }
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    com.github.tvbox.osc.mobile.ui.adaptive.LocalNavRailInset provides railInset,
                    LocalNavRailEndInset provides railEndInset,
                    LocalBottomNavigationInset provides bottomInset,
                    LocalSetAppNavigationHidden provides setAppNavigationHidden,
                ) {
                Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .nestedScroll(navScrollConnection)
                        .hazeSource(hazeState),
                ) {
                    Box(Modifier.weight(1f)) {
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = { AppMotion.tabSwitch() },
                            label = "tab",
                        ) { current ->
                        tabStateHolder.SaveableStateProvider(current.key) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalNavigationKey provides current.key) {
                        when (current) {
                            Tab.Home -> HomeScreen(
                                state = homeState,
                                onRetry = { activity?.let { homeVm.load(it, force = true) } },
                                onGoSettings = { tab = Tab.Settings },
                                onOpenApi = { apiVm.refresh(); showApiPicker = true },
                                onRefreshApi = {
                                    Toast.makeText(context, "正在刷新接口...", Toast.LENGTH_SHORT).show()
                                    activity?.let { homeVm.load(it, force = true) }
                                },
                                onOpenFolder = { homeVm.openFolder(it) },
                                onOpenDetail = { tapped ->
                                    if (configurationReady) {
                                        openVodItem(tapped) { item -> homeVm.openFolder(item) }
                                    } else {
                                        // 冷启动显示的是上次的首页快照：接口就绪后立刻打开
                                        Toast.makeText(context, "正在连接接口，马上打开", Toast.LENGTH_SHORT).show()
                                        scope.launch {
                                            snapshotFlow { configurationReady }.first { it }
                                            openVodItem(tapped) { item -> homeVm.openFolder(item) }
                                        }
                                    }
                                },
                                onItemLongPress = openQuickSearch,
                                onFolderBack = homeVm::closeFolder,
                                onSelectCategory = homeVm::selectCategory,
                                onSelectFilter = homeVm::selectFilter,
                                onToggleFilters = homeVm::toggleFilters,
                                onCycleStyle = {
                                    homeVm.cycleDisplayStyle()
                                    Toast.makeText(
                                        context,
                                        "切换显示样式: ${homeVm.state.value.displayStyle.toastLabel}",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                onLoadMore = homeVm::loadMore,
                                onRefresh = homeVm::refresh,
                                onSwitchSite = { key ->
                                    if (com.github.tvbox.osc.api.ApiConfig.get().getSource(key)?.isPush == true) showPush = true
                                    else homeVm.switchSiteByKey(key)
                                },
                                onReorderSites = homeVm::reorderCustomSites,
                                onPinSite = homeVm::pinCustomSite,
                                onDeleteSite = { key, deleteFile, onEmptied ->
                                    activity?.let { act ->
                                        homeVm.deleteCustomSite(act, key, deleteFile) {
                                            apiVm.refresh()
                                            onEmptied()
                                        }
                                    }
                                },
                                onRenameSite = { key, name, renameFile ->
                                    homeVm.renameCustomSite(key, name, renameFile)
                                    apiVm.refreshCatalogLines()
                                },
                                onPush = { showPush = true },
                                onSearch = {
                                    // 每次进入搜索页时，清掉上一次的关键词，回到热搜视图
                                    searchVm.clearInput()
                                    navForward = true
                                    page = Page.Search
                                },
                                onHistory = {
                                    navForward = true
                                    page = Page.History
                                },
                                onFavorite = {
                                    navForward = true
                                    page = Page.Favorite
                                },
                                onEnsureSections = homeVm::ensureSections,
                                onSubPageChanged = { homeSubPage = it },
                            )

                            Tab.Channel -> LiveScreen(
                                onFullscreenChanged = { liveFullscreen = it },
                                onOpenConfig = {
                                    navForward = true
                                    page = Page.LiveConfig
                                },
                            )

                            Tab.Settings -> SettingsScreen(
                                onBackupSync = { navForward = true; page = Page.BackupSync },
                                onCacheCleared = {
                                    // 爬虫包清掉后按新接口重新拉一遍，不然首页还是旧数据
                                    activity?.let { homeVm.load(it, force = true) }
                                },
                                onLiveConfig = {
                                    navForward = true
                                    page = Page.LiveConfig
                                },
                                onEditApi = {
                                    apiVm.refresh()
                                    navForward = true
                                    page = Page.ApiList
                                },
                                onExtensionEntry = { entry -> entry.onClick(extensionNavigator) },
                                onWallpaperSetting = {
                                    navForward = true
                                    page = Page.WallpaperSetting
                                },
                                onThemeSetting = {
                                    navForward = true
                                    page = Page.ThemeSetting
                                },
                                onNavigationSetting = {
                                    navForward = true
                                    page = Page.NavigationSetting
                                },
                                onDanmakuStyleSetting = {
                                    navForward = true
                                    page = Page.DanmakuStyleSetting
                                },
                                onPlaybackSetting = {
                                    navForward = true
                                    page = Page.PlaybackSetting
                                },
                                onParseManage = {
                                    navForward = true
                                    page = Page.ParseManage
                                },
                                onProxySetting = {
                                    navForward = true
                                    page = Page.ProxySetting
                                },
                                onCacheManage = {
                                    navForward = true
                                    page = Page.CacheManage
                                },
                                onLogSettings = {
                                    navForward = true
                                    page = Page.LogSettings
                                },
                            )

                            // 扩展插件登记的 tab
                            else -> {
                                // 外部 SDK 扩展无权访问宿主 BaseThemeOverlay，
                                // 由宿主恢复实底主题与匹配的系统栏图标色，避免在壁纸模式下整页/菜单/弹窗变透明看不清。
                                val extScheme = MaterialTheme.colorScheme
                                com.github.tvbox.osc.mobile.ui.theme.SystemBarIconClaim(
                                    lightIcons = extScheme.background.isDarkTone(),
                                )
                                com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .background(extScheme.background)
                                            .tabContentPadding(),
                                    ) {
                                        androidx.compose.runtime.CompositionLocalProvider(LocalTabPaddingApplied provides true) {
                                            current.extension?.content?.invoke(
                                                com.github.tvbox.osc.mobile.ui.adaptive.bottomNavClearance(48.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                        }
                        }
                    }
                    // 设置页与首页一致：内容延伸到屏底，靠列表自身底部留白让出导航栏，
                    // 玻璃胶囊后面才不会出现硬切线；频道页同样自己留白
                }

                if (customNav && showNav) {
                    val visibilityDuration = if (LocalThemeConfig.current.motion == MotionSpeed.OFF) 0 else when (navigationConfig.motion) {
                        NavMotion.OFF -> 0
                        NavMotion.SOFT -> 360
                        NavMotion.STANDARD -> 260
                        NavMotion.LIVELY -> 180
                        NavMotion.FOLLOW -> AppMotion.Duration
                    }
                    AnimatedVisibility(
                        visible = !navScrolledAway,
                        modifier = Modifier.align(if (shellLandscape) {
                            if (endRail) Alignment.CenterEnd else Alignment.CenterStart
                        } else Alignment.BottomCenter),
                        enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(visibilityDuration)) { it } +
                            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(visibilityDuration)),
                        exit = androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(visibilityDuration)) { it } +
                            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(visibilityDuration)),
                    ) {
                    SharedNavigationBar(
                        items = navigationItems,
                        selectedKey = tab.key,
                        config = navigationConfig,
                        hazeState = hazeState,
                        onSelect = selectNavigation,
                        vertical = shellLandscape,
                        onEdit = { navForward = true; page = Page.NavigationSetting },
                        onQuickAction = { action ->
                            navForward = true
                            when (action) {
                                NavQuickAction.SEARCH -> { searchVm.clearInput(); page = Page.Search }
                                NavQuickAction.HISTORY -> { libraryVm.loadHistory(); page = Page.History }
                                NavQuickAction.FAVORITES -> { libraryVm.loadFavorites(); page = Page.Favorite }
                                NavQuickAction.PUSH -> showPush = true
                            }
                        },
                        // 贴底：不让出系统导航条，底色铺到屏幕最底下，按钮在栏内自己让开（以前整条栏被抬起来，下面露一道缝）
                        dockedInset = if (!shellLandscape && navigationConfig.layout == NavLayout.DOCKED) systemBottom else 0.dp,
                        // 贴底外形的宽屏侧栏：从屏幕顶到底贴边一整条，底色铺进状态栏、导航条和挖孔那一侧
                        dockedRail = if (shellLandscape && navigationConfig.layout == NavLayout.DOCKED) androidx.compose.foundation.layout.PaddingValues(
                            start = if (!endRail) safeStartInset(ignoreVisibility = true) else 0.dp,
                            end = if (endRail) safeEndInset(ignoreVisibility = true) else 0.dp,
                            top = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding(),
                            bottom = systemBottom,
                        ) else androidx.compose.foundation.layout.PaddingValues(0.dp),
                        modifier = if (shellLandscape && navigationConfig.layout == NavLayout.DOCKED) Modifier.fillMaxHeight()
                        else if (shellLandscape) Modifier
                            .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility)
                            .padding(start = if (!endRail) safeStartInset(ignoreVisibility = true) else 0.dp, end = if (endRail) safeEndInset(ignoreVisibility = true) else 0.dp)
                            .padding(vertical = 8.dp)
                        else if (navigationConfig.layout == NavLayout.DOCKED) Modifier
                        else Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility).padding(bottom = navigationBottomGap),
                    )
                    }
                } else if (!customNav && showNav && shellLandscape) SideNavRail(
                    hazeState = hazeState,
                    current = tab,
                    onSelect = { startupNavigationResolved = true; tab = it },
                    modifier = Modifier.align(Alignment.CenterStart),
                ) else if (!customNav && showNav) BottomNavBar(
                    hazeState = hazeState,
                    current = tab,
                    onSelect = { startupNavigationResolved = true; tab = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
                if (tab == Tab.Home && !homeSubPage && !imeVisible &&
                    !showPush && !showApiPicker && openingItem == null) {
                    com.github.tvbox.osc.mobile.ui.home.HomePushOverlay(
                        onPush = { showPush = true },
                        modifier = Modifier.padding(
                            start = maxOf(railInset, safeStartInset(ignoreVisibility = true)) + 6.dp,
                            end = maxOf(railEndInset, safeEndInset(ignoreVisibility = true)) + 6.dp,
                            top = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 64.dp,
                            bottom = if (shellLandscape) systemBottom + 16.dp else bottomInset ?: (systemBottom + 116.dp),
                        ),
                    )
                }
                if (openingItem != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().statusBarsPadding().align(Alignment.TopCenter))
                }
                }
                } // LocalNavRailInset
            }

            Page.Detail -> WallpaperBackground(
                Modifier.fillMaxSize(),
                hazeState = hazeState,
            ) {
                DetailScreen(
                    state = detailState,
                    playbackState = detailVm.state,
                    showKey = detailItem?.let { "${it.sourceKey}#${it.id}" }.orEmpty(),
                    onBack = {
                        navForward = false
                        detailVm.close()
                        vodLinkUnderDetail = false
                        page = detailOrigin
                        detailOrigin = Page.Tabs
                    },
                    onRetry = detailVm::retry,
                    onSelectSource = { index -> detailVm.selectSource(index) },
                    onSelectSourceWithProgress = { index, position ->
                        detailVm.selectSource(index, position)
                    },
                    onSelectQuality = detailVm::selectQuality,
                    onSelectEpisode = detailVm::selectEpisode,
                    onPlay = detailVm::play,
                    onRefreshLive = detailVm::refreshLivePlayback,
                    onPreloadProgress = detailVm::onPreloadProgress,
                    onAttachSeamlessDriver = detailVm::attachSeamlessDriver,
                    onAdoptSeamless = detailVm::adoptSeamlessTransition,
                    onRecoverPreload = detailVm::recoverFailedPreload,
                    onAbortQueuedPreload = detailVm::abortQueuedPreload,
                    onEpisodePlaybackReady = detailVm::onEpisodePlaybackReady,
                    preloadStatusProvider = detailVm::preloadStatusText,
                    onPrimeEpisode = { index -> detailVm.play(index, autoplay = false) },
                    onToggleReversed = detailVm::toggleReversed,
                    onToggleEpisodeLayout = detailVm::toggleEpisodeLayout,
                    onToggleSummary = detailVm::toggleSummary,
                    onLoadRecommend = detailVm::loadRecommend,
                    onQuickSearch = detailVm::quickSearchMulti,
                    onQuickSelectSource = detailVm::selectQuickSource,
                    onOpenItem = openItem,
                    isFavorite = detailState.isFavorite,
                    onToggleFavorite = detailVm::toggleFavorite,
                    onOpenVodLink = ::openVodLink,
                )
                if (openingItem != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().statusBarsPadding().align(Alignment.TopCenter))
                }
            }

            Page.ApiList -> WallpaperBackground(Modifier.fillMaxSize()) {
                ApiConfigScreen(
                    onBack = {
                        navForward = false
                        page = Page.Tabs
                    },
                    onApplied = {
                        activity?.let { homeVm.load(it) }
                    },
                )
            }

            Page.LiveConfig -> WallpaperBackground(Modifier.fillMaxSize()) {
                LiveConfigScreen(
                    onBack = {
                        navForward = false
                        page = Page.Tabs
                    },
                    onSaved = {
                        tab = Tab.Channel
                        navForward = false
                        page = Page.Tabs
                    },
                )
            }

            Page.Extension -> {
                val extension = extensionPage?.let { com.github.tvbox.osc.mobile.extension.MobileExtensions.registry.page(it) }
                val close: () -> Unit = {
                    navForward = false
                    page = Page.Tabs
                }
                if (extension == null) LaunchedEffect(Unit) { close() }
                else ExtensionPageHost(extension, close)
            }

            // 主题页不铺壁纸，底色直接展示当前主题
            Page.ThemeSetting -> Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                com.github.tvbox.osc.mobile.ui.settings.ThemeSettingScreen(onBack = {
                    navForward = false
                    page = Page.Tabs
                })
            }


            Page.NavigationSetting -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                com.github.tvbox.osc.mobile.ui.settings.NavigationSettingScreen(
                    items = navigationItems,
                    onBack = { navForward = false; page = Page.Tabs },
                )
            }

            Page.BackupSync -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.settings.BackupSyncScreen(
                    onBack = { navForward = false; page = Page.Tabs },
                    onLocalBackup = backupActions.backup,
                    onLocalRestore = backupActions.restore,
                )
            }

            Page.PlaybackSetting -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.settings.PlaybackSettingScreen(
                    onBack = {
                        navForward = false
                        page = Page.Tabs
                    },
                    onOpenEpisodeRules = {
                        navForward = true
                        page = Page.EpisodeRuleSetting
                    },
                )
            }

            Page.EpisodeRuleSetting -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.settings.EpisodeRuleSettingScreen(onBack = {
                    navForward = false
                    page = Page.PlaybackSetting
                })
            }

            Page.CacheManage -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.settings.CacheManageScreen(
                    onBack = {
                        navForward = false
                        page = Page.Tabs
                    },
                    // 爬虫包清掉后按接口重新拉一遍，不然首页还是旧的 spider
                    onSpiderCleared = { activity?.let { homeVm.load(it, force = true) } },
                )
            }

            Page.LogSettings -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.settings.LogSettingScreen(onBack = {
                    navForward = false
                    page = Page.Tabs
                })
            }

            Page.ParseManage -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.settings.ParseManageScreen(onBack = {
                    // 解析管理只从设置进，返回必须回设置页
                    navForward = false
                    tab = Tab.Settings
                    page = Page.Tabs
                })
            }

            Page.ProxySetting -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.settings.ProxySettingScreen(onBack = {
                    navForward = false
                    tab = Tab.Settings
                    page = Page.Tabs
                })
            }

            Page.DanmakuStyleSetting -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.settings.DanmakuStyleSettingScreen(onBack = {
                    navForward = false
                    page = Page.Tabs
                })
            }

            // 壁纸设置/壁纸库页本体不铺壁纸，仅保持主题底色
            Page.WallpaperSetting -> Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                com.github.tvbox.osc.mobile.ui.settings.WallpaperSettingScreen(
                    onBack = {
                        navForward = false
                        page = Page.Tabs
                    },
                    onOpenLibrary = {
                        navForward = true
                        page = Page.WallpaperLibrary
                    },
                )
            }

            Page.WallpaperLibrary -> Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperLibraryScreen(onBack = {
                    navForward = false
                    page = Page.WallpaperSetting
                })
            }

            Page.NodeWebview -> Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            )

            Page.Search -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.search.SearchScreen(
                    vm = searchVm,
                    onBack = {
                        navForward = false
                        page = Page.Tabs
                    },
                    onOpenItem = openItem,
                )
            }

            Page.SourceFolder -> WallpaperBackground(Modifier.fillMaxSize()) {
                com.github.tvbox.osc.mobile.ui.search.FolderBrowseScreen(
                    state = browseState,
                    onBack = {
                        if (!browseVm.back()) {
                            navForward = false
                            page = browseOrigin
                        }
                    },
                    onRetry = browseVm::retry,
                    onLoadMore = browseVm::loadMore,
                    onOpenItem = { item ->
                        // 文件夹里的文件夹继续往下钻，别重开一层
                        openVodItem(item) { folderItem -> browseVm.openFolder(folderItem) }
                    },
                )
            }

            Page.Favorite -> WallpaperBackground(Modifier.fillMaxSize()) {
                if (LocalThemeConfig.current.uiStyle == UiStyle.MODERN) {
                    com.github.tvbox.osc.mobile.ui.modern.ModernFavoriteScreen(
                        vm = libraryVm,
                        onBack = {
                            navForward = false
                            page = Page.Tabs
                        },
                        onOpenItem = { openLibraryItem(it) },
                    )
                } else {
                    com.github.tvbox.osc.mobile.ui.library.FavoriteScreen(
                        vm = libraryVm,
                        onBack = {
                            navForward = false
                            page = Page.Tabs
                        },
                        onOpenItem = { openLibraryItem(it) },
                    )
                }
            }

            Page.History -> androidx.compose.runtime.key(activeApiUrl) {
                WallpaperBackground(Modifier.fillMaxSize()) {
                    if (LocalThemeConfig.current.uiStyle == UiStyle.MODERN) {
                        com.github.tvbox.osc.mobile.ui.modern.ModernHistoryScreen(
                            vm = libraryVm,
                            historyApi = activeApiUrl.trim(),
                            onBack = {
                                navForward = false
                                page = Page.Tabs
                            },
                            onOpenHistory = { openLibraryItem(it.vodItem, it) },
                        )
                    } else {
                        com.github.tvbox.osc.mobile.ui.library.HistoryScreen(
                            vm = libraryVm,
                            historyApi = activeApiUrl.trim(),
                            onBack = {
                                navForward = false
                                page = Page.Tabs
                            },
                            onOpenHistory = { openLibraryItem(it.vodItem, it) },
                        )
                    }
                    if (libraryRequest != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().statusBarsPadding().align(Alignment.TopCenter))
                    }
                }
            }
        }
            }
        }

        // 悬浮实时日志球：挂在这个根 Box 的最后一个子项，保证盖在任意页面之上；
        // 开关关着时函数内部直接 return，不占用任何测量/绘制开销。
        com.github.tvbox.osc.mobile.ui.settings.FloatingLogOverlayHost(
            onOpenFullLog = {
                navForward = true
                page = Page.LogSettings
            },
        )
    }

    // WebView 独立覆盖在页面层，不参与转场
    if (page == Page.NodeWebview) {
        nodeWebviewUrl?.let { url ->
            com.github.tvbox.osc.mobile.ui.node.NodeWebviewScreen(
                url = url,
                title = nodeWebviewTitle,
                onBack = closeNodeWebview,
            )
        }
    }

    // Show the loading overlay globally, including a fresh application launch.
    // ApiList presents the same dialog for its activation transaction.
    // 冷启动铺着上次的首页时不弹：页面照常可看可滑，点条目会等服务就绪后再打开。
    if (page != Page.ApiList && !homeState.fromSnapshot &&
        (nodeState.phase == com.github.tvbox.osc.mobile.node.NodePhase.Preparing ||
            nodeState.phase == com.github.tvbox.osc.mobile.node.NodePhase.Starting)) {
        com.github.tvbox.osc.mobile.ui.node.NodeLoadingDialog(
            nodeState.step.ifBlank { "正在启动 Node.js 服务..." },
        )
    }

    if (showApiPicker) {
        ApiPickerDialog(
            lines = apiLines,
            activeUrl = activeApiUrl,
            onDismiss = { showApiPicker = false },
            onManage = {
                showApiPicker = false
                apiVm.refresh()
                navForward = true
                page = Page.ApiList
            },
            onSwitch = { line ->
                showApiPicker = false
                activity?.let { act ->
                    apiVm.apply(line, act) {
                        homeVm.load(act)
                        Toast.makeText(context, "已切换到\"${line.name}\"", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onReorder = { reordered -> apiVm.reorderLines(reordered.map { it.raw }) },
            onDelete = { line, deleteFile ->
                activity?.let { act ->
                    val wasActive = line.url == activeApiUrl
                    apiVm.deleteLine(line, act, deleteFile) {
                        if (wasActive) homeVm.load(act, force = true)
                        Toast.makeText(context, if (deleteFile) "已删除「${line.name}」和源文件" else "已删除「${line.name}」，原文件未动", Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
    }

    if (showPush) {
        com.github.tvbox.osc.mobile.ui.push.PushDialog(
            onDismiss = { pendingLocalVideo = null; showPush = false },
            openingLocalVideo = pendingLocalVideo != null,
            onLocalVideo = {
                try {
                    localVideoPicker.launch(arrayOf("video/*"))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "未找到系统文件选择器", Toast.LENGTH_SHORT).show()
                }
            },
            onConfirm = { content ->
                pendingLocalVideo = null
                showPush = false
                playPush(content)
            },
        )
    }

    // 简介超链接的分类列表
    vodLinkCategory?.takeIf { !(vodLinkUnderDetail && page == Page.Detail) }?.let { (sourceKey, span) ->
        com.github.tvbox.osc.mobile.ui.detail.VodLinkCategoryScreen(
            state = vodLinkState,
            onBack = { vodLinkCategory = null; vodLinkUnderDetail = false },
            onRetry = vodLinkVm::retry,
            onLoadMore = vodLinkVm::loadMore,
            onOpenItem = { item ->
                // 列表留着，详情退出时回到这里
                vodLinkUnderDetail = true
                openVodItem(item.copy(sourceKey = item.sourceKey.ifEmpty { sourceKey }))
            },
        )
    }

    com.github.tvbox.osc.mobile.ui.action.ActionDialogHost()
    } // LocalExtensionNavigator
}

@Composable
internal fun ExtensionPageHost(page: ExtensionPage, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalContentColor provides scheme.onBackground) {
        if (page.wallpaper) {
            WallpaperBackground(Modifier.fillMaxSize()) { page.content(onBack) }
        } else {
            Box(Modifier.fillMaxSize().background(scheme.background)) { page.content(onBack) }
        }
    }
}

/** 底部导航：悬浮胶囊，图标 + 文字，选中主色 */
@Composable
private fun BottomNavBar(
    hazeState: HazeState,
    current: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val themeConfig = com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig.current
    if (themeConfig.uiStyle == com.github.tvbox.osc.mobile.ui.theme.UiStyle.MODERN) {
        ModernLiquidNavBar(hazeState, current, themeConfig.navLabels, onSelect, modifier)
        return
    }
    val shape = com.github.tvbox.osc.mobile.ui.theme.themedShape(30.dp)
    // 壁纸模式下玻璃胶囊配色随文字模式反切
    val wallpaperState by com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore.state
        .collectAsStateWithLifecycle()
    val wallpaperActive = wallpaperState.isActive
    val barTint = if (wallpaperActive) {
        if (wallpaperState.useLightText) Color.White.copy(alpha = 0.15f)
        else Color.Black.copy(alpha = 0.21f)
    } else {
        scheme.surface.copy(alpha = 0.70f)
    }
    val inactiveTint = if (wallpaperActive) {
        if (wallpaperState.useLightText) Color.Black.copy(alpha = 0.87f)
        else Color.White.copy(alpha = 0.7f)
    } else {
        scheme.onSurfaceVariant.copy(alpha = 0.6f)
    }

    GlassSurface(
        hazeState = hazeState,
        shape = shape,
        radius = 25.dp,
        tint = barTint,
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(start = 32.dp, end = 32.dp, bottom = 10.dp)
            .height(52.dp)
            .shadow(
                elevation = 16.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.12f),
                spotColor = Color.Black.copy(alpha = 0.2f),
            ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .border(1.dp, scheme.outlineVariant, shape),
        ) {
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 扩展 tab 按扩展自己的条件显示
                val navEntries = visibleTabs()
                navEntries.forEach { entry ->
                    val selected = entry == current
                    val tint = if (selected) scheme.primary else inactiveTint
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                            ) { onSelect(entry) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) entry.activeIcon else entry.icon,
                            contentDescription = entry.label,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                        if (themeConfig.navLabels) {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = entry.label,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = tint,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 现代底栏：液态玻璃胶囊（折射 + 高光，Android 12 以下自动退成磨砂），
 * 选中项下面是一枚跟手滑动的强调色「镜片」（iOS 26 标签栏）。可见 tab 的筛选规则与经典底栏相同。
 */
@Composable
private fun ModernLiquidNavBar(
    hazeState: HazeState,
    current: Tab,
    showLabels: Boolean,
    onSelect: (Tab) -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tones = com.github.tvbox.osc.mobile.ui.theme.LocalAccentTones.current
    val wallpaper by com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore.state.collectAsStateWithLifecycle()
    // 玻璃深浅：壁纸下随文字模式反切（浅字 → 白玻璃深图标），否则跟页面底色
    val glassLight = if (wallpaper.isActive) wallpaper.useLightText else scheme.background.isLightTone()
    val accent = if (glassLight) tones.light else tones.dark
    val idle = if (glassLight) Color.Black.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.7f)
    val shape = RoundedCornerShape(50)
    val entries = visibleTabs()
    val selectedIndex = entries.indexOf(current).coerceAtLeast(0)

    com.github.tvbox.osc.mobile.ui.glass.LiquidGlass(
        hazeState = hazeState,
        shape = shape,
        tint = if (glassLight) Color.White.copy(alpha = 0.5f) else Color(0xFF1C1C1E).copy(alpha = 0.42f),
        specularIntensity = if (glassLight) 0.34f else 0.16f,
        chromaticAberration = 0.12f,
        ambientResponse = if (glassLight) 0.22f else 0.12f,
        light = glassLight,
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
            .height(if (showLabels) 60.dp else 52.dp)
            .shadow(18.dp, shape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.22f)),
    ) {
        // 高光描边由 LiquidGlass 画；内部留 4 给镜片
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {
            val itemWidth = maxWidth / entries.size.coerceAtLeast(1)
            val lensX by androidx.compose.animation.core.animateDpAsState(
                itemWidth * selectedIndex,
                androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 380f),
                label = "navLens",
            )
            Box(
                Modifier
                    .offset(x = lensX)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(accent.copy(alpha = if (glassLight) 0.14f else 0.24f))
                    .border(0.6.dp, Color.White.copy(alpha = if (glassLight) 0.6f else 0.16f), shape),
            )
            Row(Modifier.fillMaxSize()) {
                entries.forEach { entry ->
                    val selected = entry == current
                    LiquidNavItem(
                        entry = entry,
                        selected = selected,
                        tint = if (selected) accent else idle,
                        showLabel = showLabels,
                        onClick = { onSelect(entry) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun Color.isLightTone(): Boolean = (red + green + blue) / 3f >= 0.5f

/** 横屏侧边导航宽度（不含左侧安全区） */
private val NavRailWidth = 76.dp

/** 底栏/侧栏共用的可见 Tab：扩展 tab 按扩展自己的条件显示 */
private fun visibleTabs(): List<Tab> = Tab.all.filter {
    it.extension?.let { ext -> runCatching { ext.visible() }.getOrDefault(false) } ?: true
}

/**
 * 横屏导航：左侧竖向玻璃胶囊，项目和底栏一致。手机横放高度很矮，
 * 胶囊高度随内容、放不下时可滚动；配色规则沿用两套底栏（现代=液态玻璃，经典=磨砂玻璃）。
 */
@Composable
private fun SideNavRail(
    hazeState: HazeState,
    current: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val themeConfig = com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig.current
    val modern = themeConfig.uiStyle == com.github.tvbox.osc.mobile.ui.theme.UiStyle.MODERN
    val tones = com.github.tvbox.osc.mobile.ui.theme.LocalAccentTones.current
    val wallpaper by com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore.state.collectAsStateWithLifecycle()
    val entries = visibleTabs()
    val shape = if (modern) RoundedCornerShape(50) else com.github.tvbox.osc.mobile.ui.theme.themedShape(30.dp)
    val showLabels = themeConfig.navLabels

    // 选中色/未选中色：现代按玻璃深浅取强调色，经典沿用底栏的壁纸反切规则
    val glassLight = if (wallpaper.isActive) wallpaper.useLightText else scheme.background.isLightTone()
    val accent = if (modern) (if (glassLight) tones.light else tones.dark) else scheme.primary
    val idle = when {
        modern -> if (glassLight) Color.Black.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.7f)
        wallpaper.isActive -> if (wallpaper.useLightText) Color.Black.copy(alpha = 0.87f) else Color.White.copy(alpha = 0.7f)
        else -> scheme.onSurfaceVariant.copy(alpha = 0.6f)
    }
    val railModifier = modifier
        .windowInsetsPadding(
            WindowInsets.displayCutout.union(WindowInsets.navigationBarsIgnoringVisibility).only(WindowInsetsSides.Start),
        )
        .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility)
        .padding(start = 10.dp, top = 8.dp, bottom = 8.dp)
        .width(NavRailWidth - 18.dp)
        .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.2f))

    val items: @Composable () -> Unit = {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp, horizontal = 5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            entries.forEach { entry ->
                val selected = entry == current
                val tint = if (selected) accent else idle
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(if (modern) 22.dp else 16.dp))
                        .background(if (selected) accent.copy(alpha = if (glassLight) 0.14f else 0.22f) else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(entry) }
                        .padding(vertical = if (showLabels) 8.dp else 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = if (selected) entry.activeIcon else entry.icon,
                        contentDescription = entry.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    if (showLabels) {
                        Text(
                            text = entry.label,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = tint,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }
        }
    }

    if (modern) {
        com.github.tvbox.osc.mobile.ui.glass.LiquidGlass(
            hazeState = hazeState,
            shape = shape,
            tint = if (glassLight) Color.White.copy(alpha = 0.5f) else Color(0xFF1C1C1E).copy(alpha = 0.42f),
            specularIntensity = if (glassLight) 0.34f else 0.16f,
            chromaticAberration = 0.12f,
            ambientResponse = if (glassLight) 0.22f else 0.12f,
            light = glassLight,
            modifier = railModifier,
        ) { items() }
    } else {
        val barTint = if (wallpaper.isActive) {
            if (wallpaper.useLightText) Color.White.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.21f)
        } else {
            scheme.surface.copy(alpha = 0.70f)
        }
        GlassSurface(
            hazeState = hazeState,
            shape = shape,
            radius = 25.dp,
            tint = barTint,
            modifier = railModifier,
        ) {
            Box(Modifier.border(1.dp, scheme.outlineVariant, shape)) { items() }
        }
    }
}

/** 底栏单项：图标 + 文字，点中时弹一下 */
@Composable
private fun LiquidNavItem(entry: Tab, selected: Boolean, tint: Color, showLabel: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (selected) 1f else 0.92f,
        androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 420f),
        label = "navScale",
    )
    Box(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = if (selected) entry.activeIcon else entry.icon,
                contentDescription = entry.label,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
            if (showLabel) {
                Text(
                    text = entry.label,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = tint,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

