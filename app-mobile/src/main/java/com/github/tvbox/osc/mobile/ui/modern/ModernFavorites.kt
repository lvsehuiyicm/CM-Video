package com.github.tvbox.osc.mobile.ui.modern

import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.FavoriteItem
import com.github.tvbox.osc.mobile.data.LibraryViewModel
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.ui.library.formatRelativeTime

/** 我的收藏：大标题 + 海报网格；右上小圆钮或长按删除（都先确认） */
@Composable
fun ModernFavoriteScreen(vm: LibraryViewModel, onBack: () -> Unit, onOpenItem: (VodItem) -> Unit) {
    val state by vm.state.collectAsState()
    val palette = modernPalette()
    val haptic = LocalHapticFeedback.current
    var confirmClear by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<FavoriteItem?>(null) }
    LaunchedEffect(Unit) { vm.loadFavorites() }
    val gridState = rememberLazyGridState()
    // 大标题滚出去一半就把导航栏小标题亮出来
    val collapsed by remember { derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 60 } }
    val width = LocalConfiguration.current.screenWidthDp
    val columns = ((width - 24) / 128).coerceIn(3, 8)

    Column(Modifier.fillMaxSize().background(palette.canvas).horizontalSafePadding()) {
        ModernNavBar("我的收藏", onBack = onBack, collapsed = collapsed) {
            if (state.favorites.isNotEmpty()) {
                Text("清空", color = palette.accent, fontSize = 16.sp, modifier = Modifier.modernClick { confirmClear = true }.padding(8.dp))
            }
        }
        if (state.favoritesLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ModernSpinner() }
            return@Column
        }
        if (state.favorites.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ModernEmpty(icon = ModernIcons.Heart, title = "还没有收藏", message = "在详情页点按爱心，喜欢的影片会出现在这里")
            }
            return@Column
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = ModernTokens.PagePadding, end = ModernTokens.PagePadding, bottom = 108.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ModernLargeTitle("我的收藏", subtitle = "${state.favorites.size} 部影片")
            }
            items(state.favorites.size) { index ->
                val item = state.favorites[index]
                FavoriteCard(
                    item = item,
                    onOpen = { onOpenItem(item.vodItem) },
                    onDelete = { deleteTarget = item },
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        deleteTarget = item
                    },
                )
            }
        }
    }

    if (confirmClear) {
        ModernAlert(
            title = "清空所有收藏？",
            message = "此操作不能撤销",
            confirmLabel = "清空",
            destructive = true,
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                vm.clearFavorites()
            },
        )
    }
    deleteTarget?.let { target ->
        ModernAlert(
            title = "删除收藏",
            message = "确定要删除“${target.name}”吗？",
            confirmLabel = "删除",
            destructive = true,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                vm.deleteFavorite(target)
                deleteTarget = null
            },
        )
    }
}

@Composable
private fun FavoriteCard(item: FavoriteItem, onOpen: () -> Unit, onDelete: () -> Unit, onLongPress: () -> Unit) {
    val palette = modernPalette()
    val shape = RoundedCornerShape(ModernTokens.PosterRadius)
    Column(Modifier.modernClick(pressed = 0.965f, onLongClick = onLongPress, onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.75f).clip(shape).border(0.6.dp, palette.separator, shape)) {
            ModernPoster(item.pic, item.name, Modifier.fillMaxSize())
            item.sourceName?.takeIf { it.isNotEmpty() }?.let {
                PosterBadge(it, Modifier.align(Alignment.BottomStart).padding(6.dp))
            }
            ModernIconButton(
                ModernIcons.Close,
                "删除",
                onClick = onDelete,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                size = 24.dp,
                iconSize = 12.dp,
                tint = Color.White,
                background = Color.Black.copy(alpha = 0.45f),
            )
        }
        Text(
            stripTags(item.name),
            color = palette.label,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, top = 7.dp),
        )
        Text(
            "收藏于 ${formatRelativeTime(item.updateTime)}",
            color = palette.tertiary,
            fontSize = 11.sp,
            maxLines = 1,
            modifier = Modifier.padding(start = 2.dp, top = 1.dp),
        )
    }
}
