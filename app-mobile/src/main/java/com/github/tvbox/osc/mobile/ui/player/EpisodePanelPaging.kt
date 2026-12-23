package com.github.tvbox.osc.mobile.ui.player

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.github.tvbox.osc.mobile.data.EpisodeDisplayMode

internal const val EpisodesPerPage = 50

/** 分段合集标签：正序为 1-50、51-100…，倒序为 1235-1186、1185-1136…、35-1，与页内集序严格一致。 */
internal fun episodeRangeLabel(pageIndex: Int, count: Int, reversed: Boolean, pageSize: Int = EpisodesPerPage): String {
    if (count <= 0) return ""
    val firstPos = (pageIndex * pageSize).coerceIn(0, count - 1)
    val lastPos = minOf(count - 1, firstPos + pageSize - 1)
    val firstNum = (if (reversed) count - 1 - firstPos else firstPos) + 1
    val lastNum = (if (reversed) count - 1 - lastPos else lastPos) + 1
    return if (firstNum == lastNum) "$firstNum" else "$firstNum-$lastNum"
}

/** 网格与页码同时更新，下次测量时使用新页的集数。 */
internal class EpisodePanelPaging(
    val grid: LazyGridState,
    private val count: Int,
    private val reversed: Boolean,
    val currentPosition: Int,
) {
    val pageCount = (count + EpisodesPerPage - 1) / EpisodesPerPage
    var page by mutableIntStateOf(currentPosition.coerceAtLeast(0) / EpisodesPerPage)
        private set
    val items: List<Int> by derivedStateOf {
        val first = page * EpisodesPerPage
        (first until minOf(count, first + EpisodesPerPage)).map { if (reversed) count - 1 - it else it }
    }

    fun jumpTo(position: Int) {
        if (position !in 0 until count) return
        page = position / EpisodesPerPage
        grid.requestScrollToItem(position % EpisodesPerPage)
    }
}

@Composable
internal fun rememberEpisodePanelPaging(
    sourceIndex: Int,
    flag: String?,
    count: Int,
    current: Int,
    reversed: Boolean,
    displayMode: EpisodeDisplayMode?,
    identityKey: Any? = null,
    visibleHeight: Int = 0,
): EpisodePanelPaging {
    val grid = rememberLazyGridState()
    val position = when {
        current !in 0 until count -> -1
        reversed -> count - 1 - current
        else -> current
    }
    val paging = remember(grid, identityKey, sourceIndex, flag, count, current, reversed) {
        EpisodePanelPaging(grid, count, reversed, position)
    }
    LaunchedEffect(paging, displayMode) {
        if (position >= 0 && paging.page == position / EpisodesPerPage) {
            grid.revealEpisode(position % EpisodesPerPage, visibleHeight)
        } else if (position < 0 && count > 0) {
            grid.scrollToItem(0)
        }
    }
    return paging
}

/** 已完整可见时保留用户的滚动位置。 */
internal suspend fun LazyGridState.revealEpisode(index: Int, visibleHeight: Int = 0) {
    val layout = layoutInfo
    val end = if (visibleHeight > 0) minOf(layout.viewportEndOffset, layout.viewportStartOffset + visibleHeight)
        else layout.viewportEndOffset
    val visible = layout.visibleItemsInfo.any {
        it.index == index && it.offset.y >= layout.viewportStartOffset && it.offset.y + it.size.height <= end
    }
    if (!visible) scrollToItem(index)
}

/** 横向选择条只跟随目标变化，普通重组不会打断手动浏览。 */
@Composable
internal fun rememberSelectionRowState(index: Int): LazyListState {
    val state = rememberLazyListState()
    LaunchedEffect(state, index) {
        if (index < 0) return@LaunchedEffect
        val layout = state.layoutInfo
        val visible = layout.visibleItemsInfo.any {
            it.index == index && it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset
        }
        if (!visible) state.scrollToItem(index)
    }
    return state
}
