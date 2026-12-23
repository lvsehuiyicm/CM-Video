package com.github.tvbox.osc.mobile.data

/** 站源弹窗的 TAG 归类与关键词过滤 */
object SiteFilter {

    /** 站源名里没有方括号标记，但约定按缩写归类的几个 */
    private val specialTags = linkedMapOf("ds" to "(DS)", "hipy" to "(hipy)", "cat" to "(cat)")

    private val tagPattern = Regex("\\[(.*?)\\]")

    /** 取站源名里的 TAG，如 "[优]麻雀" -> "优" */
    fun tagOf(name: String): String? = tagPattern
        .find(name)
        ?.groupValues
        ?.getOrNull(1)
        ?.takeIf { it.isNotEmpty() }

    /** 全部 TAG，固定 TAG 只在有对应站源时出现 */
    fun tags(sites: List<SiteItem>): List<String> {
        val tags = LinkedHashSet<String>()
        sites.forEach { tagOf(it.name)?.let(tags::add) }
        specialTags.forEach { (tag, marker) ->
            if (sites.any { it.name.contains(marker) }) tags.add(tag)
        }
        return tags.toList()
    }

    /** TAG 对应到站源名里的匹配串 */
    fun matchString(tag: String): String = specialTags[tag] ?: "[$tag]"

    /** 先按 TAG 再按关键词过滤，关键词匹配站源名 */
    fun apply(sites: List<SiteItem>, tag: String, query: String): List<SiteItem> {
        var out = sites
        if (tag.isNotEmpty()) {
            val marker = matchString(tag)
            out = out.filter { it.name.contains(marker) }
        }
        val keyword = query.trim().lowercase()
        if (keyword.isNotEmpty()) out = out.filter { it.name.lowercase().contains(keyword) }
        return out
    }
}
