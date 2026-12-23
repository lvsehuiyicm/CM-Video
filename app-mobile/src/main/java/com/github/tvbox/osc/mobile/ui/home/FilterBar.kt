package com.github.tvbox.osc.mobile.ui.home

import com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.FilterGroup
import com.github.tvbox.osc.mobile.data.FilterOption
import com.github.tvbox.osc.mobile.ui.wallpaper.wallpaperSurface

/** 选项超过这个数就在弹窗里选 */
private const val EXPAND_OPTION_THRESHOLD = 5

/** 最多显示这么多行，超出的部分靠上下滑动 */
private const val MAX_VISIBLE_ROWS = 4

/** 筛选栏：每行一组，组内横向滚动，组多时整栏内部滚动 */
@Composable
fun FilterBar(
    groups: List<FilterGroup>,
    selected: Map<String, String>,
    onSelect: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var sheetGroup by remember { mutableStateOf<FilterGroup?>(null) }
    // 横屏手机屏高只有三百多 dp：筛选最多露两行，其余进「更多」，列表才放得下
    val maxRows = if (com.github.tvbox.osc.mobile.ui.adaptive.windowLayout().let { it.landscape && it.heightDp < 720 }) 2 else MAX_VISIBLE_ROWS
    val visibleRows = groups.size.coerceAtMost(maxRows)

    Column(modifier.fillMaxWidth().background(wallpaperSurface(scheme.surface))) {
        LazyColumn(Modifier.height((44 * visibleRows).dp)) {
            // 源站可能返回重复的筛选 key（如 cate_id），key 必须带索引，否则 LazyColumn 直接崩
            itemsIndexed(groups, key = { index, group -> "${group.key}#$index" }) { index, group ->
                val canExpand = group.options.size > EXPAND_OPTION_THRESHOLD
                val rowState = rememberLazyListState()
                val selectedValue = selected[group.key].orEmpty()
                // 面板选完/点 chip 后把选中项滚到行中央
                var rowInit by remember { mutableStateOf(true) }
                LaunchedEffect(selectedValue, group.options.size) {
                    val index = group.options.indexOfFirst { it.value == selectedValue }
                    if (index < 0) return@LaunchedEffect
                    snapshotFlow { rowState.layoutInfo.totalItemsCount }.first { it > 0 }
                    if (rowInit) {
                        rowInit = false
                        centerLazyItem(rowState, index, animate = false)
                    } else {
                        centerLazyItem(rowState, index, animate = true)
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        LazyRow(
                            state = rowState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(end = if (canExpand) 40.dp else 0.dp),
                            horizontalArrangement = Arrangement.spacedBy(LocalThemeConfig.current.filterItemSpacingDp.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            itemsIndexed(
                                group.options,
                                key = { optionIndex, option -> "${option.name}\u0000${option.value}#$optionIndex" },
                            ) { _, option ->
                                FilterChip(
                                    name = option.name,
                                    selected = option.value == selected[group.key].orEmpty(),
                                    onClick = { onSelect(group.key, option.value) },
                                )
                            }
                        }
                        if (canExpand) {
                            Box(
                                Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .background(wallpaperSurface(scheme.surface))
                                    .padding(start = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(scheme.surfaceVariant)
                                        .clickable { sheetGroup = group },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "展开${group.name.ifEmpty { "筛选" }}",
                                        tint = scheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (groups.size > maxRows) {
            Text(
                text = "↕ 上下滑动查看更多筛选",
                fontSize = 10.sp,
                color = scheme.onSurface.copy(alpha = 0.45f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp),
            )
        }
    }

    sheetGroup?.let { group ->
        FilterGroupSheet(
            group = group,
            currentValue = selected[group.key].orEmpty(),
            onPick = { value ->
                sheetGroup = null
                if (value != selected[group.key].orEmpty()) onSelect(group.key, value)
            },
            onDismiss = { sheetGroup = null },
        )
    }
}

@Composable
private fun FilterChip(name: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val isLight = scheme.surface.luminance() > 0.5f
    val jellyBg = if (selected) scheme.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.12f)
    val jellyBorder = if (selected) scheme.primary.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.32f)
    val topLight = Color.White.copy(alpha = if (selected) 0.32f else 0.2f)
    Box(
        Modifier
            .clip(shape)
            .then(
                if (isLight) {
                    Modifier.background(if (selected) scheme.primaryContainer else wallpaperSurface(scheme.surface))
                } else {
                    Modifier.background(
                        Brush.linearGradient(
                            colors = listOf(topLight, jellyBg),
                            start = Offset.Zero,
                            end = Offset.Infinite,
                        ),
                    )
                },
            )
            .border(
                width = if (selected) 1.dp else 0.8.dp,
                color = if (isLight) {
                    if (selected) scheme.primary else scheme.outlineVariant
                } else {
                    jellyBorder
                },
                shape = shape,
            )
            .clickable { if (!selected) onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = name,
            fontSize = 13.sp,
            style = androidx.compose.ui.text.TextStyle(
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            ),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 单个筛选组的弹窗：流式排列，点中即选中并关闭 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterGroupSheet(
    group: FilterGroup,
    currentValue: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // 壁纸模式下页面的 surface 是透明的：面板要换回原主题配色，不然底色透明、字和壁纸叠在一起
    com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay {
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surface,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .padding(vertical = 12.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.3f))
                    .align(Alignment.CenterHorizontally),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = group.name.ifEmpty { "全部筛选" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "共 ${group.options.size} 个",
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(onClick = onDismiss),
                )
            }
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            ) {
                val spacing = 10.dp
                val columns = ((maxWidth + spacing) / 108.dp).toInt().coerceIn(2, 5)
                val density = LocalDensity.current
                val cellWidth = with(density) {
                    val gap = spacing.roundToPx()
                    val total = maxWidth.roundToPx()
                    ((total - gap * (columns - 1)) / columns).toDp()
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    group.options.forEach { option ->
                        FilterOptionCell(
                            option = option,
                            selected = option.value == currentValue,
                            width = cellWidth,
                            onClick = { onPick(option.value) },
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun FilterOptionCell(
    option: FilterOption,
    selected: Boolean,
    width: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .width(width)
            .height(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) scheme.primaryContainer else wallpaperSurface(scheme.surface))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = option.name,
            fontSize = 13.sp,
            color = if (selected) scheme.primary else scheme.onSurface,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
