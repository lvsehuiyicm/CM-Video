package com.github.tvbox.osc.mobile.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePlaybackPolicyTest {
    @Test fun recognizesLiveFlvRegardlessOfCaseOrSignedQuery() {
        assertTrue(LivePlaybackPolicy.isLiveUrl("https://cdn.example/live/room.flv?token=abc&expire=300"))
        assertTrue(LivePlaybackPolicy.isLiveUrl("https://cdn.example/LIVE/ROOM.FLV?token=abc"))
        assertTrue(LivePlaybackPolicy.isLiveUrl("rtmp://cdn.example/app/room"))
    }

    @Test fun recordingsAndProxyQueryStringsDoNotBecomeLiveByDirectoryNameAlone() {
        assertFalse(LivePlaybackPolicy.isLiveUrl("https://cdn.example/live/movie.mp4"))
        assertFalse(LivePlaybackPolicy.isLiveUrl("https://cdn.example/vod/movie.flv"))
        assertFalse(LivePlaybackPolicy.isLiveUrl("https://cdn.example/proxy?url=/live/room.flv"))
        assertFalse(LivePlaybackPolicy.isLiveUrl("file:///live/recording.flv"))
        assertFalse(LivePlaybackPolicy.isLiveUrl(""))
    }
}
