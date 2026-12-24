package com.github.tvbox.osc.mobile.ui.home.diy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.mobile.ui.adaptive.horizontalSafePadding
import com.github.tvbox.osc.mobile.ui.adaptive.windowLayout
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwCompiledTheme
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwElement
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwLint
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeStore
import com.github.tvbox.osc.mobile.ui.settings.SettingsTextField
import com.github.tvbox.osc.mobile.ui.settings.SettingsTint
import com.github.tvbox.osc.mobile.ui.settings.SettingsTopAction
import com.github.tvbox.osc.mobile.ui.settings.SettingsTopBar
import com.github.tvbox.osc.mobile.ui.settings.settingsAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class EditorTab(val label: String) { Code("源码"), Preview("预览"), Check("检查") }

/** 撤销栈：连续输入合并成一步，最多 200 步 */
private class EditHistory(initial: TextFieldValue) {
    private val undo = ArrayList<TextFieldValue>()
    private val redo = ArrayList<TextFieldValue>()
    private var last = initial
    private var lastAt = 0L

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun record(next: TextFieldValue) {
        if (next.text == last.text) {
            last = next
            return
        }
        val now = System.currentTimeMillis()
        val small = kotlin.math.abs(next.text.length - last.text.length) <= 1
        if (!(small && now - lastAt < 900 && undo.isNotEmpty())) {
            undo += last
            if (undo.size > 200) undo.removeAt(0)
        }
        redo.clear()
        last = next
        lastAt = now
    }

    fun undo(current: TextFieldValue): TextFieldValue? {
        val prev = undo.removeLastOrNull() ?: return null
        redo += current
        last = prev
        lastAt = 0
        return prev
    }

    fun redo(current: TextFieldValue): TextFieldValue? {
        val next = redo.removeLastOrNull() ?: return null
        undo += current
        last = next
        lastAt = 0
        return next
    }
}

private val SNIPPETS = listOf(
    "Container" to "Container(\n  padding: [ 12.0, 8.0 ],\n  decoration: { type: \"box\", color: 0xFF1E2430, borderRadius: [ { x: 12.0 } ] },\n  child: SizedBoxShrink(),\n)",
    "Text" to "Text(text: args.item.name, maxLines: 1, overflow: \"ellipsis\", style: { color: 0xFFFFFFFF, fontSize: 14.0, fontWeight: \"w600\" })",
    "海报图" to "ClipRRect(borderRadius: [ { x: 10.0 } ], child: T4Image(url: args.item.pic))",
    "点击事件" to "GestureDetector(\n  onTap: event \"openItem\" { index: args.item.index },\n  onLongPress: event \"longPressItem\" { index: args.item.index },\n  child: SizedBoxShrink(),\n)",
    "分类胶囊" to "GestureDetector(onTap: event \"selectType\" { typeId: args.item.typeId }, child: Text(text: args.item.typeName))",
    "switch 分支" to "switch data.home.displayStyle {\n  \"grid\": SizedBoxShrink(),\n  \"list\": SizedBoxShrink(),\n  default: SizedBoxShrink(),\n}",
    "for 循环" to "...for item in data.home.items:\n  Poster(item: item),",
    "渐变" to "gradient: { type: \"linear\", begin: { x: 0.0, y: -1.0 }, end: { x: 0.0, y: 1.0 }, colors: [ 0x00000000, 0xCC000000 ] },",
    "阴影" to "boxShadow: [ { color: 0x55000000, blurRadius: 16.0, offset: { x: 0.0, y: 6.0 } } ],",
    "毛玻璃" to "PeekGlass(blur: 18.0, radius: 16.0, tintColor: 0x33FFFFFF, borderColor: 0x55FFFFFF, child: SizedBoxShrink())",
    "轮播" to "PeekCarousel(\n  autoPlay: true,\n  interval: 4500,\n  viewportFraction: 0.92,\n  activeColor: 0xFFFFFFFF,\n  inactiveColor: 0x66FFFFFF,\n  children: [ ...for item in data.home.home.recommend: Slide(item: item) ],\n)",
    "本地状态" to "// 组件自己的状态：花括号里是初始值，state.xxx 读，set state.xxx = 值 写；写了就会重新渲染\nwidget Panel { open: false } = Column(\n  children: [\n    GestureDetector(\n      onTap: switch state.open { true: set state.open = false, false: set state.open = true },\n      child: Text(text: switch state.open { true: \"收起\", false: \"展开\" }),\n    ),\n    switch state.open { true: Text(text: \"内容\"), false: SizedBoxShrink() },\n  ],\n);",
    "抽屉" to "// 盖住整个界面的抽屉；side 可选 bottom / top / left / right\nPeekDrawer(\n  open: state.drawer,\n  side: \"bottom\",\n  onDismiss: set state.drawer = false,\n  child: Container(\n    padding: [ 20.0 ],\n    decoration: { type: \"box\", color: 0xFFFFFFFF, borderRadius: [ { x: 24.0 }, { x: 24.0 }, { x: 0.0 }, { x: 0.0 } ] },\n    child: GestureDetector(onTap: [ set state.drawer = false, event \"openSearch\" {} ], child: Text(text: \"搜索\")),\n  ),\n)",
    "分区首页" to "// 每个分类一行：分类名（点了进二级页）+ 前 6 部\n...for section in data.home.sections:\n  Column(\n    children: [\n      GestureDetector(onTap: event \"openCategory\" { typeId: section.typeId }, child: Text(text: section.typeName)),\n      SizedBox(\n        height: data.home.metrics.rowHeight,\n        child: ListView(\n          scrollDirection: \"horizontal\",\n          children: [\n            ...for item in section.items:\n              GestureDetector(\n                onTap: event \"openSectionItem\" { typeId: section.typeId, index: item.index },\n                child: SizedBox(width: data.home.metrics.rowCardWidth, child: T4Image(url: item.pic)),\n              ),\n          ],\n        ),\n      ),\n    ],\n  ),",
    "二级分类页" to "// 声明了 widget categoryPage，event \"openCategory\" 就会打开它；返回用 event \"navigateBack\" {}\nwidget categoryPage = Container(\n  color: 0xFFFFFFFF,\n  child: PeekStickyGrid(\n    heroHeight: -1.0,\n    hero: Text(text: data.home.selectedTypeName),\n    pinnedHeight: 0.0,\n    pinnedHeader: SizedBoxShrink(),\n    sectionHeight: 0.0,\n    sectionHeader: SizedBoxShrink(),\n    empty: SizedBoxShrink(),\n    crossAxisCount: data.home.metrics.gridColumns,\n    childAspectRatio: data.home.metrics.gridRatio,\n    children: [ ...for item in data.home.items: T4Image(url: item.pic) ],\n  ),\n);",
    "渐隐大图" to "// 站源大图，底部和左侧渐隐融进沉浸背景，带慢推拉；轮播里配 PeekCarousel(style: \"bleed\")\nT4Image(\n  url: args.item.pic,\n  fit: \"cover\",\n  placeholderColor: 0x00000000,\n  useOldImageOnUrlChange: true,\n  fadeBottom: 0.4,\n  fadeLeft: 0.5,\n  fadeLeftMin: 0.2,\n  drift: true,\n)",
)

private val SYMBOLS = listOf("  ", "{", "}", "[", "]", "(", ")", ":", ",", "\"", ".", ";", "0x")

/**
 * 主题编辑器：语法着色、行号、错误行标记、实时检查、实时预览（保留最后一次有效版本）、
 * 预览检查模式点元素定位源码、查找、撤销重做、代码片段。
 * 平板横屏左右分栏（源码 | 预览/检查），手机用页签切换。
 */
@Composable
fun DiyEditorPage(themeId: String, initialLine: Int, onBack: () -> Unit, onSavedAs: (String) -> Unit) {
    val context = LocalContext.current
    val themes = rememberThemes()
    val theme = themes.firstOrNull { it.id == themeId }
    if (theme == null) {
        Column(Modifier.fillMaxSize().horizontalSafePadding()) { SettingsTopBar("编辑", onBack) }
        return
    }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var saved by rememberSaveable { mutableStateOf(theme.source) }
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(theme.source)) }
    val history = remember { EditHistory(value) }
    var report by remember { mutableStateOf<RfwLint.Report?>(DiyLintCache.get(theme.source, true)) }
    var preview by remember { mutableStateOf<RfwCompiledTheme?>(RfwThemeStore.compile(theme)) }
    var previewStale by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(EditorTab.Code) }
    var finding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var snippetMenu by remember { mutableStateOf(false) }
    var inspect by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf<RfwElement?>(null) }
    var askSaveAs by remember { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    var askBroken by remember { mutableStateOf<(() -> Unit)?>(null) }
    val scroll = rememberScrollState()
    var viewport by remember { mutableStateOf(0) }
    val model = remember { DiyMemory.previewModel(themeId) }
    val dirty = value.text != saved
    // 转场动画（约 260ms）结束后再挂编辑器，进入过程只画轻量骨架
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(280)
        ready = true
    }
    val layout = windowLayout()
    val split = layout.widthDp >= 840 || (layout.landscape && layout.widthDp >= 700)

    // 输入停 450ms 后检查；能解析的版本立即进预览，求值失败的保留上一版
    LaunchedEffect(value.text) {
        delay(450)
        val text = value.text
        val r = withContext(Dispatchers.Default) { RfwLint.check(text) }
        report = r
        DiyLintCache.put(text, true, r)
        if (r.ok) {
            preview = withContext(Dispatchers.Default) { RfwCompiledTheme.compile(theme.copy(source = text)) } ?: preview
            previewStale = false
        } else {
            previewStale = true
        }
    }

    fun change(next: TextFieldValue) {
        history.record(next)
        value = next
    }

    fun jump(line: Int, column: Int = 1) {
        val start = lineStart(value.text, line)
        val pos = (start + column - 1).coerceIn(0, value.text.length)
        value = value.copy(selection = TextRange(pos))
        if (!split) tab = EditorTab.Code
        scope.launch { scroll.scrollToLine(line, density, viewport) }
    }

    fun insert(text: String) {
        val sel = value.selection
        val before = value.text.substring(0, sel.min)
        val indent = before.substringAfterLast('\n').takeWhile { it == ' ' }
        val body = text.replace("\n", "\n$indent")
        val next = before + body + value.text.substring(sel.max)
        change(TextFieldValue(next, TextRange(before.length + body.length)))
    }

    fun find(forward: Boolean) {
        if (query.isEmpty()) return
        val text = value.text
        val from = if (forward) value.selection.max else (value.selection.min - 1).coerceAtLeast(0)
        val idx = if (forward) {
            text.indexOf(query, from, true).takeIf { it >= 0 } ?: text.indexOf(query, 0, true)
        } else {
            text.lastIndexOf(query, from, true).takeIf { it >= 0 } ?: text.lastIndexOf(query, text.length, true)
        }
        if (idx < 0) {
            DiyActions.toast(context, "没有找到「$query」")
            return
        }
        value = value.copy(selection = TextRange(idx, idx + query.length))
        scope.launch { scroll.scrollToLine(lineOf(text, idx), density, viewport) }
    }

    fun guard(action: () -> Unit) {
        val r = report
        if (r != null && !r.parsed) askBroken = action else action()
    }

    fun save() = guard {
        if (theme.editable) {
            RfwThemeStore.saveSource(context, themeId, value.text)
            saved = value.text
            DiyActions.toast(context, "已保存")
        } else {
            askSaveAs = true
        }
    }

    BackHandler(enabled = dirty) { askDiscard = true }

    // 只在第一次进来时跳到指定行；返回编辑器时保持原来的位置
    var jumped by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialLine, viewport) {
        if (!jumped && initialLine > 0 && viewport > 0) {
            jumped = true
            jump(initialLine)
        }
    }

    val errorLines = remember(report) { report?.errors?.map { it.line }?.toSet().orEmpty() }
    val warningLines = remember(report) { report?.warnings?.map { it.line }?.toSet().orEmpty() }
    val cursorLine = remember(value.text, value.selection) { lineOf(value.text, value.selection.start) }
    val cursorColumn = remember(value.text, value.selection) { value.selection.start - lineStart(value.text, cursorLine) + 1 }

    Column(Modifier.fillMaxSize().horizontalSafePadding().imePadding()) {
        SettingsTopBar(theme.name + if (dirty) " ·" else "", onBack = { if (dirty) askDiscard = true else onBack() }) {
            IconButton(onClick = { history.undo(value)?.let { value = it } }, enabled = history.canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, "撤销") }
            IconButton(onClick = { history.redo(value)?.let { value = it } }, enabled = history.canRedo) { Icon(Icons.AutoMirrored.Rounded.Redo, "重做") }
            IconButton(onClick = { finding = !finding }) { Icon(Icons.Rounded.Search, "查找", tint = if (finding) settingsAccent() else MaterialTheme.colorScheme.onSurface) }
            SettingsTopAction(if (theme.editable) "保存" else "另存为", onClick = { save() }, enabled = dirty || !theme.editable)
        }
        if (!split) {
            DiySegmented(
                EditorTab.entries.map { it to it.label },
                tab,
                onSelect = { tab = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                badges = report?.let { r -> if (r.errors.isNotEmpty()) mapOf(EditorTab.Check to "!${r.errors.size}") else if (r.warnings.isNotEmpty()) mapOf(EditorTab.Check to "${r.warnings.size}") else emptyMap() }.orEmpty(),
            )
        }
        if (finding) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingsTextField(query, { query = it }, placeholder = "查找", modifier = Modifier.weight(1f))
                IconButton(onClick = { find(false) }) { Icon(Icons.Rounded.KeyboardArrowUp, "上一个") }
                IconButton(onClick = { find(true) }) { Icon(Icons.Rounded.KeyboardArrowDown, "下一个") }
                IconButton(onClick = { finding = false }) { Icon(Icons.Rounded.Close, "关闭查找") }
            }
        }

        val codePane: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { viewport = it.height }) {
                    if (ready) {
                        RfwCodeEditor(value, ::change, scroll, errorLines, warningLines, Modifier.fillMaxSize())
                    } else {
                        EditorSkeleton()
                    }
                }
                // 符号与片段
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        KeyChip("片段 ▾", accent = true) { snippetMenu = true }
                        DropdownMenu(expanded = snippetMenu, onDismissRequest = { snippetMenu = false }) {
                            SNIPPETS.forEach { (label, text) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = { snippetMenu = false; insert(text) })
                            }
                        }
                    }
                    SYMBOLS.forEach { s -> KeyChip(if (s == "  ") "⇥" else s) { insert(s) } }
                }
                StatusBar(report, cursorLine, cursorColumn, dirty, onJumpFirst = { report?.errors?.firstOrNull()?.let { jump(it.line, it.column) } })
            }
        }
        val previewPane: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                if (previewStale) {
                    Text(
                        "源码有误，预览保留最后一次有效版本",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f)).padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (model.useReal) "实时预览 · 当前首页真实数据" else "实时预览 · 内置演示数据", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    IconButton(onClick = { inspect = !inspect; picked = null }) {
                        Icon(Icons.Rounded.TouchApp, "检查模式", tint = if (inspect) settingsAccent() else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                DiyPreviewWorkspace(
                    compiled = preview,
                    model = model,
                    inspect = inspect,
                    onInspect = { picked = it; if (split) jump(it.line) },
                    picked = picked,
                    onJump = { jump(it) },
                    modifier = Modifier.weight(1f),
                    compact = true,
                )
            }
        }
        val checkPane: @Composable (Modifier) -> Unit = { m ->
            Column(m.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                val r = report
                Text(
                    r?.let { "${it.summary} · ${it.scenarios} 个渲染场景 · 最多 ${it.maxNodes} 个节点" } ?: "正在检查…",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = when {
                        r == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        !r.ok -> MaterialTheme.colorScheme.error
                        r.warnings.isNotEmpty() -> SettingsTint.Amber
                        else -> SettingsTint.Green
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
                if (r != null) IssueList(r.issues) { jump(it.line, it.column) }
                Text(
                    "检查项：语法解析、组件名、参数名与类型（小数参数写整数会被 CM Video 忽略）、事件名、data.home 字段、7 种显示样式 × 有无轮播 × 筛选展开 × 横竖屏的实际求值。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        if (split) {
            var rightTab by rememberSaveable { mutableStateOf(EditorTab.Preview) }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                codePane(Modifier.weight(1.1f).fillMaxHeight())
                VerticalDivider()
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    DiySegmented(
                        listOf(EditorTab.Preview to "预览", EditorTab.Check to "检查"),
                        rightTab,
                        onSelect = { rightTab = it },
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        badges = report?.let { r -> if (r.errors.isNotEmpty()) mapOf(EditorTab.Check to "!${r.errors.size}") else if (r.warnings.isNotEmpty()) mapOf(EditorTab.Check to "${r.warnings.size}") else emptyMap() }.orEmpty(),
                    )
                    if (rightTab == EditorTab.Preview) previewPane(Modifier.weight(1f)) else checkPane(Modifier.weight(1f))
                }
            }
        } else {
            when (tab) {
                EditorTab.Code -> codePane(Modifier.weight(1f).fillMaxWidth())
                EditorTab.Preview -> previewPane(Modifier.weight(1f).fillMaxWidth())
                EditorTab.Check -> checkPane(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }

    if (askSaveAs) {
        DiyTextDialog(
            title = "另存为我的主题",
            initial = theme.name + " 修改版",
            secondLabel = "描述",
            secondInitial = theme.description,
            confirm = "保存",
            onDismiss = { askSaveAs = false },
            onConfirm = { name, desc ->
                askSaveAs = false
                val created = RfwThemeStore.createUserTheme(context, name, value.text, desc)
                RfwThemeStore.rule(themeId)?.let { RfwThemeStore.upsertRule(it.copy(themeId = created.id, enabled = false)) }
                saved = value.text
                DiyActions.toast(context, "已保存为「${created.name}」")
                onSavedAs(created.id)
            },
        )
    }
    if (askDiscard) {
        DiyConfirmDialog(
            title = "放弃修改？",
            text = "还有未保存的修改，离开后会丢失。",
            confirm = "放弃",
            danger = true,
            onDismiss = { askDiscard = false },
            onConfirm = { askDiscard = false; saved = value.text; onBack() },
        )
    }
    askBroken?.let { action ->
        DiyConfirmDialog(
            title = "源码有语法错误",
            text = "保存后这套主题无法渲染，启用它的地方会回落到CM Video 默认首页。仍要保存吗？",
            confirm = "仍要保存",
            onDismiss = { askBroken = null },
            onConfirm = { askBroken = null; action() },
        )
    }
}

/** 编辑器骨架：与编辑器同底色、同行高的几行占位，载入时不闪白 */
@Composable
private fun EditorSkeleton() {
    val p = rememberCodePalette()
    Column(Modifier.fillMaxSize().background(p.background).padding(start = 52.dp, top = 14.dp, end = 24.dp)) {
        listOf(0.42f, 0.7f, 0.55f, 0.82f, 0.36f, 0.64f, 0.5f, 0.76f, 0.3f, 0.6f).forEach { f ->
            Box(Modifier.fillMaxWidth(f).height(9.dp).clip(RoundedCornerShape(4.dp)).background(p.gutterText.copy(alpha = 0.16f)))
            Spacer(Modifier.height(11.dp))
        }
    }
}

@Composable
private fun KeyChip(text: String, accent: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 14.sp,
        fontFamily = if (accent) null else FontFamily.Monospace,
        fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
        color = if (accent) settingsAccent() else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .padding(horizontal = 3.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun StatusBar(report: RfwLint.Report?, line: Int, column: Int, dirty: Boolean, onJumpFirst: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(scheme.surfaceContainerHigh).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (color, text) = when {
            report == null -> scheme.onSurfaceVariant to "检查中…"
            !report.ok -> scheme.error to report.errors.first().let { "第 ${it.line} 行：${it.message}" }
            report.warnings.isNotEmpty() -> SettingsTint.Amber to report.summary
            else -> SettingsTint.Green to report.summary
        }
        DiyDot(color)
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            fontSize = 12.sp,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).clickable(enabled = report?.ok == false, onClick = onJumpFirst),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            "行 $line，列 $column" + if (dirty) " · 未保存" else "",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
    }
}
