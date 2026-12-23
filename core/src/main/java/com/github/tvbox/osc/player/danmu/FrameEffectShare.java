package com.github.tvbox.osc.player.danmu;

/**
 * 最近上屏的弹幕里特效占多少（指数衰减，约等于最近 100 条）。
 * 特效占比低于「特效密度」设置时，排队的特效才去预留轨道；够了就不再抢，普通弹幕照常排。
 */
final class FrameEffectShare {
    private static final double DECAY = 0.99d;
    private double total;
    private double effects;

    void onShown(boolean effect) {
        total = total * DECAY + 1d;
        effects = effects * DECAY + (effect ? 1d : 0d);
    }

    /** 实际特效占比低于 1 / step */
    boolean behind(int step) {
        if (step < 2) return false;
        if (total < 1d) return true;
        return effects / total < 1d / step;
    }

    void reset() {
        total = 0d;
        effects = 0d;
    }
}
