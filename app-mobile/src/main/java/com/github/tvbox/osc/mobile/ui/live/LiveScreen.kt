package com.github.tvbox.osc.mobile.ui.live

import com.github.tvbox.osc.mobile.ui.adaptive.releaseOrientation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.tvbox.osc.mobile.data.live.LiveConfigStore
import com.github.tvbox.osc.mobile.data.live.LiveUiState
import com.github.tvbox.osc.mobile.data.live.LiveViewModel
import com.github.tvbox.osc.mobile.ui.player.BackgroundPlaybackService
import com.github.tvbox.osc.mobile.ui.player.PlaybackPrefs
import com.github.tvbox.osc.mobile.ui.theme.SystemBarIconClaim
import com.github.tvbox.osc.mobile.ui.theme.isDarkTone
import com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore
import com.github.tvbox.osc.mobile.ui.wallpaper.isActive
import com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay
import com.github.tvbox.osc.mobile.ui.wallpaper.wallpaperCardBorder
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map

private enum class LiveSheet { None, Lines, Configs, Settings }

/** 频道 Tab：竖屏播放器 + 正在播卡片 + 频道/节目单；点全屏横屏铺满 */
@Composable
fun LiveScreen(
    onFullscreenChanged: (Boolean) -> Unit = {},
    onOpenConfig: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.liveActivity() }
    val vm: LiveViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val revision by LiveConfigStore.revision.collectAsStateWithLifecycle()
    val wallpaper by WallpaperStore.state.collectAsStateWithLifecycle()
    val wallpaperActive = wallpaper.isActive
    val player = remember(context) { LivePlayer(context) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var pip by remember { mutableStateOf(false) }
    // 0 横屏，1 竖屏全屏
    var portraitFull by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(LiveSheet.None) }
    var showCast by remember { mutableStateOf(false) }
    var unlockGroup by remember { mutableStateOf<Int?>(null) }
    var page by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(revision) { vm.ensureLoaded() }

    DisposableEffect(player) {
        Hawk.put(HawkConfig.PLAYER_IS_LIVE, true)
        player.onStall = { wasPlaying -> vm.onPlaybackStalled(wasPlaying) }
        player.onStarted = { vm.onPlaybackStarted() }
        onDispose {
            Hawk.put(HawkConfig.PLAYER_IS_LIVE, false)
            BackgroundPlaybackService.disable(context, player)
            player.release()
        }
    }
    // 每次重新加载配置后 playerType / 比例可能变了，先套内核，套完把正在播的地址接回去
    LaunchedEffect(state.groups) {
        if (state.groups.isEmpty()) return@LaunchedEffect
        val pb = state.playback
        player.applyConfig()
        if (pb != null && player.hasSource && !pb.switchDecoder) player.play(pb.url, pb.headers)
    }
    // 直接收集播放请求，确保 Activity 停止重组后通知切台及断线重连仍会应用到播放器。
    LaunchedEffect(player, vm) {
        vm.state.map { it.playback }.distinctUntilChangedBy { it?.token }.collect { pb ->
            if (pb == null) {
                player.stop()
            } else if (pb.switchDecoder) {
                if (!player.switchDecoderAndReplay()) vm.onPlaybackStalled()
            } else {
                player.play(pb.url, pb.headers)
            }
        }
    }

    val backgroundPlayback = PlaybackPrefs.backgroundPlay
    val shouldRunBackgroundService = backgroundPlayback && state.playback != null && !state.loading && state.revision == revision
    DisposableEffect(player, shouldRunBackgroundService) {
        if (shouldRunBackgroundService) {
            BackgroundPlaybackService.enable(
                context,
                player,
                title = {
                    val current = vm.state.value
                    listOfNotNull(current.channel?.name, current.currentProgram()?.title)
                        .filter { it.isNotBlank() }.joinToString(" · ")
                },
                previous = vm::previousChannel,
                next = vm::nextChannel,
            )
        } else {
            BackgroundPlaybackService.disable(context, player)
        }
        onDispose { BackgroundPlaybackService.disable(context, player) }
    }

    // 后台播放和小窗共用同一开关策略；仅恢复生命周期主动暂停的播放。
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> player.onBackground(
                    keepPlaying = PlaybackPrefs.backgroundPlay || activity?.isInPictureInPictureMode == true ||
                        com.github.tvbox.osc.mobile.ui.player.PipController.inPip,
                )
                Lifecycle.Event.ON_START -> player.onForeground()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(activity, com.github.tvbox.osc.mobile.ui.player.PipController.inPip) {
        while (true) {
            val inPip = com.github.tvbox.osc.mobile.ui.player.PipController.inPip ||
                activity?.isInPictureInPictureMode == true
            if (inPip != pip) pip = inPip
            delay(300)
        }
    }
    // 小窗按钮：上一台 / 播放暂停 / 下一台；自动画中画同样生效
    val pipTarget = remember(player) {
        com.github.tvbox.osc.mobile.ui.player.PipController.Target(
            aspect = { player.videoAspect },
            playing = { player.playing },
            hasPrev = { vm.canPrevious },
            hasNext = { vm.canNext },
            onToggle = { player.togglePlay() },
            onPrev = { vm.previousChannel() },
            onNext = { vm.nextChannel() },
            sourceView = { player.host },
        )
    }
    DisposableEffect(pipTarget) {
        com.github.tvbox.osc.mobile.ui.player.PipController.register(pipTarget)
        onDispose { com.github.tvbox.osc.mobile.ui.player.PipController.unregister(pipTarget) }
    }
    LaunchedEffect(pipTarget, player.playing, player.videoAspect, state.playback?.token) {
        com.github.tvbox.osc.mobile.ui.player.PipController.refresh()
    }

    val immersive = fullscreen || pip
    LaunchedEffect(immersive) { onFullscreenChanged(immersive) }
    LaunchedEffect(fullscreen, portraitFull) {
        val act = activity ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
        if (fullscreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            act.requestedOrientation = if (portraitFull) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            act.releaseOrientation()
            portraitFull = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            onFullscreenChanged(false)
            activity?.let {
                WindowCompat.getInsetsController(it.window, it.window.decorView).show(WindowInsetsCompat.Type.systemBars())
                it.releaseOrientation()
            }
        }
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }

    val currentState by rememberUpdatedState(state)
    val askUnlockOrBrowse: (Int) -> Unit = { index ->
        if (currentState.isLocked(index)) unlockGroup = index
        vm.browseGroup(index)
    }
    val copyUrl: () -> Unit = {
        val url = currentState.playback?.url.orEmpty()
        if (url.isNotBlank()) {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                ?.setPrimaryClip(ClipData.newPlainText("live", url))
            Toast.makeText(context, "播放地址已复制", Toast.LENGTH_SHORT).show()
        }
    }
    val settingsContent: @Composable (LivePalette) -> Unit = { palette ->
        var timeout by remember { mutableIntStateOf(Hawk.get(HawkConfig.LIVE_CONNECT_TIMEOUT, 1)) }
        LiveSettingsContent(
            model = LiveSettingsModel(
                scale = player.scale,
                decoder = player.decoder,
                timeout = timeout,
                speed = player.speed,
                showSpeed = state.replay != null,
                url = state.playback?.url.orEmpty(),
            ),
            palette = palette,
            onScale = player::changeScale,
            onDecoder = player::changeDecoder,
            onTimeout = {
                timeout = it
                Hawk.put(HawkConfig.LIVE_CONNECT_TIMEOUT, it)
            },
            onSpeed = player::changeSpeed,
            onCopyUrl = copyUrl,
        )
    }
    val actions = LiveActions(
        toggleFullscreen = { fullscreen = !fullscreen },
        browseGroup = askUnlockOrBrowse,
        selectChannel = vm::selectChannel,
        toggleFavorite = vm::toggleFavorite,
        selectLine = vm::selectLine,
        previous = vm::previousChannel,
        next = vm::nextChannel,
        canPrevious = { vm.canPrevious },
        canNext = { vm.canNext },
        replay = { program ->
            vm.playReplay(program)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                ?: Toast.makeText(context, "开始回看：${program.title}", Toast.LENGTH_SHORT).show()
        },
        replayReason = vm::replayUnsupportedReason,
        selectEpgDay = vm::selectEpgDay,
        resumeLive = {
            vm.resumeLive()
            Toast.makeText(context, "已返回直播", Toast.LENGTH_SHORT).show()
        },
        retry = vm::retry,
        toggleDarkLogo = vm::toggleDarkLogo,
        openLines = { sheet = LiveSheet.Lines },
        rotate = { portraitFull = !portraitFull },
        settings = settingsContent,
    )

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val statusBarBg = MaterialTheme.colorScheme.background
    val showPlayer = state.hasConfig && (state.hasData || state.playback != null)
    // 播放器顶在状态栏下，非壁纸模式下状态栏随主题底色并匹配图标明暗
    if (!wallpaperActive && !immersive && state.hasConfig && (showPlayer || state.loading)) {
        SystemBarIconClaim(lightIcons = statusBarBg.isDarkTone())
    }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        // 横屏（非全屏）：左边播放器 + 正在播，右边频道/节目单；让出左侧导航栏与右侧安全区
        val railInset = com.github.tvbox.osc.mobile.ui.adaptive.LocalNavRailInset.current
        val endInset = com.github.tvbox.osc.mobile.ui.adaptive.safeEndInset()
        val startInset = if (railInset > 0.dp) railInset else com.github.tvbox.osc.mobile.ui.adaptive.safeStartInset()
        val split = maxWidth > maxHeight && maxWidth >= 560.dp
        val usableWidth = maxWidth - startInset - endInset
        // 播放器宽度：最多占 60%，并保证下面还放得下一行「正在播」
        val leftWidth = if (split) {
            minOf(usableWidth * 0.6f, (maxHeight - statusTop - 64.dp) * 16f / 9f).coerceAtLeast(240.dp)
        } else {
            0.dp
        }
        if (!immersive) {
            val pagePadding = Modifier.padding(start = startInset, end = endInset)
            when {
                !state.hasConfig -> EmptyState(
                    icon = Icons.Rounded.LiveTv,
                    title = "还没有直播源",
                    subtitle = "支持 TVBox 直播配置、m3u / txt 订阅和本地文件",
                    action = "添加直播源",
                    onAction = onOpenConfig,
                    modifier = pagePadding.padding(top = statusTop),
                )
                !state.hasData && state.loading -> Box(pagePadding) {
                    LoadingSkeleton(statusTop, state.configName, wallpaperActive)
                }
                !state.hasData && state.error.isNotEmpty() -> EmptyState(
                    icon = Icons.Rounded.CloudOff,
                    title = "直播源加载失败",
                    subtitle = state.error,
                    action = "重新加载",
                    onAction = { vm.load(force = true) },
                    secondary = "切换直播源" to { sheet = LiveSheet.Configs },
                    modifier = pagePadding.padding(top = statusTop),
                )
                else -> Column(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(statusTop)
                            .then(if (wallpaperActive) Modifier else Modifier.background(statusBarBg)),
                    )
                    val strip: @Composable () -> Unit = {
                        ChannelStrip(
                            state = state,
                            player = player,
                            onLines = { sheet = LiveSheet.Lines },
                            onSettings = { sheet = LiveSheet.Settings },
                            onPrograms = { page = 1 },
                            onResumeLive = actions.resumeLive,
                        )
                    }
                    val browser: @Composable (Modifier) -> Unit = { modifier ->
                        BrowserPanel(
                            state = state,
                            page = page,
                            onPage = { page = it },
                            actions = actions,
                            onConfigs = { sheet = LiveSheet.Configs },
                            onRefresh = { vm.load(force = true) },
                            onManage = onOpenConfig,
                            modifier = modifier,
                        )
                    }
                    if (split) {
                        Row(Modifier.fillMaxSize().then(pagePadding)) {
                            Column(
                                Modifier
                                    .width(leftWidth)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.surfaceContainer),
                            ) {
                                // 播放器叠在这块占位上，全屏时同一个节点直接铺满，切换不重建画面
                                Spacer(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                                strip()
                            }
                            Box(
                                Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            )
                            browser(Modifier.weight(1f).fillMaxHeight())
                        }
                    } else {
                        Column(Modifier.fillMaxSize().then(pagePadding)) {
                            // 播放器叠在这块占位上，全屏时同一个节点直接铺满，切换不重建画面
                            Spacer(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                            strip()
                            browser(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (showPlayer) {
            LivePlayerView(
                player = player,
                state = state,
                fullscreen = immersive,
                pip = pip,
                actions = actions,
                onOpenCast = { showCast = true },
                modifier = when {
                    immersive -> Modifier.fillMaxSize()
                    split -> Modifier
                        .padding(start = startInset, top = statusTop)
                        .width(leftWidth)
                        .aspectRatio(16f / 9f)
                    else -> Modifier
                        .padding(start = startInset, top = statusTop, end = endInset)
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                },
            )
        }
    }

    if (sheet != LiveSheet.None && !immersive) {
        LiveBottomSheet(
            sheet = sheet,
            state = state,
            onDismiss = { sheet = LiveSheet.None },
            onSelectLine = {
                vm.selectLine(it)
                sheet = LiveSheet.None
            },
            onSelectConfig = {
                vm.selectConfig(it)
                sheet = LiveSheet.None
            },
            onSelectVariant = {
                vm.selectVariant(it)
                sheet = LiveSheet.None
            },
            onManage = {
                sheet = LiveSheet.None
                onOpenConfig()
            },
            settings = { settingsContent(themePalette()) },
        )
    }
    // 投屏面板：与点播统一用 PlayerPanel 外壳（竖屏底部升起 / 横屏右侧抽屉），
    // 渲染在页面顶层而非播放器容器里，非全屏也是整屏浮层，不会缩在播放器内部
    if (showCast) {
        com.github.tvbox.osc.mobile.ui.player.PlayerPanel(
            title = "投屏",
            onDismiss = { showCast = false },
        ) {
            com.github.tvbox.osc.mobile.ui.player.CastSheetContent(
                title = state.channel?.name.orEmpty().ifBlank { "直播" },
                videoProvider = { player.castVideo(state.channel?.name.orEmpty()) },
            )
        }
    }
    unlockGroup?.let { index ->
        PasswordDialog(
            groupName = state.groups.getOrNull(index)?.name.orEmpty(),
            onDismiss = { unlockGroup = null },
            onConfirm = { pwd ->
                if (vm.unlock(index, pwd)) {
                    unlockGroup = null
                    true
                } else false
            },
        )
    }
}

/** 底部悬浮导航胶囊让位 */
private val NAV_CLEARANCE = 112.dp

// ---------------------------------------------------------------- 正在播

/**
 * 播放器下的一行频道信息：台标 + 频道名 + 当前节目，右侧线路 / 设置；
 * 底边细线是当前节目的播出进度。点整行切到节目单。
 */
@Composable
private fun ChannelStrip(
    state: LiveUiState,
    player: LivePlayer,
    onLines: () -> Unit,
    onSettings: () -> Unit,
    onPrograms: () -> Unit,
    onResumeLive: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val channel = state.channel
    val replay = state.replay
    val program = replay ?: state.currentProgram()
    var now by remember { mutableStateOf(java.util.Date()) }
    LaunchedEffect(program) {
        while (true) {
            now = java.util.Date()
            delay(30_000)
        }
    }
    Column(Modifier.fillMaxWidth().background(scheme.surfaceContainer)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onPrograms)
                .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogo(state.logo, channel?.name.orEmpty(), 34.dp, state.darkLogo)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        channel?.name ?: "正在载入频道…",
                        color = scheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (state.supportsCatchup && replay == null) {
                        Spacer(Modifier.width(6.dp))
                        TinyTag("可回看")
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        replay != null -> "回看 · ${replay.timeRange()} ${replay.title}"
                        program != null -> "${program.title} · ${program.timeRange()}"
                        state.epgLoading -> "节目单加载中…"
                        else -> listOfNotNull(state.playingGroup?.name, player.videoSize.ifEmpty { null }).joinToString(" · ")
                    },
                    color = scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            if (replay != null) {
                StripChip("返回直播", Icons.Rounded.LiveTv, highlighted = true, onClick = onResumeLive)
            } else if (state.lineCount > 1) {
                StripChip("线路 ${state.playLine + 1}/${state.lineCount}", Icons.AutoMirrored.Rounded.AltRoute, onClick = onLines)
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onSettings),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Tune, "播放设置", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        val progress = if (replay == null) program?.progress(now) else null
        Box(Modifier.fillMaxWidth().height(2.dp).background(scheme.outlineVariant.copy(alpha = 0.5f))) {
            if (progress != null) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(scheme.primary))
            }
        }
    }
}

@Composable
private fun StripChip(label: String, icon: ImageVector, highlighted: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val color = if (highlighted) scheme.primary else scheme.onSurface
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (highlighted) scheme.primary.copy(alpha = 0.12f) else scheme.surfaceVariant.copy(alpha = 0.8f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// ---------------------------------------------------------------- 频道 / 节目单

/** 频道 / 节目单切换栏，右侧收纳直播源切换、刷新、配置入口 */
@Composable
private fun BrowserPanel(
    state: LiveUiState,
    page: Int,
    onPage: (Int) -> Unit,
    actions: LiveActions,
    onConfigs: () -> Unit,
    onRefresh: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = themePalette()
    Column(modifier.fillMaxWidth().background(scheme.surfaceContainer)) {
        Row(
            Modifier.fillMaxWidth().height(46.dp).padding(start = 4.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SegmentTab("频道", page == 0) { onPage(0) }
            SegmentTab("节目单", page == 1) { onPage(1) }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .widthIn(max = 150.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onConfigs)
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    listOfNotNull(
                        state.configName.ifBlank { null },
                        state.variants.getOrNull(state.variantIndex)?.takeIf { state.variants.size > 1 },
                    ).joinToString(" · ").ifBlank { "直播源" },
                    color = scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(Icons.Rounded.ExpandMore, "切换直播源", tint = scheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
            PanelIcon(Icons.Rounded.Refresh, "刷新", onRefresh)
            PanelIcon(Icons.Rounded.Settings, "直播配置", onManage)
        }
        Box(Modifier.fillMaxWidth().height(1.dp)) {
            Box(Modifier.fillMaxSize().background(scheme.outlineVariant.copy(alpha = 0.6f)))
            if (state.loading) {
                LinearProgressIndicator(Modifier.fillMaxSize(), color = scheme.primary, trackColor = Color.Transparent)
            }
        }
        AnimatedContent(
            targetState = page,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "livePage",
            modifier = Modifier.weight(1f),
        ) { p ->
            if (p == 0) {
                ChannelBrowser(
                    state = state,
                    palette = palette,
                    onBrowseGroup = actions.browseGroup,
                    onSelectChannel = actions.selectChannel,
                    onToggleFavorite = actions.toggleFavorite,
                    modifier = Modifier.fillMaxSize(),
                    bottomPadding = com.github.tvbox.osc.mobile.ui.adaptive.bottomNavClearance(NAV_CLEARANCE),
                )
            } else {
                ProgramList(
                    state = state,
                    palette = palette,
                    replayReason = actions.replayReason,
                    onReplay = actions.replay,
                    onResumeLive = actions.resumeLive,
                    onSelectDay = actions.selectEpgDay,
                    modifier = Modifier.fillMaxSize(),
                    bottomPadding = com.github.tvbox.osc.mobile.ui.adaptive.bottomNavClearance(NAV_CLEARANCE),
                )
            }
        }
    }
}

@Composable
private fun PanelIcon(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun SegmentTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val width by animateDpAsState(if (selected) 16.dp else 0.dp, label = "seg")
    val color by animateColorAsState(if (selected) scheme.onSurface else scheme.onSurfaceVariant, label = "segc")
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = color, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        Spacer(Modifier.height(3.dp))
        Box(Modifier.width(width).height(3.dp).clip(RoundedCornerShape(2.dp)).background(scheme.primary))
    }
}

// ---------------------------------------------------------------- 空态 / 骨架

@Composable
private fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    action: String,
    onAction: () -> Unit,
    secondary: Pair<String, () -> Unit>? = null,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxSize().padding(horizontal = 32.dp).padding(bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(76.dp).clip(RoundedCornerShape(24.dp)).background(scheme.primaryContainer.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = scheme.primary, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(title, color = scheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, color = scheme.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 19.sp)
        Spacer(Modifier.height(22.dp))
        Text(
            action,
            color = scheme.onPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(scheme.primary)
                .clickable(onClick = onAction)
                .padding(horizontal = 28.dp, vertical = 11.dp),
        )
        if (secondary != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                secondary.first,
                color = scheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable(onClick = secondary.second).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun LoadingSkeleton(statusTop: Dp, configName: String, wallpaperActive: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val block = scheme.onSurface.copy(alpha = 0.06f)
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(statusTop)
                .then(if (wallpaperActive) Modifier else Modifier.background(scheme.background)),
        )
        // 横屏时 16:9 占位按屏高收窄，不顶出屏幕
        val landscape = com.github.tvbox.osc.mobile.ui.adaptive.windowLayout().landscape
        Box(
            Modifier
                .then(if (landscape) Modifier.fillMaxWidth(0.6f) else Modifier.fillMaxWidth())
                .aspectRatio(16f / 9f)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(Modifier.size(26.dp), color = Color.White.copy(alpha = 0.8f), strokeWidth = 2.4.dp)
                Spacer(Modifier.height(10.dp))
                Text(
                    if (configName.isNotBlank()) "正在加载「$configName」" else "正在加载直播源…",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                )
            }
        }
        Column(Modifier.fillMaxSize().background(scheme.surfaceContainer).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp, 34.dp).clip(RoundedCornerShape(9.dp)).background(block))
                Spacer(Modifier.width(10.dp))
                Column {
                    Box(Modifier.size(120.dp, 15.dp).clip(RoundedCornerShape(6.dp)).background(block))
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.size(180.dp, 11.dp).clip(RoundedCornerShape(6.dp)).background(block))
                }
            }
            Spacer(Modifier.height(22.dp))
            repeat(8) {
                Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp, 20.dp).clip(RoundedCornerShape(6.dp)).background(block))
                    Spacer(Modifier.width(20.dp))
                    Box(Modifier.size(46.dp, 32.dp).clip(RoundedCornerShape(8.dp)).background(block))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f).height(15.dp).clip(RoundedCornerShape(6.dp)).background(block))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 底部弹层

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveBottomSheet(
    sheet: LiveSheet,
    state: LiveUiState,
    onDismiss: () -> Unit,
    onSelectLine: (Int) -> Unit,
    onSelectConfig: (String) -> Unit,
    onSelectVariant: (Int) -> Unit,
    onManage: () -> Unit,
    settings: @Composable () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxHeight = com.github.tvbox.osc.mobile.ui.adaptive.adaptiveSheetHeight(0.72f)
    BaseThemeOverlay {
        val scheme = MaterialTheme.colorScheme
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = scheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).navigationBarsPadding()) {
                when (sheet) {
                    LiveSheet.Lines -> {
                        SheetTitle("切换线路", state.channel?.name.orEmpty())
                        LineList(state, themePalette(), onSelectLine, Modifier.fillMaxWidth())
                    }
                    LiveSheet.Settings -> {
                        SheetTitle("播放设置", state.channel?.name.orEmpty())
                        Column(Modifier.verticalScroll(rememberScrollState())) { settings() }
                    }
                    LiveSheet.Configs -> ConfigSwitcher(state, onSelectConfig, onSelectVariant, onManage)
                    LiveSheet.None -> Unit
                }
            }
        }
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String, trailing: (@Composable () -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = scheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = scheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun ConfigSwitcher(
    state: LiveUiState,
    onSelectConfig: (String) -> Unit,
    onSelectVariant: (Int) -> Unit,
    onManage: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val configs by LiveConfigStore.configs.collectAsStateWithLifecycle()
    val currentId by LiveConfigStore.currentId.collectAsStateWithLifecycle()
    SheetTitle("切换直播源", "当前：${state.configName}") {
        TextButton(onClick = onManage) {
            Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("管理")
        }
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.variants.size > 1) {
            item {
                Text("子配置", color = scheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
            }
            items(state.variants.size) { i ->
                ConfigRow(
                    icon = Icons.AutoMirrored.Rounded.AltRoute,
                    title = state.variants[i],
                    subtitle = "lives[$i]",
                    current = i == state.variantIndex,
                    pending = false,
                    onClick = { onSelectVariant(i) },
                )
            }
            item {
                Text("直播源", color = scheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
            }
        }
        if (configs.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("还没有直播源", color = scheme.outline, fontSize = 13.sp)
                }
            }
        }
        items(configs, key = { it.id }) { entry ->
            ConfigRow(
                icon = if (entry.isLocal) Icons.Rounded.Folder else Icons.Rounded.Language,
                title = entry.name,
                subtitle = "${entry.sourceTag} · ${entry.formatTag}",
                current = entry.id == currentId,
                pending = state.loading && entry.id == state.pendingConfigId,
                onClick = { onSelectConfig(entry.id) },
            )
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(14.dp))
                    .clickable(onClick = onManage)
                    .padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("添加直播源", color = scheme.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ConfigRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    current: Boolean,
    pending: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (current) scheme.primary.copy(alpha = 0.10f) else scheme.surfaceVariant.copy(alpha = 0.5f))
            .then(if (current) Modifier.border(1.dp, scheme.primary.copy(alpha = 0.5f), RoundedCornerShape(14.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(if (current) scheme.primary else scheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (current) scheme.onPrimary else scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (current) scheme.primary else scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = scheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
        }
        when {
            pending -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            current -> Icon(Icons.Rounded.CheckCircle, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
        }
    }
}

// ---------------------------------------------------------------- 密码

@Composable
private fun PasswordDialog(groupName: String, onDismiss: () -> Unit, onConfirm: (String) -> Boolean) {
    var value by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    BaseThemeOverlay {
        val scheme = MaterialTheme.colorScheme
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = scheme.surface,
            title = { Text("解锁 $groupName", color = scheme.onSurface) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        wrong = false
                    },
                    singleLine = true,
                    isError = wrong,
                    label = { Text("分组密码") },
                    supportingText = if (wrong) ({ Text("密码不正确") }) else null,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = { if (!onConfirm(value)) wrong = true }) { Text("解锁") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        )
    }
}
