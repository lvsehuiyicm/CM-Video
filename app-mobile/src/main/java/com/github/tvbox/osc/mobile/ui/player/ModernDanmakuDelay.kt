package com.github.tvbox.osc.mobile.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.modern.ModernButton
import com.github.tvbox.osc.mobile.ui.modern.ModernChip
import com.github.tvbox.osc.mobile.ui.modern.ModernIconButton
import com.github.tvbox.osc.mobile.ui.modern.ModernIcons
import com.github.tvbox.osc.mobile.ui.modern.ModernSegmented
import com.github.tvbox.osc.mobile.ui.modern.modernPalette

/** 弹幕时延现代版：大号当前值 + 提前/延后分段 + 分钟/秒步进器 + 快捷档 + 取消/确认（计算与经典一致） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModernDanmakuDelay(session: PlayerSession, onDismiss: () -> Unit) {
    val palette = modernPalette()
    val initial = session.danmakuOffsetMs
    var ahead by remember { mutableStateOf(initial >= 0) }
    var minutes by remember { mutableIntStateOf((kotlin.math.abs(initial) / 60_000L).toInt()) }
    var seconds by remember { mutableStateOf(String.format("%.1f", (kotlin.math.abs(initial) % 60_000L) / 1000f)) }
    fun offsetMs(): Long {
        val total = minutes.coerceIn(0, 120) * 60_000L + ((seconds.toFloatOrNull() ?: 0f) * 1000).toLong()
        return (if (ahead) total else -total).coerceIn(-7_200_000L, 7_200_000L)
    }
    fun apply(offset: Long) {
        ahead = offset >= 0
        minutes = (kotlin.math.abs(offset) / 60_000L).toInt()
        seconds = String.format("%.1f", (kotlin.math.abs(offset) % 60_000L) / 1000f)
    }

    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.fill).padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                session.formatDanmakuOffset(offsetMs()),
                color = palette.label,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            Text("正值提前、负值延后，最长 120 分钟", color = palette.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(14.dp))
        ModernSegmented(listOf("提前", "延后"), if (ahead) 0 else 1, onSelect = { ahead = it == 0 })
        Spacer(Modifier.height(12.dp))
        Stepper("分钟", "$minutes", onMinus = { if (minutes > 0) minutes-- }, onPlus = { if (minutes < 120) minutes++ }) { text ->
            minutes = (text.toIntOrNull() ?: 0).coerceIn(0, 120)
        }
        Spacer(Modifier.height(8.dp))
        Stepper(
            "秒",
            seconds,
            onMinus = { seconds = String.format("%.1f", ((seconds.toFloatOrNull() ?: 0f) - 0.1f).coerceAtLeast(0f)) },
            onPlus = { seconds = String.format("%.1f", ((seconds.toFloatOrNull() ?: 0f) + 0.1f).coerceAtMost(59.9f)) },
        ) { text -> seconds = String.format("%.1f", (text.toFloatOrNull() ?: 0f).coerceIn(0f, 59.9f)) }
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("延后1分" to -60_000L, "延后10秒" to -10_000L, "重置" to 0L, "提前10秒" to 10_000L, "提前1分" to 60_000L)
                .forEach { (label, offset) -> ModernChip(label, selected = false, onClick = { apply(offset) }) }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModernButton("取消", onClick = onDismiss, prominent = false, modifier = Modifier.weight(1f))
            ModernButton(
                "确认",
                onClick = {
                    session.setDanmakuOffset(offsetMs())
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 一行步进器：标题 · − · 可输入的数值 · + */
@Composable
private fun Stepper(title: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit, onInput: (String) -> Unit) {
    val palette = modernPalette()
    var editing by remember { mutableStateOf<String?>(null) }
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp)).background(palette.fill).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = palette.label, fontSize = 16.sp, modifier = Modifier.weight(1f))
        ModernIconButton(ModernIcons.Minus, "减少", onClick = { editing = null; onMinus() }, size = 34.dp, iconSize = 16.dp, background = palette.fillStrong)
        Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) {
            BasicTextField(
                value = editing ?: value,
                onValueChange = { text ->
                    editing = text
                    onInput(text)
                },
                singleLine = true,
                textStyle = TextStyle(color = palette.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, fontFeatureSettings = "tnum"),
                cursorBrush = SolidColor(palette.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
        ModernIconButton(ModernIcons.Plus, "增加", onClick = { editing = null; onPlus() }, size = 34.dp, iconSize = 16.dp, background = palette.fillStrong)
    }
}
