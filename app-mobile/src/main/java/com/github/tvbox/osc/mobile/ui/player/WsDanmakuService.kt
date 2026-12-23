package com.github.tvbox.osc.mobile.ui.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.TimeUnit

/**
 * WS 实时弹幕服务：
 * 弹幕地址是 ws:// 或 wss://（允许 danmaku: 前缀）时，不走"拉取+解析"，
 * 而是连上 WebSocket 持续收弹幕，每条解码后立即推入弹幕层（addLiveDanmaku）。
 * 同地址已连接不重连；换集/换线路/释放播放器时 close。
 */
class WsDanmakuService(
    private val context: Context,
    private val onDanmaku: (content: String, mode: Int, color: Int, fontSize: Float) -> Unit,
    private val isActive: () -> Boolean = { true },
    private val socketFactory: WebSocket.Factory = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build(),
) {
    /** 一条解码后的实时弹幕，包含四个字段 */
    private data class LiveItem(val content: String, val mode: Int, val color: Int, val fontSize: Float)

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var webSocket: WebSocket? = null
    private var currentUrl: String? = null
    @Volatile private var generation = 0L

    val isConnected: Boolean get() = webSocket != null

    companion object {
        /** 剥掉 danmaku: 前缀 */
        fun normalizeWsDanmakuUrl(url: String?): String? {
            if (url == null) return null
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return null
            return if (trimmed.startsWith("danmaku:")) {
                trimmed.substring("danmaku:".length).trim()
            } else {
                trimmed
            }
        }
    }

    /**
     * 连接：同地址已连接直接复用；
     * 换地址先关旧连接。
     * 默认 heartbeatMessage=null，不发心跳。
     */
    fun connect(
        rawUrl: String,
        heartbeatMessage: String? = null,
        showToast: Boolean = true,
    ) {
        val wsUrl = normalizeWsDanmakuUrl(rawUrl)
        if (wsUrl.isNullOrEmpty()) {
            if (showToast) toast("无效的 WS 弹幕地址")
            return
        }
        if (currentUrl == wsUrl && webSocket != null) return

        close()
        val connectionGeneration = generation
        currentUrl = wsUrl

        val request = Request.Builder().url(wsUrl).build()
        webSocket = socketFactory.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (generation != connectionGeneration || !isActive()) {
                    webSocket.close(1000, null)
                    return
                }
                if (heartbeatMessage != null) {
                    runCatching { webSocket.send(heartbeatMessage) }
                }
                if (showToast) toast("WS弹幕已连接", connectionGeneration)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (generation != connectionGeneration || !isActive()) return
                val items = collectDanmakuItems(text)
                // Batch delivery and validate again after switching sources.
                mainHandler.post {
                    for (item in items) {
                        if (generation != connectionGeneration || !isActive()) break
                        onDanmaku(item.content, item.mode, item.color, item.fontSize)
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                mainHandler.post {
                    if (generation != connectionGeneration || this@WsDanmakuService.webSocket !== webSocket) return@post
                    this@WsDanmakuService.webSocket = null
                    if (showToast) toast("WS弹幕连接异常: ${t.message ?: t.javaClass.simpleName}", connectionGeneration)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                mainHandler.post {
                    if (generation != connectionGeneration || this@WsDanmakuService.webSocket !== webSocket) return@post
                    this@WsDanmakuService.webSocket = null
                    if (showToast) toast("WS弹幕连接已关闭", connectionGeneration)
                }
            }
        })
    }

    fun close() {
        generation++
        runCatching { webSocket?.close(1000, null) }
        webSocket = null
        currentUrl = null
    }

    private fun toast(text: String, connectionGeneration: Long = generation) {
        mainHandler.post {
            if (generation == connectionGeneration && isActive()) DanmakuToast.show(context, text)
        }
    }

    // ---- 递归遍历并解码弹幕消息 ----

    private fun collectDanmakuItems(raw: String): List<LiveItem> {
        val parsed = normalizeMessage(raw) ?: return emptyList()
        val results = ArrayList<LiveItem>()
        collect(parsed, results, depth = 0)
        return results
    }

    private fun normalizeMessage(raw: String): Any? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        // JSONTokener accepts unquoted tokens but stops at whitespace. Plain
        // messages must retain the full comment, including numbers and spaces.
        val first = trimmed[0]
        if (first != '{' && first != '[' && first != '"' && first != '\'') return trimmed
        return try {
            JSONTokener(trimmed).nextValue()
        } catch (_: Throwable) {
            trimmed
        }
    }

    private fun collect(source: Any?, output: MutableList<LiveItem>, depth: Int) {
        if (depth > 16 || output.size >= 512) return
        when (source) {
            null -> return
            is JSONArray -> for (i in 0 until source.length()) {
                if (output.size >= 512) break
                collect(source.opt(i), output, depth + 1)
            }
            is String -> {
                val text = source.trim()
                if (text.isNotEmpty()) output.add(LiveItem(text, 1, 16777215, 25f))
            }
            is JSONObject -> {
                val direct = buildFromMap(source)
                if (direct != null) output.add(direct)
                val childKeys = arrayOf(
                    "data", "list", "items", "danmakus", "danmaku_list",
                    "messages", "message", "payload", "body", "msg", "content",
                )
                val directTextKeys = setOf("message", "body", "msg", "content")
                for (key in childKeys) {
                    if (!source.has(key)) continue
                    val child = source.opt(key)
                    // 当前 map 已用该字符串字段当弹幕正文时不再重复递归同一字段
                    if (direct != null && key in directTextKeys && child is String) continue
                    collect(child, output, depth + 1)
                }
            }
        }
    }

    private fun buildFromMap(map: JSONObject): LiveItem? {
        val content = extractText(map) ?: return null
        if (content.isBlank()) return null
        val mode = readInt(map, arrayOf("mode", "type", "position")) ?: 1
        val color = readColor(map, arrayOf("color", "colour", "textColor")) ?: 16777215
        val fontSize = readDouble(map, arrayOf("fontSize", "fontsize", "size")) ?: 25.0
        val size = fontSize.takeIf { it.isFinite() && it > 0 }?.coerceAtMost(96.0)?.toFloat() ?: 25f
        return LiveItem(content, normalizeMode(mode), color, size)
    }

    private fun extractText(map: JSONObject): String? {
        val textKeys = arrayOf(
            "content", "text", "msg", "message", "danmaku", "body", "textContent", "name",
        )
        for (key in textKeys) {
            val value = map.opt(key)
            if (value is String && value.isNotBlank()) return value.trim()
        }
        return null
    }

    private fun readInt(map: JSONObject, keys: Array<String>): Int? {
        for (key in keys) {
            when (val value = map.opt(key)) {
                is Int -> return value
                is Number -> return value.toInt()
                is String -> value.toIntOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun readDouble(map: JSONObject, keys: Array<String>): Double? {
        for (key in keys) {
            when (val value = map.opt(key)) {
                is Double -> return value
                is Number -> return value.toDouble()
                is String -> value.toDoubleOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun readColor(map: JSONObject, keys: Array<String>): Int? {
        for (key in keys) {
            when (val value = map.opt(key)) {
                is Int -> return value
                is Number -> return value.toInt()
                is String -> {
                    val trimmed = value.trim()
                    if (trimmed.isEmpty()) continue
                    if (trimmed.startsWith("#")) {
                        runCatching { return trimmed.substring(1).toInt(16) }
                    }
                    if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
                        runCatching { return trimmed.substring(2).toInt(16) }
                    }
                    trimmed.toIntOrNull()?.let { return it }
                }
            }
        }
        return null
    }

    /** 模式归一化：保留固定、反向和特殊模式，其余归普通滚动 */
    private fun normalizeMode(mode: Int): Int =
        if (mode == 4 || mode == 5 || mode == 6 || mode == 7) mode else 1
}
