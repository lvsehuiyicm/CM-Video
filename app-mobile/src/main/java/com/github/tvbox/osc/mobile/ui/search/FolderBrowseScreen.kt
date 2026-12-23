package com.github.tvbox.osc.mobile.ui.search

import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.github.tvbox.osc.mobile.data.FolderBrowseState
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.ui.home.PosterCard
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 文件夹浏览页：按条目的站源拉分类列表，点文件夹再往下钻一层。
 * 入口是搜索结果等跨站源列表，所以不能挂在首页的分类页签上。
 */
@Composable
fun FolderBrowseScreen(
    state: FolderBrowseState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (VodItem) -> Unit,
) {
    if (com.github.tvbox.osc.mobile.ui.theme.isModernUi()) {
        Column(Modifier.fillMaxSize().horizontalSafePadding()) {
            com.github.tvbox.osc.mobile.ui.modern.ModernNavBar(state.title, onBack = onBack)
            when {
                state.loading -> com.github.tvbox.osc.mobile.ui.modern.HomeSkeleton(Modifier.fillMaxSize().padding(top = 8.dp), withCategories = false)
                state.message.isNotEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    com.github.tvbox.osc.mobile.ui.modern.ModernEmpty(
                        icon = com.github.tvbox.osc.mobile.ui.modern.ModernIcons.Folder,
                        title = state.message,
                        actions = { com.github.tvbox.osc.mobile.ui.modern.ModernButton("重试", onClick = onRetry, height = 40.dp) },
                    )
                }
                else -> FolderGrid(state, onLoadMore = onLoadMore, onOpenItem = onOpenItem)
            }
        }
        return
    }
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(scheme.background).horizontalSafePadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = scheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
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
                CircularProgressIndicator(modifier = Modifier.size(26.dp), color = scheme.primary)
            }

            state.message.isNotEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.message, fontSize = 13.sp, color = scheme.onSurfaceVariant)
                    TextButton(onClick = onRetry) { Text("重试") }
                }
            }

            else -> FolderGrid(state, onLoadMore = onLoadMore, onOpenItem = onOpenItem)
        }
    }
}

@Composable
private fun FolderGrid(
    state: FolderBrowseState,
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
    val modern = com.github.tvbox.osc.mobile.ui.theme.isModernUi()
    // 竖屏三列，横屏/平板按宽度加列
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(com.github.tvbox.osc.mobile.ui.adaptive.posterColumns(maxWidth)),
        modifier = Modifier.fillMaxSize(),
        contentPadding = if (modern) {
            PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp)
        } else {
            PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 40.dp)
        },
        horizontalArrangement = Arrangement.spacedBy(if (modern) 12.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (modern) 16.dp else 12.dp),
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
