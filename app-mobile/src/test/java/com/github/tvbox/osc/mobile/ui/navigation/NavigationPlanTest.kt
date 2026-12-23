package com.github.tvbox.osc.mobile.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationPlanTest {

    private val six = listOf("home", "ext:recommend", "channel", "drama", "ext:calc", "settings")

    @Test fun everythingThatFitsIsShownDirectlyWithoutMore() {
        // 之前的问题：6 个入口、7 格空间，却显示 5 个 + 「更多」（里面只有设置）
        val plan = planNavigation(six, emptySet(), slots = 7)
        assertEquals(six, plan.direct)
        assertFalse(plan.hasMore)
        // 正好放得下也一样
        assertFalse(planNavigation(six, emptySet(), slots = 6).hasMore)
    }

    @Test fun moreAppearsOnlyWhenItSavesRoomAndAlwaysHoldsAtLeastTwo() {
        val plan = planNavigation(six, emptySet(), slots = 5)
        // 4 个直接显示 + 「更多」= 5 格
        assertEquals(six.take(4), plan.direct)
        assertEquals(six.drop(4), plan.overflow)
        assertTrue(plan.overflow.size >= 2)
        for (slots in 2..6) {
            val p = planNavigation(six, emptySet(), slots)
            val buttons = p.direct.size + if (p.hasMore) 1 else 0
            assertTrue("slots=$slots 时按钮数不能超出", buttons <= slots)
            if (p.hasMore) assertTrue("「更多」至少两个入口", p.overflow.size >= 2)
        }
    }

    @Test fun pinnedItemsAlwaysGoToMoreEvenWhenThereIsRoom() {
        val plan = planNavigation(six, setOf("settings"), slots = 7)
        assertEquals(six - "settings", plan.direct)
        assertEquals(listOf("settings"), plan.overflow)
        // 空间紧时，被挤掉的排在手动收进去的前面，保持原顺序
        val tight = planNavigation(six, setOf("settings"), slots = 4)
        assertEquals(listOf("home", "ext:recommend", "channel"), tight.direct)
        assertEquals(listOf("drama", "ext:calc", "settings"), tight.overflow)
    }

    @Test fun tinyBarsStillKeepOneDirectEntry() {
        val plan = planNavigation(six, emptySet(), slots = 1)
        assertEquals(listOf("home"), plan.direct)
        assertTrue(plan.hasMore)
        assertEquals(emptyList<String>(), planNavigation(emptyList(), emptySet(), 5).direct)
    }
}
