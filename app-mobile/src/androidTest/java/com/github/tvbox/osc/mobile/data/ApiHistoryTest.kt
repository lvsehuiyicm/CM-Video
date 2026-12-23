package com.github.tvbox.osc.mobile.data

import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import java.util.UUID
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiHistoryTest {
    @Test fun switchingInterfacesIsolatesListResumeDeleteAndClear() {
        val id = UUID.randomUUID().toString()
        val a = "https://example.test/$id/a"
        val b = "https://example.test/$id/b"
        val dao = AppDataManager.get().vodRecordDao
        val oldApi = Hawk.get<String?>(HawkConfig.API_URL, null)
        val oldMerge = Hawk.get<Boolean?>(HawkConfig.HISTORY_MERGE, null)
        lateinit var vm: LibraryViewModel
        val main = InstrumentationRegistry.getInstrumentation()
        fun save(name: String, position: Long, source: String = "shared-site") {
            RoomDataManger.insertVodRecord(source, VodInfo().apply {
                this.id = "same-id"
                this.name = name
                playPosition = position
            })
        }
        fun select(api: String) = main.runOnMainSync {
            Hawk.put(HawkConfig.API_URL, api)
            vm.loadHistory()
        }
        fun history(count: Int) = runBlocking {
            withTimeout(5_000) { vm.state.first { !it.historyLoading && it.history.size == count }.history }
        }
        try {
            Hawk.put(HawkConfig.HISTORY_MERGE, true)
            Hawk.put(HawkConfig.API_URL, a)
            save("同名影片", 10_000)
            Hawk.put(HawkConfig.API_URL, b)
            save("同名影片", 25_000)
            save("另一部影片", 3_000, "second-site")
            main.runOnMainSync { vm = LibraryViewModel() }
            val rowsB = history(2)
            WatchTimeStore.addWatchedTime(a, 2_000L)
            WatchTimeStore.addWatchedTime(b, 6_000L)
            runBlocking { withTimeout(5_000) { vm.state.first { it.totalWatchedMs == 6_000L } } }
            select(a)
            runBlocking { withTimeout(5_000) { vm.state.first { it.totalWatchedMs == 2_000L } } }
            assertEquals(10_000L, history(1).single().vodInfo.playPosition)
            assertEquals(25_000L, rowsB.single { it.vodInfo.sourceKey == "shared-site" }.vodInfo.playPosition)
            main.runOnMainSync { vm.deleteHistory(rowsB.single { it.vodInfo.sourceKey == "shared-site" }) }
            select(b)
            assertEquals("另一部影片", history(1).single().vodInfo.name)
            assertNull(RoomDataManger.getVodInfo(b, "shared-site", "same-id"))
            main.runOnMainSync { vm.clearHistory() }
            history(0)
            assertEquals(0, dao.getCount(b))
            select(a)
            assertEquals(10_000L, history(1).single().vodInfo.playPosition)
            assertEquals(10_000L, RoomDataManger.getVodInfo("shared-site", "same-id").playPosition)
        } finally {
            main.runOnMainSync { vm.viewModelScope.cancel() }
            dao.deleteAll(a)
            dao.deleteAll(b)
            if (oldApi == null) Hawk.delete(HawkConfig.API_URL) else Hawk.put(HawkConfig.API_URL, oldApi)
            if (oldMerge == null) Hawk.delete(HawkConfig.HISTORY_MERGE) else Hawk.put(HawkConfig.HISTORY_MERGE, oldMerge)
        }
    }
}
