package com.github.tvbox.osc.mobile.ui.detail

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.bean.AbsJson
import com.github.tvbox.osc.mobile.data.DetailArticle
import com.github.tvbox.osc.mobile.data.DetailArticleBlock
import com.google.gson.Gson
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 图文详情：vod_content_json → Movie.Video.contentJson → DetailArticle → 渲染/点击 */
class ArticleDetailTest {

    @get:Rule val compose = createComposeRule()

    private val detailJson = """
        {
          "list": [{
            "vod_id": "1001",
            "vod_name": "图文测试",
            "vod_pic": "https://pic.example.com/cover.jpg",
            "vod_content": "纯文本简介",
            "vod_content_json": {
              "version": 1,
              "title": "测试文章标题",
              "blocks": [
                {"type": "heading", "text": "第一节 小标题", "level": 2},
                {"type": "text", "text": "这是一段正文，提到 [a=cr:{\"id\":\"88\",\"actor_name\":\"李艺彤\"}/]李艺彤[/a] 这个名字。"},
                {"type": "image", "url": "https://pic.example.com/a.jpg", "alt": "正文配图"},
                {"type": "video", "title": "采访视频", "play": "https://video.example.com/v.m3u8", "poster": "https://pic.example.com/p.jpg"}
              ]
            }
          }]
        }
    """.trimIndent()

    private fun articleFromSource(): DetailArticle? {
        val json = Gson().fromJson(detailJson, AbsJson::class.java)
        val video = json.toAbsXml().movie.videoList.first()
        assertTrue("vod_content_json 没有落到 Movie.Video", video.contentJson.isNotBlank())
        return DetailArticle.parse(video.contentJson)
    }

    @Test
    fun vodContentJsonBecomesArticleBlocks() {
        val article = articleFromSource()
        assertNotNull(article)
        assertEquals("测试文章标题", article!!.title)
        assertEquals(4, article.blocks.size)
        assertEquals("heading", article.blocks[0].type)
        assertEquals("第一节 小标题", article.blocks[0].text)
        assertEquals("text", article.blocks[1].type)
        assertTrue(article.blocks[1].text.contains("李艺彤"))
        assertEquals("image", article.blocks[2].type)
        assertEquals("https://pic.example.com/a.jpg", article.blocks[2].url)
        assertEquals("正文配图", article.blocks[2].alt)
        assertEquals("video", article.blocks[3].type)
        assertEquals("https://video.example.com/v.m3u8", article.blocks[3].mediaUrl)
        assertEquals("https://pic.example.com/p.jpg", article.blocks[3].poster)
    }

    @Test
    fun plainDetailHasNoArticle() {
        val json = Gson().fromJson(
            """{"list":[{"vod_id":"1","vod_name":"普通影片","vod_content":"简介"}]}""",
            AbsJson::class.java,
        )
        val video = json.toAbsXml().movie.videoList.first()
        assertEquals("", video.contentJson)
        assertNull(DetailArticle.parse(video.contentJson))
    }

    @Test
    fun articleBlocksRenderAndRespond() {
        val article = articleFromSource()!!
        var played: DetailArticleBlock? = null
        var openedLink: VodLinkSpan? = null
        compose.setContent {
            MaterialTheme {
                ArticleDetailPage(
                    article = article,
                    title = "图文测试",
                    onBack = {},
                    onOpenImage = { _, _ -> },
                    onPlayVideo = { played = it },
                    onOpenLink = { openedLink = it },
                )
            }
        }
        compose.onNodeWithText("测试文章标题").assertIsDisplayed()
        compose.onNodeWithText("第一节 小标题").assertIsDisplayed()
        compose.onNodeWithText("采访视频").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals("https://video.example.com/v.m3u8", played?.mediaUrl)

        val target = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "article_page.png",
        )
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("截图未生成: ${target.absolutePath}", target.exists())
    }
}
