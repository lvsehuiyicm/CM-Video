package com.github.tvbox.osc.player.danmu;

import android.graphics.Bitmap;

/**
 * 屏上的一条弹幕。文字、描边、特效底板只录制一次（RenderNode 或位图），之后每帧只改位置。
 */
final class FrameSprite {
    // 数据
    int storeIndex = -1;
    int type;
    String text;
    String[] lines;
    int color;
    float rawSize;
    int index;
    FrameSpecial special;
    /** 弹幕本该出现的时间（毫秒） */
    double time;

    // 测量结果
    boolean measured;
    float textSize;
    float ascent;
    float descent;
    float lineHeight;
    float width;
    float height;
    float pad;
    DanmuEffect effect;
    DanmuEffect.Layout layout;
    DanmuEffect.OverlayState overlay;

    // 录制结果
    boolean recorded;
    /** 缓存预算/分配失败时，仍可在当前帧直接绘制的安全尺寸条目。 */
    boolean drawUncached;
    Object node;
    Bitmap bitmap;
    int contentWidth;
    int contentHeight;

    // 排布
    double start;
    double duration;
    double speed;
    int lane = -1;
    int span = 1;
    float x;
    float y;
    float alpha = 1f;
    float rotation;

    void setText(String value) {
        text = value == null ? "" : value;
        if (text.contains("/n")) {
            String[] parts = text.split("/n", -1);
            lines = parts.length > 1 ? parts : null;
        } else {
            lines = null;
        }
    }

    boolean isScroll() {
        return type == FrameComments.TYPE_SCROLL || type == FrameComments.TYPE_REVERSE;
    }

    boolean isFixed() {
        return type == FrameComments.TYPE_TOP || type == FrameComments.TYPE_BOTTOM;
    }
}
