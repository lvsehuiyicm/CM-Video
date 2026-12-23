package xyz.doikki.videoplayer.exo;

import android.util.Log;
import android.os.SystemClock;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.decoder.ffmpeg.FfmpegLibrary;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.DecoderReuseEvaluation;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import xyz.doikki.videoplayer.player.PlaybackEventLog;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Playback evidence without logging source URLs, cookies or request headers. */
public final class MobilePlaybackDiagnostics implements AnalyticsListener {
    private String videoDecoder = "等待初始化";
    private String audioDecoder = "等待初始化";
    private String error = "";
    private String recovery = "";
    private String audioTrackInfo = "未识别到音轨";
    private int droppedFrames;
    private long offsetSampleCount;
    private long processingOffsetTotalUs;
    private long lastFrameStatsRealtimeMs;
    private long recentFrameWindowStartMs;
    private int windowStartRenderedCount;
    private int latestRenderedFps;
    @Nullable private Format videoFormat;
    @Nullable private DecoderCounters videoDecoderCounters;

    public void reset() {
        videoDecoder = audioDecoder = "等待初始化";
        error = recovery = "";
        audioTrackInfo = "未识别到音轨";
        droppedFrames = 0;
        offsetSampleCount = 0;
        processingOffsetTotalUs = 0;
        lastFrameStatsRealtimeMs = 0;
        recentFrameWindowStartMs = 0;
        windowStartRenderedCount = 0;
        latestRenderedFps = 0;
        videoFormat = null;
        videoDecoderCounters = null;
        PlaybackEventLog.clear();
    }

    @Override
    public void onVideoEnabled(EventTime time, DecoderCounters counters) {
        videoDecoderCounters = counters;
        recentFrameWindowStartMs = SystemClock.elapsedRealtime();
        windowStartRenderedCount = counters.renderedOutputBufferCount;
        latestRenderedFps = -1;
    }

    @Override
    public void onVideoDisabled(EventTime time, DecoderCounters counters) {
        videoDecoderCounters = counters;
    }

    @Override
    public void onVideoCodecError(EventTime time, Exception error) {
        PlaybackEventLog.log("视频编解码器告警 " + error.getClass().getSimpleName());
        Log.w("CMVideo-codec", "video codec warning: " + error.getClass().getSimpleName());
    }

    @Override
    public void onVideoDecoderInitialized(EventTime time, String name, long at, long duration) {
        videoDecoder = name;
        PlaybackEventLog.log("视频解码器初始化 " + name);
        Log.i("CMVideo-decoder", "video=" + name);
    }

    @Override
    public void onAudioDecoderInitialized(EventTime time, String name, long at, long duration) {
        audioDecoder = name;
        PlaybackEventLog.log("音频解码器初始化 " + name);
        Log.i("CMVideo-decoder", "audio=" + name);
    }

    @Override
    public void onVideoInputFormatChanged(EventTime time, Format format, @Nullable DecoderReuseEvaluation reuse) {
        videoFormat = format;
        PlaybackEventLog.log("视频流 " + describeFormat(format));
        Log.i("CMVideo-decoder", "videoFormat=" + Format.toLogString(format));
    }

    @Override
    public void onAudioInputFormatChanged(EventTime time, Format format, @Nullable DecoderReuseEvaluation reuse) {
        audioTrackInfo = describeFormat(format);
        PlaybackEventLog.log("音频流 " + audioTrackInfo);
    }

    @Override
    public void onAudioUnderrun(EventTime time, int bufferSize, long bufferSizeMs, long elapsedSinceLastFlushMs) {
        PlaybackEventLog.log("音频欠载（卡顿/无声的可能原因）");
    }

    @Override
    public void onDroppedVideoFrames(EventTime time, int count, long elapsed) {
        droppedFrames += count;
    }

    @Override
    public void onVideoFrameProcessingOffset(EventTime time, long totalProcessingOffsetUs, int frameCount) {
        if (frameCount <= 0) return;
        long now = SystemClock.elapsedRealtime();
        offsetSampleCount += frameCount;
        processingOffsetTotalUs += totalProcessingOffsetUs;
        lastFrameStatsRealtimeMs = now;
    }

    @Override
    public void onTracksChanged(EventTime time, Tracks tracks) {
        int audio = 0;
        StringBuilder audioDetail = new StringBuilder();
        int video = 0;
        int unsupportedAudio = 0;
        for (Tracks.Group group : tracks.getGroups()) {
            for (int i = 0; i < group.length; i++) {
                int support = group.getTrackSupport(i);
                Format format = group.getTrackFormat(i);
                if (group.getType() == C.TRACK_TYPE_AUDIO) {
                    audio++;
                    if (support == C.FORMAT_UNSUPPORTED_DRM || support == C.FORMAT_UNSUPPORTED_SUBTYPE
                            || support == C.FORMAT_UNSUPPORTED_TYPE) unsupportedAudio++;
                    if (audioDetail.length() > 0) audioDetail.append("；");
                    audioDetail.append(describeFormat(format));
                    if (support < C.FORMAT_HANDLED) {
                        audioDetail.append("（设备不支持").append(supportReason(support)).append('）');
                    } else if (support == C.FORMAT_EXCEEDS_CAPABILITIES) {
                        audioDetail.append("（能力受限）");
                    }
                } else if (group.getType() == C.TRACK_TYPE_VIDEO) {
                    video++;
                }
            }
        }
        PlaybackEventLog.log("轨道就绪：视频 " + video + " 条，音频 " + audio + " 条"
                + (unsupportedAudio > 0 ? "（其中 " + unsupportedAudio + " 条设备不支持）" : ""));
        if (audio > 0) {
            audioTrackInfo = audioDetail.toString();
        } else {
            audioTrackInfo = "未识别到音轨";
            PlaybackEventLog.log("警告：媒体中没有任何音轨");
        }
    }

    private static String supportReason(@C.FormatSupport int support) {
        switch (support) {
            case C.FORMAT_EXCEEDS_CAPABILITIES: return "：超出解码器能力";
            case C.FORMAT_UNSUPPORTED_DRM: return "：DRM 保护";
            case C.FORMAT_UNSUPPORTED_SUBTYPE: return "：无解码器（含FFmpeg）";
            case C.FORMAT_UNSUPPORTED_TYPE: return "：渲染器不处理该类型";
            default: return "";
        }
    }

    @Override
    public void onPlayerError(EventTime time, PlaybackException failure) {
        error = failure.getErrorCodeName();
        PlaybackEventLog.log("播放错误 " + error);
        Throwable cause = failure.getCause();
        while (cause != null) {
            PlaybackEventLog.log("错误原因 " + cause.getClass().getSimpleName() + ": " + cause.getMessage());
            cause = cause.getCause();
        }
    }

    public void onSoftwareRecovery() {
        recovery = "视频解码失败后已尝试 FFmpeg";
        PlaybackEventLog.log("硬解失败，自动切 FFmpeg 软解重试");
        Log.i("CMVideo-decoder", "recovery=ffmpeg-video");
    }

    public void onHlsRetry() {
        PlaybackEventLog.log("容器解析失败，自动按 HLS 重试");
    }

    @Nullable public Format getVideoFormat() { return videoFormat; }

    private static String describeFormat(Format format) {
        if (format == null) return "未知";
        StringBuilder builder = new StringBuilder();
        if (format.sampleMimeType != null) {
            String mime = format.sampleMimeType;
            builder.append(mime.startsWith("audio/") ? mime.substring(6) : mime.substring(mime.indexOf('/') + 1));
        }
        if (format.codecs != null) builder.append('/').append(format.codecs);
        if (format.channelCount > 0) builder.append('/').append(format.channelCount).append("声道");
        if (format.sampleRate > 0) builder.append('/').append(format.sampleRate).append("Hz");
        if (format.width > 0 && format.height > 0) builder.append('/').append(format.width).append('x').append(format.height);
        if (format.language != null && !"und".equals(format.language)) builder.append('/').append(format.language);
        if (format.label != null) builder.append("「").append(format.label).append("」");
        return builder.length() == 0 ? "未知" : builder.toString();
    }

    public Map<String, String> snapshot(@Nullable Player player) {
        Map<String, String> info = new LinkedHashMap<>();
        info.put("播放内核", "Media3 1.11.1 / FongMi 3c2cbe8 / CM Video 1");
        info.put("视频解码器", videoDecoder);
        info.put("音频解码器", audioDecoder);
        info.put("音轨信息", audioTrackInfo);
        info.put("FFmpeg软解", describeFfmpegState());
        if (videoFormat != null) {
            info.put("视频编码", String.valueOf(videoFormat.sampleMimeType));
            if (videoFormat.codecs != null) info.put("编码配置", videoFormat.codecs);
            if (videoFormat.colorInfo != null) info.put("色彩信息", videoFormat.colorInfo.toString());
        }
        info.put("视频丢帧", String.valueOf(droppedFrames));
        if (offsetSampleCount > 0) {
            info.put("平均帧处理偏移", String.format(Locale.ROOT, "%.2f ms/frame",
                    processingOffsetTotalUs / (double) offsetSampleCount / 1000d));
            if (lastFrameStatsRealtimeMs > 0
                    && SystemClock.elapsedRealtime() - lastFrameStatsRealtimeMs > 3000) {
                info.put("帧处理回调", "超过 3 秒未更新");
            }
        }
        DecoderCounters counters = videoDecoderCounters;
        if (counters != null) {
            counters.ensureUpdated();
            long now = SystemClock.elapsedRealtime();
            long elapsed = now - recentFrameWindowStartMs;
            if (elapsed >= 1000) {
                int rendered = counters.renderedOutputBufferCount - windowStartRenderedCount;
                latestRenderedFps = (int) Math.round(rendered * 1000d / elapsed);
                windowStartRenderedCount = counters.renderedOutputBufferCount;
                recentFrameWindowStartMs = now;
            }
            info.put("解码器输入帧", String.valueOf(counters.queuedInputBufferCount));
            info.put("视频渲染帧数", String.valueOf(counters.renderedOutputBufferCount));
            info.put("采样区间渲染帧率", latestRenderedFps < 0 ? "采集中" : latestRenderedFps + " fps");
            info.put("解码器丢弃帧", String.valueOf(counters.droppedBufferCount));
            info.put("最大连续丢帧", String.valueOf(counters.maxConsecutiveDroppedBufferCount));
            if (counters.videoFrameProcessingOffsetCount > 0) {
                info.put("解码器平均处理偏移", String.format(Locale.ROOT, "%.2f ms/frame",
                        counters.totalVideoFrameProcessingOffsetUs
                                / (double) counters.videoFrameProcessingOffsetCount / 1000d));
            }
        }
        if (player != null) {
            info.put("播放位置", player.getCurrentPosition() + " ms");
            info.put("已缓冲时长", player.getTotalBufferedDuration() + " ms");
            info.put("播放器状态", playbackStateName(player.getPlaybackState())
                    + (player.isPlaying() ? " / 正在出流" : " / 未出流"));
            info.put("正在加载", String.valueOf(player.isLoading()));
        }
        if (!recovery.isEmpty()) info.put("解码恢复", recovery);
        if (!error.isEmpty()) info.put("最近错误", error);
        return info;
    }

    private static String playbackStateName(int state) {
        switch (state) {
            case Player.STATE_IDLE: return "IDLE";
            case Player.STATE_BUFFERING: return "BUFFERING";
            case Player.STATE_READY: return "READY";
            case Player.STATE_ENDED: return "ENDED";
            default: return "UNKNOWN(" + state + ")";
        }
    }

    private static String describeFfmpegState() {
        StringBuilder builder = new StringBuilder();
        boolean available;
        try {
            available = FfmpegLibrary.isAvailable();
        } catch (Throwable throwable) {
            return "查询失败：" + throwable.getClass().getSimpleName();
        }
        if (!available) return "不可用（native 库加载失败，见事件流水 FFmpeg自检）";
        builder.append("可用 ").append(FfmpegLibrary.getVersion());
        builder.append("，truehd=").append(FfmpegLibrary.supportsFormat(MimeTypes.AUDIO_TRUEHD) ? "✓" : "✗");
        builder.append(" ac3=").append(FfmpegLibrary.supportsFormat(MimeTypes.AUDIO_AC3) ? "✓" : "✗");
        builder.append(" eac3=").append(FfmpegLibrary.supportsFormat(MimeTypes.AUDIO_E_AC3) ? "✓" : "✗");
        builder.append(" dts=").append(FfmpegLibrary.supportsFormat(MimeTypes.AUDIO_DTS) ? "✓" : "✗");
        return builder.toString();
    }
}
