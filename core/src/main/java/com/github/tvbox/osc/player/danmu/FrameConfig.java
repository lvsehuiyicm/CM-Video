package com.github.tvbox.osc.player.danmu;

import android.graphics.Typeface;

import com.github.tvbox.osc.util.DanmuHelper;

/**
 * 逐帧引擎的显示参数快照。设置变化时整体换一份，绘制和测量阶段只读它，不碰 Hawk。
 */
final class FrameConfig {
    final int maxLines;
    /** 滚动时长系数，越大越慢（与旧引擎的 scrollSpeedFactor 同义） */
    final float speedFactor;
    final int alpha;
    final float sizeScale;
    final float strokeWidth;
    final int strokeStyle;
    final int margin;
    final DanmuStyle style;
    final Typeface typeface;

    private FrameConfig(int maxLines, float speedFactor, float alpha, float sizeScale,
                        int stroke, int margin, DanmuStyle style) {
        this.maxLines = Math.max(1, Math.min(FrameLanes.MAX_LANES, maxLines));
        this.speedFactor = !Float.isNaN(speedFactor) && !Float.isInfinite(speedFactor) && speedFactor > 0.05f ? speedFactor : 1f;
        this.alpha = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        this.sizeScale = !Float.isNaN(sizeScale) && !Float.isInfinite(sizeScale) && sizeScale > 0.05f ? sizeScale : 1f;
        this.strokeWidth = Math.max(0, stroke);
        this.strokeStyle = style.strokeStyle;
        this.margin = Math.max(0, margin);
        this.style = style;
        this.typeface = style.typeface();
    }

    static FrameConfig fromSettings() {
        return new FrameConfig(DanmuHelper.getMaxLine(), DanmuHelper.getSpeed(), DanmuHelper.getAlpha(),
                DanmuHelper.getSizeScale(), DanmuHelper.getStroke(), DanmuHelper.getMargin(), DanmuStyle.current());
    }

    static FrameConfig of(int maxLines, float speed, float alpha, float scale, int stroke, int margin) {
        return new FrameConfig(maxLines, speed, alpha, scale, stroke, margin, DanmuStyle.current());
    }

    /** 描边或阴影在文字右侧多占的宽度，和旧引擎的 getStrokeWidth 一致 */
    float strokeExtra() {
        if (strokeWidth <= 0) return 0f;
        return strokeStyle == DanmuStyle.STROKE_SHADOW ? strokeWidth + 1.5f : strokeWidth;
    }

    boolean hasShadow() {
        return strokeWidth > 0 && strokeStyle == DanmuStyle.STROKE_SHADOW;
    }

    boolean hasOutline() {
        return strokeWidth > 0 && strokeStyle != DanmuStyle.STROKE_SHADOW;
    }

    /** 行数、字号、速度、行距、字体变了：屏上弹幕的轨道和速度都要重排 */
    boolean sameLayout(FrameConfig other) {
        return other != null
                && maxLines == other.maxLines
                && speedFactor == other.speedFactor
                && sizeScale == other.sizeScale
                && margin == other.margin
                && typeface == other.typeface
                && strokeWidth == other.strokeWidth
                && strokeStyle == other.strokeStyle
                && sameEffects(style, other.style);
    }

    private static boolean sameEffects(DanmuStyle a, DanmuStyle b) {
        return a == b || (a.effectEnabled == b.effectEnabled && a.effectStep == b.effectStep
                && a.effectHeart == b.effectHeart && a.effectBlossom == b.effectBlossom
                && a.effectBadge == b.effectBadge && a.effectAurora == b.effectAurora
                && a.effectCandy == b.effectCandy && a.effectSword == b.effectSword);
    }

    /** 配色变更需要重录；透明度在最终合成时应用。 */
    boolean sameLook(FrameConfig other) {
        return other != null
                && strokeWidth == other.strokeWidth
                && strokeStyle == other.strokeStyle
                && style == other.style;
    }
}
