package com.github.tvbox.osc.mobile.data

/** 首页推荐专用的分类 id */
const val RECOMMEND_TYPE_ID = "recommend"

/** 加载阶段 */
enum class LoadPhase { Loading, Ready, Empty, Error, NeedApi }

/** 分类页签 */
data class CategoryItem(val id: String, val name: String)

/** 筛选项，value 是下发给接口的值，name 是显示名 */
data class FilterOption(val name: String, val value: String)

/** 筛选组，一组只选一个值 */
data class FilterGroup(val key: String, val name: String, val options: List<FilterOption>)

/** 站源在接口配置里声明的展示风格：type 是 rect/oval/list，ratio 是宽高比 */
data class VodStyle(val type: String, val ratio: Float)

/** TV GridFragment 将 folder 和 cover 都作为分类入口；action 优先于 tag 分发。 */
data class VodItem(
    val id: String,
    val name: String,
    val pic: String,
    val note: String,
    val year: Int,
    val type: String,
    val area: String,
    val sourceKey: String,
    val tag: String,
    /** 源返回的非数值年份文本，例如红果的“爆剧”“新剧”。 */
    val yearText: String = "",
    val action: String? = null,
    /** 条目自带的展示风格（node 源会逐条给） */
    val style: VodStyle? = null,
) {
    val isFolder: Boolean get() = tag == "folder"
    val isCategoryEntry: Boolean get() = tag == "folder" || tag == "cover"
}

/** 站源 */
data class SiteItem(val key: String, val name: String, val searchable: Boolean)

/** 首页分区：一个分类的第一页预览（Emby 式分区首页用），phase 为 Loading 时 items 为空 */
data class HomeSection(
    val typeId: String,
    val items: List<VodItem> = emptyList(),
    val phase: LoadPhase = LoadPhase.Loading,
)

/** 首页状态，界面只读这一份 */
data class HomeUiState(
    val phase: LoadPhase = LoadPhase.Loading,
    val message: String = "",
    val sourceKey: String = "",
    val sourceName: String = "",
    val apiLogo: String = "",
    val sites: List<SiteItem> = emptyList(),
    /** 当前接口为本地自定义站源时为 true，首页站源弹窗允许排序、置顶与删除 */
    val canManageSites: Boolean = false,
    val classes: List<CategoryItem> = emptyList(),
    val selectedTypeId: String = "",
    val canGoBack: Boolean = false,
    val filters: List<FilterGroup> = emptyList(),
    val selectedFilters: Map<String, String> = emptyMap(),
    val showFilters: Boolean = true,
    val displayStyle: ListDisplayStyle = ListDisplayStyle.Grid,
    /** 用户手动切过样式：此时不再让站源声明的 style 压过去 */
    val manualStyle: Boolean = false,
    val sourceStyle: VodStyle? = null,
    val items: List<VodItem> = emptyList(),
    /** 首页接口自带的推荐（homeVideoContent），自定义首页主题拿它做轮播 */
    val recommend: List<VodItem> = emptyList(),
    val listPhase: LoadPhase = LoadPhase.Loading,
    val listMessage: String = "",
    /** 下拉刷新的指示器开关，由列表请求自己收尾 */
    val refreshing: Boolean = false,
    val page: Int = 1,
    val pageCount: Int = 1,
    val loadingMore: Boolean = false,
    /** 分区预览，按分类 id；只有主题用到 data.home.sections 时才会去拉 */
    val sections: Map<String, HomeSection> = emptyMap(),
    /**
     * 屏幕上是冷启动铺的上次首页，接口还在后台初始化。
     * 这时不弹阻塞的加载框，点条目会等接口就绪后再打开。
     */
    val fromSnapshot: Boolean = false,
) {
    val hasMore: Boolean get() = page < pageCount
}
