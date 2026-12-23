package com.github.tvbox.osc.mobile.ui.home.rfw

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Flutter 盒约束布局在 Compose 上的逐行复刻。
 *
 * Compose 的 Constraints 和 Flutter 的 BoxConstraints 是同一套模型（父给 min/max，子选尺寸，
 * 父摆位置），差别只在实现细节：每个 RenderObject 怎么改约束、怎么定尺寸。这里每个函数都对着
 * Flutter 框架源码（RenderPadding / RenderConstrainedBox / RenderPositionedBox / RenderFlex /
 * RenderStack / RenderAspectRatio …）写，主题在两边才会排出同一个结果。
 *
 * 单位：Compose 用整数像素，Flutter 用逻辑像素浮点。这里统一在像素上算，
 * 逻辑像素 × density 后四舍五入，误差不超过 1px。
 */

internal const val INF = Constraints.Infinity

internal fun Density.px(v: Float): Int = if (v.isInfinite()) INF else (v * density).roundToInt()

internal fun Density.pxF(v: Float): Float = v * density

private fun finite(v: Int) = v != INF

/** 安全构造：Flutter 里会抛错的情况（min 无穷、min>max）这里收敛成最接近的合法值 */
internal fun fc(minW: Int, maxW: Int, minH: Int, maxH: Int): Constraints {
    val mxW = if (maxW == INF) INF else maxW.coerceAtLeast(0)
    val mxH = if (maxH == INF) INF else maxH.coerceAtLeast(0)
    val mnW = (if (minW == INF) (if (mxW == INF) 0 else mxW) else minW.coerceAtLeast(0)).let { if (mxW != INF) it.coerceAtMost(mxW) else it }
    val mnH = (if (minH == INF) (if (mxH == INF) 0 else mxH) else minH.coerceAtLeast(0)).let { if (mxH != INF) it.coerceAtMost(mxH) else it }
    return Constraints(mnW, mxW, mnH, mxH)
}

internal fun Constraints.loosenF(): Constraints = fc(0, maxWidth, 0, maxHeight)

/** BoxConstraints.deflate */
internal fun Constraints.deflateF(l: Int, t: Int, r: Int, b: Int): Constraints {
    val h = l + r
    val v = t + b
    val dMinW = max(0, minWidth - h)
    val dMinH = max(0, minHeight - v)
    return fc(
        dMinW,
        if (finite(maxWidth)) max(dMinW, maxWidth - h) else INF,
        dMinH,
        if (finite(maxHeight)) max(dMinH, maxHeight - v) else INF,
    )
}

internal fun Constraints.constrainW(w: Int): Int = if (w == INF) (if (finite(maxWidth)) maxWidth else minWidth) else w.coerceIn(minWidth, maxWidth)
internal fun Constraints.constrainH(h: Int): Int = if (h == INF) (if (finite(maxHeight)) maxHeight else minHeight) else h.coerceIn(minHeight, maxHeight)

/** additional.enforce(incoming)：把附加约束夹进父约束 */
internal fun Density.enforce(add: RBoxConstraints, c: Constraints): Constraints {
    fun clampTo(v: Float, lo: Int, hi: Int): Int {
        val p = px(v)
        if (p == INF) return hi
        return if (hi == INF) max(p, lo) else p.coerceIn(lo, hi)
    }
    return fc(
        clampTo(add.minWidth, c.minWidth, c.maxWidth),
        clampTo(add.maxWidth, c.minWidth, c.maxWidth),
        clampTo(add.minHeight, c.minHeight, c.maxHeight),
        clampTo(add.maxHeight, c.minHeight, c.maxHeight),
    )
}

/** Alignment.alongOffset */
internal fun alongX(a: RAlign, free: Int): Int = (free / 2f + a.x * free / 2f).roundToInt()
internal fun alongY(a: RAlign, free: Int): Int = (free / 2f + a.y * free / 2f).roundToInt()

private fun List<Measurable>.single(): Measurable? = firstOrNull()

/** 记录本次布局是否有子节点越界，Stack/Text 这类默认 hardEdge 的组件才在越界时裁剪 */
internal class OverflowFlag {
    var overflow = false
}

internal fun Modifier.clipOnOverflow(flag: OverflowFlag): Modifier = drawWithContent {
    if (flag.overflow) {
        drawContext.canvas.save()
        drawContext.canvas.clipRect(0f, 0f, size.width, size.height)
        drawContent()
        drawContext.canvas.restore()
    } else {
        drawContent()
    }
}

// ============================================================ 单子节点

/** RenderProxyBox：约束原样下传，尺寸跟子节点；没子节点取 constraints.smallest */
@Composable
internal fun FProxy(modifier: Modifier = Modifier, content: (@Composable () -> Unit)?) {
    Layout(content = { content?.invoke() }, modifier = modifier) { ms, c ->
        val p = ms.single()?.measure(c)
        if (p == null) layout(c.minWidth, c.minHeight) {}
        else layout(c.constrainW(p.width), c.constrainH(p.height)) { p.place(0, 0) }
    }
}

/** RenderPadding */
@Composable
internal fun FPadding(padding: REdges, modifier: Modifier = Modifier, content: (@Composable () -> Unit)?) {
    Layout(content = { content?.invoke() }, modifier = modifier) { ms, c ->
        val l = px(padding.left)
        val t = px(padding.top)
        val r = px(padding.right)
        val b = px(padding.bottom)
        val m = ms.single()
        if (m == null) {
            layout(c.constrainW(l + r), c.constrainH(t + b)) {}
        } else {
            val p = m.measure(c.deflateF(l, t, r, b))
            layout(c.constrainW(l + r + p.width), c.constrainH(t + b + p.height)) { p.place(l, t) }
        }
    }
}

/** RenderConstrainedBox */
@Composable
internal fun FConstrained(add: RBoxConstraints, modifier: Modifier = Modifier, content: (@Composable () -> Unit)?) {
    Layout(content = { content?.invoke() }, modifier = modifier) { ms, c ->
        val inner = enforce(add, c)
        val p = ms.single()?.measure(inner)
        if (p == null) layout(inner.constrainW(0), inner.constrainH(0)) {}
        else layout(p.width, p.height) { p.place(0, 0) }
    }
}

/** RenderLimitedBox：只在父约束无界时生效 */
@Composable
internal fun FLimited(maxWidth: Float, maxHeight: Float, modifier: Modifier = Modifier, content: (@Composable () -> Unit)?) {
    Layout(content = { content?.invoke() }, modifier = modifier) { ms, c ->
        val limited = fc(
            c.minWidth,
            if (c.hasBoundedWidth) c.maxWidth else max(c.minWidth, px(maxWidth)),
            c.minHeight,
            if (c.hasBoundedHeight) c.maxHeight else max(c.minHeight, px(maxHeight)),
        )
        val p = ms.single()?.measure(limited)
        if (p == null) layout(limited.constrainW(0), limited.constrainH(0)) {}
        else layout(c.constrainW(p.width), c.constrainH(p.height)) { p.place(0, 0) }
    }
}

/** RenderPositionedBox（Align / Center） */
@Composable
internal fun FAlign(
    alignment: RAlign,
    widthFactor: Float? = null,
    heightFactor: Float? = null,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)?,
) {
    Layout(content = { content?.invoke() }, modifier = modifier) { ms, c ->
        val shrinkW = widthFactor != null || !c.hasBoundedWidth
        val shrinkH = heightFactor != null || !c.hasBoundedHeight
        val m = ms.single()
        if (m == null) {
            layout(c.constrainW(if (shrinkW) 0 else INF), c.constrainH(if (shrinkH) 0 else INF)) {}
        } else {
            val p = m.measure(c.loosenF())
            val w = c.constrainW(if (shrinkW) (p.width * (widthFactor ?: 1f)).roundToInt() else INF)
            val h = c.constrainH(if (shrinkH) (p.height * (heightFactor ?: 1f)).roundToInt() else INF)
            layout(w, h) { p.place(alongX(alignment, w - p.width), alongY(alignment, h - p.height)) }
        }
    }
}

/** RenderAspectRatio */
@Composable
internal fun FAspectRatio(ratio: Float, modifier: Modifier = Modifier, content: (@Composable () -> Unit)?) {
    Layout(content = { content?.invoke() }, modifier = modifier) { ms, c ->
        val ar = if (ratio > 0f && ratio.isFinite()) ratio else 1f
        val (w, h) = if (c.hasFixedWidth && c.hasFixedHeight) {
            c.minWidth to c.minHeight
        } else {
            var width: Float
            var height: Float
            if (c.hasBoundedWidth) {
                width = c.maxWidth.toFloat()
                height = width / ar
            } else {
                height = if (c.hasBoundedHeight) c.maxHeight.toFloat() else 0f
                width = height * ar
            }
            if (c.hasBoundedWidth && width > c.maxWidth) { width = c.maxWidth.toFloat(); height = width / ar }
            if (c.hasBoundedHeight && height > c.maxHeight) { height = c.maxHeight.toFloat(); width = height * ar }
            if (width < c.minWidth) { width = c.minWidth.toFloat(); height = width / ar }
            if (height < c.minHeight) { height = c.minHeight.toFloat(); width = height * ar }
            c.constrainW(width.roundToInt()) to c.constrainH(height.roundToInt())
        }
        val p = ms.single()?.measure(Constraints.fixed(w, h))
        layout(w, h) { p?.place(0, 0) }
    }
}

/** RenderFractionallySizedOverflowBox */
@Composable
internal fun FFractional(
    alignment: RAlign,
    widthFactor: Float?,
    heightFactor: Float?,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)?,
) {
    Layout(content = { content?.invoke() }, modifier = modifier) { ms, c ->
        var minW = c.minWidth
        var maxW = c.maxWidth
        if (widthFactor != null && c.hasBoundedWidth) {
            val w = (c.maxWidth * widthFactor).roundToInt()
            minW = w; maxW = w
        }
        var minH = c.minHeight
        var maxH = c.maxHeight
        if (heightFactor != null && c.hasBoundedHeight) {
            val h = (c.maxHeight * heightFactor).roundToInt()
            minH = h; maxH = h
        }
        val p = ms.single()?.measure(fc(minW, maxW, minH, maxH))
        val w = c.constrainW(p?.width ?: 0)
        val h = c.constrainH(p?.height ?: 0)
        layout(w, h) { p?.place(alongX(alignment, w - p.width), alongY(alignment, h - p.height)) }
    }
}

/** RenderFittedBox：子节点无约束布局，再整体缩放 */
@Composable
internal fun FFitted(
    fit: String,
    alignment: RAlign,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)?,
) {
    Layout(content = { content?.invoke() }, modifier = modifier) { ms, c ->
        val m = ms.single()
        if (m == null) return@Layout layout(c.minWidth, c.minHeight) {}
        val p = m.measure(Constraints())
        val cw = p.width.coerceAtLeast(1).toFloat()
        val ch = p.height.coerceAtLeast(1).toFloat()
        // constrainSizeAndAttemptToPreserveAspectRatio
        var w = cw
        var h = ch
        val ar = cw / ch
        if (c.hasBoundedWidth && w > c.maxWidth) { w = c.maxWidth.toFloat(); h = w / ar }
        if (c.hasBoundedHeight && h > c.maxHeight) { h = c.maxHeight.toFloat(); w = h * ar }
        if (w < c.minWidth) { w = c.minWidth.toFloat(); h = w / ar }
        if (h < c.minHeight) { h = c.minHeight.toFloat(); w = h * ar }
        val outW = c.constrainW(w.roundToInt())
        val outH = c.constrainH(h.roundToInt())
        val sx: Float
        val sy: Float
        when (fit) {
            "fill" -> { sx = outW / cw; sy = outH / ch }
            "cover" -> { val s = max(outW / cw, outH / ch); sx = s; sy = s }
            "fitWidth" -> { sx = outW / cw; sy = sx }
            "fitHeight" -> { sy = outH / ch; sx = sy }
            "none" -> { sx = 1f; sy = 1f }
            "scaleDown" -> { val s = minOf(1f, minOf(outW / cw, outH / ch)); sx = s; sy = s }
            else -> { val s = minOf(outW / cw, outH / ch); sx = s; sy = s }
        }
        val dw = cw * sx
        val dh = ch * sy
        val ox = (outW - dw) / 2f + alignment.x * (outW - dw) / 2f
        val oy = (outH - dh) / 2f + alignment.y * (outH - dh) / 2f
        layout(outW, outH) {
            p.placeWithLayer(0, 0) {
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                scaleX = sx
                scaleY = sy
                translationX = ox
                translationY = oy
            }
        }
    }
}

/** 强制子节点用固定尺寸（PageView 页、Grid 格子、ListView 交叉轴） */
@Composable
internal fun FForce(
    modifier: Modifier = Modifier,
    transform: Density.(Constraints) -> Constraints,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { ms, c ->
        val inner = transform(c)
        val p = ms.single()?.measure(inner)
        val w = if (inner.hasFixedWidth) inner.minWidth else (p?.width ?: inner.minWidth)
        val h = if (inner.hasFixedHeight) inner.minHeight else (p?.height ?: inner.minHeight)
        layout(w, h) { p?.place(0, 0) }
    }
}

// ============================================================ Flex

internal enum class MainAlign { Start, End, Center, SpaceBetween, SpaceAround, SpaceEvenly }
internal enum class CrossAlign { Start, End, Center, Stretch, Baseline }

internal data class FlexInfo(val flex: Int, val tight: Boolean)

/** RenderFlex.performLayout + _computeSizes */
@Composable
internal fun FFlex(
    horizontal: Boolean,
    mainAlign: MainAlign,
    mainMax: Boolean,
    crossAlign: CrossAlign,
    reverse: Boolean,
    flexes: List<FlexInfo?>,
    modifier: Modifier = Modifier,
    children: List<@Composable () -> Unit>,
) {
    if (children.isEmpty()) {
        FFlexEmpty(horizontal, mainMax, modifier)
        return
    }
    Layout(contents = children, modifier = modifier) { groups, c ->
        val n = groups.size
        val maxMain = if (horizontal) c.maxWidth else c.maxHeight
        val maxCross = if (horizontal) c.maxHeight else c.maxWidth
        val canFlex = maxMain != INF
        val stretch = crossAlign == CrossAlign.Stretch && maxCross != INF
        fun cons(minMain: Int, maxMainC: Int): Constraints {
            val minCross = if (stretch) maxCross else 0
            return if (horizontal) fc(minMain, maxMainC, minCross, maxCross) else fc(minCross, maxCross, minMain, maxMainC)
        }
        fun main(p: Placeable) = if (horizontal) p.width else p.height
        fun cross(p: Placeable) = if (horizontal) p.height else p.width

        val placeables = arrayOfNulls<Placeable>(n)
        var totalFlex = 0
        var allocated = 0
        var crossSize = 0
        var lastFlex = -1
        for (i in 0 until n) {
            val f = flexes.getOrNull(i)?.flex ?: 0
            if (f > 0) {
                totalFlex += f
                lastFlex = i
            } else {
                val m = groups[i].firstOrNull() ?: continue
                val p = m.measure(cons(0, INF))
                placeables[i] = p
                allocated += main(p)
                crossSize = max(crossSize, cross(p))
            }
        }
        val freeSpace = max(0, (if (canFlex) maxMain else 0) - allocated)
        if (totalFlex > 0) {
            val spacePerFlex = if (canFlex) freeSpace.toFloat() / totalFlex else Float.NaN
            var allocatedFlexSpace = 0
            for (i in 0 until n) {
                val info = flexes.getOrNull(i) ?: continue
                if (info.flex <= 0) continue
                val m = groups[i].firstOrNull() ?: continue
                val maxChild = if (canFlex) {
                    if (i == lastFlex) freeSpace - allocatedFlexSpace else (spacePerFlex * info.flex).roundToInt()
                } else INF
                val minChild = if (info.tight && maxChild != INF) maxChild else 0
                val p = m.measure(cons(minChild, maxChild))
                placeables[i] = p
                allocated += main(p)
                if (maxChild != INF) allocatedFlexSpace += maxChild
                crossSize = max(crossSize, cross(p))
            }
        }
        if (stretch) crossSize = max(crossSize, maxCross)
        val idealMain = if (canFlex && mainMax) maxMain else allocated
        val width = if (horizontal) c.constrainW(idealMain) else c.constrainW(crossSize)
        val height = if (horizontal) c.constrainH(crossSize) else c.constrainH(idealMain)
        val actualMain = if (horizontal) width else height
        val actualCross = if (horizontal) height else width
        val remaining = max(0, actualMain - allocated).toFloat()
        val count = placeables.count { it != null }
        val (leading, between) = when (mainAlign) {
            MainAlign.Start -> 0f to 0f
            MainAlign.End -> remaining to 0f
            MainAlign.Center -> remaining / 2f to 0f
            MainAlign.SpaceBetween -> 0f to (if (count > 1) remaining / (count - 1) else 0f)
            MainAlign.SpaceAround -> (if (count > 0) remaining / count else 0f).let { it / 2f to it }
            MainAlign.SpaceEvenly -> (if (count > 0) remaining / (count + 1) else 0f).let { it to it }
        }
        layout(width, height) {
            var pos = leading
            val order = if (reverse) (n - 1 downTo 0) else (0 until n)
            for (i in order) {
                val p = placeables[i] ?: continue
                val cp = when (crossAlign) {
                    CrossAlign.End -> actualCross - cross(p)
                    CrossAlign.Center -> ((actualCross - cross(p)) / 2f).roundToInt()
                    else -> 0
                }
                val mainPos = if (reverse) (actualMain - pos.roundToInt() - main(p)) else pos.roundToInt()
                if (horizontal) p.place(mainPos, cp) else p.place(cp, mainPos)
                pos += main(p) + between
            }
        }
    }
}

@Composable
private fun FFlexEmpty(horizontal: Boolean, mainMax: Boolean, modifier: Modifier) {
    Layout(content = {}, modifier = modifier) { _, c ->
        val main = if (horizontal) c.maxWidth else c.maxHeight
        val ideal = if (main != INF && mainMax) main else 0
        if (horizontal) layout(c.constrainW(ideal), c.minHeight) {} else layout(c.minWidth, c.constrainH(ideal)) {}
    }
}

// ============================================================ Stack

internal data class PosInfo(
    val left: Float?,
    val top: Float?,
    val right: Float?,
    val bottom: Float?,
    val width: Float?,
    val height: Float?,
)

/** RenderStack；fit = loose / expand / passthrough */
@Composable
internal fun FStack(
    alignment: RAlign,
    fit: String,
    clip: Boolean,
    positions: List<PosInfo?>,
    modifier: Modifier = Modifier,
    children: List<@Composable () -> Unit>,
) {
    val flag = remember { OverflowFlag() }
    val m = if (clip) modifier.clipOnOverflow(flag) else modifier
    if (children.isEmpty()) {
        Layout(content = {}, modifier = m) { _, c ->
            layout(
                if (c.hasBoundedWidth) c.maxWidth else c.minWidth,
                if (c.hasBoundedHeight) c.maxHeight else c.minHeight,
            ) {}
        }
        return
    }
    Layout(contents = children, modifier = m) { groups, c ->
        val nonPos = when (fit) {
            "expand" -> fc(
                if (c.hasBoundedWidth) c.maxWidth else c.minWidth, c.maxWidth,
                if (c.hasBoundedHeight) c.maxHeight else c.minHeight, c.maxHeight,
            )
            "passthrough" -> c
            else -> c.loosenF()
        }
        var w = c.minWidth
        var h = c.minHeight
        var hasNonPos = false
        val placeables = arrayOfNulls<Placeable>(groups.size)
        groups.forEachIndexed { i, g ->
            if (positions.getOrNull(i) != null) return@forEachIndexed
            val ms = g.firstOrNull() ?: return@forEachIndexed
            hasNonPos = true
            val p = ms.measure(nonPos)
            placeables[i] = p
            w = max(w, p.width)
            h = max(h, p.height)
        }
        val sw: Int
        val sh: Int
        if (hasNonPos) {
            sw = w; sh = h
        } else {
            sw = if (c.hasBoundedWidth) c.maxWidth else c.minWidth
            sh = if (c.hasBoundedHeight) c.maxHeight else c.minHeight
        }
        val offsets = arrayOfNulls<IntArray>(groups.size)
        var overflow = false
        groups.forEachIndexed { i, g ->
            val pos = positions.getOrNull(i)
            if (pos == null) {
                val p = placeables[i] ?: return@forEachIndexed
                offsets[i] = intArrayOf(alongX(alignment, sw - p.width), alongY(alignment, sh - p.height))
            } else {
                val ms = g.firstOrNull() ?: return@forEachIndexed
                val l = pos.left?.let { px(it) }
                val r = pos.right?.let { px(it) }
                val t = pos.top?.let { px(it) }
                val b = pos.bottom?.let { px(it) }
                val tw = when {
                    l != null && r != null -> max(0, sw - r - l)
                    pos.width != null -> px(pos.width)
                    else -> null
                }
                val th = when {
                    t != null && b != null -> max(0, sh - b - t)
                    pos.height != null -> px(pos.height)
                    else -> null
                }
                val p = ms.measure(fc(tw ?: 0, tw ?: INF, th ?: 0, th ?: INF))
                placeables[i] = p
                val x = l ?: r?.let { sw - it - p.width } ?: alongX(alignment, sw - p.width)
                val y = t ?: b?.let { sh - it - p.height } ?: alongY(alignment, sh - p.height)
                offsets[i] = intArrayOf(x, y)
            }
            val p = placeables[i]
            val o = offsets[i]
            if (p != null && o != null && (o[0] < 0 || o[1] < 0 || o[0] + p.width > sw || o[1] + p.height > sh)) {
                overflow = true
            }
        }
        flag.overflow = overflow
        layout(sw, sh) {
            placeables.forEachIndexed { i, p ->
                val o = offsets[i] ?: return@forEachIndexed
                p?.place(o[0], o[1])
            }
        }
    }
}

// ============================================================ Wrap

/** RenderWrap（只实现 LTR + verticalDirection.down） */
@Composable
internal fun FWrap(
    horizontal: Boolean,
    alignment: MainAlign,
    spacing: Float,
    runAlignment: MainAlign,
    runSpacing: Float,
    crossAlign: CrossAlign,
    modifier: Modifier = Modifier,
    children: List<@Composable () -> Unit>,
) {
    Layout(contents = children, modifier = modifier) { groups, c ->
        val sp = px(spacing)
        val rsp = px(runSpacing)
        val mainLimit = if (horizontal) c.maxWidth else c.maxHeight
        val childC = if (horizontal) fc(0, c.maxWidth, 0, INF) else fc(0, INF, 0, c.maxHeight)
        val ps = groups.mapNotNull { it.firstOrNull()?.measure(childC) }
        fun main(p: Placeable) = if (horizontal) p.width else p.height
        fun cross(p: Placeable) = if (horizontal) p.height else p.width
        class Run(val items: MutableList<Placeable> = ArrayList(), var main: Int = 0, var cross: Int = 0)
        val runs = ArrayList<Run>()
        var cur = Run()
        ps.forEach { p ->
            val add = if (cur.items.isEmpty()) main(p) else sp + main(p)
            if (cur.items.isNotEmpty() && mainLimit != INF && cur.main + add > mainLimit) {
                runs += cur
                cur = Run()
            }
            cur.main += if (cur.items.isEmpty()) main(p) else sp + main(p)
            cur.cross = max(cur.cross, cross(p))
            cur.items += p
        }
        if (cur.items.isNotEmpty()) runs += cur
        val mainExtent = runs.maxOfOrNull { it.main } ?: 0
        val crossExtent = runs.sumOf { it.cross } + rsp * (runs.size - 1).coerceAtLeast(0)
        val w = if (horizontal) c.constrainW(mainExtent) else c.constrainW(crossExtent)
        val h = if (horizontal) c.constrainH(crossExtent) else c.constrainH(mainExtent)
        val containerMain = if (horizontal) w else h
        val containerCross = if (horizontal) h else w
        val crossFree = max(0, containerCross - crossExtent).toFloat()
        val runCount = runs.size
        val (runLead, runBetweenExtra) = spaceFor(runAlignment, crossFree, runCount)
        layout(w, h) {
            var crossPos = runLead
            runs.forEach { run ->
                val free = max(0, containerMain - run.main).toFloat()
                val (lead, betweenExtra) = spaceFor(alignment, free, run.items.size)
                var mainPos = lead
                run.items.forEach { p ->
                    val cOff = when (crossAlign) {
                        CrossAlign.End -> run.cross - cross(p)
                        CrossAlign.Center -> (run.cross - cross(p)) / 2
                        else -> 0
                    }
                    val x = if (horizontal) mainPos.roundToInt() else (crossPos.roundToInt() + cOff)
                    val y = if (horizontal) (crossPos.roundToInt() + cOff) else mainPos.roundToInt()
                    p.place(x, y)
                    mainPos += main(p) + sp + betweenExtra
                }
                crossPos += run.cross + rsp + runBetweenExtra
            }
        }
    }
}

private fun spaceFor(a: MainAlign, free: Float, count: Int): Pair<Float, Float> = when (a) {
    MainAlign.Start -> 0f to 0f
    MainAlign.End -> free to 0f
    MainAlign.Center -> free / 2f to 0f
    MainAlign.SpaceBetween -> 0f to (if (count > 1) free / (count - 1) else 0f)
    MainAlign.SpaceAround -> (if (count > 0) free / count else 0f).let { it / 2f to it }
    MainAlign.SpaceEvenly -> (if (count > 0) free / (count + 1) else 0f).let { it to it }
}
