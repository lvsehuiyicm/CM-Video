package com.github.tvbox.osc.mobile.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.EpisodeNumber
import com.github.tvbox.osc.mobile.data.EpisodeRule
import com.github.tvbox.osc.mobile.data.EpisodeRules

/** 集号匹配规则：上面是自定义规则（可无限添加），下面是预制规则和自动兜底的说明。 */
@Composable
fun EpisodeRuleSettingScreen(onBack: () -> Unit) {
    var rules by remember { mutableStateOf(EpisodeRules.load()) }
    var editing by remember { mutableStateOf<EpisodeRule?>(null) }
    var editorOpen by remember { mutableStateOf(false) }

    fun save(updated: List<EpisodeRule>) {
        EpisodeRules.save(updated)
        rules = updated
    }

    SettingsPage(
        title = "集号匹配规则",
        onBack = onBack,
        intro = "从集名里认出这是第几集，弹幕匹配靠它。自定义规则排最前，命中就用；没命中再走预制规则，最后还有一步自动清洗兜底。",
    ) {
        SettingsGroup(
            title = "自定义规则",
            footer = "正则用 Java / Kotlin 标准语法（java.util.regex）：括号分组、前后查找、\\d \\s 这些都能用。命中后取第 1 个括号里的内容当集数，没写括号就取整段；保存后立即生效，加之前可以拿一段真实集名试试。",
            action = "添加规则",
            onAction = { editing = null; editorOpen = true },
        ) {
            if (rules.isEmpty()) {
                SettingsBlock(divider = false) {
                    Text(
                        "还没有自定义规则。遇到预制规则认不出的集名，在这里加一条。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            rules.forEachIndexed { index, rule ->
                SettingsRow(
                    title = rule.name,
                    subtitle = rule.pattern,
                    divider = index > 0,
                    onClick = { editing = rule; editorOpen = true },
                    trailing = {
                        IconButton(onClick = { save(rules.filterNot { it.id == rule.id }) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "删除 ${rule.name}")
                        }
                    },
                )
            }
        }

        SettingsGroup(
            title = "预制规则",
            footer = "按这个顺序匹配：先区间，再季集 / EP / 第N集 / N集 / E05；命中的数字要在 1–2000 之间，分辨率、年份这类数字会被跳过。",
        ) {
            EpisodeRules.presets.forEachIndexed { index, rule ->
                SettingsRow(
                    title = rule.name,
                    subtitle = rule.pattern,
                    divider = index > 0,
                )
            }
        }

        SettingsGroup(title = "自动兜底") {
            SettingsBlock(divider = false) {
                Text(
                    "所有规则都没命中时：先整段去掉 [资源大小]、【1080P】、(国粤双语) 这类括号内容，再删掉 4K、1080p、H.264、5.13GB、Mbps、60帧、年份这些数字；然后取开头的编号，开头没有就取最后一个说得通的数字。",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (editorOpen) {
        val original = editing
        var name by remember(original) { mutableStateOf(original?.name.orEmpty()) }
        var pattern by remember(original) { mutableStateOf(original?.pattern.orEmpty()) }
        var sample by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        val preview = remember(pattern, sample) {
            if (pattern.isBlank() || sample.isBlank()) null
            else EpisodeNumber.test(EpisodeRules.create(name, pattern.trim()), sample)
        }
        AlertDialog(
            onDismissRequest = { editorOpen = false },
            title = { Text(if (original == null) "添加集号规则" else "编辑集号规则") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SettingsTextField(name, { name = it }, placeholder = "名称（选填，例如 网盘大小前缀）")
                    Spacer(Modifier.height(10.dp))
                    SettingsTextField(
                        pattern,
                        { pattern = it; error = null },
                        placeholder = """正则，例如 \[[^\]]*]\s*0*(\d{1,4})""",
                    )
                    Spacer(Modifier.height(10.dp))
                    SettingsTextField(sample, { sample = it }, placeholder = "拿一段真实集名试试，例如 [1.4 GB]46.mp4")
                    Text(
                        text = when {
                            preview != null -> "识别为 第${preview}集"
                            sample.isBlank() || pattern.isBlank() -> "填个集名就能预览识别结果"
                            else -> "这条规则没识别出集号"
                        },
                        fontSize = 12.sp,
                        color = if (preview != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    error?.let {
                        Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            dismissButton = { TextButton(onClick = { editorOpen = false }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    val label = name.trim().ifBlank { "自定义规则" }
                    val text = pattern.trim()
                    val invalid = EpisodeRules.errorOf(text)
                    when {
                        invalid != null -> error = invalid
                        else -> {
                            val entry = original?.copy(name = label, pattern = text) ?: EpisodeRules.create(label, text)
                            save(if (original == null) rules + entry else rules.map { if (it.id == entry.id) entry else it })
                            editorOpen = false
                        }
                    }
                }) { Text("保存") }
            },
        )
    }
}
