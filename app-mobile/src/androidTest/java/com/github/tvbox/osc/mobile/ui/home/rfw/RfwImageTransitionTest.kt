package com.github.tvbox.osc.mobile.ui.home.rfw

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import coil3.EventListener
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import me.jessyan.autosize.AutoSize
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Exercises the theme flag against controlled local image requests, without network or app settings. */
class RfwImageTransitionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val url = mutableStateOf("")
    private val mounted = mutableStateOf(true)
    private val images = ControlledImages()
    private lateinit var imageLoader: ImageLoader
    private var contentShown = false

    @Before fun setUp() {
        compose.activityRule.scenario.onActivity { AutoSize.cancelAdapt(it) }
        imageLoader = ImageLoader.Builder(compose.activity)
            .memoryCache(null)
            .diskCache(null)
            .components { add(images) }
            .eventListenerFactory { request ->
                object : EventListener() {
                    override fun onError(request: ImageRequest, result: ErrorResult) {
                        images.requests[request.data.toString()]?.failed?.complete(Unit)
                    }
                }
            }
            .build()
    }

    @After fun tearDown() {
        if (contentShown) {
            compose.runOnIdle { mounted.value = false }
            compose.waitForIdle()
        }
        imageLoader.shutdown()
    }

    @Test fun enabledFlagKeepsTheLatestSuccessfulImageWhileReplacementLoadsOrFails() {
        val first = images.request("first").apply { color.complete(Color.Red.toArgb()) }
        show(first.url, retain = true)
        waitForColor(Color.Red)

        val failing = images.request("failing")
        replace(failing)
        assertColor(Color.Red)
        failing.color.complete(null)
        compose.waitUntil(5_000) { failing.failed.isCompleted }
        compose.waitForIdle()
        assertColor(Color.Red)

        val successful = images.request("successful")
        replace(successful)
        assertColor(Color.Red)
        successful.color.complete(Color.Blue.toArgb())
        waitForColor(Color.Blue)

        // A later request retains the most recent success, rather than the first image or a live loader.
        val later = images.request("later")
        replace(later)
        assertColor(Color.Blue)
    }

    @Test fun disabledFlagKeepsTheExistingPlaceholderBehavior() {
        val first = images.request("first").apply { color.complete(Color.Red.toArgb()) }
        show(first.url, retain = false)
        waitForColor(Color.Red)

        val replacement = images.request("replacement")
        replace(replacement)
        waitForColor(Color.Magenta)
        replacement.color.complete(Color.Blue.toArgb())
        waitForColor(Color.Blue)
    }

    @Test fun smoothBottomFadeBlendsIntoLightAndDarkBackgroundsWithoutAnEdgeSeam() {
        val white = images.request("white-mask").apply { color.complete(Color.White.toArgb()) }
        val black = images.request("black-mask").apply { color.complete(Color.Black.toArgb()) }
        compose.setContent {
            Row {
                listOf(Triple("dark-mask", white.url, Color.Black), Triple("light-mask", black.url, Color.White))
                    .forEach { (tag, source, background) ->
                        Box(Modifier.size(120.dp).background(background).testTag(tag)) {
                            if (mounted.value) {
                                T4Image(
                                    RfwElement("T4Image", mapOf(
                                        "url" to source,
                                        "fit" to "cover",
                                        "placeholderColor" to 0x00000000L,
                                        "fadeBottom" to 0.22,
                                        "fadeBottomCurve" to "smooth",
                                    )),
                                    Modifier.fillMaxSize(),
                                    imageLoader,
                                )
                            }
                        }
                    }
            }
        }
        contentShown = true
        compose.waitUntil(5_000) {
            val dark = compose.onNodeWithTag("dark-mask").captureToImage().toPixelMap()
            val light = compose.onNodeWithTag("light-mask").captureToImage().toPixelMap()
            dark[dark.width / 2, dark.height / 2].red > 0.98f &&
                light[light.width / 2, light.height / 2].red < 0.02f
        }

        listOf("dark-mask", "light-mask").forEach { tag ->
            val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            // Normalize both polarities to image coverage: 1 is the intact picture, 0 is page background.
            fun coverage(row: Int): Float {
                val value = pixels[pixels.width / 2, row].red
                return if (tag == "dark-mask") value else 1f - value
            }
            fun at(fraction: Float) = coverage((pixels.height * fraction).toInt().coerceAtMost(pixels.height - 1))
            assertEquals("The picture above the fade stays intact", 1f, at(0.70f), 0.02f)
            assertTrue("The fade starts gently", at(0.79f) > 0.97f)
            assertTrue("The middle of the fade contains both picture and background", at(0.89f) in 0.38f..0.62f)
            val last = coverage(pixels.height - 1)
            val previous = coverage(pixels.height - 2)
            assertEquals("The last row matches the page background", 0f, last, 0.012f)
            assertEquals("No final scanline seam", previous, last, 0.012f)
        }
    }

    private fun show(initialUrl: String, retain: Boolean) {
        url.value = initialUrl
        compose.setContent {
            Box(Modifier.size(120.dp).background(Color.Magenta).testTag("image")) {
                if (mounted.value) {
                    T4Image(
                        RfwElement("T4Image", mapOf(
                            "url" to url.value,
                            "fit" to "cover",
                            "placeholderColor" to 0xFFFF00FFL,
                            "useOldImageOnUrlChange" to retain,
                        )),
                        Modifier.fillMaxSize(),
                        imageLoader,
                    )
                }
            }
        }
        contentShown = true
    }

    private fun replace(request: ControlledImages.Request) {
        compose.runOnIdle { url.value = request.url }
        compose.waitUntil(5_000) { request.started.isCompleted }
        compose.waitForIdle()
    }

    private fun centerPixel(): Color {
        val pixels = compose.onNodeWithTag("image").captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height / 2]
    }

    private fun waitForColor(expected: Color) {
        compose.waitUntil(5_000) { closeTo(centerPixel(), expected) }
        assertColor(expected)
    }

    private fun assertColor(expected: Color) {
        val actual = centerPixel()
        assertEquals(expected.red, actual.red, 0.02f)
        assertEquals(expected.green, actual.green, 0.02f)
        assertEquals(expected.blue, actual.blue, 0.02f)
    }

    private fun closeTo(actual: Color, expected: Color) =
        kotlin.math.abs(actual.red - expected.red) < 0.02f &&
            kotlin.math.abs(actual.green - expected.green) < 0.02f &&
            kotlin.math.abs(actual.blue - expected.blue) < 0.02f

    private class ControlledImages : Fetcher.Factory<Uri> {
        class Request(val url: String) {
            val started = CompletableDeferred<Unit>()
            val color = CompletableDeferred<Int?>()
            val failed = CompletableDeferred<Unit>()
        }

        val requests = ConcurrentHashMap<String, Request>()

        fun request(name: String): Request {
            val url = "rfw-image-fixture://local/$name"
            return Request(url).also { requests[url] = it }
        }

        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val request = requests[data.toString()] ?: return null
            return Fetcher {
                request.started.complete(Unit)
                val color = request.color.await() ?: throw IOException("Local fixture failure")
                val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                ImageFetchResult(bitmap.asImage(), isSampled = false, dataSource = DataSource.MEMORY)
            }
        }
    }
}
