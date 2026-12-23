package com.github.tvbox.osc.mobile.ui.home.diy

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.data.ListDisplayStyle
import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import com.github.tvbox.osc.mobile.ui.adaptive.windowLayout
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwAppearance
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwBarIcons
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwDemoData
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwDevice
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwLevel
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwLint
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwMatch
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwMatchMode
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwOrientation
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwRuleText
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwTheme
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeRule
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeStore
import com.github.tvbox.osc.mobile.ui.settings.SettingsBlock
import com.github.tvbox.osc.mobile.ui.settings.SettingsChoices
import com.github.tvbox.osc.mobile.ui.settings.SettingsEmpty
import com.github.tvbox.osc.mobile.ui.settings.SettingsFootnote
import com.github.tvbox.osc.mobile.ui.settings.SettingsGroup
import com.github.tvbox.osc.mobile.ui.settings.SettingsNotice
import com.github.tvbox.osc.mobile.ui.settings.SettingsPrimaryButton
import com.github.tvbox.osc.mobile.ui.settings.SettingsRow
import com.github.tvbox.osc.mobile.ui.settings.SettingsSecondaryButton
import com.github.tvbox.osc.mobile.ui.settings.SettingsSurface
import com.github.tvbox.osc.mobile.ui.settings.SettingsSwitchRow
import com.github.tvbox.osc.mobile.ui.settings.SettingsTextField
import com.github.tvbox.osc.mobile.ui.settings.SettingsTint
import com.github.tvbox.osc.mobile.ui.settings.SettingsTopBar
import com.github.tvbox.osc.mobile.ui.settings.SettingsTopIcon
import com.github.tvbox.osc.mobile.ui.settings.settingsAccent

/**
 * 单套主题的设置：启用开关、生效范围（接口/站源/分类 × 全部/仅限/排除）、环境条件（层级/方向/设备/深浅色）、
 * 时段与星期、显示选项、语法检查、源码与文件操作。改动即时保存。
 * 平板横屏左右分栏：左边固定预览，右边设置；手机上下排列。
 */
@Composable
fun DiyDetailPage(
    themeId: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onPreview: (String) -> Unit,
    onOpenTheme: (String) -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val themes = rememberThemes()
    val theme = themes.firstOrNull { it.id == themeId }
    if (theme == null) {
        Column(Modifier.fillMaxSize().horizontalSafePadding()) {
            SettingsTopBar("主题", onBack)
            SettingsEmpty(Icons.Rounded.ErrorOutline, "主题不存在", detail = "可能已被删除或外部文件被移走。")
        }
        return
    }
    val revision by RfwThemeStore.revision.collectAsState()
    val rules = remember(revision) { RfwThemeStore.rules() }
    val index = rules.indexOfFirst { it.themeId == themeId }
    val rule = rules.getOrNull(index) ?: RfwThemeRule(themeId, enabled = false)
    val env = rememberDiyEnv()
    val active = remember(revision, env) { RfwThemeStore.resolve(context, env) }
    val update: (RfwThemeRule) -> Unit = { RfwThemeStore.upsertRule(it) }
    val lint by rememberLint(theme.source)

    var renaming by remember { mutableStateOf(false) }
    var noting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) DiyActions.toast(context, if (DiyActions.writeUri(context, uri, theme.source)) "已导出" else "导出失败")
    }
    val duplicate: () -> Unit = {
        val copy = RfwThemeStore.createUserTheme(context, theme.name + " 副本", theme.source, theme.description)
        RfwThemeStore.rule(themeId)?.let { RfwThemeStore.upsertRule(it.copy(themeId = copy.id, enabled = false)) }
        DiyActions.toast(context, "已复制为「${copy.name}」")
        onOpenTheme(copy.id)
    }

    val layout = windowLayout()
    val split = layout.widthDp >= 840 || (layout.landscape && layout.widthDp >= 700)

    Column(Modifier.fillMaxSize().horizontalSafePadding()) {
        SettingsTopBar(theme.name, onBack) {
            SettingsTopIcon(Icons.Rounded.PlayCircle, "预览") { onPreview(themeId) }
            SettingsTopIcon(if (theme.editable) Icons.Rounded.Edit else Icons.Rounded.Code, "源码") { onEdit(themeId) }
        }
        val settings: @Composable ColumnScope.() -> Unit = {
            if (!split) {
                HeaderCard(theme, lint, onPreview = { onPreview(themeId) }, onEdit = { onEdit(themeId) })
            }
            EnableSection(theme, rule, index, rules, active?.second?.id == themeId, env, { id -> themes.firstOrNull { it.id == id }?.name ?: id }, update)
            ScopeSection(
                title = "接口范围", icon = Icons.Rounded.Api, color = SettingsTint.Indigo,
                match = rule.apis,
                options = { RfwThemeStore.apiOptions().map { it.key to it.name } },
                detail = { url -> url },
                current = env.apiUrl?.takeIf { it.isNotBlank() },
                currentLabel = "当前接口",
                name = RfwThemeStore::apiName,
                hint = "接口是“接口配置”里保存的地址。不同接口下的同名站源也会区分。",
                onChange = { update(rule.copy(apis = it)) },
            )
            ScopeSection(
                title = "站源范围", icon = Icons.Rounded.Storage, color = SettingsTint.Teal,
                match = rule.sites,
                options = { RfwThemeStore.siteOptions().map { it.key to it.name } },
                detail = { key -> key },
                current = env.siteKey,
                currentLabel = "当前站源",
                name = RfwThemeStore::siteName,
                hint = "列表是当前接口的站源，按站源 key 匹配。",
                onChange = { update(rule.copy(sites = it)) },
            )
            CategorySection(rule, onChange = { update(rule.copy(categories = it)) })
            EnvironmentSection(rule, update)
            TimeSection(rule, update)
            DisplaySection(rule, update)
            ThemeSection(
                theme = theme,
                lint = lint,
                onEdit = { onEdit(themeId) },
                onRename = { renaming = true },
                onNote = { noting = true },
                onDuplicate = duplicate,
                onExport = { exportLauncher.launch("${theme.name}.rfwtxt") },
                onShare = { DiyActions.share(context, theme) },
                onReset = { resetting = true },
                onDelete = { deleting = true },
            )
            Spacer(Modifier.height(24.dp))
        }
        if (split) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier
                        .fillMaxHeight()
                        // 先定宽再限宽：之前 widthIn(max) 写在 fillMaxWidth(0.38f) 前面，变成了 420 的 38%（约 160dp），
                        // 左栏挤得描述、语法提示和按钮都显示不全
                        .width((layout.widthDp * 0.34f).dp.coerceIn(300.dp, 420.dp))
                        .padding(start = 16.dp, end = 8.dp, bottom = 16.dp)
                        .navigationBarsPadding(),
                ) {
                    SidePreview(theme, lint, onPreview = { onPreview(themeId) }, onEdit = { onEdit(themeId) })
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(start = 8.dp, end = 16.dp),
                    content = settings,
                )
            }
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp),
                content = settings,
            )
        }
    }

    if (renaming) {
        DiyTextDialog(
            title = "名称与描述",
            initial = theme.name,
            secondLabel = "一句话描述",
            secondInitial = theme.description,
            onDismiss = { renaming = false },
            onConfirm = { name, desc -> RfwThemeStore.rename(theme.id, name, desc); renaming = false },
        )
    }
    if (noting) {
        DiyTextDialog(
            title = "备注",
            initial = rule.note,
            allowEmpty = true,
            placeholder = "例如：给 B 站源用的番剧首页",
            onDismiss = { noting = false },
            onConfirm = { note, _ -> update(rule.copy(note = note.trim())); noting = false },
        )
    }
    if (resetting) {
        DiyConfirmDialog(
            title = "重置生效规则？",
            text = "生效范围、条件、时段、显示选项都会恢复成默认（全部接口 · 全部站源），启用状态保持不变。",
            confirm = "重置",
            onDismiss = { resetting = false },
            onConfirm = { update(RfwThemeRule(themeId, enabled = rule.enabled)); resetting = false },
        )
    }
    if (deleting) {
        DiyConfirmDialog(
            title = "删除「${theme.name}」？",
            text = "主题文件和它的启用规则都会删除，无法恢复。",
            confirm = "删除",
            danger = true,
            onDismiss = { deleting = false },
            onConfirm = { deleting = false; RfwThemeStore.delete(context, themeId); onDeleted() },
        )
    }
}

// ------------------------------------------------------------ 预览卡

@Composable
private fun previewState() = remember { RfwThemeStore.latestHomeState ?: RfwDemoData.state() }

@Composable
private fun HeaderCard(theme: RfwTheme, lint: RfwLint.Report?, onPreview: () -> Unit, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    SettingsSurface(Modifier.padding(top = 4.dp)) {
        Row(Modifier.padding(14.dp)) {
            Box(
                Modifier
                    .width(120.dp)
                    .aspectRatio(400f / 860f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onPreview),
            ) {
                ThemeThumb(theme, Modifier.fillMaxSize(), viewportHeight = 860f, cornerRadius = 14.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(theme.kind.label + "主题", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                Text(theme.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(theme.description.ifBlank { "没有描述" }, fontSize = 13.sp, lineHeight = 18.sp, color = scheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                LintPill(lint)
                Spacer(Modifier.weight(1f, fill = false))
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiyPill("全屏预览", selected = true, onClick = onPreview)
                    DiyPill(if (theme.editable) "编辑源码" else "查看源码", onClick = onEdit)
                }
            }
        }
    }
}

@Composable
private fun SidePreview(theme: RfwTheme, lint: RfwLint.Report?, onPreview: () -> Unit, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val compiled = remember(theme.source) { RfwThemeStore.compile(theme) }
    val state = previewState()
    Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            RfwPreviewFrame(compiled, state, 400f, 860f, Modifier.fillMaxSize(), cornerRadius = 22.dp)
        }
        Spacer(Modifier.height(12.dp))
        // 描述完整显示，不截断；预览框按剩余高度自动缩放
        Text(theme.description.ifBlank { theme.name }, fontSize = 13.sp, lineHeight = 19.sp, color = scheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        LintPill(lint)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsPrimaryButton("全屏预览", onPreview, Modifier.weight(1f))
            SettingsSecondaryButton(if (theme.editable) "编辑源码" else "查看源码", onEdit, Modifier.weight(1f), icon = Icons.Rounded.Code)
        }
    }
}

@Composable
private fun LintPill(lint: RfwLint.Report?) {
    val scheme = MaterialTheme.colorScheme
    val (color, icon, text) = when {
        lint == null -> Triple(scheme.onSurfaceVariant, Icons.Rounded.Info, "正在检查语法…")
        !lint.ok -> Triple(scheme.error, Icons.Rounded.ErrorOutline, lint.summary)
        lint.warnings.isNotEmpty() -> Triple(SettingsTint.Amber, Icons.Rounded.WarningAmber, lint.summary)
        else -> Triple(SettingsTint.Green, Icons.Rounded.CheckCircle, "语法有效 · ${lint.widgets} 个组件 · ${lint.scenarios} 个场景通过")
    }
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, color = color, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ------------------------------------------------------------ 启用

@Composable
private fun EnableSection(
    theme: RfwTheme,
    rule: RfwThemeRule,
    index: Int,
    rules: List<RfwThemeRule>,
    live: Boolean,
    env: com.github.tvbox.osc.mobile.ui.home.rfw.RfwContext,
    themeName: (String) -> String,
    update: (RfwThemeRule) -> Unit,
) {
    val shadow = if (index >= 0) RfwThemeStore.shadowedBy(rules, index) else null
    val misses = remember(rule, env) { rule.misses(env, RfwThemeStore::apiName, RfwThemeStore::siteName) }
    val masterOff = !RfwThemeStore.enabled()
    SettingsGroup("启用") {
        SettingsSwitchRow(
            title = "启用这套主题",
            subtitle = RfwRuleText.summary(rule, RfwThemeStore::apiName, RfwThemeStore::siteName) + if (rule.note.isNotBlank()) "\n备注：${rule.note}" else "",
            checked = rule.enabled,
            onCheckedChange = { update(rule.copy(enabled = it)) },
            divider = index >= 0,
        )
        if (index >= 0) {
            SettingsRow(
                title = "优先级",
                subtitle = "多套命中时靠前优先",
                value = "第 ${index + 1} / ${rules.size} 位",
                divider = false,
                trailing = {
                    IconButton(onClick = { RfwThemeStore.moveRule(theme.id, -1) }, enabled = index > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "上移") }
                    IconButton(onClick = { RfwThemeStore.moveRule(theme.id, 1) }, enabled = index < rules.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "下移") }
                },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    when {
        masterOff -> SettingsNotice("首页DIY 总开关已关闭，所有主题都不会生效", action = "打开") { RfwThemeStore.setEnabled(true) }
        shadow != null && rule.enabled -> SettingsNotice("排在前面的「${themeName(shadow.themeId)}」没有任何限制条件，这套主题永远轮不到", action = "移到最前") { RfwThemeStore.moveRule(theme.id, -rules.size) }
        live -> StatusLine(SettingsTint.Green, "正在当前首页生效")
        rule.enabled && misses.isNotEmpty() -> StatusLine(SettingsTint.Amber, "当前环境未命中：" + misses.joinToString("；"))
        rule.enabled -> StatusLine(SettingsTint.Amber, "条件满足，但被优先级更高的主题占用")
    }
}

@Composable
private fun StatusLine(color: Color, text: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        DiyDot(color)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------ 范围

private val modeOptions = listOf(RfwMatchMode.All to "全部", RfwMatchMode.Only to "仅限所选", RfwMatchMode.Except to "排除所选")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScopeSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    match: RfwMatch,
    options: () -> List<Pair<String, String>>,
    detail: (String) -> String?,
    current: String?,
    currentLabel: String,
    name: (String) -> String,
    hint: String,
    onChange: (RfwMatch) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    SettingsGroup(title, footer = hint) {
        SettingsBlock(divider = match.mode != RfwMatchMode.All) {
            DiySegmented(modeOptions, match.mode, onSelect = { onChange(match.copy(mode = it)) }, Modifier.fillMaxWidth())
            if (current != null) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiyPill("仅$currentLabel", selected = match.mode == RfwMatchMode.Only && match.keys == setOf(current), onClick = {
                        onChange(RfwMatch(RfwMatchMode.Only, setOf(current)))
                    })
                    DiyPill("排除$currentLabel", selected = match.mode == RfwMatchMode.Except && match.keys == setOf(current), color = MaterialTheme.colorScheme.error, onClick = {
                        onChange(RfwMatch(RfwMatchMode.Except, setOf(current)))
                    })
                }
            }
        }
        if (match.mode != RfwMatchMode.All) {
            SettingsRow(
                title = if (match.mode == RfwMatchMode.Only) "只在这些里生效" else "在这些里不生效",
                icon = icon,
                iconColor = color,
                value = if (match.keys.isEmpty()) "未选择" else "${match.keys.size} 项",
                onClick = { picking = true },
                divider = match.keys.isNotEmpty(),
            )
            if (match.keys.isNotEmpty()) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    match.keys.forEach { key -> RemovableChip(name(key)) { onChange(match.copy(keys = match.keys - key)) } }
                }
            }
            if (match.mode == RfwMatchMode.Only && match.keys.isEmpty()) {
                Text(
                    "还没有选择，这套主题目前在哪都不会生效",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
            }
        }
    }
    if (picking) {
        DiyMultiPicker(
            title = title,
            options = remember { options() },
            initial = match.keys,
            hint = if (match.mode == RfwMatchMode.Only) "勾选的才使用这套主题" else "勾选的不使用这套主题",
            detail = detail,
            onDismiss = { picking = false },
            onConfirm = { onChange(match.copy(keys = it)); picking = false },
        )
    }
}

@Composable
private fun RemovableChip(text: String, onRemove: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(settingsAccent().copy(alpha = 0.12f))
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 12.sp, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(999.dp)).clickable(onClick = onRemove), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "移除", tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorySection(rule: RfwThemeRule, onChange: (RfwMatch) -> Unit) {
    val match = rule.categories
    var input by remember { mutableStateOf("") }
    val suggestions = remember { RfwThemeStore.latestHomeState?.classes?.map { it.name }.orEmpty().ifEmpty { listOf("精选", "电影", "剧集", "动漫", "综艺") } }
    SettingsGroup("分类范围", footer = "按分类名包含匹配，例如“动漫”也能命中“国产动漫”。切换分类时首页会随之换主题。") {
        SettingsBlock(divider = match.mode != RfwMatchMode.All) {
            DiySegmented(modeOptions, match.mode, onSelect = { onChange(match.copy(mode = it)) }, Modifier.fillMaxWidth())
        }
        if (match.mode != RfwMatchMode.All) {
            SettingsBlock(divider = false) {
                if (match.keys.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        match.keys.forEach { key -> RemovableChip(key) { onChange(match.copy(keys = match.keys - key)) } }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                SettingsTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = "输入分类关键词后回车",
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    trailingIcon = {
                        if (input.isNotBlank()) {
                            Text("添加", color = settingsAccent(), fontSize = 13.sp, modifier = Modifier.clickable {
                                onChange(match.copy(keys = match.keys + input.trim()))
                                input = ""
                            }.padding(12.dp))
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.filter { it !in match.keys }.take(12).forEach { s ->
                        DiyPill("+ $s", onClick = { onChange(match.copy(keys = match.keys + s)) })
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------ 环境

@Composable
private fun EnvironmentSection(rule: RfwThemeRule, update: (RfwThemeRule) -> Unit) {
    SettingsGroup("环境条件", footer = "条件都满足时才生效。可以给同一个站源分别配横屏、竖屏或深浅色两套主题。") {
        ChoiceBlock("浏览层级", RfwLevel.entries.map { it to it.label }, rule.level) { update(rule.copy(level = it)) }
        ChoiceBlock("屏幕方向", RfwOrientation.entries.map { it to it.label }, rule.orientation) { update(rule.copy(orientation = it)) }
        ChoiceBlock("设备类型", RfwDevice.entries.map { it to it.label }, rule.device) { update(rule.copy(device = it)) }
        ChoiceBlock("深浅色", RfwAppearance.entries.map { it to it.label }, rule.appearance, divider = false) { update(rule.copy(appearance = it)) }
    }
}

@Composable
private fun <T> ChoiceBlock(title: String, options: List<Pair<T, String>>, selected: T, divider: Boolean = true, columns: Int = options.size, onSelect: (T) -> Unit) {
    SettingsBlock(title = title, divider = divider) {
        SettingsChoices(options, selected, onSelect, columns = columns)
    }
}

// ------------------------------------------------------------ 时段

@Composable
private fun TimeSection(rule: RfwThemeRule, update: (RfwThemeRule) -> Unit) {
    var editing by remember { mutableStateOf<Int?>(null) } // 0 开始 1 结束
    SettingsGroup("时段与日期", footer = "结束早于开始表示跨零点，例如 22:00 → 06:00。") {
        SettingsSwitchRow(
            title = "只在指定时段生效",
            icon = Icons.Rounded.Schedule,
            iconColor = SettingsTint.Orange,
            subtitle = if (rule.hasTime) "${RfwRuleText.time(rule.timeStart!!)} – ${RfwRuleText.time(rule.timeEnd!!)}" else "全天",
            checked = rule.hasTime,
            onCheckedChange = { on -> update(if (on) rule.copy(timeStart = 22 * 60, timeEnd = 6 * 60) else rule.copy(timeStart = null, timeEnd = null)) },
        )
        if (rule.hasTime) {
            SettingsRow("开始", value = RfwRuleText.time(rule.timeStart!!), onClick = { editing = 0 })
            SettingsRow("结束", value = RfwRuleText.time(rule.timeEnd!!), onClick = { editing = 1 })
            SettingsBlock(title = "快捷", divider = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiyPill("夜间 22:00–06:00", selected = rule.timeStart == 1320 && rule.timeEnd == 360, onClick = { update(rule.copy(timeStart = 1320, timeEnd = 360)) })
                    DiyPill("白天 07:00–19:00", selected = rule.timeStart == 420 && rule.timeEnd == 1140, onClick = { update(rule.copy(timeStart = 420, timeEnd = 1140)) })
                }
            }
        }
        SettingsBlock(title = "星期", hint = RfwRuleText.weekdays(rule.weekdays), divider = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..7).forEach { day ->
                    val on = day in rule.weekdays
                    Box(
                        Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (on) settingsAccent() else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                            .clickable { update(rule.copy(weekdays = if (on) rule.weekdays - day else rule.weekdays + day)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            RfwRuleText.weekday(day),
                            fontSize = 13.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiyPill("每天", selected = rule.weekdays.isEmpty(), onClick = { update(rule.copy(weekdays = emptySet())) })
                DiyPill("工作日", selected = rule.weekdays == setOf(1, 2, 3, 4, 5), onClick = { update(rule.copy(weekdays = setOf(1, 2, 3, 4, 5))) })
                DiyPill("周末", selected = rule.weekdays == setOf(6, 7), onClick = { update(rule.copy(weekdays = setOf(6, 7))) })
            }
        }
    }
    editing?.let { which ->
        DiyTimeDialog(
            title = if (which == 0) "开始时间" else "结束时间",
            minutes = if (which == 0) rule.timeStart ?: 0 else rule.timeEnd ?: 0,
            onDismiss = { editing = null },
            onConfirm = { m -> update(if (which == 0) rule.copy(timeStart = m) else rule.copy(timeEnd = m)); editing = null },
        )
    }
}

// ------------------------------------------------------------ 显示

@Composable
private fun DisplaySection(rule: RfwThemeRule, update: (RfwThemeRule) -> Unit) {
    val styles = listOf<Pair<String?, String>>(null to "跟随") + ListDisplayStyle.entries.map { it.key to it.toastLabel }
    SettingsGroup("显示", footer = "锁定后首页的“切换样式”按钮不再生效，适合只为某一种排版设计的主题。") {
        ChoiceBlock("锁定显示样式", styles, rule.lockedStyle, columns = 4) { update(rule.copy(lockedStyle = it)) }
        ChoiceBlock("状态栏图标", RfwBarIcons.entries.map { it to it.label }, rule.barIcons, divider = false) { update(rule.copy(barIcons = it)) }
    }
}

// ------------------------------------------------------------ 主题文件

@Composable
private fun ThemeSection(
    theme: RfwTheme,
    lint: RfwLint.Report?,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onNote: () -> Unit,
    onDuplicate: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onReset: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    SettingsGroup("主题") {
        SettingsRow(
            title = "语法检查",
            icon = if (lint?.ok == false) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
            iconColor = when {
                lint == null -> SettingsTint.Gray
                !lint.ok -> SettingsTint.Red
                lint.warnings.isNotEmpty() -> SettingsTint.Amber
                else -> SettingsTint.Green
            },
            subtitle = lint?.let { "${it.lines} 行 · ${it.widgets} 个组件 · ${it.scenarios} 个渲染场景" } ?: "检查中…",
            value = lint?.summary ?: "",
            onClick = { expanded = !expanded },
        )
        if (expanded && lint != null) {
            IssueList(lint.issues.take(30), onOpen = { onEdit() })
            SettingsDivider()
        }
        if (theme.editable) {
            SettingsRow("名称与描述", icon = Icons.Rounded.Edit, iconColor = SettingsTint.Blue, value = theme.name, onClick = onRename)
        }
        SettingsRow("备注", icon = Icons.Rounded.Notes, iconColor = SettingsTint.Slate, onClick = onNote)
        SettingsRow(if (theme.editable) "编辑源码" else "查看源码", subtitle = if (theme.editable) null else "内置主题修改后会另存为“我的主题”", icon = Icons.Rounded.Code, iconColor = SettingsTint.Purple, onClick = onEdit)
        SettingsRow("复制为我的主题", icon = Icons.Rounded.ContentCopy, iconColor = SettingsTint.Cyan, onClick = onDuplicate)
        SettingsRow("导出为文件", icon = Icons.Rounded.FileDownload, iconColor = SettingsTint.Green, onClick = onExport)
        SettingsRow("分享源码", icon = Icons.Rounded.Share, iconColor = SettingsTint.Pink, onClick = onShare)
        SettingsRow("重置生效规则", icon = Icons.Rounded.RestartAlt, iconColor = SettingsTint.Orange, onClick = onReset, divider = theme.editable)
        if (theme.editable) {
            SettingsRow("删除主题", icon = Icons.Rounded.Delete, iconColor = SettingsTint.Red, titleColor = scheme.error, onClick = onDelete, divider = false)
        }
    }
}

@Composable
fun IssueList(issues: List<RfwLint.Issue>, onOpen: (RfwLint.Issue) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    if (issues.isEmpty()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, null, tint = SettingsTint.Green, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("没有发现问题", fontSize = 13.sp, color = scheme.onSurfaceVariant)
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        issues.forEach { issue ->
            val color = when (issue.level) {
                RfwLint.Level.Error -> scheme.error
                RfwLint.Level.Warning -> SettingsTint.Amber
                RfwLint.Level.Info -> scheme.onSurfaceVariant
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(issue) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Icon(
                    when (issue.level) {
                        RfwLint.Level.Error -> Icons.Rounded.ErrorOutline
                        RfwLint.Level.Warning -> Icons.Rounded.WarningAmber
                        RfwLint.Level.Info -> Icons.Rounded.Info
                    },
                    null, tint = color, modifier = Modifier.size(17.dp).padding(top = 1.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(issue.message, fontSize = 13.sp, lineHeight = 18.sp, color = scheme.onSurface)
                    issue.hint?.let { Text(it, fontSize = 12.sp, lineHeight = 16.sp, color = scheme.onSurfaceVariant) }
                }
                Text("第 ${issue.line} 行", fontSize = 11.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, top = 2.dp))
            }
        }
    }
}

@Composable
private fun SettingsDivider() = com.github.tvbox.osc.mobile.ui.settings.SettingsDivider(inset = false)
