package com.github.tvbox.osc.mobile.node

import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.google.gson.Gson
import com.orhanobut.hawk.Hawk
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Invoke prepare, kill/launch the app, verify, then restore for a real process restart. */
class NodeColdLaunchTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root get() = File(context.filesDir, "node-cold-launch-verification")
    private val saved get() = File(root, "original-selection.json")
    private val url get() = File(root, "source/index.js.md5").absolutePath
    data class Original(val url: String, val home: String, val lines: ArrayList<String>)

    @Test fun prepare() {
        val source = InstrumentationRegistry.getArguments().getString("nodeBundleRoot")
        assumeTrue(!source.isNullOrEmpty())
        root.mkdirs()
        assertFalse("Previous verification must be restored first", saved.exists())
        saved.writeText(Gson().toJson(Original(Hawk.get(HawkConfig.API_URL, ""),
            Hawk.get(HawkConfig.HOME_API, ""), Hawk.get(HawkConfig.API_LINE_LIST, arrayListOf()))))
        runBlocking(Dispatchers.IO) { NodeJsSpiderService.stop() }
        val input = File(source, "two")
        val target = File(root, "source").apply { mkdirs() }
        for (name in listOf("index.js", "index.config.js")) File(input, name).copyTo(File(target, name), overwrite = true)
        val md5 = MessageDigest.getInstance("MD5").digest(File(target, "index.js").readBytes()).joinToString("") { "%02x".format(it) }
        File(url).writeText(md5)
        Hawk.put(HawkConfig.API_LINE_LIST, arrayListOf(HistoryHelper.buildApiLine("Cold launch verification", url)))
        Hawk.put(HawkConfig.API_URL, url)
        Hawk.put(HawkConfig.HOME_API, "nodejs_baseset")
        NodeJsApiStore.setActive(url)
        NodeJsApiStore.setCacheDurationMinutes(url, 15)
        File(NodeJsApiStore.cacheDirFor(context, url), "server_config.json")
            .writeText("""{"url":"https://9280.kstore.vip","authorization":""}""")
    }

    @Test fun verify() {
        assertTrue(saved.exists())
        runBlocking(Dispatchers.IO) { NodeJsSpiderService.fetchAndMergeSites(context) }
        assertEquals(url, Hawk.get(HawkConfig.API_URL, ""))
        assertEquals("nodejs_baseset", ApiConfig.get().homeSourceBean.key)
        assertEquals(9988, NodeJsSpiderService.state.value.port)
        android.util.Log.i("NodeColdLaunchTest", "cold ready ${NodeJsSpiderService.state.value.perfMs}")
        val log = File(NodeJsApiStore.cacheDirFor(context, url), "service.log")
        log.readLines().filter { it.contains("[RunBundle]") || it.contains("[BundleCodeCache]") || it.contains("[StartupHttpCache]") }.takeLast(12).forEach {
            android.util.Log.i("NodeColdLaunchTest", it)
        }
        val cache = File(NodeJsApiStore.cacheDirFor(context, url), ".compile_cache")
        val deadline = android.os.SystemClock.elapsedRealtime() + 3000
        while (!cache.walkTopDown().any { it.isFile && it.length() > 1000 } &&
            android.os.SystemClock.elapsedRealtime() < deadline) Thread.sleep(40)
        assertTrue("Compile cache must be written after startup while the worker stays alive",
            cache.walkTopDown().any { it.isFile && it.length() > 1000 })
    }

    @Test fun restore() {
        if (!saved.exists()) return
        runBlocking(Dispatchers.IO) { NodeJsSpiderService.stop() }
        val original = Gson().fromJson(saved.readText(), Original::class.java)
        Hawk.put(HawkConfig.API_URL, original.url)
        Hawk.put(HawkConfig.HOME_API, original.home)
        Hawk.put(HawkConfig.API_LINE_LIST, original.lines)
        Hawk.delete("api_home_${NodeJsApiStore.md5(url)}")
        NodeJsApiStore.cacheDirFor(context, url).deleteRecursively()
        NodeProfileStore.clear(context, url)
        NodeJsApiStore.setCacheDurationMinutes(url, 0)
        root.deleteRecursively()
        if (NodeJsApiStore.isNodeUrl(original.url)) NodeJsApiStore.setActive(original.url) else NodeJsApiStore.clearActive()
    }
}
