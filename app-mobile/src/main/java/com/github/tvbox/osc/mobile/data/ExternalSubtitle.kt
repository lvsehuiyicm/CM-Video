package com.github.tvbox.osc.mobile.data

import org.json.JSONArray
import org.json.JSONObject

data class ExternalSubtitle(val url: String, val label: String = "")

internal fun parseExternalSubtitles(response: JSONObject): List<ExternalSubtitle> {
    val tracks = linkedMapOf<String, ExternalSubtitle>()
    fun add(value: Any?) {
        if (value is JSONArray) {
            for (i in 0 until value.length()) add(value.opt(i))
            return
        }
        val item = value as? JSONObject
        val url = ((value as? String) ?: (item?.opt("url") as? String))?.trim().orEmpty()
        if (url.isBlank() || url == "null") return
        val label = listOf("name", "label", "title", "lang", "language")
            .firstNotNullOfOrNull { (item?.opt(it) as? String)?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()
        if (tracks[url]?.label.isNullOrBlank()) tracks[url] = ExternalSubtitle(url, label)
    }
    for (key in listOf("subtitle", "subtitles", "subs", "subt")) add(response.opt(key))
    return tracks.values.toList()
}
