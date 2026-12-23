package com.github.tvbox.osc.mobile.tmdb

import android.util.Log
import com.github.tvbox.osc.mobile.data.network.awaitTextResponse
import com.github.tvbox.osc.mobile.extension.MobileExtensions
import com.github.tvbox.osc.util.OkGoHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class ImdbTrailer(
    val videoId: String,
    val titleId: String,
    val title: String,
    val thumbnailUrl: String?,
    val durationSeconds: Int?,
    val directUrl: String? = null,
    val doubanSubjectId: String? = null,
    val doubanType: String? = null,
) {
    val isDouban: Boolean get() = videoId.startsWith("db_")
}

internal data class ImdbTrailerSource(
    val url: String,
    val mimeType: String,
    val height: Int?,
    val label: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

internal object ImdbTrailers {
    private val titleIdPattern = Regex("tt[0-9]+")
    private val videoIdPattern = Regex("vi[0-9]+")
    private val resolution = Regex("""(\d{3,4})p""", RegexOption.IGNORE_CASE)
    private val imageHosts = setOf("m.media-amazon.com", "images-na.ssl-images-amazon.com", "ia.media-imdb.com")
    private val jsonType = MediaType.parse("application/json; charset=utf-8")
    private val client by lazy {
        OkHttpClient.Builder()
            .dns(OkGoHelper.getDefaultClient()?.dns() ?: Dns.SYSTEM)
            .proxySelector(OkGoHelper.proxySelector())
            .proxyAuthenticator(OkGoHelper.proxyAuthenticator())
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    fun list(tmdbId: Int, isMovie: Boolean): Flow<List<ImdbTrailer>> = flow {
        if (tmdbId == 0) return@flow
        var emittedImdb = false
        if (tmdbId > 0) {
            try {
                val ids = if (isMovie) TmdbApi.getMovieExternalIds(tmdbId) else TmdbApi.getTvExternalIds(tmdbId)
                val titleId = ids.imdbId
                if (titleId != null && titleIdPattern.matches(titleId)) {
                    gallery(titleId) { after -> cachedPage(titleId, after) }.collect { batch ->
                        if (batch.isNotEmpty()) {
                            emittedImdb = true
                            emit(batch)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("ImdbTrailers", "Unable to load IMDb trailer gallery for TMDB $tmdbId, trying Douban fallback", error)
            }
        }
        if (!emittedImdb) {
            val fallback = doubanTrailers(tmdbId, isMovie)
            if (fallback.isNotEmpty()) emit(fallback)
        }
    }.catch { error ->
        Log.w("ImdbTrailers", "Unable to load trailer gallery for TMDB $tmdbId", error)
    }.flowOn(Dispatchers.IO)

    private suspend fun doubanTrailers(tmdbId: Int, isMovie: Boolean): List<ImdbTrailer> {
        val match = DoubanTmdbBridge.resolve(tmdbId, isMovie) ?: return emptyList()
        val source = MobileExtensions.registry.doubanDataSource ?: return emptyList()
        val json = runCatching { source.trailers(match.id, match.type) }.getOrNull() ?: return emptyList()
        val arr = json.optJSONArray("trailers") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val videoUrl = obj.optString("videoUrl").trim()
                if (videoUrl.isEmpty()) continue
                val tid = obj.optString("id").trim().ifEmpty { i.toString() }
                val title = obj.optString("title").trim().ifEmpty { "豆瓣预告片" }
                val cover = obj.optString("coverUrl").trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }
                val dur = obj.optInt("durationSeconds", 0).takeIf { it > 0 }
                add(
                    ImdbTrailer(
                        videoId = "db_${match.id}_$tid",
                        titleId = "db_${match.id}",
                        title = title,
                        thumbnailUrl = cover,
                        durationSeconds = dur,
                        directUrl = videoUrl,
                        doubanSubjectId = match.id,
                        doubanType = match.type,
                    ),
                )
            }
        }
    }

    // Publish each page before requesting the next. The home preview only needs the first item.
    internal fun gallery(titleId: String, readPage: suspend (String?) -> JSONObject): Flow<List<ImdbTrailer>> = flow {
        val trailers = linkedMapOf<String, ImdbTrailer>()
        val cursors = mutableSetOf<String>()
        var after: String? = null
        do {
            val strip = readPage(after)
            val edges = strip.getJSONArray("edges")
            for (i in 0 until edges.length()) {
                val video = edges.getJSONObject(i).getJSONObject("node")
                val id = video.getString("id")
                if (!videoIdPattern.matches(id) || id in trailers) continue
                val title = video.optJSONObject("name")?.optStringOrNull("value")?.takeIf { it.isNotBlank() } ?: "预告片"
                val image = video.optJSONObject("thumbnail")?.optStringOrNull("url")?.let(HttpUrl::parse)
                    ?.takeIf { it.isHttps && it.host() in imageHosts }?.toString()
                val seconds = video.optJSONObject("runtime")?.optInt("value")?.takeIf { it > 0 }
                trailers[id] = ImdbTrailer(id, titleId, title, image, seconds)
            }
            emit(trailers.values.toList())
            after = nextCursor(strip)
            if (after != null && !cursors.add(after)) throw IOException("Repeated IMDb gallery cursor")
        } while (after != null)
    }

    private fun nextCursor(strip: JSONObject): String? {
        val page = strip.getJSONObject("pageInfo")
        if (!page.getBoolean("hasNextPage")) return null
        return page.optStringOrNull("endCursor")?.takeIf { it.isNotBlank() }
            ?: throw IOException("Missing IMDb gallery cursor")
    }

    private suspend fun cachedPage(titleId: String, after: String?): JSONObject {
        // The old cache held only a single unpaginated list, including cached empty results.
        val key = "/imdb/trailers/gallery/$titleId" + (after?.let { "?after=$it" } ?: "")
        val raw = TmdbResponseCache.get(key, key) {
            val result = JSONObject(requestText(galleryRequest(titleId, after)))
            if ((result.optJSONArray("errors")?.length() ?: 0) > 0) throw IOException("IMDb gallery query failed")
            val title = result.getJSONObject("data").getJSONObject("title")
            if (title.getString("id") != titleId) throw IOException("IMDb title identity mismatch")
            val strip = title.getJSONObject("videoStrip")
            strip.getJSONArray("edges")
            nextCursor(strip)
            strip.toString()
        }
        return JSONObject(raw)
    }

    internal fun galleryRequest(titleId: String, after: String?): Request {
        val variables = JSONObject().put("id", titleId).put("first", 20).put("after", after ?: JSONObject.NULL)
        val payload = JSONObject().put("operationName", "TitleVideoGallery").put("query", GALLERY_QUERY).put("variables", variables)
        return Request.Builder().url("https://api.graphql.imdb.com/")
            .header("Accept", "application/json")
            .header("Referer", "https://www.imdb.com/")
            .header("x-imdb-client-name", "imdb-web-next")
            .header("x-imdb-user-country", "US")
            .header("User-Agent", "CMVideo/IMDbTrailers")
            .post(RequestBody.create(jsonType, payload.toString())).build()
    }

    suspend fun sources(trailer: ImdbTrailer): List<ImdbTrailerSource> = withContext(Dispatchers.IO) {
        if (trailer.isDouban) {
            val freshUrl = resolveFreshDoubanTrailerUrl(trailer) ?: trailer.directUrl.orEmpty()
            if (freshUrl.isBlank()) return@withContext emptyList()
            val referer = if (!trailer.doubanType.isNullOrBlank() && !trailer.doubanSubjectId.isNullOrBlank()) {
                "https://m.douban.com/${trailer.doubanType}/${trailer.doubanSubjectId}/"
            } else {
                "https://m.douban.com/"
            }
            return@withContext listOf(
                ImdbTrailerSource(
                    url = freshUrl,
                    mimeType = "video/mp4",
                    height = 720,
                    label = "豆瓣高清",
                    headers = mapOf(
                        "Referer" to referer,
                        "User-Agent" to (MobileExtensions.registry.doubanDataSource?.userAgent ?: "CMVideo/DoubanTrailers"),
                    ),
                ),
            )
        }
        if (!videoIdPattern.matches(trailer.videoId)) return@withContext emptyList()
        val request = Request.Builder().url("https://www.imdb.com/video/embed/${trailer.videoId}/?autoplay=false&width=640")
            .header("Accept", "text/html").header("User-Agent", "CMVideo/IMDbTrailers").build()
        embedSources(trailer.videoId, requestText(request))
    }

    private suspend fun resolveFreshDoubanTrailerUrl(trailer: ImdbTrailer): String? {
        val sid = trailer.doubanSubjectId ?: return null
        val tid = trailer.videoId.removePrefix("db_${sid}_")
        val source = MobileExtensions.registry.doubanDataSource ?: return null
        val json = runCatching { source.trailers(sid, trailer.doubanType) }.getOrNull() ?: return null
        val arr = json.optJSONArray("trailers") ?: return null
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("id") == tid) {
                return obj.optString("videoUrl").trim().takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    internal fun embedSources(videoId: String, html: String): List<ImdbTrailerSource> {
        val script = Jsoup.parse(html).getElementById("__NEXT_DATA__") ?: throw IOException("Missing IMDb embed data")
        val video = JSONObject(script.data()).getJSONObject("props").getJSONObject("pageProps").getJSONObject("videoEmbedPlaybackData")
        if (video.getString("id") != videoId) throw IOException("IMDb video identity mismatch")
        val urls = video.getJSONArray("playbackURLs")
        return buildList {
            for (i in 0 until urls.length()) {
                val source = urls.optJSONObject(i) ?: continue
                val url = HttpUrl.parse(source.optString("url")) ?: continue
                if (!url.isHttps || url.port() != 443 || !url.host().endsWith(".media-imdb.com") ||
                    url.encodedUsername().isNotEmpty() || url.encodedPassword().isNotEmpty()) continue
                val mime = when (source.optString("videoMimeType").lowercase()) {
                    "mp4", "video/mp4" -> "video/mp4"
                    "m3u8", "hls", "application/vnd.apple.mpegurl", "application/x-mpegurl" -> "application/vnd.apple.mpegurl"
                    else -> continue
                }
                val label = source.optJSONObject("displayName")?.optStringOrNull("value")?.takeIf { it.isNotBlank() }
                val height = label?.let { resolution.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }
                add(ImdbTrailerSource(url.toString(), mime, height, label))
            }
        }.distinctBy { it.url }.sortedWith(compareByDescending<ImdbTrailerSource> { it.mimeType == "video/mp4" }.thenByDescending { it.height ?: 0 })
    }

    private suspend fun requestText(request: Request): String {
        val response = client.newCall(request).awaitTextResponse()
        if (response.code != 200) throw IOException("IMDb HTTP ${response.code}")
        return response.body
    }

    private const val GALLERY_QUERY = """query TitleVideoGallery(${'$'}id: ID!, ${'$'}first: Int!, ${'$'}after: ID) {
      title(id: ${'$'}id) {
        id
        videoStrip(first: ${'$'}first, after: ${'$'}after, filter: {types: [TRAILER]}, sort: {by: DATE, order: DESC}) {
          pageInfo { hasNextPage endCursor }
          edges { node { id name { value } runtime { value } thumbnail { url } } }
        }
      }
    }"""
}
