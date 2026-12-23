package com.github.tvbox.osc.mobile.tmdb

import com.github.tvbox.osc.mobile.data.network.awaitTextResponse
import com.github.tvbox.osc.util.OkGoHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** IMDb's reported severity and the matching vote count; unrated categories stay absent. */
internal object ImdbParentalGuide {
    private val titleIdPattern = Regex("tt[0-9]+")
    private val categories = linkedMapOf(
        "NUDITY" to "nudity",
        "VIOLENCE" to "violence",
        "PROFANITY" to "profanity",
        "ALCOHOL" to "alcohol",
        "FRIGHTENING" to "frightening",
    )
    private val severities = mapOf(
        "noneVotes" to "none",
        "mildVotes" to "mild",
        "moderateVotes" to "moderate",
        "severeVotes" to "severe",
    )
    private val jsonType = MediaType.parse("application/json; charset=utf-8")
    private val client by lazy {
        OkHttpClient.Builder()
            .dns(OkGoHelper.getDefaultClient()?.dns() ?: Dns.SYSTEM)
            .proxySelector(OkGoHelper.proxySelector())
            .proxyAuthenticator(OkGoHelper.proxyAuthenticator())
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun load(titleId: String): JSONArray {
        if (!titleIdPattern.matches(titleId)) return JSONArray()
        return withContext(Dispatchers.IO) {
            try {
                val endpoint = "/imdb/parental-guide/v1/$titleId"
                JSONArray(TmdbResponseCache.get(endpoint, endpoint) {
                    val response = client.newCall(request(titleId)).awaitTextResponse()
                    if (response.code != 200) throw IOException("IMDb HTTP ${response.code}")
                    // Validate and normalize before caching, so transient failures never become empty guides.
                    parse(titleId, JSONObject(response.body)).toString()
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                JSONArray()
            }
        }
    }

    internal fun parse(titleId: String, response: JSONObject): JSONArray {
        if ((response.optJSONArray("errors")?.length() ?: 0) > 0) {
            throw IOException("IMDb parental guide query failed")
        }
        val title = response.getJSONObject("data").getJSONObject("title")
        if (title.getString("id") != titleId) throw IOException("IMDb title identity mismatch")
        val guide = title.optJSONObject("parentsGuide") ?: return JSONArray()
        val source = guide.getJSONArray("categories")
        val items = LinkedHashMap<String, JSONObject>()
        for (i in 0 until source.length()) {
            val item = source.getJSONObject(i)
            val category = categories[item.getJSONObject("category").getString("id")] ?: continue
            val severityId = item.optJSONObject("severity")?.optString("id") ?: continue
            val severity = severities[severityId] ?: continue
            val total = voteCount(item, "totalSeverityVotes")
            val breakdown = item.getJSONArray("severityBreakdown")
            val counts = LinkedHashMap<String, Long>()
            for (j in 0 until breakdown.length()) {
                val level = breakdown.getJSONObject(j)
                val id = level.getString("id")
                if (id !in severities) continue
                if (counts.put(id, voteCount(level, "votedFor")) != null) {
                    throw IOException("Duplicate IMDb severity vote count")
                }
            }
            val votes = counts[severityId] ?: throw IOException("Missing IMDb severity vote count")
            if (votes > total) throw IOException("Invalid IMDb severity vote count")
            if (items.put(category, JSONObject().put("category", category).put("severity", severity)
                    .put("votes", votes).put("totalVotes", total)) != null) {
                throw IOException("Duplicate IMDb parental guide category")
            }
        }
        // Keep the five standard categories in the same order for both detail orientations.
        return JSONArray().apply { categories.values.forEach { category -> items[category]?.let(::put) } }
    }

    private fun voteCount(value: JSONObject, key: String): Long {
        val count = value.get(key)
        if (count !is Number || count.toDouble() < 0 || count.toDouble() != count.toLong().toDouble()) {
            throw IOException("Invalid IMDb vote count")
        }
        return count.toLong()
    }

    private fun request(titleId: String): Request {
        val payload = JSONObject().put("operationName", "TitleParentalGuide")
            .put("query", QUERY).put("variables", JSONObject().put("id", titleId))
        return Request.Builder().url("https://api.graphql.imdb.com/")
            .header("Accept", "application/json")
            .header("Referer", "https://www.imdb.com/")
            .header("x-imdb-client-name", "imdb-web-next")
            .header("x-imdb-user-country", "US")
            .header("User-Agent", "CMVideo/IMDbParentalGuide")
            .post(RequestBody.create(jsonType, payload.toString())).build()
    }

    private const val QUERY = """query TitleParentalGuide(${'$'}id: ID!) {
      title(id: ${'$'}id) {
        id
        parentsGuide {
          categories {
            category { id }
            severity { id }
            totalSeverityVotes
            severityBreakdown { id votedFor }
          }
        }
      }
    }"""
}
