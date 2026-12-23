package com.github.tvbox.osc.mobile.node

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.ui.node.NodeWebviewScreen
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Opt-in diagnostics for the actual in-app browser; does not change API/source settings.
 * Arguments: webviewUrl (required), webviewWaitMs (default 20000), webviewHoldMs (default 0),
 * webviewFullscreen / webviewControls (true to capture immersive mode / its floating menu).
 * Read reports with `adb exec-out run-as com.koreplay.mobile.debug cat cache/webview-diagnostic.json`.
 * The screenshot is saved alongside it as webview-diagnostic.png.
 */
class WebViewDiagnosticTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun captureBrowserPage() {
        val arguments = InstrumentationRegistry.getArguments()
        val requestedUrl = arguments.getString("webviewUrl")
        assumeTrue("Pass -e webviewUrl to opt in to external-page diagnostics", !requestedUrl.isNullOrBlank())
        val url = requestedUrl!!
        val waitMs = arguments.getString("webviewWaitMs")?.toLongOrNull()?.coerceIn(0L, 60_000L) ?: 20_000L
        val holdMs = arguments.getString("webviewHoldMs")?.toLongOrNull()?.coerceIn(0L, 300_000L) ?: 0L
        compose.setContent { MaterialTheme { NodeWebviewScreen(url, "WebView diagnostic", {}) } }
        compose.waitForIdle()

        var webView: WebView? = null
        instrumentation.runOnMainSync { webView = findWebView(compose.activity.window.decorView) }
        assertNotNull("NodeWebviewScreen did not create a WebView", webView)
        Log.i(TAG, "Browser ready for CDP; requestedUrl=$url waitMs=$waitMs holdMs=$holdMs")
        SystemClock.sleep(waitMs)
        compose.waitForIdle()
        if (arguments.getString("webviewFullscreen") == "true") {
            compose.onNodeWithContentDescription("进入全屏").performClick()
            compose.waitForIdle()
            SystemClock.sleep(400)
            if (arguments.getString("webviewControls") == "true") {
                compose.onNodeWithContentDescription("网页悬浮球").performClick()
                compose.waitForIdle()
            }
        }

        val view = webView!!
        val report = JSONObject().put("requestedUrl", url).put("waitMs", waitMs)
        instrumentation.runOnMainSync {
            report.put("native", JSONObject()
                .put("url", view.url).put("originalUrl", view.originalUrl)
                .put("title", view.title).put("progress", view.progress)
                .put("width", view.width).put("height", view.height)
                .put("contentHeight", view.contentHeight)
                .put("density", view.resources.displayMetrics.density)
                .put("userAgent", view.settings.userAgentString)
                .put("webViewPackage", WebView.getCurrentWebViewPackage()?.let { "${it.packageName} ${it.versionName}" }))
        }
        val pageResult = evaluate(view, PAGE_PROBE)
        val decoded = JSONTokener(pageResult).nextValue()
        report.put("page", if (decoded is String) JSONObject(decoded) else decoded)
        val context = instrumentation.targetContext
        val reportFile = File(context.cacheDir, "webview-diagnostic.json")
        reportFile.writeText(report.toString(2))
        report.toString().chunked(2000).forEachIndexed { index, chunk ->
            Log.i(TAG, "report[$index] $chunk")
        }
        val screenshot = instrumentation.uiAutomation.takeScreenshot()
        assertNotNull("Could not capture browser screenshot", screenshot)
        val screenshotFile = File(context.cacheDir, "webview-diagnostic.png")
        screenshot!!.useBitmap { bitmap ->
            screenshotFile.outputStream().use { output ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
        }
        Log.i(TAG, "Captured ${reportFile.absolutePath} and ${screenshotFile.absolutePath}; holding for ${holdMs}ms")
        val holdUntil = SystemClock.elapsedRealtime() + holdMs
        while (SystemClock.elapsedRealtime() < holdUntil) {
            compose.waitForIdle()
            SystemClock.sleep(100)
        }
    }

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findWebView(view.getChildAt(index))?.let { return it }
        }
        return null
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

    private inline fun Bitmap.useBitmap(block: (Bitmap) -> Unit) {
        try { block(this) } finally { recycle() }
    }

    companion object {
        private const val TAG = "WebViewDiagnosticTest"
        private val PAGE_PROBE = """
            (function() {
              function rect(node) {
                if (!node) return null;
                var r = node.getBoundingClientRect(), s = getComputedStyle(node);
                return {x:r.x,y:r.y,width:r.width,height:r.height,scrollWidth:node.scrollWidth,
                  scrollHeight:node.scrollHeight,display:s.display,visibility:s.visibility,
                  overflow:s.overflow,position:s.position};
              }
              return JSON.stringify({
                url:location.href,origin:location.origin,title:document.title,readyState:document.readyState,
                userAgent:navigator.userAgent,innerWidth:innerWidth,innerHeight:innerHeight,
                outerWidth:outerWidth,outerHeight:outerHeight,devicePixelRatio:devicePixelRatio,
                screen:{width:screen.width,height:screen.height},
                visualViewport:window.visualViewport ? {width:visualViewport.width,height:visualViewport.height,scale:visualViewport.scale} : null,
                viewport:document.querySelector('meta[name=viewport]') && document.querySelector('meta[name=viewport]').content,
                document:rect(document.documentElement),body:rect(document.body),
                root:rect(document.getElementById('root') || document.getElementById('app')),
                bodyText:document.body ? document.body.innerText.slice(0,12000) : null,
                html:document.documentElement ? document.documentElement.outerHTML.slice(0,16000) : null,
                controls:document.querySelectorAll('button,input,select,textarea,[role=button]').length,
                scripts:Array.from(document.scripts).map(function(s) {return {src:s.src,type:s.type};}),
                resources:performance.getEntriesByType('resource').slice(0,150).map(function(r) {
                  return {name:r.name,initiatorType:r.initiatorType,startTime:r.startTime,duration:r.duration,
                    responseStart:r.responseStart,responseEnd:r.responseEnd,transferSize:r.transferSize,
                    encodedBodySize:r.encodedBodySize,decodedBodySize:r.decodedBodySize};
                }),
                navigation:performance.getEntriesByType('navigation').map(function(n) {return n.toJSON();})
              });
            })();
        """.trimIndent()
    }
}
