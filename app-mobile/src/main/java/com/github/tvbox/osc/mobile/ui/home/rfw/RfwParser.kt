package com.github.tvbox.osc.mobile.ui.home.rfw

/**
 * RFW 文本格式的递归下降解析器，对齐 rfw_text 的语法：
 * import / widget 声明 / widget builder `(x) => ...` / 构造调用 /
 * 字面量 / 列表（含 `...for`）/ 映射 / switch / event / data / args / state / set state。
 */
class RfwParser(source: String) {

    private val tokens: List<RfwToken> = RfwTokenizer(normalize(source)).tokenize()
    private var position = 0
    private val loopIdentifiers = ArrayList<String>()

    private val current: RfwToken get() = tokens[position]

    private fun advance() {
        if (position < tokens.size - 1) position += 1
    }

    private fun locationOf(token: RfwToken) = RfwLocation(token.line, token.column)

    private fun fail(message: String, token: RfwToken = current): Nothing =
        throw RfwParseException(message, locationOf(token))

    private fun <T : RfwNode> T.at(token: RfwToken): T {
        location = locationOf(token)
        return this
    }

    // ---------------------------------------------------------------- 顶层

    fun parseLibrary(): RfwLibrary {
        val imports = readImports()
        val declarations = readWidgetDeclarations()
        if (current.type != RfwTokenType.EOF) {
            fail("文件结尾这里是多余的 ${current.describe()}")
        }
        return RfwLibrary(imports, declarations)
    }

    private fun readImports(): List<RfwImport> {
        val result = ArrayList<RfwImport>()
        while (foundIdentifier("import")) result.add(readImport())
        return result
    }

    private fun readImport(): RfwImport {
        val start = current
        expectIdentifier("import")
        val parts = ArrayList<String>()
        do {
            parts.add(readKey())
        } while (maybeReadSymbol("."))
        expectSymbol(";")
        return RfwImport(RfwLibraryName(parts)).at(start)
    }

    private fun readWidgetDeclarations(): List<RfwWidgetDeclaration> {
        val result = ArrayList<RfwWidgetDeclaration>()
        while (foundIdentifier("widget")) result.add(readWidgetDeclaration())
        return result
    }

    private fun readWidgetDeclaration(): RfwWidgetDeclaration {
        val start = current
        expectIdentifier("widget")
        val name = readIdentifier()
        val initialState = if (foundSymbol("{")) readMap() else null
        expectSymbol("=")
        val root: RfwNode = if (foundIdentifier("switch")) {
            val switchStart = current
            advance()
            readSwitch(switchStart)
        } else {
            readConstructorCall()
        }
        expectSymbol(";")
        return RfwWidgetDeclaration(name, initialState, root).at(start)
    }

    // ---------------------------------------------------------------- 值

    private fun readValue(
        extended: Boolean,
        nullOk: Boolean = false,
        builderScope: List<String> = emptyList(),
    ): Any? {
        val token = current
        when (token.type) {
            RfwTokenType.INTEGER -> {
                advance()
                return token.longValue
            }
            RfwTokenType.DOUBLE -> {
                advance()
                return token.doubleValue
            }
            RfwTokenType.STRING -> {
                advance()
                return token.text
            }
            RfwTokenType.SYMBOL -> when (token.text) {
                "[" -> return readList(extended, builderScope)
                "{" -> return readMapValue(extended, builderScope)
                "(" -> return readWidgetBuilderDeclaration(builderScope)
            }
            RfwTokenType.IDENTIFIER -> {
                when (token.text) {
                    "true" -> {
                        advance()
                        return true
                    }
                    "false" -> {
                        advance()
                        return false
                    }
                    "null" -> if (nullOk) {
                        advance()
                        wasNullLiteral = true
                        return null
                    }
                }
                if (!extended) fail("这里只能写字面量，不能写 ${token.describe()}")
                when (token.text) {
                    "event" -> {
                        advance()
                        val name = expectString()
                        val args = readMapValue(extended = true, builderScope = builderScope)
                        return RfwEventHandler(name, args).at(token)
                    }
                    "args" -> {
                        advance()
                        return RfwArgsReference(readParts()).at(token)
                    }
                    "data" -> {
                        advance()
                        return RfwDataReference(readParts()).at(token)
                    }
                    "state" -> {
                        advance()
                        return RfwStateReference(readParts()).at(token)
                    }
                    "switch" -> {
                        advance()
                        return readSwitch(token, builderScope)
                    }
                    "set" -> {
                        advance()
                        expectIdentifier("state")
                        val reference = RfwStateReference(readParts()).at(token)
                        expectSymbol("=")
                        val value = readValue(extended = true, builderScope = builderScope)
                        return RfwSetState(reference, value).at(token)
                    }
                }
                if (builderScope.contains(token.text)) {
                    advance()
                    return RfwWidgetBuilderArgReference(token.text, readParts()).at(token)
                }
                val loopIndex = loopIdentifiers.lastIndexOf(token.text)
                if (loopIndex >= 0) {
                    advance()
                    val depth = loopIdentifiers.size - 1 - loopIndex
                    return RfwLoopReference(depth, readParts(optional = true)).at(token)
                }
                return readConstructorCall(builderScope)
            }
            RfwTokenType.EOF -> fail("文件提前结束，这里还缺一个值")
        }
        fail("这里需要一个值，实际是 ${token.describe()}")
    }

    private fun readList(extended: Boolean, builderScope: List<String>): List<Any?> {
        expectSymbol("[")
        val result = ArrayList<Any?>()
        while (!foundSymbol("]")) {
            if (extended && foundSymbol("...")) {
                val start = current
                advance()
                expectIdentifier("for")
                val loopIdentifierToken = current
                val loopIdentifier = readIdentifier()
                checkNotReserved(loopIdentifier, loopIdentifierToken)
                expectIdentifier("in")
                val collection = readValue(extended = true, builderScope = builderScope)
                expectSymbol(":")
                loopIdentifiers.add(loopIdentifier)
                val template = readValue(extended, false, builderScope)
                loopIdentifiers.removeAt(loopIdentifiers.size - 1)
                result.add(RfwLoop(collection, template).at(start))
            } else {
                result.add(readValue(extended, false, builderScope))
            }
            if (foundSymbol(",")) {
                advance()
            } else if (!foundSymbol("]")) {
                fail("列表元素之间要写逗号，或者用 ] 收尾")
            }
        }
        expectSymbol("]")
        return result
    }

    private fun readMap(): Map<String, Any?> =
        readMapValue(extended = false, builderScope = emptyList())

    private fun readMapValue(extended: Boolean, builderScope: List<String>): Map<String, Any?> {
        expectSymbol("{")
        val result = readMapBody("}", extended, builderScope)
        expectSymbol("}")
        return result
    }

    /** 键值对序列，遇到 terminator 之前的任意符号就停；null 值当作「不写这个键」 */
    private fun readMapBody(
        terminator: String,
        extended: Boolean,
        builderScope: List<String>,
    ): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        while (!foundSymbol(terminator)) {
            val key = readKey()
            if (result.containsKey(key)) fail("映射里出现重复的键 \"$key\"")
            expectSymbol(":")
            val value = readValue(extended = extended, nullOk = true, builderScope = builderScope)
            if (value != null || !wasNullLiteral) result[key] = value
            wasNullLiteral = false
            if (foundSymbol(",")) {
                advance()
            } else {
                break
            }
        }
        return result
    }

    /** readValue 读到 null 字面量时置 true，用来区分「不写」和「显式 null」 */
    private var wasNullLiteral = false

    private fun readSwitch(start: RfwToken, builderScope: List<String> = emptyList()): RfwSwitch {
        val subject = readValue(extended = true, builderScope = builderScope)
        expectSymbol("{")
        val cases = LinkedHashMap<Any?, Any?>()
        var hasDefault = false
        while (!foundSymbol("}")) {
            val key: Any? = if (foundIdentifier("default")) {
                if (hasDefault) fail("switch 里只能有一个 default 分支")
                hasDefault = true
                advance()
                null
            } else {
                val parsed = readValue(extended = true, builderScope = builderScope)
                if (cases.containsKey(parsed)) fail("switch 里出现重复分支 ${parsed}")
                parsed
            }
            expectSymbol(":")
            cases[key] = readValue(extended = true, builderScope = builderScope)
            if (foundSymbol(",")) {
                advance()
                if (foundSymbol("}")) break
            } else {
                break
            }
        }
        expectSymbol("}")
        return RfwSwitch(subject, cases).at(start)
    }

    private fun readWidgetBuilderDeclaration(builderScope: List<String>): RfwNode {
        expectSymbol("(")
        val nameToken = current
        val name = readIdentifier()
        checkNotReserved(name, nameToken)
        expectSymbol(")")
        expectSymbol("=")
        expectSymbol(">")
        val valueToken = current
        val child = readValue(
            extended = true,
            builderScope = builderScope + name,
        )
        if (child !is RfwConstructorCall && child !is RfwSwitch) {
            fail("模板体必须是构造调用或 switch，实际是 ${valueToken.describe()}", valueToken)
        }
        return RfwWidgetBuilderDeclaration(name, child as RfwNode).at(valueToken)
    }

    private fun readConstructorCall(builderScope: List<String> = emptyList()): RfwConstructorCall {
        val start = current
        val name = readIdentifier()
        expectSymbol("(")
        val arguments = readMapBody(")", extended = true, builderScope = builderScope)
        expectSymbol(")")
        return RfwConstructorCall(name, arguments).at(start)
    }

    private fun readParts(optional: Boolean = false): List<String> {
        if (optional && !foundSymbol(".")) return emptyList()
        val result = ArrayList<String>()
        do {
            expectSymbol(".")
            result.add(readKey())
        } while (foundSymbol("."))
        return result
    }

    // ---------------------------------------------------------------- 词法辅助

    private fun readKey(): String {
        val token = current
        return when (token.type) {
            RfwTokenType.IDENTIFIER -> {
                advance()
                token.text
            }
            RfwTokenType.STRING -> {
                advance()
                token.text
            }
            RfwTokenType.INTEGER -> {
                advance()
                token.longValue.toString()
            }
            else -> fail("这里需要一个名字，实际是 ${token.describe()}")
        }
    }

    private fun readIdentifier(): String {
        val token = current
        if (token.type != RfwTokenType.IDENTIFIER) {
            fail("这里需要一个标识符，实际是 ${token.describe()}")
        }
        advance()
        return token.text
    }

    private fun expectString(): String {
        val token = current
        if (token.type != RfwTokenType.STRING) {
            fail("这里需要一个字符串，实际是 ${token.describe()}")
        }
        advance()
        return token.text
    }

    private fun foundIdentifier(value: String): Boolean =
        current.type == RfwTokenType.IDENTIFIER && current.text == value

    private fun expectIdentifier(value: String) {
        if (!foundIdentifier(value)) fail("这里需要关键字 $value，实际是 ${current.describe()}")
        advance()
    }

    private fun foundSymbol(value: String): Boolean =
        current.type == RfwTokenType.SYMBOL && current.text == value

    private fun maybeReadSymbol(value: String): Boolean {
        if (!foundSymbol(value)) return false
        advance()
        return true
    }

    private fun expectSymbol(value: String) {
        if (!foundSymbol(value)) fail("这里需要 $value，实际是 ${current.describe()}")
        advance()
    }

    private fun checkNotReserved(name: String, token: RfwToken) {
        if (name in RESERVED) fail("$name 是保留字，不能当名字用", token)
    }

    private companion object {
        val RESERVED = setOf("args", "data", "event", "false", "set", "state", "true")

        /** 去掉 BOM，把 CRLF / CR 统一成 LF，和 PeekPro 的处理一致 */
        fun normalize(source: String): String = source
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
    }
}
