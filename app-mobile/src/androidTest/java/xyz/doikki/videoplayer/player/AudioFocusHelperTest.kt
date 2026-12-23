package xyz.doikki.videoplayer.player

import android.content.Context
import android.media.AudioManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.doikki.videoplayer.exo.ExoMediaPlayer

/** Exercises real VideoView pause/release wiring without requesting device audio focus. */
class AudioFocusHelperTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun explicitPauseAndResumeRequestsFocusAgain() = withPlayer { view, focus ->
        instrumentation.runOnMainSync {
            assertEquals(1, focus.requests.size)
            view.pause()
            assertEquals(1, focus.abandoned.size)
            view.start()
            assertEquals(2, focus.requests.size)
            assertTrue(view.isPlaying)
        }
    }

    @Test
    fun systemLossAndGainPauseAndResumeWithoutAbandoningTheRequest() = withPlayer { view, focus ->
        val listener = focus.requests.single()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        instrumentation.runOnMainSync {
            assertFalse(view.isPlaying)
            assertEquals(0, focus.abandoned.size)
        }
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        instrumentation.runOnMainSync {
            assertTrue(view.isPlaying)
            assertEquals(2, view.starts)
            assertEquals(1, focus.requests.size)
        }
    }

    @Test
    fun explicitPauseWhileAlreadyPausedRejectsQueuedAndLateEventsAcrossReuse() = withPlayer { view, focus ->
        val oldListener = focus.requests.single()
        oldListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        instrumentation.runOnMainSync {
            assertFalse(view.isPlaying)
            // GAIN is queued behind this main-thread action, then invalidated by explicit pause.
            oldListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            view.pause()
            view.setMute(true)
        }
        oldListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        instrumentation.runOnMainSync {
            assertFalse(view.isPlaying)
            assertEquals(1, view.starts)
            assertEquals(1, focus.abandoned.size)
            view.setMute(false)
            view.start()
            assertEquals(2, focus.requests.size)
        }

        // A late LOSS from the previous request must not pause this decoder's new use.
        oldListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        instrumentation.runOnMainSync { assertTrue(view.isPlaying) }
        val currentListener = focus.requests.last()
        currentListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        instrumentation.runOnMainSync { assertFalse(view.isPlaying) }
        oldListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        instrumentation.runOnMainSync { assertFalse(view.isPlaying) }
        currentListener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        instrumentation.runOnMainSync {
            assertTrue(view.isPlaying)
            assertEquals(3, view.starts)
        }
    }

    @Test
    fun releaseInvalidatesPendingFocusRecovery() = withPlayer { view, focus ->
        val listener = focus.requests.single()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        instrumentation.runOnMainSync {
            assertFalse(view.isPlaying)
            listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            view.release()
        }
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        instrumentation.runOnMainSync {
            assertFalse(view.isPlaying)
            assertEquals(1, view.starts)
            assertEquals(1, focus.abandoned.size)
        }
    }

    private fun withPlayer(block: (TestVideoView, RecordingFocusRequester) -> Unit) {
        lateinit var view: TestVideoView
        val focus = RecordingFocusRequester()
        instrumentation.runOnMainSync {
            view = TestVideoView(instrumentation.targetContext)
            view.installFocus(focus)
            view.start()
        }
        try { block(view, focus) }
        finally { instrumentation.runOnMainSync { view.release() } }
    }

    private class RecordingFocusRequester : AudioFocusHelper.FocusRequester {
        val requests = mutableListOf<AudioManager.OnAudioFocusChangeListener>()
        val abandoned = mutableListOf<AudioManager.OnAudioFocusChangeListener>()
        override fun request(listener: AudioManager.OnAudioFocusChangeListener): Int {
            requests.add(listener)
            return AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        override fun abandon(listener: AudioManager.OnAudioFocusChangeListener) { abandoned.add(listener) }
    }

    private class TestVideoView(context: Context) : VideoView<ExoMediaPlayer>(context) {
        private var running = false
        var starts = 0
            private set
        fun installFocus(requester: AudioFocusHelper.FocusRequester) {
            mAudioFocusHelper = AudioFocusHelper(this, requester)
        }
        override fun start() {
            starts++
            running = true
            mAudioFocusHelper?.requestFocus()
        }
        override fun isPlaying() = running
        override fun pauseForAudioFocusLoss() { running = false }
    }
}
