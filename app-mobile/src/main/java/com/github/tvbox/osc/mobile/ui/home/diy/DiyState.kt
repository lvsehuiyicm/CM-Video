package com.github.tvbox.osc.mobile.ui.home.diy

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.mobile.ui.adaptive.windowLayout
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwContext
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwLint
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwTheme
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** DIY 页看到的“当前环境”：与首页判断主题用的是同一套字段 */
@Composable
fun rememberDiyEnv(): RfwContext {
    val layout = windowLayout()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val revision by RfwThemeStore.revision.collectAsState()
    return remember(layout, dark, revision) {
        val state = RfwThemeStore.latestHomeState
        val site = state?.sourceKey?.takeIf { it.isNotBlank() }
            ?: runCatching { ApiConfig.get().homeSourceBean?.key }.getOrNull()
        RfwContext(
            apiUrl = RfwThemeStore.currentApiUrl(),
            siteKey = site,
            categoryName = state?.classes?.firstOrNull { it.id == state.selectedTypeId }?.name,
            inFolder = state?.canGoBack == true,
            landscape = layout.landscape,
            tablet = minOf(layout.widthDp, layout.heightDp) >= 600,
            dark = dark,
        )
    }
}

/** 主题列表与规则：订阅仓库版本号，任何地方改了都会刷新 */
@Composable
fun rememberThemes(): List<RfwTheme> {
    val context = LocalContext.current
    val revision by RfwThemeStore.revision.collectAsState()
    return remember(revision) { RfwThemeStore.list(context) }
}

object DiyLintCache {
    private val cache = HashMap<Int, RfwLint.Report>()

    fun get(source: String, scenarios: Boolean): RfwLint.Report? = synchronized(cache) { cache[key(source, scenarios)] }

    fun put(source: String, scenarios: Boolean, report: RfwLint.Report) = synchronized(cache) { cache[key(source, scenarios)] = report }

    private fun key(source: String, scenarios: Boolean) = source.hashCode() * 31 + if (scenarios) 1 else 0
}

/** 后台跑语法检查，结果按源码缓存 */
@Composable
fun rememberLint(source: String, scenarios: Boolean = true): State<RfwLint.Report?> =
    produceState(DiyLintCache.get(source, scenarios), source, scenarios) {
        if (value != null) return@produceState
        // 让开页面转场，检查（要实际渲染几十个场景）不和动画抢 CPU
        kotlinx.coroutines.delay(320)
        val report = withContext(Dispatchers.Default) { RfwLint.check(source, scenarios) }
        DiyLintCache.put(source, scenarios, report)
        value = report
    }

fun diyEnvLabels(env: RfwContext): List<String> = listOfNotNull(
    env.apiUrl?.takeIf { it.isNotBlank() }?.let { "接口 · " + RfwThemeStore.apiName(it) },
    env.siteKey?.let { "站源 · " + RfwThemeStore.siteName(it) },
    env.categoryName?.let { "分类 · $it" },
    if (env.landscape) "横屏" else "竖屏",
    if (env.tablet) "平板" else "手机",
    if (env.dark) "深色" else "浅色",
)
