package com.github.tvbox.osc.mobile.ui.navigation

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.ui.navigation.NavIconHistory
import com.github.tvbox.osc.mobile.ui.navigation.NavigationIconImages
import com.github.tvbox.osc.mobile.ui.settings.NavigationSettingScreen
import com.github.tvbox.osc.mobile.ui.theme.KoreplayTheme
import com.github.tvbox.osc.mobile.ui.theme.MotionSpeed
import com.github.tvbox.osc.mobile.ui.theme.NavGlass
import com.github.tvbox.osc.mobile.ui.theme.NavColorMode
import com.github.tvbox.osc.mobile.ui.theme.NavColors
import com.github.tvbox.osc.mobile.ui.theme.NavItemOverride
import com.github.tvbox.osc.mobile.ui.theme.NavLabels
import com.github.tvbox.osc.mobile.ui.theme.NavLayout
import com.github.tvbox.osc.mobile.ui.theme.NavMaterial
import com.github.tvbox.osc.mobile.ui.theme.NavMotion
import com.github.tvbox.osc.mobile.ui.theme.NavigationConfig
import com.github.tvbox.osc.mobile.ui.theme.NavigationPreset
import com.github.tvbox.osc.mobile.ui.theme.ThemeCodec
import com.github.tvbox.osc.mobile.ui.theme.ThemeConfig
import com.github.tvbox.osc.mobile.ui.theme.ThemeMode
import com.github.tvbox.osc.mobile.ui.theme.ThemeState
import com.orhanobut.hawk.Hawk
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Exercises the same navigation renderer used by the root shell and appearance preview. */
class NavigationAppearanceTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var originalTheme: ThemeConfig
    private var contentVisible by mutableStateOf(true)
    private var selected by mutableStateOf("home")
    private var config by mutableStateOf(NavigationConfig(enabled = true, material = NavMaterial.SOLID, motion = NavMotion.OFF))
    private var editorOpened = false
    private var renderDensity = 1f
    private var barWidthDp by mutableStateOf(340)

    @Before fun rememberTheme() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            originalTheme = ThemeState.config.value
            ThemeState.update { ThemeConfig(mode = ThemeMode.LIGHT, motion = MotionSpeed.OFF, haptics = false) }
        }
    }

    @After fun restoreTheme() {
        // Dispose the editor first, so its onDispose persistence cannot overwrite the restored theme.
        compose.runOnIdle { contentVisible = false }
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { ThemeState.update { originalTheme } }
    }

    @Test fun crowdedNavigationKeepsOverflowSettingsAndEditorReachable() {
        config = config.copy(maxVisibleItems = 3, overflow = setOf("settings"))
        showBar(manyItems(), widthDp = 280)
        compose.onNodeWithContentDescription("首页").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithContentDescription("更多").assertIsDisplayed().performClick()
        compose.onNodeWithText("设置").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("settings", selected) }
        compose.onNodeWithContentDescription("更多").assertIsSelected().performClick()
        compose.onNodeWithText("未安装扩展").performScrollTo().assertIsNotEnabled()
        // 菜单里不再放"自定义导航栏"的快捷入口
        compose.onNodeWithText("自定义导航栏").assertDoesNotExist()
        compose.onNodeWithText("设置").performScrollTo().performClick()
        compose.waitForIdle()
        // 编辑入口仍可用：长按任意 tab
        compose.onNodeWithContentDescription("首页").performTouchInput { longClick() }
        compose.runOnIdle { assertTrue(editorOpened) }
        saveScreenshot("navigation-overflow.png")
    }

    @Test fun selectedOnlyAndHiddenLabelsKeepNamedSelectedTabsAccessible() {
        config = config.copy(labels = NavLabels.SELECTED, maxVisibleItems = 4)
        showBar(basicItems())
        compose.onNodeWithText("首页").assertIsDisplayed()
        compose.onNodeWithText("频道").assertDoesNotExist()
        compose.onNodeWithContentDescription("频道").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("频道").assertIsSelected()
        compose.onNodeWithText("频道").assertIsDisplayed()
        compose.onNodeWithText("首页").assertDoesNotExist()

        compose.runOnIdle { config = config.copy(labels = NavLabels.NEVER) }
        compose.onNodeWithText("频道").assertDoesNotExist()
        compose.onNodeWithContentDescription("首页").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("首页").assertIsSelected()
        compose.runOnIdle { assertEquals("home", selected) }
        saveScreenshot("navigation-icons-only.png")
    }

    @Test fun largeFontsGrowTheRealBarAndKeepTapTargetsUsable() {
        config = config.copy(heightDp = 48, iconSizeDp = 36, labelSizeSp = 18,
            labelGapDp = 12, labels = NavLabels.ALWAYS, sideMarginDp = 0, maxVisibleItems = 3)
        showBar(basicItems(), widthDp = 340, fontScale = 2f)
        val bar = compose.onNodeWithTag("navigationTestBar").fetchSemanticsNode().boundsInRoot
        val home = compose.onNodeWithContentDescription("首页").fetchSemanticsNode().boundsInRoot
        assertTrue("Large labels must grow the configured 48 dp bar", bar.height / renderDensity >= 100f)
        assertTrue("Tab hit height remains at least 48 dp", home.height / renderDensity >= 48f)
        assertTrue("Tab hit width remains at least 48 dp", home.width / renderDensity >= 48f)
        compose.onNodeWithText("首页").assertIsDisplayed()
        compose.onNodeWithContentDescription("频道").performClick().assertIsSelected()
        saveScreenshot("navigation-large-font.png")
    }

    @Test fun allSevenPresetCardsApplyAndPersistTheirOwnLayouts() {
        showSettings(NavigationConfig())
        val expected = listOf(
            Triple(NavigationPreset.CLASSIC, NavLayout.FLOATING, NavMaterial.FROSTED),
            Triple(NavigationPreset.LIQUID, NavLayout.CAPSULE, NavMaterial.LIQUID),
            Triple(NavigationPreset.FLAT, NavLayout.DOCKED, NavMaterial.SOLID),
            Triple(NavigationPreset.COMPACT, NavLayout.CAPSULE, NavMaterial.FROSTED),
            Triple(NavigationPreset.EXPAND, NavLayout.CAPSULE, NavMaterial.LIQUID),
            Triple(NavigationPreset.ISLANDS, NavLayout.ISLANDS, NavMaterial.FROSTED),
            Triple(NavigationPreset.SPLIT, NavLayout.SPLIT, NavMaterial.LIQUID),
        )
        expected.forEach { (preset, layout, material) ->
            compose.onNodeWithTag("navPreset-" + preset.name).performScrollTo().performClick()
            compose.runOnIdle {
                val active = ThemeState.config.value.navigation
                assertTrue(active.enabled)
                assertEquals(layout, active.layout)
                assertEquals(material, active.material)
                assertEquals(active, persistedNavigation())
            }
        }
        compose.onNodeWithTag("navPreset-LIQUID").performScrollTo().performClick()
        compose.onNodeWithTag("navSettingsPreview").assertIsDisplayed()
        saveScreenshot("navigation-settings-liquid.png")
    }

    @Test fun glassSliderPersistsAndUndoRestoresTheOpeningConfiguration() {
        val opening = NavigationConfig(enabled = true, material = NavMaterial.LIQUID,
            glass = NavGlass(refraction = .22f, transmission = .71f))
        showSettings(opening)
        openSection("GLASS")
        compose.onNodeWithText("展开高级光影").performScrollTo().performClick()
        setRefractionSlider(.83f)
        compose.runOnIdle {
            assertEquals(.83f, ThemeState.config.value.navigation.glass.refraction, .0001f)
            assertEquals(.83f, persistedNavigation().glass.refraction, .0001f)
        }
        saveScreenshot("navigation-settings-glass.png")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithTag("navUndo").performClick()
        compose.onNodeWithText("撤销").performClick()
        compose.runOnIdle {
            assertEquals(opening, ThemeState.config.value.navigation)
            assertEquals(opening, persistedNavigation())
        }
    }

    @Test fun exactGlassPercentagePersistsDecimalsAndRejectsInvalidValuesWithoutChangingData() {
        val opening = NavigationConfig(enabled = true, material = NavMaterial.LIQUID,
            glass = NavGlass(refraction = .22f, transmission = .71f))
        showSettings(opening)
        openSection("GLASS")
        compose.onNodeWithText("展开高级光影").performScrollTo().performClick()

        enterExactRefraction("83.25")

        val committed = compose.runOnIdle {
            val active = ThemeState.config.value.navigation
            assertEquals(.8325f, active.glass.refraction, .000001f)
            assertEquals(opening.copy(glass = opening.glass.copy(refraction = active.glass.refraction)), active)
            assertEquals(active, persistedNavigation())
            active
        }
        compose.onNodeWithTag("navNumericInput").assertDoesNotExist()
        compose.onNodeWithContentDescription("精确输入折射强度").performScrollTo().performClick()
        for (invalid in listOf("100.01", "-0.01", "NaN")) {
            compose.onNodeWithTag("navNumericInput").performTextReplacement(invalid)
            compose.onNodeWithText("应用").performClick()
            compose.onNodeWithTag("navNumericInput").assertIsDisplayed()
            compose.onNodeWithText("请输入范围内的数值", substring = true).assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(committed, ThemeState.config.value.navigation)
                assertEquals(committed, persistedNavigation())
            }
        }
        compose.onNodeWithText("取消").performClick()
    }

    @Test fun darkGlassEditsStayIndependentAndSectionChangesKeepAdvancedControlsAndPreviewMode() {
        val opening = NavigationConfig(enabled = true, material = NavMaterial.LIQUID,
            glass = NavGlass(refraction = .22f, transmission = .71f), darkGlass = null)
        showSettings(opening)
        compose.onNodeWithTag("navSettingsPreview").assertIsDisplayed()
        openSection("GLASS")
        compose.onNodeWithText("展开高级光影").performScrollTo().performClick()
        compose.onNodeWithText("深色玻璃", substring = true).performScrollTo().performClick()

        enterExactRefraction("83.25")

        compose.runOnIdle {
            val active = ThemeState.config.value.navigation
            assertEquals(opening.glass, active.glass)
            assertEquals(opening.glass.copy(refraction = .8325f), active.darkGlass)
            assertEquals(active, persistedNavigation())
        }
        compose.onNodeWithText("浅色玻璃", substring = true).performScrollTo().performClick()
        assertRefractionSlider(.22f)
        enterExactRefraction("41.5")
        // 换分区再回来，展开状态和正在编辑的深浅模式都要保留
        compose.onNodeWithContentDescription("返回").performClick()
        openSection("LAYOUT")
        compose.onNodeWithContentDescription("返回").performClick()
        openSection("GLASS")
        compose.onNodeWithTag("navGlass-refraction").assertExists()
        assertRefractionSlider(.415f)
        compose.onNodeWithText("深色玻璃", substring = true).performScrollTo().performClick()
        assertRefractionSlider(.8325f)
        compose.runOnIdle {
            val expected = opening.copy(glass = opening.glass.copy(refraction = .415f),
                darkGlass = opening.glass.copy(refraction = .8325f))
            assertEquals(expected, ThemeState.config.value.navigation)
            assertEquals(expected, persistedNavigation())
        }
    }

    @Test fun svgCodeIsStoredAsAnIconAndAppliedToTheBar() {
        val svg = """<svg t="1794559358549" class="icon" viewBox="0 0 1024 1024" version="1.1"
            xmlns="http://www.w3.org/2000/svg" width="200" height="200">
            <path d="M904.5 501.3H119.4L488.5 93.8l392.5 345.6z" fill="#F86302"></path>
            <path d="M789.3 938.6H234.6V465h68.3v403.2h484.2V465h-68.2v473.6z" fill="#32C5FF"></path></svg>"""
        showSettings(NavigationConfig(enabled = true))
        openSection("ITEMS")
        compose.onNodeWithTag("navItemRow-home").performScrollTo().performClick()
        compose.onNodeWithText("链接/代码").performClick()
        compose.onNodeWithTag("navIconLinkInput").performTextReplacement(svg)
        compose.onNodeWithTag("navIconLinkSave").performClick()
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "nav_icons")
        compose.waitUntil(10_000) { dir.listFiles()?.any { it.name.endsWith(".svg") } == true }
        // SVG 里的橙红色块必须真的画出来，才算 Coil 解码成功
        compose.waitUntil(10_000) { previewShowsSvgColor() }
        // 存成图片图标后要进最近用过，长按能导出
        compose.onNodeWithText("最近用过（长按可导出）").assertIsDisplayed()
        compose.onAllNodesWithTag("navRecentIcon").onFirst().performTouchInput { longClick() }
        compose.onNodeWithText("复制图标代码").assertIsDisplayed().performClick()

        compose.onNodeWithText("保存").performClick()
        compose.waitForIdle()
        val stored = compose.runOnIdle { ThemeState.config.value.navigation.itemOverrides["home"]?.icon.orEmpty() }
        assertTrue("SVG 应该存成 img:<hash>.svg，实际是 $stored", stored.startsWith("img:") && stored.endsWith(".svg"))
        assertTrue(File(dir, stored.removePrefix("img:")).isFile)
        assertEquals(stored, persistedNavigation().itemOverrides["home"]?.icon)
        compose.onNodeWithTag("navSettingsPreview").assertIsDisplayed()
        saveScreenshot("navigation-icon-svg.png")
    }

    /** 预览块里有没有 SVG 自带的橙红色，用来确认图标真的渲染出来 */
    private fun previewShowsSvgColor(): Boolean = runCatching {
        val bitmap = compose.onNodeWithTag("navIconPreview").captureToImage().asAndroidBitmap()
        var hits = 0
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF
                if (red > 200 && green in 60..170 && blue < 90) hits++
            }
        }
        hits > 4
    }.getOrDefault(false)

    @Test fun sevenConfiguredItemsAllFitAndOnlyCrowdedScreensFallBackToMore() {
        val items = listOf(
            NavigationItem("home", "首页", Icons.Outlined.Home, Icons.Rounded.Home),
            NavigationItem("channel", "频道", Icons.Outlined.LiveTv, Icons.Rounded.LiveTv),
            NavigationItem("settings", "设置", Icons.Outlined.Settings, Icons.Rounded.Settings),
        ) + listOf("推荐", "日历", "剧场", "计算器").map { label ->
            NavigationItem("ext:" + label, label, Icons.Outlined.StarBorder, Icons.Rounded.Star)
        }
        config = NavigationConfig(enabled = true, maxVisibleItems = 7, material = NavMaterial.SOLID,
            motion = NavMotion.OFF, itemGapDp = 2, sideMarginDp = 20)
        showBar(items, widthDp = 360)
        compose.onNodeWithContentDescription("更多").assertDoesNotExist()
        items.forEach { compose.onNodeWithContentDescription(it.label).assertIsDisplayed() }
        saveScreenshot("navigation-seven-items.png")

        // 窄到每项不足 40dp 才收进“更多”
        compose.runOnIdle { barWidthDp = 260 }
        compose.onNodeWithContentDescription("更多").assertIsDisplayed()
    }

    @Test fun exportedCodeCarriesIconContentAndImportPutsTheFileBack() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><circle cx="12" cy="12" r="10" fill="#F86302"/></svg>"""
        val ref = kotlinx.coroutines.runBlocking { NavigationIconImages.saveUserInput(context, svg) }
        assertTrue("SVG 应该先落成本地图标", ref != null && ref!!.startsWith("img:"))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            ThemeState.updateNavigation {
                it.copy(enabled = true, itemOverrides = mapOf("home" to NavItemOverride("", ref!!)))
            }
        }
        NavIconHistory.record(ref!!)
        assertEquals(ref, NavIconHistory.load().firstOrNull())

        val code = ThemeState.exportNavigationCode(context)
        assertTrue("导出的方案要带上图标内容", code.contains("data:image/svg+xml;base64,"))

        // 模拟换机：本地图标文件没了，只靠分享出去的代码恢复
        NavigationIconImages.fileOf(context, ref!!)?.delete()
        assertTrue(ThemeState.importNavigationCode(context, code))
        val restored = ThemeState.config.value.navigation.itemOverrides["home"]?.icon.orEmpty()
        assertTrue("导入后应还原成 img: 引用，实际是 $restored", restored.startsWith("img:"))
        assertTrue(NavigationIconImages.fileOf(context, restored)!!.isFile)
    }

    @Test fun singleIconExportGivesCodeOthersCanPasteBack() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><circle cx="12" cy="12" r="10" fill="#F86302"/></svg>"""
        val svgRef = kotlinx.coroutines.runBlocking { NavigationIconImages.saveUserInput(context, svg) }!!
        val svgCode = NavigationIconImages.exportText(context, svgRef).orEmpty()
        assertTrue("导出的 SVG 应是源码，实际是 $svgCode", svgCode.startsWith("<svg") && svgCode.contains("#F86302"))

        // 位图导出成 data URI，粘贴回「链接/代码」仍能存成图标
        val png =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
        val pngRef = kotlinx.coroutines.runBlocking {
            NavigationIconImages.saveUserInput(context, "data:image/png;base64,$png")
        }!!
        val pngCode = NavigationIconImages.exportText(context, pngRef).orEmpty()
        assertTrue(pngCode.startsWith("data:image/png;base64,"))
        val again = kotlinx.coroutines.runBlocking { NavigationIconImages.saveUserInput(context, pngCode) }
        assertTrue("导出的代码应该能被本机重新吃进去", again != null && again!!.endsWith(".png"))

        NavIconHistory.record(pngRef)
        NavIconHistory.remove(pngRef)
        assertTrue(NavIconHistory.load().none { it == pngRef })
    }

    @Test fun customBackgroundColorActuallyReachesTheBar() {
        showSettings(NavigationConfig(enabled = true, material = NavMaterial.SOLID, motion = NavMotion.OFF))
        openSection("COLORS")
        compose.runOnIdle {
            // 配色页改底色，等于把 colorMode 切到自定义并写入那一套
            ThemeState.updateNavigation {
                it.copy(colorMode = NavColorMode.CUSTOM, lightColors = NavColors(background = 0xFFFF0000.toInt()))
            }
        }
        compose.waitForIdle()
        // 抽屉默认收起，展开后才有画布
        compose.onNodeWithTag("navSettingsPreview").performClick()
        compose.waitForIdle()
        assertTrue("纯色材质下红色底必须真的画出来", previewShowsColor(0xFFFF0000.toInt()))
    }

    /** 预览卡里有没有接近这个颜色的像素 */
    private fun previewShowsColor(argb: Int): Boolean = runCatching {
        val targetR = (argb shr 16) and 0xFF
        val targetG = (argb shr 8) and 0xFF
        val targetB = argb and 0xFF
        val bitmap = compose.onNodeWithTag("navSettingsPreview").captureToImage().asAndroidBitmap()
        var hits = 0
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                if (kotlin.math.abs(r - targetR) < 16 && kotlin.math.abs(g - targetG) < 16 && kotlin.math.abs(b - targetB) < 16) hits++
            }
        }
        hits > 40
    }.getOrDefault(false)

    @Test fun scrollPositionSurvivesGoingIntoASectionAndBack() {
        showSettings(NavigationConfig(enabled = true))
        compose.onNodeWithTag("navSettingsSection-SAVED").performScrollTo()
        compose.onNodeWithText("我的方案").assertIsDisplayed()
        openSection("ITEMS")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitForIdle()
        // 返回主页面不该滚回顶部
        compose.onNodeWithText("我的方案").assertIsDisplayed()
    }

    private fun openSection(name: String) {
        compose.onNodeWithTag("navSettingsSection-" + name).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun setRefractionSlider(value: Float) {
        compose.onNodeWithTag("navGlass-refraction").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { change -> assertTrue(change(value)) }
    }

    private fun enterExactRefraction(value: String) {
        compose.onNodeWithContentDescription("精确输入折射强度").performScrollTo().performClick()
        compose.onNodeWithTag("navNumericInput").performTextReplacement(value)
        compose.onNodeWithText("应用").performClick()
    }

    private fun assertRefractionSlider(expected: Float) {
        val progress = compose.onNodeWithTag("navGlass-refraction").performScrollTo()
            .assertIsDisplayed().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        assertEquals(expected, progress, .000001f)
    }

    private fun showBar(items: List<NavigationItem>, widthDp: Int = 340, fontScale: Float = 1f) {
        barWidthDp = widthDp
        compose.setContent {
            if (contentVisible) KoreplayTheme(ThemeState.config.value) {
                val base = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                    renderDensity = LocalDensity.current.density
                    BarBackdrop {
                        SharedNavigationBar(items = items, selectedKey = selected, config = config,
                            hazeState = it, onSelect = { key -> selected = key }, onEdit = { editorOpened = true },
                            modifier = Modifier.width(barWidthDp.dp).testTag("navigationTestBar"))
                    }
                }
            }
        }
    }

    private fun showSettings(navigation: NavigationConfig) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { ThemeState.update { it.copy(navigation = navigation) } }
        compose.setContent {
            if (contentVisible) {
                val theme by ThemeState.config.collectAsState()
                KoreplayTheme(theme) { NavigationSettingScreen(basicItems(), onBack = {}) }
            }
        }
    }

    @Composable
    private fun BarBackdrop(content: @Composable (dev.chrisbanes.haze.HazeState) -> Unit) {
        val haze = rememberHazeState()
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().hazeSource(haze)
                .background(Brush.linearGradient(listOf(Color(0xFFCEF4E7), Color(0xFFC4D9FC), Color(0xFFF5D6B8)),
                    start = Offset.Zero, end = Offset(1000f, 1800f))))
            content(haze)
        }
    }

    private fun basicItems(): List<NavigationItem> = listOf(
        NavigationItem("home", "首页", Icons.Outlined.Home, Icons.Rounded.Home),
        NavigationItem("channel", "频道", Icons.Outlined.LiveTv, Icons.Rounded.LiveTv),
        NavigationItem("settings", "设置", Icons.Outlined.Settings, Icons.Rounded.Settings),
    )

    private fun manyItems(): List<NavigationItem> = basicItems() +
        (1..5).map { NavigationItem("ext:test$it", "扩展$it", Icons.Outlined.StarBorder, Icons.Rounded.Star) } +
        NavigationItem("ext:missing", "未安装扩展", Icons.Outlined.StarBorder, available = false, unavailableReason = "需要安装插件")

    private fun persistedNavigation(): NavigationConfig = requireNotNull(
        ThemeCodec.decode(requireNotNull(Hawk.get<String>("themeConfig", null))),
    ).navigation

    private fun saveScreenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "navigation-tests").apply { mkdirs() }
        File(directory, name).outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
