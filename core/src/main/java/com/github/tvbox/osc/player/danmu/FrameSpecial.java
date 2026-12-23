package com.github.tvbox.osc.player.danmu;

import android.text.TextUtils;

import org.json.JSONArray;

/**
 * B 站高级弹幕（mode 7）的运动参数：起止位置按画面比例存，起止透明度、旋转、时长。
 * 只做直线运动和淡入淡出，路径动画（第 15 项）不画，退化成起点到终点的直线。
 */
final class FrameSpecial {
    private static final float BILI_WIDTH = 682f;
    private static final float BILI_HEIGHT = 438f;

    String text;
    float beginX;
    float beginY;
    float endX;
    float endY;
    float beginAlpha;
    float endAlpha;
    long durationMs;
    long moveDurationMs;
    long moveDelayMs;
    float rotateZ;
    boolean noOutline;
    boolean easeOut;

    /** 解析 [x, y, "a1-a2", 秒数, 文本, rotZ, rotY, x2, y2, 移动毫秒, 延迟毫秒, 无描边, 字体, 线性, 路径] */
    static FrameSpecial parse(String json) {
        try {
            JSONArray array = new JSONArray(json);
            int n = array.length();
            if (n < 5) return null;
            String[] v = new String[n];
            for (int i = 0; i < n; i++) v[i] = array.getString(i);
            if (TextUtils.isEmpty(v[4])) return null;
            FrameSpecial s = new FrameSpecial();
            s.text = v[4];
            s.beginX = coordinate(v[0], BILI_WIDTH);
            s.beginY = coordinate(v[1], BILI_HEIGHT);
            s.endX = s.beginX;
            s.endY = s.beginY;
            String[] alpha = v[2].split("-");
            s.beginAlpha = clamp01(Float.parseFloat(alpha[0]));
            s.endAlpha = alpha.length > 1 ? clamp01(Float.parseFloat(alpha[1])) : s.beginAlpha;
            s.durationMs = Math.max(1L, (long) (Float.parseFloat(v[3]) * 1000));
            s.moveDurationMs = s.durationMs;
            if (n >= 7) s.rotateZ = Float.parseFloat(v[5]);
            if (n >= 11) {
                s.endX = coordinate(v[7], BILI_WIDTH);
                s.endY = coordinate(v[8], BILI_HEIGHT);
                if (!TextUtils.isEmpty(v[9])) s.moveDurationMs = Math.max(1L, Long.parseLong(v[9].trim()));
                if (!TextUtils.isEmpty(v[10])) s.moveDelayMs = Math.max(0L, (long) Float.parseFloat(v[10]));
            }
            if (n >= 12) s.noOutline = "true".equalsIgnoreCase(v[11]);
            if (n >= 14) s.easeOut = "0".equals(v[13]);
            return s;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 带小数点的是画面比例，否则是 682×438 播放器里的像素 */
    private static float coordinate(String value, float size) {
        float number = Float.parseFloat(value.trim());
        return value.contains(".") ? number : number / size;
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : (value > 1f ? 1f : value);
    }

    float alphaAt(double elapsedMs) {
        float p = (float) Math.max(0d, Math.min(1d, elapsedMs / durationMs));
        return beginAlpha + (endAlpha - beginAlpha) * p;
    }

    /** 移动进度 0..1 */
    float moveAt(double elapsedMs) {
        double p = (elapsedMs - moveDelayMs) / moveDurationMs;
        if (p <= 0d) return 0f;
        if (p >= 1d) return 1f;
        return easeOut ? (float) (p * (2d - p)) : (float) p;
    }
}
