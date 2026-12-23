package xyz.doikki.videoplayer.exo

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.player.ExoPlayer
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import fi.iki.elonen.NanoHTTPD
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Real decoders and generated local media, without depending on a remote content provider. */
class Media3MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun mobileUsesCurrentMedia3WithoutPackagingTheLegacyEngine() {
        assertEquals("1.11.1", MediaLibraryInfo.VERSION)
        try {
            Class.forName("com.google.android.exoplayer2.ExoPlayer")
            fail("The mobile APK still contains the legacy playback engine")
        } catch (_: ClassNotFoundException) {
            // The TV flavor is the only consumer of ExoPlayer 2.
        }
        assertTrue("FFmpeg JNI was not packaged or cannot be loaded", FfmpegLibrary.isAvailable())
        listOf(MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_DTS,
            MimeTypes.AUDIO_TRUEHD, MimeTypes.AUDIO_FLAC).forEach {
            assertTrue("Missing FFmpeg decoder for $it", FfmpegLibrary.supportsFormat(it))
        }
    }

    @Test fun protocolDetectionAndExplicitFormatOverridesRemainAvailable() {
        val helper = ExoMediaSourceHelper.getInstance(instrumentation.targetContext)
        assertTrue(helper.getMediaSource("https://fixture.invalid/video.mpd") is DashMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/video.m3u8") is HlsMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/video.mp4") is ProgressiveMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/live/song.mp3") is ProgressiveMediaSource)
        assertTrue(helper.getMediaSource("rtsp://fixture.invalid/live") is RtspMediaSource)
        assertTrue(helper.getMediaSource("rtmp://fixture.invalid/live") is ProgressiveMediaSource)
        assertTrue(helper.getMediaSource("data:application/vnd.apple.mpegurl;base64,I0VYVE0zVQ==") is HlsMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/video.mp4",
            mapOf(ExoMediaSourceHelper.HEADER_FORMAT to "hls")) is HlsMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/video.mp4",
            mapOf(ExoMediaSourceHelper.HEADER_FORMAT to "dash")) is DashMediaSource)
    }

    @Test fun hlsAndDashPlayWithSourceHeadersOnManifestAndSegmentRequests() {
        val requests = Collections.synchronizedList(mutableListOf<Map<String, String>>())
        val server = fixtureServer(requests)
        try {
            val helper = ExoMediaSourceHelper.getInstance(instrumentation.targetContext)
            val headers = mapOf("Cookie" to "media3-fixture", "Referer" to "https://fixture.invalid/",
                "User-Agent" to "migration-test")
            for (path in listOf("hls/index.m3u8", "dash/index.mpd")) {
                playToEnd { helper.getMediaSource("http://127.0.0.1:${server.listeningPort}/$path", headers) }
            }
            assertTrue("Manifest and segments were not fetched", requests.size >= 8)
            requests.forEach {
                assertEquals("media3-fixture", it["cookie"])
                assertEquals("https://fixture.invalid/", it["referer"])
                assertEquals("migration-test", it["user-agent"])
                assertFalse(it.containsKey(ExoMediaSourceHelper.HEADER_FORMAT.lowercase()))
            }
        } finally {
            server.stop()
        }
    }

    @Test fun aCompletedCachedSourceReplaysWithoutAnotherHttpRequest() {
        val requests = Collections.synchronizedList(mutableListOf<Map<String, String>>())
        val server = fixtureServer(requests)
        val directory = File(instrumentation.targetContext.cacheDir, "media3-cache-${System.nanoTime()}")
        val database = StandaloneDatabaseProvider(instrumentation.targetContext)
        val cache = SimpleCache(directory, LeastRecentlyUsedCacheEvictor(2 * 1024 * 1024), database)
        val constructor = ExoMediaSourceHelper::class.java.getDeclaredConstructor(Context::class.java)
        constructor.isAccessible = true
        val helper = constructor.newInstance(instrumentation.targetContext)
        helper.setCache(cache)
        try {
            val uri = "http://127.0.0.1:${server.listeningPort}/audio-ac3.mka"
            playToEnd { helper.getMediaSource(uri, null, true) }
            assertTrue("Cache was not populated", cache.cacheSpace > 0)
            val requestsAfterFirstPlayback = requests.size
            assertTrue(requestsAfterFirstPlayback > 0)
            playToEnd { helper.getMediaSource(uri, null, true) }
            assertEquals("The replay fetched data already held in cache", requestsAfterFirstPlayback, requests.size)
        } finally {
            server.stop()
            cache.release()
            database.close()
            directory.deleteRecursively()
        }
    }

    @Test fun ffmpegDecodesAc3Eac3DtsAndPlatformFallbackStillPlaysOpus() {
        val previous = Hawk.get(HawkConfig.EXO_FFMPEG_AUDIO, false)
        Hawk.put(HawkConfig.EXO_FFMPEG_AUDIO, true)
        try {
            for (codec in listOf("ac3", "eac3", "dts", "opus")) {
                val clip = fixture("audio-$codec.mka")
                val ended = CountDownLatch(1)
                val error = AtomicReference<PlaybackException>()
                val decoder = AtomicReference<String>()
                lateinit var player: InspectablePlayer
                instrumentation.runOnMainSync {
                    player = InspectablePlayer(instrumentation.targetContext, autoPlay = true)
                    player.initPlayer()
                    player.engine.addAnalyticsListener(object : AnalyticsListener {
                        override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime,
                            decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                            decoder.set(decoderName)
                        }
                    })
                    player.engine.addListener(object : Player.Listener {
                        override fun onPlayerError(failure: PlaybackException) { error.set(failure); ended.countDown() }
                        override fun onPlaybackStateChanged(state: Int) {
                            if (state == Player.STATE_ENDED) ended.countDown()
                        }
                    })
                    player.setDataSource(clip.toURI().toString(), null)
                    player.prepareAsync()
                }
                try {
                    assertTrue("$codec did not finish playback", ended.await(15, TimeUnit.SECONDS))
                    assertNull("$codec failed: ${error.get()}", error.get())
                    if (codec != "opus") {
                        assertTrue("$codec used ${decoder.get()} instead of FFmpeg",
                            decoder.get().orEmpty().contains("ffmpeg", ignoreCase = true))
                    } else {
                        assertTrue("Opus decoder was not initialized", decoder.get().orEmpty().isNotEmpty())
                    }
                } finally {
                    instrumentation.runOnMainSync { player.release() }
                    clip.delete()
                }
            }
        } finally {
            Hawk.put(HawkConfig.EXO_FFMPEG_AUDIO, previous)
        }
    }

    @Test fun trackSwitchingSubtitleDelaySeekSpeedAndRepeatSurviveMigration() {
        val clip = fixture("tracks-and-subtitles.mkv")
        val prepared = CountDownLatch(1)
        val firstCue = CountDownLatch(1)
        val secondCue = CountDownLatch(1)
        val cuePositionMs = AtomicLong(-1)
        val error = AtomicReference<PlaybackException>()
        lateinit var player: InspectablePlayer
        instrumentation.runOnMainSync {
            player = InspectablePlayer(instrumentation.targetContext, autoPlay = false)
            player.initPlayer()
            player.engine.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) prepared.countDown()
                }
                override fun onPlayerError(failure: PlaybackException) { error.set(failure); prepared.countDown() }
            })
            player.setOnCuesListener { cues ->
                val text = cues.joinToString { it.text.toString() }
                if (text.contains("migration-one")) {
                    cuePositionMs.compareAndSet(-1, player.currentPosition)
                    firstCue.countDown()
                }
                if (text.contains("migration-two")) secondCue.countDown()
            }
            player.setInternalSubtitleDelay(600)
            player.setDataSource(clip.toURI().toString(), null)
            player.prepareAsync()
        }
        try {
            assertTrue("Fixture did not prepare", prepared.await(15, TimeUnit.SECONDS))
            assertNull(error.get())
            instrumentation.runOnMainSync {
                assertFalse(player.isPlaying)
                val tracks = player.trackInfo
                assertEquals(2, tracks.audio.size)
                assertEquals(1, tracks.video.size)
                assertEquals(1, tracks.subtitle.size)
                assertTrue(tracks.subtitle.first().selected)
                player.setTrack(tracks.audio[1], "")
                player.setSpeed(1.25f)
                player.setLooping(true)
                assertEquals(1.25f, player.speed, 0f)
                assertEquals(1.25f, player.engine.playbackParameters.speed, 0f)
                assertEquals(Player.REPEAT_MODE_ALL, player.engine.repeatMode)
                player.setLooping(false)
                player.start()
            }
            awaitOnMain("The second audio track was not selected") { player.trackInfo.audio[1].selected }
            assertTrue("Delayed internal subtitle was not emitted", firstCue.await(10, TimeUnit.SECONDS))
            assertTrue("Subtitle ignored its 600ms delay: ${cuePositionMs.get()}ms", cuePositionMs.get() >= 1_450)
            instrumentation.runOnMainSync {
                player.pause()
                player.setInternalSubtitleDelay(0)
                player.seekTo(4_500)
            }
            assertTrue("Subtitles did not recover after seeking", secondCue.await(10, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                assertFalse(player.isPlaying)
                assertTrue(kotlin.math.abs(player.currentPosition - 4_500) < 500)
                player.reset()
                assertEquals(Player.STATE_IDLE, player.engine.playbackState)
            }
            assertNull(error.get())
        } finally {
            instrumentation.runOnMainSync { player.release() }
            clip.delete()
        }
    }

    private fun fixture(name: String): File {
        val file = File(instrumentation.targetContext.cacheDir, "media3-$name")
        instrumentation.context.assets.open("media3/$name").use { input -> file.outputStream().use(input::copyTo) }
        return file
    }

    private fun fixtureServer(requests: MutableList<Map<String, String>>): NanoHTTPD {
        return object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                requests.add(session.headers.toMap())
                val path = session.uri.removePrefix("/")
                val mime = when (path.substringAfterLast('.')) {
                    "m3u8" -> "application/vnd.apple.mpegurl"
                    "mpd" -> "application/dash+xml"
                    "ts" -> "video/mp2t"
                    "m4s" -> "audio/mp4"
                    else -> "audio/x-matroska"
                }
                val bytes = instrumentation.context.assets.open("media3/$path").use { it.readBytes() }
                return newFixedLengthResponse(Response.Status.OK, mime, bytes.inputStream(), bytes.size.toLong())
            }
        }.also { it.start(5_000, true) }
    }

    private fun playToEnd(source: () -> MediaSource) {
        val ended = CountDownLatch(1)
        val error = AtomicReference<PlaybackException>()
        lateinit var player: InspectablePlayer
        instrumentation.runOnMainSync {
            player = InspectablePlayer(instrumentation.targetContext, autoPlay = true)
            player.initPlayer()
            player.engine.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) ended.countDown()
                }
                override fun onPlayerError(failure: PlaybackException) { error.set(failure); ended.countDown() }
            })
            player.prepareSource(source())
        }
        try {
            assertTrue("Local source did not finish playback: ${error.get()}", ended.await(15, TimeUnit.SECONDS))
            assertNull("Local source failed: ${error.get()}", error.get())
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }
    }

    private fun awaitOnMain(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        do {
            var passed = false
            instrumentation.runOnMainSync { passed = condition() }
            if (passed) return
            SystemClock.sleep(30)
        } while (SystemClock.uptimeMillis() < deadline)
        fail(message)
    }

    private class InspectablePlayer(context: Context, autoPlay: Boolean) : ExoPlayer(context) {
        init { setPlayWhenPrepared(autoPlay) }
        val engine: androidx.media3.exoplayer.ExoPlayer get() = mInternalPlayer
        fun prepareSource(source: MediaSource) {
            mMediaSource = source
            prepareAsync()
        }
    }
}
