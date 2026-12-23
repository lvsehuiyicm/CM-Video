package xyz.doikki.videoplayer.exo;

import androidx.media3.common.C;
import androidx.media3.common.util.Util;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.upstream.DefaultAllocator;

/** A per-player buffer budget that can promote a paused short-drama preload in place. */
public final class ShortDramaLoadControl extends DefaultLoadControl {
    public static final int ACTIVE_TARGET_BYTES = 16 * 1024 * 1024;
    public static final int PRELOAD_TARGET_BYTES = 4 * 1024 * 1024;
    public static final long PRELOAD_DURATION_US = 2_000_000L;

    private volatile boolean preloadMode = true;

    public ShortDramaLoadControl() {
        // Retain the same budgets for both local and streaming sources.
        super(new DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
                5_000, 5_000, 15_000, 15_000, 800, 800, 1_800, 1_800,
                ACTIVE_TARGET_BYTES, false, false, 0, false);
    }

    public void setPreloadMode(boolean preloadMode) {
        this.preloadMode = preloadMode;
    }

    @Override
    public boolean shouldContinueLoading(LoadControl.Parameters parameters) {
        if (!preloadMode) return super.shouldContinueLoading(parameters);
        return Util.getPlayoutDurationForMediaDuration(parameters.bufferedDurationUs, parameters.playbackSpeed)
                < PRELOAD_DURATION_US
                && getAllocator(parameters.playerId).getTotalBytesAllocated() < PRELOAD_TARGET_BYTES;
    }

    @Override
    public boolean shouldStartPlayback(LoadControl.Parameters parameters) {
        if (preloadMode && getAllocator(parameters.playerId).getTotalBytesAllocated() >= PRELOAD_TARGET_BYTES) {
            return parameters.bufferedDurationUs > 0;
        }
        return super.shouldStartPlayback(parameters);
    }
}
