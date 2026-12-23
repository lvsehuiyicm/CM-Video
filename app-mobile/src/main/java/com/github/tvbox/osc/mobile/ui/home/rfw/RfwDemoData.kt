package com.github.tvbox.osc.mobile.ui.home.rfw

import com.github.tvbox.osc.mobile.data.CategoryItem
import com.github.tvbox.osc.mobile.data.FilterGroup
import com.github.tvbox.osc.mobile.data.FilterOption
import com.github.tvbox.osc.mobile.data.HomeSection
import com.github.tvbox.osc.mobile.data.HomeUiState
import com.github.tvbox.osc.mobile.data.ListDisplayStyle
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.SiteItem
import com.github.tvbox.osc.mobile.data.VodItem

/**
 * 预览与语法检查用的演示数据。
 * 海报地址用 `rfwdemo:<n>`，T4Image 会画成程序生成的渐变海报，离线也有完整的视觉效果。
 */
object RfwDemoData {

    private val titles = listOf(
        "星海回响", "逆光航线", "昨日谜城", "无界追踪", "雾港来信", "长夜行舟", "深蓝档案", "白昼流星",
        "风起长安", "子夜回声", "边境之光", "雪国列车", "镜中迷宫", "破晓时分", "云端之上", "孤岛秘闻",
        "极地狂奔", "暗河", "千灯之城", "最后的夏天", "南方来信", "山海之约", "倒计时", "第七日",
    )
    private val notes = listOf("更新至 12 集", "HD 中字", "全 24 集", "热播中", "4K 杜比", "已完结", "更新至 8 集", "抢先版")
    private val types = listOf("剧情", "悬疑", "科幻", "动作", "爱情", "动画", "纪录", "喜剧")

    fun vod(index: Int, prefix: String = "") = VodItem(
        id = "demo$prefix$index",
        name = titles[index % titles.size] + if (index >= titles.size) " ${index / titles.size + 1}" else "",
        pic = "rfwdemo:${index + prefix.length * 7}",
        note = notes[index % notes.size],
        year = 2020 + index % 7,
        type = types[index % types.size],
        area = if (index % 3 == 0) "华语" else if (index % 3 == 1) "欧美" else "日韩",
        sourceKey = "demo",
        tag = "",
    )

    val classes = listOf(
        CategoryItem("recommend", "精选"),
        CategoryItem("tv", "剧集"),
        CategoryItem("movie", "电影"),
        CategoryItem("anime", "动漫"),
        CategoryItem("show", "综艺"),
        CategoryItem("doc", "纪录片"),
    )

    val filters = listOf(
        FilterGroup("type", "类型", listOf("全部", "剧情", "悬疑", "科幻", "动作", "爱情", "喜剧").map { FilterOption(it, if (it == "全部") "" else it) }),
        FilterGroup("area", "地区", listOf("全部", "华语", "欧美", "日韩").map { FilterOption(it, if (it == "全部") "" else it) }),
        FilterGroup("year", "年份", (listOf("全部") + (2026 downTo 2019).map { "$it" }).map { FilterOption(it, if (it == "全部") "" else it) }),
        FilterGroup("sort", "排序", listOf("热门", "最新", "评分").map { FilterOption(it, it) }),
    )

    fun state(
        style: ListDisplayStyle = ListDisplayStyle.Grid,
        hasRecommend: Boolean = true,
        showFilters: Boolean = false,
        listPhase: LoadPhase = LoadPhase.Ready,
        selectedTypeId: String = "recommend",
        selectedFilters: Map<String, String> = emptyMap(),
        itemCount: Int = 18,
    ) = HomeUiState(
        phase = LoadPhase.Ready,
        sourceKey = "demo",
        sourceName = "演示站源",
        sites = listOf(SiteItem("demo", "演示站源", true)),
        classes = classes,
        selectedTypeId = selectedTypeId,
        filters = filters,
        selectedFilters = selectedFilters,
        showFilters = showFilters,
        displayStyle = style,
        items = if (listPhase == LoadPhase.Ready) {
            val offset = classes.indexOfFirst { it.id == selectedTypeId }.coerceAtLeast(0) * 3
            (0 until itemCount).map { vod(it + offset) }
        } else emptyList(),
        recommend = if (hasRecommend) (0 until 6).map { vod(it, "r") } else emptyList(),
        listPhase = listPhase,
        page = 1,
        pageCount = 3,
        sections = classes.drop(1).mapIndexed { n, c ->
            c.id to HomeSection(c.id, (0 until 12).map { vod(it + n * 5, c.id) }, LoadPhase.Ready)
        }.toMap(),
    )
}
