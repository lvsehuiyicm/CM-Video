package com.github.tvbox.osc.mobile.ui.home.diy

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 编辑器配色：浅色/深色各一套，与 PeekPro 编辑器同色系 */
data class CodePalette(
    val background: Color,
    val gutter: Color,
    val gutterText: Color,
    val text: Color,
    val comment: Color,
    val string: Color,
    val number: Color,
    val keyword: Color,
    val widget: Color,
    val key: Color,
    val error: Color,
    val warning: Color,
    val cursor: Color,
)

@Composable
fun rememberCodePalette(): CodePalette {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(dark) {
        if (dark) CodePalette(
            background = Color(0xFF111318), gutter = Color(0xFF15181E), gutterText = Color(0xFF5C6370),
            text = Color(0xFFE6E8ED), comment = Color(0xFF6A7380), string = Color(0xFFA5D6A7), number = Color(0xFFF7B267),
            keyword = Color(0xFFC792EA), widget = Color(0xFF82AAFF), key = Color(0xFF7FDBCA), error = Color(0xFFFF6B6B),
            warning = Color(0xFFFFC857), cursor = Color(0xFF9CC7FF),
        ) else CodePalette(
            background = Color(0xFFFAFBFC), gutter = Color(0xFFF0F2F5), gutterText = Color(0xFF9AA1AD),
            text = Color(0xFF20242B), comment = Color(0xFF8A929F), string = Color(0xFF2E7D32), number = Color(0xFFC2410C),
            keyword = Color(0xFF7C3AED), widget = Color(0xFF2563EB), key = Color(0xFF0F766E), error = Color(0xFFDC2626),
            warning = Color(0xFFB45309), cursor = Color(0xFF2563EB),
        )
    }
}

private val KEYWORDS = setOf("widget", "import", "switch", "default", "event", "set", "state", "for", "in", "args", "data", "true", "false", "null")
private val TOKEN = Regex(
    """(//[^\n]*)|(/\*[\s\S]*?\*/)|("(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])*')|(0[xX][0-9a-fA-F]+)|(-?\d+(?:\.\d+)?)|([A-Za-z_]\w*)""",
)

/** 语法着色：注释、字符串、颜色值（带色块底）、数字、关键字、组件名、参数名 */
fun highlight(text: String, p: CodePalette): AnnotatedString = buildAnnotatedString {
    append(text)
    for (m in TOKEN.findAll(text)) {
        val r = m.range
        val end = r.last + 1
        when {
            m.groups[1] != null || m.groups[2] != null -> addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), r.first, end)
            m.groups[3] != null -> addStyle(SpanStyle(color = p.string), r.first, end)
            m.groups[4] != null -> {
                addStyle(SpanStyle(color = p.number), r.first, end)
                val hex = m.value.substring(2)
                if (hex.length == 8 || hex.length == 6) {
                    hex.toLongOrNull(16)?.let { v ->
                        val argb = if (hex.length == 6) 0xFF000000L or v else v
                        val c = Color(argb.toInt())
                        addStyle(SpanStyle(background = c.copy(alpha = (c.alpha * 0.35f).coerceAtLeast(0.12f))), r.first, end)
                    }
                }
            }
            m.groups[5] != null -> addStyle(SpanStyle(color = p.number), r.first, end)
            m.groups[6] != null -> {
                val word = m.value
                val next = text.indexOfFirstNonSpace(end)
                when {
                    word in KEYWORDS -> addStyle(SpanStyle(color = p.keyword, fontWeight = FontWeight.SemiBold), r.first, end)
                    word[0].isUpperCase() && next < text.length && text[next] == '(' -> addStyle(SpanStyle(color = p.widget, fontWeight = FontWeight.Medium), r.first, end)
                    next < text.length && text[next] == ':' -> addStyle(SpanStyle(color = p.key), r.first, end)
                }
            }
        }
    }
}

private fun String.indexOfFirstNonSpace(from: Int): Int {
    var i = from
    while (i < length && (this[i] == ' ' || this[i] == '\t')) i++
    return i
}

private class HighlightTransformation(private val annotated: AnnotatedString) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        // 文本已变但着色还没算好时退回原文，长度不一致会让光标错位
        val out = if (annotated.length == text.length) annotated else text
        return TransformedText(out, OffsetMapping.Identity)
    }
}

const val CODE_FONT_SP = 13f
const val CODE_LINE_SP = 20f

fun codeStyle(color: Color) = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = CODE_FONT_SP.sp,
    lineHeight = CODE_LINE_SP.sp,
    color = color,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

/**
 * 源码编辑区：行号栏 + 不换行的编辑框（横向可滚），行号与文本共用一个纵向滚动，
 * 行高固定，跳转到第 N 行只需滚到 (N-1)·行高。
 */
@Composable
fun RfwCodeEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    scroll: ScrollState,
    errorLines: Set<Int>,
    warningLines: Set<Int>,
    modifier: Modifier = Modifier,
) {
    val p = rememberCodePalette()
    // 着色放到后台算：上千行的主题在主线程跑正则会卡住进入页面的转场和每次输入
    val text = value.text
    val annotatedState = androidx.compose.runtime.produceState<AnnotatedString?>(null, text, p) {
        this.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { highlight(text, p) }
    }
    val annotated = annotatedState.value
    val lineCount = remember(value.text) { value.text.count { it == '\n' } + 1 }
    val gutterText = remember(lineCount, errorLines, warningLines, p) {
        buildAnnotatedString {
            for (i in 1..lineCount) {
                val color = when (i) {
                    in errorLines -> p.error
                    in warningLines -> p.warning
                    else -> p.gutterText
                }
                val start = length
                append(i.toString())
                addStyle(SpanStyle(color = color, fontWeight = if (i in errorLines || i in warningLines) FontWeight.Bold else FontWeight.Normal), start, length)
                if (i < lineCount) append('\n')
            }
        }
    }
    val digits = lineCount.toString().length.coerceAtLeast(2)
    val gutterWidth = (digits * 8 + 18).dp
    val h = rememberScrollState()
    BoxWithConstraints(modifier.background(p.background)) {
        val minWidth = maxWidth - gutterWidth
        Row(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Text(
                gutterText,
                style = codeStyle(p.gutterText).copy(textAlign = TextAlign.End),
                modifier = Modifier
                    .width(gutterWidth)
                    .background(p.gutter)
                    .padding(top = 10.dp, bottom = 240.dp, end = 8.dp),
            )
            Box(Modifier.weight(1f).horizontalScroll(h)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = codeStyle(p.text),
                    cursorBrush = SolidColor(p.cursor),
                    visualTransformation = annotated?.let { HighlightTransformation(it) } ?: VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None),
                    modifier = Modifier
                        .widthIn(min = minWidth)
                        .padding(start = 10.dp, end = 24.dp, top = 10.dp, bottom = 240.dp),
                )
            }
        }
    }
}

/** 第 [line] 行（从 1 开始）的起始字符位置 */
fun lineStart(text: String, line: Int): Int {
    if (line <= 1) return 0
    var count = 1
    for (i in text.indices) {
        if (text[i] == '\n') {
            count++
            if (count == line) return i + 1
        }
    }
    return text.length
}

fun lineOf(text: String, offset: Int): Int = text.subSequence(0, offset.coerceIn(0, text.length)).count { it == '\n' } + 1

/** 把第 [line] 行滚到可视区三分之一处 */
suspend fun ScrollState.scrollToLine(line: Int, density: androidx.compose.ui.unit.Density, viewport: Int) {
    val lineHeight = with(density) { CODE_LINE_SP.sp.toPx() }
    val top = with(density) { 10.dp.toPx() }
    val target = (top + (line - 1) * lineHeight - viewport / 3f).toInt().coerceIn(0, maxValue)
    animateScrollTo(target)
}
