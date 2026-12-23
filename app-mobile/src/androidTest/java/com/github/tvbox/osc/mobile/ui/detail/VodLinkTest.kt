package com.github.tvbox.osc.mobile.ui.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 简介超链接标记的解析与点击。 */
class VodLinkTest {

    @get:Rule val compose = createComposeRule()

    private val actorMarkup =
        """[a=cr:{"id":"88","actor_name":"李艺彤","filters":[{"key":"actor_id","value":"88"}]}/]李艺彤[/a]"""

    @Test
    fun plainTextHasNoLink() {
        val spans = parseVodLinks("李艺彤,张集骏,郭浩然")
        assertEquals(1, spans.size)
        assertFalse(spans.first().isLink)
        assertEquals("李艺彤,张集骏,郭浩然", spans.first().text)
    }

    @Test
    fun parsesCategoryIdAndFilters() {
        val spans = parseVodLinks("演员：$actorMarkup、张集骏")
        assertEquals(3, spans.size)
        assertFalse(spans[0].isLink)
        val link = spans[1]
        assertTrue(link.isLink)
        assertEquals("李艺彤", link.text)
        assertEquals("88", link.categoryId)
        assertEquals("李艺彤", link.categoryName)
        assertEquals("88", link.filters["actor_id"])
        assertFalse(spans[2].isLink)
    }

    @Test
    fun brokenMarkupFallsBackToText() {
        val spans = parseVodLinks("[a=cr:{oops}/]张三")
        assertTrue(spans.isNotEmpty())
        assertFalse(spans.any { it.isLink })
    }

    @Test
    fun linkClickHandsCategoryIdToCaller() {
        var clicked: VodLinkSpan? = null
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(320.dp)) {
                    VodLinkText(
                        text = "演员：$actorMarkup",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = Color.Black,
                        onOpenLink = { clicked = it },
                    )
                }
            }
        }
        compose.onAllNodesWithText("[a=cr:", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        compose.onNodeWithText("演员：李艺彤", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals("88", clicked?.categoryId)
        assertEquals("88", clicked?.filters?.get("actor_id"))
    }
}
