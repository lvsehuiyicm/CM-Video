package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.CategoryItem
import com.github.tvbox.osc.mobile.data.ListDisplayStyle
import com.github.tvbox.osc.mobile.ui.home.centerLazyItem
import com.github.tvbox.osc.mobile.ui.player.CinemaIcons
import com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig
import kotlinx.coroutines.flow.first

/** 首页头部：左边接口名（点按切接口）、旁边站源名（点按换站源），两个独立选项 + 推送/搜索/历史/收藏 */
@Composable
internal fun ModernHomeHeader(
    sourceName: String,
    onLogoClick: () -> Unit,
    onTitleClick: () -> Unit,
    onSearch: () -> Unit,
    onPush: () -> Unit,
    onHistory: () -> Unit,
    onFavorite: () -> Unit,
    height: Dp,
) {
    val palette = modernPalette()
    val floatingPush by com.github.tvbox.osc.mobile.ui.home.HomePushPreferences.floating.collectAsStateWithLifecycle()
    // 单行：logo · 站源名 ⌄ ……… 推送 搜索 历史 收藏。右侧按钮无底色，34 点按区里 20 的图标，
    // 外层右边距 9 → 最后一个图标右缘落在 16 的页面边距上，和下面分类栏工具钮同一条竖线
    Row(
        Modifier.fillMaxWidth().height(height).padding(start = ModernTokens.PagePadding, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 两个独立选项：最左边接口（点它切换接口），旁边是该接口对应的源（点它切换源）
        Row(
            Modifier.weight(1f).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModernSwitchChip(
                text = com.github.tvbox.osc.mobile.ui.home.currentApiName().ifBlank { "接口" },
                contentDescription = "切换接口",
                modifier = Modifier.weight(1f, fill = false),
                onClick = onLogoClick,
            )
            ModernSwitchChip(
                text = sourceName.ifBlank { "源" },
                contentDescription = "切换源",
                marqueeWhenOverflow = true,
                modifier = Modifier.weight(1f, fill = false),
                onClick = onTitleClick,
            )
        }
        if (!floatingPush) ModernIconButton(ModernIcons.Push, "推送", onClick = onPush, size = 34.dp, iconSize = 20.dp, filled = false)
        ModernIconButton(ModernIcons.Search, "搜索", onClick = onSearch, size = 34.dp, iconSize = 20.dp, filled = false)
        ModernIconButton(ModernIcons.History, "播放历史", onClick = onHistory, size = 34.dp, iconSize = 20.dp, filled = false)
        ModernIconButton(ModernIcons.Heart, "我的收藏", onClick = onFavorite, size = 34.dp, iconSize = 20.dp, filled = false)
    }
}


/** 头部切换选项：名字 + 下拉箭头，独立可点，长名省略。 */
@Composable
private fun ModernSwitchChip(
    text: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    marqueeWhenOverflow: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = modernPalette()
    Row(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.fill)
            .modernClick(pressed = 0.97f, onClick = onClick)
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = palette.label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            maxLines = 1,
            // 源名太长放不下才跑马灯（basicMarquee 只在溢出时滚动，能显示全时不动）；接口名省略不跑
            overflow = if (marqueeWhenOverflow) TextOverflow.Clip else TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
                .then(if (marqueeWhenOverflow) Modifier.basicMarquee(velocity = 30.dp) else Modifier),
        )
        Spacer(Modifier.width(2.dp))
        Icon(ModernIcons.ChevronDown, contentDescription = contentDescription, tint = palette.secondary, modifier = Modifier.size(16.dp))
    }
}

/** 分类栏：反色胶囊页签（选中的滚到中间）+ 筛选/样式/全部分类三个圆钮 */
@Composable
internal fun ModernCategoryBar(
    classes: List<CategoryItem>,
    selectedTypeId: String,
    displayStyle: ListDisplayStyle,
    showFilters: Boolean,
    hasFilters: Boolean,
    canGoBack: Boolean,
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
    onCycleStyle: () -> Unit,
    onToggleFilters: () -> Unit,
    onOpenPicker: () -> Unit,
) {
    val palette = modernPalette()
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var firstLayout by remember { mutableStateOf(true) }
    LaunchedEffect(selectedTypeId, classes.size) {
        val index = classes.indexOfFirst { it.id == selectedTypeId }
        if (index < 0) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        if (firstLayout) {
            firstLayout = false
            listState.scrollToItem(index)
        } else {
            centerLazyItem(listState, index, animate = true)
        }
    }
    // 右侧工具是 34 的点按区、19 的图标：外层留 8，图标右缘正好落在 16 的页面边距上，和头部的爱心钮对齐
    Row(
        Modifier.fillMaxWidth().height(46.dp).padding(start = if (canGoBack) 8.dp else 0.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canGoBack) {
            ModernIconButton(ModernIcons.Back, "返回上一级", onClick = onBack, size = 34.dp, iconSize = 17.dp, filled = false)
        }
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxHeight().horizontalFadingEdges(start = if (canGoBack) 10.dp else 0.dp, end = 24.dp),
            contentPadding = PaddingValues(start = if (canGoBack) 4.dp else ModernTokens.PagePadding, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(LocalThemeConfig.current.homeCategorySpacingDp.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 站源分类 id 可能重复，key 附索引防崩溃
            itemsIndexed(classes, key = { index, item -> "${item.id}#$index" }) { _, item ->
                val selected = item.id == selectedTypeId
                CategoryTab(item.name, selected) {
                    if (!selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(item.id)
                }
            }
        }
        if (hasFilters) {
            BarTool(ModernIcons.Filter, if (showFilters) "隐藏筛选" else "显示筛选", active = showFilters, onClick = onToggleFilters)
        }
        BarTool(modernStyleIcon(displayStyle), displayStyle.label, active = false, onClick = onCycleStyle)
        if (classes.size > 5) {
            BarTool(ModernIcons.ChevronDown, "全部分类", active = false, onClick = onOpenPicker)
        }
    }
}

/** 分类栏右侧的无底色工具钮；开启状态用强调色 + 下方小圆点 */
@Composable
private fun BarTool(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val palette = modernPalette()
    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
        ModernIconButton(icon, label, onClick = onClick, size = 34.dp, iconSize = 19.dp, tint = if (active) palette.accent else palette.label, filled = false)
        if (active) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .size(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.accent),
            )
        }
    }
}

/** 分类页签：选中是强调色胶囊（跟主题走），未选中只有文字 */
@Composable
private fun CategoryTab(name: String, selected: Boolean, onClick: () -> Unit) {
    val palette = modernPalette()
    val bg by animateColorAsState(if (selected) palette.accent else palette.accent.copy(alpha = 0f), tween(220), label = "tabBg")
    val fg by animateColorAsState(if (selected) palette.onAccent else palette.secondary, tween(220), label = "tabFg")
    Box(
        Modifier
            .height(32.dp)
            .modernClick(pressed = 0.94f, onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            // 未选中项没有背景，不能再叠加固定左右留白，否则设置为 0 时视觉间距仍很大。
            // 选中胶囊保留内边距，保证选中态的点击和视觉尺寸。
            .padding(horizontal = if (selected) 13.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name,
            color = fg,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        )
    }
}

internal fun modernStyleIcon(style: ListDisplayStyle): ImageVector = when (style) {
    ListDisplayStyle.Grid, ListDisplayStyle.LargeGrid -> ModernIcons.Grid
    ListDisplayStyle.Banner, ListDisplayStyle.Card -> CinemaIcons.Aspect
    ListDisplayStyle.List, ListDisplayStyle.List2, ListDisplayStyle.TextList -> ModernIcons.ListRows
}
