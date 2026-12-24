package com.github.tvbox.osc.mobile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.util.Base64
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.gif.GifDecoder
import coil3.gif.MovieDrawable
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Scale
import coil3.size.ScaleDrawable
import coil3.size.Size
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression for upstream issue 149: GIFs briefly drawn at tiny bounds during a transition. */
@SdkSuppress(minSdkVersion = 28)
class GifDecoderRegressionTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun legacyDecoderReproducesTheReportedZeroSizedBitmapCrash() {
        val loader = ImageLoader.Builder(context)
            .memoryCache(null)
            .diskCache(null)
            .components { add(GifDecoder.Factory()) }
            .build()
        try {
            val drawable = decodeGif(loader)
            assertTrue(drawable is MovieDrawable)
            drawAt(drawable, 64, 16)
            val error = assertThrows(IllegalArgumentException::class.java) {
                drawAt(drawable, 1, 1)
            }
            assertTrue(error.message.orEmpty().contains("width and height must be > 0"))
        } finally {
            loader.shutdown()
        }
    }

    @Test fun applicationDecoderPreservesAnimationAndHandlesTinyOrEmptyBounds() {
        // Exercise MobileApp's real registry, rather than a separately configured test loader.
        val drawable = decodeGif(SingletonImageLoader.get(context))
        assertTrue("Modern Android must use the system animated decoder", drawable is ScaleDrawable)
        val child = (drawable as ScaleDrawable).child
        assertTrue("GIF must stay animated", child is AnimatedImageDrawable)
        assertEquals(8, drawable.intrinsicWidth)
        assertEquals(2, drawable.intrinsicHeight)
        listOf(64 to 16, 1 to 1, 0 to 1, 1 to 0, 0 to 0, 64 to 16).forEach { (w, h) ->
            drawAt(drawable, w, h)
        }
    }

    private fun decodeGif(loader: ImageLoader): Drawable = runBlocking {
        val result = loader.execute(
            ImageRequest.Builder(context)
                .data(Base64.decode(ANIMATED_GIF, Base64.DEFAULT))
                .size(Size.ORIGINAL)
                .scale(Scale.FIT)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.DISABLED)
                .build(),
        )
        assertTrue("Local animated GIF must decode successfully: $result", result is SuccessResult)
        (result as SuccessResult).image.asDrawable(context.resources)
    }

    private fun drawAt(drawable: Drawable, width: Int, height: Int) {
        val bitmap = Bitmap.createBitmap(64, 16, Bitmap.Config.ARGB_8888)
        try {
            drawable.setBounds(0, 0, width, height)
            drawable.draw(Canvas(bitmap))
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        // Two 8x2 frames (red and blue), 100 ms each; the wide aspect ratio exposes rounding to zero.
        const val ANIMATED_GIF =
            "R0lGODlhCAACAIEAAP8AAAAAAAAAAAAAACH5BAAKAAAAIf8LTkVUU0NBUEUyLjADAQAAACwAAAAACAACAAAICQABCBxIsCCAgAAh+QQACgAAACH/C05FVFNDQVBFMi4wAwEAAAAsAAAAAAgAAgCBAAD/AAAAAAAAAAAACAkAAQgcSLAggIAAOw=="
    }
}
