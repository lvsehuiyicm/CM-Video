package com.github.tvbox.osc.mobile.ui.image

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.pow
import kotlin.math.roundToInt

private val bandToneCache = object : LruCache<String, TopBandTone>(48) {}

// 解码边长，要留够行数切出状态栏那一小条
private const val SampleSidePx = 128

// 背景合成：清晰层 0.28 + 模糊层 0.74 叠起来的不透明度，其余露出 0xFF0D1014 底色
private const val ImageOpacity = 0.8128f
private const val CanvasLuma = 0.0048f

// 遮罩组（纯黑 8% + 纵向顶部 2%~8% + 横向边缘 8%）留存的亮度比例
private const val MaskKeep = 0.87f

// 白图标在该亮度下仍看得清（WCAG 非文本图形界线），低于它才换深色图标
private const val WhiteMinContrast = 3f
// 条带里最亮那一片也得留够对比度，否则白图标压上去发糊
private const val BrightMinContrast = 2f
// 换向留 15% 余量，轮换到亮度接近的两张图不来回跳
private const val Hysteresis = 1.15f

/** 顶部条带的两个观测值：中位亮度代表整体观感，最高分位亮度代表最亮的局部 */
internal data class TopBandTone(val median: Float, val brightest: Float)

/**
 * 按背景图顶部条带的亮度决定状态栏图标用浅色还是深色。
 * [topFraction] 是条带高度占图高的比例（状态栏高度 / 屏高），
 * [screenAspect] 是屏幕宽高比，用来还原 Crop 之后真正露出来的那一段。
 * 采样没回来、或图加载失败时返回 [fallback]。
 */
@Composable
fun rememberBackdropLightIcons(
    url: String?,
    topFraction: Float,
    screenAspect: Float,
    fallback: Boolean,
    resetKey: Any? = Unit,
): Boolean {
    val context = LocalContext.current
    // 同一部片换图沿用上一张的结论，换片回到默认值
    var light by remember(resetKey) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(url, topFraction, screenAspect) {
        val tone = url?.takeIf { it.isNotBlank() }?.let { bandTone(context, it, topFraction, screenAspect) }
        if (tone != null) light = lightIconsOver(tone, light ?: fallback)
    }
    return light ?: fallback
}

/**
 * [median]/[brightest] 是屏幕实际看到的相对亮度。
 * 默认给白图标（沉浸页底部本来就压暗），只有背景亮到白图标看不清才切深色。
 */
internal fun lightIconsOver(tone: TopBandTone, previous: Boolean): Boolean {
    val white = 1.05f / (tone.median + 0.05f)
    if (1.05f / (tone.brightest + 0.05f) < BrightMinContrast) return false
    // 当前是白图标时按低门槛保持，当前是深图标时按高门槛才切回
    return white >= if (previous) WhiteMinContrast / Hysteresis else WhiteMinContrast * Hysteresis
}

/** Crop 铺满后水平方向露出来的图宽比例（图比屏幕宽就居中裁两侧，否则整幅都露） */
internal fun visibleColumnFraction(imageAspect: Float, screenAspect: Float): Float =
    if (imageAspect > screenAspect && imageAspect > 0f) {
        (screenAspect / imageAspect).coerceIn(0f, 1f)
    } else {
        1f
    }

private suspend fun bandTone(
    context: Context,
    raw: String,
    topFraction: Float,
    screenAspect: Float,
): TopBandTone? {
    val rows = topFraction.coerceIn(0.04f, 0.5f)
    val key = "$raw#${(rows * 100).toInt()}#${(screenAspect * 100).toInt()}"
    bandToneCache.get(key)?.let { return it }
    val request = picSampleRequest(context, raw, SampleSidePx) ?: return null
    val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return null
    val tone = withContext(Dispatchers.Default) {
        val bitmap = runCatching { image.toBitmap() }.getOrNull() ?: return@withContext null
        runCatching { topBandTone(bitmap, rows, screenAspect) }.getOrNull()
    }
    if (tone != null) bandToneCache.put(key, tone)
    return tone
}

/**
 * 顶部条带的亮度分布：取中位当整体观感、取高分位当最亮的一片，都按背景浓度折回屏幕亮度。
 * 只统计 Crop 之后真正露出来的那几列，被裁掉的两侧不参与。
 */
private fun topBandTone(bitmap: Bitmap, topFraction: Float, screenAspect: Float): TopBandTone {
    val imageAspect = bitmap.width.toFloat() / bitmap.height
    val columns = (bitmap.width * visibleColumnFraction(imageAspect, screenAspect)).toInt()
        .coerceIn(1, bitmap.width)
    val rows = (bitmap.height * topFraction).roundToInt().coerceIn(2, bitmap.height)
    val pixels = IntArray(columns * rows)
    bitmap.getPixels(pixels, 0, columns, (bitmap.width - columns) / 2, 0, columns, rows)
    val tones = FloatArray(pixels.size)
    for (i in pixels.indices) {
        val p = pixels[i]
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        tones[i] = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
    }
    tones.sort()
    return TopBandTone(
        median = screenLuma(linearLuma(tones[tones.size / 2])),
        brightest = screenLuma(linearLuma(tones[(tones.size * 9) / 10])),
    )
}

private fun screenLuma(imageLuma: Float): Float =
    (imageLuma * ImageOpacity + CanvasLuma * (1f - ImageOpacity)) * MaskKeep

/** sRGB 分量转线性光 */
private fun linearLuma(channel: Float): Float =
    if (channel <= 0.03928f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)
