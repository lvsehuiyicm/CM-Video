package com.github.tvbox.osc.mobile.node

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse

/** Exact pinned dependencies used by source config pages, also available offline. */
object NodeWebAssets {
    private val assets = mapOf(
        "/react/18.2.0/umd/react.production.min.js" to "react.production.min.js",
        "/react-dom/18.2.0/umd/react-dom.production.min.js" to "react-dom.production.min.js",
        "/axios/0.26.0/axios.min.js" to "axios.min.js",
        "/dayjs/1.10.8/dayjs.min.js" to "dayjs.min.js",
        "/antd/5.25.0/antd.min.js" to "antd.min.js",
        "/antd/5.25.0/reset.min.css" to "reset.min.css",
    )

    fun intercept(context: Context, uri: Uri): WebResourceResponse? {
        if (uri.scheme != "https" || uri.host != "lib.baomitu.com") return null
        val file = assets[uri.path] ?: return null
        val body = runCatching { context.applicationContext.assets.open("nodejs/web-libs/$file") }.getOrNull() ?: return null
        return WebResourceResponse(
            if (file.endsWith(".css")) "text/css" else "application/javascript", "UTF-8",
            200, "OK",
            mapOf(
                "Access-Control-Allow-Origin" to "*",
                "Cross-Origin-Resource-Policy" to "cross-origin",
                "Cache-Control" to "public, max-age=31536000, immutable",
            ),
            body,
        )
    }
}
