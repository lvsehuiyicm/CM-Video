package com.github.tvbox.osc.mobile.ui.home.rfw

import com.github.tvbox.osc.mobile.data.ListDisplayStyle
import com.github.tvbox.osc.mobile.data.LoadPhase

/**
 * 主题语法检查：解析 → 结构检查（组件、参数、事件、字段）→ 多场景求值。
 *
 * CM Video 只报解析错误；这里额外把“能解析但在 CM Video 上不生效”的写法也找出来，
 * 最常见的是给小数参数写整数（`width: 38` 会被 rfw 直接忽略）。
 */
object RfwLint {

    enum class Level { Error, Warning, Info }

    data class Issue(val level: Level, val line: Int, val column: Int, val message: String, val hint: String? = null)

    data class Report(
        val issues: List<Issue>,
        val lines: Int,
        val widgets: Int,
        val scenarios: Int,
        val maxNodes: Int,
        val parsed: Boolean,
    ) {
        val errors: List<Issue> get() = issues.filter { it.level == Level.Error }
        val warnings: List<Issue> get() = issues.filter { it.level == Level.Warning }
        val ok: Boolean get() = parsed && errors.isEmpty()

        val summary: String
            get() = when {
                !parsed -> "语法错误"
                errors.isNotEmpty() -> "${errors.size} 个错误" + if (warnings.isNotEmpty()) " · ${warnings.size} 个警告" else ""
                warnings.isNotEmpty() -> "可用 · ${warnings.size} 个警告"
                else -> "语法有效 · $lines 行"
            }
    }

    fun check(rawSource: String, scenarios: Boolean = true): Report {
        val source = RfwCompiledTheme.normalize(rawSource)
        val lines = source.count { it == '\n' } + 1
        val library = try {
            RfwParser(source).parseLibrary()
        } catch (e: RfwParseException) {
            val message = e.message?.substringBefore("（第")?.trim().orEmpty()
            return Report(listOf(Issue(Level.Error, e.location.line, e.location.column, message.ifEmpty { "无法解析" })), lines, 0, 0, 0, false)
        } catch (e: Exception) {
            return Report(listOf(Issue(Level.Error, 1, 1, e.message ?: "无法解析")), lines, 0, 0, 0, false)
        }

        val issues = ArrayList<Issue>()
        val declarations = library.declarations.associateBy { it.name }
        val declLines = declarationLines(source)

        // 声明层面
        if (library.root == null) {
            issues += Issue(Level.Error, 1, 1, "缺少 widget root", "首页从 `widget root = ...;` 开始渲染")
        }
        library.declarations.groupBy { it.name }.filter { it.value.size > 1 }.keys.forEach { name ->
            issues += Issue(Level.Warning, declLines[name] ?: 1, 1, "组件 $name 重复声明", "后面的声明会覆盖前面的")
        }
        val imports = library.imports.map { it.library.id }.toSet()
        if ("core.widgets" !in imports) issues += Issue(Level.Warning, 1, 1, "没有 import core.widgets;", "CM Video 里不导入就用不了 Container、Text 等核心组件")
        val usesPeek = source.contains(Regex("""\b(T4Image|Peek[A-Z]\w*)\s*\("""))
        if (usesPeek && "peek.home" !in imports) issues += Issue(Level.Warning, 1, 1, "用到了宿主组件但没有 import peek.home;")

        // 遍历每个声明的 AST
        val used = HashSet<String>()
        library.declarations.forEach { decl -> walk(decl.root, decl, declarations, issues, used) }
        library.declarations.forEach { decl ->
            if (decl.name != RfwLibrary.ROOT && decl.name != CATEGORY_PAGE && decl.name != RfwSkins.DECL && decl.name !in used) {
                issues += Issue(Level.Info, declLines[decl.name] ?: 1, 1, "组件 ${decl.name} 没有被用到")
            }
        }

        // 多场景求值
        var count = 0
        var maxNodes = 0
        if (scenarios && library.root != null && issues.none { it.level == Level.Error }) {
            val runtime = RfwRuntime(listOf(library))
            val failures = LinkedHashMap<String, String>()
            val skinTable = RfwSkins.of(runtime)
            val skin = RfwSkins.resolve(skinTable, null)
            // 每套风格各跑一遍首页和二级页
            skinTable?.order?.forEach { id ->
                for (size in listOf(400.0 to 880.0, 1100.0 to 700.0)) {
                    count++
                    try {
                        val state = RfwDemoData.state()
                        val each = RfwSkins.resolve(skinTable, id)
                        runtime.render(data = mapOf("home" to RfwHomeData.build(state, "lint", size.first, size.second, RfwImmersive(), RfwSchemeColors.Baseline, skin = each)))
                        if (runtime.has(CATEGORY_PAGE)) {
                            runtime.render(CATEGORY_PAGE, data = mapOf("home" to RfwHomeData.build(state, "lint", size.first, size.second, RfwImmersive(), RfwSchemeColors.Baseline, categoryOpen = true, skin = each)))
                        }
                    } catch (e: Exception) {
                        failures.putIfAbsent(e.message ?: e.javaClass.simpleName, "风格 $id")
                    }
                }
            }
            ListDisplayStyle.entries.forEach { style ->
                for (recommend in listOf(true, false)) for (filters in listOf(false, true)) for (size in listOf(400.0 to 880.0, 1100.0 to 700.0)) {
                    count++
                    try {
                        val state = RfwDemoData.state(style = style, hasRecommend = recommend, showFilters = filters)
                        val data = mapOf("home" to RfwHomeData.build(state, "lint", size.first, size.second, RfwImmersive(), RfwSchemeColors.Baseline, skin = skin))
                        val root = runtime.render(data = data)
                        if (root == null) failures.putIfAbsent("求值结果为空", "${style.label}${if (recommend) "" else " · 无推荐"}")
                        else maxNodes = maxOf(maxNodes, countNodes(root))
                        if (runtime.has(CATEGORY_PAGE)) {
                            count++
                            val page = runtime.render(CATEGORY_PAGE, data = mapOf("home" to RfwHomeData.build(state, "lint", size.first, size.second, RfwImmersive(), RfwSchemeColors.Baseline, categoryOpen = true, skin = skin)))
                            if (page == null) failures.putIfAbsent("二级分类页求值结果为空", style.label)
                            else maxNodes = maxOf(maxNodes, countNodes(page))
                        }
                    } catch (e: Exception) {
                        failures.putIfAbsent(e.message ?: e.javaClass.simpleName, "${style.label}${if (recommend) "" else " · 无推荐"}${if (filters) " · 筛选展开" else ""}")
                    }
                }
            }
            // 空列表 / 加载中
            listOf(LoadPhase.Loading, LoadPhase.Empty).forEach { phase ->
                count++
                try {
                    val state = RfwDemoData.state(listPhase = phase)
                    runtime.render(data = mapOf("home" to RfwHomeData.build(state, "lint", 400.0, 880.0, RfwImmersive(), RfwSchemeColors.Baseline, skin = skin)))
                } catch (e: Exception) {
                    failures.putIfAbsent(e.message ?: e.javaClass.simpleName, if (phase == LoadPhase.Loading) "加载中" else "空列表")
                }
            }
            failures.forEach { (message, scene) -> issues += Issue(Level.Error, 1, 1, "求值失败：$message", "场景：$scene") }
        }
        if (maxNodes > 1500) issues += Issue(Level.Warning, 1, 1, "单屏节点数 $maxNodes，滚动可能卡顿", "列表项里的装饰层尽量合并")

        val sorted = issues.sortedWith(compareBy<Issue> { it.level.ordinal }.thenBy { it.line })
        return Report(sorted, lines, library.declarations.size, count, maxNodes, true)
    }

    private fun declarationLines(source: String): Map<String, Int> {
        val out = HashMap<String, Int>()
        Regex("""^\s*widget\s+([A-Za-z_]\w*)""", RegexOption.MULTILINE).findAll(source).forEach { m ->
            val line = source.substring(0, m.range.first).count { it == '\n' } + 1
            out.putIfAbsent(m.groupValues[1], line)
        }
        return out
    }

    private fun walk(
        node: Any?,
        decl: RfwWidgetDeclaration,
        declarations: Map<String, RfwWidgetDeclaration>,
        issues: MutableList<Issue>,
        used: MutableSet<String>,
        line: Int = 0,
    ) {
        when (node) {
            null -> Unit
            is RfwConstructorCall -> {
                val l = node.location?.line ?: line
                val c = node.location?.column ?: 1
                val schema = RfwSchema.WIDGETS[node.name]
                when {
                    node.name in declarations -> used += node.name
                    schema == null -> issues += Issue(
                        Level.Error, l, c, "未知组件 ${node.name}",
                        suggestion(node.name, RfwSchema.WIDGETS.keys + declarations.keys)?.let { "是不是想写 $it？" },
                    )
                }
                if (schema != null) {
                    node.arguments.forEach { (key, value) ->
                        val type = schema[key]
                        if (type == null) {
                            issues += Issue(
                                Level.Warning, l, c, "${node.name} 没有参数 $key",
                                suggestion(key, schema.keys)?.let { "是不是想写 $it？" } ?: "CM Video 会忽略它",
                            )
                        } else {
                            checkLiteral(node.name, key, type, value, l, c, issues)
                        }
                    }
                }
                node.arguments.values.forEach { walk(it, decl, declarations, issues, used, l) }
            }
            is RfwSwitch -> {
                walk(node.value, decl, declarations, issues, used, line)
                node.cases.values.forEach { walk(it, decl, declarations, issues, used, line) }
            }
            is RfwLoop -> {
                walk(node.collection, decl, declarations, issues, used, line)
                walk(node.template, decl, declarations, issues, used, line)
            }
            is RfwEventHandler -> {
                if (node.name !in RfwSchema.EVENTS) {
                    issues += Issue(Level.Warning, line.coerceAtLeast(1), 1, "宿主不处理事件 \"${node.name}\"", suggestion(node.name, RfwSchema.EVENTS)?.let { "是不是想写 $it？" })
                }
                node.arguments.values.forEach { walk(it, decl, declarations, issues, used, line) }
            }
            is RfwDataReference -> {
                if (node.parts.firstOrNull() != "home") {
                    issues += Issue(Level.Warning, line.coerceAtLeast(1), 1, "data.${node.parts.joinToString(".")} 不存在", "数据都在 data.home 下")
                } else if (node.parts.size > 1 && node.parts[1] !in RfwSchema.HOME_FIELDS) {
                    issues += Issue(
                        Level.Warning, line.coerceAtLeast(1), 1, "data.home.${node.parts[1]} 不存在",
                        suggestion(node.parts[1], RfwSchema.HOME_FIELDS)?.let { "是不是想写 $it？" },
                    )
                }
            }
            is RfwWidgetBuilderDeclaration -> walk(node.child, decl, declarations, issues, used, line)
            is RfwSetState -> walk(node.value, decl, declarations, issues, used, line)
            is List<*> -> node.forEach { walk(it, decl, declarations, issues, used, line) }
            is Map<*, *> -> node.values.forEach { walk(it, decl, declarations, issues, used, line) }
        }
    }

    /** 字面量类型检查：只看写死的值，引用/分支在运行时才知道 */
    private fun checkLiteral(widget: String, key: String, type: String, value: Any?, line: Int, column: Int, issues: MutableList<Issue>) {
        when (type) {
            "D" -> if (value is Long) {
                issues += Issue(Level.Warning, line, column, "$widget.$key 写成了整数 $value", "rfw 只认小数，CM Video 会忽略它，改成 $value.0")
            } else if (value is String) {
                issues += Issue(Level.Warning, line, column, "$widget.$key 需要数字，写成了字符串")
            }
            "I", "C" -> if (value is Double) {
                issues += Issue(Level.Warning, line, column, "$widget.$key 需要整数，写成了小数 $value", "CM Video 会忽略它")
            } else if (value is String) {
                issues += Issue(Level.Warning, line, column, "$widget.$key 需要${if (type == "C") "颜色值如 0xFFRRGGBB" else "整数"}，写成了字符串")
            }
            "B" -> if (value is String || value is Long || value is Double) {
                issues += Issue(Level.Warning, line, column, "$widget.$key 需要 true / false")
            }
            "A" -> if (value is Map<*, *>) {
                val x = value["x"] ?: value["start"]
                val y = value["y"]
                if (x is Long || y is Long) issues += Issue(Level.Warning, line, column, "$widget.$key 的 x / y 要写成小数，如 { x: 0.0, y: -1.0 }", "整数会让整个对齐被忽略")
            }
            "P" -> if (value is List<*> && value.any { it is Long }) {
                issues += Issue(Level.Warning, line, column, "$widget.$key 里有整数", "边距要写成小数，如 [ 16.0, 8.0 ]，整数会被忽略")
            }
        }
    }

    /** 编辑距离最近的候选，用于“是不是想写 xxx” */
    private fun suggestion(name: String, candidates: Collection<String>): String? {
        val lower = name.lowercase()
        candidates.firstOrNull { it.lowercase() == lower }?.let { return it }
        return candidates
            .map { it to distance(lower, it.lowercase()) }
            .filter { it.second <= maxOf(1, name.length / 3) }
            .minByOrNull { it.second }
            ?.first
    }

    private fun distance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    private fun countNodes(element: RfwElement): Int {
        var count = 1
        element.args.values.forEach { value ->
            when (value) {
                is RfwElement -> count += countNodes(value)
                is List<*> -> value.forEach { if (it is RfwElement) count += countNodes(it) }
            }
        }
        return count
    }
}
