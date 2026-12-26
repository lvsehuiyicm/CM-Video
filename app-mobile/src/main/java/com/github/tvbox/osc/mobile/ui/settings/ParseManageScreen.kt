package com.github.tvbox.osc.mobile.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.api.ApiConfig
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 设置 → 解析管理：导入自己的解析，和内置/接口解析一起进竞速池挑最清。 */
@Composable
fun ParseManageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var userParsers by remember { mutableStateOf(UserParsers.load()) }
    var disabled by remember { mutableStateOf(UserParsers.disabledKeys()) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    // null 自动识别、0 网页、1 JSON
    var typeChoice by remember { mutableStateOf<Int?>(null) }
    val testResults = remember { mutableStateMapOf<String, String>() }
    val testing = remember { mutableStateMapOf<String, Boolean>() }

    // 内置 + 接口自带（超级解析是竞速入口本身，不单列）
    val configParsers = remember {
        ApiConfig.get().parseBeanList.orEmpty()
            .filter { it.type in 0..3 }
            .map { Triple(it.name.orEmpty(), it.url.orEmpty(), it.type) }
            .distinctBy { it.first to it.second }
    }

    fun persist(next: List<UserParser>) {
        userParsers = next
        UserParsers.save(next)
    }

    fun test(key: String, parserUrl: String, type: Int) {
        if (testing[key] == true) return
        testing[key] = true
        testResults.remove(key)
        scope.launch {
            testResults[key] = testParser(parserUrl, type)
            testing[key] = false
        }
    }

    SettingsPage(
        title = "解析管理",
        onBack = onBack,
        intro = "自己导入的解析和内置、接口自带的解析一起竞速，挑最清的播。关掉的解析不参与竞速。",
    ) {
        SettingsGroup("添加解析", footer = "粘贴解析地址就行，名字不填自动用域名。类型自动识别，认不准可以自己选。") {
            SettingsBlock(divider = false) {
                SettingsTextField(
                    value = url,
                    onValueChange = { url = it },
                    placeholder = "解析地址，如 https://jx.example.com/?url=",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                Spacer(Modifier.height(10.dp))
                SettingsTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "名字（可不填）",
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TypeChip("自动", typeChoice == null) { typeChoice = null }
                    TypeChip("网页", typeChoice == 0) { typeChoice = 0 }
                    TypeChip("JSON", typeChoice == 1) { typeChoice = 1 }
                }
                Spacer(Modifier.height(12.dp))
                SettingsPrimaryButton(
                    text = "添加",
                    icon = Icons.Rounded.Add,
                    enabled = url.isNotBlank(),
                    onClick = {
                        val normalized = UserParsers.normalizeUrl(url)
                        if (normalized == null) {
                            Toast.makeText(context, "地址不对，要 http 或 https 开头", Toast.LENGTH_SHORT).show()
                            return@SettingsPrimaryButton
                        }
                        if (userParsers.any { it.url == normalized }) {
                            Toast.makeText(context, "这个解析已经添加过了", Toast.LENGTH_SHORT).show()
                            return@SettingsPrimaryButton
                        }
                        persist(userParsers + UserParsers.create(name, normalized, typeChoice))
                        name = ""
                        url = ""
                        typeChoice = null
                        Toast.makeText(context, "已添加，播放时一起竞速", Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }

        SettingsGroup("我导入的", footer = if (userParsers.isEmpty()) "还没有导入的解析，在上面粘贴地址添加。" else null) {
            if (userParsers.isEmpty()) {
                SettingsRow(title = "暂无", subtitle = "导入后会出现在这里", divider = false)
            }
            userParsers.forEachIndexed { index, parser ->
                ParserRow(
                    title = parser.name,
                    subtitle = listOfNotNull(
                        parser.typeLabel(),
                        parser.url,
                        testResults[parser.id],
                    ).joinToString(" · "),
                    enabled = parser.enabled,
                    testing = testing[parser.id] == true,
                    divider = index < userParsers.lastIndex,
                    onToggle = { on ->
                        persist(userParsers.map { if (it.id == parser.id) it.copy(enabled = on) else it })
                    },
                    onTest = { test(parser.id, parser.url, parser.type) },
                    onDelete = {
                        persist(userParsers.filterNot { it.id == parser.id })
                        Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }

        SettingsGroup("内置和接口自带", footer = "内置解析随应用带，接口自带的跟着当前接口走；关掉后不参与竞速，重新打开即可。") {
            if (configParsers.isEmpty()) {
                SettingsRow(title = "暂无", subtitle = "当前接口没有自带解析", divider = false)
            }
            configParsers.forEachIndexed { index, (parserName, parserUrl, type) ->
                val key = UserParsers.keyOf(parserName, parserUrl)
                val builtin = parserName.startsWith("内置解析") || parserUrl.contains("77flv.cc")
                ParserRow(
                    title = parserName.ifBlank { "未命名解析" },
                    subtitle = listOfNotNull(
                        if (builtin) "内置" else "接口自带",
                        if (type == 1) "JSON" else if (type == 0) "网页" else "插件",
                        parserUrl,
                        testResults[key],
                    ).joinToString(" · "),
                    enabled = key !in disabled,
                    testing = testing[key] == true,
                    divider = index < configParsers.lastIndex,
                    onToggle = { on ->
                        UserParsers.setDisabled(key, !on)
                        disabled = UserParsers.disabledKeys()
                    },
                    onTest = { test(key, parserUrl, type) },
                    onDelete = null,
                )
            }
        }
    }
}

@Composable
private fun TypeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(
            label,
            fontSize = 14.sp,
            color = if (selected) settingsAccent() else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (selected) Text(" ✓", fontSize = 14.sp, color = settingsAccent())
    }
}

@Composable
private fun ParserRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    testing: Boolean,
    divider: Boolean,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    SettingsRow(
        title = title,
        subtitle = subtitle,
        enabled = enabled,
        divider = divider,
        trailing = {
            if (testing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = onTest) { Text("测试", fontSize = 13.sp) }
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                colors = settingsSwitchColors(),
            )
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
    )
}

/** 拿一个官源页测：JSON 型看能不能出播放地址，网页型看能不能连通打开。 */
private suspend fun testParser(parserUrl: String, type: Int): String = withContext(Dispatchers.IO) {
    val sample = "https://v.qq.com/x/cover/mzc00200mp8vo7b.html"
    runCatching {
        val target = parserUrl + URLEncoder.encode(sample, "UTF-8")
        val connection = URL(target).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        )
        try {
            val code = connection.responseCode
            val body = runCatching {
                (if (code in 200..399) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText().take(8192) }.orEmpty()
            }.getOrDefault("")
            when {
                code !in 200..399 -> "测试：连不上（HTTP $code）"
                type == 1 -> {
                    val playUrl = runCatching {
                        val json = JSONObject(body)
                        json.optString("url").ifBlank { json.optJSONObject("data")?.optString("url").orEmpty() }
                    }.getOrDefault("")
                    if (playUrl.startsWith("http")) "测试：能出播放地址" else "测试：连通了，没出地址"
                }
                body.contains(".m3u8") || body.contains(".mp4") -> "测试：能出播放地址"
                else -> "测试：连通了"
            }
        } finally {
            connection.disconnect()
        }
    }.getOrElse { "测试：连不上（${it.message ?: "网络错误"}）" }
}
