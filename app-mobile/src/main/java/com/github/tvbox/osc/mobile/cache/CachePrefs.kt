package com.github.tvbox.osc.mobile.cache

import android.content.Context
import com.orhanobut.hawk.Hawk
import org.json.JSONObject
import java.io.File

/** 壳子自己的持久缓存都放这里：免备份目录，系统清理空间时不会动，卸载时一起删 */
object KpCacheDirs {
    fun root(context: Context): File = File(context.noBackupFilesDir, "kp_cache")
    fun home(context: Context): File = File(root(context), "home")
}

/** 缓存策略。频繁读的值在内存里留一份，Hawk 每次读都要反序列化。 */
object CachePrefs {
    /** 图片缓存上限；MobileApp 属于本体、不能引用这里，用同一个字面量读，改名要两边一起改 */
    const val KEY_IMAGE_MB = "kp_cache_image_mb"
    private const val KEY_HOME_INSTANT = "kp_cache_home_instant"
    private const val KEY_AUTO_MAINTAIN = "kp_cache_auto_maintain"
    private const val KEY_LAST_MAINTAIN = "kp_cache_last_maintain"
    private const val KEY_LAST_CLEAN = "kp_cache_last_clean"
    private const val KEY_LAST_CLEAN_BYTES = "kp_cache_last_clean_bytes"

    val imageMbOptions = listOf(256, 512, 1024, 2048)

    @Volatile private var homeInstantCache: Boolean? = null

    var homeInstant: Boolean
        get() = homeInstantCache ?: read(KEY_HOME_INSTANT, true).also { homeInstantCache = it }
        set(value) { homeInstantCache = value; Hawk.put(KEY_HOME_INSTANT, value) }

    var imageCacheMb: Int
        get() = read(KEY_IMAGE_MB, 512).coerceIn(64, 4096)
        set(value) { Hawk.put(KEY_IMAGE_MB, value.coerceIn(64, 4096)) }

    var autoMaintain: Boolean
        get() = read(KEY_AUTO_MAINTAIN, true)
        set(value) { Hawk.put(KEY_AUTO_MAINTAIN, value) }

    var lastMaintainAt: Long
        get() = read(KEY_LAST_MAINTAIN, 0L)
        set(value) { Hawk.put(KEY_LAST_MAINTAIN, value) }

    var lastCleanAt: Long
        get() = read(KEY_LAST_CLEAN, 0L)
        set(value) { Hawk.put(KEY_LAST_CLEAN, value) }

    var lastCleanBytes: Long
        get() = read(KEY_LAST_CLEAN_BYTES, 0L)
        set(value) { Hawk.put(KEY_LAST_CLEAN_BYTES, value) }

    private fun <T> read(key: String, fallback: T): T = runCatching { Hawk.get(key, fallback) }.getOrNull() ?: fallback
}

/**
 * 缓存效果统计：冷启动首页出现的时间。
 */
object CacheStats {
    private const val KEY = "kp_cache_stats_v1"

    class Totals(
        /** 最近一次冷启动：上次的首页出现用了多久，-1 表示那次没有快照可用 */
        val homeInstantMs: Long,
        /** 同一次冷启动：最新内容到齐用了多久 */
        val homeLiveMs: Long,
        val homeStartupAt: Long,
    )

    private val lock = Any()
    @Volatile private var base: Totals? = null

    fun recordHomeStartup(instantMs: Long, liveMs: Long) = synchronized(lock) {
        base = Totals(instantMs, liveMs, System.currentTimeMillis())
        persistLocked()
    }

    fun snapshot(): Totals = synchronized(lock) { base() }

    fun reset() = synchronized(lock) {
        base = Totals(-1, -1, 0)
        runCatching { Hawk.delete(KEY) }
    }

    private fun persistLocked() {
        val b = base()
        runCatching {
            Hawk.put(KEY, JSONObject()
                .put("instant", b.homeInstantMs).put("live", b.homeLiveMs).put("at", b.homeStartupAt)
                .toString())
        }
    }

    private fun base(): Totals = base ?: runCatching {
        val o = JSONObject(Hawk.get<String>(KEY) ?: "{}")
        Totals(
            o.optLong("instant", -1), o.optLong("live", -1), o.optLong("at"),
        )
    }.getOrElse { Totals(-1, -1, 0) }.also { base = it }
}
