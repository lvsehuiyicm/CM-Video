package com.github.tvbox.osc.mobile.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** 只有选项、没有标题和正文的弹窗（xu 定版：点垃圾桶/铅笔只出现选项，其他字都不要）。 */
@Composable
fun ChoiceOptionsDialog(
    firstLabel: String,
    secondLabel: String,
    onFirst: () -> Unit,
    onSecond: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Surface(color = scheme.surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column {
                Text(
                    firstLabel,
                    color = scheme.primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().height(54.dp).clickable(onClick = onFirst).padding(top = 16.dp),
                )
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    secondLabel,
                    color = scheme.error,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().height(54.dp).clickable(onClick = onSecond).padding(top = 16.dp),
                )
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    "取消",
                    color = scheme.onSurfaceVariant,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().height(54.dp).clickable(onClick = onDismiss).padding(top = 16.dp),
                )
            }
        }
    }
}
