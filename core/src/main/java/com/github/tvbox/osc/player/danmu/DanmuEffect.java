package com.github.tvbox.osc.player.danmu;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;

import com.github.tvbox.osc.util.DanmuAvatarPool;

import master.flame.danmaku.danmaku.model.BaseDanmaku;

/**
 * 特效弹幕的皮肤：底板、行首标记、文字配色和逐帧小动效。
 * 弹幕本体仍是 DFM 的普通滚动弹幕，这里只画在它已经排好的矩形里。
 */
public enum DanmuEffect {
    HEART, BLOSSOM, BADGE, AURORA, CANDY, SWORD;

    static final int TAG_EFFECT = 0x7F0A0001;
    /** measure 时的最终字号；逐帧阶段拿不到这个弹幕的 paint，只能存下来 */
    static final int TAG_FONT_SIZE = 0x7F0A0002;
    static final int TAG_OVERLAY_STATE = 0x7F0A0003;

    // 缓存构建线程和逐帧线程会同时画特效；临时几何和 Shader 不能跨线程共享。
    private static final ThreadLocal<DrawingState> DRAWING =
            ThreadLocal.withInitial(DrawingState::new);

    private static final class DrawingState {
        final Path path = new Path();
        final RectF rect = new RectF();
        final RectF tmp = new RectF();
        final OverlayState[] overlays = new OverlayState[values().length];
    }

    /** 一条特效的排版：measure 撑尺寸、draw 摆位置都按它来，两边不会错位 */
    static final class Layout {
        float padLeft;
        float padRight;
        float padTop;
        float padBottom;
        /** 行首圆形标记直径 */
        float lead;
        /** 演员名字胶囊 */
        boolean hasChip;
        String chipText;
        float chipLeft;
        float chipWidth;
        float chipHeight;
        float chipFont;
        /** 弹幕文字相对底板左边缘的位置 */
        float textLeft;

        float horizontal() {
            return textLeft + padRight;
        }

        float vertical() {
            return padTop + padBottom;
        }
    }

    /**
     * 逐帧动效里用到的渐变按弹幕缓存：形状不变，每帧只平移本地矩阵，播放中不再分配 Shader。
     * 逐帧引擎每条特效弹幕持有一份；旧引擎不传，照旧现建。
     */
    static final class OverlayState {
        final Matrix matrix = new Matrix();
        Shader shine;
        int shineColor;
        float shineBand;
        float shineHeight;
        Shader ring;
        Shader avatarFill;
        float avatarRadius = -1f;
    }

    static DanmuEffect of(BaseDanmaku danmaku) {
        if (danmaku == null) return null;
        Object value = danmaku.getTag(TAG_EFFECT);
        return value instanceof DanmuEffect ? (DanmuEffect) value : null;
    }

    static void attach(BaseDanmaku danmaku, DanmuEffect effect) {
        danmaku.setTag(TAG_EFFECT, effect);
        // 演员名字烘焙进了位图，缓存身份得按演员区分
        danmaku.tag = effect == BADGE
                ? DanmuAvatarPool.identityFor(danmaku.index)
                : effect;
    }

    static void detach(BaseDanmaku danmaku) {
        danmaku.setTag(TAG_EFFECT, null);
        danmaku.setTag(TAG_OVERLAY_STATE, null);
        if (danmaku.tag instanceof DanmuEffect || danmaku.tag instanceof DanmuAvatarPool.Actor) {
            danmaku.tag = null;
        }
    }

    static void rememberFontSize(BaseDanmaku danmaku, float fontSize) {
        danmaku.setTag(TAG_FONT_SIZE, fontSize);
    }

    static float fontSizeOf(BaseDanmaku danmaku) {
        Object value = danmaku.getTag(TAG_FONT_SIZE);
        return value instanceof Float ? (Float) value : 0f;
    }

    static OverlayState overlayStateOf(BaseDanmaku danmaku) {
        Object value = danmaku.getTag(TAG_OVERLAY_STATE);
        if (value instanceof OverlayState) return (OverlayState) value;
        OverlayState state = new OverlayState();
        danmaku.setTag(TAG_OVERLAY_STATE, state);
        return state;
    }

    Layout layout(Paint paint, float fontSize, int index) {
        Layout l = new Layout();
        float fs = fontSize;
        l.padTop = fs * (this == SWORD ? 0.24f : 0.22f);
        l.padBottom = l.padTop;
        switch (this) {
            case HEART:
                l.padLeft = fs * 0.2f;
                l.lead = fs * 1.02f;
                l.textLeft = l.padLeft + l.lead + fs * 0.14f;
                l.padRight = fs * 0.52f;
                break;
            case BADGE: {
                l.padLeft = fs * 0.16f;
                l.lead = fs * 0.98f;
                l.chipHeight = fs * 0.7f;
                l.chipFont = fs * 0.47f;
                l.chipText = chipName(index);
                l.hasChip = true;
                l.chipWidth = textWidth(paint, l.chipText, l.chipFont) + fs * 0.4f;
                l.chipLeft = l.padLeft + l.lead + fs * 0.14f;
                l.textLeft = l.chipLeft + l.chipWidth + fs * 0.2f;
                l.padRight = fs * 0.46f;
                break;
            }
            case SWORD: {
                float tip = fs * 0.44f;
                l.padLeft = 0f;
                l.textLeft = tip + fs * 0.32f;
                l.padRight = tip + fs * 0.32f;
                break;
            }
            default:
                l.padLeft = fs * 0.55f;
                l.textLeft = fs * 0.55f;
                l.padRight = fs * 0.55f;
                break;
        }
        return l;
    }

    /** 底板画进引擎的绘制缓存，这里只能是静态外观 */
    void drawFrame(Canvas canvas, TextPaint paint, Layout l, float left, float top,
                   float width, float height, int alpha) {
        RectF rect = DRAWING.get().rect;
        float radius = height / 2f;
        rect.set(left, top, left + width, top + height);
        switch (this) {
            case HEART:
                capsule(canvas, paint, rect, radius, new int[]{0xF07F1D3A, 0xE6E11D48, 0xF09F1239}, alpha);
                innerGlow(canvas, paint, rect, radius, alpha);
                outline(canvas, paint, rect, radius, 0xFFFDA4AF, 1.6f, alpha);
                plate(canvas, paint, left + l.padLeft + l.lead / 2f, top + height / 2f,
                        l.lead * 0.46f, 0x33FFE4EC, 0x4DFFB1C4, alpha);
                break;
            case BADGE:
                capsule(canvas, paint, rect, radius, new int[]{0xF22D160A, 0xF2492415, 0xF22D160A}, alpha);
                innerGlow(canvas, paint, rect, radius, alpha);
                outline(canvas, paint, rect, radius, 0xFFFBBF24, 1.6f, alpha);
                plate(canvas, paint, left + l.padLeft + l.lead / 2f, top + height / 2f,
                        l.lead * 0.5f, 0x33FFE0A8, 0x66FBBF24, alpha);
                chip(canvas, paint, l, left, top, height, alpha);
                break;
            case BLOSSOM:
                capsule(canvas, paint, rect, radius, new int[]{0xCCE0508A, 0xC2F472B6, 0xCCE0508A}, alpha);
                innerGlow(canvas, paint, rect, radius, alpha);
                outline(canvas, paint, rect, radius, 0xE6FBCFE8, 1.6f, alpha);
                break;
            case AURORA:
                capsule(canvas, paint, rect, radius, new int[]{0xCC131C2E, 0xD90F1728, 0xCC131C2E}, alpha);
                auroraGlow(canvas, paint, rect, radius, alpha);
                outline(canvas, paint, rect, radius, 0xB3F472B6, 1.6f, alpha);
                break;
            case CANDY:
                capsule(canvas, paint, rect, radius, new int[]{0xF2D81B60, 0xF2F06292, 0xF2D81B60}, alpha);
                innerGlow(canvas, paint, rect, radius, alpha);
                outline(canvas, paint, rect, radius, 0xFFFFE1F0, 1.8f, alpha);
                break;
            case SWORD:
                swordFrame(canvas, paint, left, top, width, height, alpha);
                break;
        }
    }

    boolean wantsGradient() {
        return this == BADGE || this == AURORA || this == SWORD;
    }

    Shader textShader(float left, float top, float width) {
        switch (this) {
            case BADGE:
                return new LinearGradient(left, top, left + Math.max(width, 1f), top,
                        new int[]{0xFFFFFFFF, 0xFFFFE9A8, 0xFFFDE68A}, null, Shader.TileMode.CLAMP);
            case AURORA:
                return new LinearGradient(left, top, left + Math.max(width, 1f), top,
                        new int[]{0xFFFF9A9E, 0xFFFECFEF, 0xFFA1C4FD, 0xFFFFECD2},
                        null, Shader.TileMode.CLAMP);
            case SWORD:
                return new LinearGradient(left, top, left + Math.max(width, 1f), top,
                        new int[]{0xFFFFFFFF, 0xFFC5F8EE, 0xFFFFE9A3}, null, Shader.TileMode.CLAMP);
            default:
                return null;
        }
    }

    int textColor() {
        if (this == BLOSSOM) return 0xFFFFF4F8;
        if (this == CANDY) return 0xFFFFF1F2;
        return 0xFFFFFFFF;
    }

    /** 逐帧动效：心跳、上浮小心心、扫光、花瓣，画在缓存位图之上所以会动 */
    void drawOverlay(Canvas canvas, TextPaint paint, Layout l, float left, float top,
                     float width, float height, long tick, int index, int alpha) {
        drawOverlay(canvas, paint, l, left, top, width, height, tick, index, alpha, null);
    }

    void drawOverlay(Canvas canvas, TextPaint paint, Layout l, float left, float top,
                     float width, float height, long tick, int index, int alpha, OverlayState state) {
        if (state == null) {
            // 旧引擎没有逐条状态，至少按线程和皮肤复用动画 Shader。
            OverlayState[] states = DRAWING.get().overlays;
            state = states[ordinal()];
            if (state == null) states[ordinal()] = state = new OverlayState();
        }
        switch (this) {
            case HEART:
                heartLead(canvas, paint, l, left, top, height, tick, alpha);
                bubbles(canvas, paint, left, top, width, height, tick, alpha, 0xFFFFB7C8);
                break;
            case BADGE:
                avatar(canvas, paint, l, left, top, height, tick, index, alpha, state);
                shine(canvas, paint, left, top, width, height, tick, alpha, 0x66FFF0BD, state);
                break;
            case AURORA:
                shine(canvas, paint, left, top, width, height, tick, alpha, 0x4DFFFFFF, state);
                break;
            case SWORD:
                shine(canvas, paint, left, top, width, height, tick, alpha, 0x445EEAD4, state);
                break;
            case CANDY:
                bubbles(canvas, paint, left, top, width, height, tick, alpha, 0xFFFF9DBE);
                break;
            case BLOSSOM:
                petals(canvas, paint, left, top, width, height, tick, alpha);
                break;
        }
    }

    float pulseScale(long tick) {
        if (this != HEART) return 1f;
        float phase = (tick % 1300L) / 1300f;
        return 1f + 0.035f * bump(phase, 0.14f) + 0.04f * bump(phase, 0.42f);
    }

    private static float bump(float phase, float center) {
        float d = (phase - center) / 0.09f;
        return (float) Math.exp(-d * d);
    }

    private static float textWidth(Paint paint, String text, float size) {
        float old = paint.getTextSize();
        paint.setTextSize(size);
        float width = paint.measureText(text == null ? "" : text);
        paint.setTextSize(old);
        return width;
    }

    private static String chipName(int index) {
        DanmuAvatarPool.Actor actor = DanmuAvatarPool.actorFor(index);
        String name = actor == null ? "" : actor.name.trim();
        if (name.isEmpty()) return "主演";
        return name.length() > 8 ? name.substring(0, 8) : name;
    }

    private static void capsule(Canvas canvas, TextPaint paint, RectF rect, float radius,
                                int[] stops, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.top,
                stops, null, Shader.TileMode.CLAMP));
        paint.setAlpha(alpha);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setShader(null);
    }

    /** 顶部一层冷光，让纯色底看起来有厚度 */
    private static void innerGlow(Canvas canvas, TextPaint paint, RectF rect, float radius, int alpha) {
        Path path = DRAWING.get().path;
        int save = canvas.save();
        path.reset();
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.left, rect.centerY(),
                new int[]{0x33FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        paint.setAlpha(alpha);
        canvas.drawRect(rect, paint);
        paint.setShader(null);
        canvas.restoreToCount(save);
    }

    /** 臻彩流光：左右两端透出极光色，中间保持够暗好读字 */
    private static void auroraGlow(Canvas canvas, TextPaint paint, RectF rect, float radius, int alpha) {
        Path path = DRAWING.get().path;
        int save = canvas.save();
        path.reset();
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.top,
                new int[]{0x66FF5F9E, 0x1A8C7BFF, 0x335DE4FF}, null, Shader.TileMode.CLAMP));
        paint.setAlpha((int) (alpha * 0.55f));
        canvas.drawRect(rect, paint);
        paint.setShader(null);
        canvas.restoreToCount(save);
    }

    private static void outline(Canvas canvas, TextPaint paint, RectF rect, float radius,
                                int color, float strokeWidth, int alpha) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setShader(null);
        paint.setColor(color);
        paint.setAlpha(alpha);
        paint.setStrokeWidth(strokeWidth);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** 行首标记的底托：暗底圆 + 细环，图标再画在上面 */
    private static void plate(Canvas canvas, TextPaint paint, float cx, float cy, float radius,
                              int fill, int ring, int alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(fill);
        paint.setAlpha(((fill >>> 24) * alpha + 127) / 255);
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(ring);
        paint.setAlpha(Math.round((ring >>> 24) * (alpha / 255f) * 0.8f));
        paint.setStrokeWidth(Math.max(1f, radius * 0.09f));
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** 主演名字胶囊：金渐变底 + 深棕粗体字 */
    private void chip(Canvas canvas, TextPaint paint, Layout l, float left, float top,
                      float height, int alpha) {
        RectF tmp = DRAWING.get().tmp;
        float chipTop = top + (height - l.chipHeight) / 2f;
        tmp.set(left + l.chipLeft, chipTop,
                left + l.chipLeft + l.chipWidth, chipTop + l.chipHeight);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(tmp.left, tmp.top, tmp.right, tmp.bottom,
                new int[]{0xFFFDE68A, 0xFFF9BE55}, null, Shader.TileMode.CLAMP));
        paint.setAlpha(alpha);
        canvas.drawRoundRect(tmp, l.chipHeight / 2f, l.chipHeight / 2f, paint);
        paint.setShader(null);

        boolean wasBold = paint.isFakeBoldText();
        float wasSize = paint.getTextSize();
        paint.setFakeBoldText(true);
        paint.setTextSize(l.chipFont);
        paint.setColor(0xFF3F2503);
        paint.setAlpha(alpha);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(l.chipText, tmp.centerX(),
                tmp.centerY() - (paint.ascent() + paint.descent()) / 2f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setFakeBoldText(wasBold);
        paint.setTextSize(wasSize);
    }

    private static void swordFrame(Canvas canvas, TextPaint paint, float left, float top,
                                   float width, float height, int alpha) {
        Path path = DRAWING.get().path;
        float tip = Math.min(height * 0.4f, width * 0.16f);
        float cy = top + height / 2f;
        path.reset();
        path.moveTo(left + tip, top);
        path.lineTo(left + width - tip, top);
        path.lineTo(left + width, cy);
        path.lineTo(left + width - tip, top + height);
        path.lineTo(left + tip, top + height);
        path.lineTo(left, cy);
        path.close();

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(left, top, left + width, top,
                new int[]{0xF20B262D, 0xF2164E56, 0xF20B262D}, null, Shader.TileMode.CLAMP));
        paint.setAlpha(alpha);
        canvas.drawPath(path, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFF5EEAD4);
        paint.setAlpha(alpha);
        paint.setStrokeWidth(Math.max(1.2f, height * 0.028f));
        canvas.drawPath(path, paint);

        paint.setColor(0xFFFBBF24);
        paint.setStrokeWidth(Math.max(1.6f, height * 0.045f));
        float bar = tip + Math.max(1.5f, height * 0.03f);
        canvas.drawLine(left + bar, top + height * 0.14f, left + bar, top + height * 0.86f, paint);
        canvas.drawLine(left + width - bar, top + height * 0.14f,
                left + width - bar, top + height * 0.86f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static void heartPath(Path path, float cx, float cy, float r) {
        path.reset();
        path.moveTo(cx, cy + r * 0.78f);
        path.cubicTo(cx - r * 1.5f, cy - r * 0.12f, cx - r * 0.52f, cy - r * 1.18f, cx, cy - r * 0.34f);
        path.cubicTo(cx + r * 0.52f, cy - r * 1.18f, cx + r * 1.5f, cy - r * 0.12f, cx, cy + r * 0.78f);
        path.close();
    }

    /** 爱心图标：二段式扑通跳动 + 扩散圈 */
    private void heartLead(Canvas canvas, TextPaint paint, Layout l, float left, float top,
                           float height, long tick, int alpha) {
        Path path = DRAWING.get().path;
        float cx = left + l.padLeft + l.lead / 2f;
        float cy = top + height / 2f;
        float r = l.lead * 0.3f;
        float beat = pulseScale(tick);
        float phase = (tick % 1300L) / 1300f;

        paint.setStyle(Paint.Style.STROKE);
        paint.setShader(null);
        paint.setColor(0xFFFECDD3);
        paint.setAlpha((int) (alpha * 0.65f * (1f - phase)));
        paint.setStrokeWidth(Math.max(1f, r * 0.1f));
        canvas.drawCircle(cx, cy, r * (0.95f + phase * 1.5f), paint);

        paint.setStyle(Paint.Style.FILL);
        heartPath(path, cx, cy, r * beat * 1.35f);
        paint.setColor(0x55FB7185);
        paint.setAlpha((int) (alpha * 0.55f));
        canvas.drawPath(path, paint);

        heartPath(path, cx, cy, r * beat);
        paint.setColor(0xFFFF5C7A);
        paint.setAlpha(alpha);
        canvas.drawPath(path, paint);

        heartPath(path, cx - r * 0.16f * beat, cy - r * 0.14f * beat, r * beat * 0.45f);
        paint.setColor(0xCCFFD9E2);
        canvas.drawPath(path, paint);
    }

    /** 演员头像：有图用图，没图用金色首字，外层一圈金环 + 偶尔闪一下 */
    private void avatar(Canvas canvas, TextPaint paint, Layout l, float left, float top,
                        float height, long tick, int index, int alpha, OverlayState state) {
        DrawingState drawing = DRAWING.get();
        Path path = drawing.path;
        RectF tmp = drawing.tmp;
        float r = l.lead * 0.5f;
        float cx = left + l.padLeft + r;
        float cy = top + height / 2f;
        Bitmap bitmap = DanmuAvatarPool.bitmapFor(index);
        if (state != null && state.avatarRadius != r) {
            state.avatarRadius = r;
            state.avatarFill = new LinearGradient(0f, -r, 0f, r,
                    new int[]{0xFFF7D493, 0xFFCF8C2A}, null, Shader.TileMode.CLAMP);
            state.ring = new LinearGradient(-r, -r, r, r,
                    new int[]{0xFFFFF3C4, 0xFFF9A825, 0xFFFDE68A}, null, Shader.TileMode.CLAMP);
        }

        int save = canvas.save();
        path.reset();
        path.addCircle(cx, cy, r, Path.Direction.CW);
        canvas.clipPath(path);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setAlpha(alpha);
        if (bitmap != null && !bitmap.isRecycled()) {
            tmp.set(cx - r, cy - r, cx + r, cy + r);
            canvas.drawBitmap(bitmap, null, tmp, paint);
        } else {
            if (state != null) {
                state.matrix.setTranslate(cx, cy);
                state.avatarFill.setLocalMatrix(state.matrix);
                paint.setShader(state.avatarFill);
            } else {
                paint.setShader(new LinearGradient(cx, cy - r, cx, cy + r,
                        new int[]{0xFFF7D493, 0xFFCF8C2A}, null, Shader.TileMode.CLAMP));
            }
            canvas.drawCircle(cx, cy, r, paint);
            paint.setShader(null);
            boolean wasBold = paint.isFakeBoldText();
            float wasSize = paint.getTextSize();
            paint.setFakeBoldText(true);
            paint.setTextSize(r * 1.05f);
            paint.setColor(0xFF40260A);
            paint.setAlpha(alpha);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(DanmuAvatarPool.initialFor(index), cx,
                    cy - (paint.ascent() + paint.descent()) / 2f, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setFakeBoldText(wasBold);
            paint.setTextSize(wasSize);
        }
        canvas.restoreToCount(save);

        paint.setStyle(Paint.Style.STROKE);
        if (state != null) {
            state.matrix.setTranslate(cx, cy);
            state.ring.setLocalMatrix(state.matrix);
            paint.setShader(state.ring);
        } else {
            paint.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r,
                    new int[]{0xFFFFF3C4, 0xFFF9A825, 0xFFFDE68A}, null, Shader.TileMode.CLAMP));
        }
        paint.setAlpha(alpha);
        paint.setStrokeWidth(Math.max(1.4f, r * 0.2f));
        canvas.drawCircle(cx, cy, r, paint);
        paint.setShader(null);

        float twinkle = (tick % 2200L) / 2200f;
        float star = (float) Math.exp(-Math.pow((twinkle - 0.5f) / 0.12f, 2));
        if (star > 0.05f) {
            float sx = cx + r * 0.62f;
            float sy = cy - r * 0.66f;
            glowStar(canvas, paint, sx, sy, r * 0.5f, (int) (alpha * star));
        }
        paint.setStyle(Paint.Style.FILL);
    }

    /** 四角星光 */
    private static void glowStar(Canvas canvas, TextPaint paint, float cx, float cy, float size, int alpha) {
        Path path = DRAWING.get().path;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(0xFFFFF3C4);
        paint.setAlpha(alpha);
        path.reset();
        path.moveTo(cx, cy - size);
        path.quadTo(cx + size * 0.16f, cy - size * 0.16f, cx + size, cy);
        path.quadTo(cx + size * 0.16f, cy + size * 0.16f, cx, cy + size);
        path.quadTo(cx - size * 0.16f, cy + size * 0.16f, cx - size, cy);
        path.quadTo(cx - size * 0.16f, cy - size * 0.16f, cx, cy - size);
        path.close();
        canvas.drawPath(path, paint);
    }

    /** 框体上方持续冒泡的小心心 */
    private static void bubbles(Canvas canvas, TextPaint paint, float left, float top,
                                float width, float height, long tick, int alpha, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 3; i++) {
            float phase = ((tick % 1900L) / 1900f + i / 3f) % 1f;
            float x = left + width * (0.24f + 0.26f * i) + (float) Math.sin((phase + i) * 3.14f) * height * 0.12f;
            float y = top + height * 0.25f - phase * height * 1.6f;
            int fade = (int) (alpha * 0.9f * Math.min(1f, phase * 4f) * (1f - phase));
            if (fade <= 0) continue;
            paint.setColor(color);
            paint.setAlpha(fade);
            paint.setTextSize(height * (0.34f + phase * 0.2f));
            canvas.drawText("♥", x, y, paint);
        }
        paint.setTextAlign(Paint.Align.LEFT);
    }

    /** 扫光：一条斜向高光从底板左侧掠过 */
    private static void shine(Canvas canvas, TextPaint paint, float left, float top, float width,
                              float height, long tick, int alpha, int color, OverlayState state) {
        DrawingState drawing = DRAWING.get();
        Path path = drawing.path;
        RectF tmp = drawing.tmp;
        float phase = (tick % 2600L) / 2600f;
        float band = width * 0.4f;
        float x = left - band + phase * (width + band * 2f);
        int save = canvas.save();
        tmp.set(left, top, left + width, top + height);
        path.reset();
        path.addRoundRect(tmp, height / 2f, height / 2f, Path.Direction.CW);
        canvas.clipPath(path);
        paint.setStyle(Paint.Style.FILL);
        if (state != null) {
            if (state.shine == null || state.shineColor != color
                    || state.shineBand != band || state.shineHeight != height) {
                state.shine = new LinearGradient(0f, 0f, band, height,
                        new int[]{0x00FFFFFF, color, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
                state.shineColor = color;
                state.shineBand = band;
                state.shineHeight = height;
            }
            state.matrix.setTranslate(x, top);
            state.shine.setLocalMatrix(state.matrix);
            paint.setShader(state.shine);
        } else {
            paint.setShader(new LinearGradient(x, top, x + band, top + height,
                    new int[]{0x00FFFFFF, color, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        }
        paint.setAlpha(alpha);
        canvas.drawRect(left, top, left + width, top + height, paint);
        paint.setShader(null);
        canvas.restoreToCount(save);
    }

    /** 花瓣：从上往下穿过底板飘落，落在底板上也能看见 */
    private static void petals(Canvas canvas, TextPaint paint, float left, float top, float width,
                               float height, long tick, int alpha) {
        RectF tmp = DRAWING.get().tmp;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        for (int i = 0; i < 5; i++) {
            float phase = ((tick % 2400L) / 2400f + i / 5f) % 1f;
            float x = left + width * (0.12f + 0.19f * i) + (float) Math.sin(phase * 6.28f + i) * height * 0.24f;
            float y = top - height * 0.9f + phase * height * 2f;
            float size = height * (0.16f + 0.06f * (i % 2));
            int fade = (int) (alpha * 0.95f * Math.min(1f, phase * 5f) * (1f - phase));
            if (fade <= 0) continue;
            paint.setColor(i % 2 == 0 ? 0xFFFFC4DA : 0xFFFFEDF3);
            paint.setAlpha(fade);
            int save = canvas.save();
            canvas.rotate((phase * 240f + i * 37f) % 360f, x, y);
            tmp.set(x - size, y - size * 0.55f, x + size, y + size * 0.55f);
            canvas.drawOval(tmp, paint);
            canvas.restoreToCount(save);
        }
    }
}
