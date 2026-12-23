package com.github.tvbox.osc.mobile.ui.home.rfw

internal enum class RfwTokenType { SYMBOL, INTEGER, DOUBLE, STRING, IDENTIFIER, EOF }

internal class RfwToken(
    val type: RfwTokenType,
    /** 符号是字符本身；字符串是解码后的内容；标识符是名字 */
    val text: String,
    val line: Int,
    val column: Int,
    val longValue: Long = 0L,
    val doubleValue: Double = 0.0,
) {
    fun describe(): String = when (type) {
        RfwTokenType.EOF -> "文件结尾"
        RfwTokenType.STRING -> "字符串 \"$text\""
        else -> "\"$text\""
    }
}

/**
 * RFW 文本格式的词法分析。
 * 支持：标识符、整数（十进制/十六进制/负数）、小数（含指数）、单双引号字符串（含 \\uXXXX 转义）、
 * 符号 ( ) , : ; = > [ ] { } . 与 ...（三连点）、行注释 //、块注释。
 */
internal class RfwTokenizer(private val source: String) {

    private var index = 0
    private var line = 1
    private var column = 0

    private fun fail(message: String): Nothing = throw RfwParseException(message, RfwLocation(line, column))

    fun tokenize(): List<RfwToken> {
        val tokens = ArrayList<RfwToken>(256)
        while (true) {
            val token = next()
            tokens.add(token)
            if (token.type == RfwTokenType.EOF) return tokens
        }
    }

    private fun peek(offset: Int = 0): Char? {
        val i = index + offset
        return if (i < source.length) source[i] else null
    }

    private fun advance(): Char? {
        if (index >= source.length) return null
        val c = source[index++]
        if (c == '\n') {
            line += 1
            column = 0
        } else {
            column += 1
        }
        return c
    }

    private fun skipTrivia() {
        while (true) {
            val c = peek() ?: return
            when {
                c == ' ' || c == '\t' || c == '\r' || c == '\n' -> advance()
                c == '/' && peek(1) == '/' -> {
                    while (true) {
                        val n = peek() ?: return
                        advance()
                        if (n == '\n') break
                    }
                }
                c == '/' && peek(1) == '*' -> {
                    advance()
                    advance()
                    while (true) {
                        if (peek() == null) fail("块注释没有闭合")
                        if (peek() == '*' && peek(1) == '/') {
                            advance()
                            advance()
                            break
                        }
                        advance()
                    }
                }
                else -> return
            }
        }
    }

    private fun next(): RfwToken {
        skipTrivia()
        val startLine = line
        val startColumn = column + 1
        val c = peek() ?: return RfwToken(RfwTokenType.EOF, "", startLine, startColumn)
        return when {
            c.isDigit() || c == '-' -> readNumber(startLine, startColumn)
            c == '"' || c == '\'' -> readString(c, startLine, startColumn)
            c.isLetter() || c == '_' -> readIdentifier(startLine, startColumn)
            c == '.' && peek(1) == '.' && peek(2) == '.' -> {
                advance(); advance(); advance()
                RfwToken(RfwTokenType.SYMBOL, "...", startLine, startColumn)
            }
            else -> {
                advance()
                if (c !in SYMBOLS) fail("无法识别的字符 '$c'")
                RfwToken(RfwTokenType.SYMBOL, c.toString(), startLine, startColumn)
            }
        }
    }

    private fun readIdentifier(startLine: Int, startColumn: Int): RfwToken {
        val buffer = StringBuilder()
        while (true) {
            val c = peek() ?: break
            if (c.isLetterOrDigit() || c == '_') {
                buffer.append(c)
                advance()
            } else {
                break
            }
        }
        return RfwToken(RfwTokenType.IDENTIFIER, buffer.toString(), startLine, startColumn)
    }

    private fun readNumber(startLine: Int, startColumn: Int): RfwToken {
        val buffer = StringBuilder()
        var isDouble = false
        if (peek() == '-') {
            buffer.append('-')
            advance()
        }
        if (peek() == '0' && (peek(1) == 'x' || peek(1) == 'X')) {
            buffer.append(advance())
            buffer.append(advance())
            while (true) {
                val c = peek() ?: break
                if (c.isHexDigit()) {
                    buffer.append(c)
                    advance()
                } else {
                    break
                }
            }
            val literal = buffer.toString().removePrefix("-")
            val negative = buffer.startsWith("-")
            val hex = literal.substring(2)
            if (hex.isEmpty()) fail("十六进制数字缺少数字位")
            val value = hex.toLongOrNull(16) ?: fail("十六进制数字超出范围：$buffer")
            return RfwToken(
                RfwTokenType.INTEGER,
                buffer.toString(),
                startLine,
                startColumn,
                longValue = if (negative) -value else value,
            )
        }
        while (true) {
            val c = peek() ?: break
            if (c.isDigit()) {
                buffer.append(c)
                advance()
            } else {
                break
            }
        }
        if (peek() == '.') {
            isDouble = true
            buffer.append(advance())
            while (true) {
                val c = peek() ?: break
                if (c.isDigit()) {
                    buffer.append(c)
                    advance()
                } else {
                    break
                }
            }
        }
        val e = peek()
        if (e == 'e' || e == 'E') {
            isDouble = true
            buffer.append(advance())
            val sign = peek()
            if (sign == '+' || sign == '-') buffer.append(advance())
            while (true) {
                val c = peek() ?: break
                if (c.isDigit()) {
                    buffer.append(c)
                    advance()
                } else {
                    break
                }
            }
        }
        val text = buffer.toString()
        if (text == "-" || text.isEmpty()) fail("数字缺少数字位")
        return if (isDouble) {
            RfwToken(
                RfwTokenType.DOUBLE,
                text,
                startLine,
                startColumn,
                doubleValue = text.toDoubleOrNull() ?: fail("非法小数：$text"),
            )
        } else {
            RfwToken(
                RfwTokenType.INTEGER,
                text,
                startLine,
                startColumn,
                longValue = text.toLongOrNull() ?: fail("整数超出范围：$text"),
            )
        }
    }

    private fun readString(quote: Char, startLine: Int, startColumn: Int): RfwToken {
        advance()
        val buffer = StringBuilder()
        while (true) {
            val c = advance() ?: fail("字符串没有闭合")
            when {
                c == quote -> return RfwToken(RfwTokenType.STRING, buffer.toString(), startLine, startColumn)
                c == '\\' -> {
                    val escape = advance() ?: fail("字符串没有闭合")
                    when (escape) {
                        'n' -> buffer.append('\n')
                        'r' -> buffer.append('\r')
                        't' -> buffer.append('\t')
                        'b' -> buffer.append('\b')
                        'f' -> buffer.append('\u000C')
                        'v' -> buffer.append('\u000B')
                        '0' -> buffer.append('\u0000')
                        '\\' -> buffer.append('\\')
                        '\'' -> buffer.append('\'')
                        '"' -> buffer.append('"')
                        '/' -> buffer.append('/')
                        'u' -> {
                            val hex = StringBuilder()
                            repeat(4) {
                                val h = advance() ?: fail("\\u 转义不完整")
                                if (!h.isHexDigit()) fail("\\u 后面需要 4 位十六进制")
                                hex.append(h)
                            }
                            buffer.append(hex.toString().toInt(16).toChar())
                        }
                        else -> fail("不支持的转义 \\$escape")
                    }
                }
                else -> buffer.append(c)
            }
        }
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private companion object {
        val SYMBOLS = charArrayOf('(', ')', ',', ':', ';', '=', '>', '<', '[', ']', '{', '}', '.')
    }
}
