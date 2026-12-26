package xyz.doikki.videoplayer.mpv;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.text.TextUtils;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.jdtech.mpv.MPVLib;
import xyz.doikki.videoplayer.player.AbstractPlayer;
import xyz.doikki.videoplayer.player.PlaybackEventLog;

/**
 * MPV 内核：libmpv（io.github.midasvo:libmpv，Maven Central，GPL-3.0-or-later）。
 * 照 IJK/EXO 的 AbstractPlayer 口径接入，VideoView/PlayerSession 不用改播放流程。
 */
public class MpvPlayer extends AbstractPlayer implements MPVLib.EventObserver, MPVLib.LogObserver {

    private static final String TAG = "CMVideo-MPV";

    // mpv 事件号（MPVLib.MpvEvent / MpvEndFileReason 常量值）
    private static final int EVENT_END_FILE = 7;
    private static final int EVENT_FILE_LOADED = 8;
    private static final int EVENT_PLAYBACK_RESTART = 21;
    private static final int EVENT_VIDEO_RECONFIG = 17;
    private static final int END_REASON_EOF = 0;
    private static final int END_REASON_ERROR = 4;
    // mpv 属性格式（MPVLib.MpvFormat）
    private static final int FORMAT_FLAG = 3;
    private static final int FORMAT_INT64 = 4;
    private static final int FORMAT_DOUBLE = 5;

    private final Context mAppContext;
    private MPVLib mMpv;
    private String mPath;
    private Map<String, String> mHeaders;
    private Surface mSurface;
    private volatile boolean mReleased;
    private volatile boolean mPrepared;
    private volatile boolean mPaused = true;
    private volatile boolean mCoreIdle = true;
    private volatile boolean mSeekable;
    private volatile long mPositionMs;
    private volatile long mDurationMs;
    private volatile long mCacheSpeed;
    private volatile double mCacheDurationSec;
    private volatile float mSpeed = 1f;
    private volatile int mVideoWidth;
    private volatile int mVideoHeight;
    private boolean mLooping;
    private Surface mAttachedSurface;
    private boolean mPendingLoad;
    private boolean mErrorNotified;
    private boolean mInitialized;
    /** 初始化/加载 native 库失败（区别于片源本身播不了），上层据此自动回落 EXO */
    public volatile boolean initFailed;

    public MpvPlayer(Context context) {
        mAppContext = context.getApplicationContext();
    }

    @Override
    public void initPlayer() {
        mReleased = false;
        mErrorNotified = false;
        initFailed = false;
        // native 库加载失败（UnsatisfiedLinkError 等）不能让整个应用闪退：
        // 记日志、报 onError，上层自动回落 EXO。
        try {
            PlaybackEventLog.log("MPV 初始化开始");
            mMpv = MPVLib.create(mAppContext);
            if (mMpv == null) {
                failInit("MPVLib.create 返回空");
                return;
            }
            setOptions();
            mMpv.addObserver(this);
            mMpv.addLogObserver(this);
            int initRc = mMpv.init();
            if (initRc != 0) {
                PlaybackEventLog.log("MPV init 失败 rc=" + initRc);
                try { mMpv.destroy(); } catch (Throwable ignored) {}
                mMpv = null;
                failInit("MPV init 失败 rc=" + initRc);
                return;
            }
            mInitialized = true;
            mMpv.requestLogMessages("warn");
            observeProperties();
            String version = null;
            try { version = mMpv.getPropertyString("mpv-version"); } catch (Throwable ignored) {}
            PlaybackEventLog.log("MPV 初始化完成 initRc=" + initRc + " version=" + version);
            if (mSurface != null && mSurface.isValid()) attachSurface(mSurface);
        } catch (Throwable e) {
            failInit("MPV 初始化失败 " + e);
            Log.e(TAG, "init failed", e);
            mMpv = null;
        }
    }

    private void failInit(String why) {
        initFailed = true;
        PlaybackEventLog.log(why);
        notifyErrorOnce();
    }

    private void notifyErrorOnce() {
        if (mReleased || mErrorNotified) return;
        mErrorNotified = true;
        if (mPlayerEventListener != null) mPlayerEventListener.onError();
    }

    /** 所有 native 调用统一兜底：抛错只记日志，不闪退 */
    private void safe(String what, Runnable r) {
        if (mMpv == null) return;
        try {
            r.run();
        } catch (Throwable e) {
            PlaybackEventLog.log("MPV " + what + " 失败 " + e);
            Log.e(TAG, what + " failed", e);
        }
    }

    @Override
    public void logMessage(String prefix, int level, String text) {
        String line = "MPV[" + prefix + "] " + (text == null ? "" : text.trim());
        PlaybackEventLog.log(line);
        Log.w(TAG, line);
    }

    @Override
    public void setOptions() {
        // 这些是 init 前选项；replay 时 VideoView 会再调一次，init 后重设会把 vo 关掉
        if (mMpv == null || mInitialized) return;
        // init 前的选项
        mMpv.setOptionString("config", "no");
        mMpv.setOptionString("load-scripts", "no");
        mMpv.setOptionString("osc", "no");
        mMpv.setOptionString("input-default-bindings", "no");
        mMpv.setOptionString("ytdl", "no");
        mMpv.setOptionString("idle", "yes");
        // 照官方示例：init 前只设 gpu-context/hwdec，不设 vo。
        // 之前 vo=null 后再 setPropertyString("vo","gpu") 与示例不一致，
        // VO 可能一直没真正打开。vo 在 attachSurface 后用 setOptionString 开。
        mMpv.setOptionString("force-window", "no");
        mMpv.setOptionString("gpu-context", "android");
        // mediacodec-copy 兼容面最广，硬解失败 mpv 自己回落软解
        mMpv.setOptionString("hwdec", "mediacodec-copy");
        mMpv.setOptionString("hwdec-codecs", "all");
        mMpv.setOptionString("ao", "audiotrack,opensles");
        // 字幕归应用自己的字幕系统，mpv 内嵌字幕不重复显示
        mMpv.setOptionString("sub-visibility", "no");
        mMpv.setOptionString("audio-display", "no");
        // 这个构建没有自带 CA 包，tls-verify 默认开会让 https 全挂
        mMpv.setOptionString("tls-verify", "no");
        // mpv 0.42 默认 http 走 libcurl；关掉走 FFmpeg 自己的网络，
        // http-header-fields/user-agent/referrer 的口径和老版本一致
        mMpv.setOptionString("curl-enabled", "no");
        mMpv.setOptionString("cache", "yes");
        mMpv.setOptionString("demuxer-max-bytes", "64MiB");
        mMpv.setOptionString("demuxer-max-back-bytes", "32MiB");
        mMpv.setOptionString("network-timeout", "30");
        mMpv.setOptionString("keep-open", "no");
    }

    private void observeProperties() {
        mMpv.observeProperty("time-pos", FORMAT_DOUBLE);
        mMpv.observeProperty("duration", FORMAT_DOUBLE);
        mMpv.observeProperty("pause", FORMAT_FLAG);
        mMpv.observeProperty("core-idle", FORMAT_FLAG);
        mMpv.observeProperty("paused-for-cache", FORMAT_FLAG);
        mMpv.observeProperty("seekable", FORMAT_FLAG);
        mMpv.observeProperty("speed", FORMAT_DOUBLE);
        mMpv.observeProperty("cache-speed", FORMAT_INT64);
        mMpv.observeProperty("demuxer-cache-duration", FORMAT_DOUBLE);
        mMpv.observeProperty("video-params/w", FORMAT_INT64);
        mMpv.observeProperty("video-params/h", FORMAT_INT64);
    }

    @Override
    public void setDataSource(String path, Map<String, String> headers) {
        PlaybackEventLog.clear();
        PlaybackEventLog.log("设置播放源（MPV 内核）");
        mPath = path;
        mHeaders = headers;
    }

    @Override
    public void setDataSource(AssetFileDescriptor fd) {
        if (mPlayerEventListener != null) mPlayerEventListener.onError();
    }

    @Override
    public void prepareAsync() {
        if (mMpv == null || TextUtils.isEmpty(mPath)) {
            PlaybackEventLog.log("MPV prepare 无实例或无地址");
            notifyErrorOnce();
            return;
        }
        mPrepared = false;
        mErrorNotified = false;
        mPositionMs = 0;
        mDurationMs = 0;
        if (mAttachedSurface == null || !mAttachedSurface.isValid()) {
            // Surface 还没就绪就 loadfile，VO 会在无窗口状态初始化（真机闪退嫌疑）：
            // 先挂起，attachSurface 后再真正加载
            mPendingLoad = true;
            PlaybackEventLog.log("MPV 等 Surface 就绪再加载");
            return;
        }
        doLoad();
    }

    private void doLoad() {
        mPendingLoad = false;
        try {
            applyHeaders();
            mMpv.setPropertyBoolean("pause", false);
            mMpv.setPropertyString("loop-file", mLooping ? "inf" : "no");
            long start = getStartPosition();
            PlaybackEventLog.log("MPV loadfile live=" + isLive() + " start=" + start);
            int rc;
            if (start > 0 && !isLive()) {
                rc = mMpv.commandWithResult(new String[]{"loadfile", mPath, "replace", "-1",
                        "start=" + String.format(Locale.US, "%.3f", start / 1000.0)});
                markStartPositionApplied();
            } else {
                rc = mMpv.commandWithResult(new String[]{"loadfile", mPath, "replace"});
            }
            PlaybackEventLog.log("MPV loadfile rc=" + rc);
            if (rc != 0) notifyErrorOnce();
        } catch (Throwable e) {
            // loadfile 前任何一步抛错都要报 onError 走回落，不能静默卡住
            PlaybackEventLog.log("MPV loadfile 失败 " + e);
            Log.e(TAG, "loadfile failed", e);
            notifyErrorOnce();
        }
    }

    private void applyHeaders() {
        if (mMpv == null) return;
        List<String> fields = new ArrayList<>();
        String userAgent = null;
        String referer = null;
        if (mHeaders != null) {
            for (Map.Entry<String, String> entry : mHeaders.entrySet()) {
                String key = entry.getKey();
                String value = entry.getValue();
                if (key == null || value == null) continue;
                // 应用内部头不发给站点
                if (key.equalsIgnoreCase("X-CMVideo-Format")
                        || key.equalsIgnoreCase("TVBox-Format")
                        || key.equalsIgnoreCase("X-CMVideo-Preload-Key")) continue;
                if (key.equalsIgnoreCase("User-Agent")) {
                    userAgent = value;
                } else if (key.equalsIgnoreCase("Referer") || key.equalsIgnoreCase("Referrer")) {
                    referer = value;
                    fields.add(key + ": " + value);
                } else {
                    fields.add(key + ": " + value);
                }
            }
        }
        mMpv.setPropertyString("user-agent", userAgent != null ? userAgent : "");
        mMpv.setPropertyString("referrer", referer != null ? referer : "");
        // http-header-fields 是列表选项，用 %长度% 转义，值里有逗号也不拆错
        StringBuilder joined = new StringBuilder();
        for (String field : fields) {
            if (joined.length() > 0) joined.append(',');
            joined.append('%').append(field.length()).append('%').append(field);
        }
        mMpv.setPropertyString("http-header-fields", joined.toString());
    }

    @Override
    public void start() {
        safe("start", () -> mMpv.setPropertyBoolean("pause", false));
    }

    @Override
    public void pause() {
        safe("pause", () -> mMpv.setPropertyBoolean("pause", true));
    }

    @Override
    public void stop() {
        safe("stop", () -> mMpv.command(new String[]{"stop"}));
    }

    @Override
    public void reset() {
        mPrepared = false;
        mPendingLoad = false;
        mErrorNotified = false;
        mPositionMs = 0;
        mDurationMs = 0;
        safe("reset", () -> mMpv.command(new String[]{"stop"}));
    }

    @Override
    public boolean isPlaying() {
        return mPrepared && !mPaused && !mCoreIdle;
    }

    @Override
    public boolean isSeekable() {
        return super.isSeekable() && mSeekable && mDurationMs > 0;
    }

    @Override
    public void seekTo(long time) {
        // seekable 属性可能比 FILE_LOADED 晚到，续播 seek 不能因此被丢掉
        if (mMpv == null || !(isSeekable() || (mPrepared && !isLive()))) return;
        mPositionMs = Math.max(0, time);
        safe("seek", () -> mMpv.command(new String[]{"seek",
                String.format(Locale.US, "%.3f", time / 1000.0), "absolute"}));
    }

    @Override
    public void release() {
        mReleased = true;
        mPrepared = false;
        final MPVLib mpv = mMpv;
        mMpv = null;
        mSurface = null;
        mAttachedSurface = null;
        mPendingLoad = false;
        mInitialized = false;
        if (mpv == null) return;
        // detach 必须同步：调用方紧接着会释放 Surface，异步 detach 会用到已释放的面
        try {
            mpv.removeObserver(this);
            mpv.removeLogObserver(this);
            mpv.detachSurface();
        } catch (Throwable ignored) {
        }
        new Thread(() -> {
            try {
                mpv.destroy();
            } catch (Throwable ignored) {
            }
        }, "mpv-release").start();
    }

    @Override
    public long getCurrentPosition() {
        return Math.max(0, mPositionMs);
    }

    @Override
    public long getDuration() {
        return Math.max(0, mDurationMs);
    }

    @Override
    public int getBufferedPercentage() {
        if (mDurationMs <= 0) return 0;
        long buffered = mPositionMs + (long) (mCacheDurationSec * 1000);
        return (int) Math.min(100, buffered * 100 / mDurationMs);
    }

    private void attachSurface(Surface surface) {
        if (mMpv == null || surface == null || !surface.isValid()) return;
        if (surface == mAttachedSurface) return; // 同一个 Surface 重复 attach 会弄坏 VO
        safe("attachSurface", () -> {
            PlaybackEventLog.log("MPV attachSurface");
            mMpv.attachSurface(surface);
            mAttachedSurface = surface;
            // 官方示例顺序：attach 后 setOptionString 开 force-window 和 vo
            int fwRc = mMpv.setOptionString("force-window", "yes");
            int voRc = mMpv.setOptionString("vo", "gpu");
            PlaybackEventLog.log("MPV attach 完成 forceWindowRc=" + fwRc + " voRc=" + voRc);
            if (voRc != 0 && !mPrepared) {
                initFailed = true;
                notifyErrorOnce();
            }
        });
        if (mPendingLoad && mAttachedSurface != null) doLoad();
    }

    @Override
    public void setSurface(Surface surface) {
        mSurface = surface;
        if (mMpv == null) return;
        if (surface == null) {
            mAttachedSurface = null;
            safe("detachSurface", () -> {
                PlaybackEventLog.log("MPV detachSurface");
                mMpv.setOptionString("vo", "null");
                mMpv.setOptionString("force-window", "no");
                mMpv.detachSurface();
            });
        } else {
            attachSurface(surface);
        }
    }

    @Override
    public void onSurfaceSizeChanged(int width, int height) {
        if (mMpv == null || width <= 0 || height <= 0) return;
        safe("android-surface-size",
                () -> mMpv.setPropertyString("android-surface-size", width + "x" + height));
    }

    @Override
    public void setDisplay(SurfaceHolder holder) {
        if (holder != null && mMpv != null && holder.getSurfaceFrame() != null) {
            int w = holder.getSurfaceFrame().width();
            int h = holder.getSurfaceFrame().height();
            if (w > 0 && h > 0) {
                // 尺寸变化只告诉 mpv 新尺寸，不要重复 attach 同一个 Surface
                safe("android-surface-size",
                        () -> mMpv.setPropertyString("android-surface-size", w + "x" + h));
            }
        }
        setSurface(holder != null ? holder.getSurface() : null);
    }

    @Override
    public void setVolume(float v1, float v2) {
        if (mMpv == null) return;
        float volume = Math.max(v1, v2);
        safe("volume", () -> {
            mMpv.setPropertyBoolean("mute", volume <= 0f);
            if (volume > 0f) mMpv.setPropertyDouble("volume", volume * 100.0);
        });
    }

    @Override
    public void setLooping(boolean isLooping) {
        mLooping = isLooping;
        safe("loop", () -> mMpv.setPropertyString("loop-file", isLooping ? "inf" : "no"));
    }

    @Override
    public void setSpeed(float speed) {
        mSpeed = speed;
        safe("speed", () -> mMpv.setPropertyDouble("speed", speed));
    }

    @Override
    public float getSpeed() {
        return mSpeed;
    }

    @Override
    public long getTcpSpeed() {
        return Math.max(0, mCacheSpeed);
    }

    // ---- MPVLib.EventObserver（回调在 mpv 事件线程） ----

    @Override
    public void event(int eventId) {
        if (mReleased || mPlayerEventListener == null) return;
        switch (eventId) {
            case EVENT_FILE_LOADED:
                mPrepared = true;
                PlaybackEventLog.log("MPV 起播就绪");
                mPlayerEventListener.onPrepared();
                break;
            case EVENT_PLAYBACK_RESTART:
                mPlayerEventListener.onInfo(AbstractPlayer.MEDIA_INFO_RENDERING_START, 0);
                break;
            case EVENT_VIDEO_RECONFIG:
                notifyVideoSize();
                break;
            default:
                break;
        }
    }

    @Override
    public void eventEndFile(int reason, int error) {
        if (mReleased || mPlayerEventListener == null) return;
        if (reason == END_REASON_EOF) {
            mPlayerEventListener.onCompletion();
        } else if (reason == END_REASON_ERROR) {
            PlaybackEventLog.log("MPV 错误 code=" + error);
            notifyErrorOnce();
        }
    }

    @Override
    public void eventProperty(String name) {
    }

    @Override
    public void eventProperty(String name, boolean value) {
        switch (name) {
            case "pause":
                mPaused = value;
                break;
            case "core-idle":
                mCoreIdle = value;
                break;
            case "seekable":
                mSeekable = value;
                break;
            case "paused-for-cache":
                if (!mReleased && mPlayerEventListener != null && mPrepared) {
                    mPlayerEventListener.onInfo(value
                            ? AbstractPlayer.MEDIA_INFO_BUFFERING_START
                            : AbstractPlayer.MEDIA_INFO_BUFFERING_END, 0);
                }
                break;
            default:
                break;
        }
    }

    @Override
    public void eventProperty(String name, double value) {
        switch (name) {
            case "time-pos":
                mPositionMs = (long) (value * 1000);
                break;
            case "duration":
                mDurationMs = (long) (value * 1000);
                break;
            case "speed":
                mSpeed = (float) value;
                break;
            case "demuxer-cache-duration":
                mCacheDurationSec = value;
                break;
            default:
                break;
        }
    }

    @Override
    public void eventProperty(String name, String value) {
    }

    @Override
    public void eventProperty(String name, long value) {
        switch (name) {
            case "cache-speed":
                mCacheSpeed = value;
                break;
            case "video-params/w":
                mVideoWidth = (int) value;
                notifyVideoSize();
                break;
            case "video-params/h":
                mVideoHeight = (int) value;
                notifyVideoSize();
                break;
            default:
                break;
        }
    }

    private void notifyVideoSize() {
        if (mReleased || mPlayerEventListener == null) return;
        if (mVideoWidth > 0 && mVideoHeight > 0) {
            mPlayerEventListener.onVideoSizeChanged(mVideoWidth, mVideoHeight);
        }
    }
}
