package com.github.tvbox.osc.mobile.ui.navigation

import android.content.Context
import android.util.Base64
import com.github.tvbox.osc.mobile.ui.theme.NavigationConfig
import com.github.tvbox.osc.mobile.ui.theme.ThemeConfig

/**
 * 分享用的图标搬运：导出时把 img: 引用换成内联的 data:，
 * 导入时再把 data: 落成文件，配置里始终只留 img: 这种短引用。
 */
object NavigationIconEmbed {
    private const val SVG_MIME = "data:image/svg+xml;base64,"
    private const val PNG_MIME = "data:image/png;base64,"
    private const val MAX_INLINE_BYTES = 96 * 1024

    fun inline(context: Context, config: NavigationConfig): NavigationConfig = config.copy(
        itemOverrides = config.itemOverrides.mapValues { (_, item) -> item.copy(icon = inlineRef(context, item.icon)) },
    )

    fun inlineTheme(context: Context, theme: ThemeConfig): ThemeConfig = theme.copy(
        navigation = inline(context, theme.navigation),
        navigationPresets = theme.navigationPresets.map { it.copy(config = inline(context, it.config)) },
    )

    fun materialize(context: Context, config: NavigationConfig): NavigationConfig = config.copy(
        itemOverrides = config.itemOverrides.mapValues { (_, item) -> item.copy(icon = materializeRef(context, item.icon)) },
    )

    fun materializeTheme(context: Context, theme: ThemeConfig): ThemeConfig = theme.copy(
        navigation = materialize(context, theme.navigation),
        navigationPresets = theme.navigationPresets.map { it.copy(config = materialize(context, it.config)) },
    )

    private fun inlineRef(context: Context, ref: String): String {
        val file = NavigationIconImages.fileOf(context, ref) ?: return ref
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return ref
        if (bytes.size > MAX_INLINE_BYTES) return ref
        val mime = if (file.name.endsWith(".svg")) SVG_MIME else PNG_MIME
        return mime + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun materializeRef(context: Context, ref: String): String {
        if (!ref.startsWith("data:")) return ref
        // 存不成文件就退回模块自带图标，别把整段 base64 留在配置里
        return NavigationIconImages.saveDataUri(context, ref).orEmpty()
    }
}
