package xyz.doikki.videoplayer.exo;

import android.util.Log;
import androidx.media3.decoder.ffmpeg.FfmpegLibrary;
import androidx.media3.common.MimeTypes;
import xyz.doikki.videoplayer.player.PlaybackEventLog;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One-shot FFmpeg capability self-check for the diagnostic report.
 *
 * <p>Media3's LibraryLoader swallows {@link UnsatisfiedLinkError} and only logs to logcat, which a
 * regular user cannot capture. This check performs the same load once more inside its own try/catch
 * so the exact failure reason (missing .so, version mismatch from JNI_OnLoad, etc.) can be placed
 * into the user-facing event log, and then probes every decoder our MIME map can request.
 */
public final class FfmpegSelfCheck {

    private static final String TAG = "FfmpegSelfCheck";

    private FfmpegSelfCheck() {
    }

    /**
     * Runs the load + decoder probe. Safe to call repeatedly: {@link System#loadLibrary} is a no-op
     * for an already-loaded library and all probe results are pure queries.
     */
    public static void run() {
        StringBuilder report = new StringBuilder();
        try {
            System.loadLibrary("ffmpegJNI");
        } catch (UnsatisfiedLinkError error) {
            Log.e(TAG, "loadLibrary ffmpegJNI failed", error);
            PlaybackEventLog.log("FFmpeg自检 库加载失败：" + error.getMessage()
                    + "（" + error.getClass().getSimpleName() + "）");
            return;
        }
        boolean available = FfmpegLibrary.isAvailable();
        if (!available) {
            report.append("FFmpeg自检 库可用性 false（JNI_OnLoad 未通过或依赖缺失）");
            PlaybackEventLog.log(report.toString());
            return;
        }
        report.append("FFmpeg自检 可用，版本 ").append(FfmpegLibrary.getVersion());
        Map<String, Boolean> decoders = probeDecoders();
        for (Map.Entry<String, Boolean> entry : decoders.entrySet()) {
            report.append("，").append(entry.getKey()).append(entry.getValue() ? "✓" : "✗");
        }
        Log.i(TAG, report.toString());
        PlaybackEventLog.log(report.toString());
    }

    /** MIME type -> FFmpeg decoder name probes covering everything getCodecName can return. */
    private static Map<String, Boolean> probeDecoders() {
        LinkedHashMap<String, Boolean> results = new LinkedHashMap<>();
        probe(results, "truehd", MimeTypes.AUDIO_TRUEHD);
        probe(results, "ac3", MimeTypes.AUDIO_AC3);
        probe(results, "eac3", MimeTypes.AUDIO_E_AC3);
        probe(results, "dts", MimeTypes.AUDIO_DTS);
        probe(results, "aac", MimeTypes.AUDIO_AAC);
        probe(results, "mp3", MimeTypes.AUDIO_MPEG);
        probe(results, "flac", MimeTypes.AUDIO_FLAC);
        probe(results, "opus", MimeTypes.AUDIO_OPUS);
        probe(results, "vorbis", MimeTypes.AUDIO_VORBIS);
        return results;
    }

    private static void probe(LinkedHashMap<String, Boolean> results, String label, String mimeType) {
        boolean supported = FfmpegLibrary.supportsFormat(mimeType);
        results.put(label, supported);
        if (!supported) {
            Log.w(TAG, "decoder probe " + label + " (" + mimeType + ") unavailable");
        }
    }
}
