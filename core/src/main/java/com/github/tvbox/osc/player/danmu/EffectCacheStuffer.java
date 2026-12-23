package com.github.tvbox.osc.player.danmu;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.text.TextPaint;

import master.flame.danmaku.danmaku.model.BaseDanmaku;
import master.flame.danmaku.danmaku.model.android.AndroidDisplayer;

/**
 * 在 {@link StyledCacheStuffer} 之上加一层特效：
 * measure 按条数挑出要带皮肤的弹幕并把底板尺寸撑进 paintWidth/paintHeight（走同一套排版），
 * drawDanmaku 把底板、演员名字和文字烘焙进引擎的绘制缓存，drawCache 再逐帧叠加会动的部分。
 */
public class EffectCacheStuffer extends StyledCacheStuffer {

    @Override
    public void measure(BaseDanmaku danmaku, TextPaint paint, boolean fromWorkerThread) {
        if (!DanmuEffectPlanner.enabled()) {
            DanmuEffect.detach(danmaku);
        } else if (DanmuEffect.of(danmaku) == null) {
            DanmuEffect effect = DanmuEffectPlanner.decide(danmaku);
            if (effect != null) DanmuEffect.attach(danmaku, effect);
        }
        super.measure(danmaku, paint, fromWorkerThread);
        DanmuEffect effect = DanmuEffect.of(danmaku);
        if (effect == null || danmaku.lines != null) return;
        float fontSize = paint.getTextSize();
        DanmuEffect.Layout layout = effect.layout(paint, fontSize, danmaku.index);
        DanmuEffect.rememberFontSize(danmaku, fontSize);
        danmaku.paintWidth += layout.horizontal();
        danmaku.paintHeight += layout.vertical();
    }

    @Override
    public void drawDanmaku(BaseDanmaku danmaku, Canvas canvas, float left, float top,
                            boolean fromWorkerThread, AndroidDisplayer.DisplayerConfig config) {
        DanmuEffect effect = DanmuEffect.of(danmaku);
        if (effect == null || danmaku.lines != null) {
            super.drawDanmaku(danmaku, canvas, left, top, fromWorkerThread, config);
            return;
        }
        config.definePaintParams(fromWorkerThread);
        TextPaint paint = config.getPaint(danmaku, fromWorkerThread);
        config.applyPaintConfig(danmaku, paint, false);
        float fontSize = paint.getTextSize();
        DanmuEffect.Layout layout = effect.layout(paint, fontSize, danmaku.index);
        int alpha = paint.getAlpha();
        float width = danmaku.paintWidth;
        float height = danmaku.paintHeight;

        effect.drawFrame(canvas, paint, layout, left, top, width, height, alpha);

        String text = danmaku.text == null ? "" : danmaku.text.toString();
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(alpha);
        if (effect.wantsGradient()) {
            paint.setColor(0xFFFFFFFF);
            paint.setShader(effect.textShader(left + layout.textLeft, top + layout.padTop,
                    width - layout.horizontal()));
        } else {
            paint.setShader(null);
            paint.setColor(effect.textColor());
        }
        canvas.drawText(text, left + layout.textLeft,
                top + layout.padTop - paint.ascent(), paint);
        resetPaint(paint);
    }

    @Override
    public boolean drawCache(BaseDanmaku danmaku, Canvas canvas, float left, float top,
                             Paint alphaPaint, TextPaint paint) {
        DanmuEffect effect = DanmuEffect.of(danmaku);
        if (effect == null || paint == null) {
            return super.drawCache(danmaku, canvas, left, top, alphaPaint, paint);
        }
        long tick = SystemClock.uptimeMillis();
        boolean drawn = super.drawCache(danmaku, canvas, left, top, alphaPaint, paint);
        if (drawn) {
            float fontSize = DanmuEffect.fontSizeOf(danmaku);
            if (fontSize <= 0) fontSize = paint.getTextSize();
            DanmuEffect.Layout layout = effect.layout(paint, fontSize, danmaku.index);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setAlpha(alphaPaint == null ? 255 : alphaPaint.getAlpha());
            effect.drawOverlay(canvas, paint, layout, left, top,
                    danmaku.paintWidth, danmaku.paintHeight, tick, danmaku.index,
                    paint.getAlpha(), DanmuEffect.overlayStateOf(danmaku));
            resetPaint(paint);
        }
        return drawn;
    }

    /** 引擎复用同一个 TextPaint 画后面的普通弹幕，这里把改过的状态恢复掉 */
    private static void resetPaint(TextPaint paint) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setFakeBoldText(false);
    }
}
