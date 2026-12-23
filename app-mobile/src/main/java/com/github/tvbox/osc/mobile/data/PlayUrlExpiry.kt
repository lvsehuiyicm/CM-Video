package com.github.tvbox.osc.mobile.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import okhttp3.HttpUrl

/**
 * 播放直链有效期推算：识别常见网盘 / CDN / OSS / S3 签名过期参数，
 * 识别不到时回落到保守默认 TTL，避免预加载链接在暂停后失效。
 */
object PlayUrlExpiry {

    const val DEFAULT_VOD_TTL_MS = 5 * 60_000L
    const val DEFAULT_SAFETY_MARGIN_MS = 15_000L
    private const val MIN_UNIX_SECONDS = 1_000_000_000L
    private const val MIN_UNIX_MILLIS = 1_000_000_000_000L
    private const val MAX_REASONABLE_FUTURE_MS = 30L * 24 * 60 * 60 * 1000L

    private val absoluteTimestampParams = setOf(
        "expire", "expires", "expiry", "exp",
        "x-expires", "x-oss-expires", "e", "t", "wstime",
    )

    /**
     * 计算一组候选 URL（多画质）的最早安全过期时间（epoch ms）。
     * 若解析出的过期时间早于默认值，则收紧到 `parsedExpiry - safetyMarginMs`；
     * 若无明确签名参数，返回 `nowMs + defaultTtlMs`。
     */
    fun computeExpiresAtMs(
        urls: Iterable<String>,
        nowMs: Long,
        defaultTtlMs: Long = DEFAULT_VOD_TTL_MS,
        safetyMarginMs: Long = DEFAULT_SAFETY_MARGIN_MS,
    ): Long {
        var earliestExpiryMs: Long? = null
        for (raw in urls) {
            val parsed = parseSingleUrlExpiryMs(raw, nowMs) ?: continue
            earliestExpiryMs = earliestExpiryMs?.let { minOf(it, parsed) } ?: parsed
        }
        val defaultExpiry = nowMs + defaultTtlMs.coerceAtLeast(0L)
        return earliestExpiryMs?.let { minOf(defaultExpiry, (it - safetyMarginMs).coerceAtLeast(nowMs)) }
            ?: defaultExpiry
    }

    internal fun parseSingleUrlExpiryMs(raw: String, nowMs: Long): Long? {
        val url = HttpUrl.parse(raw) ?: return null
        var earliest: Long? = null
        fun offer(candidateMs: Long) {
            earliest = earliest?.let { minOf(it, candidateMs) } ?: candidateMs
        }

        // 1. S3 / 兼容对象存储相对过期：X-Amz-Date + X-Amz-Expires
        val amzDate = queryParamIgnoreCase(url, "x-amz-date")
        val amzExpires = queryParamIgnoreCase(url, "x-amz-expires")?.toLongOrNull()
        if (amzDate != null && amzExpires != null && amzExpires > 0L) {
            parseAmzDateMs(amzDate)?.let { issuedMs ->
                offer(issuedMs + amzExpires * 1_000L)
            }
        }

        // 2. 常见绝对时间戳参数（10位秒 / 13位毫秒 / 8位16进制秒）
        for (name in url.queryParameterNames()) {
            val lower = name.lowercase(Locale.ROOT)
            val value = url.queryParameter(name)?.trim().orEmpty()
            if (value.isEmpty()) continue
            when {
                lower in absoluteTimestampParams -> {
                    parseTimestampMs(value, allowHex = lower == "t" || lower == "wstime")?.let(::offer)
                }
                lower == "auth_key" -> {
                    // 阿里云 CDN auth_key=<timestamp>-<rand>-<uid>-<md5>
                    val head = value.substringBefore('-')
                    parseTimestampMs(head, allowHex = false)?.let { ts ->
                        // 仅当时间戳落在“当前 ~ 未来30天”时视为过期时间戳（避免把签发时间误判成已过期）
                        if (ts in nowMs..(nowMs + MAX_REASONABLE_FUTURE_MS)) {
                            offer(ts)
                        }
                    }
                }
            }
        }
        return earliest
    }

    private fun parseTimestampMs(raw: String, allowHex: Boolean): Long? {
        raw.toLongOrNull()?.let { numeric ->
            return when {
                numeric >= MIN_UNIX_MILLIS -> numeric
                numeric >= MIN_UNIX_SECONDS -> numeric * 1_000L
                else -> null
            }
        }
        if (allowHex && raw.length == 8 && raw.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            val hexSeconds = raw.toLongOrNull(16) ?: return null
            if (hexSeconds >= MIN_UNIX_SECONDS) return hexSeconds * 1_000L
        }
        return null
    }

    private fun parseAmzDateMs(value: String): Long? = runCatching {
        val format = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        format.parse(value)?.time
    }.getOrNull()

    private fun queryParamIgnoreCase(url: HttpUrl, target: String): String? {
        for (name in url.queryParameterNames()) {
            if (name.equals(target, ignoreCase = true)) {
                return url.queryParameter(name)?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }
}
