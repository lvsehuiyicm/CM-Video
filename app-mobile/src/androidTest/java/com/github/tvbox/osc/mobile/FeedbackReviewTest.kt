package com.github.tvbox.osc.mobile

import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.mobile.data.LibraryViewModel
import com.github.tvbox.osc.mobile.data.LocalScriptSourceStore
import com.github.tvbox.osc.mobile.data.live.*
import com.github.tvbox.osc.mobile.ui.library.HistoryScreen
import com.github.tvbox.osc.mobile.ui.live.ChannelBrowser
import com.github.tvbox.osc.mobile.ui.live.DarkPalette
import com.github.tvbox.osc.mobile.ui.local.LocalConfig
import com.orhanobut.hawk.Hawk
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class FeedbackReviewTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun sequentialPythonImportsKeepBothSourcesAndUpdateOnlyTheReselectedFile() {
        val root = File(context.cacheDir, "sources-${UUID.randomUUID()}")
        val filename = "review-${UUID.randomUUID()}.py"
        val first = File(root, "a/$filename")
        val second = File(root, "b/$filename")
        try {
            for ((index, file) in listOf(first, second).withIndex()) {
                file.parentFile!!.mkdirs()
                file.writeText("# source $index")
                assertEquals(1, LocalScriptSourceStore.importUris(context, listOf(Uri.fromFile(file))))
            }
            val rows = LocalScriptSourceStore.records().filter { File(it.path).name.startsWith(filename.removeSuffix(".py")) }
            assertEquals(2, rows.size)
            assertEquals(2, rows.map { it.key }.toSet().size)
            first.writeText("# updated")
            assertEquals(1, LocalScriptSourceStore.importFiles(listOf(first)))
            assertEquals(listOf("# updated", "# source 1"), rows.map { File(it.path).readText() })
            val catalog = JSONObject(requireNotNull(LocalConfig.fromApi(LocalScriptSourceStore.aggregateApi())).readText()).getJSONArray("sites")
            assertEquals(rows.map { it.key }.toSet(), (0 until catalog.length()).map { catalog.getJSONObject(it).getString("key") }.filter { k -> k in rows.map { it.key } }.toSet())
            assertEquals(2, LocalScriptSourceStore.records().count { File(it.path).name.startsWith(filename.removeSuffix(".py")) })
        } finally {
            LocalScriptSourceStore.records().filter { File(it.path).name.startsWith(filename.removeSuffix(".py")) }.forEach { LocalScriptSourceStore.deleteRecord(it.id) }
            root.deleteRecursively()
        }
    }

    @Test fun favoritesPersistAndLockedGroupsStayHiddenUntilUnlocked() {
        val vm = LiveViewModel()
        val entry = LiveConfigEntry("test", "测试", "review-${UUID.randomUUID()}")
        val channels = listOf("普通台", "付费台").map { LiveChannel(it, 0, "", listOf("http://127.0.0.1/test"), emptyList(), emptyMap(), "", null, 0) }
        val groups = listOf(LiveGroup("公开", "", channels.take(1)), LiveGroup("加密", "123", channels.drop(1)))
        val result = LiveLoadResult(groups, null, null, emptyList(), 0)
        val apply = LiveViewModel::class.java.getDeclaredMethod("apply", LiveConfigEntry::class.java, LiveLoadResult::class.java).apply { isAccessible = true }
        val originalChannel = Hawk.get<String>(com.github.tvbox.osc.util.HawkConfig.LIVE_CHANNEL, "")
        try {
            compose.runOnUiThread { apply.invoke(vm, entry, result) }
            compose.setContent { MaterialTheme { ChannelBrowser(vm.state.collectAsState().value, DarkPalette, vm::browseGroup, vm::selectChannel, vm::toggleFavorite) } }
            compose.onNodeWithContentDescription("收藏普通台").performClick()
            compose.runOnIdle { assertTrue(vm.unlock(1, "123")); vm.toggleFavorite(1, 0); apply.invoke(vm, entry, result) }
            compose.onNodeWithText("我的收藏").performClick()
            compose.onNodeWithText("普通台").assertIsDisplayed()
            compose.onNodeWithText("付费台").assertDoesNotExist()
            compose.runOnIdle { assertTrue(vm.unlock(1, "123")); vm.browseGroup(FAVORITES_GROUP) }
            compose.onNodeWithText("付费台").performClick()
            compose.runOnIdle { assertEquals("付费台", vm.state.value.channel?.name); assertEquals(FAVORITES_GROUP, vm.state.value.browseGroup) }
            compose.onNodeWithContentDescription("取消收藏付费台").performClick()
            compose.onNodeWithText("付费台").assertDoesNotExist()
            compose.runOnIdle { assertEquals("付费台", vm.state.value.channel?.name) }
        } finally { Hawk.delete(vm.state.value.favoriteStoreKey); Hawk.put(com.github.tvbox.osc.util.HawkConfig.LIVE_CHANNEL, originalChannel) }
    }

    @Test fun portraitHistoryCarouselKeepsActionRowAndFollowingContentAtTheSamePosition() {
        val source = "review-${UUID.randomUUID()}"
        val first = VodInfo().apply { id = "progress"; name = "带有很长片名以及多项资料的历史回归验证影片示例"; year = 2026; watchedEpisodeName = "第一集"; playPosition = 9000; totalDuration = 100000 }
        val second = VodInfo().apply { id = "plain"; name = "短片" }
        try {
            RoomDataManger.insertVodRecord(source, first)
            RoomDataManger.insertVodRecord(source, second)
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            compose.mainClock.autoAdvance = false
            compose.setContent { MaterialTheme { HistoryScreen(ViewModelProvider(compose.activity)[LibraryViewModel::class.java], {}, {}) } }
            compose.waitUntil(8000) { compose.mainClock.advanceTimeBy(32); compose.onAllNodesWithText("继续播放").fetchSemanticsNodes().isNotEmpty() }
            compose.mainClock.advanceTimeBy(600)
            val anchor = compose.onNode(hasText("继续播放") or hasText("再看一遍"))
            val before = anchor.fetchSemanticsNode().positionInRoot.y
            compose.mainClock.advanceTimeBy(9200)
            compose.onNodeWithText("再看一遍").assertExists()
            val after = anchor.fetchSemanticsNode().positionInRoot.y
            assertEquals("Changing slide metadata must not move the action row", before, after, 1f)
        } finally {
            RoomDataManger.deleteVodRecord(source, first)
            RoomDataManger.deleteVodRecord(source, second)
        }
    }
}
