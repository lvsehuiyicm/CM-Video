package com.github.tvbox.osc.mobile.ui.detail

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.mobile.data.DetailViewModel
import com.orhanobut.hawk.Hawk
import com.github.tvbox.osc.mobile.data.EpisodeDisplayMode
import com.github.tvbox.osc.mobile.data.VodItem
import com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig
import com.github.tvbox.osc.mobile.ui.theme.UiStyle
import com.github.tvbox.osc.viewmodel.SourceViewModel
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** 本地 HTTP 站源经过真实 SourceViewModel/解析器，再由 DetailViewModel 驱动页面。 */
class DetailDataTest {
    @get:Rule val compose = createComposeRule()
    private val store = ViewModelStore()
    private val style = mutableStateOf(UiStyle.CLASSIC)
    private lateinit var vm: DetailViewModel
    private lateinit var server: FixtureServer
    private lateinit var sourceKey: String
    private lateinit var sources: MutableMap<String, SourceBean>

    private var previousEpisodeMode: String? = null
    private val pickedEpisodes = mutableListOf<Int>()

    @Before fun setUp() {
        previousEpisodeMode = Hawk.get<String?>("detailEpisodeDisplayMode", null)
        Hawk.put("detailEpisodeDisplayMode", EpisodeDisplayMode.SHORT.name)
        server = FixtureServer()
        sourceKey = "detail-data-test-${server.port}"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val field = ApiConfig::class.java.getDeclaredField("sourceBeanList").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            sources = field.get(ApiConfig.get()) as MutableMap<String, SourceBean>
            sources[sourceKey] = SourceBean().apply {
                key = sourceKey
                name = "详情测试站源"
                type = 4
                api = "http://127.0.0.1:${server.port}/api"
                ext = ""
            }
            vm = ViewModelProvider(store, ViewModelProvider.NewInstanceFactory())[DetailViewModel::class.java]
        }
    }

    @After fun tearDown() {
        previousEpisodeMode?.let { Hawk.put("detailEpisodeDisplayMode", it) } ?: Hawk.delete("detailEpisodeDisplayMode")
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            store.clear()
            sources.remove(sourceKey)
            SourceViewModel.clearSortCache(sourceKey)
        }
        server.close()
    }

    private fun show() {
        compose.setContent {
            val state by vm.state.collectAsState()
            MaterialTheme {
                CompositionLocalProvider(LocalThemeConfig provides LocalThemeConfig.current.copy(uiStyle = style.value)) {
                    DetailScreen(
                        state = state, showKey = sourceKey, onBack = {}, onRetry = vm::retry,
                        onSelectSource = vm::selectSource, onSelectEpisode = vm::selectEpisode,
                        onPlay = { pickedEpisodes += it }, onToggleReversed = vm::toggleReversed,
                        onToggleEpisodeLayout = vm::toggleEpisodeLayout,
                        onToggleSummary = vm::toggleSummary,
                        onLoadRecommend = vm::loadRecommend, onQuickSearch = vm::quickSearchMulti,
                        onOpenItem = {},
                    )
                }
            }
        }
        compose.runOnIdle {
            vm.open(VodItem("self", "测试片名", "", "", 2026, "电视剧", "中国", sourceKey, ""), "详情测试站源", onReady = {}, onError = {})
        }
        compose.waitUntil(8_000) { !vm.state.value.detailLoading && vm.state.value.info?.content == "完整简介" }
    }

    @Test fun missingCategoryUsesHomeRecommendationAndExcludesSelf() {
        server.reply = { uri ->
            if (uri.getQueryParameter("ids") != null) payload(vod("self", "测试片名"))
            else JSONObject(payload(vod("self", "测试片名"), vod("rec", "首页推荐影片")))
                .put("class", JSONArray().put(JSONObject().put("type_id", "drama").put("type_name", "电视剧"))).toString()
        }
        show()
        compose.onNodeWithTag("detailTab3").performClick()
        compose.waitUntil(8_000) { vm.state.value.recommend.isNotEmpty() }
        assertFalse(vm.state.value.recommendLoading)
        assertEquals(listOf("rec"), vm.state.value.recommend.map { it.id })
        compose.onNodeWithText("首页推荐影片").assertIsDisplayed()
        assertTrue(server.requests.none { it.getQueryParameter("t") == "0" || it.getQueryParameter("t") == "self" })
    }

    @Test fun emptyHomeFallsBackToActualStringCategory() {
        server.reply = { uri ->
            when {
                uri.getQueryParameter("ids") != null -> payload(vod("self", "测试片名"))
                uri.getQueryParameter("t") == "drama-list" -> payload(vod("category-rec", "分类推荐影片"))
                else -> JSONObject(payload()).put("class", JSONArray().put(
                    JSONObject().put("type_id", "drama-list").put("type_name", "电视剧"),
                )).toString()
            }
        }
        show()
        compose.onNodeWithTag("detailTab3").performClick()
        compose.waitUntil(8_000) { vm.state.value.recommend.isNotEmpty() }
        compose.onNodeWithText("分类推荐影片").assertIsDisplayed()
        assertTrue(server.requests.any { it.getQueryParameter("t") == "drama-list" })
    }

    @Test fun successfulQuickSearchReachesLiveDataAndPosterGrid() {
        server.reply = { uri ->
            if (uri.getQueryParameter("wd") != null) payload(vod("search", "快搜结果影片"))
            else payload(vod("self", "测试片名"))
        }
        show()
        compose.onNodeWithTag("detailTab4").performClick()
        compose.waitUntil(8_000) { vm.state.value.searchResults.isNotEmpty() }
        assertFalse(vm.state.value.searchLoading)
        compose.onNodeWithText("快搜结果影片").assertIsDisplayed()
        assertTrue(server.requests.any { it.getQueryParameter("quick") == "true" })
        assertTrue(server.requests.none { it.getQueryParameter("quick") == "false" })
    }

    @Test fun emptyQuickSearchFallsBackToFullSearchWithCorrectChineseKeyword() {
        server.reply = { uri ->
            when {
                uri.getQueryParameter("quick") == "true" -> payload()
                uri.getQueryParameter("quick") == "false" -> payload(vod("full", "完整搜索结果"))
                else -> payload(vod("self", "测试片名"))
            }
        }
        show()
        compose.onNodeWithTag("detailTab4").performClick()
        compose.waitUntil(8_000) { vm.state.value.searchResults.isNotEmpty() }
        compose.onNodeWithText("完整搜索结果").assertIsDisplayed()
        val searches = server.requests.filter { it.getQueryParameter("wd") != null }
        assertEquals(listOf("true", "false"), searches.map { it.getQueryParameter("quick") })
        assertTrue(searches.all { it.getQueryParameter("wd") == "测试片名" })
    }

    @Test fun episodeButtonTogglesShortAndSourceNames() {
        server.reply = { payload(vod("self", "测试片名").put("vod_play_from", "线路")
            .put("vod_play_url", "档案 S01E01 4K$one#档案 S01E02 4K$two")) }
        show()
        compose.onNodeWithText("第1集").assertIsDisplayed()
        compose.onNodeWithContentDescription("切换为源集名").performClick()
        compose.onNodeWithText("档案 S01E01 4K").assertIsDisplayed()
        compose.onNodeWithContentDescription("切换为短集名").performClick()
        compose.onNodeWithText("第1集").assertIsDisplayed()
    }

    private fun vod(id: String, title: String) = JSONObject().put("vod_id", id).put("vod_name", title)
        .put("vod_content", "完整简介").put("type_name", "电视剧")
        .put("vod_actor", "演员").put("vod_director", "导演").put("vod_year", "2026")

    private fun payload(vararg videos: JSONObject) = JSONObject().put("list", JSONArray(videos.toList()))
        .put("page", 1).put("pagecount", 1).toString()

    private class FixtureServer : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val workers = Executors.newCachedThreadPool()
        val port get() = socket.localPort
        val requests = CopyOnWriteArrayList<Uri>()
        @Volatile var reply: (Uri) -> String = { "{\"list\":[]}" }
        private val acceptor = thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: Exception) { break }
                workers.execute {
                    client.use {
                        it.soTimeout = 5_000
                        val reader = it.getInputStream().bufferedReader()
                        val target = reader.readLine().split(' ')[1]
                        while (!reader.readLine().isNullOrEmpty()) { /* headers */ }
                        val uri = Uri.parse("http://127.0.0.1$target")
                        requests += uri
                        val bytes = reply(uri).toByteArray(Charsets.UTF_8)
                        val output = it.getOutputStream()
                        output.write("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        output.write(bytes)
                        output.flush()
                    }
                }
            }
        }
        override fun close() {
            socket.close()
            workers.shutdownNow()
            acceptor.join(1_000)
        }
    }
}
