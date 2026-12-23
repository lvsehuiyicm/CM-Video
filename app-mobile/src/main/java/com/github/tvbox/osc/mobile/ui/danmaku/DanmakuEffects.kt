package com.github.tvbox.osc.mobile.ui.danmaku

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import com.github.tvbox.osc.mobile.ui.player.ProSettingSlider
import com.github.tvbox.osc.mobile.ui.player.ProSwitchRow
import com.github.tvbox.osc.util.DanmuHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 特效开关组。特效是引擎里正常的滚动弹幕，只是绘制时套了层皮肤，
 * 所以这里只有开关和密度，没有字号、速度那些参数——那些跟着普通弹幕走。
 */
@Composable
internal fun DanmakuEffectsSettings(
    showReset: Boolean = false,
    onChanged: () -> Unit = {},
) {
    var enabled by remember { mutableStateOf(DanmuHelper.isEffectEnabled()) }
    var step by remember { mutableIntStateOf(DanmuHelper.getEffectStep()) }
    var heart by remember { mutableStateOf(DanmuHelper.effectHeart()) }
    var aurora by remember { mutableStateOf(DanmuHelper.effectAurora()) }
    var blossom by remember { mutableStateOf(DanmuHelper.effectBlossom()) }
    var badge by remember { mutableStateOf(DanmuHelper.effectBadge()) }
    var candy by remember { mutableStateOf(DanmuHelper.effectCandy()) }
    var sword by remember { mutableStateOf(DanmuHelper.effectSword()) }
    val scheme = MaterialTheme.colorScheme

    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Text(
            "每 $step 条普通弹幕挑 1 条带皮肤，弹幕密的时候特效也跟着密。",
            fontSize = 11.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        )
        ProSwitchRow("启用特效弹幕", enabled) { value ->
            enabled = value
            DanmuHelper.setEffectEnabled(value)
            onChanged()
        }
        ProSettingSlider(
            label = "特效密度",
            value = step.toFloat(),
            range = 2f..12f,
            valueLabel = "1 / $step",
            onReset = {
                step = 4
                DanmuHelper.setEffectStep(step)
                onChanged()
            },
            onChange = { step = it.roundToInt() },
            onCommit = {
                DanmuHelper.setEffectStep(step)
                onChanged()
            },
        )
        ProSwitchRow("爱心跳动", heart) { value ->
            heart = value
            DanmuHelper.setEffectHeart(value)
            onChanged()
        }
        ProSwitchRow("臻彩流光", aurora) { value ->
            aurora = value
            DanmuHelper.setEffectAurora(value)
            onChanged()
        }
        ProSwitchRow("樱花飘落", blossom) { value ->
            blossom = value
            DanmuHelper.setEffectBlossom(value)
            onChanged()
        }
        ProSwitchRow("主演徽章", badge) { value ->
            badge = value
            DanmuHelper.setEffectBadge(value)
            onChanged()
        }
        ProSwitchRow("CP 糖果", candy) { value ->
            candy = value
            DanmuHelper.setEffectCandy(value)
            onChanged()
        }
        ProSwitchRow("剑匣流光", sword) { value ->
            sword = value
            DanmuHelper.setEffectSword(value)
            onChanged()
        }
        if (showReset) {
            TextButton(
                onClick = {
                    DanmuHelper.resetEffects()
                    enabled = DanmuHelper.isEffectEnabled()
                    step = DanmuHelper.getEffectStep()
                    heart = DanmuHelper.effectHeart()
                    aurora = DanmuHelper.effectAurora()
                    blossom = DanmuHelper.effectBlossom()
                    badge = DanmuHelper.effectBadge()
                    candy = DanmuHelper.effectCandy()
                    sword = DanmuHelper.effectSword()
                    onChanged()
                },
                modifier = Modifier.align(Alignment.End),
            ) { Text("恢复特效默认") }
        }
    }
}
