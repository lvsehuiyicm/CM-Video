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
import java.io.File

/** 单测公用：真实的 HomeUiState → RfwHomeData.build，主题直接读 main/assets 里的内置文件 */
object RfwFixtures {

    fun vod(index: Int, prefix: String = "影片") = VodItem(
        id = "id$index",
        name = "$prefix 标题 $index",
        pic = "https://example.com/p$index.jpg",
        note = "更新至第 ${index + 1} 集",
        year = 2026,
        type = "剧情",
        area = "日本",
        sourceKey = "site",
        tag = "",
    )

    fun state(
        style: ListDisplayStyle = ListDisplayStyle.Grid,
        hasRecommend: Boolean = true,
        showFilters: Boolean = false,
        itemCount: Int = 12,
        listPhase: LoadPhase = LoadPhase.Ready,
    ) = HomeUiState(
        phase = LoadPhase.Ready,
        sourceKey = "site",
        sourceName = "测试源",
        sites = listOf(SiteItem("site", "测试源", true)),
        classes = listOf(
            CategoryItem("recommend", "精选"),
            CategoryItem("tv", "剧集"),
            CategoryItem("movie", "电影"),
            CategoryItem("anime", "动漫"),
            CategoryItem("show", "综艺"),
            CategoryItem("doc", "纪录片"),
        ),
        selectedTypeId = "recommend",
        filters = listOf(
            FilterGroup("area", "地区", listOf(FilterOption("全部", ""), FilterOption("日本", "日本"), FilterOption("美国", "美国"))),
            FilterGroup(
                "year", "年份",
                (2020..2026).map { FilterOption("$it", "$it") },
            ),
        ),
        selectedFilters = mapOf("area" to ""),
        showFilters = showFilters,
        displayStyle = style,
        items = if (listPhase == LoadPhase.Ready) (0 until itemCount).map { vod(it) } else emptyList(),
        recommend = if (hasRecommend) (0 until 6).map { vod(it, "推荐") } else emptyList(),
        listPhase = listPhase,
        page = 1,
        pageCount = 3,
        sections = mapOf(
            "tv" to HomeSection("tv", (0 until 9).map { vod(it, "剧集") }, LoadPhase.Ready),
            "movie" to HomeSection("movie", emptyList(), LoadPhase.Empty),
            "anime" to HomeSection("anime", emptyList(), LoadPhase.Error),
            // show / doc 还没拉到：Loading
        ),
    )

    fun data(
        state: HomeUiState,
        width: Double = 400.0,
        height: Double = 890.0,
        categoryOpen: Boolean = false,
        compiled: RfwCompiledTheme? = null,
        skinId: String? = null,
        immersive: RfwImmersive = RfwImmersive(),
    ): Map<String, Any?> = mapOf(
        "home" to RfwHomeData.build(
            state, "test", width, height, immersive, RfwSchemeColors.Baseline, categoryOpen,
            compiled?.let { RfwSkins.resolve(RfwSkins.of(it.runtime), skinId, immersive.colors, landscape = width > height) }
                ?: RfwSkins.Resolved.None,
        ),
    )

    /** 内置主题目录：Gradle 单测的工作目录是模块根目录 */
    fun themeDir(): File = listOf(File("src/main/assets/home_themes"), File("app-mobile/src/main/assets/home_themes"))
        .first { it.isDirectory }

    fun themes(): Map<String, String> = themeDir().listFiles().orEmpty()
        .filter { it.name.endsWith(".rfwtxt") }
        .sortedBy { it.name }
        .associate { it.nameWithoutExtension to it.readText() }

    fun theme(name: String): String = File(themeDir(), "$name.rfwtxt").readText()
}
