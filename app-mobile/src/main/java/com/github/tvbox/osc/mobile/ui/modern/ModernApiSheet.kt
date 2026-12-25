package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.github.tvbox.osc.mobile.data.ApiLine
import com.github.tvbox.osc.mobile.ui.component.ConfirmDeleteDialog
import com.github.tvbox.osc.mobile.ui.component.rememberReorderableLazyListState
import com.github.tvbox.osc.mobile.ui.component.reorderLongPressDragHandle

/** 切换接口：分组列表，当前接口打勾，副标题是域名；长按上下拖动排序；右上角进接口管理 */
@Composable
fun ModernApiSheet(
    lines: List<ApiLine>,
    activeUrl: String,
    onDismiss: () -> Unit,
    onManage: () -> Unit,
    onSwitch: (ApiLine) -> Unit,
    onDelete: (ApiLine, Boolean) -> Unit = { _, _ -> },
    onReorder: (List<ApiLine>) -> Unit = {},
) {
    var deleting by remember { mutableStateOf<ApiLine?>(null) }
    ModernSheet(
        onDismiss = onDismiss,
        title = "切换接口",
        subtitle = if (lines.isEmpty()) null else "共 ${lines.size} 个 · 长按拖动排序",
        actions = { ModernIconButton(ModernIcons.Gear, "接口管理", onClick = onManage, size = 30.dp, iconSize = 16.dp) },
    ) {
        // 面板内取色，跟 ModernSheet 恢复的实底主题一致
        val palette = modernPalette()
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 36.dp)) {
                ModernEmpty(
                    icon = ModernIcons.Tv,
                    title = "暂无接口配置",
                    message = "添加一个 TVBox 接口地址后即可在这里切换",
                    actions = { ModernButton("添加接口", onClick = onManage, icon = ModernIcons.Plus) },
                )
            }
            return@ModernSheet
        }
        val listState = rememberLazyListState()
        val reorderState = rememberReorderableLazyListState(
            listState = listState,
            items = lines,
            keyOf = { it.raw },
            onCommit = onReorder,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.fill),
        ) {
            itemsIndexed(reorderState.workingItems, key = { _, line -> line.raw }) { index, line ->
                val selected = line.url == activeUrl
                val dragging = reorderState.isDragging(line.raw)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .then(if (!dragging) Modifier.animateItem() else Modifier)
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            if (dragging) {
                                translationY = reorderState.dragOffsetY
                                scaleX = 1.02f
                                scaleY = 1.02f
                                shadowElevation = 12f
                            }
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest
                            else palette.fill,
                        )
                        .then(
                            if (dragging) {
                                Modifier.border(1.5.dp, palette.accent.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                            } else Modifier,
                        )
                        .reorderLongPressDragHandle(reorderState, line.raw),
                ) {
                    ModernCell(
                        title = line.name,
                        subtitle = hostOf(line.url),
                        icon = ModernIcons.Tv,
                        iconTile = if (selected) palette.accent else ModernTileColors.Gray,
                        checked = selected,
                        titleColor = if (selected) palette.accent else null,
                        divider = index != reorderState.workingItems.lastIndex,
                        onClick = { onSwitch(line) },
                        trailing = {
                            ModernIconButton(
                                icon = ModernIcons.Trash,
                                contentDescription = "删除接口",
                                onClick = { deleting = line },
                                filled = false,
                                size = 34.dp,
                                iconSize = 17.dp,
                                tint = androidx.compose.ui.graphics.Color(0xFFFF3B30),
                            )
                        },
                    )
                }
            }
        }
    }
    deleting?.let { line ->
        ConfirmDeleteDialog(
                title = "删除这个接口？",
                onConfirm = { deleting = null; onDelete(line, false) },
                onDismiss = { deleting = null },
            )
    }
}

private fun hostOf(url: String): String =
    com.github.tvbox.osc.mobile.ui.local.LocalConfig.realPath(url)
        ?: runCatching { android.net.Uri.parse(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: url.take(48)
