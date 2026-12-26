package com.github.tvbox.osc.mobile.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * playerContent 的请求头：header / headers 可能是对象、对象数组、字符串数组、
 * 扁平键值数组、文本头（每行 Name: value），也可能是序列化好的 JSON 字符串。
 * 逐键合并，后写的同名头覆盖先写的；空值 / null / 带 CRLF 的一律丢弃。
 */
fun playHeaders(json: JSONObject): Map<String, String> {
    val headers = LinkedHashMap<String, String>()
    appendHeaders(headers, json.opt("header"))
    appendHeaders(headers, json.opt("headers"))
    return headers
}

private val headerNamePattern = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")

private fun putHeader(headers: MutableMap<String, String>, rawName: String, rawValue: String?) {
    val name = rawName.trim()
    val value = rawValue?.trim().orEmpty()
    if (name.isEmpty() || value.isEmpty() || value.equals("null", true)) return
    if (!headerNamePattern.matches(name)) return
    if (name.any { it == '\r' || it == '\n' || it.code == 0 } ||
        value.any { it == '\r' || it == '\n' || it.code == 0 }
    ) return
    headers.keys.firstOrNull { it.equals(name, true) }?.let(headers::remove)
    headers[name] = value
}

private fun appendHeaders(headers: MutableMap<String, String>, raw: Any?) {
    when (raw) {
        null, JSONObject.NULL -> Unit
        is JSONObject -> putHeaders(headers, raw)
        is JSONArray -> appendHeaderArray(headers, raw)
        is String -> appendHeaderText(headers, raw)
    }
}

private fun appendHeaderArray(headers: MutableMap<String, String>, array: JSONArray) {
    // 扁平键值数组：["Referer", "https://…", "User-Agent", "…"]
    val strings = (0 until array.length()).map { array.opt(it) as? String }
    if (array.length() >= 2 && array.length() % 2 == 0 && strings.all { it != null } &&
        (0 until array.length() step 2).all { headerNamePattern.matches(strings[it]!!.trim()) } &&
        (0 until array.length() step 2).none { strings[it]!!.contains(':') }
    ) {
        var i = 0
        while (i + 1 < array.length()) {
            putHeader(headers, strings[i]!!, strings[i + 1])
            i += 2
        }
        return
    }
    for (i in 0 until array.length()) appendHeaders(headers, array.opt(i))
}

private fun appendHeaderText(headers: MutableMap<String, String>, raw: String) {
    val text = raw.trim()
    if (text.isEmpty() || text.equals("null", true)) return
    if (text.startsWith("{")) {
        runCatching { JSONObject(text) }.getOrNull()?.let { putHeaders(headers, it); return }
    }
    if (text.startsWith("[")) {
        runCatching { JSONArray(text) }.getOrNull()?.let { appendHeaderArray(headers, it); return }
    }
    // 文本头：每行一条 Name: value（也认 Name=value）；单条无换行同样走这里
    text.lineSequence().forEach { line ->
        val item = line.trim().trimEnd(';').trim()
        if (item.isEmpty()) return@forEach
        val colon = item.indexOf(':')
        if (colon > 0 && headerNamePattern.matches(item.substring(0, colon).trim())) {
            putHeader(headers, item.substring(0, colon), item.substring(colon + 1))
            return@forEach
        }
        val equals = item.indexOf('=')
        if (equals > 0 && headerNamePattern.matches(item.substring(0, equals).trim())) {
            putHeader(headers, item.substring(0, equals), item.substring(equals + 1))
        }
    }
}

private fun putHeaders(headers: MutableMap<String, String>, json: JSONObject) {
    val keys = json.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        when (val value = json.opt(key)) {
            null, JSONObject.NULL -> Unit
            is String -> putHeader(headers, key, value)
            is Number, is Boolean -> putHeader(headers, key, value.toString())
            is JSONArray -> {
                val parts = (0 until value.length())
                    .mapNotNull { (value.opt(it) as? String)?.trim()?.takeIf { part -> part.isNotEmpty() } }
                if (parts.isNotEmpty()) {
                    putHeader(headers, key, parts.joinToString(if (key.equals("Cookie", true)) "; " else ", "))
                }
            }
            // 嵌套对象不是合法头值，丢弃
            else -> Unit
        }
    }
}
