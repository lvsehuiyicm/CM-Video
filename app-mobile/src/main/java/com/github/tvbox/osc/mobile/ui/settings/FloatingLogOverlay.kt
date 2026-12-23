package com.github.tvbox.osc.mobile.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * 悬浮实时日志：开关打开后，一个可拖动的悬浮球常驻在 App 最上层，点开弹出一个按来源分类、
 * 实时滚动的日志小窗，不用来回切换到「日志与诊断」页就能边操作边看。
 *
 * 挂载点很关键：FloatingLogOverlayHost() 是在 MobileRoot() 根 Box 的最后一个子项里调用的，
 * 这个 Box 本身已经把「当前页面」画在下面，悬浮球作为最后一个
 * 子项自然盖在这一切之上；真正的系统弹窗（AlertDialog/Dialog 等）在 MobileRoot 里是在这个
 * Box 外面单独声明的，依然会盖在悬浮球上面——这是预期行为，就像任何悬浮窗被系统对话框遮挡一样。
 *
 * 面板固定用深色「控制台」配色，不跟随当前页面的主题/壁纸：悬浮窗要盖在任意颜色的内容上面
 * （播放器、壁纸、浅色页面……），用页面自己的主题色会在某些背景上完全看不清，固定深色才是
 * 专业诊断工具（Chrome DevTools、Android Profiler 悬浮层）通行的做法。
 */

private val ConsolePanelBg = Color(0xF20E1014)
private val ConsoleCardBg = Color(0x14FFFFFF)
private val ConsoleBorder = Color(0x1FFFFFFF)
private val ConsoleTextPrimary = Color(0xFFE7EAF0)
private val ConsoleTextSecondary = Color(0xFF9AA3B2)
private val ConsoleAccent = Color(0xFF34D399)

@Composable
fun FloatingLogOverlayHost(onOpenFullLog: () -> Unit) {
    val overlayEnabled by DiagnosticLogSettings.overlayEnabled.collectAsStateWithLifecycle()
    if (!overlayEnabled) return

    DisposableEffect(Unit) {
        DiagnosticLogSettings.ensureLiveListener()
        onDispose {}
    }

    val verbose by DiagnosticLogSettings.verbose.collectAsStateWithLifecycle()
    val lines by DiagnosticLogSettings.liveLines.collectAsStateWithLifecycle()
    val entries = remember(lines) { lines.map(::parseRuntimeEntry) }

    var expanded by rememberSaveable { mutableStateOf(false) }
    var xFraction by rememberSaveable { mutableFloatStateOf(1f) }
    var yFraction by rememberSaveable { mutableFloatStateOf(0.36f) }
    var dragging by remember { mutableStateOf(false) }
    var idle by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }

    // 用「最后一次打开面板时看到的最新一条」而不是数量差来算未读：环形缓冲区满了之后
    // entries.size 会卡在上限不再增长，纯比较数量会在那之后永远算出 0 条未读。
    var lastSeenRaw by rememberSaveable { mutableStateOf<String?>(null) }
    val unseenCount = remember(entries, lastSeenRaw) {
        val marker = lastSeenRaw
        when {
            marker == null -> 0
            else -> {
                val idx = entries.indexOfLast { it.raw == marker }
                if (idx < 0) entries.size else (entries.size - idx - 1)
            }
        }
    }
    LaunchedEffect(expanded) {
        if (expanded) lastSeenRaw = entries.lastOrNull()?.raw ?: lastSeenRaw
    }

    LaunchedEffect(interaction, expanded, dragging) {
        idle = false
        if (!expanded && !dragging) {
            kotlinx.coroutines.delay(3200)
            idle = true
        }
    }
    BackHandler(enabled = expanded) { expanded = false }

    val ballAlpha by animateFloatAsState(if (idle) 0.52f else 1f, tween(260), label = "floatingLogAlpha")

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val ballSize = 56.dp
        val ballPx = with(density) { ballSize.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val maxX = (widthPx - ballPx).coerceAtLeast(0f)
        val maxY = (heightPx - ballPx).coerceAtLeast(0f)
        val ballX by animateFloatAsState(
            targetValue = xFraction.coerceIn(0f, 1f) * maxX,
            animationSpec = if (dragging) snap() else spring(dampingRatio = 0.82f, stiffness = 600f),
            label = "floatingLogBallX",
        )
        val ballY = yFraction.coerceIn(0f, 1f) * maxY

        // 面板展开时，点击球和面板之外的任何地方收起——和网页悬浮球菜单的手感一致
        if (expanded) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { expanded = false } },
            )
        }

        FloatingLogBall(
            modifier = Modifier.offset { IntOffset(ballX.roundToInt(), ballY.roundToInt()) },
            size = ballSize,
            alpha = ballAlpha,
            live = verbose,
            unseenCount = if (expanded) 0 else unseenCount,
            onDragStart = {
                if (maxX > 0f) xFraction = ballX / maxX
                dragging = true
                expanded = false
                interaction++
            },
            onDrag = { amount ->
                if (maxX > 0f) xFraction = (xFraction + amount.x / maxX).coerceIn(0f, 1f)
                if (maxY > 0f) yFraction = (yFraction + amount.y / maxY).coerceIn(0f, 1f)
            },
            onDragEnd = {
                xFraction = if (xFraction < 0.5f) 0f else 1f
                dragging = false
                interaction++
            },
            onClick = {
                expanded = !expanded
                interaction++
            },
        )

        if (expanded) {
            // 真正的「悬浮小窗」要让屏幕两侧都留出对称的呼吸空间：面板宽度按两侧各留
            // marginDp 来算，定位时也用同一个 marginPx 做下限/上限夹紧——不管面板最终
            // 贴在球所在的哪一侧，两边的留白都一样多，不会一边贴到屏幕边缘、一边空出一大块。
            // 水平方向直接居中：按球的位置贴边会在屏幕比面板宽出不少时把多出来的空间全部
            // 堆到一侧（哪怕做了下限/上限夹紧，夹到边界后另一侧依然偏多），居中才能保证
            // 两侧留白永远相等。
            val marginDp = 16.dp
            val marginPx = with(density) { marginDp.toPx() }
            val panelWidth = minOf(320.dp, maxWidth - marginDp * 2)
            val panelHeight = minOf(480.dp, maxHeight - 32.dp)
            val panelWidthPx = with(density) { panelWidth.toPx() }
            val panelHeightPx = with(density) { panelHeight.toPx() }
            val gapPx = with(density) { 10.dp.toPx() }
            val panelX = ((widthPx - panelWidthPx) / 2f)
                .coerceIn(marginPx, (widthPx - panelWidthPx - marginPx).coerceAtLeast(marginPx))
            val panelY = (if (ballY >= panelHeightPx + gapPx) ballY - panelHeightPx - gapPx else ballY + ballPx + gapPx)
                .coerceIn(0f, (heightPx - panelHeightPx).coerceAtLeast(0f))

            FloatingLogPanel(
                modifier = Modifier
                    .offset { IntOffset(panelX.roundToInt(), panelY.roundToInt()) }
                    .width(panelWidth)
                    .height(panelHeight),
                entries = entries,
                verbose = verbose,
                onEnableVerbose = { DiagnosticLogSettings.setVerbose(true) },
                onClose = { expanded = false },
                onOpenFullLog = { expanded = false; onOpenFullLog() },
            )
        }
    }
}

// ---------------------------------------------------------------- 悬浮球

@Composable
private fun FloatingLogBall(
    modifier: Modifier,
    size: androidx.compose.ui.unit.Dp,
    alpha: Float,
    live: Boolean,
    unseenCount: Int,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    // 正在记录时球体外围一圈缓慢呼吸的光晕，像录音/录屏指示灯，一眼就知道「现在在抓日志」
    val pulse by rememberInfiniteTransition(label = "floatingLogPulse").animateFloat(
        initialValue = 0.28f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "floatingLogPulseAlpha",
    )
    Box(
        modifier
            .size(size)
            .graphicsLayer { this.alpha = alpha }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                ) { change, amount -> change.consume(); onDrag(amount) }
            }
            .clickable(role = Role.Button, onClickLabel = "打开实时日志") { onClick() }
            .semantics {
                contentDescription = "实时日志悬浮球"
                stateDescription = if (live) "正在记录，可拖动，点击查看" else "未记录，可拖动，点击查看"
            }
            .testTag("floatingLogBall"),
        contentAlignment = Alignment.Center,
    ) {
        if (live) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(Brush.radialGradient(listOf(ConsoleAccent.copy(alpha = pulse * 0.45f), Color.Transparent))),
            )
        }
        Box(
            Modifier
                .size(size - 10.dp)
                .shadow(8.dp, shape)
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xFF232833), Color(0xFF14171F))))
                .border(1.dp, Color.White.copy(alpha = 0.10f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Terminal,
                contentDescription = null,
                tint = if (live) ConsoleAccent else ConsoleTextSecondary,
                modifier = Modifier.size(size * 0.42f),
            )
        }
        if (unseenCount > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.dp, y = (-3).dp)
                    .size(19.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444))
                    .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (unseenCount > 9) "9+" else "$unseenCount",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 面板

@Composable
private fun FloatingLogPanel(
    modifier: Modifier,
    entries: List<RuntimeEntry>,
    verbose: Boolean,
    onEnableVerbose: () -> Unit,
    onClose: () -> Unit,
    onOpenFullLog: () -> Unit,
) {
    val tags = remember(entries) { entries.mapNotNull { it.tag }.distinct() }
    var activeTag by remember { mutableStateOf<String?>(null) }
    val visible = remember(entries, activeTag) {
        val tag = activeTag
        if (tag == null) entries else entries.filter { it.tag == tag }
    }
    var paused by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var pinnedToBottom by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(visible.size, paused, pinnedToBottom) {
        if (!paused && pinnedToBottom && visible.isNotEmpty()) {
            listState.animateScrollToItem(visible.lastIndex)
        }
    }
    // 用户往上翻看旧记录时取消自动贴底；手动滑回底部附近再恢复，和聊天 App 的日志流一个手感
    LaunchedEffect(listState, visible) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .collect { lastVisible ->
                if (lastVisible != null && visible.isNotEmpty() && lastVisible >= visible.lastIndex - 1) {
                    pinnedToBottom = true
                }
            }
    }

    Column(
        modifier
            .shadow(24.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(ConsolePanelBg)
            .border(1.dp, ConsoleBorder, RoundedCornerShape(22.dp))
            // 面板内部的空白区域点击也算在面板里，不应该冒泡到外层触发收起
            .pointerInput(Unit) { detectTapGestures {} }
            .testTag("floatingLogPanel"),
    ) {
        FloatingLogPanelHeader(
            verbose = verbose,
            tags = tags,
            activeTag = activeTag,
            onTagChange = { activeTag = it },
            paused = paused,
            onTogglePause = { paused = !paused },
            onOpenFullLog = onOpenFullLog,
            onClose = onClose,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(ConsoleBorder),
        )
        Box(Modifier.fillMaxSize()) {
            when {
                !verbose -> FloatingPanelEmptyState(
                    title = "运行日志未开启",
                    detail = "开启后，接口解析、爬虫源加载等调试信息会实时出现在这里",
                    actionText = "开启运行日志",
                    onAction = onEnableVerbose,
                )
                visible.isEmpty() -> FloatingPanelEmptyState(
                    title = "暂无日志",
                    detail = "操作软件后，相关日志会实时追加到这里",
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(visible, key = { it.raw.hashCode().toString() + it.hashCode() }) { entry ->
                        ConsoleEntryRow(entry)
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !pinnedToBottom && visible.isNotEmpty(),
                enter = fadeIn() + scaleIn(initialScale = 0.85f),
                exit = fadeOut() + scaleOut(targetScale = 0.85f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            ) {
                Row(
                    Modifier
                        .shadow(6.dp, RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .background(ConsoleAccent)
                        .clickable {
                            pinnedToBottom = true
                            scope.launch { if (visible.isNotEmpty()) listState.animateScrollToItem(visible.lastIndex) }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = Color(0xFF07140D), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("最新", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF07140D))
                }
            }
        }
    }
}

@Composable
private fun FloatingLogPanelHeader(
    verbose: Boolean,
    tags: List<String>,
    activeTag: String?,
    onTagChange: (String?) -> Unit,
    paused: Boolean,
    onTogglePause: () -> Unit,
    onOpenFullLog: () -> Unit,
    onClose: () -> Unit,
) {
    val dotPulse by rememberInfiniteTransition(label = "floatingLogDot").animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "floatingLogDotAlpha",
    )
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, start = 14.dp, end = 10.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Circle,
                contentDescription = null,
                tint = if (verbose) ConsoleAccent.copy(alpha = dotPulse) else ConsoleTextSecondary.copy(alpha = 0.5f),
                modifier = Modifier.size(9.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "实时日志",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = ConsoleTextPrimary,
                modifier = Modifier.weight(1f),
            )
            PanelIconButton(if (paused) Icons.Rounded.PlayCircle else Icons.Rounded.PauseCircle, if (paused) "继续自动滚动" else "暂停自动滚动", onTogglePause)
            PanelIconButton(Icons.Rounded.OpenInFull, "打开完整页", onOpenFullLog)
            PanelIconButton(Icons.Rounded.Close, "收起", onClose)
        }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            val tagScroll = rememberScrollState()
            // IntrinsicSize.Min：先按 Row 的内容高度定好这个 Box 的高度，渐隐遮罩才能用 fillMaxHeight 精确对齐这一行，不会铺到整块面板
            Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Row(
                    Modifier.horizontalScroll(tagScroll),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TagChip("全部", activeTag == null) { onTagChange(null) }
                    tags.forEach { tag -> TagChip(tag, activeTag == tag, dotColor = tagColor(tag)) { onTagChange(tag) } }
                    // 行尾留一点空白，最后一个 chip 不会被下面的渐隐遮罩盖住看不清
                    Spacer(Modifier.width(14.dp))
                }
                // 右边还能滑动时，渐隐出一条提示——而不是生硬地在边框处截断，
                // 让人一眼就知道这一行没展示完，可以继续往右滑
                if (tagScroll.value < tagScroll.maxValue) {
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(22.dp)
                            .background(Brush.horizontalGradient(listOf(Color.Transparent, ConsolePanelBg))),
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = ConsoleTextSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TagChip(label: String, selected: Boolean, dotColor: Color? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) ConsoleAccent.copy(alpha = 0.18f) else ConsoleCardBg)
            .border(1.dp, if (selected) ConsoleAccent.copy(alpha = 0.6f) else ConsoleBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dotColor != null) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) ConsoleAccent else ConsoleTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FloatingPanelEmptyState(
    title: String,
    detail: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Terminal, contentDescription = null, tint = ConsoleTextSecondary.copy(alpha = 0.5f), modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ConsoleTextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(detail, fontSize = 12.sp, lineHeight = 17.sp, color = ConsoleTextSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(ConsoleAccent)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(actionText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF07140D))
            }
        }
    }
}

/** 面板里的单条日志：固定深色配色的紧凑版，折叠到 3 行，点一下展开/收起 */
@Composable
private fun ConsoleEntryRow(entry: RuntimeEntry) {
    var expanded by remember(entry.raw) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ConsoleCardBg)
            .clickable { expanded = !expanded }
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(entry.time, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = ConsoleTextSecondary)
            entry.tag?.let { tag ->
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(tagColor(tag).copy(alpha = 0.22f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(tag, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = tagColor(tag))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        SelectionContainer {
            Text(
                entry.message,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = ConsoleTextPrimary,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
