package com.github.tvbox.osc.mobile.ui.home.rfw

import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily as NativeFontFamily
import android.graphics.fonts.FontStyle
import android.os.Build
import android.util.Xml
import androidx.compose.ui.text.font.FontFamily
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Flutter（Skia 的 SkFontMgr_android）在 Android 上直接解析 /system/etc/fonts.xml 选字体：
 * 默认字体 = 第一个 family，中文走 lang="zh-Hans" 的回退 family，每个字重对应 fonts.xml 里的
 * 一条 <font weight=…> 和它的 <axis tag="wght" stylevalue=…/>。
 *
 * 系统自己的 Typeface 在厂商 ROM 上常常另有一套字重映射（例如澎湃 OS 的 MiSans 可变字重），
 * 同样写 w900，Compose 会比 PeekPro 粗一大截。这里按 fonts.xml 原样复刻 Skia 的选择，
 * 主题文字的粗细才和 PeekPro 一致。API 29 以下没有 CustomFallbackBuilder，退回系统默认。
 */
internal object RfwSystemFonts {

    private data class Entry(val file: File, val weight: Int, val italic: Boolean, val index: Int, val axes: String)

    private data class Families(val primary: List<Entry>, val cjk: List<Entry>)

    private val families: Families? by lazy { runCatching { parse() }.getOrNull() }
    private val cache = ConcurrentHashMap<Int, FontFamily>()

    /** weight 100..900、是否斜体 → 对应 PeekPro 的字体；不可用时返回 null 用系统默认 */
    fun family(weight: Int, italic: Boolean): FontFamily? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val f = families ?: return null
        val key = weight * 2 + if (italic) 1 else 0
        cache[key]?.let { return it }
        val typeface = runCatching { build(f, weight, italic) }.getOrNull() ?: return null
        return FontFamily(typeface).also { cache[key] = it }
    }

    /** CSS 字体匹配（Skia 同款）：先找同样式，再按字重就近；>500 时优先更粗的 */
    private fun pick(entries: List<Entry>, weight: Int, italic: Boolean): Entry? {
        val sameStyle = entries.filter { it.italic == italic }.ifEmpty { entries }
        sameStyle.firstOrNull { it.weight == weight }?.let { return it }
        return sameStyle.minByOrNull { e ->
            val d = abs(e.weight - weight)
            when {
                weight in 400..500 -> if (e.weight in weight..500) d else d + 1000
                weight > 500 -> if (e.weight > weight) d else d + 1000
                else -> if (e.weight < weight) d else d + 1000
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun nativeFamily(e: Entry): NativeFontFamily {
        val font = Font.Builder(e.file)
            .setWeight(e.weight.coerceIn(1, 1000))
            .setSlant(if (e.italic) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT)
            .setTtcIndex(e.index)
            .apply { if (e.axes.isNotEmpty()) setFontVariationSettings(e.axes) }
            .build()
        return NativeFontFamily.Builder(font).build()
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun build(f: Families, weight: Int, italic: Boolean): Typeface? {
        val primary = pick(f.primary, weight, italic) ?: return null
        val builder = Typeface.CustomFallbackBuilder(nativeFamily(primary))
        pick(f.cjk, weight, italic)?.takeIf { it.file != primary.file }?.let { builder.addCustomFallback(nativeFamily(it)) }
        return builder
            .setSystemFallback("sans-serif")
            .setStyle(FontStyle(primary.weight, if (italic) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT))
            .build()
    }

    private fun parse(): Families? {
        val xml = File("/system/etc/fonts.xml").takeIf { it.canRead() } ?: return null
        val dir = File("/system/fonts")
        val all = ArrayList<Pair<String?, List<Entry>>>() // lang → entries
        xml.inputStream().use { input ->
            val p = Xml.newPullParser()
            p.setInput(input, null)
            var lang: String? = null
            var inFamily = false
            var entries = ArrayList<Entry>()
            var fontWeight = 400
            var fontItalic = false
            var fontIndex = 0
            var fontFile = StringBuilder()
            var axes = ArrayList<String>()
            var inFont = false
            while (true) {
                when (p.next()) {
                    XmlPullParser.END_DOCUMENT -> break
                    XmlPullParser.START_TAG -> when (p.name) {
                        "family" -> {
                            inFamily = true
                            lang = p.getAttributeValue(null, "lang")
                            entries = ArrayList()
                        }
                        "font" -> if (inFamily) {
                            inFont = true
                            fontWeight = p.getAttributeValue(null, "weight")?.toIntOrNull() ?: 400
                            fontItalic = p.getAttributeValue(null, "style") == "italic"
                            fontIndex = p.getAttributeValue(null, "index")?.toIntOrNull() ?: 0
                            fontFile = StringBuilder()
                            axes = ArrayList()
                        }
                        "axis" -> if (inFont) {
                            val tag = p.getAttributeValue(null, "tag")
                            val value = p.getAttributeValue(null, "stylevalue")
                            if (tag != null && value != null) axes += "'$tag' $value"
                        }
                    }
                    XmlPullParser.TEXT -> if (inFont) fontFile.append(p.text)
                    XmlPullParser.END_TAG -> when (p.name) {
                        "font" -> if (inFont) {
                            inFont = false
                            val file = File(dir, fontFile.toString().trim())
                            if (file.canRead()) entries += Entry(file, fontWeight, fontItalic, fontIndex, axes.joinToString(","))
                        }
                        "family" -> {
                            inFamily = false
                            if (entries.isNotEmpty()) all += lang to entries
                        }
                    }
                }
            }
        }
        val primary = all.firstOrNull()?.second ?: return null
        val cjk = all.firstOrNull { (l, _) -> l?.split(',', ' ')?.any { it == "zh-Hans" || it == "zh" } == true }?.second.orEmpty()
        return Families(primary, cjk)
    }
}
