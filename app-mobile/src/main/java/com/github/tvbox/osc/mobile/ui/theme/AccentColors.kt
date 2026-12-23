package com.github.tvbox.osc.mobile.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs

/** 强调色快捷选项；第一项是默认的钴蓝，原来的琥珀色保留在第二项 */
data class AccentPreset(val name: String, val argb: Int)

object AccentPresets {
    val Default = AccentPreset("钴蓝", 0xFF2F45FF.toInt())
    /** 旧版默认色；已存过主题的老用户仍是这个值，保持可选 */
    val Amber = AccentPreset("琥珀", 0xFFB9821A.toInt())

    val all = listOf(
        Default,
        Amber,
        AccentPreset("活力橙", 0xFFF97316.toInt()),
        AccentPreset("珊瑚红", 0xFFE5534B.toInt()),
        AccentPreset("樱花粉", 0xFFEC4899.toInt()),
        AccentPreset("薰衣草", 0xFF8B5CF6.toInt()),
        AccentPreset("靛蓝", 0xFF6366F1.toInt()),
        AccentPreset("天空蓝", 0xFF1E88E5.toInt()),
        AccentPreset("青碧", 0xFF06B6D4.toInt()),
        AccentPreset("翡翠绿", 0xFF10B981.toInt()),
        AccentPreset("抹茶", 0xFF7CB342.toInt()),
        AccentPreset("石墨", 0xFF607D8B.toInt()),
    )

    fun nameOf(argb: Int): String? = all.firstOrNull { it.argb == argb }?.name
}

/**
 * 一个强调色在浅/深两种底色上的取值。种子色本身不直接上屏：浅底上压暗到白字可读，
 * 深底上提亮到近黑底可读，所以用户随便挑多浅多深的颜色界面都不会糊。
 */
@Immutable
data class AccentTones(
    val light: Color,
    val onLight: Color,
    val lightContainer: Color,
    val onLightContainer: Color,
    val dark: Color,
    val onDark: Color,
    val darkContainer: Color,
    val onDarkContainer: Color,
)

/** 当前主题的强调色两套取值，供固定深色/浅色的模块（直播全屏等）取用 */
val LocalAccentTones = staticCompositionLocalOf { accentTones(AccentPresets.Default.argb) }

/** 默认钴蓝用手调色值（与启动图标一致），比自动推算的更干净 */
private val DefaultTones = AccentTones(
    light = Cobalt,
    onLight = Surface,
    lightContainer = CobaltSoft,
    onLightContainer = CobaltDeep,
    dark = NightCobalt,
    onDark = NightOnCobalt,
    darkContainer = NightCobaltSoft,
    onDarkContainer = NightCobalt,
)

/** 琥珀直接用原调好的色值，保证选了琥珀的老用户升级后外观不变 */
private val AmberTones = AccentTones(
    light = Amber,
    onLight = Surface,
    lightContainer = AmberSoft,
    onLightContainer = AmberDeep,
    dark = NightAmber,
    onDark = NightOnAmber,
    darkContainer = NightAmberSoft,
    onDarkContainer = NightAmber,
)

fun accentTones(seed: Int): AccentTones {
    if (seed == AccentPresets.Default.argb) return DefaultTones
    if (seed == AccentPresets.Amber.argb) return AmberTones
    val (h, rawS, rawL) = Color(seed).toHsl()
    // 近乎无彩色时保持中性灰，不硬加饱和度
    val s = rawS.coerceAtMost(0.9f)

    // 浅底主色：白字对比度 ≥ 3.3（琥珀原值约 3.3）
    var lightL = rawL.coerceIn(0.25f, 0.55f)
    var light = hsl(h, s, lightL)
    while (contrast(Color.White, light) < 3.3f && lightL > 0.12f) {
        lightL -= 0.01f
        light = hsl(h, s, lightL)
    }

    // 深底主色：相对深色画布对比度 ≥ 6
    var darkL = rawL.coerceIn(0.55f, 0.78f)
    var dark = hsl(h, s, darkL)
    while (contrast(dark, NightCanvas) < 6f && darkL < 0.9f) {
        darkL += 0.01f
        dark = hsl(h, s, darkL)
    }

    return AccentTones(
        light = light,
        onLight = Color.White,
        lightContainer = hsl(h, (s * 0.8f).coerceAtMost(0.8f), 0.88f),
        onLightContainer = hsl(h, s, 0.22f),
        dark = dark,
        onDark = hsl(h, (s * 0.6f).coerceAtMost(0.5f), 0.07f),
        darkContainer = hsl(h, s * 0.6f, 0.15f),
        onDarkContainer = dark,
    )
}

/** 浅色的轻微提亮版本，做两色渐变的起点（按钮/角标） */
fun Color.gradientStart(): Color {
    val (h, s, l) = toHsl()
    return hsl((h - 12f + 360f) % 360f, s, (l + 0.08f).coerceAtMost(0.85f))
}

/** WCAG 对比度 */
fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

private fun hsl(h: Float, s: Float, l: Float): Color =
    Color.hsl(h.coerceIn(0f, 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))

/** 返回 (色相 0..360, 饱和度 0..1, 亮度 0..1) */
fun Color.toHsl(): Triple<Float, Float, Float> {
    val r = red
    val g = green
    val b = blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    val d = max - min
    if (d < 1e-4f) return Triple(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f))
    val h = when (max) {
        r -> 60f * (((g - b) / d) % 6f)
        g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }
    return Triple((h + 360f) % 360f, s.coerceIn(0f, 1f), l)
}

/** 返回 (色相 0..360, 饱和度 0..1, 明度 0..1)，取色盘用 */
fun Color.toHsv(): Triple<Float, Float, Float> {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    return Triple(hsv[0], hsv[1], hsv[2])
}
