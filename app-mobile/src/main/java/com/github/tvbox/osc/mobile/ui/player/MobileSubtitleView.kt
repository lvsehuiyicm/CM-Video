package com.github.tvbox.osc.mobile.ui.player

import android.content.Context
import android.graphics.Color
import android.widget.FrameLayout
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import xyz.doikki.videoplayer.player.VideoView
import xyz.doikki.videoplayer.render.MeasureHelper

/** Keeps bitmap and styled text cues within the same viewport as the video. */
internal class MobileSubtitleView(context: Context) : FrameLayout(context) {
    internal val output = SubtitleView(context)
    private val measureHelper = MeasureHelper()
    private var videoWidth = 0
    private var videoHeight = 0
    private var screenScale = VideoView.SCREEN_SCALE_DEFAULT

    init {
        isClickable = false
        isFocusable = false
        output.isClickable = false
        addView(output)
    }

    fun setCues(cues: List<Cue>) = output.setCues(cues)

    fun clear() = output.clearCues()

    fun setVideoGeometry(width: Int, height: Int, scale: Int) {
        if (videoWidth == width && videoHeight == height && screenScale == scale) return
        videoWidth = width
        videoHeight = height
        screenScale = scale
        measureHelper.setVideoSize(width, height)
        measureHelper.setScreenScale(scale)
        requestLayout()
    }

    fun setSubtitleSize(size: Int) = output.setTextSizeScale(size / 24f)

    /**
     * 字幕整体上移多少（画面高度的比例）。SubtitleView 的 bottomPosition 是「往上挪」的量，
     * 不是「离顶部的位置」：以前填的 0.78 / 0.60 会把字幕抬到画面顶上，而且「中」比「高」还高。
     * 低 = 0 保留 PGS / ASS 自带的位置。
     */
    fun setSubtitlePosition(level: Int) {
        output.setBottomPosition(subtitleLift(level))
    }

    fun setSubtitleOffset(percent: Int) {
        output.setBottomPosition(percent.coerceIn(0, 60) / 100f)
    }

    fun setSubtitleStyle(color: Int, stroke: Boolean) {
        output.setStyle(CaptionStyleCompat(color, Color.TRANSPARENT, Color.TRANSPARENT,
            if (stroke) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_NONE,
            Color.BLACK, null))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        val size = if (screenScale == VideoView.SCREEN_SCALE_MATCH_PARENT) intArrayOf(width, height)
            else measureHelper.doMeasure(widthMeasureSpec, heightMeasureSpec)
        output.measure(MeasureSpec.makeMeasureSpec(size[0], MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(size[1], MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val x = (width - output.measuredWidth) / 2
        val y = (height - output.measuredHeight) / 2
        output.layout(x, y, x + output.measuredWidth, y + output.measuredHeight)
    }
}

/** 字幕位置档位对应的上移量（画面高度的比例）：低 0、中 0.10、高 0.20。内挂和外挂字幕共用 */
internal fun subtitleLift(level: Int): Float = when (level) {
    1 -> 0.10f
    2 -> 0.20f
    else -> 0f
}

/** 外挂字幕（SimpleSubtitleView）贴底的基础留白，和「低」档一致 */
internal const val SubtitleBaseGap = 0.06f
