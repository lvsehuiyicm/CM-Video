package com.github.tvbox.osc.mobile.ui.settings

import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.UUID

/** 用户自己导入的解析；type 与 ParseBean 一致：0 网页嗅探、1 JSON。 */
internal data class UserParser(
    val id: String,
    val name: String,
    val url: String,
    val type: Int,
    val enabled: Boolean = true,
) {
    fun typeLabel(): String = if (type == 1) "JSON" else "网页"
}

/**
 * 解析管理的数据层：自己导入的解析 + 内置/接口解析的停用名单，Hawk 持久化。
 * 竞速池组装在 MobilePlayResolver.RuntimeBackend.configuration() 读这里合并，
 * 停用/删除后不复活（名单和列表都落盘，配置刷新不冲掉）。
 */
internal object UserParsers {
    private const val KEY = "cmvideo_user_parsers"
    private const val KEY_DISABLED = "cmvideo_disabled_parsers"

    /** 自己导入的解析带全部官源 flag，和内置解析同一口径进竞速 */
    const val EXT_FLAGS =
        "{\"flag\":[\"youku\",\"qq\",\"iqiyi\",\"mgtv\",\"bilibili\",\"sohu\"," +
            "\"ixigua\",\"pptv\",\"migu\",\"le\",\"1905\",\"fun\"]," +
            "\"header\":{\"user-agent\":\"Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36\"}}"

    fun load(): List<UserParser> = decode(Hawk.get<String?>(KEY, null))

    fun save(parsers: List<UserParser>) {
        Hawk.put(KEY, encode(parsers))
    }

    /** 内置/接口解析的停用名单，键为 名字|地址 */
    fun disabledKeys(): Set<String> =
        Hawk.get<String?>(KEY_DISABLED, null)?.split("\n")?.filter { it.isNotBlank() }?.toSet().orEmpty()

    fun setDisabled(key: String, disabled: Boolean) {
        val next = disabledKeys().toMutableSet()
        if (disabled) next.add(key) else next.remove(key)
        Hawk.put(KEY_DISABLED, next.joinToString("\n"))
    }

    fun keyOf(name: String, url: String): String = "$name|$url"

    internal fun decode(raw: String?): List<UserParser> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.getJSONObject(index)
                val url = normalizeUrl(item.optString("url")) ?: return@mapNotNull null
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                UserParser(
                    id = id,
                    name = item.optString("name").ifBlank { defaultName(url) },
                    url = url,
                    type = if (item.optInt("type", 0) == 1) 1 else 0,
                    enabled = item.optBoolean("enabled", true),
                )
            }.distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    internal fun encode(parsers: List<UserParser>): String = JSONArray().apply {
        parsers.forEach { parser ->
            put(
                JSONObject()
                    .put("id", parser.id)
                    .put("name", parser.name)
                    .put("url", parser.url)
                    .put("type", parser.type)
                    .put("enabled", parser.enabled),
            )
        }
    }.toString()

    /** 地址校验：http/https、带主机名；没带 = 结尾的补上，方便直接拼官源地址 */
    internal fun normalizeUrl(value: String): String? = runCatching {
        val text = value.trim()
        val uri = URI(text)
        if (uri.scheme?.lowercase() !in listOf("http", "https") || uri.host.isNullOrBlank()) {
            null
        } else if (text.endsWith("=") || text.endsWith("/") || text.contains("?")) {
            text
        } else {
            "$text?url="
        }
    }.getOrNull()

    /** 类型自动识别：地址里带 json 的按 JSON 型，其余网页型 */
    internal fun detectType(url: String): Int =
        if (url.lowercase().contains("json")) 1 else 0

    internal fun defaultName(url: String): String =
        runCatching { URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "我的解析"

    fun create(name: String, url: String, type: Int?): UserParser = UserParser(
        id = UUID.randomUUID().toString(),
        name = name.trim().ifBlank { defaultName(url) },
        url = url,
        type = type ?: detectType(url),
    )
}
