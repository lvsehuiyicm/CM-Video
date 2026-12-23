package com.github.tvbox.osc.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StableImageKeysTest {

    @Test
    fun dropsQiniuSignatureAndTimestamp() {
        val a = "https://hqres.51touxiang.com/hj_res/FgZh0t.png?imageView2/2/w/400/interlace/1&sign=407e22dd&t=6b06ca98"
        val b = "https://hqres.51touxiang.com/hj_res/FgZh0t.png?imageView2/2/w/400/interlace/1&sign=77bace17&t=6b06ce4f"
        val key = StableImageKeys.stableKey(a)
        assertEquals("https://hqres.51touxiang.com/hj_res/FgZh0t.png?imageView2/2/w/400/interlace/1", key)
        assertEquals(key, StableImageKeys.stableKey(b))
    }

    @Test
    fun dropsCloudStorageSignatures() {
        assertEquals(
            "https://b.oss.example.com/p/1.jpg?x-oss-process=image/resize,w_300",
            StableImageKeys.stableKey("https://b.oss.example.com/p/1.jpg?x-oss-process=image/resize,w_300&Expires=1&OSSAccessKeyId=k&Signature=s"),
        )
        assertEquals(
            "https://s3.example.com/a/b.webp",
            StableImageKeys.stableKey("https://s3.example.com/a/b.webp?X-Amz-Date=1&X-Amz-Signature=2&X-Amz-Expires=3"),
        )
    }

    @Test
    fun leavesOtherUrlsAlone() {
        // 没有查询参数
        assertNull(StableImageKeys.stableKey("https://img.example.com/posters/a.jpg"))
        // 路径不是图片文件：查询参数可能就是图片的身份
        assertNull(StableImageKeys.stableKey("https://api.example.com/pic.php?t=123&id=9"))
        // 只有普通参数
        assertNull(StableImageKeys.stableKey("https://img.example.com/a.jpg?w=300&h=400"))
        // 本地和 data 地址
        assertNull(StableImageKeys.stableKey("file:///sdcard/a.jpg?t=1"))
    }
}
