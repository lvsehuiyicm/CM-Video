package com.github.tvbox.osc.player.danmu;

/** Thread-safe media clock: player sampling stays on UI, drawing only reads it. */
public final class DanmuPlaybackClock {
    private static final long STALL_NS = 750_000_000L;
    private final FrameClock clock = new FrameClock();
    private long lastPosition = Long.MIN_VALUE;
    private long lastSampleNs;
    private long lastChangeNs;
    private long seekNs;
    private long seekTarget;
    private boolean seekPending;
    private double preSeekPosition;
    private double preSeekSpeed;
    private boolean preSeekRunning;
    private boolean hasPreSeekPosition;
    private int generation;

    /** Generation changes whenever visible content must be rebuilt. */
    public synchronized int sample(long positionMs, boolean playing, float speed, long ns) {
        long position = Math.max(0L, positionMs);
        float rate = !Float.isNaN(speed) && !Float.isInfinite(speed) && speed > 0.01f ? speed : 1f;
        if (seekPending) {
            double elapsed = Math.max(0L, ns - seekNs) / 1e6d;
            double expected = seekTarget + (playing ? elapsed * rate : 0d);
            double distance = Math.min(Math.abs(position - seekTarget), Math.abs(position - expected));
            double oldExpected = preSeekPosition + (preSeekRunning ? elapsed * preSeekSpeed : 0d);
            double oldDistance = Math.abs(position - oldExpected);
            double separation = Math.abs(seekTarget - preSeekPosition);
            // An old sample can lie between the old and new positions. Confirm
            // against both trajectories, including short backward seeks.
            double margin = Math.min(50d, separation * .25d);
            if (distance > 200d || (hasPreSeekPosition && separation > 1d
                    && distance + margin >= oldDistance)) return generation;
            seekPending = false;
            clock.setSpeed(rate, ns);
            clock.seek(position, ns, false);
            generation++;
        }
        boolean first = lastPosition == Long.MIN_VALUE;
        boolean moved = !first && position != lastPosition;
        if (first) clock.seek(position, ns, false);
        // Coarse player reads can remain unchanged for several polls and then
        // advance by many media milliseconds. FrameClock compares the complete
        // predicted trajectory, rather than mistaking that one delta for a seek.
        if (first || moved) lastChangeNs = ns;
        boolean advancing = playing && (moved || (clock.isRunning() && ns - lastChangeNs < STALL_NS));
        if (clock.onSample(position, ns, advancing, rate)) generation++;
        lastPosition = position;
        lastSampleNs = ns;
        return generation;
    }

    public synchronized void seek(long positionMs, long ns) {
        long position = Math.max(0L, positionMs);
        hasPreSeekPosition = lastPosition != Long.MIN_VALUE;
        preSeekSpeed = clock.speed();
        preSeekRunning = clock.isRunning();
        preSeekPosition = hasPreSeekPosition ? lastPosition +
                (preSeekRunning ? Math.max(0L, ns - lastSampleNs) / 1e6d * preSeekSpeed : 0d)
                : clock.predict(ns);
        clock.seek(position, ns, false);
        lastPosition = seekTarget = position;
        lastSampleNs = lastChangeNs = seekNs = ns;
        seekPending = true;
        generation++;
    }

    public synchronized void pause(long ns) { clock.pause(ns); }
    public synchronized void setSpeed(float speed, long ns) { clock.setSpeed(speed, ns); }
    public synchronized double frameTime(long ns) { return clock.frameTime(ns); }
    public synchronized long timeMs() { return (long) clock.frameTime(System.nanoTime()); }
    public synchronized int generation() { return generation; }
    public synchronized boolean isRunning() { return clock.isRunning(); }

    public synchronized void reset() {
        clock.seek(0d, 0L, false);
        lastPosition = Long.MIN_VALUE;
        lastSampleNs = lastChangeNs = 0L;
        seekPending = false;
        hasPreSeekPosition = false;
        generation++;
    }
}
