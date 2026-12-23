package com.github.tvbox.osc.mobile.ui.home.rfw

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RfwParserTest {

    @Test
    fun parsesMinimalLibrary() {
        val library = RfwParser(
            """
            import core.widgets;
            import peek.home;

            widget root = Text(text: "hi");
            """.trimIndent(),
        ).parseLibrary()

        assertEquals(2, library.imports.size)
        assertEquals("core.widgets", library.imports[0].library.id)
        assertEquals("peek.home", library.imports[1].library.id)
        assertNotNull(library.root)
        val root = library.root!!.root as RfwConstructorCall
        assertEquals("Text", root.name)
        assertEquals("hi", root.arguments["text"])
    }

    @Test
    fun parsesNestedCallAndLiterals() {
        val library = RfwParser(
            """
            widget root = Container(
              padding: [12.0, 8.0],
              decoration: { type: "box", color: 0xFF2196F3, radius: 1.5 },
              child: Column(children: [
                Text(text: "a", maxLines: 2, softWrap: true),
                SizedBoxShrink(),
              ]),
            );
            """.trimIndent(),
        ).parseLibrary()

        val root = library.root!!.root as RfwConstructorCall
        assertEquals("Container", root.name)
        assertEquals(listOf(12.0, 8.0), root.arguments["padding"])

        val decoration = root.arguments["decoration"] as Map<*, *>
        assertEquals("box", decoration["type"])
        assertEquals(0xFF2196F3L, decoration["color"])
        assertEquals(1.5, decoration["radius"])

        val column = root.arguments["child"] as RfwConstructorCall
        val children = column.arguments["children"] as List<*>
        assertEquals(2, children.size)
        assertEquals("Text", (children[0] as RfwConstructorCall).name)
        assertEquals("SizedBoxShrink", (children[1] as RfwConstructorCall).name)
    }

    @Test
    fun parsesSwitchAndLoopAndReferences() {
        val library = RfwParser(
            """
            widget Item = switch data.home.hasRecommend {
              true: Text(text: args.item.name),
              default: SizedBoxShrink(),
            };

            widget root = Column(children: [
              ...for item in data.home.items:
                Item(item: item),
            ]);
            """.trimIndent(),
        ).parseLibrary()

        val item = library.widgets["Item"]!!.root as RfwSwitch
        assertTrue(item.value is RfwDataReference)
        assertEquals(listOf("home", "hasRecommend"), (item.value as RfwDataReference).parts)
        assertEquals(2, item.cases.size)
        assertTrue(item.cases.containsKey(true))
        assertTrue(item.cases.containsKey(null))

        val root = library.root!!.root as RfwConstructorCall
        val loop = (root.arguments["children"] as List<*>)[0] as RfwLoop
        assertTrue(loop.collection is RfwDataReference)
        val call = loop.template as RfwConstructorCall
        assertEquals("Item", call.name)
        val arg = call.arguments["item"] as RfwLoopReference
        assertEquals(0, arg.depth)
        assertTrue(arg.parts.isEmpty())
    }

    @Test
    fun parsesEventAndTextConcat() {
        val library = RfwParser(
            """
            widget root = GestureDetector(
              onTap: event "selectType" { typeId: args.item.typeId },
              child: Text(text: [args.item.year, " / ", args.item.typeName]),
            );
            """.trimIndent(),
        ).parseLibrary()

        val root = library.root!!.root as RfwConstructorCall
        val handler = root.arguments["onTap"] as RfwEventHandler
        assertEquals("selectType", handler.name)
        val typeId = handler.arguments["typeId"] as RfwArgsReference
        assertEquals(listOf("item", "typeId"), typeId.parts)

        val text = root.arguments["child"] as RfwConstructorCall
        val parts = text.arguments["text"] as List<*>
        assertEquals(3, parts.size)
        assertEquals(" / ", parts[1])
    }

    @Test
    fun parsesRealSkyBlueTheme() {
        val source = javaClass.classLoader!!
            .getResourceAsStream("theme-sky-blue.rfwtxt")!!
            .bufferedReader()
            .use { it.readText() }

        val library = RfwParser(source).parseLibrary()

        println("imports = " + library.imports.map { it.library.id })
        println("widgets = " + library.widgets.keys.sorted())

        assertEquals(listOf("core.widgets", "peek.home"), library.imports.map { it.library.id })
        assertNotNull("主题必须有 root", library.root)
        assertTrue(library.widgets.size >= 20)
        listOf("HeroPoster", "CategoryChip", "ToolButton", "PosterCard", "EmptyState", "root")
            .forEach { assertTrue("缺少组件 $it", library.widgets.containsKey(it)) }
    }
}
