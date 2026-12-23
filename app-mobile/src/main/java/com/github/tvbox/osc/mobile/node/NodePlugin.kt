package com.github.tvbox.osc.mobile.node

import android.content.Context
import com.google.gson.JsonObject
import kotlinx.coroutines.flow.StateFlow

/** Stable boundary; implementation is supplied by the separately installed Node plugin. */
interface NodePlugin {
    val state: StateFlow<NodeServiceState>
    val serverBaseUrl: String
    var onToast: ((String) -> Unit)?
    var onOpenWebview: ((String) -> Unit)?
    var onDanmuPush: ((String) -> Unit)?
    fun isReady(): Boolean
    fun dispatchPendingDanmuPushIfAny()
    fun acknowledgeDanmuPush(url: String)
    fun danmuSearchUrl(): String?
    suspend fun warmup(context: Context)
    suspend fun init(context: Context, url: String, forceRefresh: Boolean = false)
    suspend fun ensureReady(context: Context): Int
    suspend fun restart(context: Context): Int
    suspend fun stop()
    suspend fun stopWorker()
    suspend fun deactivateActive()
    suspend fun fetchAndMergeSites(context: Context, forceRefresh: Boolean = false): Int
    suspend fun refreshConfig(context: Context): Int
    suspend fun applyCachedSites(context: Context): Int
    suspend fun callSpider(key: String, type: Int, method: String, args: Map<String, Any?> = emptyMap(), api: String? = null, expectedUrl: String? = null): JsonObject
    suspend fun clearCache(context: Context, url: String, resetProfile: Boolean = false)
    suspend fun logs(context: Context, url: String): List<String>
}
