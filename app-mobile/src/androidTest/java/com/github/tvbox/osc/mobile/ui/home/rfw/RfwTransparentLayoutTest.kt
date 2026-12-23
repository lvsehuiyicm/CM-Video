package com.github.tvbox.osc.mobile.ui.home.rfw

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.data.CategoryItem
import com.github.tvbox.osc.mobile.data.HomeSection
import com.github.tvbox.osc.mobile.data.HomeUiState
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.VodItem
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt
import me.jessyan.autosize.AutoSize
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Runs the shipped theme through the real Compose boxes, image mask, and lazy scrolling. */
class RfwTransparentLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val staticMode = mutableStateOf(true)
    private val mounted = mutableStateOf(true)
    private lateinit var backdropFile: File
    private lateinit var geometry: Geometry
    private var contentShown = false

    @Before fun setUp() {
        compose.activityRule.scenario.onActivity { AutoSize.cancelAdapt(it) }
        backdropFile = File(context.cacheDir, "transparent-layout-backdrop.png")
        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.CYAN)
        }
        try {
            backdropFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    @After fun tearDown() {
        if (contentShown) {
            compose.runOnIdle { mounted.value = false }
            compose.waitForIdle()
        }
        if (::backdropFile.isInitialized) backdropFile.delete()
    }

    @Test fun backdropReachesHalfOfFirstPosterAndScrollsAwayWithFirstSection() {
        val name = "百变Emby-多风格分区"
        val source = context.assets.open("home_themes/$name.rfwtxt").bufferedReader().use { it.readText() }
        val compiled = requireNotNull(RfwCompiledTheme.compile(RfwTheme(name, name, true, source)))
        val table = requireNotNull(RfwSkins.of(compiled.runtime))
        val posters = (0 until 6).map { index ->
            VodItem(
                id = "local-$index", name = "本地影片 ${index + 1}",
                pic = if (index == 0) Uri.fromFile(backdropFile).toString() else "rfwdemo:$index",
                note = "", year = 2026, type = "剧情", area = "", sourceKey = "local", tag = "",
            )
        }
        val state = HomeUiState(
            phase = LoadPhase.Ready, sourceKey = "local", sourceName = "本地演示",
            classes = listOf(CategoryItem("first", "第一分区"), CategoryItem("second", "第二分区")),
            recommend = posters, listPhase = LoadPhase.Ready, showFilters = false,
            sections = mapOf(
                "first" to HomeSection("first", posters, LoadPhase.Ready),
                "second" to HomeSection("second", posters.reversed(), LoadPhase.Ready),
            ),
        )

        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f), LocalRfwStatic provides staticMode.value) {
                MaterialTheme {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        // On a 1920 x 1080 landscape emulator this gives an exact 1280 x 800 canvas.
                        val width = minOf(maxWidth.value, 1280f)
                        val height = minOf(maxHeight.value, 800f)
                        val home = remember(width, height) {
                            RfwHomeData.build(
                                state, "transparent-layout-test", width.toDouble(), height.toDouble(),
                                RfwImmersive(), RfwSchemeColors.Baseline, false,
                                RfwSkins.resolve(table, "transparent", landscape = width > height),
                            )
                        }
                        val root = remember(home) { compiled.runtime.render(data = mapOf("home" to home)) }
                        SideEffect { geometry = Geometry(width, height, home) }
                        Box(Modifier.size(width.dp, height.dp).testTag(VIEWPORT)) {
                            if (mounted.value) RfwNode(root, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
        contentShown = true
        compose.waitForIdle()
        assertTrue("Run this test on a landscape device", geometry.width > geometry.height)
        assertTrue("The canvas must include the lower half of the first poster", geometry.height > geometry.boundary + 4f)

        try {
            compose.waitUntil(8_000) {
                val pixels = screenshot().toPixelMap()
                val pixel = pixels[(pixels.width * 0.82f).roundToInt(), (geometry.hero * 0.35f).roundToInt()]
                pixel.green > 0.6f && pixel.blue > 0.6f
            }
        } finally {
            save(screenshot(), "transparent-layout.png")
        }

        val before = screenshot().toPixelMap()
        val gapX = geometry.gapX.roundToInt()
        val upperY = (geometry.posterTop + geometry.posterHeight * 0.18f).roundToInt()
        val lowerY = (geometry.boundary + 12f).roundToInt().coerceAtMost(before.height - 2)
        val upper = before[gapX, upperY]
        assertTrue("The shared backdrop must remain visible between the upper halves of the posters",
            upper.green > geometry.background.green + 0.06f && upper.blue > geometry.background.blue + 0.06f)
        assertColor("Below the poster midpoint the gap must match the plain page background", geometry.background, before[gapX, lowerY])

        // Static previews disable scrolling as well as autoplay; enable input only for this gesture.
        compose.runOnIdle { staticMode.value = false }
        compose.onNodeWithTag(VIEWPORT).performTouchInput {
            swipe(
                start = Offset(geometry.gapX, height * 0.92f),
                end = Offset(geometry.gapX, height * 0.12f),
                durationMillis = 400,
            )
        }
        compose.runOnIdle { staticMode.value = true }
        compose.onNodeWithText("第二分区").assertIsDisplayed()
        val after = screenshot()
        save(after, "transparent-layout-scrolled.png")
        val pixels = after.toPixelMap()
        assertColor("Scrolling to later content must not leave a fixed backdrop behind",
            geometry.background, pixels[gapX, (pixels.height * 0.65f).roundToInt()])
    }

    /** A held drag must already change the background, before the settled-page host callback. */
    @Test fun backgroundChangesDuringDragBeforeThePageSettles() {
        val notifications = AtomicInteger()
        val host = RfwPeekHost(onImmersivePage = { notifications.incrementAndGet() })
        fun text(value: String) = RfwElement("Text", mapOf("text" to value))
        val carousel = RfwElement("PeekCarousel", mapOf(
            "autoPlay" to false, "showIndicators" to false, "syncImmersivePalette" to true,
            "style" to "bleed", "viewportFraction" to 1.0,
            "children" to listOf(
                RfwElement("Container", mapOf("child" to text("First page"))),
                RfwElement("Container", mapOf("child" to text("Second page"))),
            ),
        ))
        val scene = RfwElement("PeekCarouselScene", mapOf(
            "backgroundHeight" to 240.0,
            "backgrounds" to listOf(
                RfwElement("Container", mapOf("color" to 0xFFFF0000L)),
                RfwElement("Container", mapOf("color" to 0xFF0000FFL)),
            ),
            "child" to RfwElement("Column", mapOf(
                "mainAxisSize" to "min",
                "children" to listOf(
                    RfwElement("SizedBox", mapOf("height" to 120.0, "child" to carousel)),
                    RfwElement("SizedBox", mapOf("height" to 120.0)),
                ),
            )),
        ))
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f), LocalRfwStatic provides false, LocalRfwPeekHost provides host,
            ) {
                Box(Modifier.size(360.dp, 240.dp).testTag(VIEWPORT)) {
                    if (mounted.value) RfwNode(scene, Modifier.fillMaxSize())
                }
            }
        }
        contentShown = true
        compose.waitForIdle()
        val before = screenshot().toPixelMap()
        assertColor("The initial page must draw its own background", Color.Red, before[180, 200])
        val callbacksBeforeDrag = notifications.get()
        var fingerDown = false
        try {
            compose.onNodeWithTag(VIEWPORT).performTouchInput {
                down(Offset(width * 0.90f, 60f))
                moveTo(Offset(width * 0.70f, 60f), delayMillis = 100)
                moveTo(Offset(width * 0.28f, 60f), delayMillis = 200)
            }
            fingerDown = true
            val held = screenshot()
            save(held, "transparent-carousel-dragging.png")
            val pixel = held.toPixelMap()[180, 200]
            assertTrue("A held 60% drag must already reveal the next background", pixel.blue > 0.20f && pixel.red < 0.90f)
            assertEquals("The background must update before the settled-page host notification", callbacksBeforeDrag, notifications.get())
        } finally {
            if (fingerDown) compose.onNodeWithTag(VIEWPORT).performTouchInput { up() }
        }
        compose.waitUntil(5_000) {
            val pixel = screenshot().toPixelMap()[180, 200]
            pixel.blue > 0.98f && pixel.red < 0.02f
        }
        assertTrue("Settling after release must notify the host", notifications.get() > callbacksBeforeDrag)
        save(screenshot(), "transparent-carousel-settled.png")
    }

    @Test fun firstCategoryStartsAtTheSameHeightAsGlowAndDusk() {
        val name = "百变Emby-多风格分区"
        val source = context.assets.open("home_themes/$name.rfwtxt").bufferedReader().use { it.readText() }
        val compiled = requireNotNull(RfwCompiledTheme.compile(RfwTheme(name, name, true, source)))
        val table = requireNotNull(RfwSkins.of(compiled.runtime))
        val selectedSkin = mutableStateOf("glow")
        val viewport = mutableStateOf(1280f to 800f)
        val posters = (0 until 6).map { index ->
            VodItem(
                id = "alignment-$index", name = "本地影片 ${index + 1}", pic = "rfwdemo:$index",
                note = "本地简介", year = 2026, type = "剧情", area = "", sourceKey = "local", tag = "",
            )
        }
        val state = HomeUiState(
            phase = LoadPhase.Ready, recommend = posters, listPhase = LoadPhase.Ready,
            classes = listOf(CategoryItem("first", "首个分类")),
            sections = mapOf("first" to HomeSection("first", posters, LoadPhase.Ready)),
        )
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f), LocalRfwStatic provides true) {
                MaterialTheme {
                    val skin = selectedSkin.value
                    val (width, height) = viewport.value
                    val home = remember(skin, width, height) {
                        RfwHomeData.build(
                            state, "transparent-alignment-test", width.toDouble(), height.toDouble(),
                            RfwImmersive(), RfwSchemeColors.Baseline,
                            skin = RfwSkins.resolve(table, skin, landscape = true),
                        )
                    }
                    val root = remember(home) { compiled.runtime.render(data = mapOf("home" to home)) }
                    Box(Modifier.size(width.dp, height.dp).testTag(VIEWPORT)) {
                        if (mounted.value) key(skin, width, height) { RfwNode(root, Modifier.fillMaxSize()) }
                    }
                }
            }
        }
        contentShown = true
        compose.waitForIdle()
        fun categoryTop(): Float {
            val category = compose.onNodeWithText("首个分类")
            category.assertIsDisplayed()
            return category.fetchSemanticsNode().boundsInRoot.top
        }
        listOf(1280f to 800f, 560f to 320f).forEach { size ->
            compose.runOnIdle { viewport.value = size; selectedSkin.value = "glow" }
            compose.waitForIdle()
            val glowTop = categoryTop()
            listOf("dusk", "transparent").forEach { skin ->
                compose.runOnIdle { selectedSkin.value = skin }
                compose.waitForIdle()
                assertEquals("The first category must keep its distance from the page top in $skin at $size", glowTop, categoryTop(), 1f)
            }
        }
    }

    @Test fun trailerPlaybackKeepsTheShippedTitleAndOverviewVisible() {
        val name = "百变Emby-多风格分区"
        val source = context.assets.open("home_themes/$name.rfwtxt").bufferedReader().use { it.readText() }
        val compiled = requireNotNull(RfwCompiledTheme.compile(RfwTheme(name, name, true, source)))
        val table = requireNotNull(RfwSkins.of(compiled.runtime))
        val title = "预告播放中的影片"
        val overview = "预告播放时，这段简介应当始终留在画面上。"
        val movie = VodItem(
            id = "caption-test", name = title, pic = "", note = overview, year = 2026,
            type = "剧情", area = "", sourceKey = "local", tag = "",
        )
        val home = RfwHomeData.build(
            HomeUiState(phase = LoadPhase.Ready, recommend = listOf(movie)),
            "transparent-caption-test", 960.0, 480.0, RfwImmersive(), RfwSchemeColors.Baseline,
            skin = RfwSkins.resolve(table, "transparent", landscape = true),
        )
        val recommendation = ((home["home"] as Map<*, *>)["recommend"] as List<*>).single()
        val slide = requireNotNull(compiled.runtime.render(
            widgetName = "HeroSlide", data = mapOf("home" to home),
            arguments = mapOf("item" to recommendation),
        ))
        val preview = RfwTrailerPreview()
        compose.setContent {
            val pager = rememberPagerState { 1 }
            val scene = remember(pager) { RfwCarouselScene(pager, 1) }
            CompositionLocalProvider(
                LocalDensity provides Density(1f), LocalRfwStatic provides true,
                LocalRfwCarouselScene provides scene, LocalRfwTrailerPreview provides preview,
            ) {
                MaterialTheme {
                    Box(Modifier.size(960.dp, 480.dp).background(Color(0xFF141619)).testTag(VIEWPORT)) {
                        if (mounted.value) RfwNode(slide, Modifier.fillMaxSize())
                    }
                }
            }
        }
        contentShown = true
        compose.waitForIdle()

        fun captionPixels(): Int {
            val pixels = screenshot().toPixelMap()
            var bright = 0
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (color.red > 0.6f && color.green > 0.6f && color.blue > 0.6f) bright++
            }
            return bright
        }
        val before = captionPixels()
        assertTrue("The shipped caption must paint visible text before playback", before > 500)
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(overview).assertIsDisplayed()

        compose.runOnIdle { preview.onPlayingChanged(true) }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertTrue("Starting the background trailer must keep the caption painted, not just in the semantics tree",
            captionPixels() >= before * 0.98)
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(overview).assertIsDisplayed()
        save(screenshot(), "transparent-trailer-caption.png")

        compose.runOnIdle { preview.onPlayingChanged(false) }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertTrue("Ending the trailer must also preserve the caption", captionPixels() >= before * 0.98)
    }

    private fun screenshot(): ImageBitmap = compose.onNodeWithTag(VIEWPORT).captureToImage()

    private fun save(image: ImageBitmap, name: String) {
        val output = File(requireNotNull(context.getExternalFilesDir(null)), name)
        output.outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertColor(message: String, expected: Color, actual: Color) {
        assertTrue("$message: expected=$expected actual=$actual",
            abs(expected.red - actual.red) <= 0.02f &&
                abs(expected.green - actual.green) <= 0.02f &&
                abs(expected.blue - actual.blue) <= 0.02f)
    }

    private class Geometry(val width: Float, val height: Float, home: Map<String, Any?>) {
        private val metrics = home["metrics"] as Map<*, *>
        private fun metric(name: String) = (metrics[name] as Double).toFloat()
        val hero = metric("transparentHero")
        val posterTop = hero + metric("transparentSectionHeader")
        val posterHeight = metric("rowCardHeight")
        val boundary = posterTop + posterHeight * 0.5f
        val gapX = metric("rowPadding") + metric("rowCardWidth") + metric("rowGap") * 0.5f
        val background = Color((home["skin"] as Map<*, *>)["bg"] as Long)
    }

    private companion object {
        const val VIEWPORT = "transparent-layout"
    }
}
