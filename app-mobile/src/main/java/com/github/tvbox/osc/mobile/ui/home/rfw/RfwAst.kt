package com.github.tvbox.osc.mobile.ui.home.rfw

/** 源码位置，解析出错时报给主题作者 */
data class RfwLocation(val line: Int, val column: Int) {
    override fun toString(): String = "第 $line 行第 $column 列"
}

/** 库名，如 core.widgets */
data class RfwLibraryName(val parts: List<String>) {
    val id: String get() = parts.joinToString(".")
    override fun toString(): String = id
}

/** AST 节点基类 */
sealed class RfwNode {
    var location: RfwLocation? = null
}

class RfwImport(val library: RfwLibraryName) : RfwNode()

class RfwWidgetDeclaration(
    val name: String,
    val initialState: Map<String, Any?>?,
    val root: RfwNode,
) : RfwNode()

class RfwConstructorCall(
    val name: String,
    val arguments: Map<String, Any?>,
) : RfwNode()

/** 分支：null 键是 default */
class RfwSwitch(
    val value: Any?,
    val cases: Map<Any?, Any?>,
) : RfwNode() {
    /** 取分支；值按数值相等匹配（3 与 3L 视为同一个键） */
    fun branch(key: Any?): Any? = when {
        cases.containsKey(key) -> cases[key]
        else -> cases.entries.firstOrNull { RfwValues.equal(it.key, key) }?.value ?: cases[null]
    }
}

/** `...for item in collection: template` */
class RfwLoop(
    val collection: Any?,
    val template: Any?,
) : RfwNode()

/** `event "name" { ... }` */
class RfwEventHandler(
    val name: String,
    val arguments: Map<String, Any?>,
) : RfwNode()

class RfwDataReference(val parts: List<String>) : RfwNode()

class RfwArgsReference(val parts: List<String>) : RfwNode()

class RfwStateReference(val parts: List<String>) : RfwNode()

/** 循环变量引用，depth 是向上第几层循环 */
class RfwLoopReference(val depth: Int, val parts: List<String>) : RfwNode()

class RfwSetState(val reference: RfwStateReference, val value: Any?) : RfwNode()

/** `(arg) => ...` 声明的模板 */
class RfwWidgetBuilderDeclaration(val argumentName: String, val child: RfwNode) : RfwNode()

class RfwWidgetBuilderArgReference(val name: String, val parts: List<String>) : RfwNode()

/** 一个 .rfwtxt 文件解析后的结果 */
class RfwLibrary(
    val imports: List<RfwImport>,
    val declarations: List<RfwWidgetDeclaration>,
) {
    val widgets: Map<String, RfwWidgetDeclaration> = declarations.associateBy { it.name }
    val root: RfwWidgetDeclaration? get() = widgets[ROOT]

    companion object {
        const val ROOT = "root"
    }
}

class RfwParseException(message: String, val location: RfwLocation) :
    Exception("$message（$location）")

/** 值的通用比较：数字按数值比，其余按 equals */
object RfwValues {

    fun equal(a: Any?, b: Any?): Boolean {
        if (a === b) return true
        val na = toDoubleOrNull(a)
        val nb = toDoubleOrNull(b)
        if (na != null && nb != null) return na == nb
        return a == b
    }

    fun toDoubleOrNull(value: Any?): Double? = when (value) {
        is Double -> value
        is Float -> value.toDouble()
        is Long -> value.toDouble()
        is Int -> value.toDouble()
        is Number -> value.toDouble()
        else -> null
    }

    /** rfw 的 v<double>：Dart VM 上整数不是 double，所以只认 Double/Float */
    fun strictDouble(value: Any?): Double? = when (value) {
        is Double -> value
        is Float -> value.toDouble()
        else -> null
    }

    /** rfw 的 v<int> */
    fun strictLong(value: Any?): Long? = when (value) {
        is Long -> value
        is Int -> value.toLong()
        is Short -> value.toLong()
        else -> null
    }

    fun asString(value: Any?): String? = when (value) {
        null -> null
        is String -> value
        is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        is Long -> value.toString()
        else -> value.toString()
    }

    /** Text 的 text 参数可以是数组，按顺序拼接 */
    fun joinText(value: Any?): String = when (value) {
        null -> ""
        is List<*> -> value.joinToString("") { asString(it).orEmpty() }
        else -> asString(value).orEmpty()
    }
}
