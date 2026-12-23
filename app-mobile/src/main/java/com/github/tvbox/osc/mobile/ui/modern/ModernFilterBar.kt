package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.FilterGroup
import com.github.tvbox.osc.mobile.ui.home.centerLazyItem
import com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig
import kotlinx.coroutines.flow.first

private const val ExpandThreshold = 5
private const val MaxRows = 4

/** 筛选栏：每组一行横滑的文字胶囊，选中强调色淡底；组多时栏内上下滑 */
@Composable
internal fun ModernFilterBar(
    groups: List<FilterGroup>,
    selected: Map<String, String>,
    onSelect: (String, String) -> Unit,
) {
    val palette = modernPalette()
    var sheetGroup by remember { mutableStateOf<FilterGroup?>(null) }
    // 横屏手机屏高只有三百多 dp：筛选最多露两行，其余进「更多」，列表才放得下
    val maxRows = if (com.github.tvbox.osc.mobile.ui.adaptive.windowLayout().let { it.landscape && it.heightDp < 720 }) 2 else MaxRows
    val rows = groups.size.coerceAtMost(maxRows)
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        LazyColumn(Modifier.height((40 * rows).dp)) {
            // 源站可能返回重复 key，带索引
            itemsIndexed(groups, key = { index, group -> "${group.key}#$index" }) { _, group ->
                val rowState = rememberLazyListState()
                val value = selected[group.key].orEmpty()
                var rowInit by remember { mutableStateOf(true) }
                LaunchedEffect(value, group.options.size) {
                    val index = group.options.indexOfFirst { it.value == value }
                    if (index < 0) return@LaunchedEffect
                    snapshotFlow { rowState.layoutInfo.totalItemsCount }.first { it > 0 }
                    centerLazyItem(rowState, index, animate = !rowInit)
                    rowInit = false
                }
                val canExpand = group.options.size > ExpandThreshold
                Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(
                        state = rowState,
                        modifier = Modifier.weight(1f).fillMaxHeight().horizontalFadingEdges(start = 8.dp, end = 18.dp),
                        // 起点 18 + 胶囊内边距 11 = 文字在 29，与分类页签文字（16 + 13）左对齐
                        contentPadding = PaddingValues(start = ModernTokens.PagePadding + 2.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(LocalThemeConfig.current.filterItemSpacingDp.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        itemsIndexed(group.options, key = { i, o -> "${o.name}\u0000${o.value}#$i" }) { _, option ->
                            val on = option.value == value
                            FilterOptionText(option.name, on) { if (!on) onSelect(group.key, option.value) }
                        }
                    }
                    if (canExpand) {
                        // 与分类栏右侧工具同一条竖线对齐
                        ModernIconButton(
                            ModernIcons.ChevronDown,
                            "展开${group.name.ifEmpty { "筛选" }}",
                            onClick = { sheetGroup = group },
                            modifier = Modifier.padding(end = 8.dp),
                            size = 34.dp,
                            iconSize = 17.dp,
                            tint = palette.secondary,
                            filled = false,
                        )
                    }
                }
            }
        }
        if (groups.size > maxRows) {
            Text(
                "上下滑动查看更多筛选",
                color = palette.tertiary,
                fontSize = 10.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }

    sheetGroup?.let { group ->
        ModernOptionSheet(
            title = group.name.ifEmpty { "全部筛选" },
            subtitle = "共 ${group.options.size} 项",
            options = group.options.map { it.value to it.name },
            selected = selected[group.key].orEmpty(),
            onPick = { picked ->
                sheetGroup = null
                if (picked != selected[group.key].orEmpty()) onSelect(group.key, picked)
            },
            onDismiss = { sheetGroup = null },
        )
    }
}

@Composable
private fun FilterOptionText(name: String, selected: Boolean, onClick: () -> Unit) {
    val palette = modernPalette()
    val bg by animateColorAsState(if (selected) palette.accentSoft else palette.canvas.copy(alpha = 0f), tween(180), label = "optBg")
    Box(
        Modifier
            .height(28.dp)
            .modernClick(pressed = 0.94f, onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            // 未选中项是透明文字，去掉固定留白后，0dp 设置才会真正贴合。
            .padding(horizontal = if (selected) 11.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name,
            color = if (selected) palette.accent else palette.secondary,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 多选项弹窗（全部分类、单个筛选组）：流式胶囊，点中即选并关闭 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModernOptionSheet(
    title: String,
    subtitle: String?,
    options: List<Pair<String, String>>,
    selected: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModernSheet(onDismiss = onDismiss, title = title, subtitle = subtitle) {
        FlowRow(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            options.forEach { (value, label) ->
                ModernChip(label, selected = value == selected, onClick = { onPick(value) }, height = 36.dp)
            }
        }
    }
}
