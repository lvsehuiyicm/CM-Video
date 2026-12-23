package com.github.tvbox.osc.mobile.node

import android.net.Uri
import android.util.Base64
import org.junit.Assert.*
import org.junit.Test

class NodeConfigNavigationTest {
    private val website = "http://127.0.0.1:2333/website?tab=site&name=配置"

    @Test fun qrUsesDecodedTextAndKeepsQueryParameters() {
        val qr = "http://127.0.0.1:2333/spider/baseset/3/qr?text=${Uri.encode(website)}"
        assertEquals(website, NodeConfigNavigation.itemUrl("nodejs_baseset", qr, "config"))
    }

    @Test fun proxyUsesDecodedTarget() {
        val encoded = Base64.encodeToString(website.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val proxy = "http://127.0.0.1:2333/spider/baseset/3/proxy/$encoded"
        assertEquals(website, NodeConfigNavigation.itemUrl("baseset", proxy, "config"))
    }

    @Test fun pictureWinsOverIdAndMalformedEncodingsKeepOriginalPicture() {
        assertEquals(website, NodeConfigNavigation.itemUrl("custom_baseset", website, "https://example.org"))
        for (path in listOf("/qr?text=not-a-url", "/proxy/!invalid!")) {
            val picture = "http://127.0.0.1:2333$path"
            assertEquals(picture, NodeConfigNavigation.itemUrl("nodejs_baseset", picture, website))
        }
    }

    @Test fun nonHttpPictureFallsBackToHttpIdOnlyForBaseset() {
        assertEquals(website, NodeConfigNavigation.itemUrl("nodejs_baseset", "", website))
        assertEquals(website, NodeConfigNavigation.itemUrl("baseset", "asset.png", website))
        assertNull(NodeConfigNavigation.itemUrl("baseset", "asset.png", "config"))
    }

    @Test fun regularNodeVideosAndTraditionalSourcesKeepTheirNormalRouting() {
        for (source in listOf("nodejs_fixture", "nodejs_movie", "traditional", "")) {
            assertNull(source, NodeConfigNavigation.itemUrl(source, website, website))
        }
    }
}
