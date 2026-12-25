package com.github.tvbox.osc.mobile.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.github.tvbox.osc.mobile.data.SiteFilter
import com.github.tvbox.osc.mobile.data.SiteItem
import com.github.tvbox.osc.mobile.ui.component.ChoiceOptionsDialog
import com.github.tvbox.osc.mobile.ui.component.rememberReorderableLazyListState
import com.github.tvbox.osc.mobile.ui.component.reorderDragHandle
import com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay
import com.orhanobut.hawk.Hawk

private const val KEY_GRID_MODE = "sourceDialogGridMode"
private const val KEY_TAG = "sourceDialogSelectedTag"

/** 站源弹窗：搜索 + TAG 归类 + 单列/双列切换；自定义本地站源额外支持管理排序、置顶与删除。 */
@Composable
fun SitePickerDialog(
    sites: List<SiteItem>,
    activeKey: String,
    canManage: Boolean = false,
    onPick: (String) -> Unit,
    onReorder: (List<String>) -> Unit = {},
    onPin: (String) -> Unit = {},
    onDelete: (String, Boolean) -> Unit = { _, _ -> },
    onRename: (String, String, Boolean) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
) {
    var keyword by remember { mutableStateOf("") }
    var gridMode by remember { mutableStateOf(Hawk.get<Boolean>(KEY_GRID_MODE, false)) }
    var manageMode by remember(canManage) { mutableStateOf(false) }
    var actionSite by remember { mutableStateOf<SiteItem?>(null) }
    var deletingSite by remember { mutableStateOf<SiteItem?>(null) }
    var renamingSite by remember { mutableStateOf<SiteItem?>(null) }
    var renameChoiceSite by remember { mutableStateOf<SiteItem?>(null) }
    var renameFile by remember { mutableStateOf(false) }

    val tags = remember(sites) { SiteFilter.tags(sites) }
    // 标签记忆只在它存在于当前接口时才沿用；换接口后旧标签不在新接口里会过滤出
    // 0 个站源导致弹窗空白，此时回退"全部"
    var tag by remember(tags) {
        val saved = Hawk.get<String>(KEY_TAG, "").orEmpty()
        mutableStateOf(if (saved.isEmpty() || saved in tags) saved else "")
    }
    val shown = remember(sites, tag, keyword) { SiteFilter.apply(sites, tag, keyword) }
    val canDrag = manageMode && keyword.isBlank() && tag.isEmpty()

    BaseThemeOverlay {
        val scheme = MaterialTheme.colorScheme
        Dialog(onDismissRequest = onDismiss) {
            Surface(
                color = scheme.surface,
                shape = RoundedCornerShape(16.dp),
                // 横屏：高度按屏高收（手机横放 500dp 放不下），宽度放到 560dp 排三列
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .widthIn(max = if (com.github.tvbox.osc.mobile.ui.adaptive.windowLayout().landscape) 560.dp else 360.dp)
                    .height(minOf(520.dp, com.github.tvbox.osc.mobile.ui.adaptive.adaptiveSheetHeight(0.82f, 0.86f))),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = keyword,
                            onValueChange = { keyword = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = {
                                Text("搜索源...", fontSize = 14.sp, color = scheme.onSurfaceVariant)
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = scheme.surfaceVariant,
                                unfocusedContainerColor = scheme.surfaceVariant,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                cursorColor = scheme.primary,
                                focusedTextColor = scheme.onSurface,
                                unfocusedTextColor = scheme.onSurface,
                            ),
                        )
                        if (!manageMode) {
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = {
                                    gridMode = !gridMode
                                    Hawk.put(KEY_GRID_MODE, gridMode)
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = scheme.surfaceVariant,
                                    contentColor = scheme.primary,
                                ),
                            ) {
                                Icon(
                                    if (gridMode) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                    contentDescription = if (gridMode) "切换单列" else "切换双列",
                                )
                            }
                        }
                        if (canManage) {
                            Spacer(Modifier.width(8.dp))
                            if (manageMode) {
                                Box(
                                    Modifier
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(scheme.primary)
                                        .clickable { manageMode = false }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = scheme.onPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            "完成",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onPrimary,
                                        )
                                    }
                                }
                            } else {
                                IconButton(
                                    onClick = { manageMode = true },
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = scheme.surfaceVariant,
                                        contentColor = scheme.primary,
                                    ),
                                ) {
                                    Icon(
                                        Icons.Rounded.Tune,
                                        contentDescription = "管理站源顺序与删除",
                                    )
                                }
                            }
                        }
                    }

                    if (tags.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                TagChip(
                                    text = "全部",
                                    selected = tag.isEmpty(),
                                    onClick = {
                                        tag = ""
                                        Hawk.put(KEY_TAG, "")
                                    },
                                )
                            }
                            itemsIndexed(tags, key = { index, item -> "$item#$index" }) { _, item ->
                                TagChip(
                                    text = if (item == "ds" || item == "cat" || item == "hipy") item else "[$item]",
                                    selected = tag == item,
                                    onClick = {
                                        tag = item
                                        Hawk.put(KEY_TAG, item)
                                    },
                                )
                            }
                        }
                    }

                    if (manageMode) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.surfaceVariant.copy(alpha = 0.55f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (canDrag) {
                                    "按住右侧手柄拖动排序，点铅笔改名字，点垃圾桶删除"
                                } else {
                                    "筛选中暂不支持拖动，仍可改名字或删除"
                                },
                                fontSize = 11.5.sp,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (!canDrag) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "清空筛选",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.primary,
                                    modifier = Modifier.clickable {
                                        keyword = ""
                                        tag = ""
                                        Hawk.put(KEY_TAG, "")
                                    },
                                )
                            }
                        }
                    } else if (canManage && shown.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "长按站源可改名字或删除，点右上角进入排序管理",
                            fontSize = 11.sp,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    when {
                        shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (keyword.isBlank()) "暂无站源" else "未找到匹配的站源",
                                fontSize = 14.sp,
                                color = scheme.onSurfaceVariant,
                            )
                        }

                        manageMode -> ManageableSiteList(
                            sites = shown,
                            activeKey = activeKey,
                            canDrag = canDrag,
                            onReorder = onReorder,
                            onRequestRename = { renameChoiceSite = it },
                            onRequestDelete = { deletingSite = it },
                        )

                        gridMode -> SiteGrid(
                            sites = shown,
                            activeKey = activeKey,
                            canManage = canManage,
                            onPick = onPick,
                            onLongPress = { actionSite = it },
                        )

                        else -> SiteList(
                            sites = shown,
                            activeKey = activeKey,
                            canManage = canManage,
                            onPick = onPick,
                            onLongPress = { actionSite = it },
                        )
                    }
                }
            }
        }

        actionSite?.let { site ->
            AlertDialog(
                onDismissRequest = { actionSite = null },
                containerColor = scheme.surface,
                title = {
                    Text(
                        text = site.name,
                        color = scheme.onSurface,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SiteQuickActionRow(
                            icon = Icons.Rounded.Edit,
                            label = "修改源名字",
                            tint = scheme.primary,
                            onClick = {
                                actionSite = null
                                renameChoiceSite = site
                            },
                        )
                        SiteQuickActionRow(
                            icon = Icons.Rounded.Tune,
                            label = "进入排序与管理",
                            tint = scheme.onSurface,
                            onClick = {
                                actionSite = null
                                keyword = ""
                                tag = ""
                                Hawk.put(KEY_TAG, "")
                                manageMode = true
                            },
                        )
                        HorizontalDivider(
                            color = scheme.outlineVariant.copy(alpha = 0.4f),
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        SiteQuickActionRow(
                            icon = Icons.Rounded.DeleteOutline,
                            label = "删除该站源",
                            tint = scheme.error,
                            onClick = {
                                actionSite = null
                                deletingSite = site
                            },
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { actionSite = null }) { Text("取消") }
                },
            )
        }

        renameChoiceSite?.let { target ->
            ChoiceOptionsDialog(
                firstLabel = "只改列表名字",
                secondLabel = "连同源文件一起改",
                onFirst = { renameChoiceSite = null; renameFile = false; renamingSite = target },
                onSecond = { renameChoiceSite = null; renameFile = true; renamingSite = target },
                onDismiss = { renameChoiceSite = null },
            )
        }

        renamingSite?.let { target ->
            var name by remember(target.key) { mutableStateOf(target.name) }
            AlertDialog(
                onDismissRequest = { renamingSite = null },
                containerColor = scheme.surface,
                title = { Text("修改源名字", color = scheme.onSurface) },
                text = {
                    TextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        placeholder = { Text("源名字", color = scheme.onSurfaceVariant) },
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = scheme.surfaceVariant,
                            unfocusedContainerColor = scheme.surfaceVariant,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = scheme.primary,
                            focusedTextColor = scheme.onSurface,
                            unfocusedTextColor = scheme.onSurface,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val clean = name.trim()
                            renamingSite = null
                            if (clean.isNotBlank()) onRename(target.key, clean, renameFile)
                        },
                    ) { Text("保存") }
                },
                dismissButton = {
                    TextButton(onClick = { renamingSite = null }) { Text("取消") }
                },
            )
        }

        deletingSite?.let { target ->
            ChoiceOptionsDialog(
                firstLabel = "只删列表源",
                secondLabel = "连同源文件一起删",
                onFirst = { deletingSite = null; onDelete(target.key, false) },
                onSecond = { deletingSite = null; onDelete(target.key, true) },
                onDismiss = { deletingSite = null },
            )
        }
    }
}

@Composable
private fun SiteQuickActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 14.5.sp, color = tint, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteList(
    sites: List<SiteItem>,
    activeKey: String,
    canManage: Boolean,
    onPick: (String) -> Unit,
    onLongPress: (SiteItem) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    LaunchedEffect(activeKey) {
        val index = sites.indexOfFirst { it.key == activeKey }
        if (index > 0) listState.scrollToItem(index - 1)
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        items(sites, key = { it.key }) { site ->
            val selected = site.key == activeKey
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) scheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                    .combinedClickable(
                        onClick = { onPick(site.key) },
                        onLongClick = if (canManage) {
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress(site)
                            }
                        } else null,
                    )
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = site.name,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) scheme.primary else scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (selected && canManage) {
                            Spacer(Modifier.width(6.dp))
                            ActiveSiteBadge()
                        }
                    }
                    if (!site.searchable) {
                        Text(
                            text = "不可搜索",
                            fontSize = 11.5.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                if (!site.searchable) {
                    Icon(
                        Icons.Rounded.SearchOff,
                        contentDescription = "不可搜索",
                        tint = scheme.outline,
                        modifier = Modifier.size(20.dp),
                    )
                } else if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "使用中",
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteGrid(
    sites: List<SiteItem>,
    activeKey: String,
    canManage: Boolean,
    onPick: (String) -> Unit,
    onLongPress: (SiteItem) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val gridState = rememberLazyGridState()
    LaunchedEffect(activeKey) {
        val index = sites.indexOfFirst { it.key == activeKey }
        if (index > 1) gridState.scrollToItem(index - 1)
    }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(if (com.github.tvbox.osc.mobile.ui.adaptive.windowLayout().landscape) 3 else 2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(0.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        gridItems(sites, key = { it.key }) { site ->
            val selected = site.key == activeKey
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) scheme.primaryContainer.copy(alpha = 0.7f) else scheme.surfaceVariant.copy(alpha = 0.3f))
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .combinedClickable(
                        onClick = { onPick(site.key) },
                        onLongClick = if (canManage) {
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress(site)
                            }
                        } else null,
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = site.name,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) scheme.primary else scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!site.searchable) {
                        Text(
                            text = "不可搜索",
                            fontSize = 11.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                if (!site.searchable) {
                    Icon(
                        Icons.Rounded.SearchOff,
                        contentDescription = "不可搜索",
                        tint = scheme.outline,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ManageableSiteList(
    sites: List<SiteItem>,
    activeKey: String,
    canDrag: Boolean,
    onReorder: (List<String>) -> Unit,
    onRequestRename: (SiteItem) -> Unit,
    onRequestDelete: (SiteItem) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(
        listState = listState,
        items = sites,
        keyOf = { it.key },
        onCommit = { reordered -> onReorder(reordered.map { it.key }) },
    )
    LaunchedEffect(Unit) {
        val index = sites.indexOfFirst { it.key == activeKey }
        if (index > 0) listState.scrollToItem(index - 1)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(reorderState.workingItems, key = { it.key }) { site ->
            val selected = site.key == activeKey
            val dragging = reorderState.isDragging(site.key)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (!dragging) Modifier.animateItem() else Modifier)
                    .zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer {
                        if (dragging) {
                            translationY = reorderState.dragOffsetY
                            scaleX = 1.02f
                            scaleY = 1.02f
                            shadowElevation = 10f
                        }
                    }
                    .height(58.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        when {
                            dragging -> scheme.surfaceContainerHighest
                            selected -> scheme.primaryContainer.copy(alpha = 0.55f)
                            else -> scheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                    )
                    .then(
                        if (dragging || selected) {
                            Modifier.border(
                                width = if (dragging) 1.5.dp else 1.dp,
                                color = scheme.primary.copy(alpha = if (dragging) 0.85f else 0.45f),
                                shape = RoundedCornerShape(10.dp),
                            )
                        } else Modifier,
                    )
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = site.name,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) scheme.primary else scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (selected) {
                            Spacer(Modifier.width(6.dp))
                            ActiveSiteBadge()
                        }
                    }
                    if (!site.searchable) {
                        Text(
                            text = "不可搜索",
                            fontSize = 11.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                IconButton(
                    onClick = { onRequestRename(site) },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "修改源名字",
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = { onRequestDelete(site) },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = scheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 44.dp)
                        .reorderDragHandle(reorderState, site.key, enabled = canDrag),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.DragIndicator,
                        contentDescription = "拖动排序",
                        tint = if (canDrag) scheme.onSurfaceVariant else scheme.outline.copy(alpha = 0.3f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveSiteBadge() {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(scheme.primary.copy(alpha = 0.16f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = "当前",
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.primary,
        )
    }
}

@Composable
private fun TagChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) scheme.primaryContainer else scheme.surfaceVariant.copy(alpha = 0.5f))
            .then(
                if (selected) Modifier.border(1.5.dp, scheme.primary, RoundedCornerShape(16.dp)) else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
