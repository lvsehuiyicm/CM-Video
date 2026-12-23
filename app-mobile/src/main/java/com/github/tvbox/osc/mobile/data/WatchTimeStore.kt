package com.github.tvbox.osc.mobile.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 实际播放的累计时间，独立于续播位置和可删除、合并的历史记录。 */
object WatchTimeStore {
    private const val SAVE_INTERVAL_MS = 15_000L
    private var preferences: SharedPreferences? = null
    private class Counter(val key: String, var saved: Long) {
        val total = MutableStateFlow(saved)
    }
    private val counters = mutableMapOf<String, Counter>()

    @Synchronized
    fun initialize(context: Context) {
        if (preferences == null) preferences = context.applicationContext.getSharedPreferences("watch_time", Context.MODE_PRIVATE)
    }

    private fun counter(apiUrl: String): Counter = counters.getOrPut(apiUrl) {
        val key = "total_watched_ms:$apiUrl"
        Counter(key, checkNotNull(preferences).getLong(key, 0L).coerceAtLeast(0L))
    }

    @Synchronized
    fun totalWatchedMs(apiUrl: String) = counter(apiUrl).total.asStateFlow()

    @Synchronized
    fun addWatchedTime(apiUrl: String, deltaMs: Long) {
        if (deltaMs <= 0L) return
        val counter = counter(apiUrl)
        counter.total.value += deltaMs
        if (counter.total.value - counter.saved >= SAVE_INTERVAL_MS) flush(apiUrl)
    }

    @Synchronized
    fun flush(apiUrl: String) {
        val counter = counters[apiUrl] ?: return
        val total = counter.total.value
        if (counter.saved == total) return
        checkNotNull(preferences).edit().putLong(counter.key, total).apply()
        counter.saved = total
    }
}
