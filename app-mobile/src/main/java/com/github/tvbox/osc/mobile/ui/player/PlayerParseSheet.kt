package com.github.tvbox.osc.mobile.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import com.github.tvbox.osc.mobile.data.push.MobilePlayResolver

/** 解析线路：默认解析 / 接口里配的解析器 / 直连，选了就用原始页面地址重解析 */
@Composable
internal fun PlayerParsePanel(
    session: PlayerSession,
    onDismiss: () -> Unit,
    maxPanelHeight: Dp? = null,
    anchorTop: Dp? = null,
    visible: Boolean = true,
) {
    val options = remember { MobilePlayResolver.options() }
    val current = session.parseFrom
    PlayerPanel(
        title = "解析线路",
        subtitle = when {
            session.reparseBusy -> "正在解析…"
            current.isBlank() -> "当前：直连"
            else -> "当前：$current"
        },
        maxPanelHeight = maxPanelHeight,
        anchorTop = anchorTop,
        visible = visible,
        onDismiss = onDismiss,
    ) {
        options.forEachIndexed { index, option ->
            PanelRow(
                title = option.label,
                detail = option.detail,
                selected = when (option.target) {
                    MobilePlayResolver.ParseTarget.Direct -> current.isBlank()
                    else -> option.label == current
                },
            ) {
                session.reparse(option.target)
                onDismiss()
            }
            if (index != options.lastIndex) PanelDivider()
        }
    }
}
