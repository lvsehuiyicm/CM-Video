package com.github.tvbox.osc.mobile.data

import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.mobile.cache.CmVideoCacheDirs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * 首页快照：每个接口 + 站源存一份上次的分类、推荐和各分类第一页。
 *
 * 冷启动或换站源时先把它铺出来，后台再拉最新的整体替换（先旧后新）。
 * 只存渲染首页要用的字段；手写 JSON，不依赖 Gson 反射，混淆后照样读得回来。
 */
internal object HomeSnapshotStore {

    class Feed(val pageCount: Int, val limit: Int, val videos: List<Movie.Video>)

    class Snapshot(
        val apiUrl: String,
        val sourceKey: String,
        val sourceName: String,
        /** 接口配置里给站源声明的 style 原文 */
        val sourceStyle: String,
        val apiLogo: String,
        val savedAt: Long,
        val sorts: List<MovieSort.SortData>,
        val recommend: List<Movie.Video>,
        val feeds: Map<String, Feed>,
    )

    private const val VERSION = 1
    private const val MAX_VIDEOS = 60
    private const val MAX_FEEDS = 16
    private const val MAX_FILES = 24
    private const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

    fun dir(): File = CmVideoCacheDirs.home(App.getInstance())

    /** 冷启动预读：界面挂载时就在后台读好，首页第一帧直接用上，不再先出骨架屏 */
    private class Prefetch(val apiUrl: String, val result: java.util.concurrent.FutureTask<Snapshot?>)
    @Volatile private var prefetch: Prefetch? = null

    fun prefetchLatest(apiUrl: String) {
        if (apiUrl.isBlank() || prefetch?.apiUrl == apiUrl) return
        val task = java.util.concurrent.FutureTask { runCatching { latest(apiUrl) }.getOrNull() }
        prefetch = Prefetch(apiUrl, task)
        Thread(task, "home-snapshot-prefetch").apply { priority = Thread.MAX_PRIORITY }.start()
    }

    /** 预读已经完成时立刻返回结果（不阻塞）；没完成返回 null，[await] 才会等 */
    fun prefetchedNow(apiUrl: String): Snapshot? {
        val p = prefetch?.takeIf { it.apiUrl == apiUrl } ?: return null
        return if (p.result.isDone) runCatching { p.result.get() }.getOrNull() else null
    }

    /** 取预读结果（必要时等它读完）；没有预读就现读。只用一次，用完清掉 */
    fun takePrefetched(apiUrl: String): Snapshot? {
        val p = prefetch?.takeIf { it.apiUrl == apiUrl }
        prefetch = null
        return if (p != null) runCatching { p.result.get() }.getOrNull() else latest(apiUrl)
    }

    fun read(apiUrl: String, sourceKey: String): Snapshot? =
        readFile(File(dir(), nameOf(apiUrl, sourceKey)), apiUrl, sourceKey)

    /** 这个接口最近一次用过的站源（冷启动时还不知道首页站源是哪个） */
    fun latest(apiUrl: String): Snapshot? {
        val prefix = md5(apiUrl) + "_"
        val newest = dir().listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.name.endsWith(".json") }
            ?.maxByOrNull { it.lastModified() } ?: return null
        return readFile(newest, apiUrl, null)
    }

    fun write(snapshot: Snapshot) {
        val dir = dir()
        if (!dir.isDirectory && !dir.mkdirs()) return
        val target = File(dir, nameOf(snapshot.apiUrl, snapshot.sourceKey))
        val temp = File(dir, target.name + ".tmp")
        runCatching {
            temp.writeText(encode(snapshot).toString())
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
        }.onFailure { temp.delete() }
        trim()
    }

    fun clear() {
        dir().listFiles()?.forEach { it.delete() }
    }

    /** 太旧的、超出份数的删掉；返回释放的字节数 */
    fun trim(maxAgeMs: Long = MAX_AGE_MS): Long {
        val files = dir().listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: return 0L
        val now = System.currentTimeMillis()
        var freed = 0L
        files.forEachIndexed { index, file ->
            if (index >= MAX_FILES || now - file.lastModified() > maxAgeMs || file.name.endsWith(".tmp")) {
                val size = file.length()
                if (file.delete()) freed += size
            }
        }
        return freed
    }

    /** 总字节、份数、超过 [staleMs] 没更新的字节 */
    fun usage(staleMs: Long): Triple<Long, Int, Long> {
        val files = dir().listFiles()?.filter { it.isFile } ?: return Triple(0L, 0, 0L)
        val now = System.currentTimeMillis()
        return Triple(
            files.sumOf { it.length() },
            files.count { it.name.endsWith(".json") },
            files.filter { now - it.lastModified() > staleMs || it.name.endsWith(".tmp") }.sumOf { it.length() },
        )
    }

    private fun readFile(file: File, apiUrl: String, sourceKey: String?): Snapshot? {
        if (!file.isFile) return null
        if (System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS) return null
        return runCatching {
            val root = JSONObject(file.readText())
            if (root.optInt("v") != VERSION || root.optString("api") != apiUrl) return null
            if (sourceKey != null && root.optString("key") != sourceKey) return null
            decode(root)
        }.getOrNull()
    }

    // ---------------------------------------------------------------- 编码

    private fun encode(s: Snapshot): JSONObject {
        val feeds = JSONObject()
        s.feeds.entries.take(MAX_FEEDS).forEach { (typeId, feed) ->
            feeds.put(typeId, JSONObject()
                .put("pc", feed.pageCount)
                .put("limit", feed.limit)
                .put("videos", videos(feed.videos)))
        }
        return JSONObject()
            .put("v", VERSION)
            .put("api", s.apiUrl)
            .put("key", s.sourceKey)
            .put("name", s.sourceName)
            .put("style", s.sourceStyle)
            .put("logo", s.apiLogo)
            .put("at", s.savedAt)
            .put("sorts", JSONArray().apply { s.sorts.forEach { put(sort(it)) } })
            .put("recommend", videos(s.recommend))
            .put("feeds", feeds)
    }

    private fun decode(root: JSONObject): Snapshot {
        val feeds = LinkedHashMap<String, Feed>()
        root.optJSONObject("feeds")?.let { obj ->
            obj.keys().forEach { typeId ->
                val f = obj.optJSONObject(typeId) ?: return@forEach
                feeds[typeId] = Feed(f.optInt("pc", 1), f.optInt("limit"), videosOf(f.optJSONArray("videos")))
            }
        }
        val sorts = ArrayList<MovieSort.SortData>()
        root.optJSONArray("sorts")?.let { arr -> for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { sorts += sortOf(it) } }
        return Snapshot(
            apiUrl = root.optString("api"),
            sourceKey = root.optString("key"),
            sourceName = root.optString("name"),
            sourceStyle = root.optString("style"),
            apiLogo = root.optString("logo"),
            savedAt = root.optLong("at"),
            sorts = sorts,
            recommend = videosOf(root.optJSONArray("recommend")),
            feeds = feeds,
        )
    }

    private fun sort(s: MovieSort.SortData): JSONObject {
        val filters = JSONArray()
        s.filters.orEmpty().forEach { f ->
            val values = JSONArray()
            f.values.orEmpty().forEach { (name, value) -> values.put(JSONArray().put(name).put(value)) }
            filters.put(JSONObject().put("key", f.key).put("name", f.name).put("values", values))
        }
        return JSONObject()
            .put("id", s.id).put("name", s.name).put("sort", s.sort)
            .put("flag", s.flag).put("style", s.style)
            .put("filters", filters)
    }

    private fun sortOf(o: JSONObject): MovieSort.SortData {
        val data = MovieSort.SortData(o.optString("id"), o.optString("name"))
        data.sort = o.optInt("sort", -1)
        data.flag = o.optString("flag").ifEmpty { null }
        data.style = o.optString("style").ifEmpty { null }
        o.optJSONArray("filters")?.let { arr ->
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val filter = MovieSort.SortFilter()
                filter.key = f.optString("key")
                filter.name = f.optString("name")
                filter.values = LinkedHashMap<String, String>().also { map ->
                    f.optJSONArray("values")?.let { values ->
                        for (j in 0 until values.length()) {
                            val pair = values.optJSONArray(j) ?: continue
                            map[pair.optString(0)] = pair.optString(1)
                        }
                    }
                }
                data.filters.add(filter)
            }
        }
        return data
    }

    private fun videos(list: List<Movie.Video>) = JSONArray().apply {
        list.take(MAX_VIDEOS).forEach { v ->
            put(JSONObject()
                .put("id", v.id).put("name", v.name).put("pic", v.pic).put("note", v.note)
                .put("year", v.year).put("type", v.type).put("area", v.area).put("tid", v.tid)
                .put("sk", v.sourceKey).put("tag", v.tag).put("yt", v.yearText)
                .put("action", v.action).put("style", v.style))
        }
    }

    private fun videosOf(arr: JSONArray?): List<Movie.Video> {
        if (arr == null) return emptyList()
        val out = ArrayList<Movie.Video>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += Movie.Video().apply {
                id = o.optString("id")
                name = o.optString("name")
                pic = o.optString("pic")
                note = o.optString("note")
                year = o.optInt("year")
                type = o.optString("type")
                area = o.optString("area")
                tid = o.optInt("tid")
                sourceKey = o.optString("sk").ifEmpty { null }
                tag = o.optString("tag")
                yearText = o.optString("yt")
                action = o.optString("action").ifEmpty { null }
                style = o.optString("style").ifEmpty { null }
            }
        }
        return out
    }

    private fun nameOf(apiUrl: String, sourceKey: String) = md5(apiUrl) + "_" + md5(sourceKey) + ".json"

    private fun md5(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
