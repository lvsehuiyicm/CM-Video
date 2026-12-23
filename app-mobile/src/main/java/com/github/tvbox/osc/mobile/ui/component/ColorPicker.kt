package com.github.tvbox.osc.mobile.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.mobile.ui.theme.parseHexColor
import com.github.tvbox.osc.mobile.ui.theme.toHexColor
import com.github.tvbox.osc.mobile.ui.theme.toHsv

/** 彩虹色相条 */
val HueStops = listOf(
    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF00FFFF),
    Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
)

/**
 * 取色盘：饱和度/明度面板 + 色相条 + HEX 输入，[preview] 槽位给调用方展示这个颜色的实际效果。
 */
@Composable
fun ColorPickerDialog(
    initial: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    title: String = "选择颜色",
    confirmText: String = "使用",
    preview: @Composable (Color) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val start = remember(initial) { Color(initial).toHsv() }
    var hue by remember { mutableFloatStateOf(start.first) }
    var sat by remember { mutableFloatStateOf(start.second) }
    var value by remember { mutableFloatStateOf(start.third) }
    var hex by remember { mutableStateOf(initial.toHexColor()) }
    val color = Color.hsv(hue, sat, value)

    com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay {
    val scheme = MaterialTheme.colorScheme
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = scheme.surface,
            title = { Text(title, color = scheme.onSurface) },
            text = {
                Column {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                            .pointerInput(Unit) {
                                fun pick(p: Offset) {
                                    sat = (p.x / size.width).coerceIn(0f, 1f)
                                    value = 1f - (p.y / size.height).coerceIn(0f, 1f)
                                    hex = Color.hsv(hue, sat, value).toArgb().toHexColor()
                                }
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    pick(down.position)
                                    down.consume()
                                    drag(down.id) { change ->
                                        pick(change.position)
                                        change.consume()
                                    }
                                }
                            }
                            .drawWithContent {
                                drawContent()
                                val center = Offset(sat * size.width, (1f - value) * size.height)
                                drawCircle(Color.Black.copy(alpha = 0.35f), radius = 11.dp.toPx(), center = center, style = Stroke(4.dp.toPx()))
                                drawCircle(Color.White, radius = 11.dp.toPx(), center = center, style = Stroke(2.5.dp.toPx()))
                            },
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Brush.horizontalGradient(HueStops))
                            .pointerInput(Unit) {
                                fun pick(p: Offset) {
                                    hue = (p.x / size.width).coerceIn(0f, 1f) * 360f
                                    hex = Color.hsv(hue, sat, value).toArgb().toHexColor()
                                }
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    pick(down.position)
                                    down.consume()
                                    drag(down.id) { change ->
                                        pick(change.position)
                                        change.consume()
                                    }
                                }
                            }
                            .drawWithContent {
                                drawContent()
                                val r = size.height / 2f
                                val x = (hue / 360f * size.width).coerceIn(r, size.width - r)
                                drawCircle(Color.hsv(hue, 1f, 1f), radius = r - 3.dp.toPx(), center = Offset(x, r))
                                drawCircle(Color.White, radius = r - 2.dp.toPx(), center = Offset(x, r), style = Stroke(2.5.dp.toPx()))
                            },
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(color)
                                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(10.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        OutlinedTextField(
                            value = hex,
                            onValueChange = { text ->
                                hex = text.take(7)
                                val digits = text.trim().removePrefix("#")
                                if (digits.length == 6) {
                                    parseHexColor(digits)?.let { argb ->
                                        val (h, s, v) = Color(argb).toHsv()
                                        hue = h
                                        sat = s
                                        value = v
                                    }
                                }
                            },
                            singleLine = true,
                            label = { Text("HEX") },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = scheme.onSurface),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    preview(color)
                }
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(color.toArgb()) }) { Text(confirmText, color = scheme.primary) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        )
    }
}

