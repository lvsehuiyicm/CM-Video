package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ================================================================ 交互

/** 按下弹性缩小（iOS 按钮手感），不画水波纹 */
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.96f): Modifier = composed {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (isPressed) pressed else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** 点按：按下缩小，无水波纹；可带长按 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.modernClick(
    enabled: Boolean = true,
    pressed: Float = 0.96f,
    role: Role? = Role.Button,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    pressScale(source, pressed).combinedClickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        role = role,
        onLongClick = onLongClick,
        onClick = onClick,
    )
}

/** 列表行点按：按下整行压暗（iOS 表格行），不缩放 */
fun Modifier.rowClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val isPressed by source.collectIsPressedAsState()
    val palette = modernPalette()
    val bg by animateColorAsState(
        if (isPressed) palette.fillStrong else Color.Transparent,
        tween(if (isPressed) 0 else 220),
        label = "rowPress",
    )
    background(bg).clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

// ================================================================ 骨架屏

/** 骨架屏流光：所有占位块共用一个动画，滑动时成本低 */
@Composable
fun rememberShimmerBrush(): Brush {
    val palette = modernPalette()
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -600f,
        targetValue = 1600f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerX",
    )
    val base = palette.fill
    val highlight = if (palette.dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.7f)
    return Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(x, 0f),
        end = Offset(x + 500f, 260f),
    )
}

@Composable
fun SkeletonBox(modifier: Modifier, brush: Brush, shape: Shape = RoundedCornerShape(8.dp)) {
    Box(modifier.clip(shape).background(modernPalette().fill).background(brush))
}

// ================================================================ 按钮

/** 圆形图标按钮：默认淡填充底（iOS 导航栏圆钮），[filled] = false 时只有图标 */
@Composable
fun ModernIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 19.dp,
    tint: Color = modernPalette().label,
    filled: Boolean = true,
    background: Color? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
) {
    val palette = modernPalette()
    Box(
        modifier
            .size(size)
            .modernClick(enabled = enabled, pressed = 0.88f, onLongClick = onLongClick, onClick = onClick)
            .clip(CircleShape)
            .then(
                when {
                    background != null -> Modifier.background(background)
                    filled -> Modifier.background(palette.fill)
                    else -> Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 胶囊按钮：prominent = 强调色实底，否则淡填充 + 强调色字 */
@Composable
fun ModernButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = true,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    height: Dp = 44.dp,
) {
    val palette = modernPalette()
    val tintColor = if (destructive) Color(0xFFFF3B30) else palette.accent
    Row(
        modifier
            .height(height)
            .modernClick(onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(if (prominent) tintColor else palette.fill)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        val content = if (prominent) (if (destructive) Color.White else palette.onAccent) else tintColor
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// ================================================================ 选择控件

/**
 * 胶囊选项：选中强调色实底，未选中淡填充。
 * [count] 非空时在文字后面带一个计数角标（站源结果数等）。
 */
@Composable
fun ModernChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = ModernTokens.ChipHeight,
    leading: ImageVector? = null,
    count: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val palette = modernPalette()
    val bg by animateColorAsState(if (selected) palette.accent else palette.fill, tween(200), label = "chipBg")
    val fg by animateColorAsState(if (selected) palette.onAccent else palette.label, tween(200), label = "chipFg")
    Row(
        modifier
            .height(height)
            .modernClick(pressed = 0.94f, onLongClick = onLongClick, onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            label,
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (count != null) {
            Spacer(Modifier.width(5.dp))
            Text(
                count,
                color = if (selected) fg.copy(alpha = 0.78f) else palette.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(5.dp))
            trailing()
        }
    }
}

/** 分段控件：底槽 + 滑动的白色滑块（UISegmentedControl） */
@Composable
fun ModernSegmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 34.dp,
) {
    val palette = modernPalette()
    val haptic = LocalHapticFeedback.current
    val count = options.size.coerceAtLeast(1)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.fill)
            .padding(2.dp),
    ) {
        val segment = maxWidth / count
        val offset by animateDpAsState(
            segment * selected.coerceIn(0, count - 1),
            spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
            label = "segmentThumb",
        )
        Box(
            Modifier
                .offset(x = offset)
                .width(segment)
                .fillMaxHeight()
                .shadow(2.dp, RoundedCornerShape(8.dp), ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
                .clip(RoundedCornerShape(8.dp))
                .background(if (palette.dark) Color.White.copy(alpha = 0.22f) else Color.White),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, label ->
                val active = index == selected
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) {
                            if (!active) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (active) palette.label else palette.secondary,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** iOS 开关：绿色轨道 + 白色带投影的圆钮 */
@Composable
fun ModernSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val palette = modernPalette()
    val track by animateColorAsState(
        if (checked) Color(0xFF34C759) else palette.fillStrong,
        tween(180),
        label = "switchTrack",
    )
    val knob by animateDpAsState(
        if (checked) 20.dp else 0.dp,
        spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "switchKnob",
    )
    Box(
        Modifier
            .size(width = 50.dp, height = 30.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(RoundedCornerShape(999.dp))
            .background(track)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Switch,
            ) { onCheckedChange(!checked) }
            .padding(2.dp),
    ) {
        Box(
            Modifier
                .offset(x = knob)
                .size(26.dp)
                .shadow(3.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.25f))
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

// ================================================================ 装饰

/** 正在播放的三根律动条 */
@Composable
fun EqualizerBars(color: Color, modifier: Modifier = Modifier, playing: Boolean = true) {
    val transition = rememberInfiniteTransition(label = "eq")
    val bars = listOf(0, 160, 320).map { delay ->
        transition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(520, delayMillis = delay, easing = FastOutSlowInEasing),
                RepeatMode.Reverse,
            ),
            label = "eqBar$delay",
        )
    }
    Row(
        modifier.size(width = 12.dp, height = 12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEach { bar ->
            val fraction = if (playing) bar.value else 0.4f
            Box(
                Modifier
                    .width(2.6.dp)
                    .fillMaxHeight(fraction)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color),
            )
        }
    }
}

/** 横向滚动行两端渐隐（离屏合成后用渐变擦除，不依赖背景色，壁纸上也干净） */
fun Modifier.horizontalFadingEdges(start: Dp = 12.dp, end: Dp = 20.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val w = size.width
            if (w <= 0f) return@drawWithContent
            val s = (start.toPx() / w).coerceIn(0f, 0.5f)
            val e = (1f - end.toPx() / w).coerceIn(0.5f, 1f)
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    s to Color.Black,
                    e to Color.Black,
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }

/** 发丝分隔线 */
@Composable
fun Hairline(modifier: Modifier = Modifier, start: Dp = 0.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = start)
            .height(0.6.dp)
            .background(modernPalette().separator),
    )
}
