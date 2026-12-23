package com.github.tvbox.osc.mobile.data.push

import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.mobile.data.DetailViewModel
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.data.awaitNext
import com.github.tvbox.osc.mobile.ui.player.PlaybackPrefs
import com.github.tvbox.osc.viewmodel.SourceViewModel
import fi.iki.elonen.NanoHTTPD
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 本地 HTTP 解析源覆盖真实详情、播放和 push:// 重定向，不依赖外部站点。 */
class PushPlaybackTest {
    private val store = ViewModelStore()
    private lateinit var vm: DetailViewModel
    private lateinit var server: FixtureServer
    private lateinit var sources: MutableMap<String, SourceBean>
    private lateinit var savedSources: Map<String, SourceBean>
    private var savedHome: SourceBean? = null
    private var savedAutoPlay = false
    private val homeField = ApiConfig::class.java.getDeclaredField("mHomeSource").apply { isAccessible = true }

    @Before fun setUp() {
        server = FixtureServer().apply { start(NanoHTTPD.SOCKET_READ_TIMEOUT, false) }
        main {
            val field = ApiConfig::class.java.getDeclaredField("sourceBeanList").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            sources = field.get(ApiConfig.get()) as MutableMap<String, SourceBean>
            savedSources = LinkedHashMap(sources)
            savedHome = homeField.get(ApiConfig.get()) as? SourceBean
            sources.clear()
            homeField.set(ApiConfig.get(), null)
            savedAutoPlay = PlaybackPrefs.autoPlay
            PlaybackPrefs.autoPlay = false
            vm = ViewModelProvider(store, ViewModelProvider.NewInstanceFactory())[DetailViewModel::class.java]
        }
    }

    @After fun tearDown() {
        main {
            store.clear()
            PlaybackPrefs.autoPlay = savedAutoPlay
            sources.clear()
            sources.putAll(savedSources)
            homeField.set(ApiConfig.get(), savedHome)
        }
        server.stop()
    }

    @Test fun hiddenConfiguredPushSourceIsAvailableAndPreferredOverBuiltin() {
        val push = addSource("cloud-push", push = true).apply { hide = 1 }
        assertEquals(listOf("cloud-push"), ApiConfig.get().pushSourceBeanList.map { it.key })
        assertEquals(push, ApiConfig.get().pushSourceBean)
        addSource("push_agent")
        assertEquals("push_agent", ApiConfig.get().pushSourceBean.key)
        main { homeField.set(ApiConfig.get(), push) }
        assertEquals("push_agent", ApiConfig.get().pushSourceBean.key)
    }

    @Test fun configuredPushReceivesCompleteShareTextAndSuppliesPlaybackSource() = runBlocking {
        addSource("cloud-push", push = true)
        val share = "分享：测试影片 https://pan.example/share/abc 提取码 a1b2"
        server.reply = { request ->
            if (request.params.containsKey("play")) player("https://media.example/result.mp4")
            else detail("spider-internal-id", "正片\$cloud-episode", "配置线路")
        }
        open("cloud-push", share)
        await { vm.state.value.info != null }
        assertEquals(share, server.requests.first().params["ids"])
        assertEquals(share, vm.state.value.info?.id)
        assertEquals("cloud-push", vm.state.value.info?.sourceKey)
        assertEquals(listOf("配置线路"), vm.state.value.sources.map { it.flag })
        main { vm.play(0) }
        await { vm.state.value.inlinePlay != null }
        assertEquals("cloud-episode", server.requests.last().params["play"])
        assertEquals("https://media.example/result.mp4", vm.state.value.inlinePlay?.url)
    }

    @Test fun mixedRoutesKeepOrdinarySourceUntilPushedEpisodeIsSelected() = runBlocking {
        addSource("ordinary")
        addSource("cloud-push", push = true)
        val share = "https://pan.example/share/abc?token=a+b%2Fc"
        server.reply = { request ->
            when {
                request.params.containsKey("play") -> player("https://media.example/cloud.mp4")
                request.path == "/ordinary" -> detail("ordinary-id", "第一集\$ordinary-episode\$\$\$网盘\$push://" + Uri.encode(share), "普通\$\$\$网盘")
                else -> detail("push-id", "正片\$cloud-episode")
            }
        }
        open("ordinary", "ordinary-id")
        await { vm.state.value.sources.size == 2 }
        assertEquals("ordinary", vm.state.value.info?.sourceKey)
        assertTrue(server.requests.none { it.path == "/cloud-push" })
        main { vm.selectSource(1); vm.play(0) }
        await { vm.state.value.inlinePlay?.url == "https://media.example/cloud.mp4" }
        assertEquals("cloud-push", vm.state.value.info?.sourceKey)
        assertEquals(share, server.requests.first { it.path == "/cloud-push" && it.params.containsKey("ids") }.params["ids"])
        assertTrue(server.requests.none { it.path == "/ordinary" && it.params.containsKey("play") })
    }

    @Test fun missingPushSourcePlaysDirectUrlWithoutCorruptingSignedCharacters() = runBlocking {
        val url = "https://media.example/movie.mp4?token=a+b%2Fc\$d"
        open("push_agent", "push://$url")
        await { vm.state.value.info != null }
        assertEquals("push_fallback", vm.state.value.info?.sourceKey)
        assertEquals(listOf("直连", "嗅探"), vm.state.value.sources.map { it.flag })
        main { vm.play(0) }
        await { vm.state.value.inlinePlay != null }
        assertEquals(url, vm.state.value.inlinePlay?.url)
        assertTrue(server.requests.isEmpty())
    }

    @Test fun failedConfiguredPushFallsBackToDirectPlaybackWithCorrectSource() = runBlocking {
        addSource("cloud-push", push = true)
        server.reply = { "{\"list\":[]}" }
        val url = "https://media.example/movie.mp4"
        open("cloud-push", url)
        await { vm.state.value.info != null }
        assertEquals("push_fallback", vm.state.value.info?.sourceKey)
        main { vm.play(0) }
        await { vm.state.value.inlinePlay != null }
        assertEquals(url, vm.state.value.inlinePlay?.url)
        assertEquals(1, server.requests.size)
    }

    @Test fun builtinPhpPlaylistCompletesDetailAndPlaybackWithoutOptionalMetadata() = runBlocking {
        val url = "https://lanmeio.com/guanfang/%E7%88%B1%E5%A5%87%E8%89%BA/ts.php?m3u8=c71776b59bff0629242d9a3a63ff426b.m3u8"
        open("push_agent", url)
        await { vm.state.value.info != null || vm.state.value.phase == LoadPhase.Error }
        assertEquals(LoadPhase.Ready, vm.state.value.phase)
        assertEquals("push_fallback", vm.state.value.info?.sourceKey)
        assertEquals(listOf("直连", "嗅探"), vm.state.value.sources.map { it.flag })
        main { vm.play(0) }
        await { vm.state.value.inlinePlay != null || vm.state.value.message.isNotEmpty() }
        assertEquals(url, vm.state.value.inlinePlay?.url)
        assertTrue(server.requests.isEmpty())
    }

    @Test fun pushDescriptionWithoutPlaybackRoutesFallsBackToBuiltinPhpPlayback() = runBlocking {
        addSource("push_agent")
        server.reply = {
            JSONObject().put("list", JSONArray().put(JSONObject()
                .put("vod_id", "notice").put("vod_name", "当前推送源不支持此地址")
                .put("vod_content", "请选择其他播放方式"))).toString()
        }
        val url = "https://lanmeio.com/guanfang/%E7%88%B1%E5%A5%87%E8%89%BA/ts.php?m3u8=c71776b59bff0629242d9a3a63ff426b.m3u8"
        open("push_agent", url)
        await { vm.state.value.info != null || vm.state.value.phase == LoadPhase.Error }
        assertEquals(LoadPhase.Ready, vm.state.value.phase)
        assertEquals("push_fallback", vm.state.value.info?.sourceKey)
        main { vm.play(0) }
        await { vm.state.value.inlinePlay != null || vm.state.value.message.isNotEmpty() }
        assertEquals(url, vm.state.value.inlinePlay?.url)
        assertEquals(1, server.requests.size)
    }

    @Test fun emptyPushResponseFallsBackForHttpUrlWithoutMediaExtension() = runBlocking {
        addSource("push_agent")
        server.reply = { "{\"list\":[]}" }
        val url = "https://media.example/watch?id=123"
        open("push_agent", url)
        await { vm.state.value.info != null || vm.state.value.phase == LoadPhase.Error }
        assertEquals(LoadPhase.Ready, vm.state.value.phase)
        assertEquals("push_fallback", vm.state.value.info?.sourceKey)
        assertEquals(listOf("嗅探", "直连"), vm.state.value.sources.map { it.flag })
        assertEquals(url, vm.state.value.currentSource?.episodes?.single()?.url)
    }

    @Test fun emptyPushResponseFallsBackForShareTextContainingHttpUrl() = runBlocking {
        addSource("push_agent")
        server.reply = { "{\"list\":[]}" }
        val url = "https://media.example/shared.mp4?token=a+b%2Fc"
        val share = "推荐视频：$url 看这个视频"
        open("push_agent", share)
        await { vm.state.value.info != null || vm.state.value.phase == LoadPhase.Error }
        assertEquals(LoadPhase.Ready, vm.state.value.phase)
        assertEquals("push_fallback", vm.state.value.info?.sourceKey)
        assertEquals(share, server.requests.single().params["ids"])
        assertEquals(listOf("直连", "嗅探"), vm.state.value.sources.map { it.flag })
        assertTrue(vm.state.value.sources.all { it.episodes.single().url == url })
    }

    @Test fun builtinAcceptsShareTextAndNamedMultilineUrls() = runBlocking {
        val first = "https://media.example/one.mp4?key=a\$b"
        val second = "https://media.example/two.m3u8"
        open("push_fallback", "推荐视频：$first 看这个视频\n第二集\$$second，推荐观看")
        await { vm.state.value.sources.isNotEmpty() }
        assertEquals(listOf("直连", "嗅探"), vm.state.value.sources.map { it.flag })
        val episodes = vm.state.value.sources.first().episodes
        assertEquals(listOf(first, second), episodes.map { it.url })
        assertEquals("第二集", episodes[1].name)
        assertTrue(vm.state.value.sources.all { it.episodes.map { episode -> episode.url } == listOf(first, second) })
    }

    @Test fun builtinExplicitRoutesOverrideAutomaticUrlDetection() = runBlocking {
        val webUrl = "https://media.example/watch?id=123"
        val mediaUrl = "https://media.example/playlist.m3u8?token=a+b%2Fc"
        val direct = builtinPlay("直连", webUrl)
        assertEquals(0, direct.getInt("parse"))
        assertEquals("直连", direct.getString("flag"))
        assertEquals(webUrl, direct.getString("url"))
        val sniff = builtinPlay("嗅探", mediaUrl)
        assertEquals(1, sniff.getInt("parse"))
        assertEquals("嗅探", sniff.getString("flag"))
        assertEquals(mediaUrl, sniff.getString("url"))
    }

    @Test fun legacyPushRouteKeepsAutomaticUrlDetection() = runBlocking {
        assertEquals(0, builtinPlay("推送", "https://media.example/playlist.m3u8").getInt("parse"))
        assertEquals(1, builtinPlay("推送", "https://media.example/watch?id=123").getInt("parse"))
    }

    @Test fun builtinRoutesPreserveSignedUrlAndEmbeddedHeaders() = runBlocking {
        val url = "https://media.example/playlist.m3u8?token=a+b%2Fc\$d"
        val header = JSONObject().put("Referer", "https://media.example/watch?id=123")
            .put("User-Agent", "Push Test/1.0")
        val input = "$url@Headers=${Uri.encode(header.toString())}@"
        for (flag in listOf("直连", "嗅探")) {
            val result = builtinPlay(flag, input)
            assertEquals(url, result.getString("url"))
            assertEquals(input, result.getString("key"))
            assertEquals(header.getString("Referer"), result.getJSONObject("header").getString("Referer"))
            assertEquals(header.getString("User-Agent"), result.getJSONObject("header").getString("User-Agent"))
        }
    }

    @Test fun switchingBuiltinModeCreatesNewPlaybackRequestForSameUrl() = runBlocking {
        val url = "http://127.0.0.1:${server.listeningPort}/playlist.m3u8"
        server.contentType = "application/vnd.apple.mpegurl"
        server.reply = { "#EXTM3U\n#EXT-X-VERSION:3\n#EXTINF:1,\nsegment.ts\n#EXT-X-ENDLIST\n" }
        open("push_fallback", url)
        await { vm.state.value.sources.size == 2 }
        main { vm.selectSource(0); vm.play(0) }
        await { vm.state.value.inlinePlay != null }
        val direct = requireNotNull(vm.state.value.inlinePlay)
        main { vm.selectSource(1) }
        await { vm.state.value.inlinePlay?.requestId?.let { it > direct.requestId } == true }
        val sniff = requireNotNull(vm.state.value.inlinePlay)
        assertEquals(url, direct.url)
        assertEquals(url, sniff.url)
        assertNotEquals(direct, sniff)
        assertTrue(server.requests.any { it.path == "/playlist.m3u8" })
    }

    @Test fun malformedPushEncodingProducesAnErrorInsteadOfThrowing() = runBlocking {
        open("push_agent", "push://b64:A")
        await { vm.state.value.phase == LoadPhase.Error }
        assertTrue(vm.state.value.message.contains("编码"))
        assertFalse(vm.state.value.resolving)
    }

    @Test fun playerPushRedirectToSameTargetStopsWithoutASecondRequest() = runBlocking {
        addSource("cloud-push", push = true)
        val target = "https://pan.example/share/cycle"
        server.reply = { request ->
            if (request.params.containsKey("play")) player("push://$target")
            else detail("push-id", "正片\$cloud-episode")
        }
        open("cloud-push", target)
        await { vm.state.value.info != null }
        main { vm.play(0) }
        await { vm.state.value.message.contains("循环") }
        assertFalse(vm.state.value.resolving)
        assertEquals(1, server.requests.count { it.params.containsKey("ids") })
    }

    @Test fun switchingSourceCancelsPendingPlaybackAndIgnoresItsLateReply() = runBlocking {
        addSource("ordinary")
        server.reply = { request ->
            when (request.params["play"]) {
                "slow" -> {
                    Thread.sleep(1_500)
                    player("https://media.example/old.mp4")
                }
                "fast" -> player("https://media.example/new.mp4")
                else -> detail("ordinary-id", "旧线路\$slow\$\$\$新线路\$fast", "旧\$\$\$新")
            }
        }
        open("ordinary", "ordinary-id")
        await { vm.state.value.sources.size == 2 }
        main { vm.play(0) }
        await { server.requests.any { it.params["play"] == "slow" } }
        main { vm.selectSource(1); vm.play(0) }
        await { vm.state.value.inlinePlay?.url == "https://media.example/new.mp4" }
        delay(1_700)
        assertEquals("https://media.example/new.mp4", vm.state.value.inlinePlay?.url)
        assertFalse(vm.state.value.resolving)
    }

    private fun addSource(key: String, push: Boolean = false) = SourceBean().apply {
        this.key = key
        name = key
        type = 4
        api = "http://127.0.0.1:${server.listeningPort}/$key"
        setPush(if (push) 1 else 0)
    }.also { main { sources[key] = it } }

    private fun open(sourceKey: String, id: String) = main {
        vm.open(VodItem(id, "推送测试", "", "", 0, "", "", sourceKey, ""), sourceKey, {}, {})
    }

    private suspend fun builtinPlay(flag: String, url: String): JSONObject = withTimeout(8_000) {
        withContext(Dispatchers.Main.immediate) {
            val source = SourceViewModel().apply { setResolvePushDetails(false) }
            val response = async(start = CoroutineStart.UNDISPATCHED) { source.playResult.awaitNext() }
            source.getPlay("push_fallback", flag, "progress", url, "subtitle")
            requireNotNull(response.await())
        }
    }

    private suspend fun await(condition: () -> Boolean) = withTimeout(8_000) {
        while (!condition()) delay(20)
    }

    private fun main(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)

    private fun detail(id: String, episodes: String, flags: String = "推送") = JSONObject().put("list", JSONArray().put(
        JSONObject().put("vod_id", id).put("vod_name", "推送测试")
            .put("vod_play_from", flags).put("vod_play_url", episodes),
    )).toString()

    private fun player(url: String) = JSONObject().put("url", url).put("parse", 0).toString()

    private data class Request(val path: String, val params: Map<String, String>)

    private class FixtureServer : NanoHTTPD("127.0.0.1", 0) {
        val requests = CopyOnWriteArrayList<Request>()
        @Volatile var reply: (Request) -> String = { "{\"list\":[]}" }
        @Volatile var contentType = "application/json; charset=utf-8"
        override fun serve(session: IHTTPSession): Response {
            val request = Request(session.uri, session.parms.toMap())
            requests += request
            return newFixedLengthResponse(Response.Status.OK, contentType, reply(request))
        }
    }
}
