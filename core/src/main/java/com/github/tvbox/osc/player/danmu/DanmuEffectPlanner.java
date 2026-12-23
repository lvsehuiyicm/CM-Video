package com.github.tvbox.osc.player.danmu;

import master.flame.danmaku.danmaku.model.BaseDanmaku;

/**
 * 按条数决定哪一条弹幕带皮肤：每 step 条普通滚动弹幕挑出一条，比例和弹幕密度同步，
 * 不按时间计时，弹幕稀的时候不会凭空多出特效。种子只取 index + 文本，重载/拖动进度后结果不变。
 */
public final class DanmuEffectPlanner {

    private DanmuEffectPlanner() {
    }

    /** 开关和权重都取 DanmuStyle 快照：测量每条弹幕时不再读 Hawk */
    static boolean enabled() {
        return DanmuStyle.current().effectEnabled;
    }

    static DanmuEffect decide(BaseDanmaku danmaku) {
        if (danmaku == null) return null;
        return decide(danmaku.getType() == BaseDanmaku.TYPE_SCROLL_RL, danmaku.lines != null,
                danmaku.index, danmaku.text);
    }

    /** 不依赖弹幕引擎的入口：只有单行、从右往左滚的弹幕才带皮肤 */
    static DanmuEffect decide(boolean scrollRightToLeft, boolean multiLine, int index, CharSequence text) {
        return decide(scrollRightToLeft, multiLine, index, text, DanmuStyle.current());
    }

    static DanmuEffect decide(boolean scrollRightToLeft, boolean multiLine, int index, CharSequence text, DanmuStyle style) {
        if (!scrollRightToLeft || multiLine) return null;
        if (!style.effectEnabled) return null;
        if (text == null || text.length() == 0) return null;
        int step = style.effectStep;
        if (step < 2) return null;
        int seed = DanmuStyle.seedOf(index, text);
        if (seed % step != 0) return null;
        return pick(style, seed);
    }

    /** 各皮肤的权重：爱心、臻彩、樱花出现得多一些，糖果和剑匣留作惊喜 */
    private static DanmuEffect pick(DanmuStyle style, int seed) {
        int heart = style.effectHeart ? 22 : 0;
        int aurora = style.effectAurora ? 18 : 0;
        int blossom = style.effectBlossom ? 16 : 0;
        int badge = style.effectBadge ? 15 : 0;
        int candy = style.effectCandy ? 9 : 0;
        int sword = style.effectSword ? 8 : 0;
        int total = heart + aurora + blossom + badge + candy + sword;
        if (total <= 0) return null;
        int value = (seed >>> 7) % total;
        if ((value -= heart) < 0) return DanmuEffect.HEART;
        if ((value -= aurora) < 0) return DanmuEffect.AURORA;
        if ((value -= blossom) < 0) return DanmuEffect.BLOSSOM;
        if ((value -= badge) < 0) return DanmuEffect.BADGE;
        if ((value -= candy) < 0) return DanmuEffect.CANDY;
        return DanmuEffect.SWORD;
    }
}
