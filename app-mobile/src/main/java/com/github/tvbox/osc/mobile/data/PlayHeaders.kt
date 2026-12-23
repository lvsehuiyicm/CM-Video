package com.github.tvbox.osc.mobile.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * playerContent 的请求头：header / headers 可能是对象、对象数组，
 * 也可能是序列化好的 JSON 字符串。
 */
fun playHeaders(json: JSONObject): Map<String, String> {
    val headers = LinkedHashMap<String, String>()
    appendHeaders(headers, json.opt("header"))
    appendHeaders(headers, json.opt("headers"))
    return headers
}

private fun appendHeaders(headers: MutableMap<String, String>, raw: Any?) {
    when (raw) {
        is JSONObject -> putHeaders(headers, raw)
        is JSONArray -> for (i in 0 until raw.length()) raw.optJSONObject(i)?.let { putHeaders(headers, it) }
        is String -> runCatching { JSONObject(raw.trim()) }.getOrNull()?.let { putHeaders(headers, it) }
    }
}

private fun putHeaders(headers: MutableMap<String, String>, json: JSONObject) {
    val keys = json.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        if (key.isNotBlank()) headers[key] = json.optString(key, "")
    }
}
