package com.github.tvbox.osc.mobile.ui.modern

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.github.tvbox.osc.mobile.data.CategoryItem
import com.github.tvbox.osc.mobile.data.SiteFilter
import com.github.tvbox.osc.mobile.data.SiteItem
import com.github.tvbox.osc.mobile.ui.component.ChoiceOptionsDialog
import com.github.tvbox.osc.mobile.ui.component.rememberReorderableLazyListState
import com.github.tvbox.osc.mobile.ui.component.reorderDragHandle
import com.github.tvbox.osc.mobile.ui.wallpaper.BaseThemeOverlay
import com.orhanobut.hawk.Hawk

private const val KeyGridMode = "sourceDialogGridMode"
private const val KeyTag = "sourceDialogSelectedTag"
private val DestructiveRed = Color(0xFFFF3B30)

/** 换站源：搜索框 + TAG 胶囊 + 单列/双列（记忆项与经典弹窗共用）；自定义站源支持排序、置顶与删除。 */
@Composable
internal fun ModernSiteSheet(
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
    var gridMode by remember { mutableStateOf(Hawk.get<Boolean>(KeyGridMode, false)) }
    var manageMode by remember(canManage) { mutableStateOf(false) }
    var actionSite by remember { mutableStateOf<SiteItem?>(null) }
    var deletingSite by remember { mutableStateOf<SiteItem?>(null) }
    var renamingSite by remember { mutableStateOf<SiteItem?>(null) }
    var renameChoiceSite by remember { mutableStateOf<SiteItem?>(null) }
    var renameFile by remember { mutableStateOf(false) }

    val tags = remember(sites) { SiteFilter.tags(sites) }
    // 旧接口记下的标签在新接口里不存在时回退「全部」，免得过滤成空白
    var tag by remember(tags) {
        val saved = Hawk.get<String>(KeyTag, "").orEmpty()
        mutableStateOf(if (saved.isEmpty() || saved in tags) saved else "")
    }
    val shown = remember(sites, tag, keyword) { SiteFilter.apply(sites, tag, keyword) }
    val canDrag = manageMode && keyword.isBlank() && tag.isEmpty()
    val listHeight = com.github.tvbox.osc.mobile.ui.adaptive.adaptiveSheetHeight(0.58f, 0.62f)

    ModernSheet(
        onDismiss = onDismiss,
        title = if (manageMode) "管理自定义站源" else "选择站源",
        subtitle = when {
            manageMode && canDrag -> "按住右侧手柄拖动排序，点铅笔改名字，点垃圾桶删除"
            manageMode -> "筛选中暂不支持拖动，仍可改名字或删除"
            canManage -> "共 ${sites.size} 个 · 长按可改名字或删除"
            else -> "共 ${sites.size} 个"
        },
        actions = {
            val palette = modernPalette()
            if (!manageMode) {
                ModernIconButton(
                    if (gridMode) ModernIcons.ListRows else ModernIcons.Grid,
                    if (gridMode) "切换单列" else "切换双列",
                    onClick = {
                        gridMode = !gridMode
                        Hawk.put(KeyGridMode, gridMode)
                    },
                    size = 30.dp,
                    iconSize = 15.dp,
                )
            }
            if (canManage) {
                if (!manageMode) Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .height(30.dp)
                        .modernClick(pressed = 0.92f) { manageMode = !manageMode }
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (manageMode) palette.accent else palette.fill)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (manageMode) "完成" else "管理",
                        color = if (manageMode) palette.onAccent else palette.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
    ) {
        val palette = modernPalette()
        ModernSearchField(keyword, { keyword = it }, "搜索站源", Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        if (tags.isNotEmpty()) {
            LazyRow(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item { ModernChip("全部", tag.isEmpty(), onClick = { tag = ""; Hawk.put(KeyTag, "") }) }
                itemsIndexed(tags, key = { index, item -> "$item#$index" }) { _, item ->
                    ModernChip(item, tag == item, onClick = { tag = item; Hawk.put(KeyTag, item) })
                }
            }
        }
        if (manageMode && !canDrag) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.fill)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "清空筛选后可拖动排序",
                    color = palette.secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "清空筛选",
                    color = palette.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        keyword = ""
                        tag = ""
                        Hawk.put(KeyTag, "")
                    },
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(listHeight).padding(top = 8.dp)) {
            when {
                shown.isEmpty() -> ModernEmpty(
                    icon = ModernIcons.Search,
                    title = if (keyword.isBlank()) "暂无站源" else "未找到匹配的站源",
                    modifier = Modifier.align(Alignment.Center),
                )

                manageMode -> ManageableModernSiteList(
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

    actionSite?.let { site ->
        ModernSiteActionDialog(
            siteName = site.name,
            onRename = {
                actionSite = null
                renameChoiceSite = site
            },
            onEnterManage = {
                actionSite = null
                keyword = ""
                tag = ""
                Hawk.put(KeyTag, "")
                manageMode = true
            },
            onDelete = {
                actionSite = null
                deletingSite = site
            },
            onDismiss = { actionSite = null },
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
        val palette = modernPalette()
        Dialog(onDismissRequest = { renamingSite = null }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(18.dp),
            ) {
                Text("修改源名字", color = palette.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                ModernSearchField(name, { name = it }, "源名字", Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(
                        Modifier.height(38.dp).rowClick { renamingSite = null }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("取消", color = palette.secondary, fontSize = 14.sp) }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accent)
                            .rowClick {
                                val clean = name.trim()
                                renamingSite = null
                                if (clean.isNotBlank()) onRename(target.key, clean, renameFile)
                            }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("保存", color = palette.onAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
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

@Composable
private fun ModernSiteActionDialog(
    siteName: String,
    onRename: () -> Unit,
    onEnterManage: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    BaseThemeOverlay {
        val palette = modernPalette()
        Dialog(onDismissRequest = onDismiss) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                Text(
                    text = siteName,
                    color = palette.label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                )
                Hairline()
                ModernActionRow(ModernIcons.Pencil, "修改源名字", palette.accent, onRename)
                Hairline(start = 46.dp)
                ModernActionRow(ModernIcons.Sort, "进入排序与管理", palette.label, onEnterManage)
                Hairline(start = 46.dp)
                ModernActionRow(ModernIcons.Trash, "删除该站源", DestructiveRed, onDelete)
                Hairline()
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .rowClick(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("取消", color = palette.secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ModernActionRow(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .rowClick(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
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
    val palette = modernPalette()
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    LaunchedEffect(activeKey) {
        val index = sites.indexOfFirst { it.key == activeKey }
        if (index > 0) listState.scrollToItem(index - 1)
    }
    // 行自带 16 的左右内边距，列表本身不再加，站名与上面的搜索框、标题同一条边
    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        listItems(sites, key = { it.key }) { site ->
            val selected = site.key == activeKey
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .combinedClickable(
                            onClick = { onPick(site.key) },
                            onLongClick = if (canManage) {
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPress(site)
                                }
                            } else null,
                        )
                        .padding(start = 16.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                site.name,
                                color = if (selected) palette.accent else palette.label,
                                fontSize = 15.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (selected && canManage) {
                                Spacer(Modifier.width(6.dp))
                                ModernActiveTag()
                            }
                        }
                        if (!site.searchable) {
                            Text("不可搜索", color = palette.secondary, fontSize = 11.5.sp)
                        }
                    }
                    if (selected) {
                        Spacer(Modifier.width(8.dp))
                        Icon(ModernIcons.Check, contentDescription = "已选", tint = palette.accent, modifier = Modifier.size(19.dp))
                    }
                }
                Hairline(start = 16.dp)
            }
        }
    }
}

@Composable
private fun SiteGrid(
    sites: List<SiteItem>,
    activeKey: String,
    canManage: Boolean,
    onPick: (String) -> Unit,
    onLongPress: (SiteItem) -> Unit,
) {
    val palette = modernPalette()
    val haptic = LocalHapticFeedback.current
    val gridState = rememberLazyGridState()
    LaunchedEffect(activeKey) {
        val index = sites.indexOfFirst { it.key == activeKey }
        if (index > 1) gridState.scrollToItem(index - 1)
    }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        gridItems(sites, key = { it.key }) { site ->
            val selected = site.key == activeKey
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .modernClick(
                        pressed = 0.96f,
                        onLongClick = if (canManage) {
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress(site)
                            }
                        } else null,
                        onClick = { onPick(site.key) },
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) palette.accentSoft else palette.fill)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    site.name,
                    color = if (selected) palette.accent else palette.label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!site.searchable) Text("不可搜索", color = palette.tertiary, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ManageableModernSiteList(
    sites: List<SiteItem>,
    activeKey: String,
    canDrag: Boolean,
    onReorder: (List<String>) -> Unit,
    onRequestRename: (SiteItem) -> Unit,
    onRequestDelete: (SiteItem) -> Unit,
) {
    val palette = modernPalette()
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listItems(reorderState.workingItems, key = { it.key }) { site ->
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
                            shadowElevation = 12f
                        }
                    }
                    .height(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when {
                            dragging -> MaterialTheme.colorScheme.surfaceContainerHighest
                            selected -> palette.accentSoft
                            else -> palette.fill
                        },
                    )
                    .then(
                        if (dragging || selected) {
                            Modifier.border(
                                width = if (dragging) 1.5.dp else 1.dp,
                                color = palette.accent.copy(alpha = if (dragging) 0.85f else 0.4f),
                                shape = RoundedCornerShape(12.dp),
                            )
                        } else Modifier,
                    )
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            site.name,
                            color = if (selected) palette.accent else palette.label,
                            fontSize = 14.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (selected) {
                            Spacer(Modifier.width(6.dp))
                            ModernActiveTag()
                        }
                    }
                    if (!site.searchable) {
                        Text("不可搜索", color = palette.secondary, fontSize = 11.sp)
                    }
                }
                ModernIconButton(
                    icon = ModernIcons.Pencil,
                    contentDescription = "修改源名字",
                    onClick = { onRequestRename(site) },
                    filled = false,
                    size = 34.dp,
                    iconSize = 17.dp,
                    tint = palette.accent,
                )
                ModernIconButton(
                    icon = ModernIcons.Trash,
                    contentDescription = "删除",
                    onClick = { onRequestDelete(site) },
                    filled = false,
                    size = 34.dp,
                    iconSize = 17.dp,
                    tint = DestructiveRed,
                )
                Box(
                    modifier = Modifier
                        .size(width = 38.dp, height = 44.dp)
                        .reorderDragHandle(reorderState, site.key, enabled = canDrag),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        ModernIcons.DragHandle,
                        contentDescription = "拖动排序",
                        tint = if (canDrag) palette.secondary else palette.tertiary.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModernActiveTag() {
    val palette = modernPalette()
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(palette.accent.copy(alpha = 0.16f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text("当前", color = palette.accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 全部分类 */
@Composable
internal fun ModernCategorySheet(classes: List<CategoryItem>, selectedTypeId: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    ModernOptionSheet(
        title = "全部分类",
        subtitle = "共 ${classes.size} 个",
        options = classes.map { it.id to it.name },
        selected = selectedTypeId,
        onPick = onPick,
        onDismiss = onDismiss,
    )
}
