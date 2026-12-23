package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.theme.LocalAccentTones

/**
 * 「现代」界面的取色：全部从当前 MaterialTheme 推导，所以深浅模式、OLED、背景染色、
 * 壁纸（外层把 surface 全换成透明）、详情页沉浸背景（暗色透明配色）都自动跟着走。
 *
 * - [glass]：底下是壁纸或沉浸背景，容器只做半透明玻璃，不铺实底。
 * - [dark]：玻璃模式按文字颜色判断（白字 = 暗背景），普通模式按底色判断。
 */
@Immutable
data class ModernPalette(
    val glass: Boolean,
    val dark: Boolean,
    /** 页面底色；玻璃模式透明 */
    val canvas: Color,
    /** 分组卡片、浮层的底 */
    val card: Color,
    /** 胶囊/输入框/未选中 chip 的淡填充 */
    val fill: Color,
    /** 比 fill 再深一档（按下态、分段控件底槽） */
    val fillStrong: Color,
    /** 发丝分隔线 */
    val separator: Color,
    val label: Color,
    val secondary: Color,
    val tertiary: Color,
    val accent: Color,
    val onAccent: Color,
    /** 强调色的淡底（选中 chip、角标） */
    val accentSoft: Color,
)

@Composable
@ReadOnlyComposable
fun modernPalette(): ModernPalette {
    val scheme = MaterialTheme.colorScheme
    val tones = LocalAccentTones.current
    val glass = scheme.surface.alpha < 0.5f
    val dark = if (glass) scheme.onSurface.luminance() > 0.5f else scheme.background.luminance() < 0.4f
    val accent = if (dark) tones.dark else tones.light
    val onAccent = if (dark) tones.onDark else tones.onLight
    val base = if (dark) Color.White else Color.Black
    return ModernPalette(
        glass = glass,
        dark = dark,
        canvas = if (glass) Color.Transparent else scheme.background,
        card = when {
            glass && dark -> Color.Black.copy(alpha = 0.32f)
            glass -> Color.White.copy(alpha = 0.55f)
            else -> scheme.surface
        },
        fill = when {
            glass -> base.copy(alpha = if (dark) 0.14f else 0.10f)
            else -> base.copy(alpha = if (dark) 0.10f else 0.055f)
        },
        fillStrong = base.copy(alpha = if (dark) 0.20f else 0.10f),
        separator = base.copy(alpha = if (dark) 0.14f else 0.09f),
        label = scheme.onSurface,
        secondary = scheme.onSurface.copy(alpha = 0.62f),
        tertiary = scheme.onSurface.copy(alpha = 0.38f),
        accent = accent,
        onAccent = onAccent,
        accentSoft = accent.copy(alpha = if (dark) 0.22f else 0.12f),
    )
}

/** 现代界面的尺寸与字号规范 */
object ModernTokens {
    val PagePadding = 16.dp
    val CardRadius = 16.dp
    val PosterRadius = 12.dp
    val ChipHeight = 32.dp
    val FieldHeight = 40.dp
    val RowHeight = 52.dp
    val SheetRadius = 22.dp

    val LargeTitle = 30.sp
    val Title = 18.sp
    val Headline = 16.sp
    val Body = 15.sp
    val Subhead = 14.sp
    val Footnote = 13.sp
    val Caption = 11.sp
}

/** 收藏红（iOS 系统粉红） */
val ModernHeart = Color(0xFFFF375F)

/** 排行前三名的配色：金 / 银 / 铜 */
val ModernRankColors = listOf(Color(0xFFFF9F0A), Color(0xFF8E8E93), Color(0xFFC1814D))

/** 设置面板的图标底色，使用彩色方块 */
object ModernTileColors {
    val Orange = Color(0xFFFF9500)
    val Blue = Color(0xFF0A84FF)
    val Green = Color(0xFF34C759)
    val Red = Color(0xFFFF3B30)
    val Purple = Color(0xFFAF52DE)
    val Teal = Color(0xFF30B0C7)
    val Indigo = Color(0xFF5E5CE6)
    val Pink = Color(0xFFFF2D55)
    val Gray = Color(0xFF8E8E93)
    val Yellow = Color(0xFFFFCC00)
}
