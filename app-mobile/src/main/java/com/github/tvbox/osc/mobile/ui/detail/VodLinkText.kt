package com.github.tvbox.osc.mobile.ui.detail

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.TextUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * 简介里的分类超链接：
 * [a=cr:{"id":"…","filters":[{"key":"actor_id","value":"…"}]}/]演员名[/a]
 */
data class VodLinkSpan(
    val text: String,
    val isLink: Boolean = false,
    val categoryId: String = "",
    val categoryName: String = "",
    val filters: Map<String, String> = emptyMap(),
)

private const val LINK_OPEN = "[a=cr:"
private const val LINK_META_CLOSE = "/]"
private const val LINK_CLOSE = "[/a]"

private val ID_KEYS = listOf("id", "type_id", "actor_id", "director_id", "vod_id", "category_id", "cateId")
private val NAME_KEYS = listOf(
    "actor_name", "director_name", "name", "title", "vod_name", "keyword",
    "type_name", "category_name", "cateName",
)
private val ID_FILTER_KEYS = setOf("actor_id", "director_id", "id", "type_id")
private val NAME_FILTER_KEYS = setOf("actor_name", "director_name", "name", "wd")

fun parseVodLinks(raw: String): List<VodLinkSpan> {
    if (raw.isEmpty()) return emptyList()
    val spans = ArrayList<VodLinkSpan>()
    var cursor = 0
    while (cursor < raw.length) {
        val open = raw.indexOf(LINK_OPEN, cursor)
        if (open < 0) {
            raw.substring(cursor).takeIf { it.isNotEmpty() }?.let { spans += VodLinkSpan(it) }
            break
        }
        if (open > cursor) spans += VodLinkSpan(raw.substring(cursor, open))
        val metaEnd = raw.indexOf(LINK_META_CLOSE, open + LINK_OPEN.length)
        if (metaEnd < 0) {
            spans += VodLinkSpan(raw.substring(open))
            break
        }
        val linkEnd = raw.indexOf(LINK_CLOSE, metaEnd + LINK_META_CLOSE.length)
        if (linkEnd < 0) {
            spans += VodLinkSpan(raw.substring(open))
            break
        }
        val meta = raw.substring(open + LINK_OPEN.length, metaEnd)
        val label = raw.substring(metaEnd + LINK_META_CLOSE.length, linkEnd)
        spans += linkSpanOf(meta, label)
        cursor = linkEnd + LINK_CLOSE.length
    }
    if (spans.isEmpty()) spans += VodLinkSpan(raw)
    return spans
}

private fun linkSpanOf(meta: String, label: String): VodLinkSpan {
    val json = runCatching { JSONObject(meta) }.getOrNull() ?: return VodLinkSpan(label)
    val filters = filtersOf(json)
    val id = ID_KEYS.firstNotNullOfOrNull { key -> json.optString(key).trim().takeIf { it.isNotEmpty() } }
        ?: filterValueOf(json, ID_FILTER_KEYS).orEmpty()
    val name = NAME_KEYS.firstNotNullOfOrNull { key -> json.optString(key).trim().takeIf { it.isNotEmpty() } }
        ?: filterValueOf(json, NAME_FILTER_KEYS)
        ?: label.trim()
    return VodLinkSpan(
        text = label.trim().ifEmpty { name },
        isLink = true,
        categoryId = id,
        categoryName = name,
        filters = filters,
    )
}

/** filters 数组里的 key/value 收起成源接口要的 extend 参数 */
private fun filtersOf(json: JSONObject): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    val array = json.optJSONArray("filters")
    if (array is JSONArray) {
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val key = item.optString("key").trim()
            if (key.isEmpty()) continue
            val value = firstValueOf(item)
            if (value != null) out.putIfAbsent(key, value)
        }
    }
    listOf("actor_id", "actor_name", "director_id", "director_name").forEach { key ->
        val value = json.optString(key).trim()
        if (value.isNotEmpty()) out.putIfAbsent(key, value)
    }
    return out
}

private fun firstValueOf(item: JSONObject): String? {
    listOf("init", "value", "v", "n").forEach { key ->
        val value = item.optString(key).trim()
        if (value.isNotEmpty()) return value
    }
    val nested = item.optJSONArray("value") ?: return null
    for (i in 0 until nested.length()) {
        val obj = nested.optJSONObject(i) ?: continue
        listOf("v", "n").forEach { key ->
            val value = obj.optString(key).trim()
            if (value.isNotEmpty()) return value
        }
    }
    return null
}

private fun filterValueOf(json: JSONObject, keys: Set<String>): String? {
    val array = json.optJSONArray("filters") ?: return null
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        if (item.optString("key").trim() !in keys) continue
        firstValueOf(item)?.let { return it }
    }
    return null
}

/**
 * 支持超链接的正文：有链接时按主色下划线渲染，点击交给 [onOpenLink]；
 * 没有链接按普通文本排，行为与原来一致。
 */
@Composable
fun VodLinkText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    color: Color,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Visible,
    fontWeight: FontWeight? = null,
    style: TextStyle = TextStyle.Default,
    linkColor: Color = MaterialTheme.colorScheme.primary,
    onOpenLink: (VodLinkSpan) -> Unit = {},
) {
    val spans = remember(text) { parseVodLinks(text) }
    if (spans.none { it.isLink }) {
        Text(
            text = spans.joinToString("") { it.text },
            modifier = modifier,
            fontSize = fontSize,
            lineHeight = lineHeight,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
            fontWeight = fontWeight,
            style = style,
        )
        return
    }
    val annotated = buildAnnotatedString {
        spans.forEach { span ->
            if (!span.isLink) {
                append(span.text)
                return@forEach
            }
            withLink(
                LinkAnnotation.Clickable(
                    tag = span.categoryId.ifEmpty { span.text },
                    styles = TextLinkStyles(
                        style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                    ),
                    linkInteractionListener = { onOpenLink(span) },
                ),
            ) {
                append(span.text)
            }
        }
    }
    Text(
        text = annotated,
        modifier = modifier,
        fontSize = fontSize,
        lineHeight = lineHeight,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        fontWeight = fontWeight,
        style = style,
    )
}
