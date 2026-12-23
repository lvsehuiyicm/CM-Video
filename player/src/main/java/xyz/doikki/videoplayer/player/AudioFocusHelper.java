package xyz.doikki.videoplayer.player;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import java.lang.ref.WeakReference;

/**
 * 音频焦点改变监听
 */
final class AudioFocusHelper {

    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private final WeakReference<VideoView> mWeakVideoView;

    private final FocusRequester mFocusRequester;
    private AudioManager.OnAudioFocusChangeListener mFocusListener;
    private volatile long mFocusGeneration;

    private boolean mStartRequested = false;
    private boolean mPausedForLoss = false;
    private int mCurrentFocus = 0;

    AudioFocusHelper(@NonNull VideoView videoView) {
        this(videoView, systemFocusRequester(videoView.getContext()));
    }

    // Keep platform focus requests replaceable in tests without taking focus from other apps.
    interface FocusRequester {
        int request(AudioManager.OnAudioFocusChangeListener listener);
        void abandon(AudioManager.OnAudioFocusChangeListener listener);
    }

    AudioFocusHelper(@NonNull VideoView videoView, @NonNull FocusRequester focusRequester) {
        mWeakVideoView = new WeakReference<>(videoView);
        mFocusRequester = focusRequester;
    }

    private static FocusRequester systemFocusRequester(Context context) {
        final AudioManager manager = (AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
        return new FocusRequester() {
            @Override
            public int request(AudioManager.OnAudioFocusChangeListener listener) {
                return manager == null ? AudioManager.AUDIOFOCUS_REQUEST_FAILED
                        : manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }

            @Override
            public void abandon(AudioManager.OnAudioFocusChangeListener listener) {
                if (manager != null) manager.abandonAudioFocus(listener);
            }
        };
    }

    private void postFocusChange(long generation, int focusChange) {
        // The platform may notify on another thread, including after abandon/re-request.
        mHandler.post(() -> {
            if (generation != mFocusGeneration || mFocusListener == null || mCurrentFocus == focusChange) return;
            mCurrentFocus = focusChange;
            handleAudioFocusChange(focusChange);
        });
    }

    private void handleAudioFocusChange(int focusChange) {
        final VideoView videoView = mWeakVideoView.get();
        if (videoView == null) {
            return;
        }
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN://获得焦点
            case AudioManager.AUDIOFOCUS_GAIN_TRANSIENT://暂时获得焦点
                if (mStartRequested || mPausedForLoss) {
                    mStartRequested = false;
                    mPausedForLoss = false;
                    videoView.start();
                }
                if (!videoView.isMute())//恢复音量
                    videoView.setVolume(1.0f, 1.0f);
                break;
            case AudioManager.AUDIOFOCUS_LOSS://焦点丢失
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT://焦点暂时丢失
                if (videoView.isPlaying()) {
                    mPausedForLoss = true;
                    videoView.pauseForAudioFocusLoss();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK://此时需降低音量
                if (videoView.isPlaying() && !videoView.isMute()) {
                    videoView.setVolume(0.1f, 0.1f);
                }
                break;
        }
    }

    /**
     * Requests to obtain the audio focus
     */
    void requestFocus() {
        if (mFocusListener != null && mCurrentFocus == AudioManager.AUDIOFOCUS_GAIN) {
            return;
        }

        abandonFocus();
        final long generation = mFocusGeneration;
        mFocusListener = focusChange -> postFocusChange(generation, focusChange);
        int status = mFocusRequester.request(mFocusListener);
        if (AudioManager.AUDIOFOCUS_REQUEST_GRANTED == status) {
            mCurrentFocus = AudioManager.AUDIOFOCUS_GAIN;
            return;
        }

        mStartRequested = true;
    }

    /**
     * Requests the system to drop the audio focus
     */
    void abandonFocus() {
        mFocusGeneration++;
        mHandler.removeCallbacksAndMessages(null);
        AudioManager.OnAudioFocusChangeListener listener = mFocusListener;
        mFocusListener = null;
        mCurrentFocus = 0;
        mStartRequested = false;
        mPausedForLoss = false;
        if (listener != null) mFocusRequester.abandon(listener);
    }
}
