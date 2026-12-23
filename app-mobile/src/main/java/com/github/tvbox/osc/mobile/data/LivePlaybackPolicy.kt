package com.github.tvbox.osc.mobile.data

import java.net.URI
import java.util.Locale

/** Live transport semantics are independent of the container (FLV is not HLS). */
internal object LivePlaybackPolicy {
    fun isLiveUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme in setOf("rtmp", "rtsp", "rtp", "udp")) return true
        if (scheme != "http" && scheme != "https") return false
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        // A directory name alone cannot distinguish a live playlist from a recording.
        return path.endsWith(".flv") && path.contains("/live/")
    }
}
