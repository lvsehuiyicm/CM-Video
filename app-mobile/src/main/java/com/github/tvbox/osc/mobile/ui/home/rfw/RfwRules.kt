package com.github.tvbox.osc.mobile.ui.home.rfw

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** 范围匹配：全部 / 仅这些 / 除了这些 */
enum class RfwMatchMode(val label: String) { All("全部"), Only("仅限"), Except("排除") }

data class RfwMatch(val mode: RfwMatchMode = RfwMatchMode.All, val keys: Set<String> = emptySet()) {
    val isAll: Boolean get() = mode == RfwMatchMode.All || (mode == RfwMatchMode.Except && keys.isEmpty())

    fun matches(key: String?): Boolean = when (mode) {
        RfwMatchMode.All -> true
        RfwMatchMode.Only -> key != null && key in keys
        RfwMatchMode.Except -> key == null || key !in keys
    }

    /** 分类按名称包含匹配（“电影”能命中“电影解说”） */
    fun matchesText(text: String?): Boolean = when (mode) {
        RfwMatchMode.All -> true
        RfwMatchMode.Only -> text != null && keys.any { text.contains(it, ignoreCase = true) }
        RfwMatchMode.Except -> text == null || keys.none { text.contains(it, ignoreCase = true) }
    }

    fun toJson() = JSONObject().put("mode", mode.name).put("keys", JSONArray(keys.toList()))

    companion object {
        val ALL = RfwMatch()
        fun fromJson(o: JSONObject?): RfwMatch {
            if (o == null) return ALL
            val mode = runCatching { RfwMatchMode.valueOf(o.optString("mode")) }.getOrDefault(RfwMatchMode.All)
            val arr = o.optJSONArray("keys")
            val keys = (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optString(it)?.takeIf(String::isNotBlank) }.toSet()
            return RfwMatch(mode, keys)
        }
    }
}

enum class RfwOrientation(val label: String) { Any("不限"), Portrait("竖屏"), Landscape("横屏") }
enum class RfwDevice(val label: String) { Any("不限"), Phone("手机"), Tablet("平板 / 大屏") }
enum class RfwAppearance(val label: String) { Any("不限"), Light("浅色模式"), Dark("深色模式") }
enum class RfwLevel(val label: String) { Any("不限"), Root("仅首层"), Folder("仅文件夹内") }
enum class RfwBarIcons(val label: String) { Auto("自动"), Dark("深色图标"), Light("浅色图标") }

/** 一套主题的启用规则。规则按列表顺序比较，第一条命中的生效。 */
data class RfwThemeRule(
    val themeId: String,
    val enabled: Boolean = true,
    val apis: RfwMatch = RfwMatch.ALL,
    val sites: RfwMatch = RfwMatch.ALL,
    val categories: RfwMatch = RfwMatch.ALL,
    val level: RfwLevel = RfwLevel.Any,
    val orientation: RfwOrientation = RfwOrientation.Any,
    val device: RfwDevice = RfwDevice.Any,
    val appearance: RfwAppearance = RfwAppearance.Any,
    /** 每天的生效时段（分钟），都为空表示全天；跨零点（22:00 → 06:00）也支持 */
    val timeStart: Int? = null,
    val timeEnd: Int? = null,
    /** 星期 1..7（周一..周日），空表示每天 */
    val weekdays: Set<Int> = emptySet(),
    /** 锁定显示样式，空表示跟随站源与用户切换 */
    val lockedStyle: String? = null,
    val barIcons: RfwBarIcons = RfwBarIcons.Auto,
    /** 用户自己的备注 */
    val note: String = "",
) {
    val hasTime: Boolean get() = timeStart != null && timeEnd != null

    /** 条件个数，越多越精确；新规则按它插到合适的位置 */
    val specificity: Int
        get() = listOf(
            !apis.isAll, !sites.isAll, !categories.isAll, level != RfwLevel.Any,
            orientation != RfwOrientation.Any, device != RfwDevice.Any, appearance != RfwAppearance.Any,
            hasTime, weekdays.isNotEmpty(),
        ).count { it } + (if (apis.mode == RfwMatchMode.Only) 1 else 0) + (if (sites.mode == RfwMatchMode.Only) 1 else 0)

    val isUnconditional: Boolean get() = specificity == 0

    fun matches(ctx: RfwContext): Boolean {
        if (!enabled) return false
        if (!apis.matches(ctx.apiUrl)) return false
        if (!sites.matches(ctx.siteKey)) return false
        if (!categories.matchesText(ctx.categoryName)) return false
        when (level) {
            RfwLevel.Root -> if (ctx.inFolder) return false
            RfwLevel.Folder -> if (!ctx.inFolder) return false
            RfwLevel.Any -> Unit
        }
        when (orientation) {
            RfwOrientation.Portrait -> if (ctx.landscape) return false
            RfwOrientation.Landscape -> if (!ctx.landscape) return false
            RfwOrientation.Any -> Unit
        }
        when (device) {
            RfwDevice.Phone -> if (ctx.tablet) return false
            RfwDevice.Tablet -> if (!ctx.tablet) return false
            RfwDevice.Any -> Unit
        }
        when (appearance) {
            RfwAppearance.Light -> if (ctx.dark) return false
            RfwAppearance.Dark -> if (!ctx.dark) return false
            RfwAppearance.Any -> Unit
        }
        if (weekdays.isNotEmpty() && ctx.weekday !in weekdays) return false
        if (hasTime) {
            val s = timeStart!!
            val e = timeEnd!!
            val m = ctx.minuteOfDay
            val inside = if (s <= e) m in s until e else (m >= s || m < e)
            if (!inside) return false
        }
        return true
    }

    /** 当前环境下没命中的条件，详情页用来解释“为什么没生效” */
    fun misses(ctx: RfwContext, apiName: (String) -> String = { it }, siteName: (String) -> String = { it }): List<String> {
        val out = ArrayList<String>()
        if (!enabled) out += "规则已停用"
        if (!apis.matches(ctx.apiUrl)) out += "当前接口「${ctx.apiUrl?.let(apiName) ?: "未设置"}」不在范围内"
        if (!sites.matches(ctx.siteKey)) out += "当前站源「${ctx.siteKey?.let(siteName) ?: "未知"}」不在范围内"
        if (!categories.matchesText(ctx.categoryName)) out += "当前分类「${ctx.categoryName ?: "未知"}」不在范围内"
        if (level == RfwLevel.Root && ctx.inFolder) out += "当前在文件夹里"
        if (level == RfwLevel.Folder && !ctx.inFolder) out += "当前不在文件夹里"
        if (orientation == RfwOrientation.Portrait && ctx.landscape) out += "当前是横屏"
        if (orientation == RfwOrientation.Landscape && !ctx.landscape) out += "当前是竖屏"
        if (device == RfwDevice.Phone && ctx.tablet) out += "当前是平板"
        if (device == RfwDevice.Tablet && !ctx.tablet) out += "当前是手机"
        if (appearance == RfwAppearance.Light && ctx.dark) out += "当前是深色模式"
        if (appearance == RfwAppearance.Dark && !ctx.dark) out += "当前是浅色模式"
        if (weekdays.isNotEmpty() && ctx.weekday !in weekdays) out += "今天不在生效日期内"
        if (hasTime && !copy(apis = RfwMatch.ALL, sites = RfwMatch.ALL, categories = RfwMatch.ALL, level = RfwLevel.Any,
                orientation = RfwOrientation.Any, device = RfwDevice.Any, appearance = RfwAppearance.Any, weekdays = emptySet(), enabled = true).matches(ctx)
        ) out += "现在不在 ${RfwRuleText.time(timeStart!!)}–${RfwRuleText.time(timeEnd!!)} 时段内"
        return out
    }

    fun toJson(): JSONObject = JSONObject()
        .put("themeId", themeId)
        .put("enabled", enabled)
        .put("apis", apis.toJson())
        .put("sites", sites.toJson())
        .put("categories", categories.toJson())
        .put("level", level.name)
        .put("orientation", orientation.name)
        .put("device", device.name)
        .put("appearance", appearance.name)
        .put("timeStart", timeStart ?: JSONObject.NULL)
        .put("timeEnd", timeEnd ?: JSONObject.NULL)
        .put("weekdays", JSONArray(weekdays.sorted()))
        .put("lockedStyle", lockedStyle ?: JSONObject.NULL)
        .put("barIcons", barIcons.name)
        .put("note", note)

    companion object {
        private inline fun <reified E : Enum<E>> JSONObject.enumOf(key: String, default: E): E =
            runCatching { enumValueOf<E>(optString(key)) }.getOrDefault(default)

        fun fromJson(o: JSONObject): RfwThemeRule? {
            val id = o.optString("themeId").takeIf { it.isNotBlank() } ?: return null
            val days = o.optJSONArray("weekdays")
            return RfwThemeRule(
                themeId = id,
                enabled = o.optBoolean("enabled", true),
                apis = RfwMatch.fromJson(o.optJSONObject("apis")),
                sites = RfwMatch.fromJson(o.optJSONObject("sites")),
                categories = RfwMatch.fromJson(o.optJSONObject("categories")),
                level = o.enumOf("level", RfwLevel.Any),
                orientation = o.enumOf("orientation", RfwOrientation.Any),
                device = o.enumOf("device", RfwDevice.Any),
                appearance = o.enumOf("appearance", RfwAppearance.Any),
                timeStart = if (o.isNull("timeStart")) null else o.optInt("timeStart"),
                timeEnd = if (o.isNull("timeEnd")) null else o.optInt("timeEnd"),
                weekdays = (0 until (days?.length() ?: 0)).map { days!!.optInt(it) }.filter { it in 1..7 }.toSet(),
                lockedStyle = if (o.isNull("lockedStyle")) null else o.optString("lockedStyle").takeIf { it.isNotBlank() },
                barIcons = o.enumOf("barIcons", RfwBarIcons.Auto),
                note = o.optString("note"),
            )
        }
    }
}

/** 判断主题时的当前环境 */
data class RfwContext(
    val apiUrl: String?,
    val siteKey: String?,
    val categoryName: String? = null,
    val inFolder: Boolean = false,
    val landscape: Boolean = false,
    val tablet: Boolean = false,
    val dark: Boolean = false,
    val minuteOfDay: Int = nowMinute(),
    val weekday: Int = nowWeekday(),
) {
    companion object {
        fun nowMinute(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

        /** 1 = 周一 … 7 = 周日 */
        fun nowWeekday(): Int = Calendar.getInstance().get(Calendar.DAY_OF_WEEK).let { if (it == Calendar.SUNDAY) 7 else it - 1 }
    }
}

object RfwRuleText {
    private val weekNames = listOf("一", "二", "三", "四", "五", "六", "日")

    fun time(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    fun weekdays(days: Set<Int>): String = when {
        days.isEmpty() || days.size == 7 -> "每天"
        days == setOf(1, 2, 3, 4, 5) -> "工作日"
        days == setOf(6, 7) -> "周末"
        else -> "周" + days.sorted().joinToString("、") { weekNames[it - 1] }
    }

    fun weekday(day: Int): String = weekNames[day - 1]

    fun match(label: String, m: RfwMatch, names: (String) -> String): String? = when {
        m.isAll -> null
        m.mode == RfwMatchMode.Only && m.keys.isEmpty() -> "未选$label · 不生效"
        m.mode == RfwMatchMode.Only -> if (m.keys.size == 1) "仅$label「${names(m.keys.first())}」" else "仅 ${m.keys.size} 个$label"
        else -> if (m.keys.size == 1) "除$label「${names(m.keys.first())}」" else "排除 ${m.keys.size} 个$label"
    }

    /** 一句话概括规则，列表卡片和详情页顶部用 */
    fun summary(rule: RfwThemeRule, apiName: (String) -> String = { it }, siteName: (String) -> String = { it }): String {
        val parts = listOfNotNull(
            match("接口", rule.apis, apiName),
            match("站源", rule.sites, siteName),
            match("分类", rule.categories) { it },
            rule.level.takeIf { it != RfwLevel.Any }?.label,
            rule.orientation.takeIf { it != RfwOrientation.Any }?.label,
            rule.device.takeIf { it != RfwDevice.Any }?.label,
            rule.appearance.takeIf { it != RfwAppearance.Any }?.label,
            if (rule.hasTime) "${time(rule.timeStart!!)}–${time(rule.timeEnd!!)}" else null,
            rule.weekdays.takeIf { it.isNotEmpty() && it.size < 7 }?.let(::weekdays),
        )
        return if (parts.isEmpty()) "全部接口 · 全部站源" else parts.joinToString(" · ")
    }
}
