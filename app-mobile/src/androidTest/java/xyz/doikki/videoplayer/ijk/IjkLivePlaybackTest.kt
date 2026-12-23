package xyz.doikki.videoplayer.ijk

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.danmaku.ijk.media.player.IjkMediaPlayer
import xyz.doikki.videoplayer.player.PlayerFactory
import xyz.doikki.videoplayer.player.VideoView

/** Exercises resume and controller seek wiring without an external live source. */
class IjkLivePlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun unknownDurationNeverRestoresOrSeeksAndStillBecomesPrepared() {
        for (duration in listOf(0L, -1L)) {
            withPlayer(duration) { native, player, view ->
                player.onPrepared(native)
                assertTrue(player.isStartPositionApplied)
                assertFalse(view.isSeekable)
                assertEquals(VideoView.STATE_PLAYING, view.currentPlayState)
                view.seekTo(8_000L)
                player.seekTo(9_000L)
                assertTrue(player.seeks.isEmpty())
            }
        }
    }

    @Test
    fun finiteVodRestoresExactlyOnceAndStillAllowsManualSeeking() {
        withPlayer(60_000L) { native, player, view ->
            player.onPrepared(native)
            assertTrue(view.isSeekable)
            // Both IJK and VideoView see the saved position; only IJK applies it.
            assertEquals(listOf(5_000L), player.seeks)
            view.seekTo(8_000L)
            assertEquals(listOf(5_000L, 8_000L), player.seeks)
        }
    }

    @Test
    fun videoViewFallbackAlsoHonorsSeekability() {
        for (duration in listOf(0L, 60_000L)) {
            withPlayer(duration) { _, player, view ->
                // Simulate a custom player that does not apply the start-position contract.
                assertFalse(player.isStartPositionApplied)
                view.onPrepared()
                val expected = if (duration > 0) listOf(5_000L) else emptyList()
                assertEquals(expected, player.seeks)
            }
        }
    }

    @Test
    fun explicitLiveRequestDisablesSeekingEvenWithFiniteDuration() {
        withPlayer(60_000L) { native, player, view ->
            view.setLive(true)
            player.onPrepared(native)
            assertFalse(view.isSeekable)
            view.seekTo(8_000L)
            player.seekTo(9_000L)
            assertTrue(player.seeks.isEmpty())
        }
    }

    @Test
    fun requestLiveFlagReachesPlayerBeforeInitializationAndCanBeCleared() {
        withPlayer(0L) { _, player, view ->
            view.setPlayerFactory(object : PlayerFactory<RecordingIjkPlayer>() {
                override fun createPlayer(context: Context) = player
            })
            view.setLive(true)
            view.initialize()
            assertTrue(player.liveDuringInitialization)
            view.setLive(false)
            view.initialize()
            assertFalse(player.liveDuringInitialization)
        }
    }

    private fun withPlayer(
        duration: Long,
        block: (IjkMediaPlayer, RecordingIjkPlayer, TestVideoView) -> Unit,
    ) {
        instrumentation.runOnMainSync {
            val native = IjkMediaPlayer()
            try {
                val player = RecordingIjkPlayer(instrumentation.targetContext, native, duration)
                val view = TestVideoView(instrumentation.targetContext)
                view.install(player)
                block(native, player, view)
            } finally {
                native.release()
            }
        }
    }

    private class RecordingIjkPlayer(
        context: Context,
        native: IjkMediaPlayer,
        private val durationMs: Long,
    ) : IjkPlayer(context) {
        var liveDuringInitialization = false
        val seeks = mutableListOf<Long>()
        init { mMediaPlayer = native }
        override fun getDuration() = durationMs
        override fun seekToInternal(time: Long) { seeks.add(time) }
        override fun initPlayer() { liveDuringInitialization = isLive }
    }

    private class TestVideoView(context: Context) : VideoView<RecordingIjkPlayer>(context) {
        fun install(player: RecordingIjkPlayer) {
            setEnableAudioFocus(false)
            mMediaPlayer = player
            mCurrentPosition = 5_000L
            mCurrentPlayState = STATE_PREPARING
            player.setStartPosition(mCurrentPosition)
            player.setPlayerEventListener(this)
        }
        fun initialize() = initPlayer()
    }
}
