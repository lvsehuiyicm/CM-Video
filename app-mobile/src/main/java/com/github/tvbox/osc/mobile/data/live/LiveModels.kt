package com.github.tvbox.osc.mobile.data.live

import com.google.gson.JsonObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 频道快照：从 core 的 LiveChannelItem 拷出来的不可变副本，Compose 侧只读它 */
data class LiveChannel(
    val name: String,
    val number: Int,
    val logo: String,
    val urls: List<String>,
    val lineNames: List<String>,
    val headers: Map<String, String>,
    val format: String,
    val catchup: JsonObject?,
    val parse: Int,
) {
    val numberLabel: String get() = if (number > 0) number.toString().padStart(3, '0') else ""
}

data class LiveGroup(
    val name: String,
    val password: String,
    val channels: List<LiveChannel>,
) {
    val locked: Boolean get() = password.isNotEmpty()
}

/** 节目单条目（时间线、回看拼地址共用） */
data class LiveEpgProgram(
    val title: String,
    val start: Date,
    val stop: Date,
) {
    fun isCurrent(now: Date = Date()): Boolean = !start.after(now) && stop.after(now)
    fun isUpcoming(now: Date = Date()): Boolean = start.after(now)

    /** 当前节目已播比例，0~1 */
    fun progress(now: Date = Date()): Float {
        val total = (stop.time - start.time).coerceAtLeast(1L)
        return ((now.time - start.time).toFloat() / total).coerceIn(0f, 1f)
    }

    fun timeRange(): String = "${clock(start)}-${clock(stop)}"

    companion object {
        fun clock(value: Date): String {
            val cal = Calendar.getInstance().apply { time = value }
            val now = Calendar.getInstance()
            val hm = "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
            val sameDay = cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
            return if (sameDay) hm else "%02d-%02d %s".format(cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH), hm)
        }

        /** 只到分钟，节目单已按天分好了就不带日期 */
        fun hourMinute(value: Date): String {
            val cal = Calendar.getInstance().apply { time = value }
            return "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        }
    }
}

/** 节目单里的一天 */
data class LiveEpgDay(
    val key: String,
    val programs: List<LiveEpgProgram>,
)

/** 节目单日期：键固定 "yyyy-MM-dd"，回看日期切换按它分天 */
object LiveEpgDays {
    private const val PATTERN = "yyyy-MM-dd"
    private const val DAY_MS = 86_400_000L

    fun key(value: Date): String = format(value, TimeZone.getDefault())

    /** 有节目单的日子，新的在前 */
    fun groups(programs: List<LiveEpgProgram>): List<LiveEpgDay> =
        programs.groupBy { key(it.start) }
            .map { (dayKey, list) -> LiveEpgDay(dayKey, list) }
            .sortedByDescending { it.key }

    fun label(key: String, today: Date = Date()): String = when (offsetDays(key, today)) {
        0 -> "今天"
        1 -> "昨天"
        2 -> "前天"
        else -> key.takeLast(5)
    }

    /** 相对今天的天数，往前为正 */
    fun offsetDays(key: String, today: Date = Date()): Int {
        val day = parse(key) ?: return -1
        return Math.round((dayStart(today) - dayStart(day)).toDouble() / DAY_MS).toInt()
    }

    private fun format(value: Date, zone: TimeZone): String =
        SimpleDateFormat(PATTERN, Locale.US).apply { timeZone = zone }.format(value)

    private fun parse(key: String): Date? = runCatching {
        SimpleDateFormat(PATTERN, Locale.US).apply {
            timeZone = TimeZone.getDefault()
            isLenient = false
        }.parse(key)
    }.getOrNull()

    private fun dayStart(value: Date): Long = Calendar.getInstance().apply {
        time = value
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** 直播提示文案 */
object LiveNotice {
    /** 所有线路都试过还是播不了 */
    const val FATAL = "当前频道所有线路都无法播放"
    const val STALL = "画面卡住，正在重连…"
    const val SWITCH_DECODER = "画面卡住，正在换解码重连…"
}

/** 一次起播指令：token 变化即重新起播 */
data class LivePlayback(
    val token: Int,
    val url: String,
    val headers: Map<String, String>,
    val title: String,
    val replay: Boolean,
    /** 换一次解码内核重播同一地址 */
    val switchDecoder: Boolean = false,
)

/** 用户添加的直播配置 */
data class LiveConfigEntry(
    val id: String,
    val name: String,
    val url: String,
    val ua: String = "",
    val epg: String = "",
    val logo: String = "",
    /** 保存时探测出的格式：JSON / M3U / TXT */
    val formatHint: String = "",
    /** JSON 根配置里 lives[] 的子配置名 */
    val variants: List<String> = emptyList(),
    /** 接口自带 lives 自动登记的那条，换接口时跟着撤 */
    val fromApi: Boolean = false,
) {
    val isLocal: Boolean get() = !url.startsWith("http://") && !url.startsWith("https://")
    val sourceTag: String get() = if (isLocal) "本地源" else "在线源"
    val formatTag: String
        get() {
            if (formatHint.isNotBlank()) return formatHint
            val path = url.substringBefore('#').substringBefore('?').lowercase()
            return when {
                path.endsWith(".m3u") || path.endsWith(".m3u8") -> "M3U"
                path.endsWith(".txt") -> "TXT"
                path.endsWith(".json") -> "JSON"
                else -> "AUTO"
            }
        }
}
