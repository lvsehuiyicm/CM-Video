package com.github.tvbox.osc.mobile.ui.node

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Message
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.github.tvbox.osc.mobile.node.NodeWebAssets
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

private data class PendingJsDialog(
    val message: String,
    val result: JsResult,
    val confirm: Boolean,
    val defaultValue: String? = null,
)

private data class PendingSsl(val handler: SslErrorHandler, val host: String, val detail: String)
private data class PendingAuth(val handler: HttpAuthHandler, val host: String, val realm: String)

/** 和浏览器一致：这些 scheme 交给 WebView 自己加载，其余交给系统 */
private val INTERNAL_SCHEMES = setOf(
    "http", "https", "file", "content", "about", "data", "blob", "javascript",
)

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

private fun applyCommonSettings(settings: WebSettings, userAgent: String, multipleWindows: Boolean) {
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        // 使用 WebView 默认视口，不额外做宽视口缩放
        useWideViewPort = false
        loadWithOverviewMode = false
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        cacheMode = WebSettings.LOAD_NO_CACHE
        javaScriptCanOpenWindowsAutomatically = true
        setSupportMultipleWindows(multipleWindows)
        mediaPlaybackRequiresUserGesture = false
        allowFileAccess = false
        allowContentAccess = true
        setGeolocationEnabled(true)
        setDefaultTextEncodingName("utf-8")
        userAgentString = userAgent
    }
}

/**
 * 内置浏览器：按真实浏览器行为加载页面，不注入壳专用 JS。
 * 唯一可控的偏离是“内置 React 依赖”，默认关闭，只有 CDN 不可用时才手动打开。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun NodeWebviewScreen(
    url: String,
    title: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val darkChrome = scheme.background.luminance() < 0.5f
    val chromeBg = if (darkChrome) Color(0xFF141414) else Color(0xFFF7F7F8)
    val chromeFg = if (darkChrome) Color(0xFFF2F2F2) else Color(0xFF111111)
    val chromeMuted = if (darkChrome) Color(0xFF9AA0A6) else Color(0xFF5F6368)
    val chromeDivider = if (darkChrome) Color(0x1FFFFFFF) else Color(0x14000000)
    val chromeAccent = if (darkChrome) Color(0xFF8AB4F8) else Color(0xFF1A73E8)
    val clipboard = LocalClipboardManager.current
    // WebView provider 初始化失败时这里会抛异常（小米上曾出现 Package not found），不能让它把界面带崩
    var webViewFailure by remember { mutableStateOf<String?>(null) }
    val defaultUserAgent = remember {
        runCatching { WebSettings.getDefaultUserAgent(context) }.getOrElse {
            android.util.Log.e("NodeWebview", "WebView 初始化失败", it)
            webViewFailure = it.message ?: it.javaClass.simpleName
            System.getProperty("http.agent").orEmpty()
        }
    }
    val densityInfo = remember {
        "density=${context.resources.displayMetrics.density} / system=${Resources.getSystem().displayMetrics.density}"
    }
    val webViewPackage = remember {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WebView.getCurrentWebViewPackage()?.let { "${it.packageName} ${it.versionName}" }.orEmpty()
            } else {
                ""
            }
        }.getOrDefault("")
    }
    val installInfo = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val time = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(info.lastUpdateTime))
            "${info.versionName} / $time"
        }.getOrDefault("")
    }

    var webView by remember { mutableStateOf<WebView?>(null) }
    var webViewKey by remember { mutableIntStateOf(0) }
    var pageTitle by remember { mutableStateOf(title ?: "") }
    var currentUrl by remember { mutableStateOf(url) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var blankPage by remember { mutableStateOf(false) }
    var bodyMissing by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showConsole by remember { mutableStateOf(false) }
    val consoleLines = remember { mutableStateListOf<String>() }
    var webViewVersion by remember { mutableStateOf("") }

    // catpaw 的配置页依赖 lib.baomitu.com 的 React/antd；WebView 里这条 CDN 经常加载不出来，
    // 默认用打包的同一版本文件（字节与 CDN 一致），需要严格走 CDN 时在菜单里关掉。
    var useBundledLibs by remember { mutableStateOf(true) }
    val bundledLibs = rememberUpdatedState(useBundledLibs)
    var desktopMode by remember { mutableStateOf(false) }

    var jsDialog by remember { mutableStateOf<PendingJsDialog?>(null) }
    var promptValue by remember { mutableStateOf("") }
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileCallback
        fileCallback = null
        callback?.onReceiveValue(webFileResult(result.resultCode, result.data))
    }

    var pendingSsl by remember { mutableStateOf<PendingSsl?>(null) }
    val allowedSslHosts = remember { mutableSetOf<String>() }
    var pendingAuth by remember { mutableStateOf<PendingAuth?>(null) }
    var authUser by remember { mutableStateOf("") }
    var authPass by remember { mutableStateOf("") }
    val authCache = remember { mutableMapOf<String, Pair<String, String>>() }

    var popupWebView by remember { mutableStateOf<WebView?>(null) }
    var popupTitle by remember { mutableStateOf("") }
    var popupCanGoBack by remember { mutableStateOf(false) }
    var popupCanGoForward by remember { mutableStateOf(false) }

    WebviewImmersiveMode(context.findActivity()?.window, fullscreen)

    fun enterFullscreen() {
        menuOpen = false
        fullscreen = true
    }

    fun closeBrowser() {
        fullscreen = false
        onBack()
    }

    fun openExternal(targetUrl: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
            .onFailure { Toast.makeText(context, "没有可用的应用打开此链接", Toast.LENGTH_SHORT).show() }
    }

    /** 非 WebView scheme（intent/weixin/mailto/tel/...）按浏览器方式交给系统 */
    fun openTarget(target: Uri, fallbackView: WebView?): Boolean {
        if (target.scheme.equals("intent", ignoreCase = true)) {
            val intent = runCatching {
                Intent.parseUri(target.toString(), Intent.URI_INTENT_SCHEME)
            }.getOrNull()
            val fallback = intent?.getStringExtra("browser_fallback_url")
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(intent) }.isSuccess) return true
            }
            if (!fallback.isNullOrBlank()) {
                fallbackView?.loadUrl(fallback)
                return true
            }
            Toast.makeText(context, "没有可用的应用打开此链接", Toast.LENGTH_SHORT).show()
            return true
        }
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, target))
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "没有可用的应用打开此链接", Toast.LENGTH_SHORT).show()
            true
        } catch (_: Exception) {
            true
        }
    }

    fun download(
        downloadUrl: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
    ) {
        if (!downloadUrl.startsWith("http", ignoreCase = true)) {
            openTarget(Uri.parse(downloadUrl), null)
            return
        }
        runCatching {
            val fileName = URLUtil.guessFileName(downloadUrl, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(downloadUrl)).apply {
                mimeType?.let { setMimeType(it) }
                addRequestHeader("User-Agent", userAgent ?: defaultUserAgent)
                CookieManager.getInstance().getCookie(downloadUrl)?.let { addRequestHeader("Cookie", it) }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            Toast.makeText(context, "开始下载：$fileName", Toast.LENGTH_SHORT).show()
        }.onFailure {
            openExternal(downloadUrl)
        }
    }

    fun reload() {
        errorMessage = null
        blankPage = false
        bodyMissing = false
        webView?.reload()
    }

    fun applyUserAgent(desktop: Boolean) {
        val ua = if (desktop) DESKTOP_UA else defaultUserAgent
        webView?.settings?.userAgentString = ua
        popupWebView?.settings?.userAgentString = ua
        webViewVersion = parseWebViewVersion(ua)
        webView?.reload()
        popupWebView?.reload()
    }

    fun configure(view: WebView, isPopup: Boolean) {
        // AndroidView 默认的 WRAP_CONTENT 会让 WebView 把 CSS 布局视口高度固定为 0。
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        applyCommonSettings(
            view.settings,
            if (desktopMode) DESKTOP_UA else defaultUserAgent,
            multipleWindows = !isPopup,
        )
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        if (!isPopup) webViewVersion = parseWebViewVersion(view.settings.userAgentString)

        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val schemeName = request.url.scheme?.lowercase().orEmpty()
                if (schemeName in INTERNAL_SCHEMES) return false
                return openTarget(request.url, view)
            }

            override fun onPageStarted(view: WebView, u: String?, favicon: Bitmap?) {
                if (isPopup) return
                currentUrl = u ?: currentUrl
                errorMessage = null
                blankPage = false
                bodyMissing = false
            }

            override fun onPageFinished(view: WebView, u: String?) {
                if (isPopup) {
                    popupTitle = view.title?.takeIf { it.isNotBlank() } ?: popupTitle
                    popupCanGoBack = view.canGoBack()
                    popupCanGoForward = view.canGoForward()
                    return
                }
                pageTitle = view.title?.takeIf { it.isNotBlank() } ?: pageTitle
                currentUrl = u ?: currentUrl
                canGoBack = view.canGoBack()
                canGoForward = view.canGoForward()
                progress = 100
            }

            override fun doUpdateVisitedHistory(view: WebView, u: String?, isReload: Boolean) {
                if (isPopup) {
                    popupCanGoBack = view.canGoBack()
                    popupCanGoForward = view.canGoForward()
                    return
                }
                currentUrl = u ?: currentUrl
                canGoBack = view.canGoBack()
                canGoForward = view.canGoForward()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (!request.isForMainFrame) return
                if (isPopup) {
                    Log.w("NodeWebview", "popup error ${error.errorCode} ${request.url}")
                    return
                }
                errorMessage = buildString {
                    append("加载失败")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        append("（").append(error.errorCode).append("）")
                        append("\n").append(error.description)
                    }
                    append("\n").append(request.url)
                }
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: WebResourceResponse,
            ) {
                // 浏览器的做法是显示服务器返回的错误页，不盖自己的错误层
                if (request.isForMainFrame) {
                    Log.i("NodeWebview", "HTTP ${errorResponse.statusCode} ${request.url}")
                }
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: android.net.http.SslError,
            ) {
                val host = runCatching { Uri.parse(error.url).host }.getOrNull().orEmpty()
                if (host == "127.0.0.1" || host == "localhost" || allowedSslHosts.contains(host)) {
                    handler.proceed()
                    return
                }
                pendingSsl?.handler?.cancel()
                pendingSsl = PendingSsl(handler, host, error.toString())
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView,
                handler: HttpAuthHandler,
                host: String?,
                realm: String?,
            ) {
                val targetHost = host ?: runCatching {
                    Uri.parse(view.url.orEmpty()).host
                }.getOrNull().orEmpty()
                val targetRealm = realm.orEmpty()
                val cached = authCache[targetHost + "|" + targetRealm]
                if (cached != null) {
                    handler.proceed(cached.first, cached.second)
                    return
                }
                pendingAuth?.handler?.cancel()
                authUser = ""
                authPass = ""
                pendingAuth = PendingAuth(handler, targetHost, targetRealm)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (isPopup) {
                    popupWebView = null
                    return true
                }
                errorMessage = "WebView 进程异常退出，已重置"
                webView = null
                webViewKey++
                return true
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? =
                if (bundledLibs.value) NodeWebAssets.intercept(context, request.url) else null
        }

        view.webChromeClient = object : WebChromeClient() {
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult): Boolean {
                jsDialog?.result?.cancel()
                jsDialog = PendingJsDialog(message.orEmpty(), result, false)
                return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult): Boolean {
                jsDialog?.result?.cancel()
                jsDialog = PendingJsDialog(message.orEmpty(), result, true)
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult,
            ): Boolean {
                jsDialog?.result?.cancel()
                promptValue = defaultValue.orEmpty()
                jsDialog = PendingJsDialog(message.orEmpty(), result, true, defaultValue.orEmpty())
                return true
            }

            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams,
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                runCatching {
                    filePicker.launch(webFileIntent(params))
                }.onFailure {
                    fileCallback?.onReceiveValue(null)
                    fileCallback = null
                    Toast.makeText(context, "无法打开文件选择器", Toast.LENGTH_SHORT).show()
                }
                return true
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (!isPopup) progress = newProgress
            }

            override fun onReceivedTitle(view: WebView?, t: String?) {
                val value = t?.takeIf { it.isNotBlank() } ?: return
                if (isPopup) popupTitle = value else pageTitle = value
            }

            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                val line = "${message.message()} (${message.sourceId()}:${message.lineNumber()})"
                Log.i("NodeWebview", line)
                consoleLines.add(line)
                while (consoleLines.size > 60) consoleLines.removeAt(0)
                return true
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                if (isPopup || popupWebView != null) return false
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val popup = runCatching { WebView(browserContext(context)) }.getOrElse {
                    android.util.Log.e("NodeWebview", "弹窗 WebView 初始化失败", it)
                    webViewFailure = it.message ?: it.javaClass.simpleName
                    return false
                }.apply { configure(this, true) }
                transport.webView = popup
                resultMsg.sendToTarget()
                popupTitle = ""
                popupCanGoBack = false
                popupCanGoForward = false
                popupWebView = popup
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                if (isPopup) popupWebView = null
            }
        }

        view.setDownloadListener { downloadUrl, userAgent, contentDisposition, mimeType, _ ->
            if (downloadUrl != null) download(downloadUrl, userAgent, contentDisposition, mimeType)
        }
    }

    // 页面内 openInternalWebview / /homepage/open 会产生新的 url，直接原地跳转
    LaunchedEffect(url, webView) {
        val view = webView ?: return@LaunchedEffect
        if (url != currentUrl) {
            errorMessage = null
            blankPage = false
            bodyMissing = false
            progress = 0
            view.loadUrl(url)
        }
    }

    // 空白页兜底：老 WebView / CDN 不可用；React 根节点空但页面有导航时单独提示
    LaunchedEffect(webView, currentUrl) {
        val view = webView ?: return@LaunchedEffect
        blankPage = false
        bodyMissing = false
        repeat(3) { attempt ->
            delay(if (attempt == 0) 2400 else 2600)
            if (errorMessage != null) return@LaunchedEffect
            val probe = runCatching { pageProbe(view) }.getOrNull()
            val visible = probe?.first ?: 0
            val rootEmpty = probe?.second == true
            bodyMissing = rootEmpty
            if (visible > 0 && !rootEmpty) {
                blankPage = false
                return@LaunchedEffect
            }
            if (attempt == 2) {
                blankPage = !rootEmpty && visible < 2
                if (blankPage || rootEmpty) {
                    Log.w("NodeWebview", "incomplete page (rootEmpty=$rootEmpty, text=$visible): $currentUrl")
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { runCatching { CookieManager.getInstance().flush() } }
    }

    BackHandler {
        val view = webView
        when {
            menuOpen -> menuOpen = false
            fullscreen -> fullscreen = false
            view != null && view.canGoBack() -> view.goBack()
            else -> closeBrowser()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(chromeBg)
            .then(if (fullscreen) Modifier.displayCutoutPadding() else Modifier.statusBarsPadding().navigationBarsPadding().displayCutoutPadding()),
    ) {
        if (!fullscreen) {
            Surface(color = chromeBg, tonalElevation = 0.dp) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        val view = webView
                        if (view != null && view.canGoBack()) view.goBack() else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = chromeFg)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = pageTitle.ifBlank { "网页" },
                            style = MaterialTheme.typography.titleMedium,
                            color = chromeFg,
                            maxLines = 1,
                        )
                        Text(
                            text = currentUrl,
                            fontSize = 11.sp,
                            color = chromeMuted,
                            maxLines = 1,
                        )
                    }
                    IconButton(onClick = { reload() }) {
                        Icon(Icons.Rounded.Refresh, "刷新", tint = chromeFg)
                    }
                    IconButton(onClick = { enterFullscreen() }) {
                        Icon(Icons.Rounded.Fullscreen, "进入全屏", tint = chromeFg)
                    }
                    IconButton(onClick = { menuOpen = !menuOpen }) {
                        Icon(
                            if (menuOpen) Icons.Rounded.Close else Icons.Rounded.OpenInBrowser,
                            "菜单",
                            tint = chromeFg,
                        )
                    }
                }
            }
            HorizontalDivider(color = chromeDivider)
        }
        if (!fullscreen && progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = chromeAccent,
            )
        }

        if (!fullscreen && blankPage) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(scheme.errorContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "页面没有渲染出内容（老 WebView 或 CDN 不可用）",
                    fontSize = 12.sp,
                    color = scheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { openExternal(currentUrl) }) { Text("浏览器打开", fontSize = 12.sp) }
            }
        }

        if (!fullscreen && bodyMissing && !blankPage) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(scheme.secondaryContainer.copy(alpha = 0.6f))
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val firstError = consoleLines.firstOrNull {
                    it.contains("Uncaught", ignoreCase = true) || it.contains("Error", ignoreCase = true)
                }
                Text(
                    text = if (firstError != null) {
                        "页面主体没有渲染：${firstError.take(100)}"
                    } else {
                        "页面主体没有渲染，依赖脚本可能加载失败"
                    },
                    fontSize = 12.sp,
                    color = scheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                )
                TextButton(onClick = { showConsole = true }) { Text("诊断", fontSize = 12.sp) }
                TextButton(onClick = { reload() }) { Text("重载", fontSize = 12.sp) }
                TextButton(onClick = { openExternal(currentUrl) }) { Text("浏览器", fontSize = 12.sp) }
            }
        }

        Box(Modifier.fillMaxSize().weight(1f).imePadding()) {
            key(webViewKey) {
                AndroidView(
                    factory = { ctx ->
                        val created = runCatching { WebView(browserContext(ctx)) }.getOrElse { err ->
                            // provider 起不来时（小米上会抛 Package not found / Already registered）只报错，不能带崩进程
                            android.util.Log.e("NodeWebview", "WebView 初始化失败", err)
                            webViewFailure = err.message ?: err.javaClass.simpleName
                            android.widget.FrameLayout(ctx)
                        }
                        (created as? WebView)?.apply {
                            configure(this, false)
                            var loaded = false
                            addOnLayoutChangeListener(object : android.view.View.OnLayoutChangeListener {
                                override fun onLayoutChange(
                                    v: android.view.View,
                                    left: Int,
                                    top: Int,
                                    right: Int,
                                    bottom: Int,
                                    oldLeft: Int,
                                    oldTop: Int,
                                    oldRight: Int,
                                    oldBottom: Int,
                                ) {
                                    if (!loaded && v.width > 0 && v.height > 0) {
                                        loaded = true
                                        v.removeOnLayoutChangeListener(this)
                                        loadUrl(currentUrl)
                                    }
                                }
                            })
                        } ?: created
                    },
                    onRelease = { view ->
                        CookieManager.getInstance().flush()
                        runCatching { (view as? WebView)?.stopLoading() }
                        runCatching { (view as? WebView)?.destroy() }
                        if (webView === view) webView = null
                    },
                    update = { view -> if (view is WebView) webView = view },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (errorMessage != null) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(chromeBg)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("页面加载失败", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { reload() }) { Text("重试") }
                        OutlinedButton(onClick = { openExternal(currentUrl) }) { Text("浏览器打开") }
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(currentUrl))
                            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                        }) { Text("复制地址") }
                    }
                }
            }

            if (webViewFailure != null) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(chromeBg)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("WebView 初始化失败", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        webViewFailure.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "WebView：$webViewPackage / 应用：$installInfo",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { openExternal(currentUrl) }) { Text("浏览器打开") }
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(currentUrl))
                            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                        }) { Text("复制地址") }
                    }
                }
            }

            if (menuOpen) {
                Card(
                    modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = chromeBg),
                ) {
                    Column(Modifier.width(240.dp)) {
                        MenuRow("全屏浏览", Icons.Rounded.Fullscreen) { enterFullscreen() }
                        MenuRow("复制链接", Icons.Rounded.ContentCopy) {
                            clipboard.setText(AnnotatedString(currentUrl))
                            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                            menuOpen = false
                        }
                        MenuRow("在浏览器打开", Icons.Rounded.OpenInBrowser) {
                            openExternal(currentUrl)
                            menuOpen = false
                        }
                        MenuToggleRow(
                            "请求桌面版网站",
                            Icons.Rounded.Public,
                            desktopMode,
                        ) { checked ->
                            desktopMode = checked
                            applyUserAgent(checked)
                            menuOpen = false
                        }
                        MenuToggleRow(
                            "内置 React 依赖（离线）",
                            Icons.Rounded.CloudOff,
                            useBundledLibs,
                        ) { checked ->
                            useBundledLibs = checked
                            webView?.reload()
                            popupWebView?.reload()
                            menuOpen = false
                        }
                        MenuRow("查看诊断日志", Icons.Rounded.BugReport) {
                            showConsole = true
                            menuOpen = false
                        }
                        MenuRow("清除站点数据", Icons.Rounded.DeleteSweep) {
                            CookieManager.getInstance().removeAllCookies(null)
                            CookieManager.getInstance().flush()
                            WebStorage.getInstance().deleteAllData()
                            WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
                            webView?.clearCache(true)
                            webView?.clearHistory()
                            Toast.makeText(context, "已清除", Toast.LENGTH_SHORT).show()
                            reload()
                            menuOpen = false
                        }
                    }
                }
            }

            if (fullscreen && popupWebView == null) {
                WebviewFloatingControls(
                    onBack = { webView?.goBack() },
                    onForward = { webView?.goForward() },
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    onReload = { reload() },
                    onExitFullscreen = { fullscreen = false },
                    onClose = { closeBrowser() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    jsDialog?.let { dialog ->
        AlertDialog(
            onDismissRequest = { dialog.result.cancel(); jsDialog = null },
            containerColor = chromeBg,
            title = { Text("网页提示") },
            text = {
                Column {
                    Text(dialog.message)
                    if (dialog.defaultValue != null) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(value = promptValue, onValueChange = { promptValue = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val result = dialog.result
                    if (result is JsPromptResult) result.confirm(promptValue) else result.confirm()
                    jsDialog = null
                }) { Text("确定") }
            },
            dismissButton = {
                if (dialog.confirm) TextButton(onClick = { dialog.result.cancel(); jsDialog = null }) { Text("取消") }
            },
        )
    }

    pendingSsl?.let { ssl ->
        AlertDialog(
            onDismissRequest = { ssl.handler.cancel(); pendingSsl = null },
            containerColor = chromeBg,
            title = { Text("证书错误") },
            text = {
                Column {
                    Text(ssl.host, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(ssl.detail, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text("继续访问可能有安全风险，确定继续吗？", fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    allowedSslHosts.add(ssl.host)
                    ssl.handler.proceed()
                    pendingSsl = null
                }) { Text("继续访问") }
            },
            dismissButton = {
                TextButton(onClick = { ssl.handler.cancel(); pendingSsl = null }) { Text("取消") }
            },
        )
    }

    pendingAuth?.let { auth ->
        AlertDialog(
            onDismissRequest = { auth.handler.cancel(); pendingAuth = null },
            containerColor = chromeBg,
            title = { Text("需要登录") },
            text = {
                Column {
                    Text(
                        listOf(auth.host, auth.realm).filter { it.isNotBlank() }.joinToString("  "),
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = authUser,
                        onValueChange = { authUser = it },
                        label = { Text("用户名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = authPass,
                        onValueChange = { authPass = it },
                        label = { Text("密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    authCache[auth.host + "|" + auth.realm] = authUser to authPass
                    auth.handler.proceed(authUser, authPass)
                    pendingAuth = null
                }) { Text("登录") }
            },
            dismissButton = {
                TextButton(onClick = { auth.handler.cancel(); pendingAuth = null }) { Text("取消") }
            },
        )
    }

    popupWebView?.let { popup ->
        Dialog(
            onDismissRequest = { popupWebView = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            WebviewImmersiveMode((LocalView.current.parent as? DialogWindowProvider)?.window, fullscreen)
            Box(Modifier.fillMaxSize().background(scheme.background)) {
                BackHandler {
                    when {
                        fullscreen -> fullscreen = false
                        popup.canGoBack() -> popup.goBack()
                        else -> popupWebView = null
                    }
                }
                Column(
                    Modifier.fillMaxSize()
                        .then(if (fullscreen) Modifier.displayCutoutPadding() else Modifier.statusBarsPadding().navigationBarsPadding())
                        .imePadding(),
                ) {
                    if (!fullscreen) {
                        Surface(color = chromeBg, tonalElevation = 0.dp) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = popupTitle.ifBlank { "新窗口" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { enterFullscreen() }) {
                                    Icon(Icons.Rounded.Fullscreen, "进入全屏", tint = chromeFg)
                                }
                                IconButton(onClick = { popupWebView = null }) {
                                    Icon(Icons.Rounded.Close, "关闭", tint = scheme.onSurface)
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        AndroidView(
                            factory = { popup },
                            onRelease = { view ->
                                runCatching { view.stopLoading() }
                                runCatching { view.destroy() }
                                if (popupWebView === view) popupWebView = null
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (fullscreen) {
                            WebviewFloatingControls(
                                onBack = { popup.goBack() },
                                onForward = { popup.goForward() },
                                canGoBack = popupCanGoBack,
                                canGoForward = popupCanGoForward,
                                onReload = { popup.reload() },
                                onExitFullscreen = { fullscreen = false },
                                onClose = { popupWebView = null },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConsole) {
        AlertDialog(
            onDismissRequest = { showConsole = false },
            containerColor = chromeBg,
            title = { Text("诊断信息", color = scheme.onSurface) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text("WebView：$webViewVersion（$webViewPackage）", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Text("安装：$installInfo", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Text("URL：$currentUrl", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Text("缩放：$densityInfo", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Text(
                        "UA：${if (desktopMode) "桌面版" else "移动版"}，内置依赖：${if (useBundledLibs) "开" else "关"}",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (consoleLines.isEmpty()) {
                        Text("暂无控制台输出", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    } else {
                        consoleLines.forEach { line ->
                            Text(line, fontSize = 11.sp, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showConsole = false }) { Text("关闭") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val text = consoleLines.joinToString("\n")
                    clipboard.setText(AnnotatedString("$webViewVersion\n$currentUrl\n$text"))
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                }) { Text("复制") }
            },
        )
    }
}

@Composable
private fun MenuRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
    }
}

@Composable
private fun MenuToggleRow(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

private fun parseWebViewVersion(userAgent: String?): String {
    val ua = userAgent.orEmpty()
    val chrome = Regex("Chrome/(\\d+)").find(ua)?.groupValues?.getOrNull(1)?.toIntOrNull()
    return when {
        chrome == null -> "未知（可能过旧）"
        chrome < 80 -> "Chrome $chrome（过旧，配置中心可能无法渲染）"
        else -> "Chrome $chrome"
    }
}

private suspend fun pageProbe(view: WebView): Pair<Int, Boolean> =
    suspendCancellableCoroutine { cont ->
        val js = "(function(){try{var b=document.body;" +
            "var root=document.querySelector('#root,#app,.ant-app');" +
            "var t=b?((b.innerText||'').trim().length):0;" +
            "var m=b?b.querySelectorAll('img,canvas,video,iframe,svg').length:0;" +
            "var empty=root?((root.innerText||'').trim().length===0):false;" +
            "return (t+m*20)+':'+(empty?1:0)}catch(e){return '0:0'}})()"
        view.evaluateJavascript(js) { value ->
            val parts = value?.trim('"')?.split(':')
            val text = parts?.getOrNull(0)?.toIntOrNull() ?: 0
            val empty = parts?.getOrNull(1) == "1"
            if (cont.isActive) cont.resume(text to empty)
        }
    }

/**
 * AndroidAutoSize 会把应用 density 改成 360dp 设计宽度；
 * WebView 如果跟着用，CSS 视口会变窄（字更大、布局少一截）。
 * 浏览器页固定用设备原始密度。
 */
private class BrowserDensityContext(base: Context, private val resources: Resources) :
    ContextWrapper(base) {
    override fun getResources(): Resources = resources
}

private fun browserContext(base: Context): Context {
    val natural = Resources.getSystem().displayMetrics.density
    val current = base.resources.displayMetrics.density
    if (abs(natural - current) < 0.01f) return base
    val config = Configuration(base.resources.configuration)
    config.densityDpi = (natural * 160f).roundToInt()
    val adjusted = base.createConfigurationContext(config)
    return BrowserDensityContext(base, adjusted.resources)
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
