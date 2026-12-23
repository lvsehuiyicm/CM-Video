package com.github.tvbox.osc.mobile.ui.detail

import androidx.activity.compose.BackHandler
import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.data.VodLinkCategoryState
import com.github.tvbox.osc.mobile.ui.home.PosterCard
import com.github.tvbox.osc.mobile.ui.theme.SystemBarIconClaim
import com.github.tvbox.osc.mobile.ui.theme.isDarkTone
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 简介超链接的分类列表：
 * 只查当前站源的 categoryContent(tid, pg, extend)，不走关键词搜索。
 */
@Composable
fun VodLinkCategoryScreen(
    state: VodLinkCategoryState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (VodItem) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // 本页盖在沉浸详情页之上，返回键和系统栏图标都要自己声明，否则会被详情页的处理吃掉
    BackHandler { onBack() }
    SystemBarIconClaim(lightIcons = scheme.background.isDarkTone())
    Surface(Modifier.fillMaxSize(), color = scheme.background) {
        Column(Modifier.fillMaxSize().horizontalSafePadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "返回", tint = scheme.onSurface)
                }
                Text(
                    text = state.title,
                    modifier = Modifier.weight(1f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), color = scheme.primary)
                }

                state.message.isNotEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.message, fontSize = 13.sp, color = scheme.onSurfaceVariant)
                        TextButton(onClick = onRetry) { Text("重试") }
                    }
                }

                else -> LinkCategoryGrid(state, onLoadMore = onLoadMore, onOpenItem = onOpenItem)
            }
        }
    }
}

@Composable
private fun LinkCategoryGrid(
    state: VodLinkCategoryState,
    onLoadMore: () -> Unit,
    onOpenItem: (VodItem) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val gridState = rememberLazyGridState()
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    val itemCount by rememberUpdatedState(state.items.size)
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last -> if (last >= 0 && last >= itemCount - 6) currentOnLoadMore() }
    }
    // 竖屏三列，横屏/平板按宽度加列
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(com.github.tvbox.osc.mobile.ui.adaptive.posterColumns(maxWidth)),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(state.items, key = { index, item -> "${item.sourceKey}#${item.id}#$index" }) { _, item ->
            PosterCard(
                item = item,
                onClick = { onOpenItem(item) },
                onLongClick = {},
            )
        }
        if (state.loadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = scheme.primary)
                }
            }
        }
    }
    }
}
