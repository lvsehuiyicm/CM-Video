package com.github.tvbox.osc.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackWatchTimerTest {
    @Test fun firstSampleDoesNotCountTimeBeforePlaybackStarted() {
        val timer = PlaybackWatchTimer()

        assertEquals(0L, timer.update(50_000L, playing = true))
        assertEquals(400L, timer.update(50_400L, playing = true))
        assertEquals(600L, timer.update(51_000L, playing = true))
    }

    @Test fun pauseAndBufferingGapsAreExcludedWhenPlaybackResumes() {
        val timer = PlaybackWatchTimer()

        timer.update(1_000L, playing = true)
        assertEquals(250L, timer.update(1_250L, playing = false))
        assertEquals(0L, timer.update(61_250L, playing = false))
        assertEquals(0L, timer.update(121_250L, playing = true))
        assertEquals(400L, timer.update(121_650L, playing = true))
    }

    @Test fun seekingOrSwitchingEpisodesDoesNotCountTheWaitingInterval() {
        val timer = PlaybackWatchTimer()
        var total = timer.update(10_000L, playing = true)
        total += timer.update(12_000L, playing = false)
        total += timer.update(42_000L, playing = true)
        total += timer.update(43_500L, playing = false)

        assertEquals(3_500L, total)
    }

    @Test fun completionAndReleaseCannotCountTheSameIntervalTwice() {
        val timer = PlaybackWatchTimer()

        timer.update(100L, playing = true)
        assertEquals(900L, timer.update(1_000L, playing = true))
        assertEquals(0L, timer.update(1_000L, playing = true))
        assertEquals(100L, timer.update(1_100L, playing = false))
        assertEquals(0L, timer.update(1_100L, playing = false))
        assertEquals(0L, timer.update(60_000L, playing = false))
    }
}
