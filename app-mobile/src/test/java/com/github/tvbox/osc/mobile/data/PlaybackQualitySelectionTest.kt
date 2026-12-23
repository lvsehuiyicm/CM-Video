package com.github.tvbox.osc.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackQualitySelectionTest {
    @Test fun refreshKeepsTheQualityWhenTheSourceReordersItsResponse() {
        assertEquals(0, refreshedQualityIndex(listOf("超清", "原画", "流畅"), "超清", 1))
    }

    @Test fun renamedQualityFallsBackToItsPreviousPosition() {
        assertEquals(1, refreshedQualityIndex(listOf("原画", "高清", "流畅"), "超清", 1))
    }

    @Test fun removedQualityAndOrdinaryEpisodePlaybackUseTheFirstEntry() {
        assertEquals(0, refreshedQualityIndex(listOf("原画"), "超清", 1))
        assertEquals(0, refreshedQualityIndex(emptyList(), "超清", 1))
        assertEquals(0, refreshedQualityIndex(listOf("原画", "超清"), null, 0))
    }
}
