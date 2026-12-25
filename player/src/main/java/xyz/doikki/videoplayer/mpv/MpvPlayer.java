package xyz.doikki.videoplayer.mpv;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.text.TextUtils;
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
public class MpvPlayer extends AbstractPlayer implements MPVLib.EventObserver {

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

    public MpvPlayer(Context context) {
        mAppContext = context.getApplicationContext();
    }

    @Override
    public void initPlayer() {
        mReleased = false;
        mMpv = MPVLib.create(mAppContext);
        if (mMpv == null) {
            if (mPlayerEventListener != null) mPlayerEventListener.onError();
            return;
        }
        setOptions();
        mMpv.addObserver(this);
        mMpv.init();
        observeProperties();
        if (mSurface != null && mSurface.isValid()) attachSurface(mSurface);
    }

    @Override
    public void setOptions() {
        if (mMpv == null) return;
        // init 前的选项
        mMpv.setOptionString("config", "no");
        mMpv.setOptionString("load-scripts", "no");
        mMpv.setOptionString("osc", "no");
        mMpv.setOptionString("input-default-bindings", "no");
        mMpv.setOptionString("ytdl", "no");
        mMpv.setOptionString("idle", "yes");
        mMpv.setOptionString("force-window", "yes");
        mMpv.setOptionString("gpu-context", "android");
        mMpv.setOptionString("vo", "gpu");
        // mediacodec-copy 兼容面最广，硬解失败 mpv 自己回落软解
        mMpv.setOptionString("hwdec", "mediacodec-copy");
        mMpv.setOptionString("hwdec-codecs", "all");
        mMpv.setOptionString("ao", "audiotrack,opensles");
        // 字幕归应用自己的字幕系统，mpv 内嵌字幕不重复显示
        mMpv.setOptionString("sub-visibility", "no");
        mMpv.setOptionString("audio-display", "no");
        // 这个构建没有自带 CA 包，tls-verify 默认开会让 https 全挂
        mMpv.setOptionString("tls-verify", "no");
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
            if (mPlayerEventListener != null) mPlayerEventListener.onError();
            return;
        }
        mPrepared = false;
        mPositionMs = 0;
        mDurationMs = 0;
        applyHeaders();
        mMpv.setPropertyBoolean("pause", false);
        mMpv.setPropertyString("loop-file", mLooping ? "inf" : "no");
        long start = getStartPosition();
        if (start > 0 && !isLive()) {
            // loadfile 的 start 选项直接从续播位置起播，不用等就绪再 seek
            mMpv.command(new String[]{"loadfile", mPath, "replace", "-1",
                    "start=" + String.format(Locale.US, "%.3f", start / 1000.0)});
            markStartPositionApplied();
        } else {
            mMpv.command(new String[]{"loadfile", mPath, "replace"});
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
        if (mMpv != null) mMpv.setPropertyBoolean("pause", false);
    }

    @Override
    public void pause() {
        if (mMpv != null) mMpv.setPropertyBoolean("pause", true);
    }

    @Override
    public void stop() {
        if (mMpv != null) mMpv.command(new String[]{"stop"});
    }

    @Override
    public void reset() {
        mPrepared = false;
        mPositionMs = 0;
        mDurationMs = 0;
        if (mMpv != null) mMpv.command(new String[]{"stop"});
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
        if (mMpv == null || !isSeekable()) return;
        mPositionMs = Math.max(0, time);
        mMpv.command(new String[]{"seek",
                String.format(Locale.US, "%.3f", time / 1000.0), "absolute"});
    }

    @Override
    public void release() {
        mReleased = true;
        mPrepared = false;
        final MPVLib mpv = mMpv;
        mMpv = null;
        mSurface = null;
        if (mpv == null) return;
        new Thread(() -> {
            try {
                mpv.removeObserver(this);
                mpv.detachSurface();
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
        mMpv.attachSurface(surface);
        mMpv.setPropertyString("vo", "gpu");
    }

    @Override
    public void setSurface(Surface surface) {
        mSurface = surface;
        if (mMpv == null) return;
        if (surface == null) {
            mMpv.setPropertyString("vo", "null");
            mMpv.detachSurface();
        } else {
            attachSurface(surface);
        }
    }

    @Override
    public void setDisplay(SurfaceHolder holder) {
        setSurface(holder != null ? holder.getSurface() : null);
    }

    @Override
    public void setVolume(float v1, float v2) {
        if (mMpv == null) return;
        float volume = Math.max(v1, v2);
        mMpv.setPropertyBoolean("mute", volume <= 0f);
        if (volume > 0f) mMpv.setPropertyDouble("volume", volume * 100.0);
    }

    @Override
    public void setLooping(boolean isLooping) {
        mLooping = isLooping;
        if (mMpv != null) mMpv.setPropertyString("loop-file", isLooping ? "inf" : "no");
    }

    @Override
    public void setSpeed(float speed) {
        mSpeed = speed;
        if (mMpv != null) mMpv.setPropertyDouble("speed", speed);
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
            mPlayerEventListener.onError();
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
