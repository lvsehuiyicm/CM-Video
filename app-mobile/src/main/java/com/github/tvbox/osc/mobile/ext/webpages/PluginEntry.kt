package com.github.tvbox.osc.mobile.ext.webpages

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.tvbox.osc.mobile.MainActivity
import com.github.tvbox.osc.mobile.extension.ExtensionPage
import com.github.tvbox.osc.mobile.extension.ExtensionRegistry
import com.github.tvbox.osc.mobile.extension.MobileExtension
import com.github.tvbox.osc.mobile.extension.SettingsEntry
import com.github.tvbox.osc.mobile.ui.settings.SettingsTint

/** 网页扩展（CM Video 自写内置）：浏览网页、嗅探 m3u8/mp4 等媒体链接，点播放走推送播放。 */
class PluginEntry : MobileExtension {
    override fun register(registry: ExtensionRegistry) {
        registry.page(ExtensionPage("webpages.home") { onBack -> WebPagesScreen(onBack) })
        registry.settingsEntry(
            SettingsEntry(
                id = "webpages.home",
                group = "内容源",
                title = "网页",
                icon = Icons.Rounded.Language,
                iconColor = SettingsTint.Cyan,
                value = { "浏览网页 · 嗅探播放" },
                onClick = { it.openPage("webpages.home") },
            ),
        )
    }
}

private val mediaPattern = Regex("""\.(m3u8|mp4|mkv|flv|mpd)(\?|$)""", RegexOption.IGNORE_CASE)

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebPagesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var address by remember { mutableStateOf("") }
    val media = remember { mutableStateListOf<String>() }
    var webView by remember { mutableStateOf<WebView?>(null) }

    fun open(raw: String) {
        val value = raw.trim()
        if (value.isEmpty()) return
        val url = when {
            value.startsWith("http://") || value.startsWith("https://") -> value
            value.contains('.') && !value.contains(' ') -> "https://$value"
            else -> "https://www.baidu.com/s?wd=" + android.net.Uri.encode(value)
        }
        media.clear()
        webView?.loadUrl(url)
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                val view = webView
                if (view != null && view.canGoBack()) view.goBack() else onBack()
            }) { Icon(Icons.Rounded.ArrowBack, contentDescription = "返回") }
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("输入网址或关键词搜索") },
            )
            IconButton(onClick = { open(address) }) {
                Icon(Icons.Rounded.Search, contentDescription = "打开")
            }
        }
        if (media.isNotEmpty()) {
            Text(
                "嗅探到 ${media.size} 个媒体资源，点播放",
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            LazyColumn(Modifier.fillMaxWidth()) {
                items(media.toList()) { url ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(url, modifier = Modifier.weight(1f), maxLines = 2)
                        TextButton(onClick = {
                            MainActivity.enqueuePush(url)
                            Toast.makeText(context, "正在播放嗅探到的资源", Toast.LENGTH_SHORT).show()
                            onBack()
                        }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Text("播放")
                        }
                    }
                }
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest,
                        ): android.webkit.WebResourceResponse? {
                            val url = request.url.toString()
                            if (mediaPattern.containsMatchIn(url)) {
                                view.post { if (url !in media) media.add(url) }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }
                    }
                    webView = this
                }
            },
        )
    }
}
