package com.github.tvbox.osc.mobile.node

import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Fullscreen browser behavior against a local page, without external services or API settings. */
class WebViewFullscreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var server: NanoHTTPD
    private val documentRequests = AtomicInteger()
    private val closeCalls = AtomicInteger()
    private val browserVisible = mutableStateOf(true)

    @Before fun startFixture() {
        instrumentation.runOnMainSync {
            compose.activity.enableEdgeToEdge()
            compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
        server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                if (session.uri != "/main" && session.uri != "/next") {
                    return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
                }
                val request = documentRequests.incrementAndGet()
                return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", """
                    <!doctype html><html><head>
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>Fullscreen fixture</title>
                    <style>html,body {height:100%;margin:0} body {background:#e8f0fe}</style>
                    </head><body><p>Local fullscreen fixture ${session.uri}</p>
                    <input id="draft" value="initial"><a href="/next">Next page</a>
                    <script>window.fixtureRequest = $request;</script>
                    </body></html>
                """.trimIndent()).apply { addHeader("Cache-Control", "no-store") }
            }
        }
        server.start()
    }

    @After fun stopFixture() {
        if (::server.isInitialized) server.stop()
    }

    @Test fun fullscreenAndSystemBackPreserveThePageAndRestoreItsViewport() {
        val view = showBrowser()
        val initial = awaitPage(view, "/main")
        val originalBars = bars()
        evaluate(view, "window.memoryMarker = 'preserved'; document.getElementById('draft').value = 'unsaved draft'; true;")
        val requestsBefore = documentRequests.get()

        enterFullscreen()
        val expanded = awaitPage(view, "/main") {
            it.getDouble("height") > initial.getDouble("height") + 20
        }
        assertSame("Entering fullscreen must keep the existing WebView", view, mainWebView())
        assertEquals("preserved", expanded.getString("memory"))
        assertEquals("unsaved draft", expanded.getString("draft"))
        assertEquals("Fullscreen must not reload the page", requestsBefore, documentRequests.get())
        compose.onNodeWithContentDescription("进入全屏").assertDoesNotExist()

        compose.onNodeWithContentDescription("网页悬浮球").performClick()
        compose.onNodeWithText("退出全屏").assertIsDisplayed()
        systemBack()
        compose.onNodeWithText("退出全屏").assertDoesNotExist()
        compose.onNodeWithContentDescription("网页悬浮球").assertIsDisplayed()

        systemBack()
        compose.onNodeWithContentDescription("进入全屏").assertIsDisplayed()
        compose.onNodeWithContentDescription("网页悬浮球").assertDoesNotExist()
        val restored = awaitPage(view, "/main") {
            abs(it.getDouble("height") - initial.getDouble("height")) <= 2
        }
        assertSame("Leaving fullscreen must keep the existing WebView", view, mainWebView())
        assertEquals("preserved", restored.getString("memory"))
        assertEquals("unsaved draft", restored.getString("draft"))
        assertEquals("Back should leave fullscreen before closing the browser", 0, closeCalls.get())
        awaitCondition("System bars should return to their original visibility") { bars() == originalBars }
    }

    @Test fun floatingControlsDragNavigateReloadAndCloseTheBrowser() {
        val view = showBrowser()
        awaitPage(view, "/main")
        val originalBars = bars()
        enterFullscreen()

        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val ball = compose.onNodeWithContentDescription("网页悬浮球")
        val before = ball.fetchSemanticsNode().boundsInRoot
        val target = Offset(root.left + root.width * 0.15f, root.top + root.height * 0.3f)
        ball.performTouchInput {
            swipe(center, center + target - before.center, durationMillis = 450)
        }
        compose.waitForIdle()
        val after = ball.fetchSemanticsNode().boundsInRoot
        assertTrue("Dragging should move the floating control: $before -> $after",
            abs(after.center.x - before.center.x) + abs(after.center.y - before.center.y) > 20)
        assertTrue("The floating control must stay reachable within the screen: $after / $root",
            after.left >= root.left - 1 && after.top >= root.top - 1 &&
                after.right <= root.right + 1 && after.bottom <= root.bottom + 1)

        Log.i("WebViewFullscreenTest", "Before link tap: ${nativeHistory(view)}; JS history.length=${evaluate(view, "history.length")}")
        tapNextPageLink(view)
        awaitPage(view, "/next")
        Log.i("WebViewFullscreenTest", "After link tap: ${nativeHistory(view)}; JS history.length=${evaluate(view, "history.length")}")
        floatingAction("后退")
        awaitPage(view, "/main")
        floatingAction("前进")
        val beforeReload = awaitPage(view, "/next")
        val requestsBefore = documentRequests.get()
        floatingAction("刷新")
        awaitPage(view, "/next") { it.getInt("request") > beforeReload.getInt("request") }
        assertEquals("Refresh should issue exactly one document request", requestsBefore + 1, documentRequests.get())
        assertSame("Floating actions should keep the WebView instance", view, mainWebView())

        floatingAction("退出全屏")
        compose.onNodeWithContentDescription("进入全屏").assertIsDisplayed()
        compose.onNodeWithContentDescription("网页悬浮球").assertDoesNotExist()
        enterFullscreen()
        floatingAction("关闭网页")
        compose.onNodeWithText("浏览器已关闭").assertIsDisplayed()
        assertEquals(1, closeCalls.get())
        awaitCondition("Closing a fullscreen browser must restore system bars") { bars() == originalBars }
    }

    @Test fun fullscreenPopupHasItsOwnControlsAndKeepsTheMainPageAlive() {
        val view = showBrowser()
        val initial = awaitPage(view, "/main")
        val originalBars = bars()
        evaluate(view, "window.memoryMarker = 'main survives popup'; true;")
        enterFullscreen()
        openPopup(view)
        compose.onNodeWithContentDescription("网页悬浮球").assertIsDisplayed()
        compose.onNodeWithContentDescription("进入全屏").assertDoesNotExist()

        floatingAction("关闭网页")
        assertEquals("Closing a popup must not close the browser screen", 0, closeCalls.get())
        assertSame("The main WebView must survive popup closure", view, mainWebView())
        compose.onNodeWithContentDescription("网页悬浮球").assertIsDisplayed()
        val main = awaitPage(view, "/main") {
            it.getDouble("height") > initial.getDouble("height") + 20
        }
        assertEquals("main survives popup", main.getString("memory"))
        floatingAction("退出全屏")
        compose.onNodeWithContentDescription("进入全屏").assertIsDisplayed()
        awaitCondition("Leaving fullscreen after popup closure should restore system bars") { bars() == originalBars }

        // Exiting fullscreen from the popup restores both toolbars. Closing its normal
        // toolbar must then reveal the same main page in normal browser mode.
        enterFullscreen()
        openPopup(view)
        floatingAction("退出全屏")
        compose.onNodeWithContentDescription("网页悬浮球").assertDoesNotExist()
        compose.onNodeWithContentDescription("关闭").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("进入全屏").assertIsDisplayed()
        assertEquals(0, closeCalls.get())
        assertSame(view, mainWebView())
        val restored = awaitPage(view, "/main") {
            abs(it.getDouble("height") - initial.getDouble("height")) <= 2
        }
        assertEquals("main survives popup", restored.getString("memory"))
        awaitCondition("Popup fullscreen exit should restore the main window system bars") { bars() == originalBars }
    }

    private fun openPopup(view: WebView) {
        assertEquals("true", evaluate(view,
            "window.fullscreenPopup = window.open('/next', 'fullscreen-popup'); !!window.fullscreenPopup;"))
        var last = JSONObject()
        awaitCondition({ "Popup should load with a positive viewport; last state: $last" }) {
            val raw = evaluate(view, """
                (function() {
                  var w = window.fullscreenPopup;
                  if (!w || w.closed) return JSON.stringify({ready:false, closed:true});
                  var d = w.document;
                  return JSON.stringify({ready:d.readyState === 'complete', path:w.location.pathname,
                    height:w.innerHeight, bodyHeight:d.body ? d.body.getBoundingClientRect().height : 0});
                })();
            """.trimIndent())
            val decoded = JSONTokener(raw).nextValue()
            if (decoded is String) last = JSONObject(decoded)
            last.optBoolean("ready") && last.optString("path") == "/next" && last.optDouble("height", 0.0) > 0
        }
        assertTrue("Popup body should have a positive layout height: $last", last.getDouble("bodyHeight") > 0)
        assertEquals("Popup body should fill its viewport: $last", last.getDouble("height"), last.getDouble("bodyHeight"), 2.0)
        compose.waitForIdle()
    }

    private fun showBrowser(): WebView {
        val url = "http://127.0.0.1:${server.listeningPort}/main"
        compose.setContent {
            MaterialTheme {
                if (browserVisible.value) {
                    NodeWebviewScreen(url, "Fullscreen fixture") {
                        closeCalls.incrementAndGet()
                        browserVisible.value = false
                    }
                } else {
                    Text("浏览器已关闭")
                }
            }
        }
        compose.waitForIdle()
        return mainWebView()
    }

    private fun enterFullscreen() {
        compose.onNodeWithContentDescription("进入全屏").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("网页悬浮球").assertIsDisplayed()
    }

    private fun floatingAction(label: String) {
        compose.onNodeWithContentDescription("网页悬浮球").performClick()
        val action = compose.onNodeWithText(label)
        awaitCondition({ "Floating menu action '$label' should become enabled; native: ${nativeHistory(mainWebView())}" }) {
            !action.fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
        }
        action.assertIsEnabled().performClick()
        compose.waitForIdle()
    }

    /** A real touch on the webpage also checks that a collapsed ball does not intercept the page. */
    @Test fun keyboardKeepsTheFloatingControlReachableAndBackOnlyDismissesIme() {
        val view = showBrowser()
        awaitPage(view, "/main")
        enterFullscreen()
        tapWebElement(view, "#draft")
        fun imeVisible(): Boolean {
            var visible = false
            instrumentation.runOnMainSync {
                visible = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            return visible
        }
        awaitCondition("Tapping the input should open the keyboard") { imeVisible() }
        val ball = compose.onNodeWithContentDescription("网页悬浮球")
        ball.assertIsDisplayed()
        val bounds = ball.fetchSemanticsNode().boundsInRoot
        var webBottom = 0
        instrumentation.runOnMainSync { webBottom = view.bottom }
        assertTrue("Floating control must remain above the keyboard", bounds.bottom <= webBottom + 1)
        // Insets become visible before the IME finishes taking focus and animating in.
        SystemClock.sleep(500)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        try {
            awaitCondition("First Back should dismiss the keyboard") { !imeVisible() }
        } catch (failure: AssertionError) {
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            if (screenshot != null) {
                java.io.File(instrumentation.targetContext.cacheDir, "webview-keyboard-failure.png")
                    .outputStream().use { screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                screenshot.recycle()
            }
            throw failure
        }
        ball.assertIsDisplayed()
        compose.onNodeWithContentDescription("进入全屏").assertDoesNotExist()
        assertEquals("Dismiss keyboard must not close the browser", 0, closeCalls.get())
    }

    private fun tapNextPageLink(view: WebView) = tapWebElement(view, "a[href='/next']")

    private fun tapWebElement(view: WebView, selector: String) {
        val raw = evaluate(view, """
            (function() {
              var link = document.querySelector(${JSONObject.quote(selector)}), r = link.getBoundingClientRect();
              return JSON.stringify({x:r.left + r.width / 2, y:r.top + r.height / 2,
                width:innerWidth, height:innerHeight, linkWidth:r.width, linkHeight:r.height});
            })();
        """.trimIndent())
        val link = JSONObject(JSONTokener(raw).nextValue() as String)
        assertTrue("The tapped element must be visible: $link", link.getDouble("linkWidth") > 0 &&
            link.getDouble("linkHeight") > 0 && link.getDouble("x") in 0.0..link.getDouble("width") &&
            link.getDouble("y") in 0.0..link.getDouble("height"))
        var screenX = 0f
        var screenY = 0f
        instrumentation.runOnMainSync {
            val position = IntArray(2)
            view.getLocationOnScreen(position)
            val scale = view.width / link.getDouble("width")
            screenX = (position[0] + link.getDouble("x") * scale).toFloat()
            screenY = (position[1] + link.getDouble("y") * scale).toFloat()
        }
        val downTime = SystemClock.uptimeMillis()
        fun inject(action: Int) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, screenX, screenY, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue("Could not inject webpage touch", instrumentation.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        inject(MotionEvent.ACTION_DOWN)
        SystemClock.sleep(60)
        inject(MotionEvent.ACTION_UP)
        compose.waitForIdle()
    }

    private fun systemBack() {
        instrumentation.runOnMainSync { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun mainWebView(): WebView {
        fun find(view: View): WebView? {
            if (view is WebView) return view
            if (view is ViewGroup) for (index in 0 until view.childCount) {
                find(view.getChildAt(index))?.let { return it }
            }
            return null
        }
        var result: WebView? = null
        instrumentation.runOnMainSync { result = find(compose.activity.window.decorView) }
        assertNotNull("NodeWebviewScreen did not create a WebView", result)
        return result!!
    }

    private fun bars(): Pair<Boolean, Boolean> {
        var result: Pair<Boolean, Boolean>? = null
        instrumentation.runOnMainSync {
            val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
            assertNotNull("Activity should have window insets", insets)
            result = insets!!.isVisible(WindowInsetsCompat.Type.statusBars()) to
                insets.isVisible(WindowInsetsCompat.Type.navigationBars())
        }
        return result!!
    }

    private fun awaitPage(view: WebView, path: String, ready: (JSONObject) -> Boolean = { true }): JSONObject {
        var last = JSONObject()
        awaitCondition({ "Page should reach $path; last state: $last; native: ${nativeHistory(view)}" }) {
            val raw = evaluate(view, """
                JSON.stringify({path:location.pathname, ready:document.readyState === 'complete',
                  height:innerHeight, request:window.fixtureRequest || 0, historyLength:history.length,
                  memory:window.memoryMarker || '', draft:(document.getElementById('draft') || {}).value || ''})
            """.trimIndent())
            val decoded = JSONTokener(raw).nextValue()
            if (decoded is String) last = JSONObject(decoded)
            last.optBoolean("ready") && last.optString("path") == path &&
                last.optDouble("height", 0.0) > 0 && ready(last)
        }
        return last
    }

    private fun nativeHistory(view: WebView): JSONObject {
        var result = JSONObject()
        instrumentation.runOnMainSync {
            val history = view.copyBackForwardList()
            result = JSONObject().put("url", view.url)
                .put("canGoBack", view.canGoBack()).put("canGoForward", view.canGoForward())
                .put("historyIndex", history.currentIndex).put("historySize", history.size)
                .put("history", org.json.JSONArray((0 until history.size).map { history.getItemAtIndex(it).url }))
        }
        return result
    }

    private fun awaitCondition(message: String, condition: () -> Boolean) = awaitCondition({ message }, condition)

    private fun awaitCondition(message: () -> String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            compose.waitForIdle()
            if (condition()) return
            SystemClock.sleep(60)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError(message())
    }

    private fun evaluate(view: WebView, script: String): String {
        val done = CountDownLatch(1)
        var result = "null"
        instrumentation.runOnMainSync {
            view.evaluateJavascript(script) { result = it; done.countDown() }
        }
        assertTrue("WebView JavaScript callback timed out", done.await(10, TimeUnit.SECONDS))
        return result
    }
}
