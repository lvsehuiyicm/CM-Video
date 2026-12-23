package com.github.tvbox.osc.mobile.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OAuthCallbackLinksTest {
    @Test fun routesNativeCallbackOnly() {
        val custom = "cmvideo://trakt/callback?code=test&state=kr.test"
        assertEquals(custom, OAuthCallbackLinks.route(custom, "cmvideo"))
        assertNull(OAuthCallbackLinks.route(custom, "koreplay"))
        assertNull(OAuthCallbackLinks.route("https://example.com/trakt/callback/?code=test", "cmvideo"))
    }
}
