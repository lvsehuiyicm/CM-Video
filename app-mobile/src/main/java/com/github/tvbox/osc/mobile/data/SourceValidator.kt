package com.github.tvbox.osc.mobile.data

import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.SourceBean
import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** 接口源校验：逐源真测首页/分类/详情/播放地址，四步全通才可用。结果落盘，重新校验才重测。 */
object SourceValidator {
    data class Result(val key: String, val name: String, val ok: Boolean, val step: String, val message: String, val time: Long)

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun storeKey(apiUrl: String) = "cmvideo_source_validate_" + md5(apiUrl)
    fun excludedKey(apiUrl: String) = "cmvideo_excluded_sources_" + md5(apiUrl)

    fun loadResults(apiUrl: String): Map<String, Result> {
        val raw = Hawk.get(storeKey(apiUrl), "") ?: ""
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Result(o.optString("key"), o.optString("name"), o.optBoolean("ok"),
                    o.optString("step"), o.optString("message"), o.optLong("time"))
            }.associateBy { it.key }
        }.getOrDefault(emptyMap())
    }

    private fun saveResults(apiUrl: String, results: Collection<Result>) {
        val arr = JSONArray()
        results.forEach {
            arr.put(JSONObject().put("key", it.key).put("name", it.name).put("ok", it.ok)
                .put("step", it.step).put("message", it.message).put("time", it.time))
        }
        Hawk.put(storeKey(apiUrl), arr.toString())
    }

    suspend fun validate(
        apiUrl: String,
        sources: List<SourceBean>,
        onProgress: (Result) -> Unit,
    ): List<Result> = coroutineScope {
        val sem = Semaphore(4)
        val results = sources.map { src ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val r = withTimeoutOrNull(60_000) { checkOne(src) }
                        ?: Result(src.key, src.name, false, "超时", "60 秒没测完", System.currentTimeMillis())
                    withContext(Dispatchers.Main) { onProgress(r) }
                    r
                }
            }
        }.awaitAll()
        saveResults(apiUrl, results)
        results
    }

    private fun fail(src: SourceBean, step: String, msg: String) =
        Result(src.key, src.name, false, step, msg, System.currentTimeMillis())

    private fun checkOne(src: SourceBean): Result {
        return try {
            if (src.type == 3 || src.api.startsWith("csp_") || src.api.endsWith(".py") || src.api.endsWith(".js")) {
                checkSpider(src)
            } else {
                checkCms(src)
            }
        } catch (e: Exception) {
            fail(src, "异常", e.message?.take(80) ?: e.javaClass.simpleName)
        }
    }

    private fun jsonOf(text: String?): JSONObject? {
        if (text.isNullOrBlank()) return null
        val start = text.indexOf('{'); val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(text.substring(start, end + 1)) }.getOrNull()
    }

    private fun firstListId(obj: JSONObject?): String {
        val list = obj?.optJSONArray("list") ?: return ""
        for (i in 0 until list.length()) {
            val id = list.optJSONObject(i)?.optString("vod_id").orEmpty()
            if (id.isNotBlank()) return id
        }
        return ""
    }

    private fun playEpisode(detail: JSONObject?): Pair<String, String> {
        val list = detail?.optJSONArray("list") ?: return "" to ""
        val vod = list.optJSONObject(0) ?: return "" to ""
        val from = vod.optString("vod_play_from").split("\$\$\$").firstOrNull().orEmpty()
        val urlPart = vod.optString("vod_play_url").split("\$\$\$").firstOrNull().orEmpty()
        val ep = urlPart.split("#").firstOrNull().orEmpty()
        val id = if (ep.contains("$")) ep.substringAfter("$") else ep
        return from to id
    }

    private fun checkSpider(src: SourceBean): Result {
        val sp = ApiConfig.get().getCSP(src) ?: return fail(src, "首页", "源起不来")
        val home = jsonOf(runCatching { sp.homeContent(true) }.getOrNull())
            ?: return fail(src, "首页", "首页没返回数据")
        val classes = home.optJSONArray("class")
        val homeId = firstListId(home)
        if ((classes == null || classes.length() == 0) && homeId.isBlank()) {
            return fail(src, "首页", "首页没分类也没内容")
        }
        var vodId = homeId
        if (classes != null && classes.length() > 0) {
            val tid = classes.optJSONObject(0)?.optString("type_id").orEmpty()
            if (tid.isNotBlank()) {
                val cat = jsonOf(runCatching {
                    sp.categoryContent(tid, "1", true, HashMap())
                }.getOrNull()) ?: return fail(src, "分类", "分类没返回数据")
                val catId = firstListId(cat)
                if (catId.isBlank() && vodId.isBlank()) return fail(src, "分类", "分类里没有内容")
                if (catId.isNotBlank()) vodId = catId
            }
        }
        if (vodId.isBlank()) return fail(src, "详情", "拿不到内容 id")
        val detail = jsonOf(runCatching { sp.detailContent(listOf(vodId)) }.getOrNull())
            ?: return fail(src, "详情", "详情没返回数据")
        val (flag, epId) = playEpisode(detail)
        if (epId.isBlank()) return fail(src, "详情", "详情里没有播放集数")
        val play = jsonOf(runCatching {
            sp.playerContent(flag, epId, ApiConfig.get().vipParseFlags ?: emptyList())
        }.getOrNull()) ?: return fail(src, "播放", "播放没返回地址")
        val url = play.optString("url")
        if (url.isBlank()) return fail(src, "播放", "播放地址为空")
        return Result(src.key, src.name, true, "可用", "四步全通", System.currentTimeMillis())
    }

    private fun httpGet(url: String): String? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000; conn.readTimeout = 20000
        conn.setRequestProperty("User-Agent", "okhttp/3.15")
        conn.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()

    private fun withParams(api: String, params: String): String =
        api + (if (api.contains("?")) "&" else "?") + params

    private fun checkCms(src: SourceBean): Result {
        val api = src.api
        if (!api.startsWith("http")) return fail(src, "首页", "接口地址不对")
        val homeText = httpGet(api) ?: return fail(src, "首页", "连不上")
        val home = jsonOf(homeText)
        var vodId = firstListId(home)
        val classes = home?.optJSONArray("class")
        val tid = classes?.optJSONObject(0)?.optString("type_id").orEmpty()
        if (home == null && !homeText.contains("<class")) return fail(src, "首页", "首页没返回数据")
        if (tid.isNotBlank()) {
            val catText = httpGet(withParams(api, "ac=videolist&t=" + URLEncoder.encode(tid, "UTF-8") + "&pg=1"))
                ?: return fail(src, "分类", "分类连不上")
            val catId = firstListId(jsonOf(catText))
            if (catId.isBlank() && vodId.isBlank()) return fail(src, "分类", "分类里没有内容")
            if (catId.isNotBlank()) vodId = catId
        }
        if (vodId.isBlank()) {
            // XML 型从首页抠 id
            vodId = Regex("<id>([^<]+)</id>").find(homeText)?.groupValues?.get(1).orEmpty()
        }
        if (vodId.isBlank()) return fail(src, "详情", "拿不到内容 id")
        val detailText = httpGet(withParams(api, "ac=detail&ids=" + URLEncoder.encode(vodId, "UTF-8")))
            ?: httpGet(withParams(api, "ac=videolist&ids=" + URLEncoder.encode(vodId, "UTF-8")))
            ?: return fail(src, "详情", "详情连不上")
        val detail = jsonOf(detailText)
        val (_, epId) = playEpisode(detail)
        val playUrl = epId.ifBlank {
            Regex("https?://[^\\s\"<]+\\.(?:m3u8|mp4)[^\\s\"<]*").find(detailText)?.value.orEmpty()
        }
        if (playUrl.isBlank()) return fail(src, "播放", "详情里没有播放地址")
        return Result(src.key, src.name, true, "可用", "四步全通", System.currentTimeMillis())
    }

    /** 一键删不能用的。deleteFiles=false 源列表删除（记排除不删文件）；true 文件删除（真删源文件+删列表）。返回 (删源数, 删文件数, 没删掉文件数)。 */
    fun deleteFailed(apiUrl: String, failedKeys: List<String>, deleteFiles: Boolean): Triple<Int, Int, Int> {
        var files = 0; var left = 0
        val excluded = (Hawk.get(excludedKey(apiUrl), "") ?: "")
            .split("\n").filter { it.isNotBlank() }.toMutableSet()
        for (key in failedKeys) {
            val record = LocalScriptSourceStore.recordByKey(key)
            if (record != null && record.path.isNotBlank()) {
                if (deleteFiles) files++
                LocalScriptSourceStore.deleteRecordByKeyOnly(key, deleteFiles)
                if (deleteFiles && File(record.path).exists()) left++
            } else if (deleteFiles) {
                // 非本地记录：ext/api 若是本地文件也真删
                val bean = ApiConfig.get().getSource(key)
                listOf(bean?.ext.orEmpty(), bean?.api.orEmpty()).forEach { p ->
                    val path = p.removePrefix("file://")
                    val f = File(path)
                    if (path.startsWith("/") && f.isFile) {
                        files++
                        runCatching { f.delete() }
                        if (f.exists()) left++
                    }
                }
            }
            excluded += key
            ApiConfig.get().removeSource(key)
        }
        Hawk.put(excludedKey(apiUrl), excluded.joinToString("\n"))
        // 结果里去掉已删的
        val kept = loadResults(apiUrl).values.filter { it.key !in failedKeys }
        saveResults(apiUrl, kept)
        return Triple(failedKeys.size, files, left)
    }

    fun failedFileCount(failedKeys: List<String>): Int = failedKeys.count { key ->
        val record = LocalScriptSourceStore.recordByKey(key)
        (record != null && record.path.isNotBlank() && File(record.path).exists()) ||
            listOf(ApiConfig.get().getSource(key)?.ext.orEmpty(), ApiConfig.get().getSource(key)?.api.orEmpty())
                .any { val p = it.removePrefix("file://"); p.startsWith("/") && File(p).isFile }
    }
}
