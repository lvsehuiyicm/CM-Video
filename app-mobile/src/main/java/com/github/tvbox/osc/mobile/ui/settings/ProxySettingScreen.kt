package com.github.tvbox.osc.mobile.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.util.AppProxy
import com.github.tvbox.osc.util.OkGoHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 设置 → 代理：用户自己填的应用代理（http / socks5）+ 旧壳子的代理播放。
 * 地址只存本机私有文件，不进备份、不打日志。
 */
@Composable
fun ProxySettingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(AppProxy.isEnabled()) }
    var url by remember { mutableStateOf(AppProxy.url()) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var proxyPlay by remember { mutableStateOf(AppProxy.isProxyPlayEnabled()) }
    var template by remember { mutableStateOf(AppProxy.proxyPlayTemplate()) }

    fun saveProxy(on: Boolean, raw: String): Boolean {
        val normalized = AppProxy.normalize(raw)
        if (on && normalized.isEmpty()) {
            Toast.makeText(context, "代理地址不对，要 http:// 或 socks5:// 开头带端口", Toast.LENGTH_SHORT).show()
            return false
        }
        AppProxy.set(on, raw)
        enabled = AppProxy.isEnabled()
        return true
    }

    SettingsPage(
        title = "代理",
        onBack = onBack,
        intro = "开了之后源请求、解析、图片和播放都走这个代理；接口自带的代理规则优先，没命中的才走这里。关掉就直连。",
    ) {
        SettingsGroup(
            "应用代理",
            footer = "填 http://主机:端口 或 socks5://主机:端口，带账号密码写成 http://账号:密码@主机:端口。只存这台手机，不进备份。",
        ) {
            SettingsRow(
                title = "使用代理",
                subtitle = testResult ?: if (enabled) "已开启" else "已关闭，直连",
                divider = true,
                trailing = {
                    Switch(
                        checked = enabled,
                        onCheckedChange = { on -> if (!saveProxy(on, url)) enabled = false },
                        colors = settingsSwitchColors(),
                    )
                },
            )
            SettingsBlock(divider = false) {
                SettingsTextField(
                    value = url,
                    onValueChange = { url = it },
                    placeholder = "如 http://127.0.0.1:7890 或 socks5://127.0.0.1:1080",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    visualTransformation = if (url.contains("@")) {
                        PasswordVisualTransformation()
                    } else {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    },
                )
                Spacer(Modifier.height(12.dp))
                SettingsPrimaryButton(
                    text = if (testing) "测试中…" else "保存并测试",
                    enabled = url.isNotBlank() && !testing,
                    loading = testing,
                    onClick = {
                        if (!saveProxy(true, url)) return@SettingsPrimaryButton
                        testing = true
                        testResult = null
                        scope.launch {
                            testResult = testProxy()
                            testing = false
                        }
                    },
                )
            }
        }

        SettingsGroup(
            "代理播放",
            footer = "旧壳子的 unified-proxy 中转：播放直链经源服务端代理，防盗链、统一 headers。需源侧支持，不支持就关掉。模板占位符 {host} {url_b64} {headers_b64} {type}。",
        ) {
            SettingsRow(
                title = "代理播放（unified-proxy 中转）",
                subtitle = if (proxyPlay) "已开启" else "已关闭",
                divider = proxyPlay,
                trailing = {
                    Switch(
                        checked = proxyPlay,
                        onCheckedChange = { on ->
                            proxyPlay = on
                            AppProxy.setProxyPlay(on, template)
                        },
                        colors = settingsSwitchColors(),
                    )
                },
            )
            if (proxyPlay) {
                SettingsBlock(divider = false) {
                    SettingsTextField(
                        value = template,
                        onValueChange = { template = it },
                        placeholder = "代理模板",
                        singleLine = false,
                    )
                    Spacer(Modifier.height(12.dp))
                    SettingsPrimaryButton(
                        text = "保存模板",
                        enabled = template.isNotBlank(),
                        onClick = {
                            AppProxy.setProxyPlay(true, template)
                            template = AppProxy.proxyPlayTemplate()
                            Toast.makeText(context, "模板已保存，下次播放生效", Toast.LENGTH_SHORT).show()
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    SettingsSecondaryButton(
                        text = "恢复默认模板",
                        onClick = {
                            template = AppProxy.DEFAULT_PROXY_PLAY_TEMPLATE
                            AppProxy.setProxyPlay(true, template)
                            Toast.makeText(context, "已恢复默认模板", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        }
    }
}

/** 经当前代理请求一个连通性地址，能通说明代理可用；不记录代理地址。 */
private suspend fun testProxy(): String = withContext(Dispatchers.IO) {
    runCatching {
        val base = OkGoHelper.getDefaultClient()
            ?: return@withContext "测试：还没准备好，稍后再试"
        val client = base.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url("https://www.baidu.com/favicon.ico")
            .header("User-Agent", "Mozilla/5.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.isSuccessful || response.code() in 300..499) {
                "测试：代理能通"
            } else {
                "测试：代理不通（HTTP ${response.code()}）"
            }
        }
    }.getOrElse { "测试：代理不通（${it.javaClass.simpleName}）" }
}
