package com.github.tvbox.osc.mobile.ui.node

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptFileTypesTest {
    @Test fun acceptsExtensionsAndMimeAliases() {
        assertTrue(acceptsJavaScript(arrayOf(".json, .JS")))
        assertTrue(acceptsJavaScript(arrayOf("text/plain", "text/javascript; charset=utf-8")))
        assertTrue(acceptsJavaScript(arrayOf("application/x-javascript")))
        assertTrue(acceptsJavaScript(arrayOf("application/javascript")))
    }

    @Test fun preservesOtherFilters() {
        assertFalse(acceptsJavaScript(emptyArray()))
        assertFalse(acceptsJavaScript(arrayOf(".json", "application/json", "image/*", "text/plain")))
    }
}
