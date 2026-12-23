package xyz.doikki.videoplayer.exo

import android.content.Context
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.doikki.videoplayer.player.AbstractPlayer
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Local transport and playback regressions; no external source or network is required. */
class ExoPreloadTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun overlappingSourcesKeepTheirOwnHeadersEvenWhenDataSourcesAreCreatedLater() {
        val requests = Collections.synchronizedList(mutableListOf<Request>())
        val client = recordingClient(requests)
        // Use an isolated helper so the application's configured HTTP client is untouched.
        val constructor = ExoMediaSourceHelper::class.java.getDeclaredConstructor(Context::class.java)
        constructor.isAccessible = true
        val helper = constructor.newInstance(instrumentation.targetContext)
        helper.setOkClient(client)
        val headers = mutableMapOf(
            "Referer" to " https://source-a.invalid/ ",
            "Cookie" to "session=a",
            "User-Agent" to "source-a",
            ExoMediaSourceHelper.HEADER_FORMAT to "hls",
        )
        val sourceA = helper.getHttpDataSourceFactory(headers)
        headers["Cookie"] = "caller-mutated"
        val sourceB = helper.getHttpDataSourceFactory(mapOf(
            "Referer" to "https://source-b.invalid/", "Cookie" to "session=b", "User-Agent" to "source-b",
        ))
        val headerless = helper.getHttpDataSourceFactory(null)
        try {
            val dataA = sourceA.createDataSource()
            readRequest(dataA, "a-first")
            readRequest(sourceB.createDataSource(), "b")
            readRequest(dataA, "a-next-segment")
            readRequest(headerless.createDataSource(), "no-source-headers")
            for (index in listOf(0, 2)) {
                assertEquals("https://source-a.invalid/", requests[index].header("Referer"))
                assertEquals("session=a", requests[index].header("Cookie"))
                assertEquals("source-a", requests[index].header("User-Agent"))
                assertNull(requests[index].header(ExoMediaSourceHelper.HEADER_FORMAT))
            }
            assertEquals("session=b", requests[1].header("Cookie"))
            assertEquals("source-b", requests[1].header("User-Agent"))
            assertNull(requests[3].header("Cookie"))
            assertNull(requests[3].header("Referer"))
        } finally {
            client.dispatcher().executorService().shutdownNow()
            client.connectionPool().evictAll()
        }
    }

    @Test
    fun anExistingDataSourceSnapshotsFactoryHeadersButKeepsPerRequestOverrides() {
        val requests = Collections.synchronizedList(mutableListOf<Request>())
        val client = recordingClient(requests)
        val factory = OkHttpDataSource.Factory(client)
        factory.setDefaultRequestProperties(mapOf("Cookie" to "original"))
        val existing = factory.createDataSource()
        factory.setDefaultRequestProperties(mapOf("Cookie" to "replacement"))
        try {
            readRequest(existing, "existing")
            existing.setRequestProperty("Cookie", "explicit-override")
            readRequest(existing, "overridden")
            readRequest(factory.createDataSource(), "new")
            assertEquals(listOf("original", "explicit-override", "replacement"), requests.map { it.header("Cookie") })
        } finally {
            client.dispatcher().executorService().shutdownNow()
            client.connectionPool().evictAll()
        }
    }

    @Test
    fun preloadStopsAtDurationOrBytesAndPromotionCanContinueWithoutResetting() {
        val control = ShortDramaLoadControl()
        val playerId = PlayerId("preload-budget-test")
        control.onPrepared(playerId)
        val timeline = SinglePeriodTimeline(30_000_000, true, false, false, null,
            MediaItem.fromUri("https://fixture.invalid/test.mp4"))
        fun parameters(bufferedUs: Long) = LoadControl.Parameters(
            playerId, timeline, MediaPeriodId(timeline.getUidOfPeriod(0)), 0, bufferedUs,
            1f, false, false, C.TIME_UNSET, C.TIME_UNSET,
        )
        assertTrue(control.shouldContinueLoading(parameters(1_900_000)))
        assertFalse(control.shouldContinueLoading(parameters(2_000_000)))
        control.setPreloadMode(false)
        assertTrue(control.shouldContinueLoading(parameters(2_000_000)))
        assertFalse(control.shouldContinueLoading(parameters(15_000_000)))

        control.setPreloadMode(true)
        val allocator = control.getAllocator(playerId)
        val allocations = List(ShortDramaLoadControl.PRELOAD_TARGET_BYTES / C.DEFAULT_BUFFER_SEGMENT_SIZE) { allocator.allocate() }
        try {
            assertFalse(control.shouldContinueLoading(parameters(100_000)))
            // A high-bitrate preload can prepare when its byte cap arrives before 800ms.
            assertTrue(control.shouldStartPlayback(parameters(100_000)))
            control.setPreloadMode(false)
            assertTrue(control.shouldContinueLoading(parameters(100_000)))
            assertEquals(ShortDramaLoadControl.PRELOAD_TARGET_BYTES, allocator.totalBytesAllocated)
        } finally {
            allocations.forEach(allocator::release)
            control.onReleased(playerId)
        }
    }

    @Test
    fun pausedPreparationDoesNotReportVideoFirstFrameOrPlayingAndSubscriptionResets() {
        val prepared = CountDownLatch(1)
        var firstFrames = 0
        var renderingStarts = 0
        lateinit var player: TestPlayer
        instrumentation.runOnMainSync {
            player = TestPlayer(instrumentation.targetContext, autoPlay = false)
            player.setPlayerEventListener(object : Events() {
                override fun onPrepared() { prepared.countDown() }
                override fun onInfo(what: Int, extra: Int) {
                    if (what == AbstractPlayer.MEDIA_INFO_RENDERING_START) renderingStarts++
                }
            })
            player.setOnRenderedFirstFrameListener { firstFrames++ }
            player.initPlayer()
            player.prepareSilence()
        }
        try {
            assertTrue("Paused media did not prepare", prepared.await(10, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                assertFalse(player.hasRenderedFirstFrame())
                assertTrue(player.isAudioOnlyReady())
                assertEquals(0, firstFrames)
                assertEquals(0, renderingStarts)
                // Exercise the Exo callback boundary independently of prepare/playing events.
                player.onRenderedFirstFrame()
                player.onRenderedFirstFrame()
                assertTrue(player.hasRenderedFirstFrame())
                assertEquals(1, firstFrames)
                assertEquals(0, renderingStarts)
                player.setOnRenderedFirstFrameListener { firstFrames++ }
                assertEquals(2, firstFrames)
                player.reset()
                assertFalse(player.hasRenderedFirstFrame())
                assertFalse(player.isAudioOnlyReady())
                player.setOnRenderedFirstFrameListener { firstFrames++ }
                assertEquals(2, firstFrames)
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }
    }

    @Test
    fun audioOnlyPlaybackKeepsPlayingEventWithoutInventingVideoFirstFrame() {
        val started = CountDownLatch(1)
        var firstFrames = 0
        lateinit var player: TestPlayer
        instrumentation.runOnMainSync {
            player = TestPlayer(instrumentation.targetContext, autoPlay = true)
            player.setPlayerEventListener(object : Events() {
                override fun onInfo(what: Int, extra: Int) {
                    if (what == AbstractPlayer.MEDIA_INFO_RENDERING_START) started.countDown()
                }
            })
            player.setOnRenderedFirstFrameListener { firstFrames++ }
            player.initPlayer()
            player.prepareSilence()
        }
        try {
            assertTrue("Audio-only content never entered PLAYING", started.await(10, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                assertEquals(0, firstFrames)
                assertFalse(player.hasRenderedFirstFrame())
                assertTrue(player.isAudioOnlyReady())
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }
    }

    private fun recordingClient(requests: MutableList<Request>) = OkHttpClient.Builder().addInterceptor { chain ->
        requests.add(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(ResponseBody.create(MediaType.parse("video/mp4"), byteArrayOf(1, 2, 3))).build()
    }.build()

    private fun readRequest(source: HttpDataSource, path: String) {
        try {
            source.open(DataSpec.Builder().setUri(Uri.parse("https://headers.invalid/$path")).build())
        } finally {
            source.close()
        }
    }

    private class TestPlayer(context: Context, autoPlay: Boolean) : ExoMediaPlayer(context) {
        init { setPlayWhenPrepared(autoPlay) }
        fun prepareSilence() {
            mMediaSource = SilenceMediaSource.Factory().setDurationUs(2_000_000).createMediaSource()
            prepareAsync()
        }
    }

    private open class Events : AbstractPlayer.PlayerEventListener {
        override fun onError() = Unit
        override fun onCompletion() = Unit
        override fun onInfo(what: Int, extra: Int) = Unit
        override fun onPrepared() = Unit
        override fun onVideoSizeChanged(width: Int, height: Int) = Unit
    }
}
