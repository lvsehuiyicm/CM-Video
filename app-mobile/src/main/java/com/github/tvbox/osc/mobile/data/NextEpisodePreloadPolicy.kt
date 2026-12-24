package com.github.tvbox.osc.mobile.data

import com.github.tvbox.osc.mobile.ui.player.RepeatMode
import java.util.Locale
import okio.ByteString.Companion.encodeUtf8

/**
 * 下一集「L1 预加载 / L2 预缓存 / L3 无缝衔播」的纯逻辑策略：
 * 集中管理目标集选择、双阶段错峰触发窗口、协议适配与稳定缓存键生成，便于单元测试全覆盖。
 */
object NextEpisodePreloadPolicy {

    /** 长剧与短片的时长分界线：10 分钟 */
    const val LONG_EPISODE_THRESHOLD_MS = 10 * 60_000L
    /** 防试源误触发：常规观看至少播 5 秒后触发；若已拖进最后 60 秒则仅需稳定播 1 秒即立刻触发 */
    const val MIN_WATCHED_BEFORE_PRELOAD_MS = 5_000L
    const val MIN_WATCHED_NEAR_END_MS = 1_000L
    const val NEAR_END_FAST_TRACK_MS = 60_000L
    /** 长剧开启预缓存时，剩余有效时长 <= 180 秒触发 L1 解析 */
    const val LONG_L1_WINDOW_WITH_PRECACHE_MS = 180_000L
    /** 长剧仅开预加载时，剩余有效时长 <= 90 秒触发 L1（最大化保持签名新鲜） */
    const val LONG_L1_WINDOW_URL_ONLY_MS = 90_000L
    /** 长剧触发 L2 磁盘预缓存的剩余有效时长窗口 */
    const val LONG_L2_WINDOW_MS = 90_000L
    /** 触发 L3 无缝衔播入队（addMediaSource）的剩余有效时长窗口 */
    const val SEAMLESS_QUEUE_WINDOW_MS = 45_000L
    /** L3 入队兜底死线：剩余 <= 25 秒时无论 L2 是否下完都立刻交棒给 Media3 队列，确保绝对来得及无缝衔接 */
    const val SEAMLESS_FORCE_QUEUE_DEADLINE_MS = 25_000L
    /** 当前集前方安全缓冲水位：至少 15 秒才允许后台 L2 拉流（接近片尾时按剩余时长放宽） */
    const val MIN_CURRENT_BUFFERED_AHEAD_MS = 15_000L
    /** 同一集因暂停超时最多自动续期刷新次数 */
    const val MAX_EXPIRY_REFRESH_PER_EPISODE = 2
    /** 同一会话连续预载起播失败达到此次数后自动对本线路退避 */
    const val MAX_CONSECUTIVE_PRELOAD_FAILURES = 2
    /** 低存储保护线：设备可用空间低于 500 MB 时跳过 L2 磁盘预缓存 */
    const val MIN_FREE_STORAGE_BYTES = 500L * 1024 * 1024

    data class TriggerInput(
        val positionMs: Long,
        val durationMs: Long,
        val watchedElapsedMs: Long,
        val bufferedAheadMs: Long,
        val skipOutroSec: Int,
        val preloadEnabled: Boolean,
        val precacheEnabled: Boolean,
        val seamlessEnabled: Boolean,
        val autoNextEnabled: Boolean,
        val repeatMode: RepeatMode,
        val isLive: Boolean,
        val isPlaying: Boolean,
        val autoplay: Boolean = true,
        val playbackSpeed: Float = 1f,
    )

    data class TriggerDecision(
        val effectiveEndMs: Long,
        val remainingMs: Long,
        val shouldStartUrlPreload: Boolean,
        val shouldStartPrecache: Boolean,
        val shouldQueueSeamless: Boolean,
        val wallRemainingMs: Long = remainingMs,
    )

    /**
     * 按当前可见列表顺序计算「下一集」原始下标（与 DetailScreen.playAdjacentEpisode(1) 完全对齐）。
     * - `RepeatMode.One` 返回 -1（单集循环不需要预载下一集）
     * - `RepeatMode.Loop` 尾集循环回到可见列表第 1 集（仅当总集数 > 1）
     * - `RepeatMode.Order` 尾集返回 -1
     */
    fun nextEpisodeIndex(
        visibleEpisodes: List<Pair<Int, Episode>>,
        currentEpisodeIndex: Int,
        repeatMode: RepeatMode,
    ): Int {
        if (repeatMode == RepeatMode.One || visibleEpisodes.size <= 1 || currentEpisodeIndex < 0) return -1
        val visiblePos = visibleEpisodes.indexOfFirst { it.first == currentEpisodeIndex }
        if (visiblePos < 0) return -1
        val next = visibleEpisodes.getOrNull(visiblePos + 1)?.first
        if (next != null) return next
        return if (repeatMode == RepeatMode.Loop) visibleEpisodes.first().first else -1
    }

    /** 计算当前播放进度下应处于的预载/预缓/无缝入队决策 */
    fun evaluateTriggers(input: TriggerInput): TriggerDecision {
        val duration = input.durationMs.coerceAtLeast(0L)
        val position = input.positionMs.coerceAtLeast(0L)
        val outroMs = input.skipOutroSec.coerceAtLeast(0) * 1_000L
        val effectiveEndMs = if (duration > outroMs) duration - outroMs else duration
        val remainingMs = (effectiveEndMs - position).coerceAtLeast(0L)
        // 倍速播放（如 2x 或长按 3x 快进）按实际墙钟剩余时长折算窗口，避免高倍速下来不及预载入队
        val speedFactor = input.playbackSpeed.takeIf { it.isFinite() }?.coerceIn(1f, 4f)?.toDouble() ?: 1.0
        val wallRemainingMs = (remainingMs / speedFactor).toLong()

        val minWatched = if (wallRemainingMs <= NEAR_END_FAST_TRACK_MS) {
            MIN_WATCHED_NEAR_END_MS
        } else {
            MIN_WATCHED_BEFORE_PRELOAD_MS
        }
        val baseAllowed = input.preloadEnabled &&
            !input.isLive &&
            input.autoplay &&
            input.isPlaying &&
            input.repeatMode != RepeatMode.One &&
            effectiveEndMs > 0L &&
            input.watchedElapsedMs >= minWatched

        if (!baseAllowed) {
            return TriggerDecision(effectiveEndMs, remainingMs, false, false, false, wallRemainingMs)
        }

        val isLong = effectiveEndMs >= LONG_EPISODE_THRESHOLD_MS
        val progressRatio = position.toDouble() / effectiveEndMs.toDouble()

        val l1WindowMs = if (input.precacheEnabled) LONG_L1_WINDOW_WITH_PRECACHE_MS else LONG_L1_WINDOW_URL_ONLY_MS
        val shouldStartL1 = if (isLong) {
            wallRemainingMs <= l1WindowMs
        } else {
            progressRatio >= 0.60 || wallRemainingMs <= 60_000L
        }

        // 当前集缓冲健康判定：前方缓冲 >= 15s，或者当前集已快到尾（已把剩余内容缓冲得差不多）
        val bufferHealthy = input.bufferedAheadMs >= MIN_CURRENT_BUFFERED_AHEAD_MS ||
            (remainingMs <= MIN_CURRENT_BUFFERED_AHEAD_MS + 3_000L && input.bufferedAheadMs >= (remainingMs - 3_000L).coerceAtLeast(0L))

        val inL2Window = if (isLong) {
            wallRemainingMs <= LONG_L2_WINDOW_MS
        } else {
            progressRatio >= 0.75 || wallRemainingMs <= 45_000L
        }
        val shouldStartL2 = shouldStartL1 && input.precacheEnabled && bufferHealthy && inL2Window

        val inL3Window = if (effectiveEndMs >= SEAMLESS_QUEUE_WINDOW_MS * 2) {
            wallRemainingMs <= SEAMLESS_QUEUE_WINDOW_MS
        } else {
            progressRatio >= 0.55 || wallRemainingMs <= SEAMLESS_QUEUE_WINDOW_MS
        }
        val shouldQueueL3 = shouldStartL1 &&
            input.precacheEnabled &&
            input.seamlessEnabled &&
            input.autoNextEnabled &&
            inL3Window

        return TriggerDecision(
            effectiveEndMs = effectiveEndMs,
            remainingMs = remainingMs,
            shouldStartUrlPreload = shouldStartL1,
            shouldStartPrecache = shouldStartL2,
            shouldQueueSeamless = shouldQueueL3,
            wallRemainingMs = wallRemainingMs,
        )
    }

    /**
     * 业务稳定的预缓存 Key（剥离动态签名 query），使 Progressive MP4/MKV 在签名过期刷新后
     * 依然能直接复用已缓存的开头分片。
     */
    fun stableCacheKey(
        sourceKey: String,
        flag: String,
        episodeUrl: String,
        qualityName: String,
    ): String {
        val raw = "$sourceKey\u0000$flag\u0000$episodeUrl\u0000$qualityName"
        return "next-preload:" + raw.encodeUtf8().sha256().hex()
    }

    /**
     * 判断直链是否适合 L3 无缝衔播入队（addMediaSource）：
     * 相比 L2 磁盘预缓存，L3 只在本集缓冲读到末尾后由 ExoPlayer 顺滑接力，
     * 因此**允许 `127.0.0.1` / `localhost` / `proxy://` 等本地代理直链**，仅排除直播、RTMP/RTSP 与 ISO 原盘。
     */
    fun isSeamlessEligible(
        url: String,
        headers: Map<String, String>,
        isLive: Boolean,
    ): Boolean {
        if (isLive || url.isBlank()) return false
        val lower = url.trim().lowercase(Locale.ROOT)
        if (lower.startsWith("rtmp://") || lower.startsWith("rtsp://")) return false
        val path = lower.substringBefore('?').substringBefore('#')
        if (path.endsWith(".iso")) return false
        val format = headers.entries.firstOrNull { it.key.equals("X-CMVideo-Format", true) || it.key.equals("TVBox-Format", true) }?.value
            ?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (format == "iso" || format == "video/iso") return false
        return true
    }

    /**
     * 判断直链是否适合做 L2 磁盘预缓存：
     * - 跳过直播、rtmp/rtsp、本地文件、data URI、ISO 原盘、proxy:// 与 127.0.0.1 本地代理（防网盘代理单通道抢流）
     */
    fun isPrecacheEligible(
        url: String,
        headers: Map<String, String>,
        isLive: Boolean,
    ): Boolean {
        if (isLive || url.isBlank()) return false
        val lower = url.trim().lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val host = runCatching { okhttp3.HttpUrl.parse(url)?.host()?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        if (host.isEmpty() || host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "0.0.0.0") {
            return false
        }
        val path = lower.substringBefore('?').substringBefore('#')
        if (path.endsWith(".iso")) return false
        val format = headers.entries.firstOrNull { it.key.equals("X-CMVideo-Format", true) || it.key.equals("TVBox-Format", true) }?.value
            ?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (format == "iso" || format == "video/iso") return false
        return true
    }

    /**
     * 判断是否自适应清单流（HLS / DASH）。
     * - 自适应流的子切片通常自带独立短效签名，链接过期后必须作废旧缓存重新拉取；
     * - Progressive 流（MP4 / MKV 等）按稳定业务 Key 存储，签名刷新后旧前缀分片仍可复用。
     */
    fun isAdaptiveStream(url: String, headers: Map<String, String>): Boolean {
        val format = headers.entries.firstOrNull { it.key.equals("X-CMVideo-Format", true) || it.key.equals("TVBox-Format", true) }?.value
            ?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (format == "hls" || format.contains("mpegurl") || format.contains("m3u8") ||
            format == "dash" || format == "mpd" || format.contains("dash+xml")
        ) {
            return true
        }
        val lower = url.lowercase(Locale.ROOT)
        val path = lower.substringBefore('?').substringBefore('#')
        if (path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".mov") ||
            path.endsWith(".flv") || path.endsWith(".webm") || path.endsWith(".avi")
        ) {
            return false
        }
        return lower.contains(".m3u8") || lower.contains("type=hls") || lower.contains("format=hls") ||
            lower.contains(".mpd") || lower.contains("type=mpd") || lower.contains("type=dash") ||
            lower.contains("format=mpd") || lower.contains("format=dash")
    }
}
