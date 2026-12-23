package com.github.tvbox.osc.mobile.ui.home.rfw

import com.github.tvbox.osc.mobile.data.ListDisplayStyle
import com.github.tvbox.osc.mobile.data.LoadPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 全部内置主题的兼容性总检：每套模板在 7 种显示样式 × 有无推荐 × 筛选展开与否 × 横竖屏 × 加载状态下都要
 * 1) 解析零错误 2) 求值出元素树 3) 只用到宿主组件（RfwCatalog 里有的）。
 * 数据走真实的 RfwHomeData.build，和运行时同一份契约。
 */
class RfwThemeKitTest {

    @Test
    fun allTemplatesParseAndEvaluate() {
        val themes = RfwFixtures.themes()
        assertTrue("应当有内置主题", themes.size >= 16)

        val failures = ArrayList<String>()
        val unknown = sortedMapOf<String, MutableSet<String>>()
        var evaluations = 0
        var maxNodes = 0

        themes.forEach { (name, source) ->
            val compiled = RfwCompiledTheme.compile(RfwTheme(name, name, true, source))
            if (compiled == null) {
                failures += "$name 解析失败：" + runCatching { RfwParser(RfwCompiledTheme.normalize(source)).parseLibrary() }.exceptionOrNull()?.message
                return@forEach
            }
            ListDisplayStyle.entries.forEach { style ->
                listOf(true, false).forEach { hasRecommend ->
                    listOf(false, true).forEach { showFilters ->
                        listOf(400.0 to 890.0, 890.0 to 400.0, 1280.0 to 800.0).forEach { (w, h) ->
                            listOf(LoadPhase.Ready, LoadPhase.Loading).forEach { phase ->
                                evaluations += 1
                                val label = "$name[${style.key},推荐=$hasRecommend,筛选=$showFilters,${w.toInt()}x${h.toInt()},$phase]"
                                try {
                                    val state = RfwFixtures.state(style, hasRecommend, showFilters, listPhase = phase)
                                    val root = compiled.runtime.render(data = RfwFixtures.data(state, w, h, compiled = compiled))
                                    // 声明了二级分类页的主题，二级页也要在同样的场景下跑通
                                    val page = if (compiled.runtime.has(CATEGORY_PAGE)) {
                                        compiled.runtime.render(CATEGORY_PAGE, data = RfwFixtures.data(state, w, h, categoryOpen = true, compiled = compiled))
                                            ?: run { failures += "$label 二级分类页求值为空"; null }
                                    } else null
                                    if (root == null) {
                                        failures += "$label 求值为空"
                                    } else {
                                        listOfNotNull(root, page).forEach { tree ->
                                            maxNodes = maxOf(maxNodes, countNodes(tree))
                                            collectTypes(tree).filterNot { it in RfwCatalog.ALL }.forEach { type ->
                                                unknown.getOrPut(type) { sortedSetOf() } += name
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    failures += "$label 求值失败：${e.message}"
                                }
                            }
                        }
                    }
                }
            }
        }

        println("=== 主题 ${themes.size} 套，求值 $evaluations 次，最大节点数 $maxNodes")
        assertTrue("有主题没跑通：\n" + failures.take(30).joinToString("\n"), failures.isEmpty())
        assertTrue("有组件还没实现：$unknown", unknown.isEmpty())
    }

    @Test
    fun builtinThemesPassLint() {
        val reports = RfwFixtures.themes().map { (name, source) -> name to RfwLint.check(source) }
        reports.forEach { (name, report) ->
            if (!report.ok || report.warnings.isNotEmpty()) {
                println("$name: ${report.summary} -> " + report.issues.take(6).joinToString("; ") { "第${it.line}行 ${it.message}" })
            }
        }
        val bad = reports.filter { !it.second.ok }.map { it.first }
        assertTrue("有内置主题语法检查没过：$bad", bad.isEmpty())
    }

    /** 主题兼容字段 data.home.tmdb 恒为 false，老主题走回退版式 */
    @Test
    fun homeDataExposesCompatSwitches() {
        val off = (RfwFixtures.data(RfwFixtures.state())["home"] as Map<*, *>)["tmdb"] as? Map<*, *>
        assertTrue("home 数据里没有兼容开关", off != null)
        assertEquals(false, off!!["enabled"])
        assertEquals(false, off["integration"])
        assertEquals(false, off["autoScrape"])
        assertEquals(false, off["configured"])
    }

    // ------------------------------------------------------------ 百变 Emby

    private val emby = "百变Emby-多风格分区"

    /** 分区首页：每个分类一行、只预览前 6 部；主视觉用站源海报 */
    @Test
    fun embyHomeSectionsAndHero() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))
        assertTrue("$emby 解析失败", compiled != null)
        val state = RfwFixtures.state(hasRecommend = true)

        val portrait = collectStrings(compiled!!.runtime.render(data = RfwFixtures.data(state, 400.0, 890.0, compiled = compiled))!!)
        listOf("剧集", "电影", "动漫", "综艺", "纪录片").forEach { assertTrue("分区缺少 $it", it in portrait) }
        assertTrue("合成的「精选」不该成为分区", "精选" !in portrait)
        assertTrue("分区应当预览第 1 部", "剧集 标题 0" in portrait)
        assertTrue("分区只预览前 6 部", "剧集 标题 5" in portrait && "剧集 标题 6" !in portrait)
        assertTrue("主视觉应当用站源海报", state.recommend.first().pic in portrait)

        val wide = collectStrings(compiled.runtime.render(data = RfwFixtures.data(state, 1280.0, 800.0, compiled = compiled))!!)
        assertTrue("横屏主视觉应当用站源海报", state.recommend.first().pic in wide)
    }

    /** 二级分类页：分类页签、筛选组、条目网格；筛选多于 4 组时可以展开 */
    @Test
    fun embyCategoryPage() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        assertTrue("$emby 应当声明 categoryPage", compiled.runtime.has(CATEGORY_PAGE))
        val base = RfwFixtures.state()
        val many = base.copy(
            filters = (1..6).map { n ->
                com.github.tvbox.osc.mobile.data.FilterGroup("g$n", "筛选组$n", listOf(com.github.tvbox.osc.mobile.data.FilterOption("全部", ""), com.github.tvbox.osc.mobile.data.FilterOption("选项$n", "v$n")))
            },
        )
        val store = RfwStateStore()
        fun render() = compiled.runtime.render(CATEGORY_PAGE, data = RfwFixtures.data(many, categoryOpen = true), states = store)!!
        val first = render()
        val strings = collectStrings(first)
        listOf("剧集", "电影", "筛选组1", "筛选组4", "影片 标题 0", "更多筛选").forEach { assertTrue("二级页缺少 $it", it in strings) }
        assertTrue("默认只显示前 4 组筛选", "筛选组5" !in strings)

        val toggle = findEvents(first).first { it.name == RfwRuntime.SET_STATE && (it.arguments["path"] as List<*>) == listOf("more") }
        store.handle(toggle) {}
        val expanded = collectStrings(render())
        assertTrue("展开后应当显示全部筛选组", "筛选组5" in expanded && "筛选组6" in expanded && "少一些" in expanded)
    }

    /** 滚动后点精简条：只是原地展开下拉筛选，不能触发回到顶部 */
    @Test
    fun embyCollapsedBarOpensDropdownInPlace() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val store = RfwStateStore()
        fun render() = compiled.runtime.render(CATEGORY_PAGE, data = RfwFixtures.data(RfwFixtures.state(), categoryOpen = true), states = store)!!
        fun dropdown(root: RfwElement) = findElements(root).first { it.type == "PeekMorph" }

        val page = render()
        assertEquals(false, dropdown(page).bool("open"))
        val bar = findElements(page).first { it.type == "PeekStickyGrid" }.child("collapsedHeader")!!
        val tap = findElements(bar).mapNotNull { it.event("onTap") }.first()
        val fired = ArrayList<String>()
        store.handle(tap) { fired += it.name }
        assertTrue("点精简条不该触发任何宿主动作（尤其是 scrollToTop）", fired.isEmpty())
        assertEquals(true, dropdown(render()).bool("open"))
        assertTrue("下拉里应当是完整筛选", "收起" in collectStrings(dropdown(render()).child("expanded")!!))
    }

    /** 本地状态 + 原地变形面板：点胶囊展开，面板里的入口先收起面板再执行动作；数字能拼进文字 */
    @Test
    fun embyMorphMenuUsesLocalState() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val store = RfwStateStore()
        val state = RfwFixtures.state()
        fun render() = compiled.runtime.render(data = RfwFixtures.data(state), states = store)!!
        fun morph(root: RfwElement) = findElements(root).first { it.type == "PeekMorph" }

        val closed = render()
        assertEquals(false, morph(closed).bool("open"))
        assertTrue("不该再用弹窗式抽屉", findElements(closed).none { it.type == "PeekDrawer" })
        val open = findEvents(closed).first { it.name == RfwRuntime.SET_STATE && it.arguments["value"] == true }
        store.handle(open) {}
        val opened = render()
        assertEquals(true, morph(opened).bool("open"))
        assertTrue("面板里应当显示分类数", "5" in collectStrings(morph(opened).child("expanded")!!))

        val fired = ArrayList<String>()
        val pushTile = findEvents(opened).first { e ->
            e.name == RfwRuntime.BATCH && (e.arguments["events"] as List<*>).any { (it as? RfwEvent)?.name == "openPush" }
        }
        store.handle(pushTile) { fired += it.name }
        assertEquals(listOf("openPush"), fired)
        assertEquals(false, morph(render()).bool("open"))
    }

    /** 每套风格都能渲染首页和二级页；底色真的换了；默认是奶油；切换器列出全部风格 */
    @Test
    fun embySkinsAllRender() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val table = RfwSkins.of(compiled.runtime)
        assertTrue("$emby 应当声明 skins", table != null)
        assertEquals("默认风格应当是奶油", "cream", table!!.order.first())
        assertTrue("原有 7 套风格之外应当增加通透", table.order.size >= 8 && "transparent" in table.order)
        val state = RfwFixtures.state()
        val backgrounds = HashSet<Long>()
        table.order.forEach { id ->
            listOf(400.0 to 890.0, 1280.0 to 800.0).forEach { (w, h) ->
                val home = compiled.runtime.render(data = RfwFixtures.data(state, w, h, compiled = compiled, skinId = id))
                assertTrue("$id ${w.toInt()} 首页为空", home != null)
                val page = compiled.runtime.render(CATEGORY_PAGE, data = RfwFixtures.data(state, w, h, categoryOpen = true, compiled = compiled, skinId = id))
                assertTrue("$id ${w.toInt()} 二级页为空", page != null)
                val bg = home!!.args["color"] as? Long
                assertTrue("$id 根节点没拿到底色", bg != null)
                backgrounds += bg!!
            }
        }
        assertTrue("各风格底色应当不同", backgrounds.size >= table.order.size - 1)
        listOf(400.0 to 890.0, 1280.0 to 800.0).forEach { (w, h) ->
            val menu = RfwStateStore()
            val data = RfwFixtures.data(state, w, h, compiled = compiled)
            val open = findEvents(compiled.runtime.render(data = data, states = menu)!!)
                .first { it.name == RfwRuntime.SET_STATE && it.arguments["value"] == true }
            menu.handle(open) {}
            val opened = compiled.runtime.render(data = data, states = menu)!!
            val ids = findEvents(opened).filter { it.name == "selectSkin" }.map { it.arguments["id"] }.toSet()
            val available = RfwSkins.resolve(table, null, landscape = w > h).list.map { it["id"] }.toSet()
            assertEquals("切换器应当列出当前方向的全部风格", available, ids)
        }
    }

    /** 通透仅用于横屏；旋转时的临时回落不改变用户选择，横屏可以恢复它。 */
    @Test
    fun embyTransparentSkinIsLandscapeOnly() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val table = RfwSkins.of(compiled.runtime)!!
        val wide = RfwSkins.resolve(table, "transparent", landscape = true)
        assertEquals("transparent", wide.id)
        assertEquals("通透", wide.skin["name"])
        assertEquals("transparent", wide.skin["layout"])
        assertEquals(true, wide.skin["dark"])
        assertTrue("横屏切换器应当包含通透", wide.list.any { it["id"] == "transparent" })

        val portrait = RfwSkins.resolve(table, "transparent", landscape = false)
        assertEquals("竖屏应当临时回落奶油", "cream", portrait.id)
        assertTrue("竖屏切换器不应出现通透", portrait.list.none { it["id"] == "transparent" })
        assertEquals("其他风格不受方向限制", wide.list.size - 1, portrait.list.size)
        assertEquals("旋回横屏应当能恢复已保存的通透", "transparent", RfwSkins.resolve(table, "transparent", landscape = true).id)
        assertEquals("未指定方向时供主题校验遍历全部风格", table.order.toSet(), RfwSkins.resolve(table, null).list.map { it["id"] }.toSet())

        val home = RfwFixtures.data(RfwFixtures.state(), 400.0, 890.0, compiled = compiled, skinId = "transparent")["home"] as Map<*, *>
        assertEquals("Fixtures 必须与生产环境一样按视口过滤风格", "cream", home["skinId"])
    }

    /** 背景页与文案页一一对应，由共享轮播同步切换；背景用站源海报。 */
    @Test
    fun embyTransparentUsesSynchronizedBackdropPages() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val state = RfwFixtures.state()
        val backdropUrls = state.recommend.map { it.pic }.toSet()
        listOf(0, 2).forEach { activeIndex ->
            val data = RfwFixtures.data(
                state, 1280.0, 800.0, compiled = compiled, skinId = "transparent",
                immersive = RfwImmersive(index = activeIndex),
            )
            val root = compiled.runtime.render(data = data)!!
            val nodes = findElements(root)
            val scene = nodes.single { it.type == "PeekCarouselScene" }
            val backgrounds = scene.children("backgrounds")
            assertEquals("每个推荐项应当有一个同步背景页", state.recommend.size, backgrounds.size)
            val images = backgrounds.map { background ->
                findElements(background).single { it.type == "T4Image" && it.string("url") in backdropUrls }
            }
            assertEquals("背景页顺序必须与推荐轮播一致，不能依赖停稳后的 active 数据",
                state.recommend.map { it.pic }, images.map { it.string("url") })
            assertTrue("大背景应当保持清晰", images.all { it.double("blur") == null || it.double("blur") == 0.0 })
            assertTrue("背景页保留主题的 trailerPreview 参数（宿主只画海报）", images.all { it.bool("trailerPreview") == true })
            val carousel = nodes.first { it.type == "PeekCarousel" }
            assertTrue("轮播文案不应再重复绘制大背景", findElements(carousel).none {
                it.type == "T4Image" && it.string("url") in backdropUrls
            })
            assertEquals("每页保留主题的 PeekTrailerSlide 节点（宿主只渲染子内容）", state.recommend.size, carousel.children().count { it.type == "PeekTrailerSlide" })

            val feed = nodes.first { it.type == "ListView" && it.string("scrollDirection") != "horizontal" }
            val intro = feed.children().first()
            assertEquals("大背景与首排应当处于同一个滚动场景", "PeekCarouselScene", intro.type)
            val content = scene.child()!!
            assertTrue("场景内容应当包含主视觉和首分区", "剧集" in collectStrings(content) && findElements(content).any { it.type == "PeekCarousel" })
            assertTrue("后续分区应当全部使用纯色底", feed.children().drop(1).none { node ->
                collectStrings(node).any { it in backdropUrls }
            })
        }
    }

    /** 不同横屏宽高下，大背景均在首排竖海报的一半位置结束。 */
    @Test
    fun embyTransparentBackdropEndsAtHalfOfFirstPoster() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val state = RfwFixtures.state()
        listOf(560.0 to 320.0, 640.0 to 360.0, 890.0 to 400.0, 1280.0 to 800.0, 1920.0 to 1080.0).forEach { (w, h) ->
            val data = RfwFixtures.data(state, w, h, compiled = compiled, skinId = "transparent")
            val home = data["home"] as Map<*, *>
            val metrics = home["metrics"] as Map<*, *>
            val hero = metrics["transparentHero"] as Double
            val header = metrics["transparentSectionHeader"] as Double
            val poster = metrics["rowCardHeight"] as Double
            val backdrop = metrics["transparentBackdrop"] as Double
            val ordinaryHero = metrics[if (RfwHomeData.gridColumnsFor(w) == 3) "posterHero" else "backdropHero"] as Double
            assertEquals("通透的首分类应当与流光、暮色使用相同主视觉高度", ordinaryHero, hero, 0.001)
            assertEquals("首分区标题采用固定高度以对齐背景边界", 56.0, header, 0.001)
            assertEquals("背景应当延伸到首排海报半高", hero + header + poster * 0.5, backdrop, 0.001)
            val root = compiled.runtime.render(data = data)!!
            val scene = findElements(root).single { it.type == "PeekCarouselScene" }
            assertEquals("背景场景必须使用计算后的半高边界", backdrop, scene.double("backgroundHeight")!!, 0.001)
            assertTrue("实际首分区标题应当采用同一高度", findElements(root).any {
                it.double("height") == header && "剧集" in collectStrings(it)
            })
        }
    }

    /** 没有推荐和分类也保留可用的首页；背景用站源海报。 */
    @Test
    fun embyTransparentSurvivesMissingSections() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val state = RfwFixtures.state()
        val root = compiled.runtime.render(data = RfwFixtures.data(state, 1280.0, 800.0, compiled = compiled, skinId = "transparent"))!!
        val scene = findElements(root).single { it.type == "PeekCarouselScene" }
        val background = scene.children("backgrounds").first()
        val images = findElements(background).filter { it.type == "T4Image" }
        assertEquals("每页只用一张站源海报背景", listOf(state.recommend.first().pic), images.map { it.string("url") })

        val withoutRecommend = state.copy(recommend = emptyList())
        val noHero = compiled.runtime.render(data = RfwFixtures.data(withoutRecommend, 1280.0, 800.0, compiled = compiled, skinId = "transparent"))!!
        assertTrue("无推荐时不应绘制空的大背景", findElements(noHero).filter { it.type == "PeekCarouselScene" }.all {
            it.children("backgrounds").isEmpty()
        })
        assertTrue("无推荐仍应当保留分区", "剧集" in collectStrings(noHero))

        val withoutSections = state.copy(classes = emptyList(), sections = emptyMap())
        val recommendOnly = compiled.runtime.render(data = RfwFixtures.data(withoutSections, 1280.0, 800.0, compiled = compiled, skinId = "transparent"))!!
        assertTrue("无分区时保留精选推荐", "精选推荐" in collectStrings(recommendOnly))
        assertTrue("无分区时仍使用大背景", state.recommend.first().pic in collectStrings(recommendOnly))
        assertTrue("无推荐也无分区时仍可渲染", compiled.runtime.render(data = RfwFixtures.data(withoutSections.copy(recommend = emptyList()), 1280.0, 800.0, compiled = compiled, skinId = "transparent")) != null)
    }

    /** 流光：底色跟着主视觉取色变，而且始终是浅色 */
    @Test
    fun embyDynamicSkinFollowsPoster() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val table = RfwSkins.of(compiled.runtime)!!
        val red = RfwSkins.resolve(table, "glow", listOf(0xFFB0302AL, 0xFF401010L, 0xFF100606L, 0xFFF0A0A0L)).skin
        val blue = RfwSkins.resolve(table, "glow", listOf(0xFF2A50B0L, 0xFF101840L, 0xFF060810L, 0xFFA0B8F0L)).skin
        val redBg = red["bg"] as Long
        val blueBg = blue["bg"] as Long
        assertTrue("不同海报应当得到不同底色", redBg != blueBg)
        assertTrue("流光底色应当是浅色", RfwSkins.luminance(redBg) > 0.6 && RfwSkins.luminance(blueBg) > 0.6)
        assertTrue("偏红海报的底色应当偏红", ((redBg shr 16) and 0xFF) > (redBg and 0xFF))
        assertTrue("偏蓝海报的底色应当偏蓝", (blueBg and 0xFF) > ((blueBg shr 16) and 0xFF))
        val ink = red["ink"] as Long
        assertTrue("正文和底色对比度要够", (RfwSkins.luminance(redBg) + 0.05) / (RfwSkins.luminance(ink) + 0.05) > 7.0)
    }

    /** 所有内置主题都有接口入口（长按由壳子自动补成强制刷新） */
    @Test
    fun everyThemeHasApiEntry() {
        val missing = RfwFixtures.themes().filterValues { src ->
            !src.contains("\"showApiConfigPicker\"") && !src.contains("\"showNativeAppBar\"") && !src.contains("\"refreshApi\"")
        }.keys
        assertTrue("这些主题没有接口入口：$missing", missing.isEmpty())
    }

    /** 二级页在顶部下拉刷新当前分类 */
    @Test
    fun embyCategoryPullToRefresh() {
        val compiled = RfwCompiledTheme.compile(RfwTheme(emby, emby, true, RfwFixtures.theme(emby)))!!
        val page = compiled.runtime.render(CATEGORY_PAGE, data = RfwFixtures.data(RfwFixtures.state(), categoryOpen = true, compiled = compiled))!!
        val grid = findElements(page).first { it.type == "PeekStickyGrid" }
        assertEquals("refresh", grid.event("onRefresh")?.name)
        assertEquals(false, grid.bool("refreshing"))
    }

    /** 开发文档里的完整示例主题必须能直接用：解析、语法检查无错误、横竖屏都能渲染 */
    @Test
    fun docExamplesRender() {
        val doc = listOf(java.io.File("../docs/首页DIY主题开发文档.md"), java.io.File("docs/首页DIY主题开发文档.md"))
            .first { it.isFile }.readText()
        val blocks = Regex("```rfwtxt\\r?\\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(doc)
            .map { it.groupValues[1] }
            .filter { it.startsWith("// ") && it.contains("widget root") }
            .toList()
        assertTrue("文档里应当至少有 2 个完整示例", blocks.size >= 2)
        blocks.forEachIndexed { n, source ->
            val label = "文档示例 ${n + 1}（${source.lineSequence().first().take(24)}）"
            val report = RfwLint.check(source)
            assertTrue("$label 语法检查没过：" + report.issues.filter { it.level == RfwLint.Level.Error }.joinToString { "第${it.line}行 ${it.message}" }, report.ok)
            val compiled = RfwCompiledTheme.compile(RfwTheme("doc$n", "doc$n", false, source))
            assertTrue("$label 解析失败", compiled != null)
            val state = RfwFixtures.state()
            listOf(400.0 to 890.0, 1280.0 to 800.0).forEach { (w, h) ->
                assertTrue("$label ${w.toInt()} 首页为空", compiled!!.runtime.render(data = RfwFixtures.data(state, w, h, compiled = compiled)) != null)
                if (compiled.runtime.has(CATEGORY_PAGE)) {
                    assertTrue("$label ${w.toInt()} 二级页为空", compiled.runtime.render(CATEGORY_PAGE, data = RfwFixtures.data(state, w, h, categoryOpen = true, compiled = compiled)) != null)
                }
            }
            val warnings = report.issues.filter { it.level == RfwLint.Level.Warning }
            assertTrue("$label 有语法警告：" + warnings.joinToString { "第${it.line}行 ${it.message}" }, warnings.isEmpty())
        }
    }

    private fun findElements(root: RfwElement): List<RfwElement> {
        val out = ArrayList<RfwElement>()
        fun walk(node: RfwElement) {
            out += node
            node.args.values.forEach { value ->
                when (value) {
                    is RfwElement -> walk(value)
                    is List<*> -> value.filterIsInstance<RfwElement>().forEach(::walk)
                }
            }
        }
        walk(root)
        return out
    }

    private fun findEvents(root: RfwElement): List<RfwEvent> =
        findElements(root).flatMap { it.args.values.filterIsInstance<RfwEvent>() }

    private fun collectStrings(element: RfwElement): Set<String> {
        val out = sortedSetOf<String>()
        fun walk(node: RfwElement) {
            node.args.values.forEach { value ->
                when (value) {
                    is String -> out += value
                    is RfwElement -> walk(value)
                    is List<*> -> value.forEach { item ->
                        when (item) {
                            is String -> out += item
                            is RfwElement -> walk(item)
                        }
                    }
                }
            }
        }
        walk(element)
        return out
    }

    private fun collectTypes(element: RfwElement): Set<String> {        val out = sortedSetOf<String>()
        fun walk(node: RfwElement) {
            out += node.type
            node.args.values.forEach { value ->
                when (value) {
                    is RfwElement -> walk(value)
                    is List<*> -> value.filterIsInstance<RfwElement>().forEach(::walk)
                }
            }
        }
        walk(element)
        return out
    }

    private fun countNodes(element: RfwElement): Int {
        var count = 1
        element.args.values.forEach { value ->
            when (value) {
                is RfwElement -> count += countNodes(value)
                is List<*> -> value.filterIsInstance<RfwElement>().forEach { count += countNodes(it) }
            }
        }
        return count
    }
}
