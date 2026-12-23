package com.github.tvbox.osc.player.danmu;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.os.Build;
import android.text.TextPaint;

import androidx.annotation.RequiresApi;

/**
 * 测量并录制弹幕：一条弹幕的字、描边、配色和特效底板画一次，存成 RenderNode（Android 10+，
 * 合成层由 GPU 按亚像素平移）或开了过滤的位图（更低版本）。
 *
 * 只在当前宿主的引擎线程使用。
 */
final class FrameSpriteRecorder {
    /** 超过它的弹幕不建合成层（GPU 纹理尺寸上限） */
    private static final int MAX_LAYER_SIZE = 4096;
    private static final long MAX_SPRITE_PIXELS = 2L * 1024L * 1024L;
    /** uncached 透明度分组层的上限为1MiB ARGB，避免长弹幕放大瞬时显存。 */
    private static final long MAX_UNCACHED_ALPHA_LAYER_PIXELS = 256L * 1024L;

    private final TextPaint fill = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final TextPaint stroke = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint.FontMetrics metrics = new Paint.FontMetrics();
    private final Rect glyphBounds = new Rect();
    private final float sizeFactor;
    // ARGB 等效预算：至多 32 MiB，也不超过当前进程最大堆的 1/8。
    private final long maxRecordedPixels = Math.max(256L * 1024L,
            Math.min(8L * 1024L * 1024L, Runtime.getRuntime().maxMemory() / 32L));
    /** 设置/字体变化时分帧双缓冲；总峰值仍限制在64MiB或最大堆1/4。 */
    private final long maxReplacementPixels = Math.max(maxRecordedPixels,
            Math.min(16L * 1024L * 1024L, Runtime.getRuntime().maxMemory() / 16L));
    private long recordedPixels;
    private boolean useNodes;

    FrameSpriteRecorder(float density) {
        // 与旧解析器一致：字号 × max(1, density - 0.6)
        sizeFactor = Math.max(1.0f, density - 0.6f);
        useNodes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
    }

    boolean usesNodes() {
        return useNodes;
    }

    /** 画布不是硬件加速时只能用位图 */
    void disableNodes() {
        useNodes = false;
    }

    /** 默认字号 25 的一行高度，决定轨道高度 */
    float baseLineHeight(FrameConfig config) {
        applyFont(fill, 25f * sizeFactor * config.sizeScale, config);
        fill.getFontMetrics(metrics);
        return metrics.descent - metrics.ascent + metrics.leading;
    }

    void measure(FrameSprite s, FrameConfig config) {
        float size = s.rawSize * sizeFactor * config.sizeScale;
        applyFont(fill, size, config);
        fill.getFontMetrics(metrics);
        s.textSize = size;
        s.ascent = metrics.ascent;
        s.descent = metrics.descent;
        float textWidth = 0f;
        float leftOverhang = 0f;
        int lineCount = s.lines == null ? 1 : s.lines.length;
        for (int i = 0; i < lineCount; i++) {
            String line = s.lines == null ? s.text : s.lines[i];
            if (line.isEmpty()) continue;
            fill.getTextBounds(line, 0, line.length(), glyphBounds);
            // 自定义字体的斜体、重音和 fallback emoji 可能伸出 advance 或默认字体行框。
            textWidth = Math.max(textWidth, Math.max(fill.measureText(line), glyphBounds.right));
            leftOverhang = Math.max(leftOverhang, -glyphBounds.left);
            s.ascent = Math.min(s.ascent, glyphBounds.top);
            s.descent = Math.max(s.descent, glyphBounds.bottom);
        }
        s.lineHeight = s.descent - s.ascent + metrics.leading;
        s.effect = null;
        s.layout = null;
        s.overlay = null;
        if (s.type == FrameComments.TYPE_SCROLL && s.lines == null && s.special == null) {
            s.effect = DanmuEffectPlanner.decide(true, false, s.index, s.text, config.style);
        }
        float extra = config.strokeExtra();
        if (s.effect != null) {
            s.layout = s.effect.layout(fill, size, s.index);
            s.overlay = new DanmuEffect.OverlayState();
            s.width = textWidth + extra + s.layout.horizontal();
            s.height = s.lineHeight + s.layout.vertical();
        } else {
            s.width = textWidth + extra;
            s.height = s.lineHeight * (s.lines == null ? 1 : s.lines.length);
        }
        s.pad = (float) Math.ceil(Math.max(extra, leftOverhang)) + 2f;
        s.measured = true;
    }

    /** 录制；尺寸异常时返回 false，调用方丢弃这条 */
    boolean record(FrameSprite s, FrameConfig config) {
        return record(s, config, maxRecordedPixels);
    }

    boolean recordReplacement(FrameSprite s, FrameConfig config, long currentReplacementPixels) {
        long estimateWidth = (long) Math.ceil(s.width + s.pad * 2f);
        long estimateHeight = (long) Math.ceil(s.height + s.pad * 2f);
        long estimate = estimateWidth > Long.MAX_VALUE / Math.max(1L, estimateHeight)
                ? Long.MAX_VALUE : estimateWidth * estimateHeight;
        if (currentReplacementPixels > maxRecordedPixels
                || estimate > maxRecordedPixels - currentReplacementPixels) return false;
        long limit = Math.min(maxReplacementPixels, maxRecordedPixels * 2L);
        return record(s, config, limit);
    }

    /**
     * 为缓存预算不足的替换条目准备直接绘制。保持与合成层相同的单条尺寸上限，避免极端文本
     * 在每帧绕过资源限制；面积只限制缓存，直接绘制不分配整条文字位图。
     */
    boolean allowUncachedDraw(FrameSprite s) {
        long width = (long) Math.ceil(s.width + s.pad * 2f);
        long height = (long) Math.ceil(s.height + s.pad * 2f);
        if (width <= 0 || height <= 0 || width > MAX_LAYER_SIZE * 2L
                || height > MAX_LAYER_SIZE) return false;
        s.contentWidth = (int) width;
        s.contentHeight = (int) height;
        s.drawUncached = true;
        return true;
    }

    /** 低频降级路径：按缓存时的画布坐标直接绘制，并在需要时对整条弹幕统一应用透明度。 */
    void drawUncached(Canvas canvas, FrameSprite s, FrameConfig config, int alpha) {
        int save = canvas.save();
        try {
            long pixels = (long) s.contentWidth * s.contentHeight;
            boolean groupedAlpha = alpha < 255 && pixels <= MAX_UNCACHED_ALPHA_LAYER_PIXELS;
            if (groupedAlpha) {
                canvas.saveLayerAlpha(0f, 0f, s.contentWidth, s.contentHeight,
                        Math.max(0, alpha));
            }
            canvas.translate(s.pad, s.pad);
            drawContent(canvas, s, config, groupedAlpha ? 255 : alpha);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private boolean record(FrameSprite s, FrameConfig config, long budget) {
        release(s);
        int w = (int) Math.ceil(s.width + s.pad * 2f);
        int h = (int) Math.ceil(s.height + s.pad * 2f);
        if (w <= 0 || h <= 0 || w > MAX_LAYER_SIZE * 2 || h > MAX_LAYER_SIZE) return false;
        long pixels = (long) w * h;
        if (pixels > MAX_SPRITE_PIXELS || pixels > budget - recordedPixels) return false;
        s.contentWidth = w;
        s.contentHeight = h;
        try {
            if (useNodes) {
                s.node = Api29.record(this, s, config, w, h, w <= MAX_LAYER_SIZE);
            } else {
                s.bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                // 录制尺寸已经是画布像素，避免宿主 density 不同时 drawBitmap 再缩放一次。
                s.bitmap.setDensity(Bitmap.DENSITY_NONE);
                Canvas canvas = new Canvas(s.bitmap);
                canvas.translate(s.pad, s.pad);
                drawContent(canvas, s, config);
            }
        } catch (RuntimeException | OutOfMemoryError failure) {
            release(s);
            return false;
        }
        s.recorded = true;
        recordedPixels += pixels;
        return true;
    }

    void release(FrameSprite s) {
        if (s.recorded) recordedPixels -= pixelCost(s);
        if (s.node != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Api29.discard(s.node);
        }
        s.node = null;
        if (s.bitmap != null) {
            s.bitmap.recycle();
            s.bitmap = null;
        }
        s.recorded = false;
        s.drawUncached = false;
        s.contentWidth = s.contentHeight = 0;
    }

    long pixelCost(FrameSprite s) {
        return (long) s.contentWidth * s.contentHeight;
    }

    void drawContent(Canvas canvas, FrameSprite s, FrameConfig config) {
        drawContent(canvas, s, config, 255);
    }

    private void drawContent(Canvas canvas, FrameSprite s, FrameConfig config, int alpha) {
        // 透明度留到合成阶段，调节透明度不再使整屏文字重新录制。
        applyFont(fill, s.textSize, config);
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(null);
        fill.clearShadowLayer();
        if (s.effect != null) {
            drawEffect(canvas, s, alpha);
            return;
        }
        DanmuStyle style = config.style;
        Object pick = s.special == null ? style.pick(s.color, s.index, s.text) : null;
        int fillColor = s.color;
        int[] gradient = null;
        if (pick instanceof Integer) {
            fillColor = (Integer) pick;
        } else if (pick instanceof int[]) {
            gradient = (int[]) pick;
            fillColor = Color.WHITE;
        }
        int shadowColor;
        if (pick != null) {
            int base = gradient != null ? average(gradient) : fillColor;
            shadowColor = DanmuStyle.isLight(base) ? Color.BLACK : Color.WHITE;
        } else {
            shadowColor = (s.color | 0xFF000000) == Color.BLACK ? Color.WHITE : Color.BLACK;
        }
        boolean outline = config.hasOutline() && !(s.special != null && s.special.noOutline);
        boolean shadow = config.hasShadow() && !(s.special != null && s.special.noOutline);
        if (outline) {
            applyFont(stroke, s.textSize, config);
            stroke.setStyle(Paint.Style.FILL_AND_STROKE);
            stroke.setStrokeWidth(config.strokeWidth);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(shadowColor);
            stroke.setAlpha(alpha);
        }
        if (shadow) {
            fill.setShadowLayer(config.strokeWidth + 1.5f, 0f, 0f, shadowColor);
        }
        int count = s.lines == null ? 1 : s.lines.length;
        for (int i = 0; i < count; i++) {
            String line = s.lines == null ? s.text : s.lines[i];
            if (line.isEmpty()) continue;
            float baseline = i * s.lineHeight - s.ascent;
            if (outline) canvas.drawText(line, 0f, baseline, stroke);
            fill.setColor(fillColor);
            fill.setAlpha(alpha);
            if (gradient != null) {
                float lineWidth = fill.measureText(line);
                fill.setShader(style.gradientShader(gradient, 0f, baseline + s.ascent,
                        lineWidth, baseline + s.descent));
            }
            canvas.drawText(line, 0f, baseline, fill);
            fill.setShader(null);
        }
        fill.clearShadowLayer();
    }

    private void drawEffect(Canvas canvas, FrameSprite s, int alpha) {
        DanmuEffect.Layout layout = s.layout;
        fill.setAlpha(alpha);
        s.effect.drawFrame(canvas, fill, layout, 0f, 0f, s.width, s.height, alpha);
        fill.setStyle(Paint.Style.FILL);
        fill.setTextAlign(Paint.Align.LEFT);
        fill.setFakeBoldText(false);
        fill.setTextSize(s.textSize);
        if (s.effect.wantsGradient()) {
            fill.setColor(Color.WHITE);
            fill.setShader(s.effect.textShader(layout.textLeft, layout.padTop, s.width - layout.horizontal()));
        } else {
            fill.setShader(null);
            fill.setColor(s.effect.textColor());
        }
        fill.setAlpha(alpha);
        canvas.drawText(s.text, layout.textLeft, layout.padTop - s.ascent, fill);
        fill.setShader(null);
    }

    private void applyFont(TextPaint paint, float size, FrameConfig config) {
        paint.setTextSize(size);
        paint.setTypeface(config.typeface);
        paint.setFakeBoldText(false);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setAntiAlias(true);
        paint.setSubpixelText(true);
    }

    private static int average(int[] colors) {
        int r = 0, g = 0, b = 0;
        for (int c : colors) {
            r += Color.red(c);
            g += Color.green(c);
            b += Color.blue(c);
        }
        int n = Math.max(1, colors.length);
        return Color.rgb(r / n, g / n, b / n);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private static final class Api29 {
        static Object record(FrameSpriteRecorder recorder, FrameSprite s, FrameConfig config,
                             int w, int h, boolean layer) {
            RenderNode node = new RenderNode("danmaku");
            node.setPosition(0, 0, w, h);
            node.setClipToBounds(false);
            // 保持文字栅格稳定；平移仍用浮点，避免每帧重新栅格造成字边缘跳变。
            // 此 API 的 Paint 只承诺 alpha/blend/colorFilter；不借 FILTER_BITMAP_FLAG 假设采样方式。
            if (layer) node.setUseCompositingLayer(true, null);
            boolean recorded = false;
            try {
                RecordingCanvas canvas = node.beginRecording(w, h);
                try {
                    canvas.translate(s.pad, s.pad);
                    recorder.drawContent(canvas, s, config);
                } finally {
                    node.endRecording();
                }
                recorded = true;
                return node;
            } finally {
                if (!recorded) node.discardDisplayList();
            }
        }

        static void draw(Canvas canvas, Object node, float alpha) {
            RenderNode renderNode = (RenderNode) node;
            if (renderNode.getAlpha() != alpha) renderNode.setAlpha(alpha);
            canvas.drawRenderNode(renderNode);
        }

        static void discard(Object node) {
            ((RenderNode) node).discardDisplayList();
        }
    }

    static void drawNode(Canvas canvas, Object node, float alpha) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Api29.draw(canvas, node, alpha);
    }
}
