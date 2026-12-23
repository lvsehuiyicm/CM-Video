package xyz.doikki.videoplayer.exo

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.doikki.videoplayer.player.AbstractPlayer
import java.lang.reflect.Proxy

/** Exercises the real source factory and error callback without a CDN or native decoder. */
class ExoSourceRecoveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun liveDirectoriesDoNotOverrideTheActualContainer() {
        val helper = ExoMediaSourceHelper.getInstance(instrumentation.targetContext)
        for (path in listOf(
            "live/room.flv?token=fixture", "LIVE/ROOM.FLV?token=fixture", "live/room.mp4",
            "live/room.ts", "live/room.mkv", "live/room.mp3", "live/room.mov",
            "live/room.flv?label=m3u8", "live/room.flv?label=video.mpd",
            "live/room", "live.php?id=fixture",
        )) {
            assertTrue(path, helper.getMediaSource("https://fixture.invalid/$path") is ProgressiveMediaSource)
        }
        assertTrue(helper.getMediaSource("https://fixture.invalid/live/room.m3u8") is HlsMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/proxy?format=hls") is HlsMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/live/room.mpd") is DashMediaSource)
    }

    @Test fun explicitProgressiveFormatsAreDifferentFromAnUnknownFormat() {
        val helper = ExoMediaSourceHelper.getInstance(instrumentation.targetContext)
        val misleadingUri = "https://fixture.invalid/live/playlist.m3u8"
        for (format in listOf("flv", "video/x-flv", " VIDEO/X-FLV; codecs=avc1 ", "mp4", "video/mp4", "ts", "mpegts")) {
            assertTrue(format, helper.getMediaSource(misleadingUri,
                mapOf("tvbox-format" to format)) is ProgressiveMediaSource)
        }
        assertTrue(helper.getMediaSource(misleadingUri,
            mapOf(ExoMediaSourceHelper.HEADER_FORMAT to "auto")) is HlsMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/live/room.flv",
            mapOf(ExoMediaSourceHelper.HEADER_FORMAT to "hls")) is HlsMediaSource)
    }

    @Test fun anUnidentifiedProxyRecoversOnceWithoutReportingFailureDuringRecovery() {
        instrumentation.runOnMainSync {
            val player = ProbePlayer(instrumentation.targetContext)
            player.configure("https://fixture.invalid/proxy?id=fixture",
                mapOf(ExoMediaSourceHelper.HEADER_FORMAT to "auto"))
            player.setStartPosition(6_000)
            player.onPlayerError(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))

            assertTrue(player.commands.source is HlsMediaSource)
            assertEquals(1, player.commands.prepareCount)
            assertEquals(6_000L, player.commands.startPosition)
            assertTrue(player.isStartPositionApplied)
            assertEquals("Recovery must not also notify the UI of a terminal error", 0, player.errors)

            // A second failure is terminal; the one-shot recovery must not loop.
            player.onPlayerError(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
            assertEquals(1, player.commands.prepareCount)
            assertEquals(1, player.errors)
        }
    }

    @Test fun knownContainersManifestsAndNetworkErrorsAreNotReopenedAsHls() {
        instrumentation.runOnMainSync {
            for ((uri, headers) in listOf(
                "https://fixture.invalid/live/room.flv" to null,
                "https://fixture.invalid/live/room.mp4" to null,
                "https://fixture.invalid/live/room.m3u8" to null,
                "https://fixture.invalid/live/room.mpd" to null,
                "https://fixture.invalid/proxy" to mapOf(ExoMediaSourceHelper.HEADER_FORMAT to "flv"),
                "https://fixture.invalid/proxy" to mapOf(ExoMediaSourceHelper.HEADER_FORMAT to "video/mp4"),
            )) {
                val player = ProbePlayer(instrumentation.targetContext)
                player.configure(uri, headers)
                player.onPlayerError(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
                assertEquals(uri, 0, player.commands.prepareCount)
                assertEquals(uri, 1, player.errors)
            }
            for (code in listOf(PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED)) {
                val player = ProbePlayer(instrumentation.targetContext)
                player.configure("https://fixture.invalid/proxy")
                player.onPlayerError(error(code))
                assertEquals(0, player.commands.prepareCount)
                assertEquals(1, player.errors)
            }
        }
    }

    @Test fun theActualPrimarySourceControlsFallbackWhenSubtitlesAreMerged() {
        instrumentation.runOnMainSync {
            val progressive = ProbePlayer(instrumentation.targetContext)
            progressive.configure("https://fixture.invalid/proxy", merged = true)
            progressive.onPlayerError(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
            assertEquals(1, progressive.commands.prepareCount)
            assertEquals(0, progressive.errors)

            // An HLS source with an opaque URL is already HLS, even inside a subtitle merge.
            val hls = ProbePlayer(instrumentation.targetContext)
            hls.configure("https://fixture.invalid/proxy", forceHls = true, merged = true)
            hls.onPlayerError(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
            assertEquals(0, hls.commands.prepareCount)
            assertEquals(1, hls.errors)
        }
    }

    @Test fun livePreparationAndHlsRecoveryIgnoreSavedProgressAndRejectSeeking() {
        instrumentation.runOnMainSync {
            val player = ProbePlayer(instrumentation.targetContext)
            player.setLive(true)
            player.configure("https://fixture.invalid/proxy")
            player.setStartPosition(6_000)
            assertFalse(player.isSeekable)
            player.seekTo(6_000)
            player.prepareAsync()
            assertEquals(C.TIME_UNSET, player.commands.startPosition)
            assertTrue(player.isStartPositionApplied)
            assertFalse(player.isSeekable)
            player.seekTo(7_000)

            player.commands.timeline = populatedTimeline()
            player.commands.seekable = true
            player.onPlaybackStateChanged(Player.STATE_READY)
            assertFalse(player.isSeekable)
            player.seekTo(8_000)
            assertTrue(player.commands.seekPositions.isEmpty())

            player.onPlayerError(error(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
            assertTrue(player.commands.source is HlsMediaSource)
            assertEquals(C.TIME_UNSET, player.commands.startPosition)
            assertEquals(2, player.commands.prepareCount)
            assertEquals(0, player.errors)
        }
    }

    @Test fun vodKeepsInitialResumeThenRespectsThePreparedSourceSeekability() {
        instrumentation.runOnMainSync {
            val player = ProbePlayer(instrumentation.targetContext)
            player.configure("https://fixture.invalid/video.mp4")
            player.setStartPosition(6_000)
            assertTrue("An empty timeline must allow initial VOD resume", player.isSeekable)
            player.seekTo(5_000)
            player.prepareAsync()
            assertEquals(6_000L, player.commands.startPosition)

            player.commands.timeline = populatedTimeline()
            assertTrue("A preparing VOD may still accept a preload seek", player.isSeekable)
            player.seekTo(6_500)
            player.onPlaybackStateChanged(Player.STATE_READY)
            assertFalse("After preparation, respect an unseekable source", player.isSeekable)
            player.seekTo(7_000)
            assertEquals(listOf(5_000L, 6_500L), player.commands.seekPositions)

            player.commands.seekable = true
            assertTrue(player.isSeekable)
            player.seekTo(8_000)
            assertEquals(listOf(5_000L, 6_500L, 8_000L), player.commands.seekPositions)
        }
    }

    @Test fun subtitleReattachmentUsesLiveDefaultButPreservesVodPosition() {
        instrumentation.runOnMainSync {
            for (live in listOf(true, false)) {
                val player = ProbePlayer(instrumentation.targetContext)
                player.setLive(live)
                player.configure("https://fixture.invalid/video.mp4")
                player.setExternalPgsSubtitle("https://fixture.invalid/subtitle.sup")
                assertTrue(player.commands.source is MergingMediaSource)
                assertEquals(if (live) C.TIME_UNSET else 4_500L, player.commands.startPosition)
                assertEquals(if (live) 0 else 1, player.commands.positionReadCount)
                assertEquals(1, player.commands.prepareCount)
            }
        }
    }

    private fun populatedTimeline(): Timeline = SinglePeriodTimeline(
        10_000_000L, false, false, false, null,
        MediaItem.fromUri("https://fixture.invalid/video.mp4"),
    )

    private fun error(code: Int) = PlaybackException("fixture failure", null, code)

    private class ProbePlayer(context: Context) : ExoMediaPlayer(context) {
        val commands = Commands()
        var errors = 0
        init {
            mInternalPlayer = commands.player
            setPlayerEventListener(object : AbstractPlayer.PlayerEventListener {
                override fun onError() { errors++ }
                override fun onCompletion() = Unit
                override fun onInfo(what: Int, extra: Int) = Unit
                override fun onPrepared() = Unit
                override fun onVideoSizeChanged(width: Int, height: Int) = Unit
            })
        }

        fun configure(uri: String, headers: Map<String, String>? = null,
            forceHls: Boolean = false, merged: Boolean = false) {
            currentPlayPath = uri
            currentHeaders = headers
            mMediaSource = if (forceHls) mMediaSourceHelper.getHlsMediaSource(uri, headers)
                else mMediaSourceHelper.getMediaSource(uri, headers)
            if (merged) mMediaSource = MergingMediaSource(mMediaSource)
        }
    }

    private class Commands {
        var source: MediaSource? = null
        var prepareCount = 0
        var startPosition = -1L
        var timeline: Timeline = Timeline.EMPTY
        var seekable = false
        var positionReadCount = 0
        val seekPositions = mutableListOf<Long>()
        val player = Proxy.newProxyInstance(ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java)) { _, method, args ->
            when (method.name) {
                "setMediaSource" -> {
                    source = args!![0] as MediaSource
                    startPosition = args[1] as Long
                    null
                }
                "prepare" -> { prepareCount++; null }
                "getCurrentTimeline" -> timeline
                "isCurrentMediaItemSeekable" -> seekable
                "getPlayWhenReady" -> false
                "getCurrentPosition" -> { positionReadCount++; 4_500L }
                "seekTo" -> { seekPositions += args!![0] as Long; null }
                else -> throw AssertionError("Unexpected playback command: ${method.name}")
            }
        } as ExoPlayer
    }
}
