package com.github.tvbox.osc.mobile.node

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.ui.node.NodeWebviewScreen
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Browser layout regression coverage using only a local HTTP fixture and the real Compose screen. */
class WebViewViewportTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var server: NanoHTTPD
    private val heightFraction = mutableFloatStateOf(1f)

    @Before fun startFixture() {
        server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession) = newFixedLengthResponse(
                Response.Status.OK, "text/html; charset=utf-8", FIXTURE,
            )
        }
        server.start()
    }

    @After fun stopFixture() {
        if (::server.isInitialized) server.stop()
    }

    @Test fun percentageAndViewportHeightsFollowComposeResizeAndPopup() {
        val url = "http://127.0.0.1:${server.listeningPort}/main"
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(heightFraction.floatValue)) {
                        NodeWebviewScreen(url, "Viewport regression", {})
                    }
                }
            }
        }
        compose.waitForIdle()
        val webView = mainWebView()
        val initial = awaitMetrics(webView, expectedPath = "/main")
        assertViewportHeights("initial main page", initial)

        compose.runOnIdle { heightFraction.floatValue = 0.6f }
        compose.waitForIdle()
        assertSame("Resizing the Compose container must retain the WebView", webView, mainWebView())
        val resized = awaitMetrics(webView, expectedPath = "/main") {
            it.getDouble("innerHeight") < initial.getDouble("innerHeight") - 20
        }
        assertViewportHeights("resized main page", resized)
        for (key in HEIGHT_KEYS) {
            assertTrue("$key must shrink with the Compose container: before=$initial after=$resized",
                resized.getDouble(key) < initial.getDouble(key) - 20)
        }

        assertEquals("true", evaluate(webView,
            "window.__viewportPopup = window.open('/popup', 'viewport-regression'); !!window.__viewportPopup;"))
        try {
            val popup = awaitMetrics(webView, expectedPath = "/popup", popup = true)
            assertViewportHeights("popup page", popup)
        } finally {
            evaluate(webView, "if (window.__viewportPopup) window.__viewportPopup.close(); true;")
        }
    }

    private fun mainWebView(): WebView {
        var result: WebView? = null
        instrumentation.runOnMainSync { result = findWebView(compose.activity.window.decorView) }
        assertNotNull("NodeWebviewScreen did not create a WebView", result)
        return result!!
    }

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findWebView(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    private fun awaitMetrics(
        webView: WebView,
        expectedPath: String,
        popup: Boolean = false,
        ready: (JSONObject) -> Boolean = { true },
    ): JSONObject {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        var last = JSONObject()
        val target = if (popup) "window.__viewportPopup" else "window"
        while (SystemClock.elapsedRealtime() < deadline) {
            // window.open updates Compose state from a WebView callback. Advance the test
            // clock and attach the Dialog's AndroidView before inspecting its viewport.
            compose.waitForIdle()
            val result = evaluate(webView, """
                (function() {
                  var w = $target;
                  if (!w || w.closed) return JSON.stringify({ready:false});
                  var d = w.document, app = d.getElementById('app'), vh = d.getElementById('vh');
                  return JSON.stringify({ready:d.readyState === 'complete' && !!app && !!vh,
                    path:w.location.pathname,innerHeight:w.innerHeight,
                    documentHeight:d.documentElement.clientHeight,
                    bodyHeight:d.body ? d.body.getBoundingClientRect().height : -1,
                    appHeight:app ? app.getBoundingClientRect().height : -1,
                    vhHeight:vh ? vh.getBoundingClientRect().height : -1});
                })();
            """.trimIndent())
            val decoded = JSONTokener(result).nextValue()
            if (decoded is String) last = JSONObject(decoded)
            if (last.optBoolean("ready") && last.optString("path") == expectedPath &&
                last.optDouble("innerHeight", 0.0) > 0 && ready(last)) return last
            SystemClock.sleep(100)
        }
        throw AssertionError("WebView did not reach the expected viewport state for $expectedPath: $last")
    }

    private fun assertViewportHeights(label: String, metrics: JSONObject) {
        val viewport = metrics.getDouble("innerHeight")
        assertTrue("$label must have a positive viewport: $metrics", viewport > 0)
        for (key in HEIGHT_KEYS) {
            val height = metrics.getDouble(key)
            assertTrue("$label $key must be positive: $metrics", height > 0)
            assertEquals("$label $key must follow innerHeight: $metrics", viewport, height, 2.0)
        }
    }

    private fun evaluate(view: WebView, script: String): String {
        val done = CountDownLatch(1)
        var result = "null"
        instrumentation.runOnMainSync {
            view.evaluateJavascript(script) { result = it; done.countDown() }
        }
        assertTrue("WebView JavaScript evaluation timed out", done.await(10, TimeUnit.SECONDS))
        return result
    }

    companion object {
        private val HEIGHT_KEYS = listOf("documentHeight", "bodyHeight", "appHeight", "vhHeight")
        private val FIXTURE = """
            <!doctype html>
            <html><head><meta name="viewport" content="width=device-width, initial-scale=1">
              <title>Local viewport regression</title>
              <style>
                html, body, #app { height: 100%; margin: 0; padding: 0; overflow: hidden; }
                #app { position: relative; background: #e8f0fe; }
                #vh { position: absolute; top: 0; left: 0; width: 10px; height: 100vh; background: #4285f4; }
                p { margin: 0; padding: 12px 24px; }
              </style>
            </head><body><div id="app"><div id="vh"></div>
              <p>This local page verifies percentage heights and viewport units in the browser.</p>
            </div></body></html>
        """.trimIndent()
    }
}
