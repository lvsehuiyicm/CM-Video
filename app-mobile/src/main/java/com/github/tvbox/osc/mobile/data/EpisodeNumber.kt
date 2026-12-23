package com.github.tvbox.osc.mobile.data

/**
 * 集号归一化。弹幕匹配、格子标签统一从这里取，不再各写一套正则。
 * 先走用户自定义规则，再走预制规则（[EpisodeRules]），都没命中才自动清洗兜底；
 * 分辨率、码率、体积、编码、年份里的数字不当集号，解析不出返回 null，兜底交给调用方。
 */
object EpisodeNumber {

    /** 预处理：先摘掉分辨率/体积/编码/年份这些数字，再找集号 */
    private val noise = listOf(
        Regex("""\d{3,4}\s*[pPiI](?![0-9A-Za-z])"""),
        Regex("""\d{1,2}\s*[Kk](?![0-9A-Za-z])"""),
        Regex("""[HhXx]\.?\s*26[45]"""),
        Regex("""\b(?:HEVC|AVC|AV1|HDR10|HDR|SDR|WEB-?DL|BluRay|REMUX)\b""", RegexOption.IGNORE_CASE),
        Regex("""\d+(?:\.\d+)?\s*[GMKT]i?B""", RegexOption.IGNORE_CASE),
        Regex("""\d+(?:\.\d+)?\s*[MK]bps""", RegexOption.IGNORE_CASE),
        Regex("""\d{1,3}\s*(?:fps|帧)""", RegexOption.IGNORE_CASE),
        Regex("""\d{1,2}\s*(?:bit|比特)""", RegexOption.IGNORE_CASE),
        Regex("""第\s*\d{1,3}\s*季"""),
        Regex("""\bS\d{1,3}\b""", RegexOption.IGNORE_CASE),
        Regex("""\d{1,2}\s*[xX×]\s*\d{1,2}"""),
        Regex("""\b(?:19|20)\d{2}\b"""),
    )

    /** 方括号里通常是资源大小、站点名、语种，整段不要 */
    private val bracketed = Regex("""\[[^\]]*]|【[^】]*】|\([^)]*\)|（[^）]*）""")

    /** 开头的编号：`05.mp4`、`01-4K`、`46 剧名` */
    private val leading = Regex("""^\s*0*(\d{1,4})(?:\s|[._\-~]|$)""")

    private val digits = Regex("""(?<![\d.])(\d{1,4})(?![\d.])""")

    private val chineseDigits = mapOf(
        '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9,
    )

    private val seasonMarker = Regex("""(?i)第\s*([0-9零〇一二三四五六七八九十百两]+)\s*季|(?<![A-Za-z0-9])S(?:eason)?\s*(\d{1,3})(?!\d)""")

    internal fun season(name: String): Int? {
        val match = seasonMarker.find(name) ?: return null
        val number = match.groupValues[1].ifEmpty { match.groupValues[2] }
        return number.toIntOrNull() ?: chineseNumber(number)
    }

    /** 解析集号；认不出返回 null */
    fun parse(name: String?): Int? {
        val raw = name?.trim().orEmpty()
        if (raw.isEmpty()) return null
        byRules(raw)?.let { return it }
        bracketedEpisodeName(raw)?.first?.takeIf(::plausible)?.let { return it }
        val cleaned = clean(raw)
        if (cleaned.isEmpty()) return null
        byRules(cleaned)?.let { return it }
        return pick(cleaned)
    }

    /** 格子标签：解析得出就用「第N集」，否则原样显示集名 */
    fun label(name: String?, index: Int): String =
        parse(name)?.let { "第${it}集" } ?: name?.trim().orEmpty().ifEmpty { "第${index + 1}集" }

    /** 单条规则试一段集名，设置页预览用 */
    fun test(rule: EpisodeRule, sample: String): Int? = applyRule(rule, sample.trim())

    private fun byRules(text: String): Int? {
        for (rule in EpisodeRules.ordered()) applyRule(rule, text)?.let { return it }
        return null
    }

    private fun applyRule(rule: EpisodeRule, text: String): Int? {
        val match = regexOf(rule)?.find(text) ?: return null
        val value = match.groupValues.getOrNull(rule.group) ?: return null
        val number = if (value.any { it in chineseDigits || it in "十百千" }) chineseNumber(value)
        else value.toIntOrNull()
        return number?.takeIf(::plausible)
    }

    private fun clean(raw: String): String {
        var text = raw.replace(bracketed, " ")
        for (pattern in noise) text = text.replace(pattern, " ")
        return text.replace(Regex("""\s+"""), " ").trim()
    }

    private fun pick(text: String): Int? {
        leading.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf(::plausible)?.let { return it }
        // 兜底取最后一个说得通的数字：「剧名 46」「12 修正版」
        return digits.findAll(text)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .lastOrNull(::plausible)
    }

    /** 集号上限 2000（2026 这种是年份），分辨率数字一律不算 */
    private fun plausible(number: Int): Boolean =
        number in 1..2000 && number !in setOf(360, 480, 576, 720, 1080, 1440, 2160, 4320)

    private fun chineseNumber(text: String): Int {
        if (text == "十") return 10
        var total = 0
        var temp = 0
        for (char in text) {
            when (char) {
                '百' -> {
                    total += (if (temp == 0) 1 else temp) * 100
                    temp = 0
                }
                '千' -> {
                    total += (if (temp == 0) 1 else temp) * 1000
                    temp = 0
                }
                '十' -> {
                    total += (if (temp == 0) 1 else temp) * 10
                    temp = 0
                }
                else -> temp = chineseDigits[char] ?: temp
            }
        }
        return total + temp
    }
}

// Accept numeric-only prefixes; bracketed titles and technical tags are not episode numbers.
private val bracketedNumber = Regex("""^(?:【\s*(\d{1,4})\s*】|\[\s*(\d{1,4})\s*])\s*""")

internal fun bracketedEpisodeName(raw: String): Pair<Int, String>? {
    val match = bracketedNumber.find(raw) ?: return null
    return match.groupValues[1].ifEmpty { match.groupValues[2] }.toInt() to raw.substring(match.range.last + 1).trim()
}
