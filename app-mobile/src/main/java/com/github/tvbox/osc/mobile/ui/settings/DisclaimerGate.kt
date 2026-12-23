package com.github.tvbox.osc.mobile.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import com.github.tvbox.osc.mobile.ui.adaptive.readableWidth
import com.github.tvbox.osc.mobile.ui.adaptive.windowLayout

/**
 * 首次启动的条款页：不同意直接退出，返回键不生效。
 * 竖屏上下排（标题 → 条款滚动 → 按钮）；横屏左右排：左侧标题和两个按钮常驻，右侧条款滚动，
 * 手机横放时按钮不会被挤出屏幕，平板/折叠屏上正文也不会拉成一整排长行。
 */
@Composable
fun DisclaimerGate(onAccept: () -> Unit, onDecline: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val layout = windowLayout()
    BackHandler { }

    Box(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            // 顶部一层淡淡的强调色光晕，和设置里的弹窗同一套气质
            .background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.08f), Color.Transparent), endY = 900f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .horizontalSafePadding(),
    ) {
        if (layout.landscape) {
            Row(
                Modifier
                    .readableWidth(1040.dp)
                    .fillMaxHeight()
                    .padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
            ) {
                Column(Modifier.weight(0.38f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    DisclaimerBadgeHeader()
                    Spacer(Modifier.weight(1f).heightIn(min = 24.dp))
                    // 横屏左栏按钮上下叠放，主操作在上
                    GateButtons(onAccept, onDecline, stacked = true)
                }
                Column(Modifier.weight(0.62f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    DisclaimerClauseList()
                }
            }
        } else {
            Column(
                Modifier
                    .readableWidth()
                    .fillMaxHeight()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Spacer(Modifier.height(12.dp))
                    DisclaimerBadgeHeader()
                    Spacer(Modifier.height(22.dp))
                    DisclaimerClauseList()
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(14.dp))
                GateButtons(onAccept, onDecline, stacked = false)
            }
        }
    }
}

@Composable
private fun GateButtons(onAccept: () -> Unit, onDecline: () -> Unit, stacked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val accept: @Composable (Modifier) -> Unit = { m ->
        Button(onClick = onAccept, shape = RoundedCornerShape(16.dp), modifier = m.height(52.dp)) {
            Text("同意并继续", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    val decline: @Composable (Modifier) -> Unit = { m ->
        OutlinedButton(
            onClick = onDecline,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, scheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.onSurface),
            modifier = m.height(52.dp),
        ) { Text("不同意并退出", fontSize = 15.sp, fontWeight = FontWeight.Medium) }
    }
    if (stacked) {
        accept(Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        decline(Modifier.fillMaxWidth())
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            decline(Modifier.weight(1f))
            accept(Modifier.weight(1.4f))
        }
    }
}
