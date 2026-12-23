package com.github.tvbox.osc.player.danmu;

/** 弹幕层重建（prepare / seek）后由它在下次绘制前补发显示参数 */
public interface DanmakuFlagsHook {
    void setFlagsApplier(Runnable applier);
}
