package com.github.tvbox.osc.mobile.ui.live

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.github.tvbox.osc.mobile.ui.image.rememberPicModel

/** 直播强调红 #EE3552 */
val LiveRed = Color(0xFFEE3552)

/** 全屏暗色面板配色 */
object LiveDark {
    val Panel = Color(0xF00D131A)
    val Surface = Color(0xFF10161D)
    val SurfaceHigh = Color(0xFF18222B)
    val Accent = Color(0xFF7BA7FF)
    val AccentSoft = Color(0xFFA9C1FF)
    val Text = Color.White
    val TextSub = Color.White.copy(alpha = 0.7f)
    val TextHint = Color.White.copy(alpha = 0.5f)
    val Line = Color.White.copy(alpha = 0.10f)
}

/**
 * 台标：宽 = 高 × [widthFactor]，白底/黑底可切换。
 * 没有台标或加载失败时显示频道名首字。
 */
@Composable
fun ChannelLogo(
    url: String,
    name: String,
    height: Dp,
    dark: Boolean,
    modifier: Modifier = Modifier,
    widthFactor: Float = 1.42f,
) {
    val shape = RoundedCornerShape(height * 0.26f)
    val bg = if (dark) Color(0xFF07090C) else Color.White
    val border = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    Box(
        modifier
            .size(width = height * widthFactor, height = height)
            .clip(shape)
            .background(bg)
            .border(0.5.dp, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        val fallback: @Composable () -> Unit = {
            Text(
                text = logoInitials(name),
                color = if (dark) Color.White.copy(alpha = 0.82f) else Color(0xFF2A2F38),
                fontSize = (height.value * 0.34f).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        val model = rememberPicModel(url)
        if (model == null) {
            fallback()
        } else {
            SubcomposeAsyncImage(
                model = model,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.padding(height * 0.12f),
                error = { fallback() },
                loading = { fallback() },
            )
        }
    }
}

private fun logoInitials(name: String): String {
    val n = name.trim()
    if (n.isEmpty()) return "TV"
    val cctv = Regex("(?i)^(CCTV|CGTN)[-\\s]?(\\d+\\+?|K)?").find(n)
    if (cctv != null) return (cctv.groupValues[1].uppercase().take(4) + cctv.groupValues[2]).take(6)
    val ascii = Regex("^[A-Za-z0-9+]+").find(n)?.value
    if (!ascii.isNullOrEmpty()) return ascii.take(5).uppercase()
    return n.take(2)
}

/** 直播 / 回看标记：半透明底 + 小圆点，不抢画面 */
@Composable
fun LiveBadge(replay: Boolean, modifier: Modifier = Modifier, compact: Boolean = false) {
    Row(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.32f))
            .padding(horizontal = if (compact) 6.dp else 7.dp, vertical = if (compact) 2.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(if (compact) 5.dp else 6.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(if (replay) Color(0xFF7BA7FF) else LiveRed),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = if (replay) "回看" else "直播",
            color = Color.White.copy(alpha = 0.92f),
            fontSize = if (compact) 10.sp else 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 视频上方的半透明信息胶囊 */
@Composable
fun GlassPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.32f))
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 列表里的小标签（回看 / 线路数） */
@Composable
fun TinyTag(text: String, color: Color = MaterialTheme.colorScheme.primary, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** 正在播放的跳动柱 */
@Composable
fun PlayingBars(color: Color, modifier: Modifier = Modifier, animate: Boolean = true) {
    val transition = rememberInfiniteTransition(label = "bars")
    val phases = listOf(0, 180, 90)
    Row(modifier.height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        phases.forEach { delay ->
            val h by transition.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(420, delayMillis = delay), RepeatMode.Reverse),
                label = "bar",
            )
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(if (animate) h else 0.55f)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
        }
    }
}

internal fun Context.liveActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

internal fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

internal fun formatNetSpeed(bytesPerSecond: Long): String = when {
    bytesPerSecond < 1024 -> ""
    bytesPerSecond >= 1024 * 1024 -> "%.1f MB/s".format(bytesPerSecond / 1024f / 1024f)
    else -> "${bytesPerSecond / 1024} KB/s"
}
