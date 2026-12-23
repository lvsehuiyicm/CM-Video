package com.github.tvbox.osc.mobile.ui.home.rfw

import kotlin.math.max
import kotlin.math.min

/**
 * 从主题源码里推一组代表色，主题卡片的示意图用：背景、卡片面、两个强调色、文字色。
 * 只做静态分析，不渲染，列表里几十张卡片也没有成本。
 */
data class RfwThemePalette(
    val background: Long,
    val surface: Long,
    val accent: Long,
    val accent2: Long,
    val text: Long,
    val gradient: List<Long>,
) {
    val dark: Boolean get() = luminance(background) < 0.45

    companion object {
        private val cache = HashMap<Int, RfwThemePalette>()

        fun of(source: String): RfwThemePalette = synchronized(cache) {
            cache.getOrPut(source.hashCode()) { compute(source) }
        }

        private fun compute(source: String): RfwThemePalette {
            val counts = LinkedHashMap<Long, Int>()
            Regex("""0x([0-9a-fA-F]{8})\b""").findAll(source).forEach { m ->
                val v = m.groupValues[1].toLong(16)
                if ((v ushr 24) and 0xFF >= 0xE0) {
                    val opaque = v or 0xFF000000L
                    counts[opaque] = (counts[opaque] ?: 0) + 1
                }
            }
            val rootGradient = rootGradient(source)
            val background = RfwHomeData.sourceTopBackdropColor(source)?.let { it or 0xFF000000L }
                ?: counts.keys.firstOrNull() ?: 0xFF1D1B20L
            val bgDark = luminance(background) < 0.45
            val ranked = counts.entries.sortedByDescending { it.value }.map { it.key }
            val accents = ranked.filter { saturation(it) > 0.38 && contrast(it, background) > 0.12 }
            val accent = accents.firstOrNull() ?: if (bgDark) 0xFF8AB4FFL else 0xFF3B6EF5L
            val accent2 = accents.firstOrNull { hueDistance(it, accent) > 40 } ?: accents.getOrNull(1) ?: accent
            val surface = ranked.firstOrNull { it != background && saturation(it) < 0.4 && (luminance(it) < 0.45) == bgDark && contrast(it, background) in 0.02..0.25 }
                ?: blend(background, if (bgDark) 0xFFFFFFFFL else 0xFF000000L, 0.08)
            val text = ranked.firstOrNull { contrast(it, background) > 0.55 && saturation(it) < 0.3 }
                ?: if (bgDark) 0xFFF2F2F2L else 0xFF1A1A1AL
            return RfwThemePalette(background, surface, accent, accent2, text, rootGradient.ifEmpty { listOf(background, background) })
        }

        /** root Container 的渐变色（蓝天白云这类整屏渐变） */
        private fun rootGradient(source: String): List<Long> {
            val root = Regex("""widget\s+root\s*=\s*Container\s*\(""").find(source) ?: return emptyList()
            val rest = source.substring(root.range.last + 1)
            val header = rest.substring(0, Regex("""\bchild\s*:""").find(rest)?.range?.first ?: min(1600, rest.length))
            val colors = Regex("""\bcolors\s*:\s*\[([^\]]*)]""").find(header)?.groupValues?.get(1) ?: return emptyList()
            return Regex("""0x([0-9a-fA-F]{8})""").findAll(colors).map { it.groupValues[1].toLong(16) or 0xFF000000L }.toList()
        }

        private fun ch(c: Long, shift: Int) = ((c shr shift) and 0xFF) / 255.0
        fun luminance(c: Long): Double = 0.2126 * ch(c, 16) + 0.7152 * ch(c, 8) + 0.0722 * ch(c, 0)
        private fun contrast(a: Long, b: Long) = kotlin.math.abs(luminance(a) - luminance(b))
        private fun saturation(c: Long): Double {
            val r = ch(c, 16); val g = ch(c, 8); val b = ch(c, 0)
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            return if (mx == 0.0) 0.0 else (mx - mn) / mx
        }
        private fun hue(c: Long): Double {
            val r = ch(c, 16); val g = ch(c, 8); val b = ch(c, 0)
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
            if (d == 0.0) return 0.0
            val h = when (mx) { r -> ((g - b) / d) % 6; g -> (b - r) / d + 2; else -> (r - g) / d + 4 }
            return (h * 60 + 360) % 360
        }
        private fun hueDistance(a: Long, b: Long): Double { val d = kotlin.math.abs(hue(a) - hue(b)); return min(d, 360 - d) }
        private fun blend(a: Long, b: Long, t: Double): Long {
            fun mix(s: Int) = ((ch(a, s) * (1 - t) + ch(b, s) * t) * 255).toLong().coerceIn(0, 255) shl s
            return 0xFF000000L or mix(16) or mix(8) or mix(0)
        }
    }
}
