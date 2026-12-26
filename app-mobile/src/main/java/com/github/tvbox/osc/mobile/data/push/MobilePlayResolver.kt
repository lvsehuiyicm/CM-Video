package com.github.tvbox.osc.mobile.data.push

import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.mobile.data.network.awaitTextResponse
import com.github.tvbox.osc.mobile.data.playHeaders
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.OkGoHelper
import java.io.IOException
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** 点播共用的播放结果解析；每次请求独立取消，不取消其他播放器的任务。 */
object MobilePlayResolver {
    /** 竞速首中后的宽限窗：窗内到的解析结果按清晰度挑最清（测试可调小） */
    internal var raceGraceMs = 2_000L

    data class Result(
        val url: String,
        val headers: Map<String, String>,
        val parsed: Boolean,
        val from: String = "",
        /** 接口是按解析列表（jx / VIP flag）要的解析，播放器才给换解析 */
        val switchable: Boolean = false,
    )

    /** 换解析的去向：直连原始地址，或接口配置里的默认解析器 / 指定名字的解析器 */
    internal sealed interface ParseTarget {
        data object Direct : ParseTarget
        data object Default : ParseTarget
        data class Named(val name: String) : ParseTarget
    }

    internal data class ParseOption(val label: String, val target: ParseTarget, val detail: String = "")

    internal data class Parser(val name: String = "", val url: String = "", val type: Int = 0, val ext: String = "", val click: String = "") {
        fun headers(): Map<String, String> = jsonObject(ext)?.let(::resultHeaders).orEmpty()
        fun matchesFlag(flag: String): Boolean = jsonObject(ext)?.optJSONArray("flag")?.let { flags ->
            (0 until flags.length()).any { flags.optString(it) == flag }
        } == true
        fun mixedUrl(): String {
            val question = url.indexOf('?')
            if (ext.isBlank() || question < 0) return url
            val encoded = Base64.getUrlEncoder().encodeToString(ext.toByteArray(Charsets.UTF_8))
            return url.substring(0, question + 1) + "cat_ext=$encoded&" + url.substring(question + 1)
        }
        fun typeLabel(): String = when (type) {
            0 -> "网页"
            1 -> "JSON"
            2, 3 -> "插件"
            4 -> "聚合"
            else -> "类型$type"
        }
    }

    internal data class Configuration(
        val parsers: List<Parser> = emptyList(),
        val defaultParser: Parser? = null,
        val vipFlags: List<String> = emptyList(),
    )

    internal interface Backend {
        fun configuration(): Configuration
        fun proxyUrl(url: String): String
        /** Owns the sniff timeout, including pausing it while a verification page needs user input. */
        suspend fun sniff(url: String, headers: Map<String, String>, timeoutMs: Long, sourceKey: String, click: String): Result
        suspend fun sniff(
            url: String,
            headers: Map<String, String>,
            timeoutMs: Long,
            sourceKey: String,
            click: String,
            allowInteractiveChallenge: Boolean,
        ): Result = sniff(url, headers, timeoutMs, sourceKey, click)
        suspend fun json(url: String, headers: Map<String, String>): JSONObject
        suspend fun extension(parser: Parser, parsers: List<Parser>, flag: String, url: String): JSONObject?
        /** 清晰度打分（越大越清）；探测失败退回按地址猜，不淘汰结果 */
        suspend fun probeQuality(result: Result): Long = urlQualityScore(result.url)
    }

    /** 地址里能看出的清晰度：2160/4K、1080、720…，看不出为 0 */
    internal fun urlQualityScore(url: String): Long {
        val text = url.lowercase()
        val height = when {
            "2160" in text || "4k" in text || "uhd" in text -> 2160
            "1440" in text || "2k" in text -> 1440
            "1080" in text || "fhd" in text -> 1080
            "720" in text -> 720
            "480" in text -> 480
            "360" in text -> 360
            else -> 0
        }
        return height * 100_000L
    }

    /** m3u8 master playlist 打分：最高档 RESOLUTION 高度为主、BANDWIDTH 为辅 */
    internal fun playlistQualityScore(body: String): Long {
        var best = 0L
        body.lineSequence().forEach { line ->
            if (!line.startsWith("#EXT-X-STREAM-INF")) return@forEach
            val height = Regex("RESOLUTION=\\d+x(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val bandwidth = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            best = maxOf(best, height * 100_000L + minOf(bandwidth / 1_000L, 99_999L))
        }
        return best
    }

    suspend fun resolve(
        response: JSONObject,
        sourceKey: String,
        flag: String = response.optString("flag"),
        url: String = response.optString("url"),
        headers: Map<String, String> = resultHeaders(response),
        timeoutMs: Long = 20_000,
        allowInteractiveChallenge: Boolean = true,
    ): Result = resolve(response, sourceKey, flag, url, headers, timeoutMs, RuntimeBackend, allowInteractiveChallenge)

    internal suspend fun resolve(
        response: JSONObject,
        sourceKey: String,
        flag: String,
        url: String,
        headers: Map<String, String>,
        timeoutMs: Long,
        backend: Backend,
        allowInteractiveChallenge: Boolean = true,
    ): Result {
        require(timeoutMs > 0)
        val configuration = backend.configuration()
        val input = normalizeUrl(url, backend)
        if (input.isBlank()) throw IOException(response.optString("msg").trim().ifBlank { "没有拿到播放地址" })
        val playUrl = response.optString("playUrl").trim()
        val allHeaders = mergeHeaders(resultHeaders(response), headers)
        val format = allHeaders.filterKeys { isFormatHeader(it) }.mapKeys { "X-CMVideo-Format" }
        // 源 format 只对直连生效，不带进解析/嗅探，也不覆盖解析结果自带的 format
        val playbackHeaders = allHeaders.filterKeys { !isFormatHeader(it) }
        val definiteInput = isDefiniteMedia(input, format) ||
            (!hasPrefix(playUrl, "json:") && !hasPrefix(playUrl, "parse:") &&
                isDefiniteMedia(joinPlayUrl(playUrl, input, backend), format))
        val parse = if (response.has("parse")) truthyFlag(response, "parse")
            else !definiteInput
        val jx = truthyFlag(response, "jx")
        val effectiveFlag = response.optString("flag").trim().ifBlank { flag.trim() }
        val vipFlag = effectiveFlag in configuration.vipFlags
        // VIP flag + 网页地址即使 parse=0 也要进解析；媒体直链不强行解析
        val vipWeb = vipFlag && isHttpUrl(input) && !definiteInput
        // 接口要的是解析列表（jx / VIP flag）；这种给播放器换解析，和 TV 端解析条一致
        val userJxList = jx || vipFlag
        val click = response.optString("click")
        val resolved = if (!parse && !jx && !vipWeb && !hasPrefix(playUrl, "json:") && !hasPrefix(playUrl, "parse:")) {
            // playUrl 只拼相对地址，绝对地址不拼；出口门：网页直连先嗅探
            ensureMedia(
                Result(joinPlayUrl(playUrl, input, backend), playbackHeaders, false),
                format, sourceKey, click, timeoutMs, backend, allowInteractiveChallenge,
            )
        } else {
            val namedParser = if (hasPrefix(playUrl, "parse:")) {
                configuration.parsers.firstOrNull { it.name == playUrl.substring(6).trim() }
            } else null
            if (hasPrefix(playUrl, "parse:") && namedParser == null) {
                // 指定解析器找不到：嗅探原始页兜底，不直接报错
                ensureMedia(
                    Result(input, playbackHeaders, false, switchable = true),
                    format, sourceKey, click, timeoutMs, backend, allowInteractiveChallenge,
                )
            } else {
                val parser = when {
                    hasPrefix(playUrl, "json:") -> Parser(url = playUrl.substring(5).trim(), type = 1)
                    namedParser != null -> namedParser
                    jx || vipWeb -> configuration.defaultParser ?: Parser()
                    else -> Parser(url = playUrl)
                }
                try {
                    resolveParser(parser, input, playbackHeaders, sourceKey, effectiveFlag,
                        click.ifBlank { parser.click }, timeoutMs, configuration, backend, allowInteractiveChallenge)
                        .let { it.copy(switchable = it.switchable || userJxList) }
                } catch (error: Exception) {
                    // 解析全失败时嗅探原始页面兜底（旧壳子行为）：哔哩等源只给网页地址，
                    // 解析站解不了时直接在页面里抓流。原始地址已是媒体直链则直接直连。
                    if (error is CancellationException) throw error
                    if (isDefiniteMedia(input, format)) {
                        Result(input, playbackHeaders, false, switchable = true)
                    } else if (isHttpUrl(input)) {
                        ensureMedia(
                            Result(input, playbackHeaders, false, switchable = true),
                            format, sourceKey, click, timeoutMs, backend, allowInteractiveChallenge,
                        )
                    } else throw error
                }
            }
        }
        // format 只补给直连结果；parsed 结果保留解析器/嗅探自带的 format
        val withFormat = if (resolved.parsed) resolved
            else resolved.copy(headers = mergeHeaders(format, resolved.headers))
        return applyProxyPlay(withFormat)
    }

    /**
     * 旧壳子的代理播放（unified-proxy 中转）：直链经源服务端代理，
     * 防盗链、统一 headers。默认关，设置 → 代理里开；需源侧支持，
     * 本机地址和已经是代理地址的不改写。
     */
    internal fun applyProxyPlay(result: Result): Result {
        if (!com.github.tvbox.osc.util.AppProxy.isProxyPlayEnabled()) return result
        val url = result.url
        if (!url.startsWith("http") || "unified-proxy" in url) return result
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return result
        if (host == "127.0.0.1" || host.equals("localhost", true)) return result
        val apiUrl = runCatching {
            com.orhanobut.hawk.Hawk.get(com.github.tvbox.osc.util.HawkConfig.API_URL, "")
        }.getOrDefault("")
        val origin = runCatching {
            val uri = java.net.URI(apiUrl)
            if (uri.scheme != "http" && uri.scheme != "https") null
            else "${uri.scheme}://${uri.authority}"
        }.getOrNull() ?: return result
        fun b64(text: String) = Base64.getUrlEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
        val headersJson = JSONObject(result.headers).toString()
        val type = when {
            url.substringBefore('?').endsWith(".m3u8", true) -> "m3u8"
            url.substringBefore('?').endsWith(".mp4", true) -> "mp4"
            else -> "other"
        }
        val proxied = com.github.tvbox.osc.util.AppProxy.proxyPlayTemplate()
            .replace("{host}", origin)
            .replace("{url_b64}", b64(url))
            .replace("{headers_b64}", b64(headersJson))
            .replace("{type}", type)
        if (!proxied.startsWith("http")) return result
        return result.copy(url = proxied, headers = emptyMap())
    }

    /** 换解析：拿解析前的页面地址按指定去向重跑一遍；直连时只还原原始地址 */
    internal suspend fun reparse(
        pageUrl: String,
        sourceKey: String,
        flag: String,
        headers: Map<String, String>,
        click: String,
        target: ParseTarget,
        timeoutMs: Long = 20_000,
    ): Result = reparse(pageUrl, sourceKey, flag, headers, click, target, timeoutMs, RuntimeBackend)

    internal suspend fun reparse(
        pageUrl: String,
        sourceKey: String,
        flag: String,
        headers: Map<String, String>,
        click: String,
        target: ParseTarget,
        timeoutMs: Long,
        backend: Backend,
    ): Result {
        require(timeoutMs > 0)
        val configuration = backend.configuration()
        val input = normalizeUrl(pageUrl, backend)
        if (input.isBlank()) throw IOException("没有可解析的地址")
        val cleanHeaders = mergeHeaders(headers).filterKeys { !isFormatHeader(it) }
        val format = mergeHeaders(headers).filterKeys { isFormatHeader(it) }.mapKeys { "X-CMVideo-Format" }
        if (target == ParseTarget.Direct) {
            val direct = ensureMedia(
                Result(input, cleanHeaders, false, switchable = true),
                format, sourceKey, click, timeoutMs, backend,
            )
            return if (direct.parsed) direct
                else direct.copy(headers = mergeHeaders(format, direct.headers))
        }
        val parser = when (target) {
            is ParseTarget.Named -> configuration.parsers.firstOrNull { it.name == target.name }
            else -> configuration.defaultParser ?: Parser()
        }
        // 指定解析器不存在 / 解析失败：嗅探原始页兜底，媒体直链直接直连
        if (parser == null) {
            return ensureMedia(
                Result(input, cleanHeaders, false, switchable = true),
                format, sourceKey, click, timeoutMs, backend,
            )
        }
        return try {
            resolveParser(parser, input, cleanHeaders, sourceKey, flag, click.ifBlank { parser.click },
                timeoutMs, configuration, backend).copy(switchable = true)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (isDefiniteMedia(input, format)) Result(input, mergeHeaders(format, cleanHeaders), false, switchable = true)
            else if (isHttpUrl(input)) ensureMedia(
                Result(input, cleanHeaders, false, switchable = true),
                format, sourceKey, click, timeoutMs, backend,
            ) else throw error
        }
    }

    /** 换解析面板的选项：默认解析 → 接口配置的解析器 → 直连 */
    internal fun options(configuration: Configuration = RuntimeBackend.configuration()): List<ParseOption> = buildList {
        add(ParseOption("默认解析", ParseTarget.Default, configuration.defaultParser?.name.orEmpty().ifBlank { "接口默认" }))
        val seen = HashSet<String>()
        configuration.parsers.forEach { parser ->
            val name = parser.name.ifBlank { return@forEach }
            if (!seen.add(name)) return@forEach
            add(ParseOption(name, ParseTarget.Named(name), parser.typeLabel()))
        }
        add(ParseOption("直连", ParseTarget.Direct, "播原始地址，网页先嗅探媒体"))
    }

    private suspend fun resolveParser(
        parser: Parser,
        input: String,
        headers: Map<String, String>,
        sourceKey: String,
        flag: String,
        click: String,
        timeoutMs: Long,
        configuration: Configuration,
        backend: Backend,
        allowInteractiveChallenge: Boolean = true,
        race: Boolean = false,
    ): Result {
        val parserHeaders = headersOrFallback(parser.headers(), headers)
        val sniffTarget = normalizeUrl(parser.url.trim() + input, backend)
        val result = when (parser.type) {
            0 -> backend.sniff(sniffTarget, parserHeaders, timeoutMs, sourceKey, click, allowInteractiveChallenge).copy(parsed = true)
            1 -> resolveJson(request(timeoutMs) { backend.json(parser.url.trim() + input, parserHeaders) }, parserHeaders, sourceKey, click, timeoutMs, backend, allowInteractiveChallenge)
            2, 3 -> resolveJson(request(timeoutMs) { backend.extension(parser, configuration.parsers, flag, input) }
                ?: throw IOException("解析器未返回播放地址"), parserHeaders, sourceKey, click, timeoutMs, backend, allowInteractiveChallenge)
            4 -> superParse(input, parserHeaders, sourceKey, flag, click, timeoutMs, configuration, backend, allowInteractiveChallenge)
            else -> throw IOException("不支持的解析器类型：${parser.type}")
        }
        val named = result.copy(from = result.from.ifBlank { parser.name })
        // 出口校验门：竞速里非媒体结果算候选失败继续等；普通路径先嗅探，
        // 嗅探失败回退原地址且给换解析。type 0 本身就是嗅探，不重复嗅。
        return when {
            isDefiniteMedia(named.url, named.headers) -> named
            race -> throw IOException("解析结果不是媒体地址：${named.url}")
            parser.type == 0 -> named.copy(switchable = true)
            else -> ensureMedia(named, emptyMap(), sourceKey, click, timeoutMs, backend, allowInteractiveChallenge)
        }
    }

    /**
     * 出口门：http 地址不是确定媒体（媒体扩展名 / format hls·dash·audio / 非 http scheme）
     * 就先嗅探；嗅探失败回退原直链并标 switchable，让用户还能换解析。
     */
    private suspend fun ensureMedia(
        result: Result,
        formatHint: Map<String, String>,
        sourceKey: String,
        click: String,
        timeoutMs: Long,
        backend: Backend,
        allowInteractiveChallenge: Boolean = true,
    ): Result {
        val url = result.url.trim()
        if (url.isBlank() || isDefiniteMedia(url, mergeHeaders(formatHint, result.headers))) {
            return result.copy(url = url)
        }
        if (!isHttpUrl(url)) return result.copy(url = url)
        return try {
            backend.sniff(url, result.headers, timeoutMs, sourceKey, click, allowInteractiveChallenge)
                .copy(parsed = true, switchable = true, from = result.from)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            result.copy(url = url, switchable = true)
        }
    }

    internal fun isDefiniteMedia(url: String, headers: Map<String, String> = emptyMap()): Boolean {
        val text = url.trim()
        if (text.isBlank()) return false
        val scheme = text.substringBefore(':', "").lowercase()
        // 非 http scheme（rtsp/file/content/magnet 等）按确定媒体处理，不嗅探
        if (scheme.isNotEmpty() && scheme != "http" && scheme != "https" &&
            text.getOrNull(scheme.length) == ':'
        ) return true
        if (!isHttpUrl(text)) return false
        // 本机代理地址是壳子自己的流出口，不嗅探
        val host = runCatching { java.net.URI(text).host.orEmpty() }.getOrDefault("")
        if (host == "127.0.0.1" || host.equals("localhost", true) || "unified-proxy" in text) return true
        val format = headers.entries.firstOrNull { isFormatHeader(it.key) }?.value
            ?.trim()?.lowercase().orEmpty()
        if (format in setOf("hls", "dash", "audio", "m3u8", "mpd") ||
            format.startsWith("audio/") || format == "application/vnd.apple.mpegurl" ||
            format == "application/x-mpegurl" || format == "application/dash+xml"
        ) return true
        return MobileWebSniffRules.hasMediaExtension(text)
    }

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("http://", true) || url.startsWith("https://", true)

    private fun hasPrefix(text: String, prefix: String): Boolean =
        text.trimStart().startsWith(prefix, true)

    /** parse/jx 认 1 / "1" / true / "true"（含 1.0） */
    internal fun truthyFlag(json: JSONObject, key: String): Boolean = when (val value = json.opt(key)) {
        is Boolean -> value
        is Number -> value.toDouble() == 1.0
        is String -> value.trim().lowercase() in setOf("1", "true")
        else -> false
    }

    private fun isAbsoluteUrl(url: String): Boolean {
        val text = url.trim()
        return text.startsWith("//") || Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(text)
    }

    /** playUrl 只拼相对地址；绝对地址（带 scheme 或 //）原样用 */
    private fun joinPlayUrl(playUrl: String, input: String, backend: Backend): String {
        val base = playUrl.trim()
        if (base.isEmpty() || isAbsoluteUrl(input)) return normalizeUrl(input, backend)
        return normalizeUrl(base + input.trim(), backend)
    }

    private data class ResponseValue<T>(val value: T)

    /** HTTP/JAR 阶段限时；WebView 自己计时，网页验证期间不被外层定时器关闭。 */
    private suspend fun <T> request(timeoutMs: Long, block: suspend () -> T): T {
        val response = withTimeoutOrNull(timeoutMs) { ResponseValue(block()) }
            ?: throw IOException("播放地址解析超时，请重试或切换线路")
        return response.value
    }

    /**
     * 超级解析竞速（Pro 套）：全部解析器并行（网页/JSON/插件，本机地址不进池），
     * 首个成功后再等约 2 秒，窗内到的按清晰度挑最清；预加载不等、首中即用。
     */
    private suspend fun superParse(
        input: String,
        headers: Map<String, String>,
        sourceKey: String,
        flag: String,
        click: String,
        timeoutMs: Long,
        configuration: Configuration,
        backend: Backend,
        allowInteractiveChallenge: Boolean = true,
    ): Result = coroutineScope {
        val candidates = configuration.parsers
            .filter { it.type in 0..3 }
            .filter { parser ->
                val host = runCatching { java.net.URI(parser.url).host.orEmpty() }.getOrDefault("")
                host != "127.0.0.1" && !host.equals("localhost", true)
            }
            .distinctBy { Triple(it.type, it.url, it.name) }
        if (candidates.isEmpty()) throw IOException("没有可用的解析器")
        val results = Channel<kotlin.Result<Result>>(Channel.UNLIMITED)
        val jobs = candidates.map { parser -> launch {
            try {
                results.send(kotlin.Result.success(resolveParser(parser, input, headers, sourceKey, flag, click.ifBlank { parser.click }, timeoutMs, configuration, backend, allowInteractiveChallenge, race = true)))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                results.send(kotlin.Result.failure(error))
            }
        } }
        try {
            val successes = mutableListOf<Result>()
            val probes = mutableListOf<kotlinx.coroutines.Deferred<Long>>()
            var failure: Throwable? = null
            var received = 0
            var deadline = Long.MAX_VALUE
            while (received < candidates.size) {
                val waitMs = if (deadline == Long.MAX_VALUE) null
                    else deadline - System.currentTimeMillis()
                if (waitMs != null && waitMs <= 0) break
                val result = if (waitMs == null) results.receive()
                    else withTimeoutOrNull(waitMs) { results.receive() } ?: break
                received++
                val success = result.getOrNull()
                if (success == null) {
                    failure = result.exceptionOrNull()
                    continue
                }
                successes += success
                probes += async {
                    runCatching { backend.probeQuality(success) }.getOrDefault(urlQualityScore(success.url))
                }
                if (successes.size == 1) {
                    // 单候选/预加载首中即用；正常播放开 2 秒宽限窗挑最清
                    if (candidates.size == 1 || !allowInteractiveChallenge) break
                    deadline = System.currentTimeMillis() + raceGraceMs
                }
            }
            if (successes.isEmpty()) throw IOException("所有解析器均未找到播放地址", failure)
            if (successes.size == 1) return@coroutineScope successes.single()
            var best = successes.first()
            var bestScore = Long.MIN_VALUE
            successes.forEachIndexed { index, success ->
                val score = withTimeoutOrNull(600) { probes[index].await() } ?: urlQualityScore(success.url)
                // 同分先到者胜（index 小的先到）
                if (score > bestScore) {
                    bestScore = score
                    best = success
                }
            }
            best
        } finally {
            jobs.forEach { it.cancel() }
            results.close()
        }
    }

    private suspend fun resolveJson(
        response: JSONObject,
        fallbackHeaders: Map<String, String>,
        sourceKey: String,
        fallbackClick: String,
        timeoutMs: Long,
        backend: Backend,
        allowInteractiveChallenge: Boolean = true,
    ): Result {
        val data = response.optJSONObject("data") ?: jsonObject(response.optString("data")) ?: response
        val extra = response.optJSONObject("extra") ?: jsonObject(response.optString("extra"))
        val payload = when {
            response.optString("url").isNotBlank() -> response
            data.optString("url").isNotBlank() -> data
            extra != null && extra.optString("url").isNotBlank() -> extra
            else -> data
        }
        val rawUrl = payload.optString("url").trim()
        if (rawUrl.isBlank()) throw IOException(
            payload.optString("msg").trim().ifBlank {
                data.optString("msg").trim().ifBlank {
                    response.optString("msg").trim().ifBlank { "解析器未返回播放地址" }
                }
            }
        )
        val playUrl = payload.optString("playUrl").trim()
            .ifBlank { response.optString("playUrl").trim() }
        // playUrl 只拼相对地址，绝对地址不拼；json:/parse: 前缀不是基址
        val url = if (hasPrefix(playUrl, "json:") || hasPrefix(playUrl, "parse:")) {
            normalizeUrl(rawUrl, backend)
        } else {
            joinPlayUrl(playUrl, normalizeUrl(rawUrl, backend), backend)
        }
        val headers = headersOrFallback(
            mergeHeaders(resultHeaders(response), extra?.let(::resultHeaders).orEmpty(), resultHeaders(payload)),
            fallbackHeaders,
        )
        val needSniff = hasPrefix(rawUrl, "video://") ||
            (payload.has("parse") && truthyFlag(payload, "parse")) ||
            (!payload.has("parse") && truthyFlag(response, "parse")) ||
            (payload.has("jx") && truthyFlag(payload, "jx")) ||
            (!payload.has("jx") && truthyFlag(response, "jx"))
        // 显式 parse/jx/video:// 时只有真媒体扩展名才免嗅探；
        // 本机代理地址（proxy:// 换算）仍按源要求嗅探。
        return if (needSniff && isHttpUrl(url) && !MobileWebSniffRules.hasMediaExtension(url)) {
            val click = payload.optString("click").ifBlank { response.optString("click") }.ifBlank { fallbackClick }
            backend.sniff(url, headers, timeoutMs, sourceKey, click, allowInteractiveChallenge).copy(parsed = true)
        } else Result(url, headers, true)
    }

    private fun isFormatHeader(name: String): Boolean =
        name.equals("X-CMVideo-Format", true) || name.equals("TVBox-Format", true)

    /** 逐键合并：preferred 的键覆盖 fallback，其余键保留；format 键名统一。 */
    private fun headersOrFallback(preferred: Map<String, String>, fallback: Map<String, String>): Map<String, String> {
        val merged = mergeHeaders(fallback, preferred)
        val format = merged.filterKeys { isFormatHeader(it) }.mapKeys { "X-CMVideo-Format" }
        return mergeHeaders(merged.filterKeys { !isFormatHeader(it) }, format)
    }

    internal fun resultHeaders(response: JSONObject): Map<String, String> {
        val headers = linkedMapOf<String, String>()
        fun put(name: String, value: String) {
            val clean = value.trim()
            if (clean.isBlank() || clean.equals("null", true)) return
            if (clean.any { it == '\r' || it == '\n' || it.code == 0 }) return
            headers.keys.firstOrNull { it.equals(name, true) }?.let(headers::remove)
            headers[name] = clean
        }
        playHeaders(response).forEach(::put)
        response.keys().asSequence().forEach { key ->
            when {
                key.equals("ua", true) || key.equals("user-agent", true) || key.equals("userAgent", true) -> put("User-Agent", response.optString(key))
                key.equals("referer", true) -> put("Referer", response.optString(key))
                key.equals("cookie", true) -> put("Cookie", response.optString(key))
            }
        }
        put("X-CMVideo-Format", response.optString("format"))
        return headers
    }

    internal fun mergeHeaders(vararg maps: Map<String, String>): Map<String, String> = linkedMapOf<String, String>().apply {
        maps.forEach { map -> map.forEach { (rawName, rawValue) ->
            val name = rawName.trim()
            val value = rawValue.trim()
            if (name.isEmpty() || value.isEmpty() || value.equals("null", true)) return@forEach
            if (name.any { it == '\r' || it == '\n' || it.code == 0 } ||
                value.any { it == '\r' || it == '\n' || it.code == 0 }
            ) return@forEach
            keys.firstOrNull { it.equals(name, true) }?.let(::remove)
            put(name, value)
        } }
    }

    private fun normalizeUrl(raw: String, backend: Backend): String {
        var url = raw.trim()
        // video:// / proxy:// 前缀大小写不敏感，可叠加（video://proxy://…）
        var stripped = true
        while (stripped) {
            stripped = false
            if (url.startsWith("video://", true)) {
                url = url.substring(8).trim()
                stripped = true
            }
            if (url.startsWith("//")) url = "https:$url"
            if (url.startsWith("proxy://", true)) {
                url = backend.proxyUrl("proxy://" + url.substring(8))
                stripped = true
            }
        }
        return url.trim()
    }

    private fun jsonObject(value: String): JSONObject? = runCatching { JSONObject(value) }.getOrNull()

    private object RuntimeBackend : Backend {
        private val fallbackClient by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build() }
        private val extensionExecutor = Executors.newFixedThreadPool(3) { runnable -> Thread(runnable, "mobile-play-parser").apply { isDaemon = true } }

        override fun configuration(): Configuration {
            fun com.github.tvbox.osc.bean.ParseBean.snapshot() = Parser(name.orEmpty(), url.orEmpty(), type, ext.orEmpty(), click.orEmpty())
            val api = ApiConfig.get()
            // 解析管理：内置/接口解析按停用名单过滤，自己导入的（启用中）并进竞速池
            val disabled = com.github.tvbox.osc.mobile.ui.settings.UserParsers.disabledKeys()
            val configParsers = api.parseBeanList.orEmpty().map { it.snapshot() }
                .filter { parser ->
                    parser.type == 4 ||
                        com.github.tvbox.osc.mobile.ui.settings.UserParsers.keyOf(parser.name, parser.url) !in disabled
                }
            val userParsers = com.github.tvbox.osc.mobile.ui.settings.UserParsers.load()
                .filter { it.enabled }
                .map {
                    Parser(
                        name = it.name,
                        url = it.url,
                        type = it.type,
                        ext = com.github.tvbox.osc.mobile.ui.settings.UserParsers.EXT_FLAGS,
                    )
                }
            return Configuration(configParsers + userParsers, api.defaultParse?.snapshot(), api.vipParseFlags.orEmpty().toList())
        }

        override fun proxyUrl(url: String): String = DefaultConfig.checkReplaceProxy(url)

        override suspend fun sniff(url: String, headers: Map<String, String>, timeoutMs: Long, sourceKey: String, click: String): Result =
            sniff(url, headers, timeoutMs, sourceKey, click, allowInteractiveChallenge = true)

        override suspend fun sniff(
            url: String,
            headers: Map<String, String>,
            timeoutMs: Long,
            sourceKey: String,
            click: String,
            allowInteractiveChallenge: Boolean,
        ): Result {
            val sniffed = MobileWebSniffer.resolve(url, headers, timeoutMs, sourceKey, click, allowInteractiveChallenge)
            return Result(sniffed.url, sniffed.headers, true)
        }

        override suspend fun json(url: String, headers: Map<String, String>): JSONObject {
            val request = Request.Builder().url(url)
            MobileWebSniffRules.safeHeaders(headers).forEach { (name, value) ->
                if (!isFormatHeader(name)) request.header(name, value)
            }
            val response = (OkGoHelper.getDefaultClient() ?: fallbackClient).newCall(request.build()).awaitTextResponse()
            if (!response.isSuccessful) throw IOException("解析器请求失败：HTTP ${response.code}")
            return jsonObject(response.body) ?: throw IOException("解析器没有返回有效 JSON")
        }

        override suspend fun probeQuality(result: Result): Long {
            val fallback = urlQualityScore(result.url)
            if (!result.url.contains(".m3u8", true)) return fallback
            return runCatching {
                withTimeoutOrNull(1_500) {
                    val request = Request.Builder().url(result.url)
                    MobileWebSniffRules.safeHeaders(result.headers).forEach { (name, value) ->
                        if (!isFormatHeader(name)) request.header(name, value)
                    }
                    val response = (OkGoHelper.getDefaultClient() ?: fallbackClient)
                        .newCall(request.build()).awaitTextResponse()
                    if (response.isSuccessful) maxOf(fallback, playlistQualityScore(response.body)) else fallback
                } ?: fallback
            }.getOrDefault(fallback)
        }

        override suspend fun extension(parser: Parser, parsers: List<Parser>, flag: String, url: String): JSONObject? =
            suspendCancellableCoroutine { continuation ->
                val future = extensionExecutor.submit {
                    try {
                        val api = ApiConfig.get()
                        val result = if (parser.type == 2) {
                            val jsonParsers = LinkedHashMap<String, String>()
                            parsers.filter { it.type == 1 }.forEach { jsonParsers[it.name] = it.mixedUrl() }
                            api.jsonExt(parser.url, jsonParsers, url)
                        } else {
                            val allParsers = LinkedHashMap<String, HashMap<String, String>>()
                            parsers.forEach { allParsers[it.name] = hashMapOf("url" to it.url, "type" to it.type.toString(), "ext" to it.ext) }
                            api.jsonExtMix(flag, parser.url, parser.name, allParsers, url)
                        }
                        continuation.resumeWith(kotlin.Result.success(result))
                    } catch (error: Exception) {
                        continuation.resumeWith(kotlin.Result.failure(error))
                    }
                }
                continuation.invokeOnCancellation { future.cancel(true) }
            }
    }
}
