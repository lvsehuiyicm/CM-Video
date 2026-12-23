package com.github.tvbox.osc.mobile.node

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.mobile.data.ApiConfigViewModel
import com.github.tvbox.osc.mobile.data.ApiLine
import com.github.tvbox.osc.mobile.data.ApiStatus
import com.github.tvbox.osc.mobile.ui.node.NodeWebviewScreen
import com.github.tvbox.osc.mobile.ui.settings.ApiConfigScreen
import com.github.tvbox.osc.mobile.ui.MobileRoot
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.orhanobut.hawk.Hawk
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Real embedded libnode, loopback HTTP, Compose WebView and activation flow. */
class NodeIntegrationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val client = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()
    private lateinit var root: File
    private var previousUrl = ""
    private var previousHome = ""
    private var previousLines = arrayListOf<String>()
    private val sourceUrls = mutableListOf<String>()
    private val servers = mutableListOf<NanoHTTPD>()

    @Before fun setUp() {
        previousUrl = Hawk.get(HawkConfig.API_URL, "")
        previousHome = Hawk.get(HawkConfig.HOME_API, "")
        previousLines = Hawk.get(HawkConfig.API_LINE_LIST, arrayListOf())
        io { NodeJsSpiderService.stop() }
        root = File(context.cacheDir, "node-test-${System.nanoTime()}").apply { mkdirs() }
        ApiConfig.get().setNodeSpiderFactory { NodeSpiderRegistry.spiderFor(it) }
    }

    @After fun tearDown() {
        io { NodeJsSpiderService.stop() }
        sourceUrls.forEach {
            NodeJsApiStore.cacheDirFor(context, it).deleteRecursively()
            NodeProfileStore.clear(context, it)
            NodeJsApiStore.setCacheDurationMinutes(it, 0)
            Hawk.delete("api_home_${NodeJsApiStore.md5(it)}")
        }
        servers.forEach { it.stop() }
        root.deleteRecursively()
        Hawk.put(HawkConfig.API_URL, previousUrl)
        Hawk.put(HawkConfig.HOME_API, previousHome)
        Hawk.put(HawkConfig.API_LINE_LIST, previousLines)
        if (NodeJsApiStore.isNodeUrl(previousUrl)) NodeJsApiStore.setActive(previousUrl) else NodeJsApiStore.clearActive()
    }

    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { block() }
    private fun fixture(label: String, port: Int = 0, threeSites: Boolean = false, delayMs: Int = 0): String {
        val dir = File(root, label).apply { mkdirs() }
        instrumentation.context.assets.open("node-fixture.cjs").use { input -> File(dir, "index.js").outputStream().use { input.copyTo(it) } }
        File(dir, "index.config.js").writeText("module.exports={label:'$label',marker:'initial',port:$port,threeSites:$threeSites,startDelayMs:$delayMs};")
        File(dir, "index.js.md5").writeText(digest(File(dir, "index.js").readBytes()))
        return File(dir, "index.js.md5").absolutePath.also { sourceUrls += it }
    }
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun select(url: String) { Hawk.put(HawkConfig.API_URL, url); NodeJsApiStore.setActive(url) }
    private fun start(url: String) { select(url); io { NodeJsSpiderService.fetchAndMergeSites(context) } }
    private fun request(path: String, body: String? = null, method: String = "POST"): String = requestAt(NodeJsSpiderService.serverBaseUrl + path, body, method)
    private fun requestAt(url: String, body: String? = null, method: String = "POST"): String {
        val builder = Request.Builder().url(url)
        if (body != null) builder.method(method, RequestBody.create(MediaType.parse("application/json"), body))
        return client.newCall(builder.build()).execute().use {
            val text = it.body()?.string().orEmpty()
            assertTrue("HTTP ${it.code()} $url ${text.take(150)}", it.isSuccessful)
            text
        }
    }
    private fun info() = JsonParser.parseString(request("/info")).asJsonObject
    private fun until(timeout: Long = 10_000, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeout
        while (!condition()) {
            assertTrue("Timed out waiting for Node result", SystemClock.elapsedRealtime() < deadline)
            Thread.sleep(40)
        }
    }
    private fun js(code: String): String {
        val latch = CountDownLatch(1)
        var result = ""
        instrumentation.runOnMainSync {
            fun find(view: View): WebView? {
                if (view is WebView) return view
                if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                return null
            }
            val webview = find(compose.activity.window.decorView) ?: error("No WebView")
            webview.evaluateJavascript(code) { result = it; latch.countDown() }
        }
        assertTrue("JavaScript callback timed out", latch.await(10, TimeUnit.SECONDS))
        return result
    }

    @Test fun messagesReplyImmediatelyAndSettingsSurviveRestartAndSwitches() {
        val one = fixture("one")
        val two = fixture("two")
        start(one)
        val firstPid = io { NodeServiceManager.health() }!!.get("pid").asInt
        val messagePort = info().get("messagePort").asInt
        val begin = SystemClock.elapsedRealtime()
        repeat(2) { requestAt("http://127.0.0.1:$messagePort/msg", """{"action":"queryProfile"}""") }
        assertTrue("Messages blocked waiting for connection EOF", SystemClock.elapsedRealtime() - begin < 1500)
        request("/save", """{"marker":"one-saved"}""")
        val oldSource = ApiConfig.get().getSource("nodejs_fixture")
        val oldSpider = NodeSpiderRegistry.spiderFor(oldSource)
        start(two)
        assertEquals("", info().get("marker").asString)
        assertNull("Old spider must not execute against the new source", oldSpider.homeContent(false))
        request("/save", """{"marker":"two-saved"}""")
        assertFalse("Switching must keep the previous worker alive", File(NodeJsApiStore.cacheDirFor(context, one), "graceful-stop.json").exists())
        start(one)
        assertEquals("one-saved", info().get("marker").asString)
        val oneServiceId = io { NodeServiceManager.listServices().single { it.workingDir == NodeJsApiStore.cacheDirFor(context, one).absolutePath }.id }
        val oneStartedAt = io { NodeServiceManager.serviceStatus(oneServiceId)!!.startedAt }
        io { NodeJsSpiderService.restart(context) }
        assertEquals("one-saved", info().get("marker").asString)
        val restartedPort = NodeJsSpiderService.state.value.port
        val restartedStartedAt = io { NodeServiceManager.serviceStatus(oneServiceId)!!.startedAt }
        assertTrue(restartedStartedAt > oneStartedAt)
        start(two)
        assertEquals("two-saved", info().get("marker").asString)
        assertEquals(firstPid, io { NodeServiceManager.health() }!!.get("pid").asInt)
        assertEquals(2, io { NodeServiceManager.listServices() }.count { it.status == "running" })
        val twoPort = NodeJsSpiderService.state.value.port
        start(one)
        assertEquals(restartedPort, NodeJsSpiderService.state.value.port)
        assertEquals("one-saved", info().get("marker").asString)
        assertEquals(twoPort, io { NodeServiceManager.serviceStatus(NodeServiceManager.listServices().single { it.workingDir == NodeJsApiStore.cacheDirFor(context, two).absolutePath }.id) }!!.port)
        assertEquals(restartedStartedAt, io { NodeServiceManager.serviceStatus(oneServiceId) }!!.startedAt)
    }

    @Test fun reloadReadsEditedConfigAndRetainsTheListeningPort() {
        val requestedPort = java.net.ServerSocket(0).use { it.localPort }
        val url = fixture("reload", port = requestedPort)
        start(url)
        val port = NodeJsSpiderService.state.value.port
        assertEquals(requestedPort, port)
        File(NodeJsApiStore.cacheDirFor(context, url), "index.config.js").writeText("module.exports={label:'reload',marker:'edited',port:$requestedPort};")
        request("/api/reload", "{}")
        until { runCatching { info().get("configMarker").asString == "edited" }.getOrDefault(false) }
        assertEquals(port, NodeJsSpiderService.state.value.port)
        assertEquals("edited", info().get("configMarker").asString)
    }

    @Test fun packagePortSurvivesSwitchesWithoutHostOverride() {
        val onePort = java.net.ServerSocket(0).use { it.localPort }
        val twoPort = java.net.ServerSocket(0).use { it.localPort }
        val one = fixture("port-one", port = onePort)
        val two = fixture("port-two", port = twoPort)
        start(one)
        assertEquals("Package must own its configured listening port", onePort, NodeJsSpiderService.state.value.port)
        assertEquals("", info().get("portOverride").asString)
        val firstService = io { NodeServiceManager.listServices().single { it.workingDir == NodeJsApiStore.cacheDirFor(context, one).absolutePath } }
        start(two)
        assertEquals(twoPort, NodeJsSpiderService.state.value.port)
        assertEquals("", info().get("portOverride").asString)
        val secondService = io { NodeServiceManager.listServices().single { it.workingDir == NodeJsApiStore.cacheDirFor(context, two).absolutePath } }
        assertEquals("running", io { NodeServiceManager.serviceStatus(firstService.id) }!!.status)
        start(one)
        assertEquals(onePort, NodeJsSpiderService.state.value.port)
        assertEquals(firstService.startedAt, io { NodeServiceManager.serviceStatus(firstService.id) }!!.startedAt)
        assertEquals(secondService.startedAt, io { NodeServiceManager.serviceStatus(secondService.id) }!!.startedAt)
        io { NodeJsSpiderService.restart(context) }
        assertEquals(onePort, NodeJsSpiderService.state.value.port)
    }

    @Test fun inactiveWorkersKeepMessagesAndInitStateAndOnlyDeadWorkerRestarts() {
        val one = fixture("resident-one")
        val two = fixture("resident-two")
        start(one)
        val oneBase = NodeJsSpiderService.serverBaseUrl
        val oneInfo = info()
        val oneMessagePort = oneInfo.get("messagePort").asInt
        fun home() = io { NodeJsSpiderService.callSpider("nodejs_fixture", 3, "home", expectedUrl = one) }
        home()
        val first = io { NodeServiceManager.listServices().single { it.workingDir == NodeJsApiStore.cacheDirFor(context, one).absolutePath } }
        start(two)
        val second = io { NodeServiceManager.listServices().single { it.workingDir == NodeJsApiStore.cacheDirFor(context, two).absolutePath } }
        assertNotEquals(oneMessagePort, info().get("messagePort").asInt)
        requestAt("$oneBase/save", """{"marker":"saved-while-inactive"}""")
        assertTrue(NodeProfileStore.load(context, one).toString().contains("saved-while-inactive"))
        val shown = AtomicInteger()
        val originalToast = NodeJsSpiderService.onToast
        try {
            NodeJsSpiderService.onToast = { shown.incrementAndGet() }
            requestAt("http://127.0.0.1:$oneMessagePort/msg", """{"action":"toast","opt":{"message":"inactive"}}""")
            assertEquals(0, shown.get())
        } finally { NodeJsSpiderService.onToast = originalToast }
        val began = SystemClock.elapsedRealtime()
        start(one)
        val elapsed = SystemClock.elapsedRealtime() - began
        android.util.Log.i("NodeIntegrationTest", "resident switch ${elapsed}ms")
        assertTrue("Returning to a live worker must not run startup again: ${elapsed}ms", elapsed < 1000)
        assertEquals(oneBase, NodeJsSpiderService.serverBaseUrl)
        assertEquals("saved-while-inactive", home().get("marker").asString)
        assertEquals("Spider init state must stay with its worker", 1, info().get("initCount").asInt)
        assertEquals(first.startedAt, io { NodeServiceManager.serviceStatus(first.id) }!!.startedAt)
        start(two)
        io { NodeServiceManager.stopService(first.id) }
        start(one)
        assertTrue(io { NodeServiceManager.serviceStatus(first.id) }!!.startedAt > first.startedAt)
        assertEquals(second.startedAt, io { NodeServiceManager.serviceStatus(second.id) }!!.startedAt)
        assertEquals("saved-while-inactive", info().get("marker").asString)
        // Recover the active worker too, without disturbing the other interface.
        io { NodeServiceManager.stopService(first.id) }
        assertEquals("resident-one", home().get("label").asString)
        assertEquals(second.startedAt, io { NodeServiceManager.serviceStatus(second.id) }!!.startedAt)
    }

    @Test fun firstSourceAndExplicitSelectionsSurviveInterfaceSwitchAndHomeRecreation() {
        val one = fixture("home-one", threeSites = true)
        val two = fixture("home-two", threeSites = true)
        val urls = listOf(one, two)
        Hawk.put(HawkConfig.API_LINE_LIST, ArrayList(urls.map { HistoryHelper.buildApiLine(it, it) }))
        Hawk.put(HawkConfig.API_URL, "")
        Hawk.put(HawkConfig.HOME_API, "")
        lateinit var vm: ApiConfigViewModel
        instrumentation.runOnMainSync { vm = ApiConfigViewModel() }
        fun apply(url: String) {
            val done = CountDownLatch(1)
            instrumentation.runOnMainSync { vm.apply(ApiLine(url, url, url), compose.activity) { done.countDown() } }
            assertTrue(done.await(15, TimeUnit.SECONDS))
        }
        apply(one)
        assertEquals("nodejs_recommend", ApiConfig.get().homeSourceBean.key)
        ApiConfig.get().setSourceBean(ApiConfig.get().getSource("nodejs_baseset"))
        assertEquals("nodejs_baseset", Hawk.get("api_home_${NodeJsApiStore.md5(one)}", ""))
        apply(two)
        assertEquals("nodejs_recommend", ApiConfig.get().homeSourceBean.key)
        ApiConfig.get().setSourceBean(ApiConfig.get().getSource("nodejs_fixture"))
        apply(one)
        assertEquals("nodejs_baseset", ApiConfig.get().homeSourceBean.key)
        io { NodeJsSpiderService.stopWorker() }
        ApiConfig.get().clearNodeSites()
        start(one)
        assertEquals("nodejs_baseset", ApiConfig.get().homeSourceBean.key)
        apply(two)
        assertEquals("nodejs_fixture", ApiConfig.get().homeSourceBean.key)
        Hawk.put(HawkConfig.HOME_API, "baseset")
        io { NodeJsSpiderService.refreshConfig(context) }
        assertEquals("nodejs_baseset", ApiConfig.get().homeSourceBean.key)
    }

    @Test fun homeShowsNodeStartupStepsBeforeConfigurationScreenIsOpened() {
        val url = fixture("startup-ui", delayMs = 1400)
        select(url)
        ApiConfig.get().clearNodeSites()
        compose.setContent { MaterialTheme { MobileRoot() } }
        compose.waitUntil(timeoutMillis = 12_000) { NodeJsSpiderService.state.value.phase == NodePhase.Starting }
        val step = NodeJsSpiderService.state.value.step
        compose.onNodeWithText(step).assertExists()
        compose.onNodeWithText("接口配置").assertDoesNotExist()
        compose.waitUntil(timeoutMillis = 12_000) { NodeJsSpiderService.state.value.phase == NodePhase.Ready }
        compose.waitForIdle()
        compose.onNodeWithText(step).assertDoesNotExist()
        until { info().get("categoryCount").asInt > 0 }
        assertEquals("Startup must not fetch the same source home twice", 1, info().get("homeCount").asInt)
    }

    @Test fun cachedStartDoesNotWaitForOfflineMetadataAndCacheClearPreservesSettings() {
        val local = fixture("cached")
        val sourceDir = File(local).parentFile!!
        val requests = AtomicInteger()
        val server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                requests.incrementAndGet()
                val file = File(sourceDir, session.uri.substringAfterLast('/'))
                return if (file.exists()) newFixedLengthResponse(Response.Status.OK, "text/plain", file.readText())
                else newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
            }
        }.also { it.start(); servers += it }
        val url = "http://127.0.0.1:${server.listeningPort}/fixture/index.js.md5"
        sourceUrls += url
        start(url)
        request("/save", """{"marker":"keep-me"}""")
        val dir = NodeJsApiStore.cacheDirFor(context, url)
        io { NodeJsSpiderService.stopWorker() }
        val uncachedCount = requests.get()
        io { NodeJsSpiderService.init(context, url) }
        assertTrue("Default policy must check remote MD5 on every start", requests.get() > uncachedCount)
        assertEquals("keep-me", info().get("marker").asString)
        io { NodeJsSpiderService.stopWorker() }
        NodeJsApiStore.setCacheDurationMinutes(url, 5)
        val count = requests.get()
        server.stop()
        val began = SystemClock.elapsedRealtime()
        io { NodeJsSpiderService.init(context, url) }
        assertEquals(count, requests.get())
        assertTrue("Cached start waited for network", SystemClock.elapsedRealtime() - began < 3000)
        assertEquals("keep-me", info().get("marker").asString)
        // Local source allows a full bundle rebuild without an available network.
        start(local)
        request("/save", """{"marker":"preserved"}""")
        File(NodeJsApiStore.cacheDirFor(context, local), "index.config.js").writeText("module.exports={label:'cached',marker:'user-setting'};")
        io { NodeJsSpiderService.clearCache(context, local); NodeJsSpiderService.init(context, local) }
        assertEquals("preserved", info().get("marker").asString)
        assertEquals("user-setting", info().get("configMarker").asString)
    }

    @Test fun startupConfigCacheSkipsSlowOriginAndForceRefreshBypassesIt() {
        val local = fixture("startup-config-cache")
        val requests = AtomicInteger()
        val origin = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                requests.incrementAndGet()
                Thread.sleep(1200)
                return newFixedLengthResponse(Response.Status.OK, "application/json", """{"publicConfig":true}""")
            }
        }.also { it.start(); servers += it }
        File(File(local).parentFile, "index.config.js").writeText(
            "module.exports={label:'startup-config-cache',startupConfigUrl:'http://127.0.0.1:${origin.listeningPort}/public.json'};")
        NodeJsApiStore.setCacheDurationMinutes(local, 5)
        start(local)
        assertEquals(1, requests.get())
        assertTrue(File(NodeJsApiStore.cacheDirFor(context, local), "startup-http-cache.json").exists())
        io { NodeJsSpiderService.stopWorker() }
        val began = SystemClock.elapsedRealtime()
        start(local)
        assertTrue("Cached startup must not wait for the slow origin", SystemClock.elapsedRealtime() - began < 1000)
        assertEquals(1, requests.get())
        io { NodeJsSpiderService.init(context, local, forceRefresh = true) }
        assertEquals("Explicit refresh must check the origin", 2, requests.get())
        NodeJsApiStore.setCacheDurationMinutes(local, 0)
        io { NodeJsSpiderService.stopWorker() }
        start(local)
        assertEquals("Disabled cache must check the origin", 3, requests.get())
    }

    @Test fun configWebviewRendersReactAndSavingRequiresConfirmation() {
        start(fixture("web"))
        compose.setContent { MaterialTheme { NodeWebviewScreen(NodeJsSpiderService.serverBaseUrl + "/website", null, {}) } }
        compose.waitForIdle()
        until { js("document.body.innerText.includes('fixture editor')") == "true" }
        js("setTimeout(function(){document.getElementById('save').click()},100);true")
        compose.waitUntil(timeoutMillis = 5000) {
            compose.onAllNodesWithText("确认保存测试配置？").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("确认保存测试配置？").assertExists()
        compose.onNodeWithText("确定").performClick()
        until { info().get("marker").asString == "web-saved" }
        io { NodeJsSpiderService.restart(context) }
        assertEquals("web-saved", info().get("marker").asString)
    }

    @Test fun nodeThreeDotCacheMenuMatchesPeekAndClearsOnlySelectedInterface() {
        val one = fixture("menu-one")
        val two = fixture("menu-two")
        val normal = "https://example.org/config.json"
        Hawk.put(HawkConfig.API_LINE_LIST, arrayListOf(
            HistoryHelper.buildApiLine("Node one", one),
            HistoryHelper.buildApiLine("Node two", two),
            HistoryHelper.buildApiLine("Regular", normal),
        ))
        start(two)
        request("/save", """{"marker":"two-menu-saved"}""")
        start(one)
        request("/save", """{"marker":"one-menu-saved"}""")
        lateinit var vm: ApiConfigViewModel
        instrumentation.runOnMainSync { vm = ApiConfigViewModel() }
        compose.setContent { MaterialTheme { ApiConfigScreen({}, {}, vm) } }
        compose.onAllNodesWithContentDescription("更多操作")[2].performClick()
        compose.onNodeWithText("Node.js 缓存设置").assertDoesNotExist()
        compose.onNodeWithText("复制链接").performClick()
        compose.onAllNodesWithContentDescription("更多操作")[1].performClick()
        compose.onNodeWithText("Node.js 缓存设置").performClick()
        assertEquals(0, NodeJsApiStore.cacheDurationMinutes(two))
        for (label in listOf("不缓存（每次启动检查远程 MD5）", "缓存 5 分钟", "缓存 15 分钟",
            "缓存 30 分钟", "缓存 1 小时", "缓存 6 小时", "缓存 1 天")) {
            compose.onNodeWithText(label).assertExists()
        }
        compose.onNodeWithText("缓存 15 分钟").performScrollTo().performClick()
        assertEquals(15, NodeJsApiStore.cacheDurationMinutes(two))
        assertEquals(0, NodeJsApiStore.cacheDurationMinutes(one))
        compose.onAllNodesWithContentDescription("更多操作")[1].performClick()
        compose.onNodeWithText("Node.js 缓存设置").performClick()
        compose.onNodeWithText("清空当前接口缓存").performScrollTo().performClick()
        compose.onNodeWithText("清空 Node.js 缓存？").assertExists()
        compose.onNodeWithText("取消").performClick()
        assertTrue(File(NodeJsApiStore.cacheDirFor(context, two), "index.js").exists())
        fun clear(index: Int) {
            compose.onAllNodesWithContentDescription("更多操作")[index].performClick()
            compose.onNodeWithText("Node.js 缓存设置").performClick()
            compose.onNodeWithText("清空当前接口缓存").performScrollTo().performClick()
            compose.onNodeWithText("清空").performClick()
        }
        clear(1)
        until { !File(NodeJsApiStore.cacheDirFor(context, two), "index.js").exists() }
        assertEquals("one-menu-saved", info().get("marker").asString)
        assertEquals(NodePhase.Ready, NodeJsSpiderService.state.value.phase)
        clear(0)
        until { NodeJsSpiderService.state.value.phase == NodePhase.Idle }
        until { !File(NodeJsApiStore.cacheDirFor(context, one), "index.js").exists() }
        assertEquals(0, io { NodeServiceManager.listServices() }.count { it.status == "running" })
        start(two)
        assertEquals("", info().get("marker").asString)
        start(one)
        assertEquals("", info().get("marker").asString)
    }

    @Test fun nodeTraditionalAndFailedSelectionsRemainConsistent() {
        val one = fixture("switch-one")
        val two = fixture("switch-two")
        val bad = File(root, "missing/index.js.md5").absolutePath
        sourceUrls += bad
        val traditional = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession) = newFixedLengthResponse(Response.Status.OK, "application/json",
                """{"sites":[{"key":"regular","name":"Regular","type":1,"api":"http://127.0.0.1/api"}]}""")
        }.also { it.start(); servers += it }
        val normal = "http://127.0.0.1:${traditional.listeningPort}/config.json"
        val urls = listOf(one, two, normal, bad)
        Hawk.put(HawkConfig.API_LINE_LIST, ArrayList(urls.map { HistoryHelper.buildApiLine(it, it) }))
        Hawk.put(HawkConfig.API_URL, "")
        lateinit var vm: ApiConfigViewModel
        instrumentation.runOnMainSync { vm = ApiConfigViewModel() }
        fun apply(url: String) {
            val latch = CountDownLatch(1)
            instrumentation.runOnMainSync { vm.apply(ApiLine(url, url, HistoryHelper.buildApiLine(url, url)), compose.activity) { latch.countDown() } }
            assertTrue("Selection did not complete: $url, ${vm.status.value}", latch.await(20, TimeUnit.SECONDS))
        }
        apply(one)
        val firstService = io { NodeServiceManager.listServices().single { it.workingDir == NodeJsApiStore.cacheDirFor(context, one).absolutePath } }
        apply(normal)
        assertEquals(NodePhase.Idle, NodeJsSpiderService.state.value.phase)
        assertFalse(ApiConfig.isNodeJsSource(ApiConfig.get().homeSourceBean))
        assertEquals("running", io { NodeServiceManager.serviceStatus(firstService.id) }!!.status)
        apply(one)
        assertEquals(firstService.startedAt, io { NodeServiceManager.serviceStatus(firstService.id) }!!.startedAt)
        apply(two)
        instrumentation.runOnMainSync { vm.apply(ApiLine(bad, bad, bad), compose.activity) {} }
        until(20_000) { vm.status.value is ApiStatus.Fail }
        assertEquals(two, Hawk.get(HawkConfig.API_URL, ""))
        assertEquals(two, NodeJsSpiderService.state.value.url)
        assertEquals(NodePhase.Ready, NodeJsSpiderService.state.value.phase)
        // Queue switches without waiting; the final selection must own all state.
        val done = CountDownLatch(3)
        instrumentation.runOnMainSync {
            for (url in listOf(normal, one, two)) vm.apply(ApiLine(url, url, url), compose.activity, force = true) { done.countDown() }
        }
        assertTrue(done.await(30, TimeUnit.SECONDS))
        assertEquals(two, Hawk.get(HawkConfig.API_URL, ""))
        assertEquals("switch-two", info().get("label").asString)
        assertEquals(2, io { NodeServiceManager.listServices() }.count { it.status == "running" })
    }

    @Test fun providedRealBundlesRenderAndKeepTheirOwnSavedSettings() {
        val sampleRoot = InstrumentationRegistry.getArguments().getString("nodeBundleRoot")
        assumeTrue("Pass -e nodeBundleRoot with the downloaded user test bundles", !sampleRoot.isNullOrEmpty())
        var webUrl by mutableStateOf<String?>(null)
        compose.setContent { MaterialTheme {
            webUrl?.let { url -> key(url) { NodeWebviewScreen(url, null, {}) } }
        } }
        val urls = mutableListOf<String>()
        for ((name, origin) in listOf("one" to "http://124.220.30.35:6688", "two" to "https://9280.kstore.vip")) {
            val source = File(sampleRoot, name)
            val dir = File(root, "real-$name").apply { mkdirs() }
            for (file in listOf("index.js", "index.config.js")) File(source, file).copyTo(File(dir, file))
            File(dir, "index.js.md5").writeText(digest(File(dir, "index.js").readBytes()))
            val url = File(dir, "index.js.md5").absolutePath.also { sourceUrls += it; urls += it }
            val runtime = NodeJsApiStore.cacheDirFor(context, url)
            File(runtime, "server_config.json").writeText("""{"url":"$origin","authorization":""}""")
            start(url)
            assertTrue(NodeJsSpiderService.state.value.siteCount > 0)
            android.util.Log.i("NodeIntegrationTest", "$name startup ${NodeJsSpiderService.state.value.perfMs}")
            val baseset = ApiConfig.get().sourceBeanList.first { it.key.contains("baseset") }
            fun spider(method: String, args: Map<String, Any?> = emptyMap()) = io {
                NodeJsSpiderService.callSpider(baseset.key, baseset.type, method, args, baseset.api, url)
            }
            fun itemTarget(data: JsonObject): String? = data.getAsJsonArray("list")?.firstNotNullOfOrNull {
                val item = it.asJsonObject
                NodeConfigNavigation.itemUrl(baseset.key,
                    item.get("vod_pic")?.asString.orEmpty(), item.get("vod_id")?.asString.orEmpty())
            }
            val home = spider("home", mapOf("filter" to false))
            val classes = home.getAsJsonArray("class")
            var target = classes?.firstNotNullOfOrNull {
                it.asJsonObject.get("type_name")?.asString?.takeIf { name -> name.startsWith("http") }
            } ?: itemTarget(home)
            if (target == null) {
                for (category in classes?.toList().orEmpty()) {
                    val id = category.asJsonObject.get("type_id").asString
                    target = itemTarget(spider("category", mapOf("id" to id, "page" to 1, "filter" to false, "filters" to emptyMap<String, String>())))
                    if (target != null) break
                }
            }
            assertNotNull("No Peek-style baseset route: $home", target)
            android.util.Log.i("NodeIntegrationTest", "$name config route $target")
            compose.runOnIdle { webUrl = target }
            compose.waitForIdle()
            try {
                until(20_000) { js("!!document.body && document.body.querySelectorAll('button,input,select,textarea,[role=button]').length>0") == "true" }
            } catch (error: AssertionError) {
                fail("$name config did not render: " + js("JSON.stringify({url:location.href,ready:document.readyState,title:document.title,body:document.body&&document.body.innerText.slice(0,500),react:typeof React,antd:typeof antd,scripts:Array.from(document.scripts).map(s=>s.src)})"))
            }
            android.util.Log.i("NodeIntegrationTest", "$name rendered " + js("JSON.stringify({title:document.title,textLength:document.body.innerText.length,controls:document.body.querySelectorAll('button,input,select,textarea,[role=button]').length})"))
            assertEquals("true", js("!document.body.innerText.includes('Internal Server Error')"))
            if (name == "two") {
                request("/website/api/credential/quark/cookie", """{"value":"koreplay-persistence-test"}""", "PUT")
                assertTrue(request("/website/api/db/json").contains("koreplay-persistence-test"))
            }
        }
        val running = io { NodeServiceManager.listServices().filter { it.status == "running" } }
        assertEquals(2, running.size)
        val beginSwitch = SystemClock.elapsedRealtime()
        start(urls[0])
        assertEquals(3006, NodeJsSpiderService.state.value.port)
        start(urls[1])
        assertEquals(9988, NodeJsSpiderService.state.value.port)
        val switchMs = SystemClock.elapsedRealtime() - beginSwitch
        android.util.Log.i("NodeIntegrationTest", "real bundles two resident switches ${switchMs}ms")
        assertTrue("Live real bundles must be reused", switchMs < 1000)
        for (service in running) assertEquals(service.startedAt, io { NodeServiceManager.serviceStatus(service.id) }!!.startedAt)
        assertTrue(request("/website/api/db/json").contains("koreplay-persistence-test"))
        io { NodeJsSpiderService.restart(context) }
        assertTrue(request("/website/api/db/json").contains("koreplay-persistence-test"))
    }
}
