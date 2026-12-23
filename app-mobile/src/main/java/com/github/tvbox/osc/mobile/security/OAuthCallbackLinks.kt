package com.github.tvbox.osc.mobile.security

import java.net.URI

/** CM Video 只接受自己的 cmvideo:// 回调，不再走上游官方 HTTPS 回调页。 */
internal object OAuthCallbackLinks {
    fun route(raw: String, appScheme: String): String? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        return if (uri.scheme.equals(appScheme, ignoreCase = true)) raw else null
    }
}
