package com.github.tvbox.osc.mobile.data

import android.content.Context
import android.util.Log
import com.github.tvbox.osc.mobile.ui.player.NextEpisodePrecacheBridge
import com.github.tvbox.osc.mobile.ui.player.PlaybackPrefs
import com.github.tvbox.osc.mobile.ui.player.RepeatMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.Locale

/** 播放器定期上报给预加载协调器的轻量快照。 */
data class PreloadProgressSnapshot(
    val positionMs: Long,
    val durationMs: Long,
    val watchedElapsedMs: Long,
    val bufferedAheadMs: Long,
    val skipIntroSec: Int,
    val skipOutroSec: Int,
    val repeatMode: RepeatMode,
    val engine: Int,
    val isLive: Boolean,
    val isPlaying: Boolean,
    val autoplay: Boolean,
    val audioOnly: Boolean,
    val playbackSpeed: Float = 1f,
)

/** 与具体页面解耦的选集上下文：DetailViewModel 使用的预载状态机。 */
data class PreloadEpisodeContext(
    val sourceKey: String,
    val flag: String,
    val sourceIndex: Int,
    val playingEpisodeIndex: Int,
    val episodes: List<Episode>,
    val reversed: Boolean,
    val preferredQualityName: String?,
    val preferredQualityIndex: Int,
)

/** 无副作用解析产出的单集完整播放载体。 */
data class ResolvedEpisodePayload(
    val sourceIndex: Int,
    val episodeIndex: Int,
    val sourceKey: String,
    val flag: String,
    val episodeUrl: String,
    val episodeName: String,
    val qualities: List<QualityItem>,
    val qualityIndex: Int,
    val request: PlayRequest,
    val expiresAtMs: Long,
    val cacheKey: String,
    val adaptive: Boolean,
    val precacheEligible: Boolean,
    val seamlessEligible: Boolean = NextEpisodePreloadPolicy.isSeamlessEligible(
        request.url, request.headers, request.isLive,
    ),
)

/** 预加载协调器对外接口：驱动播放器 L3 无缝入队/取消。 */
interface SeamlessQueueDriver {
    fun queueSeamlessNext(token: String, request: PlayRequest, cacheKey: String?, cachedBytes: Long): Boolean
    fun clearSeamlessNext()
}

/**
 * 追剧下一集单槽位预载协调器（L1 预加载 + L2 预缓存 + L3 无缝衔播）：
 * - 严格单槽位、单并发，只预载紧邻的下一集
 * - 支持手动切集撞上在途预载时的 In-flight 合并复用
 * - 支持短效链接过期自动刷新（Progressive 保留稳定分片，HLS/DASH 作废重缓）
 * - 支持消费后滚动释放（用完即焚）与连续失败会话退避
 */
/** 可替换的环境适配层：生产环境走 PlaybackPrefs + NextEpisodePrecacheBridge，单测走纯 JVM 桩实现。 */
internal interface PreloadEnvironment {
    val preloadEnabled: Boolean
    val precacheEnabled: Boolean
    val seamlessEnabled: Boolean
    val autoNextEnabled: Boolean
    fun precacheBudget(): PlaybackPrefs.PrecacheBudget
    fun isEngineEligible(engine: Int): Boolean
    fun canStartPrecacheNow(context: Context?, engine: Int): Boolean
    fun startPrecache(
        context: Context?,
        episodeKey: String,
        url: String,
        headers: Map<String, String>,
        startPositionMs: Long,
        durationMs: Long,
        maxBytes: Long,
        onProgress: (String, Long) -> Unit,
        onCompleted: (String, Long) -> Unit,
        onFailed: (String, String) -> Unit,
    )
    fun stopPrecache(context: Context?)
    fun evict(context: Context?, episodeKey: String?)
    fun evictAllUnused(context: Context?)
    fun cachedBytesFor(context: Context?, episodeKey: String?): Long
}

private object DefaultPreloadEnvironment : PreloadEnvironment {
    override val preloadEnabled: Boolean get() = PlaybackPrefs.nextEpisodePreload
    override val precacheEnabled: Boolean get() = PlaybackPrefs.nextEpisodePrecache
    override val seamlessEnabled: Boolean get() = PlaybackPrefs.nextEpisodeSeamless
    override val autoNextEnabled: Boolean get() = PlaybackPrefs.autoNext
    override fun precacheBudget() = PlaybackPrefs.precacheBudget()
    override fun isEngineEligible(engine: Int) = NextEpisodePrecacheBridge.isEngineEligible(engine)
    override fun canStartPrecacheNow(context: Context?, engine: Int) =
        context != null && NextEpisodePrecacheBridge.canStartPrecacheNow(context, engine)
    override fun startPrecache(
        context: Context?,
        episodeKey: String,
        url: String,
        headers: Map<String, String>,
        startPositionMs: Long,
        durationMs: Long,
        maxBytes: Long,
        onProgress: (String, Long) -> Unit,
        onCompleted: (String, Long) -> Unit,
        onFailed: (String, String) -> Unit,
    ) {
        if (context == null) {
            onFailed(episodeKey, "no_context")
            return
        }
        NextEpisodePrecacheBridge.startPrecache(
            context, episodeKey, url, headers, startPositionMs, durationMs, maxBytes,
            onProgress, onCompleted, onFailed,
        )
    }
    override fun stopPrecache(context: Context?) {
        if (context != null) NextEpisodePrecacheBridge.stopPrecache(context)
    }
    override fun evict(context: Context?, episodeKey: String?) {
        if (context != null) NextEpisodePrecacheBridge.evict(context, episodeKey)
    }
    override fun evictAllUnused(context: Context?) {
        if (context != null) NextEpisodePrecacheBridge.evictAllUnused(context)
    }
    override fun cachedBytesFor(context: Context?, episodeKey: String?) =
        if (context == null) 0L else NextEpisodePrecacheBridge.cachedBytesFor(context, episodeKey)
}

internal class NextEpisodePreloader(
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val env: PreloadEnvironment = DefaultPreloadEnvironment,
) {
    private companion object {
        const val TAG = "NextEpPreload"
        const val AUDIO_ONLY_PRECACHE_MAX_BYTES = 2L * 1024 * 1024
        const val MIN_SEAMLESS_READY_BYTES = 1024 * 1024L

        fun logInfo(msg: String) {
            runCatching { Log.i(TAG, msg) }
        }

        fun logWarn(msg: String) {
            runCatching { Log.w(TAG, msg) }
        }
    }

    data class TargetKey(
        val sourceKey: String,
        val flag: String,
        val sourceIndex: Int,
        val episodeIndex: Int,
        val episodeUrl: String,
        val preferredQualityName: String?,
        val preferredQualityIndex: Int,
    )

    enum class PrecacheState { Idle, Running, Completed, Failed }

    private data class Slot(
        val target: TargetKey,
        val payload: ResolvedEpisodePayload,
        val resolvedAtMs: Long,
        val expiresAtMs: Long,
        var precacheState: PrecacheState = PrecacheState.Idle,
        var cachedBytes: Long = 0L,
        var seamlessToken: String? = null,
        var seamlessQueued: Boolean = false,
    )

    private var inFlightTarget: TargetKey? = null
    private var inFlightJob: Deferred<ResolvedEpisodePayload?>? = null
    private var ready: Slot? = null
    private var failedTarget: TargetKey? = null
    private val refreshAttempts = HashMap<TargetKey, Int>()

    /** 当前正在播放的集对应的预缓存键：切到下一集后负责滚动释放上一集磁盘分片 */
    private var activePlayingCacheKey: String? = null
    /** 会话级风控退避：同一 sourceKey|flag 连续失败 >= 2 次则本会话暂停预载 */
    private val consecutiveFailuresByRoute = HashMap<String, Int>()
    private var seamlessDriver: SeamlessQueueDriver? = null
    @Volatile
    var liveStatus: String = "未触发"
        private set
    private var lastLoggedStatus: String = ""
    private var lastTraceAtMs: Long = 0L

    private fun updateStatus(status: String, snapshot: PreloadProgressSnapshot? = null, extra: String = "") {
        liveStatus = status
        val now = nowMs()
        if (status != lastLoggedStatus || (snapshot != null && now - lastTraceAtMs >= 5_000L)) {
            lastLoggedStatus = status
            lastTraceAtMs = now
            val detail = if (snapshot != null) {
                " pos=${snapshot.positionMs / 1000}s/${snapshot.durationMs / 1000}s" +
                    " watched=${snapshot.watchedElapsedMs / 1000}s buf=${snapshot.bufferedAheadMs / 1000}s" +
                    " playing=${snapshot.isPlaying} eng=${snapshot.engine} live=${snapshot.isLive}" +
                    " repeat=${snapshot.repeatMode}" +
                    if (extra.isNotEmpty()) " $extra" else ""
            } else {
                if (extra.isNotEmpty()) " $extra" else ""
            }
            logInfo("status=[$status]$detail")
        }
    }

    fun attachSeamlessDriver(driver: SeamlessQueueDriver?) {
        seamlessDriver = driver
    }

    /** 每次播放进度心跳（400ms）驱动 L1 / L2 / L3 状态演进（DetailScreen 便捷入口）。 */
    fun onProgressTick(
        context: Context?,
        state: DetailUiState,
        snapshot: PreloadProgressSnapshot,
        resolveNext: suspend (TargetKey) -> ResolvedEpisodePayload?,
    ) {
        val info = state.info ?: run {
            updateStatus("无详情信息", snapshot)
            return
        }
        if (info.article != null) {
            updateStatus("图文详情跳过", snapshot)
            return
        }
        val playingSourceIndex = state.playingSourceIndex
        val playingEpisodeIndex = state.playingEpisodeIndex
        if (playingSourceIndex < 0 || playingEpisodeIndex < 0) {
            updateStatus("等待播放下标", snapshot, "srcIdx=$playingSourceIndex epIdx=$playingEpisodeIndex")
            return
        }
        val playingSource = state.sources.getOrNull(playingSourceIndex) ?: return
        onProgressTick(
            context = context,
            epCtx = PreloadEpisodeContext(
                sourceKey = info.sourceKey,
                flag = playingSource.flag,
                sourceIndex = playingSourceIndex,
                playingEpisodeIndex = playingEpisodeIndex,
                episodes = playingSource.episodes,
                reversed = state.reversed,
                preferredQualityName = state.qualities.getOrNull(state.qualityIndex)?.name,
                preferredQualityIndex = state.qualityIndex,
            ),
            snapshot = snapshot,
            resolveNext = resolveNext,
        )
    }

    /** 每次播放进度心跳（400ms）驱动 L1 / L2 / L3 状态演进。 */
    fun onProgressTick(
        context: Context?,
        epCtx: PreloadEpisodeContext,
        snapshot: PreloadProgressSnapshot,
        resolveNext: suspend (TargetKey) -> ResolvedEpisodePayload?,
    ) {
        if (epCtx.sourceKey.isBlank() || epCtx.sourceIndex < 0 || epCtx.playingEpisodeIndex < 0) {
            updateStatus("等待播放下标", snapshot, "srcIdx=${epCtx.sourceIndex} epIdx=${epCtx.playingEpisodeIndex}")
            return
        }

        val preloadEnabled = env.preloadEnabled
        val precacheEnabled = preloadEnabled &&
            env.precacheEnabled &&
            env.isEngineEligible(snapshot.engine)
        val seamlessEnabled = precacheEnabled && env.seamlessEnabled
        val autoNextEnabled = env.autoNextEnabled

        val routeKey = "${epCtx.sourceKey}|${epCtx.flag}"
        if (!preloadEnabled || isRouteBackedOff(routeKey)) {
            updateStatus(if (!preloadEnabled) "已关闭" else "本线路已自动退避", snapshot)
            if (ready != null || inFlightJob != null) {
                cancelPending(context, evictReady = true)
            }
            return
        }

        // 计算当前播放线路的可见集序（尊重 reversed）
        val visibleEpisodes = epCtx.episodes
            .mapIndexed { index, ep -> index to ep }
            .let { if (epCtx.reversed) it.reversed() else it }
        val nextEpisodeIndex = NextEpisodePreloadPolicy.nextEpisodeIndex(
            visibleEpisodes,
            epCtx.playingEpisodeIndex,
            snapshot.repeatMode,
        )
        if (nextEpisodeIndex < 0) {
            updateStatus(
                if (snapshot.repeatMode == RepeatMode.One) "单集循环跳过" else "无下一集",
                snapshot,
                "ep=${epCtx.playingEpisodeIndex} total=${epCtx.episodes.size} rev=${epCtx.reversed}",
            )
            if (ready != null || inFlightJob != null) cancelPending(context, evictReady = true)
            return
        }
        val nextEpisode = epCtx.episodes.getOrNull(nextEpisodeIndex) ?: return
        val target = TargetKey(
            sourceKey = epCtx.sourceKey,
            flag = epCtx.flag,
            sourceIndex = epCtx.sourceIndex,
            episodeIndex = nextEpisodeIndex,
            episodeUrl = nextEpisode.url,
            preferredQualityName = epCtx.preferredQualityName,
            preferredQualityIndex = epCtx.preferredQualityIndex,
        )

        // 若目标已变化，清理旧槽位
        if ((ready != null && ready?.target != target) || (inFlightTarget != null && inFlightTarget != target)) {
            cancelPending(context, evictReady = true)
        }
        if (failedTarget != null && failedTarget != target) {
            failedTarget = null
        }

        val now = nowMs()
        // 检查已就绪的槽位是否已过期（例如用户中途暂停了半小时）
        ready?.let { slot ->
            if (now >= slot.expiresAtMs) {
                logInfo("preloaded URL expired ep=${slot.target.episodeIndex}, invalidating")
                if (slot.seamlessQueued) {
                    seamlessDriver?.clearSeamlessNext()
                }
                env.stopPrecache(context)
                // HLS/DASH 子切片与清单签名强绑定，过期必须作废；Progressive 按稳定业务 Key 保留已缓存前缀
                if (slot.payload.adaptive) {
                    env.evict(context, slot.payload.cacheKey)
                }
                ready = null
                val attempts = (refreshAttempts[target] ?: 0) + 1
                refreshAttempts[target] = attempts
                if (attempts > NextEpisodePreloadPolicy.MAX_EXPIRY_REFRESH_PER_EPISODE) {
                    failedTarget = target
                    return
                }
            }
        }

        val decision = NextEpisodePreloadPolicy.evaluateTriggers(
            NextEpisodePreloadPolicy.TriggerInput(
                positionMs = snapshot.positionMs,
                durationMs = snapshot.durationMs,
                watchedElapsedMs = snapshot.watchedElapsedMs,
                bufferedAheadMs = snapshot.bufferedAheadMs,
                skipOutroSec = snapshot.skipOutroSec,
                preloadEnabled = preloadEnabled,
                precacheEnabled = precacheEnabled,
                seamlessEnabled = seamlessEnabled,
                autoNextEnabled = autoNextEnabled,
                repeatMode = snapshot.repeatMode,
                isLive = snapshot.isLive,
                isPlaying = snapshot.isPlaying,
                autoplay = snapshot.autoplay,
                playbackSpeed = snapshot.playbackSpeed,
            ),
        )

        // 若无缝条件已关闭（如用户刚切了单集循环或关掉自动连播），立刻摘除已入队的 L3
        ready?.let { slot ->
            if (slot.seamlessQueued && !decision.shouldQueueSeamless) {
                seamlessDriver?.clearSeamlessNext()
                slot.seamlessQueued = false
                slot.seamlessToken = null
            }
        }

        // ---- 阶段一：L1 地址预加载 ----
        if (decision.shouldStartUrlPreload && ready == null && inFlightJob == null && failedTarget != target) {
            updateStatus("L1 正在预解析下一集…", snapshot, "nextEp=$nextEpisodeIndex rem=${decision.remainingMs / 1000}s")
            startUrlPreload(context, target, resolveNext)
            return
        }

        val slot = ready ?: run {
            if (inFlightJob != null) {
                updateStatus("L1 正在预解析下一集…", snapshot, "nextEp=$nextEpisodeIndex")
            } else if (failedTarget == target) {
                updateStatus("下集预解析失败，切集时将实时重解析", snapshot, "nextEp=$nextEpisodeIndex")
            } else if (!decision.shouldStartUrlPreload) {
                val remSec = decision.remainingMs / 1000L
                val statusText = when {
                    !snapshot.isPlaying -> "暂停中"
                    decision.effectiveEndMs >= NextEpisodePreloadPolicy.LONG_EPISODE_THRESHOLD_MS &&
                        decision.wallRemainingMs > (if (precacheEnabled) NextEpisodePreloadPolicy.LONG_L1_WINDOW_WITH_PRECACHE_MS else NextEpisodePreloadPolicy.LONG_L1_WINDOW_URL_ONLY_MS) -> {
                        val triggerMin = if (precacheEnabled) 3 else 1
                        String.format(Locale.US, "剩 %d 分钟时自动预载（当前剩 %d:%02d）", triggerMin, remSec / 60, remSec % 60)
                    }
                    else -> "起播稳定中（剩余 ${remSec}s）"
                }
                updateStatus(statusText, snapshot, "nextEp=$nextEpisodeIndex rem=${remSec}s spd=${snapshot.playbackSpeed}")
            }
            return
        }

        // 是否已进入 L3 无缝入队死线：墙钟剩余 <= 25s 时跳过未启动的 L2 磁盘下载，直接交给 ExoPlayer 播放列表缓冲
        val hitSeamlessDeadline = decision.shouldQueueSeamless &&
            decision.wallRemainingMs <= NextEpisodePreloadPolicy.SEAMLESS_FORCE_QUEUE_DEADLINE_MS

        // ---- 阶段二：L2 媒体预缓存 ----
        if (decision.shouldStartPrecache &&
            !hitSeamlessDeadline &&
            !slot.seamlessQueued &&
            slot.precacheState == PrecacheState.Idle &&
            slot.payload.precacheEligible &&
            env.canStartPrecacheNow(context, snapshot.engine)
        ) {
            val budget = env.precacheBudget()
            val maxBytes = if (slot.payload.request.audioOnly) {
                minOf(budget.maxBytes, AUDIO_ONLY_PRECACHE_MAX_BYTES)
            } else {
                budget.maxBytes
            }
            val startPosMs = if (snapshot.skipIntroSec > 0 && !slot.payload.request.audioOnly) {
                snapshot.skipIntroSec * 1_000L
            } else {
                0L
            }
            // Progressive 签名续期后如果磁盘上已经有足够的分片，直接视为 Completed
            val existingCached = env.cachedBytesFor(context, slot.payload.cacheKey)
            if (!slot.payload.adaptive && existingCached >= maxBytes / 2) {
                slot.cachedBytes = existingCached
                slot.precacheState = PrecacheState.Completed
            } else {
                slot.precacheState = PrecacheState.Running
                liveStatus = "L2 预缓存启动中…"
                env.startPrecache(
                    context = context,
                    episodeKey = slot.payload.cacheKey,
                    url = slot.payload.request.url,
                    headers = slot.payload.request.headers,
                    startPositionMs = startPosMs,
                    durationMs = budget.durationMs,
                    maxBytes = maxBytes,
                    onProgress = { key, bytes ->
                        if (ready?.payload?.cacheKey == key) {
                            ready?.cachedBytes = bytes
                            if (ready?.seamlessQueued != true) {
                                liveStatus = String.format(Locale.US, "L2 预缓中 %.1f MB", bytes / (1024.0 * 1024.0))
                            }
                        }
                    },
                    onCompleted = { key, bytes ->
                        if (ready?.payload?.cacheKey == key) {
                            ready?.cachedBytes = bytes
                            ready?.precacheState = PrecacheState.Completed
                            if (ready?.seamlessQueued != true) {
                                liveStatus = String.format(Locale.US, "L2 预缓完成 %.1f MB", bytes / (1024.0 * 1024.0))
                            }
                        }
                    },
                    onFailed = { key, reason ->
                        logWarn("L2 precache failed key=$key reason=$reason")
                        if (ready?.payload?.cacheKey == key) {
                            ready?.precacheState = PrecacheState.Failed
                        }
                    },
                )
            }
        }

        // ---- 阶段三：L3 无缝衔播入队 ----
        // 关键：L3 不被 L2 阻塞死！只要 L2 完成/达到1MB，或 L2 不适用/已失败/不满足网络，或已逼近死线(<=25s)，
        // 立刻停掉 L2（保留已落盘分片，释放缓存锁）并直接挂入 Media3 播放列表，由 ExoPlayer 原生接力实现零黑屏无缝衔播！
        val l2DoneOrUsable = slot.precacheState == PrecacheState.Completed ||
            slot.cachedBytes >= MIN_SEAMLESS_READY_BYTES
        val l2Unavailable = slot.precacheState == PrecacheState.Failed ||
            !slot.payload.precacheEligible ||
            !env.canStartPrecacheNow(context, snapshot.engine)
        val readyToQueueSeamless = l2DoneOrUsable || l2Unavailable || hitSeamlessDeadline
        val compatibleMediaKind = slot.payload.request.audioOnly == snapshot.audioOnly &&
            !slot.payload.request.isLive &&
            slot.payload.seamlessEligible
        if (decision.shouldQueueSeamless &&
            !slot.seamlessQueued &&
            readyToQueueSeamless &&
            compatibleMediaKind
        ) {
            val driver = seamlessDriver ?: return
            // 入队前停掉在途 L2 写入（已写入分片完整保留），彻底避免 SimpleCache 写锁冲突
            if (slot.precacheState == PrecacheState.Running) {
                env.stopPrecache(context)
                slot.precacheState = if (slot.cachedBytes > 0L) PrecacheState.Completed else PrecacheState.Idle
            }
            val token = "seamless:${slot.target.episodeIndex}:${slot.resolvedAtMs}"
            val cachedBytes = maxOf(
                slot.cachedBytes,
                env.cachedBytesFor(context, slot.payload.cacheKey),
            )
            val queuedReq = slot.payload.request.copy(
                fromPreload = true,
                preloadEpisodeIndex = slot.target.episodeIndex,
                preloadCacheKey = slot.payload.cacheKey.takeIf { cachedBytes > 0L },
                preloadHitSummary = buildHitSummary(seamless = true, cachedBytes = cachedBytes),
            )
            if (driver.queueSeamlessNext(token, queuedReq, queuedReq.preloadCacheKey, cachedBytes)) {
                slot.seamlessToken = token
                slot.seamlessQueued = true
                slot.cachedBytes = cachedBytes
                updateStatus(
                    if (cachedBytes > 0L) {
                        String.format(Locale.US, "L3 无缝已就绪（预缓 %.1f MB）", cachedBytes / (1024.0 * 1024.0))
                    } else {
                        "L3 无缝已就绪（队列预读）"
                    },
                    snapshot,
                    "ep=${slot.target.episodeIndex} cached=${cachedBytes / 1024}KB",
                )
            } else {
                updateStatus("L3 入队失败", snapshot, "ep=${slot.target.episodeIndex}")
            }
        } else if (!slot.seamlessQueued && slot.precacheState == PrecacheState.Idle) {
            updateStatus("L1 已就绪（待入队）", snapshot, "rem=${decision.remainingMs / 1000}s l2=${decision.shouldStartPrecache} l3=${decision.shouldQueueSeamless}")
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startUrlPreload(
        context: Context?,
        target: TargetKey,
        resolveNext: suspend (TargetKey) -> ResolvedEpisodePayload?,
    ) {
        inFlightTarget = target
        val job = scope.async {
            try {
                resolveNext(target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarn("L1 preload failed ep=${target.episodeIndex}: ${e.message}")
                null
            }
        }
        inFlightJob = job
        job.invokeOnCompletion { error ->
            if (inFlightJob !== job) return@invokeOnCompletion
            inFlightJob = null
            inFlightTarget = null
            if (error != null) return@invokeOnCompletion
            val payload = runCatching { job.getCompleted() }.getOrNull()
            if (payload == null) {
                failedTarget = target
                return@invokeOnCompletion
            }
            val now = nowMs()
            if (now >= payload.expiresAtMs) {
                failedTarget = target
                return@invokeOnCompletion
            }
            ready = Slot(
                target = target,
                payload = payload,
                resolvedAtMs = now,
                expiresAtMs = payload.expiresAtMs,
            )
            logInfo("L1 preload ready ep=${target.episodeIndex} ttl=${(payload.expiresAtMs - now) / 1000}s")
        }
    }

    /**
     * 切集消费：
     * 1. 若已有未过期的就绪槽位直接命中返回；
     * 2. 若目标恰好正在后台解析中（In-flight），直接 await 合并复用，绝不重复发请求！
     */
    suspend fun consumeOrAwait(context: Context?, target: TargetKey): ResolvedEpisodePayload? {
        val now = nowMs()
        ready?.let { slot ->
            if (slot.target == target) {
                ready = null
                if (slot.seamlessQueued) seamlessDriver?.clearSeamlessNext()
                env.stopPrecache(context)
                if (now < slot.expiresAtMs) {
                    val cachedBytes = maxOf(
                        slot.cachedBytes,
                        env.cachedBytesFor(context, slot.payload.cacheKey),
                    )
                    val hitReq = slot.payload.request.copy(
                        fromPreload = true,
                        preloadEpisodeIndex = slot.target.episodeIndex,
                        preloadCacheKey = slot.payload.cacheKey.takeIf { cachedBytes > 0L },
                        preloadHitSummary = buildHitSummary(seamless = false, cachedBytes = cachedBytes),
                    )
                    logInfo("consume preload HIT ep=${target.episodeIndex} summary=${hitReq.preloadHitSummary}")
                    return slot.payload.copy(request = hitReq)
                } else {
                    if (slot.payload.adaptive) env.evict(context, slot.payload.cacheKey)
                    return null
                }
            }
        }

        val pendingJob = inFlightJob
        if (pendingJob != null && inFlightTarget == target) {
            logInfo("coalescing in-flight preload ep=${target.episodeIndex}")
            val payload = runCatching { pendingJob.await() }.getOrNull()
            // invokeOnCompletion 可能刚写入 ready，顺手清掉防止重复消费
            if (ready?.target == target) ready = null
            if (payload != null && nowMs() < payload.expiresAtMs) {
                val hitReq = payload.request.copy(
                    fromPreload = true,
                    preloadEpisodeIndex = target.episodeIndex,
                    preloadCacheKey = null,
                    preloadHitSummary = "地址预加载(合并)",
                )
                return payload.copy(request = hitReq)
            }
        }
        return null
    }

    /** L3 无缝衔播已由 Media3 播放器原地切入时消费槽位并滚动释放旧集缓存。 */
    fun consumeSeamlessTransition(context: Context?, token: String): ResolvedEpisodePayload? {
        val slot = ready?.takeIf { it.seamlessToken == token } ?: return null
        ready = null
        env.stopPrecache(context)
        val cachedBytes = maxOf(
            slot.cachedBytes,
            env.cachedBytesFor(context, slot.payload.cacheKey),
        )
        val newCacheKey = slot.payload.cacheKey.takeIf { cachedBytes > 0L }
        rotateActivePlayingCache(context, newCacheKey)
        val routeKey = "${slot.target.sourceKey}|${slot.target.flag}"
        consecutiveFailuresByRoute.remove(routeKey)
        val adoptedReq = slot.payload.request.copy(
            fromPreload = true,
            preloadEpisodeIndex = slot.target.episodeIndex,
            preloadCacheKey = newCacheKey,
            preloadHitSummary = buildHitSummary(seamless = true, cachedBytes = cachedBytes),
            adoptedSeamlessToken = token,
        )
        return slot.payload.copy(request = adoptedReq)
    }

    /** 普通切集起播后滚动释放上一集的磁盘预缓存（用完即焚）。 */
    fun onEpisodeActivated(context: Context?, newCacheKey: String?) {
        rotateActivePlayingCache(context, newCacheKey)
    }

    private fun rotateActivePlayingCache(context: Context?, newCacheKey: String?) {
        val previous = activePlayingCacheKey
        activePlayingCacheKey = newCacheKey
        if (previous != null && previous != newCacheKey) {
            env.evict(context, previous)
        }
    }

    /** 预载集起播就绪后清零该线路的连续失败计数。 */
    fun markRouteHealthy(sourceKey: String, flag: String) {
        consecutiveFailuresByRoute.remove("$sourceKey|$flag")
    }

    /** 记录预载/无缝起播失败：清理问题缓存并累进退避计数。 */
    fun recordPreloadFailure(context: Context?, sourceKey: String, flag: String, cacheKey: String?) {
        val routeKey = "$sourceKey|$flag"
        val count = (consecutiveFailuresByRoute[routeKey] ?: 0) + 1
        consecutiveFailuresByRoute[routeKey] = count
        env.evict(context, cacheKey)
        cancelPending(context, evictReady = true)
        logWarn("preload playback failed route=$routeKey count=$count")
    }

    private fun isRouteBackedOff(routeKey: String): Boolean =
        (consecutiveFailuresByRoute[routeKey] ?: 0) >= NextEpisodePreloadPolicy.MAX_CONSECUTIVE_PRELOAD_FAILURES

    /** 取消在途任务并视需要清理未消费的预缓存（换源 / 切集 / 倒序 / 切画质时调用）。 */
    fun cancelPending(context: Context?, evictReady: Boolean) {
        inFlightJob?.cancel()
        inFlightJob = null
        inFlightTarget = null
        val old = ready
        ready = null
        if (old?.seamlessQueued == true) {
            seamlessDriver?.clearSeamlessNext()
        }
        env.stopPrecache(context)
        if (evictReady && old != null) {
            env.evict(context, old.payload.cacheKey)
        }
    }

    /** 换剧或退出详情页时全量清理内存与所有无引用磁盘缓存。 */
    fun resetAll(context: Context?) {
        cancelPending(context, evictReady = true)
        failedTarget = null
        refreshAttempts.clear()
        consecutiveFailuresByRoute.clear()
        val prevActive = activePlayingCacheKey
        activePlayingCacheKey = null
        if (prevActive != null) env.evict(context, prevActive)
        liveStatus = "未触发"
        env.evictAllUnused(context)
    }

    private fun buildHitSummary(seamless: Boolean, cachedBytes: Long): String {
        val mb = cachedBytes / (1024.0 * 1024.0)
        return when {
            seamless && cachedBytes > 0L -> String.format(Locale.US, "无缝衔播 · 预缓 %.1f MB", mb)
            seamless -> "无缝衔播"
            cachedBytes > 0L -> String.format(Locale.US, "预缓存命中 %.1f MB", mb)
            else -> "地址预加载命中"
        }
    }
}
