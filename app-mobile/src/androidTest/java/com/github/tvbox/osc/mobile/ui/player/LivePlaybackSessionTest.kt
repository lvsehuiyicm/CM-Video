package com.github.tvbox.osc.mobile.ui.player

import android.os.Handler
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.data.PlayRequest
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import xyz.doikki.videoplayer.player.VideoView

/**
 * Exercises the real session listeners and Handler without starting a decoder or resolving a source.
 * Instrumentation starts MobileApp (including Hawk); debug capability bootstrap needs no plugin install.
 * Requests are injected only to avoid play(), whose media preparation is covered by player tests.
 */
class LivePlaybackSessionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var session: PlayerSession
    private lateinit var live: PlayRequest
    private var previousEngine: Int? = null
    private var previousAutoNext: Boolean? = null
    private val refreshes = mutableListOf<PlayRequest>()

    @Before fun setUp() = main {
        previousEngine = Hawk.get<Int?>(HawkConfig.PLAY_TYPE, null)
        previousAutoNext = Hawk.get<Boolean?>("mobile_auto_next", null)
        Hawk.put(HawkConfig.PLAY_TYPE, 2)
        Hawk.put("mobile_auto_next", true)
        session = PlayerSession(instrumentation.targetContext)
        live = PlayRequest(
            title = "直播生命周期测试 · 原画",
            // Even a regression that starts this fixture cannot contact a remote host.
            url = "file:///live-session-fixture/room.flv?signature=expired",
            headers = emptyMap(),
            requestId = 41,
            isLive = true,
        )
        requestField.set(session, live)
        session.videoView.setUrl(live.url, live.headers)
        // These tests exercise lifecycle decisions, not persistent progress storage.
        session.videoView.setProgressManager(null)
        session.onRefreshLive = {
            refreshes += it
            true
        }
    }

    @After fun tearDown() = main {
        try {
            if (::session.isInitialized) session.release()
        } finally {
            previousEngine?.let { Hawk.put(HawkConfig.PLAY_TYPE, it) }
                ?: Hawk.delete(HawkConfig.PLAY_TYPE)
            previousAutoNext?.let { Hawk.put("mobile_auto_next", it) }
                ?: Hawk.delete("mobile_auto_next")
        }
    }

    @Test fun aLiveErrorRefreshesOnceAndASecondFailureStopsRetrying() = main {
        failAndRunWatchdog()
        assertEquals(1, refreshes.size)
        assertSame(live, refreshes.single())
        assertWaiting()
        assertEquals(VideoView.STATE_IDLE, session.videoView.currentPlayState)
        assertNull("Recovery must wait for a fresh source, not open the expired URL", session.videoView.mediaPlayer)

        // A subsequent error in this live recovery must not create an unbounded resolve loop.
        failAndRunWatchdog()
        assertEquals(1, refreshes.size)
        assertFailure()
    }

    @Test fun asynchronousResolutionFailureFinishesTheWaitingState() = main {
        failAndRunWatchdog()
        session.onLiveResolutionState(resolving = true, resolved = live)
        assertWaiting()

        // Failed playerContent leaves the owner's old PlayRequest in place.
        session.onLiveResolutionState(resolving = false, resolved = live)
        assertFailure()
        assertNull(pendingField.get(session))
        assertEquals(1, refreshes.size)
    }

    @Test fun synchronousResolutionFailureIsNotOverwrittenByAWaitingMessage() = main {
        session.onRefreshLive = { request ->
            refreshes += request
            session.onLiveResolutionState(resolving = false, resolved = request)
            true
        }

        failAndRunWatchdog()

        assertEquals(1, refreshes.size)
        assertNull(pendingField.get(session))
        assertFailure()
    }

    @Test fun anUnrelatedResolutionDoesNotFinishThePendingLiveRequest() = main {
        failAndRunWatchdog()

        session.onLiveResolutionState(false, live.copy(requestId = live.requestId + 1))
        assertWaiting()
        session.onLiveResolutionState(false, live.copy(url = live.url + "-different"))
        assertWaiting()

        session.onLiveResolutionState(false, live)
        assertFailure()
    }

    @Test fun switchingAwayCancelsTheQueuedErrorWatchdog() {
        main {
            session.videoView.onError()
            session.stopForSwitch()
            assertEquals(VideoView.STATE_IDLE, session.videoView.currentPlayState)
        }

        // Cross the actual 1500 ms Handler deadline; this checks asynchronous cancellation too.
        val crossedDeadline = CountDownLatch(1)
        Handler(Looper.getMainLooper()).postDelayed({ crossedDeadline.countDown() }, 1700L)
        assertTrue("Main thread did not pass the error-watchdog deadline", crossedDeadline.await(5, TimeUnit.SECONDS))
        main {
            assertTrue(refreshes.isEmpty())
            assertTrue(session.message.isEmpty())
            watchdog().run() // Even an already-delivered stale callback cannot revive the old stream.
            assertTrue(refreshes.isEmpty())
            assertTrue(session.message.isEmpty())
        }
    }

    @Test fun switchingAwayDiscardsALateResolutionFailure() = main {
        failAndRunWatchdog()
        assertWaiting()

        session.stopForSwitch()
        session.clearMessage()
        session.onLiveResolutionState(resolving = false, resolved = live)

        assertNull(pendingField.get(session))
        assertTrue(session.message.isEmpty())
        assertEquals(1, refreshes.size)
        assertEquals(VideoView.STATE_IDLE, session.videoView.currentPlayState)
    }

    @Test fun switchingTheLiveEngineResolvesAgainBeforeCreatingAnotherPlayer() = main {
        assertEquals(2, session.engine)

        session.updateEngine(1)

        assertEquals(1, session.engine)
        assertEquals(1, refreshes.size)
        assertSame(live, refreshes.single())
        assertWaiting()
        assertNull("Changing engines must not prepare the old signed URL", session.videoView.mediaPlayer)
        assertEquals(VideoView.STATE_IDLE, session.videoView.currentPlayState)
    }

    @Test fun aLiveConnectionEndingRefreshesWithoutAdvancingTheEpisode() = main {
        var completed = 0
        session.onCompleted = { completed++ }

        session.videoView.onCompletion()

        assertEquals(1, refreshes.size)
        assertEquals("Live EOF must not move to the next quality/episode", 0, completed)
        assertWaiting()

        session.videoView.onCompletion()
        assertEquals(1, refreshes.size)
        assertEquals(0, completed)
        assertFailure()
    }

    @Test fun aManualLiveReloadCanRetryAfterAutomaticRecoveryWasExhausted() = main {
        failAndRunWatchdog()
        failAndRunWatchdog()
        assertFailure()

        session.reload()

        assertEquals(2, refreshes.size)
        assertSame(live, refreshes.last())
        assertWaiting()
        assertNull(session.videoView.mediaPlayer)
    }

    @Test fun vodErrorsDoNotRequestLiveRecoveryAndVodCompletionStillAdvances() = main {
        requestField.set(session, live.copy(isLive = false))
        var completed = 0
        session.onCompleted = { completed++ }

        failAndRunWatchdog()
        assertTrue(refreshes.isEmpty())
        assertFailure()

        session.videoView.onCompletion()
        assertEquals(1, completed)
        assertTrue(refreshes.isEmpty())
    }

    private fun failAndRunWatchdog() {
        session.videoView.onError()
        val watchdog = watchdog()
        (handlerField.get(session) as Handler).removeCallbacks(watchdog)
        watchdog.run()
    }

    private fun watchdog() = watchdogField.get(session) as Runnable

    private fun assertWaiting() {
        assertTrue("Expected live-source renewal, got: ${session.message}", session.message.contains("重新获取直播地址"))
        assertFalse(session.playing)
    }

    private fun assertFailure() {
        assertTrue("Expected a terminal playback error, got: ${session.message}", session.message.contains("播放出错"))
        assertFalse(session.message.contains("重新获取直播地址"))
    }

    private fun main(action: () -> Unit) = instrumentation.runOnMainSync(action)

    private companion object {
        val requestField = field("request")
        val pendingField = field("pendingLiveRefresh")
        val watchdogField = field("errorWatchdog")
        val handlerField = field("main")
        fun field(name: String) = PlayerSession::class.java.getDeclaredField(name).apply { isAccessible = true }
    }
}
