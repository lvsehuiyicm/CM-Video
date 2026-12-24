package com.github.tvbox.osc.mobile.ui.home.rfw

import com.github.tvbox.osc.mobile.data.LoadPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** data.home 契约：类型和取值必须与 原主题引擎 `_buildHomeData` 一致 */
class RfwHomeDataTest {

    @Suppress("UNCHECKED_CAST")
    private fun home(width: Double = 400.0, showFilters: Boolean = false, phase: LoadPhase = LoadPhase.Ready) =
        RfwFixtures.data(RfwFixtures.state(showFilters = showFilters, listPhase = phase), width)["home"] as Map<String, Any?>

    @Test
    fun breakpointsAndRatiosMatchThemeEngine() {
        val phone = home(400.0)
        assertEquals(3L, phone["gridColumns"])
        assertEquals(2L, phone["largeGridColumns"])
        assertEquals(2L, phone["bannerColumns"])
        assertEquals(3.6, phone["wideListRatio"])
        assertEquals(4.7, phone["textListRatio"])
        assertEquals(220.0, phone["heroHeight"])
        val tablet = home(1000.0)
        assertEquals(5L, tablet["gridColumns"])
        assertEquals(3L, tablet["bannerColumns"])
        assertEquals(8.0, tablet["wideListRatio"])
        assertEquals(14.0, tablet["textListRatio"])
        assertEquals(6L, home(1300.0)["gridColumns"])
        assertEquals(4L, home(700.0)["gridColumns"])
    }

    @Test
    fun stickyHeaderHeightsFollowFilterPanel() {
        assertEquals(54.0, home()["stickyHeaderHeight"])
        val open = home(showFilters = true)
        // 两组筛选：2 * 39 + 8 = 86；3 列时 header 间距 16
        assertEquals(86.0, open["filterPanelHeight"])
        assertEquals(54.0 + 86.0 + 16.0, open["stickyHeaderHeight"])
        assertEquals(2 * 28.0 + 8.0, open["immersiveFilterPanelHeight"])
        assertEquals(54.0 + 64.0 + 16.0, open["immersiveStickyHeaderHeight"])
    }

    @Test
    fun iconsAreFlutterCodePoints() {
        @Suppress("UNCHECKED_CAST")
        val icons = home()["icons"] as Map<String, Any?>
        assertEquals(0xe567L, icons["search"])
        assertEquals(0xf82bL, icons["expand"])
        assertEquals(0xf01faL, icons["source"])
        assertEquals(0xe4cbL, icons["play"])
        // 图标只加不减，数量别写死
        assertTrue(icons.size >= 14)
    }

    @Test
    fun itemFieldsUseDartTypes() {
        @Suppress("UNCHECKED_CAST")
        val items = home()["items"] as List<Map<String, Any?>>
        val first = items.first()
        assertEquals(0L, first["index"])
        assertEquals("1", first["indexLabel"])
        assertEquals("01", first["rankLabel"])
        @Suppress("UNCHECKED_CAST")
        assertEquals(0.75, (first["style"] as Map<String, Any?>)["ratio"])
        @Suppress("UNCHECKED_CAST")
        val recommend = ((home()["home"] as Map<String, Any?>)["recommend"] as List<*>)
        assertEquals(6, recommend.size)
    }

    @Test
    fun loadingStateHasNoListData() {
        val loading = home(phase = LoadPhase.Loading)
        assertEquals(true, loading["loading"])
        assertEquals(0L, loading["page"])
        assertEquals(false, loading["hasMore"])
        assertTrue((loading["items"] as List<*>).isEmpty())
        val ready = home()
        assertEquals("1", ready["pageLabel"])
        assertEquals(true, ready["hasMore"])
    }

    @Test
    fun sourceTopBackdrop() {
        assertEquals(0xFF080712L, RfwHomeData.sourceTopBackdropColor("widget root = Container(color: 0xFF080712, child: X());"))
        assertEquals(
            0xFF6EC6FFL,
            RfwHomeData.sourceTopBackdropColor("widget root = Container(decoration: { gradient: { colors: [ 0xFF6EC6FF, 0xFFFFFFFF ] } }, child: X());"),
        )
    }
}
