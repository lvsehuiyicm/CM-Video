package xyz.doikki.videoplayer.exo

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.media3.common.MimeTypes
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.player.ExoPlayer
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class MobilePlaybackPortTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private class Inspectable(context: Context) : ExoPlayer(context) {
        init { setPlayWhenPrepared(false) }
        val engine get() = mInternalPlayer
    }

    private fun fixture(name: String): File = File(instrumentation.targetContext.cacheDir, name).also { file ->
        instrumentation.context.assets.open("media3/$name").use { input -> file.outputStream().use { input.copyTo(it) } }
    }

    private fun await(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        while (SystemClock.elapsedRealtime() < deadline) {
            var done = false
            instrumentation.runOnMainSync { done = condition() }
            if (done) return
            SystemClock.sleep(40)
        }
        fail(message)
    }

    @Test fun decodeModeSwitchKeepsManualTracksPauseAndPosition() {
        val file = fixture("tracks-and-subtitles.mkv")
        lateinit var player: Inspectable
        instrumentation.runOnMainSync {
            player = Inspectable(instrumentation.targetContext)
            player.initPlayer()
            player.setDataSource(file.toURI().toString(), null)
            player.prepareAsync()
        }
        try {
            await("video did not prepare") { player.engine.playbackState == Player.STATE_READY }
            instrumentation.runOnMainSync {
                player.setTrack(player.trackInfo.audio[1], "")
                player.setTrack(player.trackInfo.subtitle.first(), "")
                player.seekTo(2500)
            }
            await("manual audio not selected") { player.trackInfo.audio[1].selected }
            for (mode in listOf(MobileDecodeTrackSelector.PLATFORM, MobileDecodeTrackSelector.AUTO)) {
                instrumentation.runOnMainSync { player.setDecodeModes(mode, mode) }
                await("decoder switch lost manual tracks or pause/position") {
                    player.trackInfo.audio[1].selected && player.trackInfo.subtitle.first().selected &&
                        !player.engine.playWhenReady && kotlin.math.abs(player.currentPosition - 2500) < 100 &&
                        player.engine.playbackState == Player.STATE_READY
                }
            }
            instrumentation.runOnMainSync { assertNull(player.engine.playerError) }
        } finally {
            instrumentation.runOnMainSync { player.release() }
            file.delete()
        }
    }

    @Test fun externalSupReplacesSelectedTextTrackAndRendersBitmapAfterSeek() {
        val video = fixture("tracks-and-subtitles.mkv")
        val sup = fixture("bitmap-subtitles.sup")
        var sawBitmap = false
        lateinit var player: Inspectable
        instrumentation.runOnMainSync {
            player = Inspectable(instrumentation.targetContext)
            player.initPlayer()
            player.setOnCuesListener { cues -> if (cues.any { it.bitmap != null }) sawBitmap = true }
            player.setDataSource(video.toURI().toString(), null)
            player.prepareAsync()
        }
        try {
            await("video did not prepare") { player.engine.playbackState == Player.STATE_READY }
            instrumentation.runOnMainSync {
                player.setTrack(player.trackInfo.subtitle.first(), "")
                player.seekTo(1500)
                player.setExternalPgsSubtitle(sup.toURI().toString())
            }
            await("external PGS not selected / bitmap not delivered") {
                sawBitmap && player.engine.currentTracks.groups.any { group ->
                    (0 until group.length).any { group.isTrackSelected(it) && group.getTrackFormat(it).label == "外挂 PGS" }
                }
            }
            instrumentation.runOnMainSync {
                assertFalse(player.engine.playWhenReady)
                assertEquals(1500L, player.currentPosition)
                assertTrue(player.trackInfo.subtitle.first { it.selected }.bitmapSubtitle)
                assertNull(player.engine.playerError)
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
            video.delete()
            sup.delete()
        }
    }

    @Test fun isoPreparesAndChapterAndEditionSelectionReachThePlayer() {
        val file = fixture("chapters-and-editions.iso")
        val sup = fixture("bitmap-subtitles.sup")
        lateinit var player: Inspectable
        instrumentation.runOnMainSync {
            player = Inspectable(instrumentation.targetContext)
            player.initPlayer()
            player.setDataSource(file.toURI().toString(), null)
            player.prepareAsync()
        }
        try {
            await("ISO did not prepare with chapters and editions") {
                player.engine.playbackState == Player.STATE_READY && player.discEditions.size == 2 && player.discChapters.size == 2
            }
            instrumentation.runOnMainSync { player.setExternalPgsSubtitle(sup.toURI().toString()) }
            await("Merging a SUP track lost ISO navigation") {
                player.engine.playbackState == Player.STATE_READY && player.discEditions.size == 2 && player.discChapters.size == 2
            }
            var target = -1
            instrumentation.runOnMainSync {
                player.selectDiscChapter(player.discChapters[1])
                assertEquals(30_000L, player.currentPosition)
                val other = player.discEditions.first { !it.selected }
                target = other.index
                player.selectDiscEdition(other)
            }
            await("ISO edition switch failed") {
                player.discEditions.any { it.index == target && it.selected } && player.discChapters.size == 2 &&
                    player.engine.playbackState == Player.STATE_READY
            }
            instrumentation.runOnMainSync {
                assertFalse(player.engine.playWhenReady)
                assertNull(player.engine.playerError)
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
            file.delete()
            sup.delete()
        }
    }

    @Test fun armFfmpegVideoReallyDecodesAndRendersAFrame() {
        assumeTrue("Actual ARM FFmpeg video test requires an ARM device",
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" })
        val file = fixture("tracks-and-subtitles.mkv")
        lateinit var player: Inspectable
        lateinit var texture: android.graphics.SurfaceTexture
        lateinit var surface: android.view.Surface
        instrumentation.runOnMainSync {
            player = Inspectable(instrumentation.targetContext)
            player.initPlayer()
            player.setDecodeModes(MobileDecodeTrackSelector.AUTO, MobileDecodeTrackSelector.SOFTWARE)
            texture = android.graphics.SurfaceTexture(false)
            texture.setDefaultBufferSize(320, 180)
            surface = android.view.Surface(texture)
            player.engine.setVideoSurface(surface)
            player.setDataSource(file.toURI().toString(), null)
            player.prepareAsync()
            player.start()
        }
        try {
            await("ARM FFmpeg video did not render a frame") { player.hasRenderedFirstFrame() }
            instrumentation.runOnMainSync {
                assertTrue(player.playbackDiagnostics["视频解码器"].orEmpty().contains("ffmpeg", ignoreCase = true))
                assertNull(player.engine.playerError)
            }
        } finally {
            instrumentation.runOnMainSync { player.release(); surface.release(); texture.release() }
            file.delete()
        }
    }

    @Test fun pairedArmNativeLibrariesActuallyLoadAndAdvertiseVideoDecoders() {
        assumeTrue("Pinned native SDK has ARM ABIs; x86 emulator cannot validate ARM JNI",
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" })
        assertTrue(FfmpegLibrary.isAvailable())
        for (mime in listOf(MimeTypes.VIDEO_H264, MimeTypes.VIDEO_H265)) {
            assertTrue("Missing software video decoder for $mime",
                FfmpegLibrary.supportsVideoOutput(Format.Builder().setSampleMimeType(mime).setWidth(320).setHeight(180).build()))
        }
    }
}
