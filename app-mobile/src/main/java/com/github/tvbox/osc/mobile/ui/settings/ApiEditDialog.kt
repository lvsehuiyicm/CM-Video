package com.github.tvbox.osc.mobile.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.mobile.data.ApiLine

/** 新增接口的种类：在线填链接，本地包选配置文件（直接读原文件）。 */
enum class ApiEditKind { ONLINE, LOCAL_PACKAGE }

/** 新增 / 编辑接口弹窗，对应 T4ApiConfigPage 的 _showConfigDialog */
@Composable
fun ApiEditDialog(
    original: ApiLine?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, url: String) -> Unit,
    kind: ApiEditKind? = null,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var name by remember(original) { mutableStateOf(original?.name.orEmpty()) }
    var url by remember(original) { mutableStateOf(original?.url?.let { com.github.tvbox.osc.mobile.ui.local.LocalConfig.display(it) }.orEmpty()) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var urlError by remember { mutableStateOf<String?>(null) }
    val localConfig = com.github.tvbox.osc.mobile.ui.local.rememberLocalConfigActions("选择点播配置文件") { api, fileName ->
        url = com.github.tvbox.osc.mobile.ui.local.LocalConfig.display(api)
        urlError = null
        if (name.isBlank()) name = fileName
    }

    // 本地包接口：点进来直接打开文件选择器，选完预填名称和原文件路径，确认后添加
    LaunchedEffect(kind) {
        if (kind == ApiEditKind.LOCAL_PACKAGE && original == null) localConfig.choose()
    }

    fun submit() {
        nameError = null // 名字不写自动补全（文件名/域名）
        urlError = if (url.isBlank()) "填写接口链接，或者选择一个本地配置文件" else null
        if (nameError == null && urlError == null) {
            onConfirm(name.trim(), com.github.tvbox.osc.mobile.ui.local.LocalConfig.toStored(url))
        }
    }

    SettingsFormDialog(
        icon = Icons.Rounded.Hub,
        iconColor = SettingsTint.Blue,
        title = when {
            original != null -> "编辑接口"
            kind == ApiEditKind.ONLINE -> "添加在线接口"
            kind == ApiEditKind.LOCAL_PACKAGE -> "添加本地包接口"
            else -> "新增接口"
        },
        subtitle = when (kind) {
            ApiEditKind.ONLINE -> "填写 TVBox 配置链接或 Node.js 接口链接"
            ApiEditKind.LOCAL_PACKAGE -> "选择本地配置文件，直接读原文件及其配套资源"
            null -> "支持 TVBox 配置链接、Node.js 接口和本地配置包"
        },
        confirmText = if (original == null) "添加" else "保存",
        confirmEnabled = !localConfig.busy,
        onConfirm = ::submit,
        onDismiss = onDismiss,
    ) {
        SettingsFormField(
            label = "线路名称",
            value = name,
            onValueChange = { name = it; nameError = null },
            placeholder = "不写自动补全",
            error = nameError,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
        androidx.compose.foundation.layout.Column {
            SettingsFormField(
                label = if (kind == ApiEditKind.LOCAL_PACKAGE) "文件路径" else "接口链接",
                value = url,
                onValueChange = { url = it; urlError = null },
                placeholder = "https://… 或本地路径",
                error = urlError,
                required = true,
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                trailing = if (url.isEmpty()) null else ({
                    IconButton(onClick = { url = "" }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Cancel, "清空", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
                    }
                }),
            )
            ConfigSourceActions(
                modifier = Modifier.padding(top = 10.dp),
                showPaste = kind != ApiEditKind.LOCAL_PACKAGE,
                showLocal = kind != ApiEditKind.ONLINE,
                localEnabled = !localConfig.busy,
                onPaste = {
                    val text = clipboard.getText()?.text
                    if (text.isNullOrBlank()) {
                        Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
                    } else {
                        url = com.github.tvbox.osc.mobile.ui.local.LocalConfig.display(text.trim())
                        urlError = null
                    }
                },
                onLocal = localConfig.choose,
            )
        }
        SettingsFormHint(
            "本地配置直接读原文件，jar、py 等配套资源从原文件所在目录读取，不复制文件。" +
                "原文件修改后，长按首页左上角可强制刷新。",
            tags = listOf("JSON", "Node.js", "本地文件"),
        )
    }
}
