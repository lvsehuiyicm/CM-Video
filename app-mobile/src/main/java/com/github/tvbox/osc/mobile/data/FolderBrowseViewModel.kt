package com.github.tvbox.osc.mobile.data

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.viewmodel.SourceViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 一层文件夹：站源 + 分类 id，走源自己的 categoryContent */
data class FolderLevel(
    val sourceKey: String,
    val categoryId: String,
    val title: String,
)

data class FolderBrowseState(
    val title: String = "",
    val items: List<VodItem> = emptyList(),
    val page: Int = 1,
    val pageCount: Int = 1,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val message: String = "",
)

/**
 * 搜索/列表里的文件夹浏览：按条目自己的站源拉分类，返回上一层直接还原列表，
 * 不回源头重拉。
 */
class FolderBrowseViewModel : ViewModel() {

    private val _state = MutableStateFlow(FolderBrowseState())
    val state: StateFlow<FolderBrowseState> = _state.asStateFlow()

    private data class Level(
        val level: FolderLevel,
        val items: List<VodItem>,
        val page: Int,
        val pageCount: Int,
    )

    private val levels = ArrayDeque<Level>()
    private var requestId = 0

    /** 从第一层打开 */
    fun open(level: FolderLevel) {
        if (level.sourceKey.isEmpty() || level.categoryId.isEmpty()) return
        levels.clear()
        levels.addLast(Level(level, emptyList(), 1, 1))
        _state.value = FolderBrowseState(title = level.title, loading = true)
        viewModelScope.launch { loadPage(1, refresh = true) }
    }

    /** 点文件夹条目：整层压栈后往下钻一层 */
    fun openFolder(item: VodItem) {
        val current = levels.lastOrNull() ?: return
        if (item.id.isEmpty()) return
        val level = FolderLevel(
            sourceKey = item.sourceKey.ifEmpty { current.level.sourceKey },
            categoryId = item.id,
            title = item.name,
        )
        levels.addLast(Level(level, emptyList(), 1, 1))
        ++requestId
        _state.update {
            it.copy(
                title = level.title,
                items = emptyList(),
                page = 1,
                pageCount = 1,
                loading = true,
                loadingMore = false,
                message = "",
            )
        }
        viewModelScope.launch { loadPage(1, refresh = true) }
    }

    /** 返回上一层；没有上一层时关掉页面，由调用方处理 */
    fun back(): Boolean {
        ++requestId
        if (levels.size <= 1) {
            close()
            return false
        }
        levels.removeLast()
        val previous = levels.last()
        _state.update {
            it.copy(
                title = previous.level.title,
                items = previous.items,
                page = previous.page,
                pageCount = previous.pageCount,
                loading = false,
                loadingMore = false,
                message = if (previous.items.isEmpty()) "这个分类还没有内容" else "",
            )
        }
        return true
    }

    fun close() {
        ++requestId
        levels.clear()
        _state.value = FolderBrowseState()
    }

    fun retry() {
        val level = levels.lastOrNull() ?: return
        if (level.items.isNotEmpty() || _state.value.loading) return
        _state.update { it.copy(loading = true, message = "") }
        viewModelScope.launch { loadPage(1, refresh = true) }
    }

    fun loadMore() {
        val snapshot = _state.value
        if (snapshot.loading || snapshot.loadingMore) return
        if (snapshot.page >= snapshot.pageCount) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch { loadPage(snapshot.page + 1, refresh = false) }
    }

    private suspend fun loadPage(page: Int, refresh: Boolean) {
        val level = levels.lastOrNull()?.level ?: return
        val current = ++requestId
        // 每次请求用自己的 SourceViewModel，回包不会被别的层抢走
        val source = SourceViewModel()
        val xml = source.listResult.request {
            withContext(Dispatchers.IO) { source.getList(level.sourceKey, level.categoryId, page, emptyMap()) }
        }
        if (current != requestId) return

        val movie: Movie? = xml?.movie
        if (movie == null) {
            _state.update {
                if (refresh) it.copy(loading = false, loadingMore = false, message = "分类内容加载失败")
                // 补页失败按到底处理，已经出来的条目留着
                else it.copy(loadingMore = false, pageCount = it.page)
            }
            return
        }

        val items = movie.videoList.orEmpty().map { toVodItem(it, level.sourceKey) }
        val loadedPage = loadedPageOf(if (movie.page > 0) movie.page else 0, page)
        val slot = levels.lastOrNull() ?: return
        val merged = if (refresh) items else mergeItems(slot.items, items)
        val pageCount = when {
            items.isEmpty() -> loadedPage
            // 这一页没带新条目（源忽略 pg）也算到底
            !refresh && merged.size == slot.items.size -> loadedPage
            else -> pageCountOf(movie.pagecount, loadedPage, false)
        }
        levels.removeLast()
        levels.addLast(
            slot.copy(
                items = merged,
                page = loadedPage,
                pageCount = pageCount,
            )
        )
        _state.update {
            it.copy(
                items = merged,
                page = loadedPage,
                pageCount = pageCount,
                loading = false,
                loadingMore = false,
                message = if (merged.isEmpty()) "这个分类还没有内容" else "",
            )
        }
    }

    private fun toVodItem(video: Movie.Video, fallbackSource: String): VodItem = VodItem(
        id = video.id.orEmpty(),
        name = video.name.orEmpty(),
        pic = video.pic.orEmpty(),
        note = video.note.orEmpty(),
        year = video.year,
        type = video.type.orEmpty(),
        area = video.area.orEmpty(),
        sourceKey = video.sourceKey.orEmpty().ifEmpty { fallbackSource },
        tag = video.tag.orEmpty(),
        yearText = video.yearText.orEmpty(),
        action = video.action,
    )

    private fun mergeItems(previous: List<VodItem>, incoming: List<VodItem>): List<VodItem> {
        val merged = ArrayList<VodItem>(previous.size + incoming.size)
        val seen = HashSet<String>(previous.size + incoming.size)
        for (item in previous) if (item.id.isEmpty() || seen.add(item.id)) merged.add(item)
        for (item in incoming) if (item.id.isEmpty() || seen.add(item.id)) merged.add(item)
        return merged
    }

    /** 先注册观察者再发请求，避免同步回包丢失 */
    private suspend fun <T> LiveData<T>.request(start: suspend () -> Unit): T? =
        withTimeoutOrNull(RequestTimeoutMs) {
            coroutineScope {
                val result = async(start = CoroutineStart.UNDISPATCHED) { awaitNext() }
                start()
                result.await()
            }
        }

    private companion object {
        const val RequestTimeoutMs = 30_000L
    }
}
