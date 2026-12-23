package com.github.tvbox.osc.mobile.node

import android.net.Uri
import android.util.Base64

/** Routes baseset items before normal folder, action, and detail handling. */
object NodeConfigNavigation {
    fun itemUrl(sourceKey: String, picture: String, id: String): String? {
        if (!sourceKey.contains("baseset")) return null
        if (!picture.startsWith("http")) return id.takeIf { it.startsWith("http") }
        var target = picture
        if (target.contains("/qr") && target.contains("text=")) {
            runCatching { Uri.parse(target).getQueryParameter("text") }.getOrNull()
                ?.takeIf { it.startsWith("http") }?.let { target = it }
        }
        if (target.contains("/proxy/")) {
            runCatching {
                // 卡片里是 percent-encoding 过的 base64（尾部 = 变成 %3D），先解码再解 base64
                val encoded = Uri.decode(target.substringAfterLast("/proxy/"))
                String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
            }.getOrNull()?.takeIf { it.startsWith("http") }?.let { target = it }
        }
        return target
    }
}
