package com.github.tvbox.osc.mobile.ui.modern

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.SearchUiState
import com.github.tvbox.osc.mobile.data.SearchViewModel
import com.github.tvbox.osc.mobile.data.TrendingItem

internal val TrendingCats = listOf(1 to "电影", 2 to "剧集", 3 to "综艺", 4 to "少儿")
private val TrendingModes = listOf("网格", "列表", "紧凑", "标题")

internal fun currentTrending(state: SearchUiState): List<TrendingItem> {
    val groups = state.trending.groups
    if (groups.isEmpty()) return emptyList()
    if (state.trendingGroupKey.isEmpty()) return groups.first().items
    return groups.firstOrNull { it.key == state.trendingGroupKey }?.items.orEmpty()
}

/** 竖屏：最近搜索 + 热搜榜（分段大类、小类胶囊、四种视图） */
@Composable
internal fun ModernTrendingPortrait(state: SearchUiState, vm: SearchViewModel, confirmClear: () -> Unit) {
    if (state.trending.loading) {
        ModernSpinner()
        return
    }
    if (state.trending.error || state.trending.groups.isEmpty()) {
        TrendingFailure(vm)
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ModernTokens.PagePadding),
    ) {
        if (state.history.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            ModernSectionHeader("最近搜索", action = "清空", onAction = confirmClear)
            HistoryChips(state.history, vm)
            Text("长按可删除单条记录", color = modernPalette().tertiary, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp, start = 2.dp))
            Spacer(Modifier.height(18.dp))
        }
        ModernSectionHeader(
            "热搜榜",
            icon = ModernIcons.Flame,
            iconTint = ModernRankColors[0],
            trailing = {
                Text(
                    TrendingModes.getOrElse(state.trendingViewMode) { "网格" },
                    color = modernPalette().accent,
                    fontSize = 14.sp,
                    modifier = Modifier.modernClick(onClick = vm::cycleTrendingViewMode).padding(horizontal = 4.dp, vertical = 4.dp),
                )
            },
        )
        Spacer(Modifier.height(8.dp))
        ModernSegmented(
            options = TrendingCats.map { it.second },
            selected = TrendingCats.indexOfFirst { it.first == state.trendingCat }.coerceAtLeast(0),
            onSelect = { vm.selectTrendingCat(TrendingCats[it].first) },
        )
        Spacer(Modifier.height(10.dp))
        TrendingGroupRow(state, vm, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        TrendingSection(state, vm, columns = 3)
        Spacer(Modifier.height(96.dp))
    }
}

/** 横屏：左栏（历史 / 大类 / 小类 / 视图），右栏榜单 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModernTrendingLandscape(state: SearchUiState, vm: SearchViewModel, confirmClear: () -> Unit) {
    if (state.trending.loading) {
        ModernSpinner()
        return
    }
    if (state.trending.error || state.trending.groups.isEmpty()) {
        TrendingFailure(vm)
        return
    }
    val palette = modernPalette()
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(300.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 12.dp, bottom = 24.dp),
        ) {
            if (state.history.isNotEmpty()) {
                ModernSectionHeader("最近搜索", action = "清空", onAction = confirmClear)
                HistoryChips(state.history, vm)
                Spacer(Modifier.height(18.dp))
            }
            Text("大类", color = palette.secondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            ModernSegmented(
                options = TrendingCats.map { it.second },
                selected = TrendingCats.indexOfFirst { it.first == state.trendingCat }.coerceAtLeast(0),
                onSelect = { vm.selectTrendingCat(TrendingCats[it].first) },
            )
            Text("小类", color = palette.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.trending.groups.forEach { group ->
                    ModernChip(group.label, state.trendingGroupKey == group.key, onClick = { vm.selectTrendingGroup(group.key) })
                }
            }
            Text("视图", color = palette.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            ModernSegmented(TrendingModes, state.trendingViewMode.coerceIn(0, 3), onSelect = vm::setTrendingViewMode)
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 20.dp, bottom = 24.dp),
        ) {
            ModernSectionHeader("热搜榜", icon = ModernIcons.Flame, iconTint = ModernRankColors[0], trailing = {
                Text("${currentTrending(state).size} 部", color = palette.secondary, fontSize = 13.sp)
            })
            Spacer(Modifier.height(10.dp))
            TrendingSection(state, vm, columns = 4)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun HistoryChips(history: List<String>, vm: SearchViewModel) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        history.forEach { word ->
            ModernChip(
                word,
                selected = false,
                onClick = { vm.search(word) },
                onLongClick = { vm.deleteHistoryItem(word) },
                modifier = Modifier.widthIn(max = 220.dp),
            )
        }
    }
}

@Composable
private fun TrendingGroupRow(state: SearchUiState, vm: SearchViewModel, modifier: Modifier) {
    val palette = modernPalette()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            Modifier.weight(1f).horizontalFadingEdges(start = 0.dp, end = 18.dp),
            contentPadding = PaddingValues(end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(state.trending.groups) { group ->
                ModernChip(group.label, state.trendingGroupKey == group.key, onClick = { vm.selectTrendingGroup(group.key) })
            }
        }
        Text("${currentTrending(state).size} 部", color = palette.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** 切分类时榜单压暗 + 「正在切换」小胶囊 */
@Composable
private fun TrendingSection(state: SearchUiState, vm: SearchViewModel, columns: Int) {
    val alpha by animateFloatAsState(if (state.trendingSwitching) 0.4f else 1f, label = "trendingDim")
    Box {
        Box(Modifier.fillMaxWidth().alpha(alpha)) {
            TrendingItems(currentTrending(state), state.trendingViewMode, columns) { vm.search(it.title) }
        }
        if (state.trendingSwitching) {
            Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) {
                ModernMatchingPill("正在切换分类")
            }
        }
    }
}

@Composable
private fun TrendingFailure(vm: SearchViewModel) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ModernEmpty(
            icon = ModernIcons.Refresh,
            title = "热搜加载失败",
            message = "网络不太顺畅，稍后再试",
            actions = { ModernButton("重新加载", onClick = { vm.loadTrending(forceRefresh = true) }, height = 40.dp) },
        )
    }
}
