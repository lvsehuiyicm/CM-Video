package com.github.tvbox.osc.mobile.ui.node

internal fun acceptsJavaScript(types: Array<out String>): Boolean = types.any { entry ->
    entry.split(',').any { token ->
        when (token.substringBefore(';').trim().lowercase()) {
            ".js", ".mjs", ".cjs", "application/javascript", "text/javascript",
            "application/x-javascript", "text/x-javascript", "application/ecmascript", "text/ecmascript" -> true
            else -> false
        }
    }
}
