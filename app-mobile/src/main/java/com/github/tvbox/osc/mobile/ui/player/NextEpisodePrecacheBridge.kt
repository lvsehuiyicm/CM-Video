package com.github.tvbox.osc.mobile.ui.player

import android.content.Context
import android.net.ConnectivityManager
import android.os.StatFs
import com.github.tvbox.osc.mobile.bootstrap.CapabilityBootstrap
import com.github.tvbox.osc.mobile.data.NextEpisodePreloadPolicy
import java.io.File
import xyz.doikki.videoplayer.exo.NextEpisodeMediaCache

/**
 * 宿主侧与 Media3 预缓存池的安全桥接层：
 * 所有对 [NextEpisodeMediaCache] 的类引用都严格收敛在 `hasCapability("media3")` 守卫之后，
 * 确保未安装 Media3 插件或切到 IJK 内核时零类加载、零崩溃。
 */
object NextEpisodePrecacheBridge {

    const val DIRECTORY = "kp_next_preload"
    const val HEADER_CACHE_KEY = "X-CMVideo-Preload-Key"

    fun isMedia3Available(): Boolean = CapabilityBootstrap.hasCapability("media3")

    fun isEngineEligible(engine: Int): Boolean = engine != 1 && isMedia3Available()

    /** 检查当前网络策略（默认仅 Wi-Fi）与剩余可用存储空间是否允许启动 L2 预缓存。 */
    fun canStartPrecacheNow(context: Context, engine: Int): Boolean {
        if (!isEngineEligible(engine)) return false
        if (PlaybackPrefs.nextEpisodePrecacheWifiOnly) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null && cm.isActiveNetworkMetered) return false
        }
        val freeBytes = runCatching { StatFs(context.cacheDir.absolutePath).availableBytes }.getOrDefault(0L)
        return freeBytes >= NextEpisodePreloadPolicy.MIN_FREE_STORAGE_BYTES
    }

    fun startPrecache(
        context: Context,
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
        if (!isMedia3Available()) {
            onFailed(episodeKey, "media3_unavailable")
            return
        }
        NextEpisodeMediaCache.get(context).startPrecache(
            episodeKey,
            url,
            headers,
            startPositionMs,
            durationMs,
            maxBytes,
            object : NextEpisodeMediaCache.PrecacheCallback {
                override fun onProgress(key: String, bytesCached: Long) = onProgress(key, bytesCached)
                override fun onCompleted(key: String, bytesCached: Long) = onCompleted(key, bytesCached)
                override fun onFailed(key: String, reason: String) = onFailed(key, reason)
            },
        )
    }

    fun stopPrecache(context: Context) {
        if (!isMedia3Available()) return
        runCatching { NextEpisodeMediaCache.get(context).stopPrecache() }
    }

    fun evict(context: Context, episodeKey: String?) {
        if (episodeKey.isNullOrBlank() || !isMedia3Available()) return
        runCatching { NextEpisodeMediaCache.get(context).evict(episodeKey) }
    }

    fun evictAllUnused(context: Context) {
        if (!isMedia3Available()) return
        runCatching { NextEpisodeMediaCache.get(context).evictAllUnused() }
    }

    fun cachedBytesFor(context: Context, episodeKey: String?): Long {
        if (episodeKey.isNullOrBlank() || !isMedia3Available()) return 0L
        return runCatching { NextEpisodeMediaCache.get(context).cachedBytesFor(episodeKey) }.getOrDefault(0L)
    }

    fun hasCachedData(context: Context, episodeKey: String?): Boolean {
        if (episodeKey.isNullOrBlank() || !isMedia3Available()) return false
        return runCatching { NextEpisodeMediaCache.get(context).hasCachedData(episodeKey) }.getOrDefault(false)
    }

    fun usage(context: Context): Pair<Long, Int> {
        if (isMedia3Available()) {
            val u = runCatching { NextEpisodeMediaCache.usage(context) }.getOrNull()
            if (u != null) return u.bytes to u.items
        }
        val dir = File(context.cacheDir, DIRECTORY)
        if (!dir.exists()) return 0L to 0
        var bytes = 0L
        var files = 0
        runCatching {
            dir.walkTopDown().filter { it.isFile }.forEach {
                bytes += it.length()
                if (it.name.endsWith(".v3.exo")) files++
            }
        }
        return bytes to files
    }

    fun clear(context: Context): Long {
        if (isMedia3Available()) {
            return runCatching { NextEpisodeMediaCache.clear(context) }.getOrDefault(0L)
        }
        val dir = File(context.cacheDir, DIRECTORY)
        if (!dir.exists()) return 0L
        val before = usage(context).first
        runCatching { dir.deleteRecursively() }
        return (before - usage(context).first).coerceAtLeast(0L)
    }
}
