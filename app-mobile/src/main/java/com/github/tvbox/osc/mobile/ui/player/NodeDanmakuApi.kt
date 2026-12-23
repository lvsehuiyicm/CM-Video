package com.github.tvbox.osc.mobile.ui.player

import android.util.Log
import com.github.tvbox.osc.api.DanmakuApi
import com.github.tvbox.osc.mobile.data.EpisodeNumber
import com.github.tvbox.osc.mobile.node.NodeJsSpiderService
import java.net.URI
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/**
 * node 源自己的弹幕匹配：
 * 1. 旧接口 {danmuSearchUrl}/api/episodes → /danmu?id=
 * 2. 当前接口页 {origin}/website/danmu/setting 里配置的源 → /api/v2/search/episodes → /api/v2/comment/{id}?format=xml
 * 匹配不到再回落到壳子 LogVar。
 */
internal object NodeDanmakuApi {

    private const val TAG = "NodeDanmaku"

    data class Match(
        val xml: String,
        val name: String,
        val episode: Int,
        val host: String,
    ) {
        /** 接口自己返回的剧集名/集号，匹配日志用 */
        val label: String
            get() = buildString {
                append("接口源 · ").append(host)
                if (name.isNotBlank()) append(" · ").append(name)
                val hasEpisode = name.contains("第${episode}集") ||
                    name.contains("E$episode", ignoreCase = true)
                if (episode > 0 && !hasEpisode) append(" 第").append(episode).append("集")
            }
    }

    suspend fun match(vodName: String, episodeName: String): Match? {
        val base = NodeJsSpiderService.danmuSearchUrl()?.takeIf { it.isNotBlank() } ?: run {
            Log.i(TAG, "no danmuSearchUrl")
            return null
        }
        val baseUri = runCatching { URI(base) }.getOrNull() ?: return null
        Log.i(TAG, "base=$base vod=$vodName episode=$episodeName")

        val old = runCatching { matchOldEpisodes(baseUri, vodName, episodeName) }
            .onFailure { Log.w(TAG, "old /api/episodes failed: ${it.message}") }
            .getOrNull()
        if (old != null) return old

        val page = runCatching { matchPageSources(baseUri, vodName, episodeName) }
            .onFailure { Log.w(TAG, "page sources failed: ${it.message}") }
            .getOrNull()
        if (page != null) return page
        Log.i(TAG, "no node match")
        return null
    }

    private fun matchOldEpisodes(baseUri: URI, vodName: String, episodeName: String): Match? {
        val target = episodeNumber(episodeName)
        val episodes = episodesUrl(baseUri, vodName)
        Log.i(TAG, "old search=$episodes")
        val body = DanmakuApi.httpGetString(episodes)
        val data = JSONObject(body).optJSONArray("data") ?: return null
        var key = ""
        var fallbackKey = ""
        var selectedName = ""
        var selectedEpisode = target
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val itemKey = item.optString("Key").trim()
            if (itemKey.isEmpty()) continue
            if (fallbackKey.isEmpty()) {
                fallbackKey = itemKey
                selectedName = item.optString("Name").trim()
            }
            val fileNum = item.opt("FileNum")?.toString()?.toIntOrNull()
            if (fileNum != null && fileNum == target) {
                key = itemKey
                selectedName = item.optString("Name").trim()
                selectedEpisode = fileNum
                break
            }
        }
        if (key.isEmpty()) key = fallbackKey
        if (key.isEmpty()) return null
        val danmu = baseUri.resolve("../danmu?id=" + encode(key))
        Log.i(TAG, "old danmu=$danmu name=$selectedName")
        val xml = DanmakuApi.httpGetString(danmu.toString())
        if (!xml.contains("<d")) return null
        return Match(xml = xml, name = selectedName, episode = selectedEpisode, host = hostOf(baseUri))
    }

    private fun matchPageSources(baseUri: URI, vodName: String, episodeName: String): Match? {
        val settingUrl = "${origin(baseUri)}/website/danmu/setting"
        Log.i(TAG, "page setting=$settingUrl")
        val setting = JSONObject(DanmakuApi.httpGetString(settingUrl))
        val urls = setting.optJSONObject("data")?.optJSONArray("urls") ?: return null
        for (i in 0 until urls.length()) {
            val source = urls.optJSONObject(i) ?: continue
            val address = source.optString("address").trim().trimEnd('/')
            if (address.isEmpty()) continue
            val sourceName = source.optString("name").trim()
            Log.i(TAG, "page source=$address name=$sourceName")
            val found = runCatching { matchV2Source(address, sourceName, vodName, episodeName) }
                .onFailure { Log.w(TAG, "v2 $address failed: ${it.message}") }
                .getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun matchV2Source(address: String, sourceName: String, vodName: String, episodeName: String): Match? {
        val searchUrl = "$address/api/v2/search/episodes?anime=" + encode(vodName.trim())
        Log.i(TAG, "v2 search=$searchUrl")
        val body = DanmakuApi.httpGetString(searchUrl)
        val animes = JSONObject(body).optJSONArray("animes") ?: return null
        val target = episodeNumber(episodeName)
        var fallback: Pair<JSONObject, JSONObject>? = null
        for (i in 0 until animes.length()) {
            val anime = animes.optJSONObject(i) ?: continue
            val episodes = anime.optJSONArray("episodes") ?: continue
            if (episodes.length() == 0) continue
            val episode = chooseEpisode(episodes, episodeName, target)
            if (fallback == null) {
                val first = episode ?: episodes.optJSONObject(0) ?: continue
                fallback = anime to first
            }
            val title = anime.optString("animeTitle").trim()
            if (title.isNotEmpty() && (title.contains(vodName) || vodName.contains(title))) {
                val chosen = episode ?: episodes.optJSONObject(0) ?: continue
                return loadV2Comment(address, sourceName, anime, chosen)
            }
        }
        val selected = fallback ?: return null
        return loadV2Comment(address, sourceName, selected.first, selected.second)
    }

    private fun loadV2Comment(address: String, sourceName: String, anime: JSONObject, episode: JSONObject): Match? {
        val id = episode.optString("episodeId").ifEmpty { episode.optString("id") }
        if (id.isEmpty()) return null
        val episodeTitle = episode.optString("episodeTitle")
            .ifEmpty { episode.optString("title") }
            .ifEmpty { episode.optString("name") }
        val number = episode.opt("episodeNumber")?.toString()?.toIntOrNull()?.takeIf { it > 0 }
            ?: episodeNumber(episodeTitle)
        val animeTitle = anime.optString("animeTitle").trim().ifEmpty { sourceName }
        val commentUrl = "$address/api/v2/comment/$id?format=xml"
        Log.i(TAG, "v2 comment=$commentUrl anime=$animeTitle episode=$episodeTitle number=$number")
        val xml = DanmakuApi.httpGetString(commentUrl)
        if (!xml.contains("<d")) return null
        return Match(
            xml = xml,
            name = if (episodeTitle.isBlank()) animeTitle else "$animeTitle $episodeTitle",
            episode = number,
            host = runCatching { URI(address).host }.getOrNull() ?: sourceName,
        )
    }

    private fun chooseEpisode(episodes: JSONArray, episodeName: String, target: Int): JSONObject? {
        for (i in 0 until episodes.length()) {
            val item = episodes.optJSONObject(i) ?: continue
            val title = item.optString("episodeTitle")
                .ifEmpty { item.optString("title") }
                .ifEmpty { item.optString("name") }
            if (episodeName.isNotBlank() && title.contains(episodeName)) return item
            val number = item.opt("episodeNumber")?.toString()?.toIntOrNull()?.takeIf { it > 0 }
                ?: episodeNumber(title)
            if (target > 0 && number == target) return item
        }
        return null
    }

    private fun episodesUrl(base: URI, vodName: String): String {
        val path = base.path.orEmpty().trimEnd('/') + "/api/episodes"
        return URI(
            base.scheme ?: "http", base.userInfo, base.host, base.port,
            path, "anime=" + encode(vodName.trim()), null,
        ).toString()
    }

    private fun origin(uri: URI): String {
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "${uri.scheme ?: "http"}://${uri.host}$port"
    }

    private fun hostOf(uri: URI): String = buildString {
        append(uri.host ?: "node")
        if (uri.port > 0) append(":").append(uri.port)
    }

    private fun encode(text: String): String =
        URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    fun episodeNumber(name: String): Int = EpisodeNumber.parse(name) ?: 0
}
