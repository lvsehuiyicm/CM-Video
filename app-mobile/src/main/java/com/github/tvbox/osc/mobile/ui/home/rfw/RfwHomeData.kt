package com.github.tvbox.osc.mobile.ui.home.rfw

import com.github.tvbox.osc.mobile.data.HomeUiState
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.VodItem

/**
 * 沉浸取色状态：当前轮播下标、主视觉图、四色（ARGB：primary / secondary / background / accent）。
 * 默认值与 PeekPro `_PeekCustomHomeHostState` 初始值一致。
 */
data class RfwImmersive(
    val index: Int = 0,
    val imageUrl: String = "",
    val colors: List<Long> = DEFAULT_COLORS,
) {
    companion object {
        val DEFAULT_COLORS = listOf(0xFF263238L, 0xFF182126L, 0xFF080C0FL, 0xFFC9D3DCL)
    }
}

/** Material 3 配色（ARGB），对应 data.home.theme */
data class RfwSchemeColors(
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val surface: Long,
    val surfaceContainer: Long,
    val surfaceContainerHigh: Long,
    val onSurface: Long,
    val onSurfaceVariant: Long,
    val outlineVariant: Long,
) {
    companion object {
        /** M3 baseline light，测试和兜底用 */
        val Baseline = RfwSchemeColors(
            0xFF6750A4, 0xFFFFFFFF, 0xFFEADDFF, 0xFF21005D, 0xFFFEF7FF,
            0xFFF3EDF7, 0xFFECE6F0, 0xFF1D1B20, 0xFF49454F, 0xFFCAC4D0,
        )
    }
}

/**
 * HomeUiState → 主题的 data.home。
 *
 * 逐字段移植 PeekPro `_buildHomeData`：字段名、类型（Dart int ↔ Long、double ↔ Double）、
 * 断点（600/800/1200）、比例（wideListRatio 3.6/6/8、textListRatio 4.7/9/14）、
 * 吸顶高度公式都保持一致 —— 主题里大量 switch 和尺寸是按这些值写的。
 */
object RfwHomeData {

    /** Flutter Icons 的码位（MaterialIcons 字体） */
    val ICONS: Map<String, Long> = linkedMapOf(
        "back" to 0xe092L,
        "filter" to 0xf068L,
        "layout" to 0xf0d7L,
        "refresh" to 0xe514L,
        "topBar" to 0xf4c0L,
        "search" to 0xe567L,
        "push" to 0xe053L,
        "history" to 0xe314L,
        "favorite" to 0xe25cL,
        "source" to 0xf01faL,
        "api" to 0xf0616L,
        "expand" to 0xf82bL,
        "open" to 0xf63bL,
        "play" to 0xe4cbL,
        // 分区 / 二级页 / 抽屉常用
        "chevronRight" to 0xe15fL,
        "backIos" to 0xe094L,
        "tune" to 0xe683L,
        "sparkle" to 0xe0b7L,
        "dropDown" to 0xe098L,
        "dropUp" to 0xe09aL,
        "close" to 0xe16aL,
        "apps" to 0xe08fL,
        "gridView" to 0xe2eaL,
        "swap" to 0xe625L,
        "menu" to 0xe3dcL,
    )

    /** 分区每行预览几部（data.home.sections[].items） */
    const val SECTION_PREVIEW = 6

    fun gridColumnsFor(width: Double): Int = when {
        width >= 1200 -> 6
        width >= 800 -> 5
        width >= 600 -> 4
        else -> 3
    }

    fun build(
        state: HomeUiState,
        layoutName: String,
        viewportWidth: Double,
        viewportHeight: Double,
        immersive: RfwImmersive,
        scheme: RfwSchemeColors,
        /** 二级分类页（widget categoryPage）当前是否打开 */
        categoryOpen: Boolean = false,
        /** 多风格：当前风格的键值表，和全部风格的列表（见 RfwSkins） */
        skin: RfwSkins.Resolved = RfwSkins.Resolved.None,
        /** 首页首次加载中，[state] 是 RfwSkeleton 生成的占位数据 */
        booting: Boolean = false,
    ): Map<String, Any?> {
        val width = viewportWidth
        val height = viewportHeight
        val gridColumns = gridColumnsFor(width)
        val filterGroups = state.filters
        val visibleFilterGroupCount = filterGroups.size.coerceIn(1, 4)
        val filterPanelHeight = (filterGroups.size.coerceIn(1, 4) * 39 + 8).toDouble()
        val immersiveFilterPanelHeight =
            visibleFilterGroupCount * (if (gridColumns == 3) 28.0 else 26.0) + (if (gridColumns == 3) 8.0 else 4.0)
        val immersiveFilterHeaderSpacing = if (gridColumns == 3) 16.0 else 15.0
        val filterHeaderSpacing = if (gridColumns == 3) 16.0 else 19.0
        val showFilterPanel = state.showFilters && filterGroups.isNotEmpty()
        val recommend = state.recommend
        val activeRecommendIndex = if (recommend.isEmpty()) 0 else immersive.index.coerceIn(0, recommend.size - 1)
        val activeRecommend = recommend.getOrNull(activeRecommendIndex)

        // listData：PeekPro 在 Loading / Error 时 listData 为 null
        val listReady = state.listPhase == LoadPhase.Ready || state.listPhase == LoadPhase.Empty
        val items = if (listReady) state.items else emptyList()
        val page = if (listReady) state.page else 0
        val pageCount = if (listReady) state.pageCount else 0
        val total = if (listReady) items.size else 0

        val siteNames = state.sites.associate { it.key to it.name }

        fun item(v: VodItem, index: Int): Map<String, Any?> {
            return linkedMapOf(
                "index" to index.toLong(),
                "immersiveSelected" to (index == immersive.index),
                "indexLabel" to "${index + 1}",
                "rankLabel" to (index + 1).toString().padStart(2, '0'),
                "id" to v.id,
                "name" to v.name,
                "titleLogo" to "",
                "pic" to v.pic,
                "remarks" to v.note,
                "year" to (if (v.year > 0) v.year.toString() else v.yearText),
                "typeName" to v.type,
                "sourceName" to (siteNames[v.sourceKey] ?: ""),
                "sourceKey" to v.sourceKey,
                "sourceType" to 0L,
                "style" to linkedMapOf(
                    "type" to (v.style?.type ?: "rect"),
                    "ratio" to (v.style?.ratio?.toDouble() ?: 0.75),
                ),
                "vodTag" to v.tag,
                "action" to (v.action ?: ""),
                // 【壳子扩展】首页还在首次加载、这是壳子生成的占位条目（见 RfwSkeleton）
                "placeholder" to RfwSkeleton.isPlaceholder(v),
                "radarTrackIndex" to -1L,
                "radarEpisodeName" to "",
                "radarPlaySourceName" to "",
                // ---- 主题兼容字段：TMDB 功能已删除，这些字段恒为空/false，
                // 老主题读到空值会走自己的回退版式（源海报/片名）
                "tmdb" to false,
                "tmdbId" to 0L,
                "tmdbIsMovie" to false,
                "backdrop" to "",
                "tmdbPoster" to "",
                "tmdbYear" to "",
                "tmdbType" to "",
                "rating" to "",
                "genres" to "",
                "runtime" to "",
                "tagline" to "",
                "overview" to "",
                "subtitle" to "",
            )
        }

        fun filterGroup(groupIndex: Int): Map<String, Any?> {
            val group = filterGroups[groupIndex]
            val selected = state.selectedFilters[group.key]
            return linkedMapOf(
                "key" to group.key,
                "name" to group.name,
                "selectedValue" to (selected ?: ""),
                "canExpand" to (group.options.size > 5),
                "options" to group.options.map { option ->
                    linkedMapOf(
                        "filterKey" to group.key,
                        "name" to option.name,
                        "value" to option.value,
                        "selected" to (selected == option.value),
                    )
                },
            )
        }

        // ---- 分区首页：每个分类一行（排除合成的「精选」），预览前 6 部；还没拉到时 loading = true、items 为空
        val sectionClasses = state.classes.filter { it.id != com.github.tvbox.osc.mobile.data.RECOMMEND_TYPE_ID && !it.name.startsWith("http") }
        val sections = sectionClasses.mapIndexed { i, c ->
            val sec = state.sections[c.id]
            val all = sec?.items.orEmpty()
            val phase = sec?.phase ?: LoadPhase.Loading
            linkedMapOf(
                "index" to i.toLong(),
                "typeId" to c.id,
                "typeName" to c.name,
                "phase" to when (phase) {
                    LoadPhase.Ready -> "ready"
                    LoadPhase.Empty -> "empty"
                    LoadPhase.Error -> "error"
                    else -> "loading"
                },
                "loading" to (phase == LoadPhase.Loading || phase == LoadPhase.NeedApi),
                "hasItems" to all.isNotEmpty(),
                "count" to all.size.toLong(),
                "items" to all.take(SECTION_PREVIEW).mapIndexed { j, v -> item(v, j) },
                "allItems" to all.mapIndexed { j, v -> item(v, j) },
            )
        }

        // ---- 尺寸：主题语法里没有四则运算，常用的按视口算好给出来（逻辑像素）
        val landscapeView = width > height
        val rowPad = if (gridColumns == 3) 20.0 else 32.0
        val rowGap = if (gridColumns == 3) 12.0 else 16.0
        val rowCardWidth = if (gridColumns == 3) {
            (width - rowPad - rowGap * 3) / 3.3
        } else {
            ((width - rowPad * 2 - rowGap * (SECTION_PREVIEW - 1)) / SECTION_PREVIEW).coerceAtMost(220.0)
        }.coerceAtLeast(80.0)
        val rowCardHeight = rowCardWidth * 1.5
        val rowTextHeight = 48.0
        val posterHero = minOf(width * 1.42, height * 0.74)
        // 横屏风格共用主视觉高度，首个分类离顶部的位置保持一致。
        val backdropHero = minOf(width * 0.42, height * 0.66).coerceIn(260.0, 600.0)
        // 通透的大背景独立延伸，结束点严格落在首排竖海报的一半。
        val transparentHero = if (gridColumns == 3) posterHero else backdropHero
        val transparentSectionHeader = 56.0
        val gridPad = if (gridColumns == 3) 14.0 else 28.0
        val gridGap = if (gridColumns == 3) 10.0 else 16.0
        val gridColumnsPoster = gridColumns + if (gridColumns >= 5) 1 else 0
        val gridCardWidth = (width - gridPad * 2 - gridGap * (gridColumnsPoster - 1)) / gridColumnsPoster
        val metrics = linkedMapOf(
            "landscape" to landscapeView,
            // 竖版海报主视觉：竖屏铺满宽度、按 2:3 留出大半屏
            "posterHero" to posterHero,
            // 横图主视觉：横屏 / 平板。以前占到屏高 82%，首屏几乎只剩轮播；留出下面第一排海报
            "backdropHero" to backdropHero,
            "transparentHero" to transparentHero,
            "transparentSectionHeader" to transparentSectionHeader,
            "transparentBackdrop" to transparentHero + transparentSectionHeader + rowCardHeight * 0.5,
            "rowPadding" to rowPad,
            "rowGap" to rowGap,
            "rowCardWidth" to rowCardWidth,
            "rowCardHeight" to rowCardHeight,
            "rowHeight" to rowCardHeight + rowTextHeight,
            "sectionHeight" to rowCardHeight + rowTextHeight + 58.0,
            "gridPadding" to gridPad,
            "gridGap" to gridGap,
            "gridColumns" to gridColumnsPoster.toLong(),
            "gridCardWidth" to gridCardWidth,
            // 海报 2:3 + 下方两行字
            "gridRatio" to gridCardWidth / (gridCardWidth * 1.5 + 46.0),
        )

        val selectedName = state.classes.firstOrNull { it.id == state.selectedTypeId }?.name.orEmpty()
        val filterSummary = filterGroups.mapNotNull { g ->
            val v = state.selectedFilters[g.key].orEmpty()
            if (v.isEmpty()) null else g.options.firstOrNull { it.value == v }?.name
        }.joinToString(" · ")

        val activeMap: Map<String, Any?> = if (activeRecommend == null) {
            linkedMapOf(
                "index" to 0L,
                "indexLabel" to "1",
                "rankLabel" to "01",
                "id" to "",
                "name" to "",
                "pic" to "",
                "remarks" to "",
                "year" to "",
                "typeName" to "",
                "titleLogo" to "",
                "tmdb" to false,
                "tmdbId" to 0L,
                "tmdbIsMovie" to false,
                "backdrop" to "",
                "tmdbPoster" to "",
                "tmdbYear" to "",
                "tmdbType" to "",
                "rating" to "",
                "genres" to "",
                "runtime" to "",
                "tagline" to "",
                "overview" to "",
                "subtitle" to "",
            )
        } else item(activeRecommend, activeRecommendIndex)

        return linkedMapOf(
            "contractVersion" to 1L,
            "layoutName" to layoutName,
            "viewportWidth" to width,
            "viewportHeight" to height,
            "isLandscape" to (width > height),
            "source" to linkedMapOf(
                // 首次加载还不知道站源名时给占位（骨架模式下画成灰条），不再露出 T4 这种内部名字
                "name" to state.sourceName.ifEmpty { if (booting) RfwSkeleton.text(4) else "T4" },
                "key" to state.sourceKey,
                "type" to 0L,
                // 【壳子扩展】接口配置里的 logo（完整地址，可能是 GIF）；没有时为空串
                "logo" to state.apiLogo,
                "hasLogo" to state.apiLogo.isNotBlank(),
            ),
            // 【壳子扩展】首页首次加载中：分类、列表、推荐、分区都是壳子按主题版式生成的占位数据
            "booting" to booting,
            "home" to linkedMapOf(
                "type" to 0L,
                "hikerSkipEr" to false,
                "recommend" to recommend.mapIndexed { i, v -> item(v, i) },
            ),
            // 主题兼容：TMDB 已删除，开关恒为 false，老主题走回退版式
            "tmdb" to linkedMapOf(
                "enabled" to false,
                "integration" to false,
                "autoScrape" to false,
                "configured" to false,
            ),
            "classes" to state.classes.map {
                linkedMapOf(
                    "typeId" to it.id,
                    "typeName" to it.name,
                    "selected" to (it.id == state.selectedTypeId),
                )
            },
            "classCount" to state.classes.size.toLong(),
            "selectedTypeName" to selectedName,
            // 已选筛选项的名字，「全部」不算；一个没选就是空串
            "filterSummary" to filterSummary,
            "sections" to sections,
            "sectionCount" to sections.size.toLong(),
            "sectionCountLabel" to "${sections.size}",
            "categoryOpen" to categoryOpen,
            "metrics" to metrics,
            "skin" to skin.skin,
            "skins" to skin.list,
            "skinId" to skin.id,
            // 骨架占位：分区还在加载时循环它画灰块
            "skeleton" to (0 until SECTION_PREVIEW).map { linkedMapOf("index" to it.toLong()) },
            "hasManyClasses" to (state.classes.size > 5),
            "selectedTypeId" to state.selectedTypeId,
            "filters" to filterGroups.indices.map(::filterGroup),
            "visibleFilters" to filterGroups.indices.take(visibleFilterGroupCount).map(::filterGroup),
            "showFilters" to showFilterPanel,
            "hasFilters" to filterGroups.isNotEmpty(),
            "filterCount" to filterGroups.size.toLong(),
            // 筛选组多于 visibleFilters（前 4 组）时才需要「更多筛选」
            "hasMoreFilters" to (filterGroups.size > visibleFilterGroupCount),
            "filterPanelHeight" to filterPanelHeight,
            "immersiveFilterPanelHeight" to immersiveFilterPanelHeight,
            "immersiveStickyHeaderHeight" to
                54.0 + (if (showFilterPanel) immersiveFilterPanelHeight + immersiveFilterHeaderSpacing else 0.0),
            "stickyHeaderHeight" to 54.0 + (if (showFilterPanel) filterPanelHeight + filterHeaderSpacing else 0.0),
            "displayStyle" to state.displayStyle.key,
            "gridColumns" to gridColumns.toLong(),
            "largeGridColumns" to (if (gridColumns > 2) gridColumns - 1 else 2).toLong(),
            "bannerColumns" to (if (width >= 900) 3L else 2L),
            "wideListRatio" to when {
                width >= 900 -> 8.0
                width >= 600 -> 6.0
                else -> 3.6
            },
            "textListRatio" to when {
                width >= 900 -> 14.0
                width >= 600 -> 9.0
                else -> 4.7
            },
            "heroHeight" to (if (width >= 900) 300.0 else 220.0),
            "loading" to (state.listPhase == LoadPhase.Loading),
            // 下拉刷新进行中（列表还保留着旧内容）
            "refreshing" to state.refreshing,
            "errorMessage" to (if (state.listPhase == LoadPhase.Error) state.listMessage else ""),
            "canNavigateBack" to state.canGoBack,
            "page" to page.toLong(),
            "pageLabel" to "$page",
            "pagecount" to pageCount.toLong(),
            "limit" to (if (listReady) items.size.toLong() else 0L),
            "total" to total.toLong(),
            "totalLabel" to "$total",
            "hasMore" to (listReady && page < pageCount),
            "items" to items.mapIndexed { i, v -> item(v, i) },
            "hasRecommend" to recommend.isNotEmpty(),
            "immersive" to linkedMapOf(
                "enabled" to (activeRecommend != null),
                "index" to immersive.index.toLong(),
                "imageUrl" to immersive.imageUrl,
                "primaryColor" to immersive.colors[0],
                "secondaryColor" to immersive.colors[1],
                "backgroundColor" to immersive.colors[2],
                // 明亮点缀色：从画面里挑的亮色，深色背景上清晰可读，适合强调条 / 指示器 / 小图标
                "accentColor" to immersive.colors.getOrElse(3) { RfwImmersive.DEFAULT_COLORS[3] },
                "active" to activeMap,
            ),
            "theme" to linkedMapOf(
                "primary" to scheme.primary,
                "onPrimary" to scheme.onPrimary,
                "primaryContainer" to scheme.primaryContainer,
                "onPrimaryContainer" to scheme.onPrimaryContainer,
                "surface" to scheme.surface,
                "surfaceContainer" to scheme.surfaceContainer,
                "surfaceContainerHigh" to scheme.surfaceContainerHigh,
                "onSurface" to scheme.onSurface,
                "onSurfaceVariant" to scheme.onSurfaceVariant,
                "outlineVariant" to scheme.outlineVariant,
            ),
            "icons" to ICONS,
        )
    }

    /** _peekResolveSourceTopBackdropColor：root Container 头部的 color 或渐变首色 */
    fun sourceTopBackdropColor(source: String): Long? {
        val root = Regex("""widget\s+root\s*=\s*Container\s*\(""").find(source) ?: return null
        val rest = source.substring(root.range.last + 1)
        val child = Regex("""\bchild\s*:""").find(rest)
        val end = child?.range?.first ?: minOf(1600, rest.length)
        val header = rest.substring(0, end)
        fun parse(hex: String): Long? {
            val h = hex.removePrefix("0x").removePrefix("0X")
            if (h.length != 6 && h.length != 8) return null
            val v = h.toLongOrNull(16) ?: return null
            val argb = if (h.length == 6) (0xFF000000L or v) else v
            return if ((argb ushr 24) and 0xFF == 0L) null else argb
        }
        Regex("""\bcolor\s*:\s*(0x[0-9a-fA-F]{6,8})""").find(header)?.let { m -> parse(m.groupValues[1])?.let { return it } }
        Regex("""\bcolors\s*:\s*\[\s*(0x[0-9a-fA-F]{6,8})""").find(header)?.let { m -> return parse(m.groupValues[1]) }
        return null
    }
}
