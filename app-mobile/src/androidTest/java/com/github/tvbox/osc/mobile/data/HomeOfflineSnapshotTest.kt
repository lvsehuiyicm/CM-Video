package com.github.tvbox.osc.mobile.data

import android.app.Activity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.mobile.cache.CachePrefs
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.orhanobut.hawk.Hawk
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Exercises persisted snapshots through real HTTP failures and the public HomeViewModel actions. */
class HomeOfflineSnapshotTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val store = ViewModelStore()
    private val sourceField = ApiConfig::class.java.getDeclaredField("sourceBeanList").apply { isAccessible = true }
    private val homeField = ApiConfig::class.java.getDeclaredField("mHomeSource").apply { isAccessible = true }
    private val prefetchField = HomeSnapshotStore::class.java.getDeclaredField("prefetch").apply { isAccessible = true }
    private val startupField = HomeViewModel::class.java.getDeclaredField("startupRecorded").apply { isAccessible = true }
    private val preferences = linkedMapOf<String, Any?>()
    private lateinit var vm: HomeViewModel
    private lateinit var server: FixtureServer
    private lateinit var sourceKey: String
    private lateinit var apiUrl: String
    private lateinit var snapshotFile: File
    private lateinit var sources: MutableMap<String, SourceBean>
    private lateinit var savedSources: Map<String, SourceBean>
    private var savedHome: SourceBean? = null
    private var savedPrefetch: Any? = null
    private var savedStartupRecorded = false
    private var savedHomeInstant = true
    private var snapshotDirectoryExisted = false
    private var savedSnapshotFiles = emptyMap<String, SavedFile>()

    @Before fun setUp() {
        server = FixtureServer().apply { start(NanoHTTPD.SOCKET_READ_TIMEOUT, false) }
        val token = UUID.randomUUID().toString()
        sourceKey = "home-offline-test-$token"
        apiUrl = "http://127.0.0.1:${server.listeningPort}/config/$token"
        val snapshotDirectory = HomeSnapshotStore.dir()
        snapshotDirectoryExisted = snapshotDirectory.isDirectory
        // write() also trims old files. Preserve every existing snapshot, including its age.
        savedSnapshotFiles = snapshotDirectory.listFiles().orEmpty().filter { it.isFile }.associate {
            it.name to SavedFile(it.readBytes(), it.lastModified())
        }
        main {
            listOf(HawkConfig.API_URL, HawkConfig.HOME_API, HawkConfig.HOME_REC, "cmvideo_cache_home_instant").forEach {
                preferences[it] = Hawk.get<Any?>(it, null)
            }
            savedHomeInstant = CachePrefs.homeInstant
            savedPrefetch = prefetchField.get(null)
            savedStartupRecorded = startupField.getBoolean(null)
            startupField.setBoolean(null, true) // Tests must not replace the user's startup statistics.
            @Suppress("UNCHECKED_CAST")
            sources = sourceField.get(ApiConfig.get()) as MutableMap<String, SourceBean>
            savedSources = LinkedHashMap(sources)
            savedHome = homeField.get(ApiConfig.get()) as? SourceBean
            sources.clear()
            val source = SourceBean().apply {
                key = sourceKey
                name = "离线快照回归测试"
                type = 4
                api = "http://127.0.0.1:${server.listeningPort}/source"
                ext = ""
            }
            sources[sourceKey] = source
            homeField.set(ApiConfig.get(), source)
            Hawk.put(HawkConfig.API_URL, apiUrl)
            Hawk.put(HawkConfig.HOME_API, sourceKey)
            Hawk.put(HawkConfig.HOME_REC, 1)
            CachePrefs.homeInstant = true
        }
        HomeSnapshotStore.write(
            HomeSnapshotStore.Snapshot(
                apiUrl = apiUrl,
                sourceKey = sourceKey,
                sourceName = "离线快照回归测试",
                sourceStyle = "",
                apiLogo = "",
                savedAt = System.currentTimeMillis(),
                sorts = listOf(MovieSort.SortData("drama", "电视剧")),
                recommend = listOf(video("saved-recommend", "缓存推荐")),
                feeds = mapOf("drama" to HomeSnapshotStore.Feed(2, 20, listOf(video("saved-drama", "缓存剧集")))),
            ),
        )
        snapshotFile = File(snapshotDirectory, "${md5(apiUrl)}_${md5(sourceKey)}.json")
        assertTrue("The fixture must be persisted before a cold load", snapshotFile.isFile)
        main { vm = ViewModelProvider(store, ViewModelProvider.NewInstanceFactory())[HomeViewModel::class.java] }
    }

    @After fun tearDown() = runBlocking {
        val saveJob = if (::vm.isInitialized) withContext(Dispatchers.Main) { job("snapshotSaveJob") } else null
        main {
            saveJob?.cancel()
            store.clear()
            if (::sourceKey.isInitialized) {
                SourceViewModel().cancelHomeRequests(sourceKey)
                SourceViewModel.clearSortCache(sourceKey)
            }
        }
        saveJob?.join()
        if (::server.isInitialized) server.stop()
        if (::sources.isInitialized) main {
            sources.clear()
            sources.putAll(savedSources)
            homeField.set(ApiConfig.get(), savedHome)
            prefetchField.set(null, savedPrefetch)
            startupField.setBoolean(null, savedStartupRecorded)
            CachePrefs.homeInstant = savedHomeInstant
            preferences.forEach { (key, value) -> if (value == null) Hawk.delete(key) else Hawk.put(key, value) }
        }
        if (::apiUrl.isInitialized) {
            val directory = HomeSnapshotStore.dir()
            directory.listFiles().orEmpty().filter { it.name.startsWith("${md5(apiUrl)}_") }.forEach { it.delete() }
            savedSnapshotFiles.forEach { (name, saved) ->
                val file = File(directory, name)
                directory.mkdirs()
                file.writeBytes(saved.bytes)
                file.setLastModified(saved.modifiedAt)
            }
            if (!snapshotDirectoryExisted && directory.listFiles().isNullOrEmpty()) directory.delete()
        }
    }

    @Test fun failedHomeResponseKeepsPersistedItemsAndCategories() = runBlocking {
        val before = snapshotFile.readBytes()
        loadHome()

        assertTrue(server.requests.any { it.path == "/source" })
        assertCachedHomeVisible()
        assertEquals("首页暂未更新，已保留上次的内容", vm.actionMessage.value)
        assertArrayEquals(before, snapshotFile.readBytes())
    }

    @Test fun successfulHttpWithEmptyObjectKeepsExistingSnapshot() = runBlocking {
        val before = snapshotFile.readBytes()
        server.status = NanoHTTPD.Response.Status.OK
        server.body = "{}"

        loadHome()

        assertTrue(server.requests.any { it.path == "/source" })
        assertCachedHomeVisible()
        assertEquals("首页暂未更新，已保留上次的内容", vm.actionMessage.value)
        assertArrayEquals(before, snapshotFile.readBytes())
    }

    @Test fun failedHomeWithoutSnapshotReportsErrorInsteadOfEmptySuccess() = runBlocking {
        assertTrue("Remove only this test's uniquely named snapshot", snapshotFile.delete())

        loadHome()

        assertTrue(server.requests.any { it.path == "/source" })
        assertEquals(LoadPhase.Error, vm.state.value.phase)
        assertTrue(vm.state.value.message.isNotBlank())
        assertTrue(vm.state.value.items.isEmpty())
        assertFalse("A failed request must not create an empty snapshot", snapshotFile.exists())
    }

    @Test fun successfulCategoriesWithFailedRecommendationDetailsKeepOldRecommendation() = runBlocking {
        main { sources.getValue(sourceKey).type = 1 }
        server.reply = { request ->
            if (request.params["ac"] == "detail") {
                NanoHTTPD.Response.Status.SERVICE_UNAVAILABLE to "recommendation details unavailable"
            } else {
                NanoHTTPD.Response.Status.OK to
                    """{"class":[{"type_id":"drama","type_name":"电视剧"}],"list":[{"vod_id":"incomplete-recommend","vod_name":"尚未加载详情的推荐"}],"page":1,"pagecount":1}"""
            }
        }

        loadHome()
        withTimeout(8_000) { withContext(Dispatchers.Main) { job("snapshotSaveJob") }?.join() }

        assertTrue("The category request must succeed before detail loading", server.requests.any { it.params["ac"] == null })
        assertTrue("Exercise the separate home recommendation detail failure", server.requests.any { it.params["ac"] == "detail" })
        assertCachedHomeVisible()
        assertNull("Optional recommendation failure must not raise a homepage warning", vm.actionMessage.value)
        assertEquals(listOf("saved-recommend"), HomeSnapshotStore.read(apiUrl, sourceKey)?.recommend?.map { it.id })

        val beforeRefresh = snapshotFile.readBytes()
        val failedDetailsBefore = server.requests.count { it.params["ac"] == "detail" }
        main {
            vm.clearActionMessage()
            vm.refresh()
        }
        awaitRefresh()
        delay(1_800)

        assertTrue(server.requests.count { it.params["ac"] == "detail" } > failedDetailsBefore)
        assertCachedHomeVisible()
        assertEquals("精选刷新失败，已保留上次的内容", vm.actionMessage.value)
        assertArrayEquals("Failed recommendation details must not replace the saved recommendation", beforeRefresh, snapshotFile.readBytes())
    }

    @Test fun openingCachedCategoryWhileHomeIsLoadingDoesNotCancelHome() = runBlocking {
        val homeStarted = CountDownLatch(1)
        val releaseHome = CountDownLatch(1)
        server.reply = { request ->
            if (request.params["t"] == "drama") {
                NanoHTTPD.Response.Status.OK to """{"list":[{"vod_id":"fresh-episode","vod_name":"新剧集"}],"page":1,"pagecount":1}"""
            } else {
                homeStarted.countDown()
                check(releaseHome.await(10, TimeUnit.SECONDS))
                NanoHTTPD.Response.Status.OK to """{"class":[{"type_id":"drama","type_name":"电视剧"},{"type_id":"new","type_name":"新分类"}],"list":[]}"""
            }
        }
        try {
            main { vm.load(Activity()) }
            assertTrue(homeStarted.await(8, TimeUnit.SECONDS))
            main { vm.selectCategory("drama") }
            withTimeout(8_000) { vm.state.first { it.items.any { item -> item.id == "fresh-episode" } } }
        } finally {
            releaseHome.countDown()
        }
        withTimeout(8_000) { withContext(Dispatchers.Main) { requireNotNull(job("homeLoadJob")) }.join() }
        assertEquals(listOf("drama", "new"), vm.state.value.classes.map { it.id })
        assertEquals("drama", vm.state.value.selectedTypeId)
        assertNull(vm.actionMessage.value)
    }

    @Test fun categoryWithoutPageCountAppendsNewVideosAndRemembersItsEnd() = runBlocking {
        fun response(ids: IntRange): String {
            val entries = ids.joinToString(",") { """{"vod_id":"/voddetail/$it.html","vod_name":"剧集$it"}""" }
            return """{"list":[$entries],"parse":0,"jx":0}"""
        }
        server.reply = { request ->
            NanoHTTPD.Response.Status.OK to when (request.params["t"]) {
                "2" -> if (request.params["pg"] == "1") response(1..70) else response(70..72)
                "other" -> response(IntRange.EMPTY)
                else -> """{"class":[{"type_id":"2","type_name":"电视剧"},{"type_id":"other","type_name":"其他"}],"list":[]}"""
            }
        }
        loadHome()
        assertEquals(70, vm.state.value.items.size)
        assertEquals(2, vm.state.value.pageCount)
        main { vm.loadMore() }
        val second = withTimeout(8_000) { vm.state.first { it.page == 2 && !it.loadingMore } }
        assertEquals((1..72).map { "/voddetail/$it.html" }, second.items.map { it.id })
        assertEquals(3, second.pageCount)

        main { vm.loadMore() }
        val last = withTimeout(8_000) { vm.state.first { it.page == 3 && !it.loadingMore } }
        assertEquals(3, last.pageCount)
        assertEquals(second.items, last.items)
        main { vm.selectCategory("other") }
        withTimeout(8_000) { vm.state.first { it.listPhase == LoadPhase.Empty } }
        main { vm.selectCategory("2") }
        val reopened = withTimeout(8_000) { vm.state.first { it.page == 3 && it.listPhase == LoadPhase.Ready } }
        assertEquals(last.pageCount, reopened.pageCount)
        main { vm.loadMore() }
        assertEquals(listOf("1", "2", "3"), server.requests.filter { it.params["t"] == "2" }.map { it.params["pg"] })
    }

    @Test fun usableCategoriesWithoutRecommendationsLoadNormallyWithInstantStart() = runBlocking {
        server.reply = { request ->
            NanoHTTPD.Response.Status.OK to if (request.params["t"] == "drama") {
                """{"list":[{"vod_id":"fresh","vod_name":"剧集"}],"page":1,"pagecount":1}"""
            } else {
                """{"class":[{"type_id":"drama","type_name":"电视剧"}],"list":[]}"""
            }
        }
        loadHome()
        assertEquals(listOf("drama"), vm.state.value.classes.map { it.id })
        assertEquals(listOf("fresh"), vm.state.value.items.map { it.id })
        assertTrue(vm.state.value.recommend.isEmpty())
        assertNull(vm.actionMessage.value)
    }

    @Test fun backgroundCategoryFailureKeepsCachedItemsWithoutWarningUntilUserRefreshes() = runBlocking {
        val saved = requireNotNull(HomeSnapshotStore.read(apiUrl, sourceKey))
        HomeSnapshotStore.write(HomeSnapshotStore.Snapshot(
            apiUrl, sourceKey, saved.sourceName, saved.sourceStyle, saved.apiLogo,
            System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2), saved.sorts, emptyList(), saved.feeds,
        ))
        server.reply = { request ->
            if (request.params["t"] == "drama") NanoHTTPD.Response.Status.SERVICE_UNAVAILABLE to "category unavailable"
            else NanoHTTPD.Response.Status.OK to """{"class":[{"type_id":"drama","type_name":"电视剧"}],"list":[]}"""
        }
        loadHome()
        assertTrue(server.requests.any { it.params["t"] == "drama" })
        assertEquals(listOf("saved-drama"), vm.state.value.items.map { it.id })
        assertNull(vm.actionMessage.value)
        main { vm.refresh() }
        awaitRefresh()
        assertEquals("分类刷新失败，已保留上次的内容", vm.actionMessage.value)
        assertEquals(listOf("saved-drama"), vm.state.value.items.map { it.id })
    }

    @Test fun failedRecommendationRefreshDoesNotReplaceGoodDiskSnapshot() = runBlocking {
        loadHome()
        val before = snapshotFile.readBytes()
        val requestsBefore = server.requests.size

        main { vm.refresh() }
        awaitRefresh()
        // A bad refresh used to schedule a debounced write 1.5 seconds later.
        delay(1_800)

        assertTrue("Refresh must reach the real HTTP error path", server.requests.size > requestsBefore)
        assertCachedHomeVisible()
        assertArrayEquals("Failed refresh must not poison the next cold start", before, snapshotFile.readBytes())
        assertEquals(listOf("saved-recommend"), HomeSnapshotStore.read(apiUrl, sourceKey)?.recommend?.map { it.id })
    }

    @Test fun failedConfigurationInitializationKeepsColdStartSnapshot() = runBlocking {
        main {
            sources.clear()
            homeField.set(ApiConfig.get(), null)
        }
        loadHome()

        assertTrue("This must exercise configuration loading, not just source loading", server.requests.any { it.path.startsWith("/config/") })
        assertTrue(vm.configurationReady.value)
        assertCachedHomeVisible()
        assertNotNull(vm.actionMessage.value)
    }

    @Test fun offlineSectionsUseCachedFeedsAfterConfigurationIsReady() = runBlocking {
        loadHome()
        assertTrue(vm.configurationReady.value)

        main { vm.ensureSections() }
        withTimeout(8_000) { withContext(Dispatchers.Main) { job("sectionsJob") }?.join() }

        assertCachedHomeVisible()
        val section = vm.state.value.sections["drama"]
        assertNotNull("A persisted feed must also be available to section-based themes", section)
        assertEquals(LoadPhase.Ready, section?.phase)
        assertEquals(listOf("saved-drama"), section?.items?.map { it.id })
    }

    @Test fun successfulEmptyRecommendationCanStillReplaceOldRecommendation() = runBlocking {
        loadHome()
        // The JSON API publishes an explicit empty list without invoking a separate spider's
        // homeVideoContent callback, so this is an unambiguous successful empty response.
        main { sources.getValue(sourceKey).type = 1 }
        server.status = NanoHTTPD.Response.Status.OK
        server.body = """{"class":[{"type_id":"drama","type_name":"电视剧"}],"list":[],"page":1,"pagecount":1}"""

        main { vm.refresh() }
        awaitRefresh()
        withTimeout(8_000) { withContext(Dispatchers.Main) { job("snapshotSaveJob") }?.join() }

        assertEquals(LoadPhase.Ready, vm.state.value.phase)
        assertEquals(LoadPhase.Empty, vm.state.value.listPhase)
        assertTrue(vm.state.value.recommend.isEmpty())
        assertTrue(vm.state.value.items.isEmpty())
        assertTrue(requireNotNull(HomeSnapshotStore.read(apiUrl, sourceKey)).recommend.isEmpty())
    }

    private suspend fun loadHome() {
        // Regular HTTP configuration loading never needs Activity UI; do not launch the real app
        // activity, whose own HomeViewModel would race these isolated preferences and requests.
        main { vm.load(Activity()) }
        withTimeout(8_000) { withContext(Dispatchers.Main) { requireNotNull(job("homeLoadJob")) }.join() }
    }

    private suspend fun awaitRefresh() {
        withTimeout(8_000) { vm.state.first { !it.refreshing } }
    }

    private fun assertCachedHomeVisible() {
        val state = vm.state.value
        assertEquals(LoadPhase.Ready, state.phase)
        assertEquals(LoadPhase.Ready, state.listPhase)
        assertEquals(sourceKey, state.sourceKey)
        assertEquals(listOf(RECOMMEND_TYPE_ID, "drama"), state.classes.map { it.id })
        assertEquals(listOf("saved-recommend"), state.items.map { it.id })
        assertEquals(listOf("saved-recommend"), state.recommend.map { it.id })
        assertFalse(state.refreshing)
    }

    private fun job(name: String): Job? = HomeViewModel::class.java.getDeclaredField(name).run {
        isAccessible = true
        get(vm) as? Job
    }

    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun video(id: String, title: String) = Movie.Video().apply {
        this.id = id
        name = title
        sourceKey = this@HomeOfflineSnapshotTest.sourceKey
        pic = ""
    }

    private fun md5(value: String) = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private data class SavedFile(val bytes: ByteArray, val modifiedAt: Long)
    private data class Request(val path: String, val params: Map<String, String>)

    private class FixtureServer : NanoHTTPD("127.0.0.1", 0) {
        val requests = CopyOnWriteArrayList<Request>()
        @Volatile var status = Response.Status.SERVICE_UNAVAILABLE
        @Volatile var body = "offline fixture"
        @Volatile var reply: ((Request) -> Pair<Response.Status, String>)? = null

        override fun serve(session: IHTTPSession): Response {
            val request = Request(session.uri, session.parms.toMap())
            requests += request
            val response = reply?.invoke(request) ?: (status to body)
            return newFixedLengthResponse(response.first, "application/json; charset=utf-8", response.second)
        }
    }
}
