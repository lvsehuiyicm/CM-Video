package com.github.tvbox.osc.player.danmu;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.Display;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.github.tvbox.osc.util.LOG;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;

/**
 * 逐帧弹幕层。逻辑都在 {@link FrameDanmakuEngine}，这里只管把它放到哪条线程、画到哪块画布：
 *
 * 默认直接在播放器窗口中按 vsync 绘制，SurfaceView/TextureView 视频共用同一条合成路径。
 * 独立线程的透明 TextureView 保留为显式兼容选项。
 *
 * 对外方法都在主线程调用，内部转到引擎所在线程。
 */
public final class FrameDanmakuView extends FrameLayout {

    /** 弹幕层读取播放状态的来源，只在主线程调用 */
    public interface PlaybackSource {
        long positionMs();

        boolean isPlaying();

        float speed();
    }

    private interface Layer {
        View view();

        /** 在引擎线程上执行 */
        void run(Runnable task);

        /** 引擎线程放手后在主线程回调，不以超时冒充交接完成。 */
        void dispose(Runnable complete);
    }

    private static final long SAMPLE_INTERVAL_MS = 250L;
    /** 播放器说在播、但位置还没动：加密采样，起步误差不超过一个采样间隔 */
    private static final long START_SAMPLE_INTERVAL_MS = 40L;

    private final FrameDanmakuEngine engine;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final DisplayManager displayManager;
    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int displayId) { updateRefreshRate(); }
        @Override public void onDisplayRemoved(int displayId) { updateRefreshRate(); }
        @Override public void onDisplayChanged(int displayId) { updateRefreshRate(); }
    };
    // 固定键覆盖旧状态，交接期间最多十种状态；实时弹幕另限 200 条。
    private final LinkedHashMap<String, Runnable> deferredState = new LinkedHashMap<>();
    private final ArrayDeque<Runnable> deferredLive = new ArrayDeque<>();
    private final Runnable sampleTask = this::sampleAndReschedule;
    private PlaybackSource source;
    private Layer layer;
    private boolean threadedRendering;
    private boolean changingLayer;
    private boolean released;
    private int liveIndex;
    private boolean suppressed;
    private boolean hasContent;
    private boolean sampling;
    private boolean statsEnabled;

    public FrameDanmakuView(Context context) {
        this(context, null);
    }

    public FrameDanmakuView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        displayManager = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        engine = new FrameDanmakuEngine(getResources().getDisplayMetrics().density, FrameConfig.fromSettings());
        installLayer();
    }

    // ------------------------------------------------------------------ 对外接口

    /**
     * 兼容播放器汇报视频的渲染方式；两种视频都由窗口 View 正常叠加弹幕。
     * 不再随视频类型增加另一条 TextureView BufferQueue。
     */
    public void setSurfaceMode(boolean surface) {
        if (layer == null && !changingLayer && !released) installLayer();
    }

    /** 显式兼容选项；默认窗口绘制以减少跨线程纹理交接。 */
    public void setThreadedRendering(boolean enabled) {
        if (threadedRendering == enabled || released) return;
        threadedRendering = enabled;
        installLayer();
    }

    /** 小窗等场景临时收起，内容和时钟保留 */
    public void setSuppressed(boolean value) {
        if (suppressed == value) return;
        suppressed = value;
        if (layer != null) layer.view().setVisibility(value ? INVISIBLE : VISIBLE);
        updateEngineVisibility();
        if (value) stopSampling();
        else sampleSoon();
    }

    public void setPlaybackSource(PlaybackSource source) {
        this.source = source;
        if (source == null) stopSampling();
        else sampleSoon();
    }

    /** 开发调试：每 5 秒在日志里输出一次帧节奏统计 */
    public void setStatsEnabled(boolean enabled) {
        statsEnabled = enabled;
        run("stats", () -> engine.setStatsEnabled(enabled));
    }

    public long currentTimeMs() {
        return engine.publishedTimeMs;
    }

    void setConfig(FrameConfig next) {
        run("config", () -> engine.setConfig(next));
    }

    void setComments(FrameComments data) {
        hasContent = true;
        deferredLive.clear();
        run("content", () -> engine.setComments(data));
        sampleSoon();
    }

    void setLiveMode() {
        hasContent = true;
        deferredLive.clear();
        run("content", engine::setLiveMode);
        sampleSoon();
    }

    void addLive(String text, int type, int color, float fontSize) {
        int index = liveIndex++ & 0x7fffffff;
        Runnable task = () -> engine.addLive(text, type, color, fontSize, index);
        if (released) return;
        if (layer != null) layer.run(task);
        else {
            if (deferredLive.size() >= 200) deferredLive.removeFirst();
            deferredLive.addLast(task);
        }
    }

    void clearContent() {
        hasContent = false;
        stopSampling();
        deferredLive.clear();
        run("content", engine::clearContent);
    }

    void notifySeek(long positionMs) {
        long ns = System.nanoTime();
        run("seek", () -> engine.onSeek(positionMs, ns));
        sampleSoon();
    }

    void notifyPlay() {
        sampleSoon();
    }

    void notifyPause() {
        long ns = System.nanoTime();
        run("pause", () -> engine.onPause(ns));
        sampleSoon();
    }

    void notifySpeed(float speed) {
        long ns = System.nanoTime();
        run("speed", () -> engine.onSpeed(speed, ns));
    }

    void release() {
        if (released) return;
        released = true;
        hasContent = false;
        stopSampling();
        if (displayManager != null) displayManager.unregisterDisplayListener(displayListener);
        deferredState.clear();
        deferredLive.clear();
        if (layer != null) {
            Layer old = layer;
            layer = null;
            changingLayer = true;
            old.dispose(() -> {
                removeView(old.view());
                changingLayer = false;
                engine.release();
            });
        } else if (!changingLayer) {
            engine.release();
        }
    }

    // ------------------------------------------------------------------ 生命周期

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (released) return;
        if (layer == null && !changingLayer) installLayer();
        if (displayManager != null) displayManager.registerDisplayListener(displayListener, main);
        updateRefreshRate();
        updateEngineVisibility();
        sampleSoon();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopSampling();
        if (displayManager != null) displayManager.unregisterDisplayListener(displayListener);
        run("visibility", () -> engine.setVisible(false));
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        updateEngineVisibility();
        if (isVisible) sampleSoon();
        else stopSampling();
    }

    private void updateEngineVisibility() {
        boolean visible = isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE && !suppressed;
        run("visibility", () -> engine.setVisible(visible));
    }

    private void updateRefreshRate() {
        if (released) return;
        Display display = getDisplay();
        if (display != null) engine.refreshRate = display.getRefreshRate();
    }

    private void installLayer() {
        if (changingLayer || released) return;
        Layer old = layer;
        if (old != null) {
            layer = null;
            changingLayer = true;
            old.dispose(() -> {
                removeView(old.view());
                changingLayer = false;
                if (released) engine.release();
                else createLayer();
            });
            return;
        }
        createLayer();
    }

    private void createLayer() {
        layer = threadedRendering ? new ThreadedLayer(getContext()) : new WindowLayer(getContext());
        View view = layer.view();
        view.setVisibility(suppressed ? INVISIBLE : VISIBLE);
        addView(view, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        for (Runnable task : deferredState.values()) layer.run(task);
        deferredState.clear();
        while (!deferredLive.isEmpty()) layer.run(deferredLive.removeFirst());
        updateEngineVisibility();
        boolean stats = statsEnabled;
        run("host", () -> {
            engine.setStatsEnabled(stats);
            engine.resetSurface();
        });
    }

    private void run(String key, Runnable task) {
        if (released) return;
        if (layer != null) {
            layer.run(task);
        } else {
            deferredState.remove(key);
            deferredState.put(key, task);
        }
    }

    // ------------------------------------------------------------------ 采样（主线程读播放器）

    private void sampleSoon() {
        if (released || !isAttachedToWindow() || !isShown() || suppressed || !hasContent || source == null) return;
        sampling = true;
        removeCallbacks(sampleTask);
        post(sampleTask);
    }

    private void stopSampling() {
        sampling = false;
        removeCallbacks(sampleTask);
    }

    private void sampleAndReschedule() {
        if (!sampling || released || !isAttachedToWindow() || !isShown() || suppressed || !hasContent) {
            sampling = false;
            return;
        }
        PlaybackSource src = source;
        if (src != null) {
            try {
                long pos = src.positionMs();
                boolean playing = src.isPlaying();
                float speed = src.speed();
                long ns = System.nanoTime();
                run("sample", () -> engine.onSample(pos, playing, speed, ns));
            } catch (Throwable ignored) {
            }
        }
        postDelayed(sampleTask, engine.waitingForStart ? START_SAMPLE_INTERVAL_MS : SAMPLE_INTERVAL_MS);
    }

    // ------------------------------------------------------------------ 窗口模式

    private final class WindowLayer extends View implements Layer, FrameDanmakuEngine.Host {
        private final Choreographer.FrameCallback callback = this::onFrame;
        private final Runnable wake = this::requestFrame;
        private boolean scheduled;
        private boolean disposed;

        WindowLayer(Context context) {
            super(context);
            setWillNotDraw(false);
            engine.setHost(this, "window");
        }

        @Override
        public View view() {
            return this;
        }

        @Override
        public void run(Runnable task) {
            if (disposed) return;
            if (Looper.myLooper() == Looper.getMainLooper()) task.run();
            else post(task);
        }

        @Override
        public void dispose(Runnable complete) {
            disposed = true;
            Choreographer.getInstance().removeFrameCallback(callback);
            removeCallbacks(wake);
            scheduled = false;
            engine.setHost(null, "");
            complete.run();
        }

        @Override
        public void requestFrame() {
            if (scheduled || disposed) return;
            scheduled = true;
            removeCallbacks(wake);
            Choreographer.getInstance().postFrameCallback(callback);
        }

        @Override
        public void wakeAfter(long delayMs) {
            removeCallbacks(wake);
            postDelayed(wake, delayMs);
        }

        private void onFrame(long ns) {
            scheduled = false;
            if (disposed) return;
            long next = engine.frame(ns);
            if (engine.consumeDirty()) invalidate();
            if (next == FrameDanmakuEngine.NEXT_VSYNC) requestFrame();
            else if (next > 0) wakeAfter(next);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (!disposed) engine.setSize(w, h);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (!disposed) engine.draw(canvas, canvas.isHardwareAccelerated());
        }
    }

    // ------------------------------------------------------------------ 独立渲染线程

    private final class ThreadedLayer extends TextureView implements Layer, TextureView.SurfaceTextureListener,
            FrameDanmakuEngine.Host {
        private final HandlerThread thread;
        private final Handler handler;
        private final Choreographer.FrameCallback callback = this::onFrame;
        private final Runnable wake = this::requestFrame;
        private Choreographer choreographer;
        /** 仅渲染线程读写 */
        private Surface surface;
        private boolean scheduled;
        private volatile boolean disposing;
        private volatile boolean disposed;

        ThreadedLayer(Context context) {
            super(context);
            // 全尺寸 SurfaceView 会连视频外的黑边也挖穿。TextureView 只混合弹幕像素。
            setOpaque(false);
            setSurfaceTextureListener(this);
            thread = new HandlerThread("danmaku-render", Process.THREAD_PRIORITY_DISPLAY);
            thread.start();
            handler = new Handler(thread.getLooper());
            handler.post(() -> {
                choreographer = Choreographer.getInstance();
                engine.setHost(this, "surface");
            });
        }

        @Override
        public View view() {
            return this;
        }

        @Override
        public void run(Runnable task) {
            if (disposing || disposed) return;
            if (Looper.myLooper() == thread.getLooper()) task.run();
            else handler.post(task);
        }

        @Override
        public void dispose(Runnable complete) {
            disposing = true;
            // 排在已投递的绘制之后。新宿主只在此任务完成后启动，没有超时抢占引擎。
            // 等待期间保留 listener：外层窗口可能先 detach，仍须拦住 TextureView 的立即回收。
            handler.post(() -> {
                disposed = true;
                if (choreographer != null) choreographer.removeFrameCallback(callback);
                handler.removeCallbacks(wake);
                releaseSurface();
                scheduled = false;
                engine.setHost(null, "");
                thread.quitSafely();
                main.post(() -> {
                    setSurfaceTextureListener(null);
                    complete.run();
                });
            });
        }

        @Override
        public void requestFrame() {
            if (scheduled || disposed || choreographer == null) return;
            scheduled = true;
            handler.removeCallbacks(wake);
            choreographer.postFrameCallback(callback);
        }

        @Override
        public void wakeAfter(long delayMs) {
            handler.removeCallbacks(wake);
            handler.postDelayed(wake, delayMs);
        }

        private void onFrame(long ns) {
            scheduled = false;
            if (disposed) return;
            long next = engine.frame(ns);
            if (engine.consumeDirty()) present();
            if (next == FrameDanmakuEngine.NEXT_VSYNC) requestFrame();
            else if (next > 0) wakeAfter(next);
        }

        private void present() {
            Surface target = surface;
            if (target == null || !target.isValid()) return;
            Canvas canvas;
            try {
                canvas = target.lockHardwareCanvas();
            } catch (Throwable th) {
                LOG.e("frame-danmaku lock canvas: " + th.getMessage());
                return;
            }
            try {
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
                engine.draw(canvas, true);
            } finally {
                try {
                    target.unlockCanvasAndPost(canvas);
                } catch (Throwable th) {
                    LOG.e("frame-danmaku post canvas: " + th.getMessage());
                }
            }
        }

        private void releaseSurface() {
            if (surface != null) {
                surface.release();
                surface = null;
            }
        }

        @Override
        public void onSurfaceTextureAvailable(@NonNull SurfaceTexture texture, int width, int height) {
            run(() -> {
                surface = new Surface(texture);
                engine.setSize(width, height);
                engine.resetSurface();
            });
        }

        @Override
        public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture texture, int width, int height) {
            run(() -> {
                engine.setSize(width, height);
                engine.resetSurface();
            });
        }

        @Override
        public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture texture) {
            if (disposed) return true;
            // 排在已投递的绘制之后释放，避免主线程提前回收正在使用的纹理。
            boolean posted = handler.post(() -> {
                releaseSurface();
                texture.release();
                // dispose 后可能已把引擎交给窗口线程；只回收此层的纹理。
                if (!disposing && !disposed) engine.setSize(0, 0);
            });
            return !posted;
        }

        @Override
        public void onSurfaceTextureUpdated(@NonNull SurfaceTexture texture) {
        }
    }
}
