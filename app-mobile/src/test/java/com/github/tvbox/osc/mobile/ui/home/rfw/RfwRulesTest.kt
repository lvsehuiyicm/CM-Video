package com.github.tvbox.osc.mobile.ui.home.rfw

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RfwRulesTest {

    private val ctx = RfwContext(apiUrl = "http://a/api.json", siteKey = "bili", categoryName = "国产动漫", landscape = false, tablet = false, dark = false, minuteOfDay = 23 * 60, weekday = 6)

    @Test
    fun scopeModes() {
        assertTrue(RfwThemeRule("t").matches(ctx))
        assertTrue(RfwThemeRule("t", sites = RfwMatch(RfwMatchMode.Only, setOf("bili"))).matches(ctx))
        assertFalse(RfwThemeRule("t", sites = RfwMatch(RfwMatchMode.Only, setOf("other"))).matches(ctx))
        assertFalse(RfwThemeRule("t", sites = RfwMatch(RfwMatchMode.Except, setOf("bili"))).matches(ctx))
        assertTrue(RfwThemeRule("t", apis = RfwMatch(RfwMatchMode.Except, setOf("http://b"))).matches(ctx))
        assertFalse(RfwThemeRule("t", apis = RfwMatch(RfwMatchMode.Only, emptySet())).matches(ctx))
        assertTrue(RfwThemeRule("t", categories = RfwMatch(RfwMatchMode.Only, setOf("动漫"))).matches(ctx))
        assertFalse(RfwThemeRule("t", enabled = false).matches(ctx))
    }

    @Test
    fun environmentAndTime() {
        assertFalse(RfwThemeRule("t", orientation = RfwOrientation.Landscape).matches(ctx))
        assertFalse(RfwThemeRule("t", device = RfwDevice.Tablet).matches(ctx))
        assertFalse(RfwThemeRule("t", appearance = RfwAppearance.Dark).matches(ctx))
        assertFalse(RfwThemeRule("t", level = RfwLevel.Folder).matches(ctx))
        // 跨零点
        assertTrue(RfwThemeRule("t", timeStart = 22 * 60, timeEnd = 6 * 60).matches(ctx))
        assertFalse(RfwThemeRule("t", timeStart = 7 * 60, timeEnd = 19 * 60).matches(ctx))
        assertTrue(RfwThemeRule("t", weekdays = setOf(6, 7)).matches(ctx))
        assertFalse(RfwThemeRule("t", weekdays = setOf(1, 2, 3, 4, 5)).matches(ctx))
        val misses = RfwThemeRule("t", weekdays = setOf(1), orientation = RfwOrientation.Landscape).misses(ctx)
        assertEquals(2, misses.size)
    }

    @Test
    fun jsonRoundTrip() {
        val rule = RfwThemeRule(
            "x", enabled = false,
            apis = RfwMatch(RfwMatchMode.Only, setOf("a", "b")),
            sites = RfwMatch(RfwMatchMode.Except, setOf("c")),
            categories = RfwMatch(RfwMatchMode.Only, setOf("电影")),
            level = RfwLevel.Root, orientation = RfwOrientation.Portrait, device = RfwDevice.Phone, appearance = RfwAppearance.Dark,
            timeStart = 60, timeEnd = 120, weekdays = setOf(1, 7), lockedStyle = "list", barIcons = RfwBarIcons.Light, note = "备注",
        )
        assertEquals(rule, RfwThemeRule.fromJson(rule.toJson()))
        assertNotNull(RfwThemeRule.fromJson(RfwThemeRule("y").toJson()))
    }

    @Test
    fun specificityOrdersRules() {
        assertTrue(RfwThemeRule("a").isUnconditional)
        assertTrue(RfwThemeRule("b", sites = RfwMatch(RfwMatchMode.Only, setOf("s"))).specificity > RfwThemeRule("c", sites = RfwMatch(RfwMatchMode.Except, setOf("s"))).specificity)
    }

    @Test
    fun orphanRulesFollowThemeFiles() {
        val ids = setOf("百变Emby-多风格分区", "u1")
        // 主题还在：留着
        assertFalse(RfwThemeStore.isOrphanRule(RfwThemeRule("u1"), ids))
        // 主题没了：清掉
        assertTrue(RfwThemeStore.isOrphanRule(RfwThemeRule("u9"), ids))
        // 外置目录读不到时，外置主题的规则先留着
        assertFalse(RfwThemeStore.isOrphanRule(RfwThemeRule("ext_某个主题"), ids, externalReadable = false))
        assertTrue(RfwThemeStore.isOrphanRule(RfwThemeRule("ext_某个主题"), ids, externalReadable = true))
    }
}

class RfwLintTest {

    @Test
    fun builtinThemesHaveNoErrors() {
        RfwFixtures.themes().forEach { (name, source) ->
            val report = RfwLint.check(source)
            assertTrue("$name: ${report.errors}", report.ok)
            println("$name: ${report.summary} · ${report.warnings.take(3).map { "L${it.line} ${it.message}" }}")
        }
    }

    @Test
    fun reportsParseErrorWithLocation() {
        val report = RfwLint.check("import core.widgets;\nwidget root = Container(\n  child: Text(text: \"a\"\n);")
        assertFalse(report.parsed)
        assertTrue(report.errors.first().line >= 3)
    }

    @Test
    fun reportsSemanticProblems() {
        val src = """
            import core.widgets;
            widget root = Container(
              width: 38,
              colr: 0xFF000000,
              child: Txt(text: data.home.itemz),
            );
            widget Unused = SizedBoxShrink();
            widget Tap = GestureDetector(onTap: event "openItm" {}, child: SizedBoxShrink());
        """.trimIndent()
        val report = RfwLint.check(src, scenarios = false)
        val messages = report.issues.map { it.message }
        assertTrue(messages.toString(), messages.any { it.contains("写成了整数 38") })
        assertTrue(messages.toString(), messages.any { it.contains("没有参数 colr") })
        assertTrue(messages.toString(), messages.any { it.contains("未知组件 Txt") })
        assertTrue(messages.toString(), report.issues.any { it.message.contains("未知组件 Txt") && it.hint?.contains("Text") == true })
        assertTrue(messages.toString(), messages.any { it.contains("itemz") })
        assertTrue(messages.toString(), messages.any { it.contains("Unused") })
        assertTrue(messages.toString(), messages.any { it.contains("openItm") })
        assertEquals(5, report.issues.first { it.message.contains("Txt") }.line)
    }

    @Test
    fun templateIsClean() {
        val report = RfwLint.check(com.github.tvbox.osc.mobile.ui.home.diy.DiyActions.TEMPLATE)
        assertTrue(report.issues.toString(), report.ok && report.warnings.isEmpty())
    }

    @Test
    fun paletteFromSource() {
        val p = RfwThemePalette.of(RfwFixtures.theme("午夜榜单"))
        assertEquals(0xFF080712L, p.background)
        assertTrue(p.dark)
    }
}
