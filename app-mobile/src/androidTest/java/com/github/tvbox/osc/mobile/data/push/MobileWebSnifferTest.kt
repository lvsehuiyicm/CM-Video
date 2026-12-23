package com.github.tvbox.osc.mobile.data.push

import android.os.SystemClock
import android.webkit.CookieManager
import androidx.test.core.app.ActivityScenario
import com.github.tvbox.osc.mobile.MainActivity
import com.github.tvbox.osc.util.WebSniffRules
import com.google.gson.JsonParser
import fi.iki.elonen.NanoHTTPD
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 本地 HTTP 服务配合真实 WebView 验证规则、用户手势、Cookie 和切集清理。 */
class MobileWebSnifferTest {
    private lateinit var server: NanoHTTPD
    private lateinit var baseUrl: String
    private val requests = ConcurrentLinkedQueue<String>()
    private val redirectHeaders = ConcurrentHashMap<String, Map<String, String>>()
    @Volatile private var cookieHeader = ""

    @Before fun setUp() {
        WebSniffRules.load(null)
        server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                requests.add(session.uri)
                return when (session.uri) {
                    "/watch.php" -> html("setTimeout(function() { fetch('/actual.mp4'); }, 100);")
                    "/rule-page" -> html("""
                        setTimeout(function() {
                          fetch('/ads.mp4');
                          setTimeout(function() { fetch('/opaque?ticket=one'); }, 200);
                        }, 100);
                    """.trimIndent())
                    "/scripts-page" -> html("")
                    "/click-page" -> html("""
                        function button(id, next) {
                          var e = document.createElement('button');
                          e.id = id; e.textContent = 'Play';
                          e.style.cssText = 'position:fixed;left:24px;top:24px;width:240px;height:80px';
                          e.addEventListener('click', function(event) {
                            if (!event.isTrusted) { fetch('/untrusted.mp4'); return; }
                            e.remove(); next();
                          });
                          document.body.appendChild(e);
                        }
                        setTimeout(function() {
                          button('first', function() {
                            setTimeout(function() {
                              button('second', function() { fetch('/trusted.mp4'); });
                            }, 400);
                          });
                        }, 700);
                    """.trimIndent())
                    "/folder/cookie-page" -> html("""
                        setTimeout(function() {
                          fetch('/cookie-check').then(function(r) { return r.text(); }).then(function(text) {
                            if (text === 'accepted') fetch('/cookie-success.mp4');
                          });
                        }, 100);
                    """.trimIndent())
                    "/cookie-check" -> {
                        cookieHeader = session.headers["cookie"].orEmpty()
                        newFixedLengthResponse(Response.Status.OK, "text/plain",
                            if (cookieHeader.contains("sniff_login=accepted")) "accepted" else "missing")
                    }
                    "/redirect-stream" -> newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "")
                        .apply { addHeader("Location", "/stream") }
                    "/auth-redirect-a" -> {
                        redirectHeaders[session.uri] = session.headers.toMap()
                        newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "")
                            .apply { addHeader("Location", "http://localhost:$listeningPort/auth-redirect-b") }
                    }
                    "/auth-redirect-b" -> {
                        redirectHeaders[session.uri] = session.headers.toMap()
                        newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "")
                            .apply { addHeader("Location", "$baseUrl/auth-media") }
                    }
                    "/auth-media" -> {
                        redirectHeaders[session.uri] = session.headers.toMap()
                        newFixedLengthResponse(Response.Status.OK, "application/vnd.apple.mpegurl", "#EXTM3U\n#EXT-X-ENDLIST\n")
                    }
                    "/stream" -> newFixedLengthResponse(
                        Response.Status.OK, "application/vnd.apple.mpegurl", "#EXTM3U\n#EXT-X-ENDLIST\n",
                    )
                    "/outer-player" -> html("""
                        var frame = document.createElement('iframe');
                        frame.src = '/player/?url=' + encodeURIComponent(location.origin + '/nested-video.m3u8');
                        document.body.appendChild(frame);
                    """.trimIndent())
                    "/child-challenge-parent" -> html("""
                        var frame = document.createElement('iframe');
                        frame.src = '/player/challenge?url=' + encodeURIComponent(location.origin + '/unused-page');
                        document.body.appendChild(frame);
                    """.trimIndent())
                    "/player/challenge" -> html("""
                        var marker = document.createElement('div');
                        marker.id = 'challenge-stage';
                        document.body.appendChild(marker);
                        setTimeout(function() { location.href = '/missing-child'; }, 3500);
                    """.trimIndent())
                    "/missing-child" -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Missing child page")
                    "/player/" -> html("setTimeout(function() { fetch('/nested-real.mp4'); }, 100);")
                    "/slow-page" -> html("""
                        fetch('/slow-ready');
                        setTimeout(function() {
                          fetch('/old-page-still-running');
                          fetch('/old.mp4');
                        }, 1600);
                    """.trimIndent())
                    "/next-page" -> html("setTimeout(function() { fetch('/new.mp4'); }, 100);")
                    "/challenge-token-default", "/challenge-token-custom", "/challenge-token-api" -> {
                        val mode = session.uri.substringAfterLast('-')
                        html("""
                            var mode = '$mode', verified = false;
                            var widget = document.createElement('div');
                            widget.className = 'cf-turnstile';
                            if (mode === 'custom') widget.setAttribute('data-response-field-name', 'local-verification-token');
                            document.body.appendChild(widget);
                            if (mode === 'api') window.turnstile = {getResponse: function() { return verified ? 'local-test-token' : ''; }};
                            if (mode === 'default') {
                              var stage = document.createElement('div'); stage.id = 'challenge-stage';
                              document.body.appendChild(stage);
                              setTimeout(function() { stage.remove(); }, 4000);
                            }
                            var button = document.createElement('button');
                            button.id = 'after-verification'; button.textContent = 'Play';
                            button.style.cssText = 'position:fixed;left:24px;top:24px;width:240px;height:80px';
                            button.addEventListener('click', function() {
                              var ready = verified && document.querySelector('.cf-turnstile') && !document.getElementById('challenge-stage');
                              fetch(ready ? '/retained-widget-success.mp4' : '/premature-verification-click.mp4');
                            });
                            document.body.appendChild(button);
                            setTimeout(function() {
                              verified = true;
                              if (mode !== 'api') {
                                var field = document.createElement('input'); field.type = 'hidden';
                                field.name = mode === 'custom' ? 'local-verification-token' : 'cf-turnstile-response';
                                field.value = 'local-test-token'; widget.appendChild(field);
                              }
                            }, 3500);
                        """.trimIndent())
                    }
                    "/challenge-media", "/challenge-empty" -> {
                        val afterChallenge = if (session.uri == "/challenge-media") "fetch('/challenge-success.mp4');" else ""
                        html("""
                            var marker = document.createElement('div');
                            marker.id = 'challenge-stage'; marker.textContent = 'Synthetic local verification';
                            document.body.appendChild(marker);
                            setTimeout(function() {
                              marker.remove();
                              fetch('/challenge-finished').then(function() { $afterChallenge });
                            }, 3500);
                        """.trimIndent())
                    }
                    "/opaque" -> newFixedLengthResponse(Response.Status.OK, "application/octet-stream", "")
                    else -> newFixedLengthResponse(Response.Status.OK,
                        if (session.uri.endsWith(".mp4")) "video/mp4" else "text/plain", "")
                }
            }
        }.apply { start(NanoHTTPD.SOCKET_READ_TIMEOUT, false) }
        baseUrl = "http://127.0.0.1:${server.listeningPort}"
    }

    @After fun tearDown() = runBlocking {
        WebSniffRules.load(null)
        withContext(Dispatchers.Main) {
            for (path in listOf("/", "/folder")) {
                CookieManager.getInstance().setCookie(baseUrl, "sniff_login=; Max-Age=0; Path=$path")
            }
            CookieManager.getInstance().flush()
        }
        server.stop()
    }

    @Test fun webpageWithM3u8QueryResolvesItsActualMediaRequest() = runBlocking {
        val page = "$baseUrl/watch.php?m3u8=unrelated.m3u8"
        val result = MobileWebSniffer.resolve(page, emptyMap(), 10_000)
        assertEquals("$baseUrl/actual.mp4", result.url)
        assertTrue(result.headers.entries.any { it.key.equals("User-Agent", true) && it.value.isNotBlank() })
        assertTrue(result.headers.entries.any { it.key.equals("Referer", true) && it.value.startsWith(baseUrl) })
    }

    @Test fun mediaWithoutExtensionIsRecognizedFromResponseType() = runBlocking {
        val url = "$baseUrl/stream"
        val result = MobileWebSniffer.resolve(url, mapOf("X-Playback-Token" to "test"), 10_000)
        assertEquals(url, result.url)
        assertEquals("test", result.headers["X-Playback-Token"])
    }

    @Test fun configuredRegexUsesOrAndExcludesAdsBeforeDefaultMediaDetection() = runBlocking {
        rules("""[{"hosts":["127.0.0.1"],"regex":["never-matches","/opaque"],"exclude":["/ads.mp4"]}]""")
        val result = MobileWebSniffer.resolve("$baseUrl/rule-page", emptyMap(), 10_000)
        assertEquals("$baseUrl/opaque?ticket=one", result.url)
    }

    @Test fun allConfiguredScriptsExecuteInOrder() = runBlocking {
        rules("""[{
            "hosts":["127.0.0.1"],
            "script":["window.firstRule = 'ready';","if (window.firstRule === 'ready') fetch('/script-success.mp4');"]
        }]""")
        val result = MobileWebSniffer.resolve("$baseUrl/scripts-page", emptyMap(), 10_000)
        assertEquals("$baseUrl/script-success.mp4", result.url)
    }

    @Test fun delayedSelectorsReceiveTrustedNativeClicksInOrder() = runBlocking {
        rules("""[{"hosts":["127.0.0.1"],"click":["#optional-missing","#first","#second"]}]""")
        val result = MobileWebSniffer.resolve("$baseUrl/click-page", emptyMap(), 12_000)
        assertEquals("$baseUrl/trusted.mp4", result.url)
    }

    @Test fun initialCookieIsAvailableToPageRequestsAndPlayback() = runBlocking {
        val result = MobileWebSniffer.resolve(
            "$baseUrl/folder/cookie-page", mapOf("Cookie" to "sniff_login=accepted"), 10_000,
        )
        assertEquals("$baseUrl/cookie-success.mp4", result.url)
        assertTrue(cookieHeader.contains("sniff_login=accepted"))
        assertTrue(result.headers.entries.any {
            it.key.equals("Cookie", true) && it.value.contains("sniff_login=accepted")
        })
    }

    @Test fun redirectToExtensionlessMediaResolvesItsFinalUrl() = runBlocking {
        val result = MobileWebSniffer.resolve("$baseUrl/redirect-stream", emptyMap(), 10_000)
        assertEquals("$baseUrl/stream", result.url)
    }

    @Test fun redirectedProbeKeepsCredentialsOnTheirOriginalOrigin() = runBlocking {
        val result = MobileWebSniffer.resolve(
            "$baseUrl/auth-redirect-a",
            mapOf("Authorization" to "Bearer sniff-test", "X-Sniff-Token" to "probe-token"),
            10_000,
        )
        assertEquals("$baseUrl/auth-media", result.url)
        val foreign = redirectHeaders["/auth-redirect-b"].orEmpty()
        assertTrue(foreign["host"].orEmpty().startsWith("localhost:"))
        assertFalse(foreign.containsKey("authorization"))
        assertFalse(foreign.containsKey("x-sniff-token"))
        val returned = redirectHeaders["/auth-media"].orEmpty()
        assertEquals("Bearer sniff-test", returned["authorization"])
        assertEquals("probe-token", returned["x-sniff-token"])
        assertTrue(result.headers.entries.any { it.key.equals("Authorization", true) && it.value == "Bearer sniff-test" })
        assertTrue(result.headers.entries.any { it.key.equals("X-Sniff-Token", true) && it.value == "probe-token" })
    }

    @Test fun verificationDialogPausesTheNormalSniffTimeout() = runBlocking {
        withHostActivity {
            val startedAt = SystemClock.elapsedRealtime()
            val result = withTimeout(10_000) {
                MobileWebSniffer.resolve("$baseUrl/challenge-media", emptyMap(), 2_000)
            }
            assertEquals("$baseUrl/challenge-success.mp4", result.url)
            assertTrue(SystemClock.elapsedRealtime() - startedAt >= 3_000)
            assertTrue(requests.contains("/challenge-finished"))
        }
    }

    @Test fun normalTimeoutResumesAfterVerificationEndsWithoutMedia() = runBlocking {
        withHostActivity {
            val failure = runCatching {
                withTimeout(10_000) {
                    MobileWebSniffer.resolve("$baseUrl/challenge-empty", emptyMap(), 2_000)
                }
            }.exceptionOrNull()
            assertTrue("Expected a sniff timeout after verification, got $failure", failure is IOException)
            assertTrue(failure?.message.orEmpty().contains("未找到可播放的视频"))
            assertTrue(requests.contains("/challenge-finished"))
        }
    }

    @Test fun failedChildVerificationRestoresTimeoutForSurvivingParent() = runBlocking {
        withHostActivity {
            val failure = runCatching {
                withTimeout(10_000) {
                    MobileWebSniffer.resolve("$baseUrl/child-challenge-parent", emptyMap(), 2_000)
                }
            }.exceptionOrNull()
            assertTrue(requests.contains("/missing-child"))
            assertTrue("Expected the surviving parent to time out, got $failure", failure is IOException)
            assertTrue(failure?.message.orEmpty().contains("未找到可播放的视频"))
        }
    }

    @Test fun verifiedTurnstileWidgetContinuesWithConfiguredClick() = runBlocking {
        withHostActivity {
            for (mode in listOf("default", "custom", "api")) {
                requests.clear()
                rules("""[{"hosts":["127.0.0.1"],"click":["#after-verification"]}]""")
                val result = try {
                    withTimeout(10_000) {
                        MobileWebSniffer.resolve("$baseUrl/challenge-token-$mode", emptyMap(), 2_000)
                    }
                } catch (error: Exception) {
                    throw AssertionError("Turnstile mode=$mode; requests=${requests.toList()}", error)
                }
                assertEquals("Turnstile completion mode: $mode", "$baseUrl/retained-widget-success.mp4", result.url)
            }
        }
    }

    @Test fun nestedPlayerPageIsFollowedWithoutReturningItsEmbeddedQueryUrl() = runBlocking {
        val result = MobileWebSniffer.resolve("$baseUrl/outer-player", emptyMap(), 10_000)
        assertEquals("$baseUrl/nested-real.mp4", result.url)
    }

    @Test fun cancellingAnEpisodeStopsItsPageBeforeTheNextEpisodeResolves() = runBlocking {
        val previous = async { MobileWebSniffer.resolve("$baseUrl/slow-page", emptyMap(), 10_000) }
        withTimeout(5_000) {
            while (!requests.contains("/slow-ready")) delay(20)
        }
        previous.cancelAndJoin()
        assertTrue(previous.isCancelled)
        val next = MobileWebSniffer.resolve("$baseUrl/next-page", emptyMap(), 10_000)
        assertEquals("$baseUrl/new.mp4", next.url)
        delay(1_800)
        assertFalse(requests.contains("/old-page-still-running"))
    }

    private fun rules(json: String) = WebSniffRules.load(JsonParser.parseString(json).asJsonArray)

    private suspend fun withHostActivity(block: suspend () -> Unit) {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            block()
        } finally {
            // MainActivity 拦截普通 finish；测试显式移除自身任务后再等待 ActivityScenario 销毁。
            try {
                scenario.onActivity { it.finishAndRemoveTask() }
            } finally {
                scenario.close()
            }
        }
    }

    private fun html(script: String): NanoHTTPD.Response = NanoHTTPD.newFixedLengthResponse(
        NanoHTTPD.Response.Status.OK, "text/html; charset=utf-8",
        """<!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1"></head>
            <body><script>$script</script></body></html>""".trimIndent(),
    )
}
