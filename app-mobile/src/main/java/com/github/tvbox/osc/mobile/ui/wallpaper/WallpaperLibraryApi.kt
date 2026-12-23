package com.github.tvbox.osc.mobile.ui.wallpaper

import android.net.Uri
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 壁纸库 API 客户端：
 * 内置完整签名与请求算法，逆向自 wallpaper.soutushenqi.com。
 */
object WallpaperLibraryApi {
    const val BASE_URL = "https://wallpaper.soutushenqi.com"
    private const val SIGN_KEY = "d9fd3ec394"
    private const val PRODUCT_ID = "203"
    private const val VERSION_CODE = "193"

    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    /** 设备 ID（32 位 hex，持久化） */
    private val deviceId: String by lazy {
        val key = "wallpaper_library_device_id"
        (Hawk.get<String>(key, "") ?: "").ifEmpty {
            val chars = "0123456789abcdef"
            val id = buildString { repeat(32) { append(chars[(Math.random() * 16).toInt()]) } }
            Hawk.put(key, id)
            id
        }
    }

    /** 特殊时间戳：秒 ^ 334 取模拼回毫秒（逆向 C18906.m67231） */
    private fun generateTimestamp(): String {
        val seconds = System.currentTimeMillis() / 1000
        val millis = (seconds xor 334) % 1000
        return "${seconds * 1000 + millis}"
    }

    /** 签名：参数按 key 排序拼接后追加 &key=密钥，MD5 大写（逆向 C19591.m69005） */
    private fun generateSign(params: Map<String, String>): String {
        val map = params.entries
            .filter { it.key != "sign" && it.value.trim().isNotEmpty() }
            .associate { it.key to it.value.trim() }
        val signString = map.keys.sorted().joinToString("&") { "$it=${map[it]}" } + "&key=$SIGN_KEY"
        return md5Hex(signString).uppercase()
    }

    private fun md5Hex(input: String): String =
        MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun commonParams(): MutableMap<String, String> = mutableMapOf(
        "platform" to "0",
        "version_code" to VERSION_CODE,
        "product_id" to PRODUCT_ID,
        "device_id" to deviceId,
        "is_encrypt" to "false",
    )

    data class WallpaperApiResult(
        val success: Boolean,
        val code: Int,
        val error: String?,
        val data: JsonElement?,
    )

    private fun parseBody(body: String): WallpaperApiResult {
        val decoded = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
            ?: return WallpaperApiResult(false, -1, "JSON 解析失败", null)
        val code = decoded.get("code")?.takeIf { it.isJsonPrimitive }?.asInt
        if (code != null && code != 200) {
            val msg = decoded.get("error_msg")?.takeIf { it.isJsonPrimitive }?.asString
                ?: decoded.get("message")?.takeIf { it.isJsonPrimitive }?.asString
                ?: "业务错误"
            return WallpaperApiResult(false, code, msg, null)
        }
        return WallpaperApiResult(true, 200, null, decoded.get("data"))
    }

    private suspend fun post(endpoint: String, params: Map<String, String>): WallpaperApiResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val time = generateTimestamp()
                val all = commonParams().apply {
                    putAll(params)
                    put("time", time)
                    put("sign", generateSign(this))
                }
                val form = FormBody.Builder().apply {
                    all.forEach { (k, v) -> add(k, v) }
                }.build()
                val request = okhttp3.Request.Builder()
                    .url("$BASE_URL$endpoint")
                    .post(form)
                    .header("token", "")
                    .header("timestamp", time)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept-Encoding", "gzip")
                    .header("User-Agent", "okhttp/3.12.6")
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use WallpaperApiResult(false, response.code(), "HTTP ${response.code()}", null)
                    }
                    parseBody(response.body()?.string().orEmpty())
                }
            }.getOrElse { WallpaperApiResult(false, -1, it.message ?: it.toString(), null) }
        }

    private suspend fun get(endpoint: String, params: Map<String, String>, customBaseUrl: String?): WallpaperApiResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val time = generateTimestamp()
                val all = commonParams().apply {
                    putAll(params)
                    put("time", time)
                    put("sign", generateSign(this))
                }
                val base = customBaseUrl ?: BASE_URL
                val path = if (endpoint.startsWith("/")) endpoint else "/$endpoint"
                val url = Uri.parse("$base$path").buildUpon().apply {
                    all.forEach { (k, v) -> appendQueryParameter(k, v) }
                }.toString()
                val request = okhttp3.Request.Builder()
                    .url(url)
                    .header("token", "")
                    .header("timestamp", time)
                    .header("Accept-Encoding", "gzip")
                    .header("User-Agent", "okhttp/3.12.6")
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use WallpaperApiResult(false, response.code(), "HTTP ${response.code()}", null)
                    }
                    parseBody(response.body()?.string().orEmpty())
                }
            }.getOrElse { WallpaperApiResult(false, -1, it.message ?: it.toString(), null) }
        }

    // ──────── 业务接口 ────────

    /** 首页分类配置 */
    suspend fun getCategories() = post("/v1/config/queryConfig", mapOf("config_key" to "yqbz_android_home_category_v6"))

    /** 首页 Feed */
    suspend fun getHomeFeed(page: Int = 0, pageSize: Int = 30) = post(
        "/v2/home/feed",
        mapOf(
            "page" to "$page", "page_size" to "$pageSize",
            "size_type" to "0", "sort_type" to "4",
            "largeScale" to "false", "is_large_scale" to "0",
        ),
    )

    /** PC 横屏壁纸 */
    suspend fun getPcScreen(page: Int = 0, pageSize: Int = 30, sizeType: String = "0") = post(
        "/v1/search/pcScreen",
        mapOf(
            "page" to "$page", "page_size" to "$pageSize",
            "size_type" to sizeType, "sort_type" to "4",
            "largeScale" to "true", "is_large_scale" to "-1",
        ),
    )

    /** 按标签获取 */
    suspend fun getByTag(tag: String, page: Int = 0, pageSize: Int = 30) = post(
        "/api/wallpaper/client/byTag",
        mapOf(
            "tag" to tag, "page" to "$page", "page_size" to "$pageSize",
            "sort_type" to "4", "is_large_scale" to "-1", "largeScale" to "true",
            "size_type_list" to "[21,23,24,27,30,32]", "scene_type_list" to "[0]",
        ),
    )

    /** 聊天背景/平板类通用列表 */
    suspend fun getCommonList(tableType: String, page: Int = 0, pageSize: Int = 30) = post(
        "/v2/search/commonList",
        mapOf(
            "table_type" to tableType, "page" to "$page", "page_size" to "$pageSize",
            "sort_type" to "4", "largeScale" to "true", "is_large_scale" to "-1",
            "search_word" to "",
        ),
    )

    /** 关键词搜索 */
    suspend fun search(keyword: String, page: Int = 0, pageSize: Int = 30) = post(
        "/api/wallpaper/common/search",
        mapOf(
            "searchWord" to keyword, "page" to "$page", "page_size" to "$pageSize",
            "sizeTypeList" to "[21,23,24]",
        ),
    )

    /** 壁纸库分类配置 */
    data class LibraryCategory(
        val name: String,
        val dataSource: String,
        val requestParams: Map<String, String> = emptyMap(),
        val requestMethod: String = "POST",
        val domainUrl: String? = null,
    )

    /** 内置默认分类（API 失败或未返回时使用，与 default_home_tab_info.json 对齐） */
    val defaultCategories = listOf(
        LibraryCategory("精选", "/v2/home/feed", mapOf("size_type" to "0", "sort_type" to "4")),
        LibraryCategory("高清壁纸", "/v2/home/feed", mapOf("size_type" to "21", "sort_type" to "4")),
        LibraryCategory("全面屏", "/v2/home/feed", mapOf("size_type" to "1", "sort_type" to "4")),
        LibraryCategory("2K壁纸", "/v2/home/feed", mapOf("size_type" to "2", "sort_type" to "4")),
        LibraryCategory("4K壁纸", "/v2/home/feed", mapOf("size_type" to "5", "sort_type" to "4")),
        LibraryCategory("5K壁纸", "/v2/home/feed", mapOf("size_type" to "6", "sort_type" to "4")),
        LibraryCategory("8K壁纸", "/v2/home/feed", mapOf("size_type" to "7", "sort_type" to "4")),
        LibraryCategory(
            "AI绘画", "/api/wallpaper/client/byTag",
            mapOf(
                "tag" to "AI绘画", "sort_type" to "4", "is_large_scale" to "-1",
                "largeScale" to "true", "size_type_list" to "[21,23,24,27,30,32]",
                "scene_type_list" to "[0]",
            ),
        ),
        LibraryCategory(
            "电脑壁纸", "/v1/search/pcScreen",
            mapOf("size_type" to "0", "sort_type" to "4", "largeScale" to "true", "is_large_scale" to "-1"),
        ),
        LibraryCategory("1K横屏", "/v2/home/feed", mapOf("size_type" to "3", "sort_type" to "4")),
        LibraryCategory(
            "2K横屏", "/v1/search/pcScreen",
            mapOf("size_type" to "22", "sort_type" to "4", "largeScale" to "true", "is_large_scale" to "-1"),
        ),
        LibraryCategory(
            "4K横屏", "/v1/search/pcScreen",
            mapOf("size_type" to "26", "sort_type" to "4", "largeScale" to "true", "is_large_scale" to "-1"),
        ),
        LibraryCategory(
            "5K横屏", "/v1/search/pcScreen",
            mapOf("size_type" to "29", "sort_type" to "4", "largeScale" to "true", "is_large_scale" to "-1"),
        ),
        LibraryCategory(
            "8K横屏", "/v1/search/pcScreen",
            mapOf("size_type" to "31", "sort_type" to "4", "largeScale" to "true", "is_large_scale" to "-1"),
        ),
        LibraryCategory(
            "平板壁纸", "/v2/search/commonList",
            mapOf("table_type" to "8", "sort_type" to "4", "largeScale" to "true", "is_large_scale" to "-1", "search_word" to ""),
        ),
        LibraryCategory(
            "聊天背景", "/v2/search/commonList",
            mapOf("table_type" to "4", "sort_type" to "4", "largeScale" to "true", "is_large_scale" to "-1", "search_word" to ""),
        ),
    )

    /** 按分类请求壁纸列表，自动根据 requestMethod 选择 POST/GET */
    suspend fun getFeedByCategory(
        category: LibraryCategory,
        page: Int,
        pageSize: Int,
    ): WallpaperApiResult {
        val params = category.requestParams.toMutableMap()
        params["page"] = "$page"
        params["page_size"] = "$pageSize"
        if (!params.containsKey("largeScale")) params["largeScale"] = "false"
        if (!params.containsKey("is_large_scale")) params["is_large_scale"] = "0"
        val path = if (category.dataSource.startsWith("/")) category.dataSource else "/${category.dataSource}"
        return if (category.requestMethod.uppercase() == "GET") {
            get(path, params, category.domainUrl)
        } else {
            post(path, params)
        }
    }

    /** 远程分类配置解析：data 可能是 List 或 JSON 字符串 */
    fun parseCategories(data: JsonElement?): List<LibraryCategory> {
        var raw: JsonElement = data ?: return emptyList()
        if (raw.isJsonPrimitive) {
            raw = runCatching { JsonParser.parseString(raw.asString) }.getOrNull() ?: return emptyList()
        }
        if (!raw.isJsonArray) return emptyList()
        val parsed = mutableListOf<LibraryCategory>()
        raw.asJsonArray.forEach { entry ->
            if (!entry.isJsonObject) return@forEach
            val obj = entry.asJsonObject
            val name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString ?: return@forEach
            val dataSource = obj.get("dataSource")?.takeIf { it.isJsonPrimitive }?.asString ?: return@forEach
            if (name.isEmpty() || dataSource.isEmpty()) return@forEach
            val params = mutableMapOf<String, String>()
            val rp = obj.get("requestParams")
            when {
                rp?.isJsonObject == true -> rp.asJsonObject.entrySet().forEach { (k, v) ->
                    params[k] = if (v.isJsonPrimitive) v.asString else v.toString()
                }
                rp?.isJsonPrimitive == true && rp.asString.trim().isNotEmpty() -> runCatching {
                    JsonParser.parseString(rp.asString).takeIf { it.isJsonObject }?.asJsonObject
                }.getOrNull()?.entrySet()?.forEach { (k, v) ->
                    params[k] = if (v.isJsonPrimitive) v.asString else v.toString()
                }
            }
            val method = obj.get("requestMethod")?.takeIf { it.isJsonPrimitive }?.asString
                ?.uppercase() ?: "POST"
            val domain = obj.get("domainUrl")?.takeIf { it.isJsonPrimitive }?.asString
                ?.takeIf { it.isNotEmpty() }
            parsed.add(LibraryCategory(name, dataSource, params, method, domain))
        }
        return parsed
    }

    // ──────── 图片 URL 处理 ────────

    private val deadHosts = listOf("huaban.com", "huabanimg.com", "aicdn.com")

    /** 规范化图片 URL：补协议、HTTP 升级 HTTPS、过滤不可用域名；空串表示跳过 */
    private fun normalizeUrl(raw: String): String {
        var url = raw.trim()
        when {
            url.startsWith("//") -> url = "https:$url"
            url.startsWith("http://") -> url = "https://${url.substring(7)}"
        }
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: ""
        if (deadHosts.any { host.contains(it) }) return ""
        return url
    }

    private fun fieldOf(item: JsonElement, keys: List<String>): String? {
        if (!item.isJsonObject) return null
        val obj = item.asJsonObject
        for (key in keys) {
            val v = obj.get(key)
            if (v != null && v.isJsonPrimitive && v.asString.trim().isNotEmpty()) {
                return normalizeUrl(v.asString)
            }
        }
        return null
    }

    /** 从列表项中提取图片 URL，大图优先 */
    fun extractImageUrl(item: JsonElement?): String? = item?.let {
        fieldOf(it, listOf("largeUrl", "largeImage", "url", "imageUrl", "imgUrl", "bigImgUrl", "thumbUrl", "smallImage"))
    }

    /** 展示候选 URL：按优先级去重，失败可依次尝试 */
    fun getDisplayUrlCandidates(item: JsonElement?): List<String> {
        if (item == null || !item.isJsonObject) return emptyList()
        val order = listOf(
            "thumbUrl", "smallImage", "largeUrl", "largeImage",
            "url", "imageUrl", "imgUrl", "bigImgUrl",
        )
        val seen = mutableSetOf<String>()
        val list = mutableListOf<String>()
        for (key in order) {
            val v = item.asJsonObject.get(key)
            if (v != null && v.isJsonPrimitive && v.asString.trim().isNotEmpty()) {
                val url = normalizeUrl(v.asString)
                if (url.isNotEmpty() && seen.add(url)) list.add(url)
            }
        }
        return list
    }

    /** 列表项标题（title/name） */
    fun itemTitle(item: JsonElement?): String {
        if (item == null || !item.isJsonObject) return ""
        val obj = item.asJsonObject
        return (obj.get("title") ?: obj.get("name"))?.takeIf { it.isJsonPrimitive }?.asString ?: ""
    }

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/96.0.4664.104 Mobile Safari/537.36"

    /** 根据图片 URL 域名返回请求头，解决防盗链 403 */
    fun getImageHeaders(url: String): Map<String, String> {
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: ""
        return when {
            host.contains("duitang") -> mapOf(
                "User-Agent" to BROWSER_UA,
                "Accept" to "image/webp,image/apng,image/*,*/*;q=0.8",
            )
            host.contains("huaban") || host.contains("huabanimg") || host.contains("aicdn.com") -> mapOf(
                "User-Agent" to BROWSER_UA,
                "Referer" to "https://huaban.com/",
                "Accept" to "image/webp,image/apng,image/*,*/*;q=0.8",
            )
            else -> mapOf(
                "User-Agent" to BROWSER_UA,
                "Referer" to "https://wallpaper.soutushenqi.com/",
                "Accept" to "image/webp,image/apng,image/*,*/*;q=0.8",
            )
        }
    }

    private val ownCdnHosts = listOf(
        "image-assets.soutushenqi.com",
        "assets-hs-cdn.soutushenqi.com",
        "ai-assets.soutushenqi.com",
    )

    private val imgExtInPath = Regex("\\.(jpeg|jpg|png|gif)(?:\\?|$)", RegexOption.IGNORE_CASE)

    /** 原图 URL 转缩略图 URL，支持堆糖 thumb.300_0 和自有 CDN TOS 缩放 */
    fun transformToThumbUrl(url: String): String {
        if (url.isEmpty()) return url
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        val host = uri.host ?: ""
        if (host.contains("duitang") && !url.contains("thumb") && imgExtInPath.containsMatchIn(url)) {
            val path = uri.path ?: ""
            val dotPos = path.lastIndexOf('.')
            if (dotPos > 0) {
                val ext = path.substring(dotPos + 1)
                val newPath = "${path.substring(0, dotPos)}.thumb.300_0.$ext"
                return uri.buildUpon().path(newPath).toString()
            }
        }
        if (host in ownCdnHosts && !url.contains("x-tos-process")) {
            val separator = if (url.contains('?')) "&" else "?"
            return "$url${separator}x-tos-process=image/resize,w_480"
        }
        return url
    }
}
