package xyz.doikki.videoplayer.exo;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.content.res.AssetFileDescriptor;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.MediaChapter;
import androidx.media3.common.MediaEdition;
import androidx.media3.decoder.ffmpeg.FfmpegLibrary;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.common.Tracks;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.exoplayer.analytics.DefaultAnalyticsCollector;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.trackselection.MappingTrackSelector;
import androidx.media3.exoplayer.trackselection.TrackSelector;
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter;
import androidx.media3.common.util.Clock;
import androidx.media3.exoplayer.util.EventLogger;
import androidx.media3.common.VideoSize;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import xyz.doikki.videoplayer.player.AbstractPlayer;
import xyz.doikki.videoplayer.player.PlaybackEventLog;
import xyz.doikki.videoplayer.player.VideoViewManager;
import xyz.doikki.videoplayer.util.PlayerUtils;

public class ExoMediaPlayer extends AbstractPlayer implements Player.Listener {

    private static final ExecutorService ISO_PROBE_EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "exo-iso-probe");
        thread.setDaemon(true);
        return thread;
    });

    protected Context mAppContext;
    protected ExoPlayer mInternalPlayer;
    protected MediaSource mMediaSource;
    protected ExoMediaSourceHelper mMediaSourceHelper;

    private PlaybackParameters mSpeedPlaybackParameters;

    private boolean mIsPreparing;
    private boolean mPlayWhenPrepared = true;
    private boolean mRenderedFirstFrame;
    private boolean mRenderingStartSent;
    private Runnable mOnRenderedFirstFrameListener;

    private LoadControl mLoadControl;
    private RenderersFactory mRenderersFactory;
    protected TrackSelector mTrackSelector;

    protected DefaultTrackSelector trackSelector;

    protected String currentPlayPath;
    protected Map<String, String> currentHeaders;
    private boolean mRetriedAsHls;
    private boolean mRetriedVideoSoftware;
    private int mAudioDecodeMode;
    private int mVideoDecodeMode;
    protected int dolbyVisionOutputPolicy;
    private final MobilePlaybackDiagnostics mDiagnostics = new MobilePlaybackDiagnostics();
    private String mExternalPgsUri;
    private boolean mSelectExternalPgs;
    private boolean mIsIsoSource;
    private boolean mIsoProbePending;
    private long mIsoProbeGeneration;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private boolean mRendererDecisionsLogged;

    public interface SeamlessTransitionListener {
        void onSeamlessTransition(String token, int reason);
        /**
         * @param needsImmediateRecovery true 表示已过渡到下一集或在片尾边界失败，需外部立即重解析起播下一集；
         *                               false 表示当前集还在正常播、仅后台队列预读失败，只需清理队列并静默放弃本次无缝衔播。
         */
        boolean onSeamlessError(String token, PlaybackException error, boolean needsImmediateRecovery);
    }

    @Nullable private SeamlessTransitionListener mSeamlessTransitionListener;
    @Nullable private String mQueuedToken;
    @Nullable private MediaSource mQueuedMediaSource;
    @Nullable private String mQueuedPlayPath;
    @Nullable private Map<String, String> mQueuedHeaders;
    @Nullable private String mQueuedExternalPgsUri;
    @Nullable private String mActiveSeamlessToken;
    private boolean mAwaitingSeamlessCommit;

    public ExoMediaPlayer(Context context) {
        mAppContext = context.getApplicationContext();
        mMediaSourceHelper = ExoMediaSourceHelper.getInstance(context);
    }

    @Override
    public void initPlayer() {
        if (mLoadControl == null) {
            mLoadControl = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 30_000, 1_000, 3_000)
                    .setTargetBufferBytes(32 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .setBackBuffer(0, false)
                    .build();
        }
        if (mRenderersFactory == null) {
            mRenderersFactory = new DefaultRenderersFactory(mAppContext)
                    .setEnableDecoderFallback(true)
                    // Keep MediaCodec first, as in FongMi/TV. Decoder extensions remain available
                    // when explicitly selected or when the platform renderer cannot handle a track.
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        }
        if (mTrackSelector == null) {
            MobileDecodeTrackSelector selector = new MobileDecodeTrackSelector(mAppContext);
            selector.setDecodeModes(mAudioDecodeMode, mVideoDecodeMode);
            mTrackSelector = selector;
        }
        mInternalPlayer = new ExoPlayer.Builder(mAppContext, mRenderersFactory)
                .setTrackSelector(mTrackSelector)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(mAppContext))
                .setLoadControl(mLoadControl)
                .setBandwidthMeter(DefaultBandwidthMeter.getSingletonInstance(mAppContext))
                .setAnalyticsCollector(new DefaultAnalyticsCollector(Clock.DEFAULT))
                .build();
        setOptions();

        // 播放器日志（当开启日志且 mTrackSelector 为 MappingTrackSelector 时）
        if (VideoViewManager.getConfig().mIsEnableLog && mTrackSelector instanceof MappingTrackSelector) {
            mInternalPlayer.addAnalyticsListener(new EventLogger((MappingTrackSelector) mTrackSelector, "ExoPlayer"));
        }
        if(trackSelector == null)trackSelector=(DefaultTrackSelector)mTrackSelector;
        mInternalPlayer.addListener(this);
        mInternalPlayer.addAnalyticsListener(mDiagnostics);
    }

    public final void setDecodeModes(int audioMode, int videoMode) {
        mAudioDecodeMode = audioMode;
        mVideoDecodeMode = videoMode;
        mRetriedVideoSoftware = false;
        if (mTrackSelector instanceof MobileDecodeTrackSelector) {
            ((MobileDecodeTrackSelector) mTrackSelector).setDecodeModes(audioMode, videoMode);
        }
    }

    public final Map<String, String> getPlaybackDiagnostics() { return mDiagnostics.snapshot(mInternalPlayer); }

    public final List<MediaChapter> getDiscChapters() {
        return mInternalPlayer == null ? Collections.emptyList() : mInternalPlayer.getCurrentMediaChapters();
    }

    public final List<MediaEdition> getDiscEditions() {
        return mInternalPlayer == null ? Collections.emptyList() : mInternalPlayer.getCurrentMediaEditions();
    }

    public final void selectDiscChapter(MediaChapter chapter) {
        if (mInternalPlayer != null) mInternalPlayer.selectChapter(chapter);
    }

    public final void selectDiscEdition(MediaEdition edition) {
        if (mInternalPlayer != null) mInternalPlayer.selectEdition(edition);
    }

    public final void setSeamlessTransitionListener(@Nullable SeamlessTransitionListener listener) {
        mSeamlessTransitionListener = listener;
    }

    /** 前方已缓冲到的绝对位置（毫秒），供预缓存器计算当前集缓冲健康水位。 */
    public final long getBufferedPositionMs() {
        return mInternalPlayer == null ? 0L : Math.max(0L, mInternalPlayer.getBufferedPosition());
    }

    /**
     * L3 无缝衔播入队：将下一集的 MediaSource 挂到同一个 Media3 ExoPlayer 的播放列表末尾。
     * 本集自然播完时由 ExoPlayer 在帧边界无缝接力，不释放播放器、不重建 Surface、不黑屏。
     */
    public final boolean queueNextMediaSource(
            String token,
            String uri,
            @Nullable Map<String, String> headers,
            @Nullable String preloadKey,
            @Nullable String externalPgsUri) {
        if (mInternalPlayer == null || mIsPreparing || isLive() || mIsIsoSource
                || token == null || token.isEmpty() || uri == null || uri.isEmpty()) {
            return false;
        }
        int currentIndex = mInternalPlayer.getCurrentMediaItemIndex();
        int count = mInternalPlayer.getMediaItemCount();
        if (count < 1) return false;
        if (token.equals(mQueuedToken) && count > currentIndex + 1) {
            return true;
        }
        clearQueuedNextMediaSource();
        MediaSource nextSource = mMediaSourceHelper.getPreloadedMediaSource(
                uri, copyHeaders(headers), preloadKey, token, externalPgsUri);
        MediaSource unwrapped = unwrapMediaSource(nextSource);
        if (unwrapped instanceof androidx.media3.exoplayer.source.iso.IsoMediaSource) {
            return false;
        }
        mQueuedToken = token;
        mQueuedMediaSource = nextSource;
        mQueuedPlayPath = uri;
        mQueuedHeaders = copyHeaders(headers);
        mQueuedExternalPgsUri = (externalPgsUri != null && !externalPgsUri.trim().isEmpty())
                ? externalPgsUri.trim() : null;
        mInternalPlayer.addMediaSource(nextSource);
        PlaybackEventLog.log("无缝衔播已入队 " + token);
        return true;
    }

    /** 摘除尚未过渡的队列下一集（换源/切集/关开关/链接过期时调用，对当前播放零影响）。 */
    public final void clearQueuedNextMediaSource() {
        if (mInternalPlayer != null) {
            int currentIndex = mInternalPlayer.getCurrentMediaItemIndex();
            int count = mInternalPlayer.getMediaItemCount();
            if (count > currentIndex + 1) {
                mInternalPlayer.removeMediaItems(currentIndex + 1, count);
            }
        }
        clearQueuedFields();
    }

    public final boolean hasQueuedNext(@Nullable String token) {
        if (mInternalPlayer == null || token == null || !token.equals(mQueuedToken)) return false;
        return mInternalPlayer.getMediaItemCount() > mInternalPlayer.getCurrentMediaItemIndex() + 1;
    }

    /**
     * 用于跳过片头或跳过片尾时的同实例瞬切：直接跳到队列下一集的指定起播位置，
     * 不销毁播放器、不闪片头画面、不盖封面。
     */
    public final boolean seekToQueuedNext(String token, long startPositionMs) {
        if (!hasQueuedNext(token) || mInternalPlayer == null) return false;
        int nextIndex = mInternalPlayer.getCurrentMediaItemIndex() + 1;
        mInternalPlayer.seekTo(nextIndex, Math.max(0L, startPositionMs));
        return true;
    }

    private void clearQueuedFields() {
        mQueuedToken = null;
        mQueuedMediaSource = null;
        mQueuedPlayPath = null;
        mQueuedHeaders = null;
        mQueuedExternalPgsUri = null;
    }

    /** 子类覆盖钩子：无缝切集后重置单集默认字幕轨道选择状态。 */
    protected void onSeamlessMediaItemReset() {
    }

    public void setTrackSelector(TrackSelector trackSelector) {
        mTrackSelector = trackSelector;
    }

    public void setRenderersFactory(RenderersFactory renderersFactory) {
        mRenderersFactory = renderersFactory;
    }

    public void setLoadControl(LoadControl loadControl) {
        mLoadControl = loadControl;
    }

    /** Initial preparation policy; ordinary players retain automatic playback. */
    protected final void setPlayWhenPrepared(boolean playWhenPrepared) {
        mPlayWhenPrepared = playWhenPrepared;
    }

    /** Register on the application thread; replays a frame already rendered for this source. */
    public final void setOnRenderedFirstFrameListener(Runnable listener) {
        mOnRenderedFirstFrameListener = listener;
        if (listener != null && mRenderedFirstFrame) listener.run();
    }

    public final boolean hasRenderedFirstFrame() {
        return mRenderedFirstFrame;
    }

    /** Audio-only media can be ready for playback without ever rendering a video frame. */
    public final boolean isAudioOnlyReady() {
        if (mInternalPlayer == null || mInternalPlayer.getPlaybackState() != Player.STATE_READY) return false;
        Tracks tracks = mInternalPlayer.getCurrentTracks();
        return tracks.isTypeSelected(C.TRACK_TYPE_AUDIO) && !tracks.containsType(C.TRACK_TYPE_VIDEO);
    }

    private void resetRenderingState() {
        mRenderedFirstFrame = false;
        mRenderingStartSent = false;
    }

    @Override
    public void setDataSource(String path, Map<String, String> headers) {
        Log.i("CMVideo-runtime","echo-setDataSource:"+path);
        currentPlayPath = path;
        currentHeaders = copyHeaders(headers);
        mRetriedAsHls = false;
        mRetriedVideoSoftware = false;
        mDiagnostics.reset();
        mExternalPgsUri = null;
        mSelectExternalPgs = false;
        mRendererDecisionsLogged = false;
        clearQueuedFields();
        mActiveSeamlessToken = null;
        mAwaitingSeamlessCommit = false;
        resetRenderingState();
        if (mTrackSelector instanceof MobileDecodeTrackSelector) {
            ((MobileDecodeTrackSelector) mTrackSelector).resetDecisionLog();
        }
        mIsoProbeGeneration++;
        mIsoProbePending = false;
        mMediaSource = mMediaSourceHelper.getPlaybackSource(path, copyHeaders(currentHeaders), dolbyVisionOutputPolicy);
        mIsIsoSource = mMediaSource instanceof androidx.media3.exoplayer.source.iso.IsoMediaSource;
        String container = mIsIsoSource ? "ISO/BDMV"
                : mMediaSourceHelper.shouldProbeForIso(path, currentHeaders) ? "原盘签名探测中" : "常规";
        PlaybackEventLog.log("设置播放源，容器类型 " + container);
        // FFmpeg 能力自检：结果进事件流水，远程用户无需 logcat 即可反馈软解故障原因
        FfmpegSelfCheck.run();
    }

    /** 音频解码模式，诊断报告用 */
    public String describeAudioDecodeMode() {
        return mAudioDecodeMode == MobileDecodeTrackSelector.SOFTWARE ? "软解"
                : mAudioDecodeMode == MobileDecodeTrackSelector.AUTO ? "自动" : String.valueOf(mAudioDecodeMode);
    }

    @Override
    public void setDataSource(AssetFileDescriptor fd) {
        // 不支持AssetFileDescriptor方式
    }

    @Override
    public void start() {
        if (mInternalPlayer == null)
            return;
        mInternalPlayer.setPlayWhenReady(true);
    }

    @Override
    public void pause() {
        if (mInternalPlayer == null)
            return;
        mInternalPlayer.setPlayWhenReady(false);
    }

    @Override
    public void stop() {
        if (mInternalPlayer == null)
            return;
        if (mIsoProbePending) {
            mIsoProbeGeneration++;
            mIsoProbePending = false;
            mIsPreparing = false;
        }
        mInternalPlayer.stop();
    }

    @Override
    public void prepareAsync() {
        if (mInternalPlayer == null || mMediaSource == null) return;
        if (mSpeedPlaybackParameters != null) {
            mInternalPlayer.setPlaybackParameters(mSpeedPlaybackParameters);
        }
        mIsPreparing = true;
        resetRenderingState();
        if (currentPlayPath != null
                && mMediaSourceHelper.shouldProbeForIso(currentPlayPath, currentHeaders)) {
            if (mIsoProbePending) return;
            mIsoProbePending = true;
            final long generation = ++mIsoProbeGeneration;
            final String path = currentPlayPath;
            final Map<String, String> headers = copyHeaders(currentHeaders);
            ISO_PROBE_EXECUTOR.execute(() -> {
                boolean isIso = mMediaSourceHelper.isIsoDiscImage(path, headers);
                mMainHandler.post(() -> {
                    if (generation != mIsoProbeGeneration || mInternalPlayer == null) return;
                    mIsoProbePending = false;
                    if (isIso) {
                        Map<String, String> isoHeaders = copyHeaders(headers);
                        isoHeaders.put(ExoMediaSourceHelper.HEADER_FORMAT, "iso");
                        mMediaSource = mMediaSourceHelper.getPlaybackSource(path, isoHeaders, dolbyVisionOutputPolicy);
                        if (mExternalPgsUri != null) {
                            mMediaSource = mMediaSourceHelper.withPgsSubtitle(
                                    mMediaSource, mExternalPgsUri, copyHeaders(headers));
                        }
                    }
                    mIsIsoSource = isIso;
                    PlaybackEventLog.log("原盘签名探测完成：" + (isIso ? "识别为 ISO/UDF" : "非 ISO，按常规容器播放"));
                    prepareResolvedSource();
                });
            });
            return;
        }
        prepareResolvedSource();
    }

    private void prepareResolvedSource() {
        if (mInternalPlayer == null || mMediaSource == null) return;
        mInternalPlayer.setMediaSource(mMediaSource, isLive() ? C.TIME_UNSET : getStartPosition());
        markStartPositionApplied();
        mInternalPlayer.prepare();
    }

    @Override
    public void reset() {
        mIsoProbeGeneration++;
        mIsoProbePending = false;
        resetRenderingState();
        if (mInternalPlayer != null) {
            mInternalPlayer.stop();
            mInternalPlayer.clearMediaItems();
            mIsPreparing = false;
            mRetriedAsHls = false;
        }
        clearQueuedFields();
        mActiveSeamlessToken = null;
        mAwaitingSeamlessCommit = false;
    }

    @Override
    public boolean keepRenderViewOnReset() {
        return true;
    }

    @Override
    public boolean isPlaying() {
        if (mInternalPlayer == null)
            return false;
        int state = mInternalPlayer.getPlaybackState();
        switch (state) {
            case Player.STATE_BUFFERING:
            case Player.STATE_READY:
                return mInternalPlayer.getPlayWhenReady();
            case Player.STATE_IDLE:
            case Player.STATE_ENDED:
            default:
                return false;
        }
    }

    @Override
    public boolean isSeekable() {
        if (isLive()) return false;
        // Preserve initial VOD resume/preload before the source reports its timeline.
        return mInternalPlayer == null || mIsPreparing
                || mInternalPlayer.getCurrentTimeline().isEmpty()
                || mInternalPlayer.isCurrentMediaItemSeekable();
    }

    @Override
    public void seekTo(long time) {
        if (mInternalPlayer == null || !isSeekable())
            return;
        mInternalPlayer.seekTo(time);
    }

    @Override
    public void release() {
        mIsoProbeGeneration++;
        mIsoProbePending = false;
        if (mInternalPlayer != null) {
            mInternalPlayer.removeListener(this);
            mInternalPlayer.release();
            mInternalPlayer = null;
        }
        mIsPreparing = false;
        mSpeedPlaybackParameters = null;
        clearQueuedFields();
        mActiveSeamlessToken = null;
        mAwaitingSeamlessCommit = false;
        mSeamlessTransitionListener = null;
        resetRenderingState();
        mOnRenderedFirstFrameListener = null;
    }

    @Override
    public long getCurrentPosition() {
        if (mInternalPlayer == null)
            return 0;
        return mInternalPlayer.getCurrentPosition();
    }

    @Override
    public long getDuration() {
        if (mInternalPlayer == null)
            return 0;
        return mInternalPlayer.getDuration();
    }

    @Override
    public int getBufferedPercentage() {
        return mInternalPlayer == null ? 0 : mInternalPlayer.getBufferedPercentage();
    }

    @Override
    public void setSurface(Surface surface) {
        if (mInternalPlayer != null) {
            mInternalPlayer.setVideoSurface(surface);
        }
    }

    @Override
    public void setDisplay(SurfaceHolder holder) {
        if (holder == null)
            setSurface(null);
        else
            setSurface(holder.getSurface());
    }

    @Override
    public void setVolume(float leftVolume, float rightVolume) {
        if (mInternalPlayer != null)
            mInternalPlayer.setVolume((leftVolume + rightVolume) / 2);
    }

    @Override
    public void setLooping(boolean isLooping) {
        if (mInternalPlayer != null)
            mInternalPlayer.setRepeatMode(isLooping ? Player.REPEAT_MODE_ALL : Player.REPEAT_MODE_OFF);
    }

    @Override
    public void setOptions() {
        mInternalPlayer.setPlayWhenReady(mPlayWhenPrepared);
    }

    @Override
    public void setSpeed(float speed) {
        PlaybackParameters playbackParameters = new PlaybackParameters(speed);
        mSpeedPlaybackParameters = playbackParameters;
        if (mInternalPlayer != null) {
            mInternalPlayer.setPlaybackParameters(playbackParameters);
        }
    }

    @Override
    public float getSpeed() {
        if (mSpeedPlaybackParameters != null) {
            return mSpeedPlaybackParameters.speed;
        }
        return 1f;
    }

    @Override
    public long getTcpSpeed() {
        return PlayerUtils.getNetSpeed(mAppContext);
    }

    @Override
    public void onPlaybackStateChanged(int playbackState) {
        PlaybackEventLog.log("播放状态 " + playbackStateName(playbackState)
                + (mIsPreparing ? "（起播中）" : ""));
        if (mIsPreparing) {
            if (playbackState == Player.STATE_READY) {
                mIsPreparing = false;
                if (mPlayerEventListener != null) mPlayerEventListener.onPrepared();
                maybeNotifyRenderingStart();
            }
            return;
        }
        if (mPlayerEventListener == null) return;
        switch (playbackState) {
            case Player.STATE_BUFFERING:
                mPlayerEventListener.onInfo(MEDIA_INFO_BUFFERING_START, getBufferedPercentage());
                break;
            case Player.STATE_READY:
                mAwaitingSeamlessCommit = false;
                mPlayerEventListener.onInfo(MEDIA_INFO_BUFFERING_END, getBufferedPercentage());
                maybeNotifyRenderingStart();
                break;
            case Player.STATE_ENDED:
                mPlayerEventListener.onCompletion();
                break;
        }
    }

    @Override
    public void onRenderedFirstFrame() {
        if (mInternalPlayer == null) return;
        if (!mRenderedFirstFrame) {
            mRenderedFirstFrame = true;
            Runnable listener = mOnRenderedFirstFrameListener;
            if (listener != null) listener.run();
        }
        maybeNotifyRenderingStart();
    }

    @Override
    public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
        if (playWhenReady) maybeNotifyRenderingStart();
    }

    @Override
    public void onTracksChanged(Tracks tracks) {
        if (mSelectExternalPgs && trackSelector != null) {
            for (Tracks.Group group : tracks.getGroups()) {
                for (int i = 0; i < group.length; i++) {
                    if ("外挂 PGS".equals(group.getTrackFormat(i).label)) {
                        mSelectExternalPgs = false;
                        trackSelector.setParameters(trackSelector.buildUponParameters()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), i)));
                        break;
                    }
                }
            }
        }
        logRendererDecisionsOnce();
        maybeNotifyRenderingStart();
    }

    /** 轨道映射完成后的渲染器判定记录（去重，一次数据源只记一次），诊断报告用 */
    private void logRendererDecisionsOnce() {
        if (mRendererDecisionsLogged || !(mTrackSelector instanceof MobileDecodeTrackSelector)) return;
        mRendererDecisionsLogged = true;
        String decisions = ((MobileDecodeTrackSelector) mTrackSelector).describeRendererDecisions();
        if (!decisions.isEmpty()) {
            PlaybackEventLog.log("渲染器判定 " + decisions);
        }
    }

    private void maybeNotifyRenderingStart() {
        if (mRenderingStartSent || mIsPreparing || mInternalPlayer == null
                || !mInternalPlayer.getPlayWhenReady() || mPlayerEventListener == null) return;
        // Audio has no video first-frame callback. Keep its existing PLAYING notification,
        // but do not expose it through the video-only first-frame listener.
        if (mRenderedFirstFrame || isAudioOnlyReady()) {
            mRenderingStartSent = true;
            mPlayerEventListener.onInfo(MEDIA_INFO_RENDERING_START, 0);
        }
    }

    private static String playbackStateName(int state) {
        switch (state) {
            case Player.STATE_IDLE: return "IDLE";
            case Player.STATE_BUFFERING: return "缓冲中";
            case Player.STATE_READY: return "就绪";
            case Player.STATE_ENDED: return "播放结束";
            default: return "未知(" + state + ")";
        }
    }

    @Override
    public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
        if (mInternalPlayer == null || mediaItem == null || mQueuedToken == null) return;
        if (!mQueuedToken.equals(mediaItem.mediaId)) return;
        String transitionedToken = mQueuedToken;
        currentPlayPath = mQueuedPlayPath;
        currentHeaders = copyHeaders(mQueuedHeaders);
        mMediaSource = mQueuedMediaSource;
        mExternalPgsUri = mQueuedExternalPgsUri;
        mSelectExternalPgs = mQueuedExternalPgsUri != null;
        mRetriedAsHls = false;
        mRetriedVideoSoftware = false;
        mRendererDecisionsLogged = false;
        mActiveSeamlessToken = transitionedToken;
        mAwaitingSeamlessCommit = true;
        clearQueuedFields();
        onSeamlessMediaItemReset();
        // 静默摘除已播完的旧集（index < currentIndex），确保连续追剧数十集队列长度恒为 1
        int currentIndex = mInternalPlayer.getCurrentMediaItemIndex();
        if (currentIndex > 0) {
            mInternalPlayer.removeMediaItems(0, currentIndex);
        }
        PlaybackEventLog.log("无缝衔播生效 " + transitionedToken + " reason=" + reason);
        SeamlessTransitionListener listener = mSeamlessTransitionListener;
        if (listener != null) {
            listener.onSeamlessTransition(transitionedToken, reason);
        }
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        Log.e("CMVideo-runtime", "echo-Exo player error: " + currentPlayPath, error);
        if (mAwaitingSeamlessCommit && mActiveSeamlessToken != null) {
            boolean earlySeamlessFailure = mInternalPlayer == null || mInternalPlayer.getCurrentPosition() <= 3_000L;
            String failedToken = mActiveSeamlessToken;
            mAwaitingSeamlessCommit = false;
            mActiveSeamlessToken = null;
            if (earlySeamlessFailure) {
                clearQueuedNextMediaSource();
                SeamlessTransitionListener listener = mSeamlessTransitionListener;
                if (listener != null && listener.onSeamlessError(failedToken, error, true)) {
                    PlaybackEventLog.log("无缝衔播过渡失败，已转实时重解析恢复");
                    return;
                }
            }
        }
        if (mQueuedToken != null && mInternalPlayer != null) {
            String failedToken = mQueuedToken;
            long pos = Math.max(0L, mInternalPlayer.getCurrentPosition());
            long dur = mInternalPlayer.getDuration();
            boolean nearEnd = dur > 0 && pos >= dur - 2_000L;
            clearQueuedNextMediaSource();
            SeamlessTransitionListener listener = mSeamlessTransitionListener;
            if (nearEnd) {
                if (listener != null && listener.onSeamlessError(failedToken, error, true)) {
                    PlaybackEventLog.log("无缝衔播队尾预备失败，已转实时重解析恢复");
                    return;
                }
            } else {
                // 本集尚未播完、仅队列中的下一集预读报错：摘除下一集并恢复本集继续播，绝不提前跳集
                if (listener != null) listener.onSeamlessError(failedToken, error, false);
                mInternalPlayer.seekTo(pos);
                mInternalPlayer.prepare();
                PlaybackEventLog.log("无缝衔播队列预读异常，已摘除队列并保活当前集");
                return;
            }
        }
        if (retryVideoSoftware(error)) {
            PlaybackEventLog.log("进入错误处理：转软解重试");
            return;
        }
        if (retryAsHls(error)) {
            PlaybackEventLog.log("进入错误处理：转 HLS 重试");
            return;
        }
        PlaybackEventLog.log("进入错误处理：无可用恢复，报错给用户");
        if (mPlayerEventListener != null) {
            mPlayerEventListener.onError();
        }
    }

    private boolean retryVideoSoftware(PlaybackException error) {
        if (mRetriedVideoSoftware || mVideoDecodeMode != MobileDecodeTrackSelector.AUTO
                || mInternalPlayer == null || !(mTrackSelector instanceof MobileDecodeTrackSelector)
                || !(error instanceof ExoPlaybackException)) return false;
        ExoPlaybackException failure = (ExoPlaybackException) error;
        if (failure.type != ExoPlaybackException.TYPE_RENDERER || failure.rendererFormat == null
                || !MimeTypes.isVideo(failure.rendererFormat.sampleMimeType)) return false;
        Format format = failure.rendererFormat != null ? failure.rendererFormat : mDiagnostics.getVideoFormat();
        if (format == null || format.cryptoType != C.CRYPTO_TYPE_NONE
                || !FfmpegLibrary.supportsVideoOutput(format)) return false;
        mRetriedVideoSoftware = true;
        ((MobileDecodeTrackSelector) mTrackSelector).setDecodeModes(mAudioDecodeMode, MobileDecodeTrackSelector.SOFTWARE);
        resetRenderingState();
        mDiagnostics.onSoftwareRecovery();
        if (!isLive()) {
            mInternalPlayer.seekTo(Math.max(0, mInternalPlayer.getCurrentPosition()));
        }
        mInternalPlayer.prepare();
        return true;
    }

    /** Adds a SUP track once; keeps the existing source headers and playback state. */
    public final void setExternalPgsSubtitle(String uri) {
        if (uri == null || uri.equals(mExternalPgsUri) || mInternalPlayer == null || mMediaSource == null) return;
        mExternalPgsUri = uri;
        mSelectExternalPgs = true;
        long position = isLive() ? C.TIME_UNSET : Math.max(0, mInternalPlayer.getCurrentPosition());
        mMediaSource = mMediaSourceHelper.withPgsSubtitle(mMediaSource, uri, copyHeaders(currentHeaders));
        mInternalPlayer.setMediaSource(mMediaSource, position);
        mInternalPlayer.prepare();
    }

    private boolean retryAsHls(PlaybackException error) {
        if (mRetriedAsHls || mInternalPlayer == null || currentPlayPath == null) {
            return false;
        }
        if (!isContainerParsingError(error)) {
            return false;
        }
        MediaSource primarySource = unwrapMediaSource(mMediaSource);
        if (!(primarySource instanceof ProgressiveMediaSource)
                || !mMediaSourceHelper.canRetryAsHls(currentPlayPath, currentHeaders)) return false;
        mRetriedAsHls = true;
        Log.i("CMVideo-runtime", "echo-Exo retry as HLS: " + currentPlayPath);
        mDiagnostics.onHlsRetry();
        mMediaSource = mMediaSourceHelper.getHlsMediaSource(currentPlayPath, copyHeaders(currentHeaders));
        if (mExternalPgsUri != null) mMediaSource = mMediaSourceHelper.withPgsSubtitle(
                mMediaSource, mExternalPgsUri, copyHeaders(currentHeaders));
        mIsPreparing = true;
        resetRenderingState();
        mInternalPlayer.setMediaSource(mMediaSource, isLive() ? C.TIME_UNSET : getStartPosition());
        markStartPositionApplied();
        mInternalPlayer.prepare();
        // Preserve an explicitly paused preload when retrying a misidentified HLS source.
        return true;
    }

    private boolean isContainerParsingError(PlaybackException error) {
        int errorCode = error.errorCode;
        return errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED;
    }

    private static MediaSource unwrapMediaSource(@Nullable MediaSource source) {
        MediaSource current = source;
        while (current != null) {
            if (current instanceof MergingMediaSource) {
                current = ((MergingMediaSource) current).getPrimarySource();
            } else if (current instanceof NextEpisodeMediaCache.RetainingMediaSource) {
                current = ((NextEpisodeMediaCache.RetainingMediaSource) current).getChildSource();
            } else {
                break;
            }
        }
        return current;
    }

    private Map<String, String> copyHeaders(Map<String, String> headers) {
        return headers == null ? null : new HashMap<>(headers);
    }

    @Override
    public void onVideoSizeChanged(VideoSize videoSize) {
        if (mPlayerEventListener != null) {
            mPlayerEventListener.onVideoSizeChanged(videoSize.width, videoSize.height);
            if (videoSize.unappliedRotationDegrees > 0) {
                mPlayerEventListener.onInfo(MEDIA_INFO_VIDEO_ROTATION_CHANGED, videoSize.unappliedRotationDegrees);
            }
        }
    }
}
