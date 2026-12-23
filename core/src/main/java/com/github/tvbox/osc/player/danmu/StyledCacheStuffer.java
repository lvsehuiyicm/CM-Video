package com.github.tvbox.osc.player.danmu;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.TextPaint;

import master.flame.danmaku.danmaku.model.BaseDanmaku;
import master.flame.danmaku.danmaku.model.android.SimpleTextCacheStuffer;

/**
 * 在绘制阶段套用 {@link DanmuStyle} 的配色：随机色池取一种颜色、渐变色池取一组颜色画线性渐变，
 * 深色填充自动换白色描边。弹幕数据里始终保存原始颜色，切换配色只需让引擎重建缓存。
 *
 * danmaku.tag 存所选颜色/渐变的共享对象：引擎复用缓存位图时会比较 tag，
 * 相同配色的弹幕才会复用同一张缓存。
 */
public class StyledCacheStuffer extends SimpleTextCacheStuffer {

    private final Paint.FontMetrics metrics = new Paint.FontMetrics();

    /** 测量在建缓存之前，这里先把配色写进 tag，缓存复用比较时才拿得到 */
    @Override
    public void measure(BaseDanmaku danmaku, TextPaint paint, boolean fromWorkerThread) {
        resolve(danmaku);
        super.measure(danmaku, paint, fromWorkerThread);
    }

    @Override
    protected void drawStroke(BaseDanmaku danmaku, String lineText, Canvas canvas, float left, float top, Paint paint) {
        Object pick = resolve(danmaku);
        if (pick != null) {
            int fill = pick instanceof int[] ? averageOf((int[]) pick) : ((Integer) pick);
            int alpha = paint.getAlpha();
            paint.setColor(DanmuStyle.isLight(fill) ? Color.BLACK : Color.WHITE);
            paint.setAlpha(alpha);
        }
        super.drawStroke(danmaku, lineText, canvas, left, top, paint);
    }

    @Override
    protected void drawText(BaseDanmaku danmaku, String lineText, Canvas canvas, float left, float top, TextPaint paint, boolean fromWorkerThread) {
        Object pick = resolve(danmaku);
        if (pick == null) {
            super.drawText(danmaku, lineText, canvas, left, top, paint, fromWorkerThread);
            return;
        }
        int alpha = paint.getAlpha();
        if (pick instanceof int[]) {
            String text = lineText != null ? lineText : String.valueOf(danmaku.text);
            float width = paint.measureText(text);
            paint.getFontMetrics(metrics);
            paint.setColor(Color.WHITE);
            paint.setAlpha(alpha);
            paint.setShader(DanmuStyle.current().gradientShader((int[]) pick,
                    left, top + metrics.ascent, left + width, top + metrics.descent));
            try {
                super.drawText(danmaku, lineText, canvas, left, top, paint, fromWorkerThread);
            } finally {
                paint.setShader(null);
            }
        } else {
            paint.setColor((Integer) pick);
            paint.setAlpha(alpha);
            super.drawText(danmaku, lineText, canvas, left, top, paint, fromWorkerThread);
        }
    }

    /** 返回这条弹幕要用的颜色（Integer）或渐变（int[]）；保持原色返回 null */
    private Object resolve(BaseDanmaku danmaku) {
        // 特效弹幕自带配色，不进随机/渐变池，皮肤标记也不能被覆盖
        if (DanmuEffect.of(danmaku) != null) return null;
        DanmuStyle style = DanmuStyle.current();
        if (!style.recolors(danmaku.textColor)) {
            danmaku.tag = null;
            return null;
        }
        int seed = DanmuStyle.seedOf(danmaku.index, danmaku.text);
        Object pick = style.colorMode == DanmuStyle.COLOR_GRADIENT
                ? style.pickGradient(seed)
                : style.boxedColor(seed);
        danmaku.tag = pick;
        return pick;
    }

    private static int averageOf(int[] colors) {
        int r = 0, g = 0, b = 0;
        for (int c : colors) {
            r += Color.red(c);
            g += Color.green(c);
            b += Color.blue(c);
        }
        int n = Math.max(1, colors.length);
        return Color.rgb(r / n, g / n, b / n);
    }
}
