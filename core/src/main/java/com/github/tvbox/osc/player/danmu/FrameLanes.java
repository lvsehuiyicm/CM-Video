package com.github.tvbox.osc.player.danmu;

/**
 * 轨道分配。滚动弹幕按匀速运动在时间维度上直接判定，只看每条轨道上最后一条：
 *
 * 1. 尾部让开：新弹幕入场时，前一条的尾巴已经完全进屏并留出间距；
 * 2. 不追尾：前一条完全离屏的那一刻，新弹幕的头还没到它的尾巴位置（即还在屏内）。
 *
 * 两条都是匀速直线，检查区间两端就够了。顶部、底部弹幕按显示时长占用轨道。
 *
 * 特效弹幕比一行高，要连着占两条轨道；弹幕一密，两条相邻轨道很难同时空出来。
 * 所以排不上的特效可以把「最快空出来的那一组」滚动轨道预留下来（[reserveSoonest]），
 * 预留期间别的滚动弹幕不进这几条，等前面的弹幕走开，特效就能上去。预留每帧重算。
 */
final class FrameLanes {
    private float width;
    private float height;
    private float laneHeight;
    private float stride;
    private float gap;
    private int count;

    private final Lane[] scroll = newLanes();
    private final Lane[] reverse = newLanes();
    private final double[] topBusy = new double[MAX_LANES];
    private final double[] bottomBusy = new double[MAX_LANES];
    /** 预留给排队特效的滚动轨道（按位，MAX_LANES = 64 正好一个 long） */
    private long reserved;

    static final int MAX_LANES = 64;

    private static final class Lane {
        boolean used;
        double start;
        double speed;
        float width;
    }

    private static Lane[] newLanes() {
        Lane[] lanes = new Lane[MAX_LANES];
        for (int i = 0; i < MAX_LANES; i++) lanes[i] = new Lane();
        return lanes;
    }

    void configure(float width, float height, float laneHeight, float margin, int maxLines) {
        this.width = width;
        this.height = height;
        this.laneHeight = Math.max(1f, laneHeight);
        this.stride = this.laneHeight + margin;
        this.gap = this.laneHeight * 0.75f;
        int fit = (int) Math.floor((height + margin) / stride);
        count = Math.max(1, Math.min(Math.min(maxLines, fit), MAX_LANES));
        reset();
    }

    void reset() {
        reserved = 0L;
        for (int i = 0; i < MAX_LANES; i++) {
            scroll[i].used = false;
            reverse[i].used = false;
            topBusy[i] = Double.NEGATIVE_INFINITY;
            bottomBusy[i] = Double.NEGATIVE_INFINITY;
        }
    }

    int count() {
        return count;
    }

    /** 一条弹幕占几条轨道：特效底板、大字号会比一行高 */
    int spanOf(float itemHeight) {
        int span = (int) Math.ceil((itemHeight - laneHeight * 0.05f) / stride);
        return Math.max(1, Math.min(span, count));
    }

    /** 占用的轨道区间内居中 */
    float topOf(int lane, int span, float itemHeight) {
        float box = span * stride - (stride - laneHeight);
        return Math.max(0f, lane * stride + (box - itemHeight) / 2f);
    }

    float bottomTopOf(int lane, int span, float itemHeight) {
        float box = span * stride - (stride - laneHeight);
        float boxTop = height - lane * stride - box;
        return Math.max(0f, Math.min(height - itemHeight, boxTop + (box - itemHeight) / 2f));
    }

    /** 找能放下的第一组轨道并占用，放不下返回 -1 */
    int placeScroll(boolean reverseDirection, double start, double speed, float itemWidth, int span) {
        int first = findScroll(reverseDirection, start, speed, span);
        if (first >= 0) occupyScroll(reverseDirection, first, start, speed, itemWidth, span);
        return first;
    }

    /** 检查和提交分开：录制成功之前不占轨，失败不会留下看不见的阻塞。 */
    int findScroll(boolean reverseDirection, double start, double speed, int span) {
        Lane[] lanes = reverseDirection ? reverse : scroll;
        for (int first = 0; first + span <= count; first++) {
            boolean ok = true;
            for (int k = first; k < first + span; k++) {
                if ((!reverseDirection && isReserved(k)) || !scrollFits(lanes[k], start, speed)) {
                    ok = false;
                    first = k; // 下一轮从 k + 1 开始
                    break;
                }
            }
            if (ok) {
                return first;
            }
        }
        return -1;
    }

    void occupyScroll(boolean reverseDirection, int first, double start, double speed, float itemWidth, int span) {
        Lane[] lanes = reverseDirection ? reverse : scroll;
        for (int k = first; k < first + span; k++) {
            Lane lane = lanes[k];
            lane.used = true;
            lane.start = start;
            lane.speed = speed;
            lane.width = itemWidth;
        }
    }

    // ------------------------------------------------------------ 特效预留

    void clearReservations() {
        reserved = 0L;
    }

    int reservedCount() {
        return Long.bitCount(reserved);
    }

    boolean isReserved(int lane) {
        return lane >= 0 && lane < MAX_LANES && (reserved & (1L << lane)) != 0L;
    }

    /**
     * 给一条排不上的滚动弹幕预留「最快能放下它」的那组相邻轨道（跳过已预留的）。
     * 预留总数不超过 [limit] 条轨道，免得普通弹幕全被挡住；成功返回首条轨道，否则 -1。
     */
    int reserveSoonest(double speed, int span, int limit) {
        if (span <= 0 || span > count || reservedCount() + span > limit) return -1;
        int best = -1;
        double bestAt = Double.POSITIVE_INFINITY;
        for (int first = 0; first + span <= count; first++) {
            double at = Double.NEGATIVE_INFINITY;
            boolean blocked = false;
            for (int k = first; k < first + span; k++) {
                if (isReserved(k)) {
                    blocked = true;
                    break;
                }
                at = Math.max(at, freeAt(scroll[k], speed));
            }
            if (!blocked && at < bestAt) {
                bestAt = at;
                best = first;
            }
        }
        if (best < 0) return -1;
        for (int k = best; k < best + span; k++) reserved |= 1L << k;
        return best;
    }

    /** 这条轨道最早什么时候能放进一条速度为 [speed] 的新弹幕（和 [scrollFits] 同一套条件） */
    private double freeAt(Lane prev, double speed) {
        if (!prev.used) return Double.NEGATIVE_INFINITY;
        double tailClear = prev.start + (prev.width + gap) / prev.speed;
        double prevExit = prev.start + (width + prev.width) / prev.speed;
        double noChase = prevExit - width / speed;
        return Math.max(prev.start, Math.max(tailClear, noChase));
    }

    private boolean scrollFits(Lane prev, double start, double speed) {
        if (!prev.used) return true;
        double elapsed = start - prev.start;
        if (elapsed < 0) return false;
        // 前一条尾巴到右边缘的距离
        if (prev.speed * elapsed < prev.width + gap) return false;
        // 前一条完全离屏的时刻，新弹幕走过的距离不能超过屏宽
        double prevExit = prev.start + (width + prev.width) / prev.speed;
        return (prevExit - start) * speed <= width;
    }

    int placeFixed(boolean bottom, double start, double duration, int span) {
        int first = findFixed(bottom, start, span);
        if (first >= 0) occupyFixed(bottom, first, start, duration, span);
        return first;
    }

    int findFixed(boolean bottom, double start, int span) {
        double[] busy = bottom ? bottomBusy : topBusy;
        for (int first = 0; first + span <= count; first++) {
            boolean ok = true;
            for (int k = first; k < first + span; k++) {
                if (busy[k] > start) {
                    ok = false;
                    first = k;
                    break;
                }
            }
            if (ok) {
                return first;
            }
        }
        return -1;
    }

    void occupyFixed(boolean bottom, int first, double start, double duration, int span) {
        double[] busy = bottom ? bottomBusy : topBusy;
        for (int k = first; k < first + span; k++) busy[k] = start + duration;
    }
}
