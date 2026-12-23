package com.github.tvbox.osc.mobile.data

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.mobile.ui.detail.VodLinkSpan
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

/** 简介超链接的分类列表：走源自己的分类接口，带 extend 筛选 */
data class VodLinkCategoryState(
    val title: String = "",
    val items: List<VodItem> = emptyList(),
    val page: Int = 1,
    val pageCount: Int = 1,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loaded: Boolean = false,
    val message: String = "",
)

class VodLinkCategoryViewModel : ViewModel() {

    private val _state = MutableStateFlow(VodLinkCategoryState())
    val state: StateFlow<VodLinkCategoryState> = _state.asStateFlow()

    private var sourceKey = ""
    private var categoryId = ""
    private var filters: Map<String, String> = emptyMap()
    private var source = SourceViewModel()
    private var requestId = 0

    /** 同一个链接重复点直接复用，换了链接才重拉 */
    fun open(key: String, span: VodLinkSpan) {
        val nextId = span.categoryId.ifEmpty { span.text }
        if (key == sourceKey && nextId == categoryId && _state.value.loaded) return
        sourceKey = key
        categoryId = nextId
        filters = span.filters
        source = SourceViewModel()
        _state.value = VodLinkCategoryState(title = span.categoryName.ifEmpty { span.text }, loading = true)
        viewModelScope.launch { loadPage(1, refresh = true) }
    }

    fun retry() {
        if (categoryId.isEmpty()) return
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
        val current = ++requestId
        val xml = source.listResult.request {
            withContext(Dispatchers.IO) { source.getList(sourceKey, categoryId, page, filters) }
        }
        if (current != requestId) return
        val movie = xml?.movie
        if (movie == null) {
            _state.update {
                if (refresh) it.copy(loading = false, loaded = true, message = "分类内容加载失败", items = emptyList())
                // 补页失败按到底处理，已经出来的条目留着
                else it.copy(loadingMore = false, pageCount = it.page)
            }
            return
        }
        val items = movie.videoList.orEmpty().map { toVodItem(it, sourceKey) }
        val loadedPage = loadedPageOf(if (movie.page > 0) movie.page else 0, page)
        _state.update {
            val merged = if (refresh) items else mergeItems(it.items, items)
            val pageCount = when {
                items.isEmpty() -> loadedPage
                // 这一页没带新条目（源忽略 pg）也算到底
                !refresh && merged.size == it.items.size -> loadedPage
                else -> pageCountOf(movie.pagecount, loadedPage, false)
            }
            it.copy(
                items = merged,
                page = loadedPage,
                pageCount = pageCount,
                loading = false,
                loadingMore = false,
                loaded = true,
                message = if (merged.isEmpty()) "这个分类还没有内容" else "",
            )
        }
    }

    private fun toVodItem(video: com.github.tvbox.osc.bean.Movie.Video, fallbackSource: String): VodItem = VodItem(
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

    /** 先注册观察者再发请求，避免同步结果/缓存回调丢失 */
    private suspend fun <T> LiveData<T>.request(start: suspend () -> Unit): T? =
        withTimeoutOrNull(30_000L) {
            coroutineScope {
                val result = async(start = CoroutineStart.UNDISPATCHED) { awaitNext() }
                start()
                result.await()
            }
        }
}
