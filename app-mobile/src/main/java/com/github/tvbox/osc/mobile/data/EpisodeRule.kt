package com.github.tvbox.osc.mobile.data

import com.orhanobut.hawk.Hawk
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 一条集号规则：正则命中后取第 [group] 组当集数（没写分组就取整段） */
data class EpisodeRule(
    val id: String,
    val name: String,
    val pattern: String,
    val group: Int = 1,
    val ignoreCase: Boolean = true,
)

/** 预制规则 + 用户自定义规则，用户规则排前面，先命中的算数 */
object EpisodeRules {

    private const val KEY = "episode_number_rules"

    /** 设置页原样展示，同时参与匹配 */
    val presets: List<EpisodeRule> = listOf(
        EpisodeRule("range", "集数区间", """(?<!\d)0*(\d{1,4})\s*[-~至到]\s*0*\d{1,4}(?!\d)"""),
        EpisodeRule("season", "季集 S01E05", """(?<![A-Za-z])S\d{1,3}[\s._-]*E(\d{1,4})(?![0-9])"""),
        EpisodeRule("episode", "EP07 / Episode 7", """(?<![A-Za-z])(?:EP|EPS|Episode)[\s._-]?(\d{1,4})(?![0-9])"""),
        EpisodeRule("cn-numeral", "第十二集（中文数字）", """第\s*([零一二三四五六七八九十百千两]{1,6})\s*[集话話期回]"""),
        EpisodeRule("cn-digit", "第5集 / 第5话", """第\s*(\d{1,4})\s*[集话話期回]"""),
        EpisodeRule("unit", "05集 / 05话", """(\d{1,4})\s*[集话話期回]"""),
        EpisodeRule("e-prefix", "E05", """(?<![A-Za-z])E(\d{1,4})(?![0-9])"""),
        // 开头编号；后面不能接体积单位，免得把 5.13GB 认成第 5 集
        EpisodeRule("leading", "开头编号（01-4K / 05.mp4）", """^\s*0*(\d{1,4})(?![\d.]*\s*[GMKT]i?B)(?:\s|[._\-~]|$)"""),
    )

    /** 用户规则，按添加顺序匹配 */
    fun load(): List<EpisodeRule> = runCatching {
        val raw = Hawk.get<String?>(KEY, null) ?: return emptyList()
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val pattern = item.optString("pattern").trim()
            if (pattern.isEmpty()) return@mapNotNull null
            EpisodeRule(
                id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = item.optString("name").trim().ifBlank { "自定义规则" },
                pattern = pattern,
                group = item.optInt("group", 1).coerceAtLeast(0),
                ignoreCase = item.optBoolean("ignoreCase", true),
            )
        }
    }.getOrDefault(emptyList())

    fun save(rules: List<EpisodeRule>) {
        Hawk.put(
            KEY,
            JSONArray().apply {
                rules.forEach { rule ->
                    put(
                        JSONObject()
                            .put("id", rule.id)
                            .put("name", rule.name)
                            .put("pattern", rule.pattern)
                            .put("group", rule.group)
                            .put("ignoreCase", rule.ignoreCase),
                    )
                }
            }.toString(),
        )
        synchronized(compiled) { compiled.clear() }
    }

    fun create(name: String, pattern: String, group: Int = 1, ignoreCase: Boolean = true): EpisodeRule =
        EpisodeRule(UUID.randomUUID().toString(), name, pattern, group, ignoreCase)

    /** 匹配顺序：先自定义，后预制 */
    fun ordered(): List<EpisodeRule> = load() + presets

    fun errorOf(pattern: String): String? {
        val text = pattern.trim()
        if (text.isEmpty()) return "正则不能为空"
        if (text.length > 300) return "正则太长"
        return runCatching { Regex(text) }
            .exceptionOrNull()
            ?.let { "正则写错了：${it.message?.take(80).orEmpty()}" }
    }
}

private val compiled = HashMap<String, Regex?>()

/** 编译结果按正则缓存，写坏了返回 null，不影响其它规则 */
internal fun regexOf(rule: EpisodeRule): Regex? = synchronized(compiled) {
    val key = "${rule.ignoreCase}|${rule.pattern}"
    if (compiled.containsKey(key)) return compiled[key]
    val regex = runCatching {
        Regex(rule.pattern, if (rule.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet())
    }.getOrNull()
    compiled[key] = regex
    regex
}
