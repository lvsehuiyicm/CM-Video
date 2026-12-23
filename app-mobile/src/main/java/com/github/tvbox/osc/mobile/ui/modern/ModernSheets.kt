package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay

/**
 * 现代底部面板：22 圆角、短抓手、左对齐粗标题 + 右上圆形关闭钮。
 * 始终恢复实底主题（壁纸下也可读），内容自己决定滚动。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModernSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BaseThemeOverlay {
        val palette = modernPalette()
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = null,
            shape = RoundedCornerShape(topStart = ModernTokens.SheetRadius, topEnd = ModernTokens.SheetRadius),
            // 顶部 inset 会随面板上滑高度增减留白，高度与锚点互相触发导致无限跳动
            contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
        ) {
            Column(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 7.dp)
                        .size(width = 36.dp, height = 5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.fillStrong),
                )
                if (title != null) {
                    // 标题和面板内容同一条 16 的左边距；关闭钮右缘也是 16
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                title,
                                color = palette.label,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    subtitle,
                                    color = palette.secondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                        actions()
                        Spacer(Modifier.width(8.dp))
                        ModernIconButton(ModernIcons.Close, "关闭", onClick = onDismiss, size = 30.dp, iconSize = 15.dp, tint = palette.secondary)
                    }
                }
                content()
            }
        }
    }
}

/** iOS 居中警告框：标题 + 说明 + 发丝线分隔的两枚按钮 */
@Composable
fun ModernAlert(
    title: String,
    message: String? = null,
    confirmLabel: String = "确定",
    dismissLabel: String = "取消",
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    BaseThemeOverlay {
        val palette = modernPalette()
        Dialog(onDismissRequest = onDismiss) {
            Column(
                Modifier
                    .width(280.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(title, color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    if (!message.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(message, color = palette.secondary, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
                    }
                }
                Hairline()
                Row(Modifier.fillMaxWidth().height(46.dp)) {
                    AlertAction(dismissLabel, palette.accent, FontWeight.Normal, Modifier.weight(1f), onDismiss)
                    Box(Modifier.width(0.6.dp).height(46.dp).background(palette.separator))
                    AlertAction(
                        confirmLabel,
                        if (destructive) Color(0xFFFF3B30) else palette.accent,
                        FontWeight.SemiBold,
                        Modifier.weight(1f),
                        onConfirm,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertAction(label: String, color: Color, weight: FontWeight, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(46.dp).rowClick(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = color, fontSize = 16.sp, fontWeight = weight)
    }
}
