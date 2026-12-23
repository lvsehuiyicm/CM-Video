package com.github.tvbox.osc.mobile.ui.home.rfw

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 求值后的元素：type 是构造名，args 里的子节点还是 RfwElement。
 *
 * 取值严格对齐 rfw 的 `DataSource.v<T>()`：Dart 里 `3 is double` 为 false，
 * 所以主题里写 `width: 38`（整数）在 PeekPro 上是被忽略的。这里同样只认
 * Double 当小数、只认 Long/Int 当整数，避免两边渲染出不同尺寸。
 *
 * 用 data class 做结构相等，并标成 @Immutable：数据没变的子树 Compose 直接跳过重组
 * （没有这个标记时 Map 参数让 Compose 认为它不稳定，任何一处数据变化都会让整棵主题树重组）。
 */
@androidx.compose.runtime.Immutable
data class RfwElement(
    val type: String,
    val args: Map<String, Any?>,
    /** 源码行号（宿主组件调用处），预览检查模式点元素定位源码用 */
    val line: Int = 0,
) {
    fun child(key: String = "child"): RfwElement? = args[key] as? RfwElement

    fun children(key: String = "children"): List<RfwElement> =
        (args[key] as? List<*>)?.filterIsInstance<RfwElement>().orEmpty()

    fun has(key: String): Boolean = args[key] != null

    fun string(key: String): String? = args[key] as? String

    /** 对齐 v<double>：只有小数字面量/宿主给的 Double 才算 */
    fun double(key: String): Double? = RfwValues.strictDouble(args[key])

    /** 对齐 v<int> */
    fun int(key: String): Int? = RfwValues.strictLong(args[key])?.toInt()

    fun long(key: String): Long? = RfwValues.strictLong(args[key])

    fun bool(key: String): Boolean? = args[key] as? Boolean

    fun map(key: String): Map<*, *>? = args[key] as? Map<*, *>

    fun list(key: String): List<*>? = args[key] as? List<*>

    fun event(key: String): RfwEvent? = args[key] as? RfwEvent

    override fun toString(): String = "$type(${args.keys.joinToString(",")})"
}

/** 事件回调：名字 + 求值后的参数 */
@androidx.compose.runtime.Immutable
data class RfwEvent(val name: String, val arguments: Map<String, Any?>)

/** `(x) => ...` 模板参数，保留捕获的作用域 */
class RfwBuilderArg(val declaration: RfwWidgetBuilderDeclaration, val scope: RfwScope)

/**
 * 求值作用域：整棵数据、当前 widget 参数、循环变量栈、模板参数，
 * 以及最近一个带状态的 widget 的状态（state.xxx）和它的实例路径。
 */
class RfwScope(
    val data: Any? = null,
    val arguments: Any? = null,
    val loopValues: List<Any?> = emptyList(),
    val builderArguments: Map<String, Any?> = emptyMap(),
    val state: Map<String, Any?>? = null,
    val stateKey: String = "",
    /** 实例路径：组件名 + 调用位置 + 循环下标，同一个组件在不同位置 / 循环项里各有各的状态 */
    val path: String = "",
    val loopPath: String = "",
    val store: RfwStateStore? = null,
) {
    fun pushLoop(value: Any?, index: Int = loopValues.size): RfwScope =
        copy(loopValues = loopValues + value, loopPath = "$loopPath[$index]")

    fun copy(
        data: Any? = this.data,
        arguments: Any? = this.arguments,
        loopValues: List<Any?> = this.loopValues,
        builderArguments: Map<String, Any?> = this.builderArguments,
        state: Map<String, Any?>? = this.state,
        stateKey: String = this.stateKey,
        path: String = this.path,
        loopPath: String = this.loopPath,
    ): RfwScope = RfwScope(data, arguments, loopValues, builderArguments, state, stateKey, path, loopPath, store)
}

/**
 * 主题的本地状态（rfw 的 `widget X { open: false } = ...` / `state.open` / `set state.open = true`）。
 * 按实例路径存；宿主收到 set 事件时写进来，revision 变了就重新求值。
 */
class RfwStateStore {
    private val values = HashMap<String, LinkedHashMap<String, Any?>>()
    private val initials = HashMap<String, Map<String, Any?>>()

    /** 每次写入加一，宿主拿它当重新求值的 key */
    var revision by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun read(key: String, initial: Map<String, Any?>): Map<String, Any?> {
        initials.putIfAbsent(key, initial)
        return values[key] ?: initial
    }

    fun write(key: String, path: List<String>, value: Any?) {
        if (path.isEmpty()) return
        val current = values.getOrPut(key) { LinkedHashMap(initials[key].orEmpty()) }
        var node: MutableMap<String, Any?> = current
        path.dropLast(1).forEach { part ->
            val next = (node[part] as? Map<*, *>)?.entries?.associateTo(LinkedHashMap<String, Any?>()) { it.key.toString() to it.value }
                ?: LinkedHashMap()
            node[part] = next
            node = next
        }
        if (RfwValues.equal(node[path.last()], value) && node.containsKey(path.last())) return
        node[path.last()] = value
        revision++
    }

    fun clear() {
        if (values.isEmpty()) return
        values.clear()
        revision++
    }

    /** 宿主的事件入口先过这里：set state 和事件数组在这里拆开，其余交给 [next] */
    fun handle(event: RfwEvent, next: (RfwEvent) -> Unit) {
        when (event.name) {
            RfwRuntime.SET_STATE -> {
                val key = event.arguments["key"] as? String ?: return
                val path = (event.arguments["path"] as? List<*>)?.map { it.toString() } ?: return
                write(key, path, event.arguments["value"])
            }
            RfwRuntime.BATCH -> (event.arguments["events"] as? List<*>)?.forEach { (it as? RfwEvent)?.let { e -> handle(e, next) } }
            else -> next(event)
        }
    }
}

/**
 * RFW 求值器：把 AST + 数据求值成一棵 RfwElement 树。
 * 主题里声明的组件就地展开；其余名字原样产出元素节点，交给渲染层按 PeekPro 的
 * core.widgets / peek.home 组件表处理（不认识的名字渲染成红色占位条）。
 */
class RfwRuntime(
    libraries: List<RfwLibrary>,
    @Suppress("UNUSED_PARAMETER") localWidgets: Set<String> = emptySet(),
) {
    private val remoteWidgets = HashMap<String, RfwWidgetDeclaration>()

    init {
        libraries.forEach { library ->
            library.declarations.forEach { declaration ->
                remoteWidgets[declaration.name] = declaration
            }
        }
    }

    val declaredWidgets: Set<String> get() = remoteWidgets.keys

    fun has(widgetName: String): Boolean = remoteWidgets.containsKey(widgetName)

    /** 某个组件声明的初始状态（`widget X { ... } = ...` 的花括号），多风格表就放在这里 */
    fun initialState(widgetName: String): Map<String, Any?>? = remoteWidgets[widgetName]?.initialState

    /**
     * 入口：渲染某个 widget。[states] 为空时状态一律取初始值（语法检查、缩略图）。
     */
    fun render(
        widgetName: String = RfwLibrary.ROOT,
        data: Any?,
        arguments: Map<String, Any?> = emptyMap(),
        states: RfwStateStore? = null,
    ): RfwElement? {
        val declaration = remoteWidgets[widgetName]
            ?: throw RfwParseException("主题里没有组件 $widgetName", RfwLocation(1, 1))
        val scope = RfwScope(data = data, arguments = arguments, store = states)
        return instantiate(declaration, arguments, scope, depth = 0, site = "")
    }

    // ------------------------------------------------------------ 实例化

    private fun instantiate(
        declaration: RfwWidgetDeclaration,
        arguments: Map<String, Any?>,
        parent: RfwScope,
        depth: Int,
        site: String,
    ): RfwElement? {
        if (depth > MAX_DEPTH) {
            throw RfwParseException("组件嵌套超过 $MAX_DEPTH 层，可能是组件互相引用", RfwLocation(1, 1))
        }
        val path = "${parent.path}/${declaration.name}@$site${parent.loopPath}"
        val initial = declaration.initialState
        val scope = if (initial != null) {
            val state = parent.store?.read(path, initial) ?: initial
            parent.copy(arguments = arguments, loopValues = emptyList(), state = state, stateKey = path, path = path, loopPath = "")
        } else {
            // 没声明状态的组件沿用外层的状态，内层按钮也能 set 外层的 state
            parent.copy(arguments = arguments, loopValues = emptyList(), path = path, loopPath = "")
        }
        return when (val root = declaration.root) {
            is RfwConstructorCall -> evalCall(root, scope, depth)
            is RfwSwitch -> evalSwitch(root, scope, depth) as? RfwElement
            else -> null
        }
    }

    private fun evalCall(call: RfwConstructorCall, scope: RfwScope, depth: Int): RfwElement? {
        val evaluated = LinkedHashMap<String, Any?>(call.arguments.size)
        call.arguments.forEach { (key, value) -> evaluated[key] = eval(value, scope, depth) }
        val remote = remoteWidgets[call.name]
        if (remote != null) {
            val site = call.location?.let { "${it.line}:${it.column}" }.orEmpty()
            return instantiate(remote, evaluated, scope, depth + 1, site)
        }
        return RfwElement(call.name, evaluated, call.location?.line ?: 0)
    }

    // ------------------------------------------------------------ 求值

    private fun eval(value: Any?, scope: RfwScope, depth: Int): Any? = when (value) {
        null -> null
        is RfwConstructorCall -> evalCall(value, scope, depth)
        is RfwSwitch -> evalSwitch(value, scope, depth)
        is RfwDataReference -> resolvePath(scope.data, value.parts)
        is RfwArgsReference -> resolvePath(scope.arguments, value.parts)
        is RfwStateReference -> resolvePath(scope.state, value.parts)
        is RfwLoopReference -> {
            val index = scope.loopValues.size - 1 - value.depth
            if (index < 0) null else resolvePath(scope.loopValues[index], value.parts)
        }
        is RfwEventHandler -> RfwEvent(
            value.name,
            value.arguments.mapValues { (_, argument) -> eval(argument, scope, depth) },
        )
        is RfwWidgetBuilderArgReference -> {
            val captured = scope.builderArguments[value.name] as? RfwBuilderArg
            if (captured == null) null else eval(captured.declaration.child, captured.scope, depth)
        }
        is RfwWidgetBuilderDeclaration -> RfwBuilderArg(value, scope)
        is RfwSetState -> RfwEvent(
            SET_STATE,
            mapOf("key" to scope.stateKey, "path" to value.reference.parts, "value" to eval(value.value, scope, depth)),
        )
        // 事件数组：onTap: [ set state.open = false, event "openSearch" {} ] 按顺序依次触发
        is List<*> -> evalList(value, scope, depth).let { out ->
            if (out.isNotEmpty() && out.all { it is RfwEvent }) RfwEvent(BATCH, mapOf("events" to out)) else out
        }
        is Map<*, *> -> {
            val out = LinkedHashMap<String, Any?>(value.size)
            value.forEach { (key, item) -> out[key.toString()] = eval(item, scope, depth) }
            out
        }
        else -> value
    }

    private fun evalSwitch(node: RfwSwitch, scope: RfwScope, depth: Int): Any? {
        val subject = eval(node.value, scope, depth)
        val branch = node.branch(subject) ?: return null
        return eval(branch, scope, depth)
    }

    private fun evalList(list: List<*>, scope: RfwScope, depth: Int): List<Any?> {
        val out = ArrayList<Any?>(list.size)
        list.forEach { item ->
            if (item is RfwLoop) {
                val collection = eval(item.collection, scope, depth)
                iterableOf(collection).forEachIndexed { index, element ->
                    val value = eval(item.template, scope.pushLoop(element, index), depth)
                    if (value != null) out.add(value)
                }
            } else {
                val value = eval(item, scope, depth)
                if (value != null) out.add(value)
            }
        }
        return out
    }

    private fun iterableOf(value: Any?): List<Any?> = when (value) {
        is List<*> -> value
        else -> emptyList()
    }

    private fun resolvePath(root: Any?, parts: List<String>): Any? {
        var current: Any? = root
        parts.forEach { part ->
            current = when (val node = current) {
                is Map<*, *> -> node[part]
                is List<*> -> part.toIntOrNull()?.let { node.getOrNull(it) }
                else -> null
            }
            if (current == null) return null
        }
        return current
    }

    companion object {
        private const val MAX_DEPTH = 64
        /** set state 求值成的内部事件，宿主用 [RfwStateStore.handle] 处理 */
        const val SET_STATE = "__setState"
        const val BATCH = "__batch"
    }
}
