package com.github.tvbox.osc.player.danmu

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.data.PlayRequest
import com.github.tvbox.osc.mobile.ui.player.PlayerSession
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.doikki.videoplayer.player.VideoView
import xyz.doikki.videoplayer.render.IRenderView

class DanmakuLetterboxTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun fullscreenSurfaceVideo() = checkPlayback(render = 1)
    @Test fun fullscreenTextureVideo() = checkPlayback(render = 0)

    private fun checkPlayback(render: Int) {
        val clip = File.createTempFile("letterbox", ".mp4", instrumentation.targetContext.cacheDir)
        val prefs = mapOf(
            HawkConfig.PLAY_TYPE to 2,
            HawkConfig.PLAY_RENDER to render,
            HawkConfig.DANMU_ENGINE to 0,
            HawkConfig.DANMU_OPEN to true,
            HawkConfig.PLAY_SCALE to VideoView.SCREEN_SCALE_16_9,
        )
        val original = prefs.mapValues { Hawk.get<Any?>(it.key, null) }
        try {
            instrumentation.context.assets.open("drama-preload-test.mp4").use { input -> clip.outputStream().use(input::copyTo) }
            prefs.forEach { (key, value) -> Hawk.put(key, value) }
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                lateinit var dialog: Dialog
                lateinit var player: PlayerSession
                scenario.onActivity { activity ->
                    // Use a contrasting window underneath in place of a device-specific wallpaper.
                    activity.setContentView(View(activity).apply { setBackgroundColor(Color.MAGENTA) })
                    dialog = Dialog(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen)
                    val window = checkNotNull(dialog.window)
                    window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                    WindowCompat.setDecorFitsSystemWindows(window, false)
                    player = PlayerSession(activity)
                    dialog.setContentView(player.host)
                    dialog.show()
                    window.setLayout(-1, -1)
                    WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
                    val xml = (0..30).joinToString("", "<i>", "</i>") { "<d p=\"$it,5,25,16777215,0,0,0,1\">TEST</d>" }
                    player.play(PlayRequest("Letterbox", clip.toURI().toString(), emptyMap(), danmaku = xml))
                }
                try {
                    fun checkFrame(showComments: Boolean) {
                        val deadline = SystemClock.uptimeMillis() + 12_000
                        var host = Rect()
                        var picture = Rect()
                        do {
                            scenario.onActivity {
                                host = player.host.screenBounds()
                                picture = player.videoView.renderView()?.screenBounds() ?: Rect()
                            }
                            val shot = instrumentation.uiAutomation.takeScreenshot()
                            try {
                                if (host == Rect(0, 0, shot.width, shot.height) && host.contains(picture) &&
                                    shot.hasTestPattern() && shot.hasTopComment() == showComments) {
                                    shot.assertBlackMargins(picture)
                                    return
                                }
                            } finally {
                                shot.recycle()
                            }
                            SystemClock.sleep(100)
                        } while (SystemClock.uptimeMillis() < deadline)
                        throw AssertionError("No fullscreen video frame with comments=$showComments, render=$render, host=$host video=$picture")
                    }
                    checkFrame(showComments = true)
                    scenario.onActivity { assertTrue(!player.toggleDanmaku()) }
                    checkFrame(showComments = false)
                    scenario.onActivity {
                        player.updateScale(VideoView.SCREEN_SCALE_DEFAULT)
                        assertTrue(player.toggleDanmaku())
                    }
                    checkFrame(showComments = true)
                } finally {
                    scenario.onActivity {
                        player.release()
                        dialog.dismiss()
                    }
                }
            }
        } finally {
            for ((key, value) in original) if (value != null) Hawk.put(key, value) else Hawk.delete(key)
            clip.delete()
        }
    }

    private fun View.renderView(): View? = when (this) {
        is IRenderView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).renderView() }
        else -> null
    }

    private fun Bitmap.assertBlackMargins(picture: Rect) {
        val samples = mutableListOf<Pair<Int, Int>>()
        if (picture.top > 2) {
            samples += width / 8 to picture.top / 2
            samples += width / 8 to (picture.bottom + height) / 2
        }
        if (picture.left > 2) {
            samples += picture.left / 2 to height / 2
            samples += (picture.right + width) / 2 to height / 2
        }
        assertTrue("Test frame needs visible margins, video=$picture", samples.isNotEmpty())
        for ((x, y) in samples) assertEquals("Margin at $x,$y, video=$picture", Color.BLACK, getPixel(x, y))
    }

    private fun View.screenBounds(): Rect {
        val origin = IntArray(2)
        getLocationOnScreen(origin)
        return Rect(origin[0], origin[1], origin[0] + width, origin[1] + height)
    }

    // The generated H.264 fixture has saturated color bars in the middle third.
    private fun Bitmap.hasTestPattern(): Boolean {
        var green = false
        var red = false
        for (x in width / 4 until width * 3 / 4 step 2) {
            val pixel = getPixel(x, height / 2)
            green = green || (Color.green(pixel) > 100 && Color.red(pixel) < 80 && Color.blue(pixel) < 80)
            red = red || (Color.red(pixel) > 150 && Color.green(pixel) < 80 && Color.blue(pixel) < 80)
        }
        return green && red
    }

    private fun Bitmap.hasTopComment(): Boolean = (0 until height / 8).any { y ->
        (width / 3 until width * 2 / 3 step 2).any { x ->
            val color = getPixel(x, y)
            Color.red(color) > 160 && Color.green(color) > 160 && Color.blue(color) > 160
        }
    }
}
