package com.github.tvbox.osc.mobile.ui.home.diy

import android.content.res.Resources
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.HomeUiState
import com.github.tvbox.osc.mobile.ui.adaptive.adaptiveSheetHeight
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwCompiledTheme
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwHomeCallbacks
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwHomeContent
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwHostOptions
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwTheme
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemePalette
import com.github.tvbox.osc.mobile.ui.settings.SettingsTextField
import com.github.tvbox.osc.mobile.ui.settings.settingsAccent
import com.github.tvbox.osc.mobile.ui.settings.settingsBorder
import com.github.tvbox.osc.mobile.ui.settings.settingsIdleFill
import kotlin.math.min
import kotlin.math.roundToInt

private fun Long.color() = Color(this.toInt())

// ============================================================ 主题示意图

/**
 * 主题卡片顶部的示意图：用主题自己的配色画一个缩小的首页骨架（轮播 / 分类胶囊 / 海报格），
 * 不同主题一眼能分出来，又不用真的渲染主题。
 */
@Composable
fun ThemeSwatch(theme: RfwTheme, modifier: Modifier = Modifier) {
    val palette = remember(theme.source) { RfwThemePalette.of(theme.source) }
    val hasCarousel = remember(theme.source) { theme.source.contains("PeekCarousel") }
    val stacked = remember(theme.source) { theme.source.contains("\"stack\"") }
    val list = remember(theme.source) { theme.description.contains("文字") || theme.description.contains("榜") }
    Box(
        modifier.clipToBounds().drawBehind {
            val w = size.width
            val h = size.height
            val bg = palette.gradient.map { it.color() }
            drawRect(if (bg.size >= 2 && bg.first() != bg.last()) Brush.verticalGradient(bg) else Brush.linearGradient(listOf(bg.first(), bg.first())))
            val pad = w * 0.07f
            var y = h * 0.1f
            val r = CornerRadius(w * 0.035f)
            if (hasCarousel) {
                val ch = h * 0.34f
                if (stacked) {
                    drawRoundRect(palette.accent2.color().copy(alpha = 0.35f), Offset(pad, y + ch * 0.1f), Size(w * 0.2f, ch * 0.8f), r)
                    drawRoundRect(palette.accent2.color().copy(alpha = 0.35f), Offset(w - pad - w * 0.2f, y + ch * 0.1f), Size(w * 0.2f, ch * 0.8f), r)
                    drawRoundRect(Brush.linearGradient(listOf(palette.accent.color(), palette.accent2.color())), Offset(w * 0.25f, y), Size(w * 0.5f, ch), r)
                } else {
                    drawRoundRect(Brush.linearGradient(listOf(palette.accent.color(), palette.accent2.color()), Offset(0f, y), Offset(w, y + ch)), Offset(pad, y), Size(w - pad * 2, ch), r)
                }
                y += ch + h * 0.06f
            }
            // 分类胶囊
            val chipH = h * 0.075f
            var x = pad
            repeat(4) { i ->
                val cw = w * (if (i == 0) 0.17f else 0.13f)
                drawRoundRect(
                    if (i == 0) palette.accent.color() else palette.surface.color(),
                    Offset(x, y), Size(cw, chipH), CornerRadius(chipH / 2),
                )
                x += cw + w * 0.025f
            }
            y += chipH + h * 0.06f
            // 内容
            if (list) {
                val rh = h * 0.1f
                repeat(4) {
                    if (y + rh > h) return@repeat
                    drawRoundRect(palette.surface.color(), Offset(pad, y), Size(w - pad * 2, rh), r)
                    drawRoundRect(palette.accent.color().copy(alpha = 0.8f), Offset(pad + w * 0.03f, y + rh * 0.3f), Size(w * 0.08f, rh * 0.4f), CornerRadius(3f))
                    drawRoundRect(palette.text.color().copy(alpha = 0.35f), Offset(pad + w * 0.15f, y + rh * 0.38f), Size(w * 0.45f, rh * 0.24f), CornerRadius(3f))
                    y += rh + h * 0.03f
                }
            } else {
                val gap = w * 0.035f
                val cw = (w - pad * 2 - gap * 2) / 3
                val ph = cw * 1.42f
                repeat(2) { row ->
                    repeat(3) { col ->
                        val top = y + row * (ph + gap)
                        if (top < h) {
                            drawRoundRect(
                                Brush.verticalGradient(listOf(palette.surface.color(), palette.accent.color().copy(alpha = 0.25f + 0.1f * col))),
                                Offset(pad + col * (cw + gap), top), Size(cw, ph), r,
                            )
                        }
                    }
                }
            }
        },
    )
}

// ============================================================ 主题缩略图

/**
 * 主题真实渲染的静态缩略图（演示数据、不轮播、不响应手势）。
 * [viewportHeight] 控制截取首页顶部多高，宽度固定 400 逻辑像素（手机断点）。
 */
@Composable
fun ThemeThumb(
    theme: RfwTheme,
    modifier: Modifier = Modifier,
    viewportHeight: Float = 533f,
    cornerRadius: Dp = 0.dp,
    statusBar: Boolean = true,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val key = remember(theme.id, theme.source, viewportHeight, statusBar, dark) {
        ThumbCache.key(context, theme, viewportHeight, statusBar, dark)
    }
    val shape = RoundedCornerShape(cornerRadius)
    // 内存 → 磁盘 → 现渲染：磁盘读取放在 IO，主线程只拿结果
    // 图是后面才有的（自己录完一帧），缓存一变就再取一次
    val revision = ThumbCache.revision
    var image by remember(key) { mutableStateOf(ThumbCache.memory(key)) }
    androidx.compose.runtime.LaunchedEffect(key, revision) {
        if (image == null) image = ThumbCache.memory(key) ?: ThumbCache.disk(context, key)
    }
    val shown = image
    if (shown != null) {
        androidx.compose.foundation.Image(
            shown, null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = modifier.clip(shape),
        )
        return
    }
    // 没有缓存：先画轻量的配色示意，排队轮到自己时再真实渲染一帧并录成位图
    androidx.compose.runtime.DisposableEffect(key) {
        ThumbQueue.join(key)
        onDispose { ThumbQueue.leave(key) }
    }
    val myTurn = ThumbQueue.head == key
    BoxWithConstraints(modifier.clip(shape)) {
        // 按卡片实际宽度换算渲染密度，1.5 倍超采样留给缩小后的文字边缘
        val sys = Resources.getSystem().displayMetrics.density
        val cardPx = with(LocalDensity.current) { maxWidth.toPx() }
        val renderScale = (cardPx / (400f * sys) * 1.5f).coerceIn(0.15f, 1f)
        ThemeSwatch(theme, Modifier.fillMaxSize())
        if (myTurn) LiveThumb(theme, key, viewportHeight, statusBar, renderScale)
    }
}

@Composable
private fun LiveThumb(theme: RfwTheme, key: String, viewportHeight: Float, statusBar: Boolean, renderScale: Float) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val compiled by androidx.compose.runtime.produceState<RfwCompiledTheme?>(null, theme.id, theme.source) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeStore.compile(theme)
        }
        if (value == null) ThumbQueue.leave(key)
    }
    val c = compiled ?: return
    val state = remember { com.github.tvbox.osc.mobile.ui.home.rfw.RfwDemoData.state() }
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    androidx.compose.runtime.LaunchedEffect(key) {
        // 等两帧让布局和轮播定位完成
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        kotlinx.coroutines.delay(60)
        val bitmap = runCatching { layer.toImageBitmap() }.getOrNull()?.takeIf { it.width > 0 && it.height > 0 }
        // 存下后先留在队列里，等调用方换成图片再退队，中间不会闪回示意图
        if (bitmap != null) ThumbCache.put(context, key, bitmap) else ThumbQueue.leave(key)
    }
    Box(
        Modifier.fillMaxSize().drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        },
    ) {
        RfwPreviewFrame(
            compiled = c,
            state = state,
            viewportWidth = 400f,
            viewportHeight = viewportHeight,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 0.dp,
            statusBar = statusBar,
            border = false,
            static = true,
            renderScale = renderScale,
        )
    }
}

/**
 * 缩略图渲染队列：同一时刻只真实渲染一张，避免首次进入 DIY 时十几套主题同时排版把主线程压垮。
 * 页面转场期间暂停（[pauseUntil]），转场结束再开始。
 */
object ThumbQueue {
    private val waiting = androidx.compose.runtime.mutableStateListOf<String>()
    private var resumeAt by mutableStateOf(0L)
    private var tick by mutableStateOf(0)

    val head: String?
        get() {
            @Suppress("UNUSED_EXPRESSION") tick
            if (android.os.SystemClock.uptimeMillis() < resumeAt) return null
            return waiting.firstOrNull()
        }

    fun join(key: String) { if (key !in waiting) waiting.add(key) }
    fun leave(key: String) { waiting.remove(key) }

    /** 转场开始时调用：[ms] 内不启动新的渲染 */
    fun pause(ms: Long) {
        resumeAt = android.os.SystemClock.uptimeMillis() + ms
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tick++ }, ms + 16)
    }
}

/** 主题缩略图缓存：内存 LRU（约 40 张）+ 磁盘（cacheDir/rfw_thumbs，WebP） */
object ThumbCache {
    private const val VERSION = 3
    private val map = object : LinkedHashMap<String, androidx.compose.ui.graphics.ImageBitmap>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, androidx.compose.ui.graphics.ImageBitmap>?) = size > 40
    }
    @Volatile private var appStamp: Long = 0L
    private var stamp by mutableStateOf(0)

    // 缓存内容变了，Compose 里读它的地方跟着重取
    val revision: Int get() = stamp

    fun key(context: android.content.Context, theme: RfwTheme, height: Float, statusBar: Boolean, dark: Boolean): String {
        if (appStamp == 0L) {
            // 换了安装包（渲染器可能改了）就作废旧缩略图
            appStamp = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(1L)
        }
        val raw = "$VERSION|$appStamp|${theme.id}|${theme.source.hashCode()}|$height|$statusBar|$dark"
        return Integer.toHexString(raw.hashCode()) + Integer.toHexString(raw.reversed().hashCode())
    }

    fun memory(key: String) = synchronized(map) { map[key] }

    private fun file(context: android.content.Context, key: String) =
        java.io.File(java.io.File(context.cacheDir, "rfw_thumbs").apply { mkdirs() }, "$key.webp")

    suspend fun disk(context: android.content.Context, key: String): androidx.compose.ui.graphics.ImageBitmap? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val f = file(context, key)
            if (!f.isFile) return@withContext null
            runCatching { android.graphics.BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
                ?.also { synchronized(map) { map[key] = it } }
        }

    fun put(context: android.content.Context, key: String, bitmap: androidx.compose.ui.graphics.ImageBitmap) {
        synchronized(map) { map[key] = bitmap }
        stamp++
        val app = context.applicationContext
        @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val src = bitmap.asAndroidBitmap()
                val soft = if (src.config == android.graphics.Bitmap.Config.HARDWARE) src.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else src
                file(app, key).outputStream().use { soft.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 88, it) }
            }
        }
    }
}

// ============================================================ 预览画框

/**
 * 按真实视口尺寸渲染主题再整体缩放进可用区域：比例、换行、断点和真机完全一致。
 * [viewport] 是 Flutter 逻辑像素（系统 dp）。缩放走图层，触摸坐标也一起换算，预览可交互。
 * [renderScale] 只改渲染的像素密度，逻辑尺寸不变；缩略图按卡片实际像素大小渲染，别多画再缩。
 */
@Composable
fun RfwPreviewFrame(
    compiled: RfwCompiledTheme?,
    state: HomeUiState,
    viewportWidth: Float,
    viewportHeight: Float,
    modifier: Modifier = Modifier,
    callbacks: RfwHomeCallbacks = RfwHomeCallbacks(),
    inspector: ((com.github.tvbox.osc.mobile.ui.home.rfw.RfwElement) -> Unit)? = null,
    cornerRadius: Dp = 20.dp,
    statusBar: Boolean = true,
    border: Boolean = true,
    static: Boolean = false,
    renderScale: Float = 1f,
) {
    val sys = remember { Resources.getSystem().displayMetrics.density }
    val density = sys * renderScale
    val palette = remember(compiled?.theme?.source) { compiled?.theme?.source?.let(RfwThemePalette::of) }
    val topColor = compiled?.topBackdrop?.color() ?: palette?.background?.color() ?: MaterialTheme.colorScheme.surface
    val statusColor = if (topColor.luminance() > 0.46f) Color(0xFF111111) else Color.White
    val shape = RoundedCornerShape(cornerRadius)
    val options = RfwHostOptions(
        controlSystemBars = false,
        viewPadding = com.github.tvbox.osc.mobile.ui.home.rfw.REdges(0f, if (statusBar) 28f else 0f, 0f, 14f),
        inspector = inspector,
        avoidNavRail = false,
        renderScale = renderScale,
    )
    Layout(
        content = {
            Box(Modifier.background(palette?.background?.color() ?: MaterialTheme.colorScheme.surface)) {
                if (compiled != null) {
                    CompositionLocalProvider(com.github.tvbox.osc.mobile.ui.home.rfw.LocalRfwStatic provides static) {
                        RfwHomeContent(compiled, state, callbacks, Modifier.fillMaxSize(), options)
                    }
                }
                if (statusBar) {
                    CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                        Row(
                            Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText("9:41", style = TextStyle(color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
                            Spacer(Modifier.weight(1f))
                            Box(
                                Modifier.size(width = 18.dp, height = 9.dp).border(1.dp, statusColor.copy(alpha = 0.7f), RoundedCornerShape(2.5.dp)).padding(1.5.dp),
                            ) { Box(Modifier.fillMaxSize().background(statusColor, RoundedCornerShape(1.dp))) }
                        }
                    }
                }
            }
        },
        modifier = modifier
            .clip(shape)
            .then(if (border) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), shape) else Modifier),
    ) { ms, c ->
        val vw = (viewportWidth * density).roundToInt().coerceAtLeast(1)
        val vh = (viewportHeight * density).roundToInt().coerceAtLeast(1)
        val sx = if (c.hasBoundedWidth) c.maxWidth.toFloat() / vw else 1f
        val sy = if (c.hasBoundedHeight) c.maxHeight.toFloat() / vh else sx
        val scale = min(sx, sy).coerceAtMost(1f)
        val p = ms.first().measure(Constraints.fixed(vw, vh))
        val w = (vw * scale).roundToInt()
        val h = (vh * scale).roundToInt()
        layout(w, h) {
            p.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

// ============================================================ 分段选择

/** 胶囊分段切换：顶部页签、范围模式都用它 */
@Composable
fun <T> DiySegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    badges: Map<T, String> = emptyMap(),
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(settingsIdleFill())
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val bg by animateColorAsState(if (active) scheme.surface else Color.Transparent, label = "seg")
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
                    .clickable { onSelect(value) }
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                badges[value]?.let {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        it,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (it.startsWith("!")) scheme.error else settingsAccent())
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

/** 小号胶囊（标签、筛选） */
@Composable
fun DiyPill(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    color: Color = settingsAccent(),
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = if (selected) color else scheme.onSurfaceVariant,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) color.copy(alpha = 0.14f) else settingsIdleFill())
            .border(1.dp, if (selected) color.copy(alpha = 0.6f) else settingsBorder(), RoundedCornerShape(999.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

// ============================================================ 多选面板

/** 多选面板：搜索、全选/清空、勾选；接口和站源选择共用 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiyMultiPicker(
    title: String,
    options: List<Pair<String, String>>,
    initial: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
    hint: String? = null,
    detail: (String) -> String? = { null },
) {
    val scheme = MaterialTheme.colorScheme
    var selected by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    // 已选但当前列表里没有（例如别的接口的站源）也要显示出来，才能取消
    val all = remember(options, initial) { options + initial.filter { k -> options.none { it.first == k } }.map { it to it } }
    val shown = all.filter { (k, n) -> query.isBlank() || n.contains(query, true) || k.contains(query, true) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surface,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = adaptiveSheetHeight(0.82f)).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
                    Text("已选 ${selected.size} 项", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                }
                TextButton(onClick = { selected = if (shown.all { it.first in selected }) selected - shown.map { it.first }.toSet() else selected + shown.map { it.first } }) {
                    Text(if (shown.isNotEmpty() && shown.all { it.first in selected }) "取消全选" else "全选", color = settingsAccent())
                }
                TextButton(onClick = { selected = emptySet() }, enabled = selected.isNotEmpty()) { Text("清空") }
            }
            if (hint != null) {
                Text(hint, fontSize = 12.sp, lineHeight = 17.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
            SettingsTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索名称或 key",
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                items(shown, key = { it.first }) { (key, name) ->
                    val on = key in selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selected = if (on) selected - key else selected + key }
                            .padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (on) settingsAccent() else Color.Transparent)
                                .border(1.5.dp, if (on) settingsAccent() else scheme.outline, RoundedCornerShape(7.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) Icon(Icons.Rounded.Check, null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, fontSize = 15.sp, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = detail(key)
                            if (!sub.isNullOrBlank() && sub != name) {
                                Text(sub, fontSize = 11.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            if (all.isEmpty()) "没有可选项" else "没有匹配的结果",
                            fontSize = 13.sp, color = scheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                com.github.tvbox.osc.mobile.ui.settings.SettingsSecondaryButton("取消", onDismiss, Modifier.weight(1f))
                com.github.tvbox.osc.mobile.ui.settings.SettingsPrimaryButton("确定", { onConfirm(selected) }, Modifier.weight(1f))
            }
        }
    }
}

// ============================================================ 对话框

@Composable
fun DiyTextDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
    secondLabel: String? = null,
    secondInitial: String = "",
    placeholder: String = "",
    confirm: String = "确定",
    allowEmpty: Boolean = false,
) {
    var first by remember { mutableStateOf(initial) }
    var second by remember { mutableStateOf(secondInitial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsTextField(first, { first = it }, placeholder = placeholder)
                if (secondLabel != null) SettingsTextField(second, { second = it }, placeholder = secondLabel, singleLine = false)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(first, second) }, enabled = allowEmpty || first.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiyTimeDialog(title: String, minutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = rememberTimePickerState(minutes / 60, minutes % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun DiyConfirmDialog(title: String, text: String, confirm: String, danger: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, fontSize = 14.sp, lineHeight = 20.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirm, color = if (danger) MaterialTheme.colorScheme.error else settingsAccent())
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 圆点状态 */
@Composable
fun DiyDot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(7.dp).clip(CircleShape).background(color))
}
