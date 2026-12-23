package com.github.tvbox.osc.mobile.ui.home.rfw

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RfwRuntimeTest {

    @Test
    fun evaluatesSwitchLoopAndReferences() {
        val library = RfwParser(
            """
            widget Item = Text(text: [args.title, " #", args.index]);

            widget root = switch data.mode {
              "list": Column(children: [
                ...for item in data.items:
                  Item(title: item, index: item),
              ]),
              default: SizedBoxShrink(),
            };
            """.trimIndent(),
        ).parseLibrary()

        val runtime = RfwRuntime(listOf(library), RfwCatalog.ALL)
        // 走默认分支
        val shrink = runtime.render(data = mapOf("mode" to "grid", "items" to listOf("a")))!!
        assertEquals("SizedBoxShrink", shrink.type)

        // 走 list 分支，循环展开两条
        val column = runtime.render(data = mapOf("mode" to "list", "items" to listOf("甲", "乙")))!!
        assertEquals("Column", column.type)
        val children = column.children()
        assertEquals(2, children.size)
        assertEquals("Text", children[0].type)
        assertTrue((children[0].args["text"] as List<*>).isEmpty().not())
    }

    @Test
    fun switchMatchesNumbersAcrossTypes() {
        val library = RfwParser(
            """
            widget root = switch data.columns {
              3: Text(text: "三列"),
              default: Text(text: "其它"),
            };
            """.trimIndent(),
        ).parseLibrary()

        val runtime = RfwRuntime(listOf(library), RfwCatalog.ALL)
        // data 里是 Int，主题里写的是 Long 字面量，必须能匹配上
        assertEquals("Text", runtime.render(data = mapOf("columns" to 3))!!.type)
    }

    @Test
    fun rendersRealThemeRoot() {
        val source = javaClass.classLoader!!
            .getResourceAsStream("theme-sky-blue.rfwtxt")!!
            .bufferedReader()
            .use { it.readText() }

        val library = RfwParser(source).parseLibrary()
        val runtime = RfwRuntime(listOf(library), RfwCatalog.ALL)
        val root = runtime.render(data = RfwFixtures.data(RfwFixtures.state()))

        assertNotNull("root 应当求值出元素", root)

        // 主题的 root 是 Container(渐变背景) → AnimationDefaults → PeekStickyGrid
        assertEquals("Container", root!!.type)
        val animation = root.child("child")
        assertEquals("AnimationDefaults", animation!!.type)
        val grid = animation.child("child")
        assertEquals("PeekStickyGrid", grid!!.type)

        val children = grid.children()
        println("grid.crossAxisCount = ${grid.int("crossAxisCount")}")
        println("grid.childAspectRatio = ${grid.double("childAspectRatio")}")
        println("children.size = ${children.size}, first = ${children.firstOrNull()}")

        assertEquals(3, grid.int("crossAxisCount"))
        assertEquals(0.63, grid.double("childAspectRatio")!!, 0.001)
        assertEquals(12, children.size)

        // 主题内的 PosterCard 会一路展开到宿主组件 GestureDetector
        val firstCard = children.first()
        assertEquals("GestureDetector", firstCard.type)
        val tap = firstCard.event("onTap")
        assertNotNull("卡片要带点击事件", tap)
        assertEquals("openItem", tap!!.name)
        assertEquals(0L, tap.arguments["index"])
        val longPress = firstCard.event("onLongPress")
        assertEquals("longPressItem", longPress!!.name)

        // 卡片内部确实走到了海报组件
        assertNotNull("卡片里应当有 T4Image", findFirst(firstCard, "T4Image"))
        assertNotNull("卡片里应当有圆角裁剪", findFirst(firstCard, "ClipRRect"))

        val hero = grid.child("hero")
        assertNotNull("推荐位应当存在", hero)
        assertEquals("PeekCarousel", hero!!.type)
        assertTrue(hero.children().size >= 5)

        val pinned = grid.child("pinnedHeader")
        assertNotNull("吸顶分类头应当存在", pinned)
        val pinnedTexts = collectTexts(pinned!!)
        println("pinnedHeader texts = $pinnedTexts")
        assertTrue("分类头里应当出现分类名：$pinnedTexts", pinnedTexts.contains("精选"))

        val section = grid.child("sectionHeader")
        assertNotNull("站源栏应当存在", section)
        val sectionTexts = collectTexts(section!!)
        println("sectionHeader texts = $sectionTexts")
        assertTrue("站源栏里应当显示站源名：$sectionTexts", sectionTexts.contains("测试源"))
    }

    private fun collectTexts(element: RfwElement): List<String> {
        val out = ArrayList<String>()
        if (element.type == "Text") {
            val text = RfwValues.joinText(element.args["text"])
            if (text.isNotEmpty()) out.add(text)
        }
        element.args.values.forEach { value ->
            when (value) {
                is RfwElement -> out.addAll(collectTexts(value))
                is List<*> -> value.filterIsInstance<RfwElement>().forEach { out.addAll(collectTexts(it)) }
            }
        }
        return out
    }

    private fun findFirst(element: RfwElement, type: String): RfwElement? {
        if (element.type == type) return element
        element.args.values.forEach { value ->
            val found = when (value) {
                is RfwElement -> findFirst(value, type)
                is List<*> -> value.filterIsInstance<RfwElement>()
                    .firstNotNullOfOrNull { findFirst(it, type) }
                else -> null
            }
            if (found != null) return found
        }
        return null
    }
}
