package com.github.tvbox.osc.mobile.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Api
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.github.tvbox.osc.mobile.data.ApiLine
import com.github.tvbox.osc.mobile.ui.component.ChoiceOptionsDialog

/** 切换接口弹窗，对应 _ApiConfigSelectorDialog */
@Composable
fun ApiPickerDialog(
    lines: List<ApiLine>,
    activeUrl: String,
    onDismiss: () -> Unit,
    onManage: () -> Unit,
    onSwitch: (ApiLine) -> Unit,
    onDelete: (ApiLine, Boolean) -> Unit = { _, _ -> },
) {
    if (com.github.tvbox.osc.mobile.ui.theme.isModernUi()) {
        com.github.tvbox.osc.mobile.ui.modern.ModernApiSheet(lines, activeUrl, onDismiss, onManage, onSwitch, onDelete)
        return
    }
    var deleting by remember { mutableStateOf<ApiLine?>(null) }
    val scheme = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = scheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .width(320.dp)
                .heightIn(max = minOf(600.dp, com.github.tvbox.osc.mobile.ui.adaptive.adaptiveSheetHeight(0.85f, 0.9f))),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Api,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (lines.isEmpty()) "切换接口" else "切换接口（共 ${lines.size} 个）",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onManage) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "接口管理",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (lines.isEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Outlined.Api,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "暂无接口配置",
                            fontSize = 16.sp,
                            color = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = onManage) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("添加接口")
                        }
                    }
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        lines.forEach { line ->
                            ApiPickerRow(
                                name = line.name,
                                selected = line.url == activeUrl,
                                onClick = { onSwitch(line) },
                                onDelete = { deleting = line },
                            )
                        }
                    }
                }
            }
        }
    }
    deleting?.let { line ->
        ChoiceOptionsDialog(
            firstLabel = "只删列表接口",
            secondLabel = "连同源文件一起删",
            onFirst = { deleting = null; onDelete(line, false) },
            onSecond = { deleting = null; onDelete(line, true) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ApiPickerRow(name: String, selected: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) scheme.primaryContainer.copy(alpha = 0.3f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) scheme.primary else scheme.surfaceVariant)
                .border(
                    width = 2.dp,
                    color = if (selected) scheme.primary else scheme.outline,
                    shape = CircleShape,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = scheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "删除接口",
                tint = scheme.error,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
