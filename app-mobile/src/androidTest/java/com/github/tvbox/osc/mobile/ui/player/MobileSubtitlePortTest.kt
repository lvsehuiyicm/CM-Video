package com.github.tvbox.osc.mobile.ui.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.pgs.PgsParser
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import xyz.doikki.videoplayer.player.VideoView

class MobileSubtitlePortTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun parse(): List<CuesWithTiming> {
        val data = instrumentation.context.assets.open("media3/bitmap-subtitles.sup").use { it.readBytes() }
        val result = mutableListOf<CuesWithTiming>()
        PgsParser().parse(data, SubtitleParser.OutputOptions.allCues()) { result.add(it) }
        return result
    }

    @Test fun supRetainsTimingMultipleObjectsPaletteReuseAndCrop() {
        val result = parse()
        assertEquals(2, result.size)
        assertEquals(1_000_000L, result[0].startTimeUs)
        assertEquals(1_000_000L, result[0].durationUs)
        assertEquals(2, result[0].cues.size)
        assertEquals(16, result[0].cues[0].bitmap!!.width)
        assertEquals(Color.WHITE, result[0].cues[0].bitmap!!.getPixel(0, 0))
        assertEquals(48f / 192f, result[0].cues[0].position, .0001f)
        assertEquals(81f / 108f, result[0].cues[0].line, .0001f)
        assertEquals(2_000_000L, result[1].startTimeUs)
        assertEquals(2_000_000L, result[1].durationUs)
        assertEquals(1, result[1].cues.size)
        assertEquals(8, result[1].cues[0].bitmap!!.width)
        assertEquals(Color.WHITE, result[1].cues[0].bitmap!!.getPixel(0, 0))
    }

    @Test fun bitmapCuesRenderInVideoViewportAndClearWithoutGhosts() {
        val cues = parse()[0].cues
        instrumentation.runOnMainSync {
            val view = MobileSubtitleView(instrumentation.targetContext)
            view.setVideoGeometry(1920, 1080, VideoView.SCREEN_SCALE_DEFAULT)
            view.setCues(cues)
            fun draw(): Bitmap {
                val spec = View.MeasureSpec.makeMeasureSpec(384, View.MeasureSpec.EXACTLY)
                view.measure(spec, spec)
                view.layout(0, 0, 384, 384)
                return Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            }
            val frame = draw()
            assertEquals(216, view.output.height)
            assertEquals(84, view.output.top)
            assertEquals(Color.WHITE, frame.getPixel(112, 254))
            assertTrue(Color.red(frame.getPixel(240, 254)) > 200)
            assertEquals(Color.TRANSPARENT, frame.getPixel(112, 50))
            view.clear()
            assertEquals(Color.TRANSPARENT, draw().getPixel(112, 254))
            view.setVideoGeometry(1920, 1080, VideoView.SCREEN_SCALE_MATCH_PARENT)
            draw()
            assertEquals(384, view.output.height)
            assertEquals(0, view.output.top)
        }
    }
}
