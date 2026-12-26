package com.github.tvbox.osc.mobile.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PlayHeadersTest {
    @Test fun textHeadersAreParsed() {
        val headers = playHeaders(
            JSONObject().put("header", "Referer: https://video.example/\nUser-Agent: Test/1.0"),
        )
        assertEquals("https://video.example/", headers["Referer"])
        assertEquals("Test/1.0", headers["User-Agent"])
    }

    @Test fun stringArrayHeadersAreParsed() {
        val headers = playHeaders(
            JSONObject("""{"headers":["Referer: https://video.example/","Cookie: a=1"]}"""),
        )
        assertEquals("https://video.example/", headers["Referer"])
        assertEquals("a=1", headers["Cookie"])
    }

    @Test fun flatPairArrayHeadersAreParsed() {
        val headers = playHeaders(
            JSONObject("""{"header":["Referer","https://video.example/","User-Agent","Test/1.0"]}"""),
        )
        assertEquals("https://video.example/", headers["Referer"])
        assertEquals("Test/1.0", headers["User-Agent"])
    }

    @Test fun blankNullAndCrlfValuesAreDroppedAndTrimmed() {
        val headers = playHeaders(
            JSONObject()
                .put("header", JSONObject()
                    .put("Referer", "  https://video.example/  ")
                    .put("Cookie", "null")
                    .put("X-Empty", "  ")
                    .put("X-Bad", "a\r\nInjected: 1")),
        )
        assertEquals(mapOf("Referer" to "https://video.example/"), headers)
        assertFalse(headers.containsKey("X-Bad"))
    }

    @Test fun objectArrayAndJsonStringStillWork() {
        val headers = playHeaders(
            JSONObject("""{"header":[{"Referer":"https://a.example/"}],"headers":"{\"User-Agent\":\"Test/1.0\"}"}"""),
        )
        assertEquals("https://a.example/", headers["Referer"])
        assertEquals("Test/1.0", headers["User-Agent"])
    }
}
