package com.github.tvbox.osc.player.danmu

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.util.DanmuAvatarPool
import java.io.File
import java.io.FileOutputStream
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.android.AndroidDisplayer
import master.flame.danmaku.danmaku.model.android.DanmakuContext
import master.flame.danmaku.danmaku.util.DanmakuUtils
import org.junit.Assert.assertTrue
import org.junit.Test

/** 离屏把每种特效皮肤画成图，检查底板、行首标记、演员名字和文字有没有错位 */
class DanmuEffectRenderTest {

    private val width = 1080

    @Test
    fun renderAllSkins() {
        render(44f, "danmu-effects-large.png")
        render(28f, "danmu-effects-small.png")
    }

    private fun render(fontSize: Float, fileName: String) {
        val context = DanmakuContext.create()
        val stuffer = EffectCacheStuffer()
        context.setCacheStuffer(stuffer, null)
        val rowHeight = (fontSize * 3.4f).toInt()
        val displayer = AndroidDisplayer()
        displayer.setCacheStuffer(stuffer)
        displayer.setSize(width, rowHeight * 10)
        displayer.setDensities(2f, 480, 2f)
        displayer.setTransparency(255)

        val avatar = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        Canvas(avatar).drawColor(Color.rgb(96, 148, 208))
        DanmuAvatarPool.setCast(
            listOf(
                DanmuAvatarPool.Actor("陈坤", "test://chenkun"),
                DanmuAvatarPool.Actor("周迅", "test://zhouxun"),
                DanmuAvatarPool.Actor("一个特别长的演员名字", "test://long"),
            ),
        )
        DanmuAvatarPool.putBitmap("test://chenkun", avatar)

        val bitmap = Bitmap.createBitmap(width, rowHeight * 10, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(44, 48, 56))
        displayer.canvas = canvas

        // 每行一套：皮肤 + 用哪个演员当徽章
        val rows = mutableListOf<Pair<DanmuEffect, Int>>()
        DanmuEffect.values().forEach { rows += it to 0 }
        rows += DanmuEffect.BADGE to 1 // 没头像，走首字兜底
        rows += DanmuEffect.BADGE to 2 // 超长名字，看截断
        rows += DanmuEffect.HEART to 0
        rows += DanmuEffect.SWORD to 0

        rows.forEachIndexed { index, (effect, actorIndex) ->
            val danmaku = context.mDanmakuFactory.createDanmaku(BaseDanmaku.TYPE_SCROLL_RL, context)
            danmaku.textSize = fontSize
            danmaku.textColor = Color.WHITE
            danmaku.textShadowColor = Color.BLACK
            danmaku.flags = context.mGlobalFlagValues
            danmaku.index = actorIndex
            DanmakuUtils.fillText(danmaku, "这段剧情太上头了哈哈")
            DanmuEffect.attach(danmaku, effect)
            danmaku.measure(displayer, false)

            val top = rowHeight * index + fontSize
            canvas.save()
            canvas.translate(fontSize, top)
            danmaku.draw(displayer)
            canvas.restore()

            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
            paint.textSize = fontSize
            val layout = effect.layout(paint, fontSize, danmaku.index)
            paint.alpha = 255
            canvas.save()
            canvas.translate(fontSize, 0f)
            effect.drawOverlay(
                canvas, paint, layout, 0f, top, danmaku.paintWidth,
                danmaku.paintHeight, 700L, danmaku.index, 255,
            )
            canvas.restore()
        }

        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        val file = File(dir, fileName)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }
}
