package com.github.tvbox.osc.mobile.ui.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropLuminanceTest {

    private fun tone(median: Float, brightest: Float = median) = TopBandTone(median, brightest)

    @Test
    fun `深色背景用浅色图标`() {
        assertTrue(lightIconsOver(tone(0.02f), previous = false))
        assertTrue(lightIconsOver(tone(0.10f), previous = true))
    }

    @Test
    fun `左亮右暗的剧照仍算深底`() {
        // 中位亮度落在深色那半边，亮片也没过亮
        assertTrue(lightIconsOver(tone(0.10f, brightest = 0.25f), previous = false))
    }

    @Test
    fun `亮背景换深色图标`() {
        assertFalse(lightIconsOver(tone(0.55f), previous = true))
        assertFalse(lightIconsOver(tone(0.85f), previous = false))
    }

    @Test
    fun `条带里有很白的亮片就不给白图标`() {
        // 中位够暗，但高分位亮到白图标只剩 1.7:1
        assertFalse(lightIconsOver(tone(0.10f, brightest = 0.55f), previous = true))
    }

    @Test
    fun `门槛之间保持原结论`() {
        // 白图标对比 3:1 正好落在两条门槛中间
        assertTrue(lightIconsOver(tone(0.30f), previous = true))
        assertFalse(lightIconsOver(tone(0.30f), previous = false))
    }

    @Test
    fun `任何亮度下所选方向的对比度都不低于 2_6`() {
        var luma = 0f
        while (luma <= 1f) {
            val light = lightIconsOver(tone(luma), previous = false)
            val contrast = if (light) 1.05f / (luma + 0.05f) else (luma + 0.05f) / 0.05f
            assertTrue("luma=$luma contrast=$contrast", contrast >= 2.5f)
            luma += 0.01f
        }
    }

    @Test
    fun `只统计 Crop 之后露出来的那一段`() {
        // 横版剧照铺竖屏：只露中间约四分之一，两侧被裁掉的不该参与
        assertEquals(0.26f, visibleColumnFraction(imageAspect = 1.78f, screenAspect = 0.46f), 0.01f)
        // 竖版海报铺竖屏：按高度贴合，两侧还是裁掉一截
        assertEquals(0.69f, visibleColumnFraction(imageAspect = 0.67f, screenAspect = 0.46f), 0.01f)
        // 横图铺横屏：整幅都露
        assertEquals(1f, visibleColumnFraction(imageAspect = 1.78f, screenAspect = 2.1f), 0.001f)
    }
}
