package com.github.tvbox.osc.mobile.data.push

import com.github.tvbox.osc.bean.SourceBean
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PushSourceTest {
    @Test fun ordinaryAndBuiltinDirectSourcesAreNotConfiguredPushHandlers() {
        assertFalse(SourceBean().apply { key = "ordinary" }.isPush)
        assertFalse(SourceBean().apply { key = "push_fallback" }.isPush)
    }

    @Test fun legacyAndExplicitPushSourcesRemainAvailableWhenHidden() {
        assertTrue(SourceBean().apply { key = "push_agent"; hide = 1 }.isPush)
        assertTrue(SourceBean().apply { key = "cloud"; setPush(1); hide = 1 }.isPush)
        assertFalse(SourceBean().apply { key = "cloud"; setPush(0) }.isPush)
    }
}
