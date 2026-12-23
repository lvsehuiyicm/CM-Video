package com.github.tvbox.osc.mobile.ui.player

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 使用 custom_icon.ttf 渲染字体图标。
 * 弹幕开关：dm_on = U+E802，dm_off = U+E801。
 */
private const val DmOnCode = "\uE802"
private const val DmOffCode = "\uE801"

private var cachedTypeface: Typeface? = null

private fun dmTypeface(context: android.content.Context): Typeface? {
    cachedTypeface?.let { return it }
    // 正式包里 assets 打进了 UI 插件，只有 Application 的 AssetManager 挂载了插件包；
    // Activity 的 assets 只看宿主 APK，读不到字体，图标会画成空的
    val tf = runCatching { Typeface.createFromAsset(context.applicationContext.assets, "fonts/custom_icon.ttf") }.getOrNull()
    if (tf != null) cachedTypeface = tf
    return tf
}

/** 用字体画一个图标；tint 传图标颜色 */
@Composable
internal fun DmFontIcon(
    code: String,
    iconSize: Dp,
    tint: Color,
    label: String,
) {
    val context = LocalContext.current
    val typeface = remember { dmTypeface(context) }
    Canvas(
        Modifier
            .size(iconSize)
            .semantics { contentDescription = label },
    ) {
        drawFontGlyph(typeface, code, iconSize, tint)
    }
}

@Composable
internal fun DmOnIcon(iconSize: Dp, tint: Color, label: String = "关闭弹幕") =
    DmFontIcon(DmOnCode, iconSize, tint, label)

@Composable
internal fun DmOffIcon(iconSize: Dp, tint: Color, label: String = "开启弹幕") =
    DmFontIcon(DmOffCode, iconSize, tint, label)

private fun DrawScope.drawFontGlyph(typeface: Typeface?, code: String, iconSize: Dp, tint: Color) {
    if (typeface == null) return
    val px = iconSize.toPx()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = px
        color = android.graphics.Color.argb(
            (tint.alpha * 255).toInt(),
            (tint.red * 255).toInt(),
            (tint.green * 255).toInt(),
            (tint.blue * 255).toInt(),
        )
        this.typeface = typeface
        textAlign = Paint.Align.CENTER
    }
    val metrics = paint.fontMetrics
    val baseline = this.size.height / 2f - (metrics.ascent + metrics.descent) / 2f
    drawContext.canvas.nativeCanvas.drawText(code, this.size.width / 2f, baseline, paint)
}
