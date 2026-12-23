package com.github.tvbox.osc.mobile.ui.home.rfw

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp as lerpColor
import kotlin.math.PI

/*
 * 参数解码：逐个对齐 rfw 1.1.3 的 ArgumentDecoders（PeekPro vendor 的版本与上游一致）。
 * 所有长度单位都是 Flutter 逻辑像素，Android 上等于 dp。
 */

private fun Any?.d(): Double? = RfwValues.strictDouble(this)
private fun Any?.l(): Long? = RfwValues.strictLong(this)
private fun Any?.m(): Map<*, *>? = this as? Map<*, *>
private fun Any?.ls(): List<*>? = this as? List<*>
private fun Any?.s(): String? = this as? String

internal fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Alignment；start 在 LTR 下等于 x */
data class RAlign(val x: Float, val y: Float) {
    companion object {
        val Center = RAlign(0f, 0f)
        val TopLeft = RAlign(-1f, -1f)
        val TopCenter = RAlign(0f, -1f)
        val CenterLeft = RAlign(-1f, 0f)
        val CenterRight = RAlign(1f, 0f)
        val BottomCenter = RAlign(0f, 1f)
    }

    fun lerp(o: RAlign, t: Float) = RAlign(lerpF(x, o.x, t), lerpF(y, o.y, t))
}

/** 四边距，left/top/right/bottom（STEB 已按 LTR 解析） */
data class REdges(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val horizontal: Float get() = left + right
    val vertical: Float get() = top + bottom
    val isZero: Boolean get() = left == 0f && top == 0f && right == 0f && bottom == 0f

    operator fun plus(o: REdges) = REdges(left + o.left, top + o.top, right + o.right, bottom + o.bottom)

    fun lerp(o: REdges, t: Float) =
        REdges(lerpF(left, o.left, t), lerpF(top, o.top, t), lerpF(right, o.right, t), lerpF(bottom, o.bottom, t))

    companion object {
        val Zero = REdges(0f, 0f, 0f, 0f)
        fun all(v: Float) = REdges(v, v, v, v)
    }
}

data class RRadius(val x: Float, val y: Float) {
    val isZero: Boolean get() = x <= 0f || y <= 0f
    fun lerp(o: RRadius, t: Float) = RRadius(lerpF(x, o.x, t), lerpF(y, o.y, t))

    companion object {
        val Zero = RRadius(0f, 0f)
    }
}

data class RCorners(val topLeft: RRadius, val topRight: RRadius, val bottomLeft: RRadius, val bottomRight: RRadius) {
    val isZero: Boolean get() = topLeft.isZero && topRight.isZero && bottomLeft.isZero && bottomRight.isZero
    fun lerp(o: RCorners, t: Float) = RCorners(
        topLeft.lerp(o.topLeft, t), topRight.lerp(o.topRight, t),
        bottomLeft.lerp(o.bottomLeft, t), bottomRight.lerp(o.bottomRight, t),
    )

    companion object {
        val Zero = RCorners(RRadius.Zero, RRadius.Zero, RRadius.Zero, RRadius.Zero)
        fun circular(r: Float) = RRadius(r, r).let { RCorners(it, it, it, it) }
    }
}

data class RSide(val color: Color, val width: Float, val visible: Boolean = true) {
    val effectiveWidth: Float get() = if (visible) width else 0f
    fun lerp(o: RSide, t: Float) = RSide(lerpColor(color, o.color, t), lerpF(width, o.width, t), o.visible)
}

data class RBorder(val left: RSide, val top: RSide, val right: RSide, val bottom: RSide) {
    val isUniform: Boolean get() = left == top && top == right && right == bottom
    /** BoxBorder.dimensions：Container 会把它加到内边距上 */
    val dimensions: REdges
        get() = REdges(left.effectiveWidth, top.effectiveWidth, right.effectiveWidth, bottom.effectiveWidth)

    fun lerp(o: RBorder, t: Float) =
        RBorder(left.lerp(o.left, t), top.lerp(o.top, t), right.lerp(o.right, t), bottom.lerp(o.bottom, t))
}

data class RShadow(
    val color: Color,
    val dx: Float,
    val dy: Float,
    val blurRadius: Float,
    val spreadRadius: Float,
) {
    fun lerp(o: RShadow, t: Float) = RShadow(
        lerpColor(color, o.color, t), lerpF(dx, o.dx, t), lerpF(dy, o.dy, t),
        lerpF(blurRadius, o.blurRadius, t), lerpF(spreadRadius, o.spreadRadius, t),
    )
}

enum class RTile { Clamp, Repeated, Mirror, Decal }

sealed class RGradient {
    abstract val colors: List<Color>
    abstract val stops: List<Float>?
    abstract val tile: RTile

    data class Linear(
        val begin: RAlign,
        val end: RAlign,
        override val colors: List<Color>,
        override val stops: List<Float>?,
        override val tile: RTile,
    ) : RGradient()

    data class Radial(
        val center: RAlign,
        val radius: Float,
        override val colors: List<Color>,
        override val stops: List<Float>?,
        override val tile: RTile,
    ) : RGradient()

    data class Sweep(
        val center: RAlign,
        val startAngle: Float,
        val endAngle: Float,
        override val colors: List<Color>,
        override val stops: List<Float>?,
        override val tile: RTile,
    ) : RGradient()

    /** Gradient.lerp：同类型同色数才逐项插值，否则直接跳到终值（Flutter 也是近似处理） */
    fun lerp(o: RGradient, t: Float): RGradient {
        if (this::class != o::class || colors.size != o.colors.size) return if (t < 0.5f) this else o
        val c = colors.indices.map { lerpColor(colors[it], o.colors[it], t) }
        val s = if (stops != null && o.stops != null && stops!!.size == o.stops!!.size) {
            stops!!.indices.map { lerpF(stops!![it], o.stops!![it], t) }
        } else o.stops
        return when (this) {
            is Linear -> (o as Linear).let { Linear(begin.lerp(it.begin, t), end.lerp(it.end, t), c, s, it.tile) }
            is Radial -> (o as Radial).let { Radial(center.lerp(it.center, t), lerpF(radius, it.radius, t), c, s, it.tile) }
            is Sweep -> (o as Sweep).let {
                Sweep(center.lerp(it.center, t), lerpF(startAngle, it.startAngle, t), lerpF(endAngle, it.endAngle, t), c, s, it.tile)
            }
        }
    }
}

data class RDecorationImage(val source: String, val fit: String?, val alignment: RAlign)

data class RDecoration(
    val color: Color? = null,
    val gradient: RGradient? = null,
    val corners: RCorners? = null,
    val border: RBorder? = null,
    val shadows: List<RShadow> = emptyList(),
    val circle: Boolean = false,
    val image: RDecorationImage? = null,
) {
    val padding: REdges get() = border?.dimensions ?: REdges.Zero

    /** BoxDecoration.lerp 的简化：结构一致时插值颜色/圆角/阴影/边框 */
    fun lerp(o: RDecoration, t: Float): RDecoration {
        if (t <= 0f) return this
        if (t >= 1f) return o
        val color = when {
            color != null && o.color != null -> lerpColor(color, o.color, t)
            color != null -> lerpColor(color, color.copy(alpha = 0f), t)
            o.color != null -> lerpColor(o.color.copy(alpha = 0f), o.color, t)
            else -> null
        }
        val gradient = when {
            gradient != null && o.gradient != null -> gradient.lerp(o.gradient, t)
            else -> if (t < 0.5f) gradient else o.gradient
        }
        val corners = when {
            corners != null && o.corners != null -> corners.lerp(o.corners, t)
            corners != null -> corners.lerp(RCorners.Zero, t)
            o.corners != null -> RCorners.Zero.lerp(o.corners, t)
            else -> null
        }
        val border = when {
            border != null && o.border != null -> border.lerp(o.border, t)
            else -> if (t < 0.5f) border else o.border
        }
        val shadows = if (shadows.size == o.shadows.size) {
            shadows.indices.map { shadows[it].lerp(o.shadows[it], t) }
        } else if (t < 0.5f) shadows else o.shadows
        return RDecoration(color, gradient, corners, border, shadows, o.circle, o.image)
    }
}

/** BoxConstraints，单位逻辑像素，max 可以是正无穷 */
data class RBoxConstraints(
    val minWidth: Float = 0f,
    val maxWidth: Float = Float.POSITIVE_INFINITY,
    val minHeight: Float = 0f,
    val maxHeight: Float = Float.POSITIVE_INFINITY,
) {
    val isTight: Boolean get() = minWidth >= maxWidth && minHeight >= maxHeight

    /** BoxConstraints.tighten */
    fun tighten(width: Float?, height: Float?) = RBoxConstraints(
        minWidth = width?.coerceIn(minWidth, maxWidth) ?: minWidth,
        maxWidth = width?.coerceIn(minWidth, maxWidth) ?: maxWidth,
        minHeight = height?.coerceIn(minHeight, maxHeight) ?: minHeight,
        maxHeight = height?.coerceIn(minHeight, maxHeight) ?: maxHeight,
    )

    fun lerp(o: RBoxConstraints, t: Float): RBoxConstraints {
        fun f(a: Float, b: Float) = if (a.isInfinite() || b.isInfinite()) (if (t < 0.5f) a else b) else lerpF(a, b, t)
        return RBoxConstraints(f(minWidth, o.minWidth), f(maxWidth, o.maxWidth), f(minHeight, o.minHeight), f(maxHeight, o.maxHeight))
    }

    companion object {
        fun tightFor(width: Float?, height: Float?) = RBoxConstraints(
            minWidth = width ?: 0f,
            maxWidth = width ?: Float.POSITIVE_INFINITY,
            minHeight = height ?: 0f,
            maxHeight = height ?: Float.POSITIVE_INFINITY,
        )
    }
}

data class RTextShadow(val color: Color, val dx: Float, val dy: Float, val blurRadius: Float)

/** TextStyle 里 rfw 会解析的字段，null 表示继承 */
data class RTextStyle(
    val color: Color? = null,
    val backgroundColor: Color? = null,
    val fontSize: Float? = null,
    val fontWeight: Int? = null,
    val italic: Boolean? = null,
    val letterSpacing: Float? = null,
    val wordSpacing: Float? = null,
    val height: Float? = null,
    val leadingEven: Boolean? = null,
    val shadows: List<RTextShadow>? = null,
    val decoration: Set<String>? = null,
    val decorationColor: Color? = null,
    val decorationStyle: String? = null,
    val decorationThickness: Float? = null,
    val fontFamily: String? = null,
) {
    /** TextStyle.merge：other 的非空字段覆盖自己 */
    fun merge(other: RTextStyle?): RTextStyle {
        if (other == null) return this
        return RTextStyle(
            color = other.color ?: color,
            backgroundColor = other.backgroundColor ?: backgroundColor,
            fontSize = other.fontSize ?: fontSize,
            fontWeight = other.fontWeight ?: fontWeight,
            italic = other.italic ?: italic,
            letterSpacing = other.letterSpacing ?: letterSpacing,
            wordSpacing = other.wordSpacing ?: wordSpacing,
            height = other.height ?: height,
            leadingEven = other.leadingEven ?: leadingEven,
            shadows = other.shadows ?: shadows,
            decoration = other.decoration ?: decoration,
            decorationColor = other.decorationColor ?: decorationColor,
            decorationStyle = other.decorationStyle ?: decorationStyle,
            decorationThickness = other.decorationThickness ?: decorationThickness,
            fontFamily = other.fontFamily ?: fontFamily,
        )
    }
}

object RfwArgs {

    fun color(value: Any?): Color? = value.l()?.let { Color((it and 0xFFFFFFFFL).toInt()) }

    /** ArgumentDecoders.alignment：x（或 start）和 y 都必须是小数 */
    fun alignment(value: Any?): RAlign? {
        val map = value.m() ?: return null
        val x = map["x"].d()
        val start = map["start"].d()
        val y = map["y"].d() ?: return null
        if (x == null && start == null) return null
        return RAlign((start ?: x!!).toFloat(), y.toFloat())
    }

    /** edgeInsets：[start, top, end, bottom]，缺省依次回落 */
    fun edgeInsets(value: Any?): REdges? {
        val list = value.ls() ?: return null
        val a = list.getOrNull(0).d() ?: return null
        val b = list.getOrNull(1).d()
        val c = list.getOrNull(2).d()
        val d = list.getOrNull(3).d()
        return REdges(a.toFloat(), (b ?: a).toFloat(), (c ?: a).toFloat(), (d ?: b ?: a).toFloat())
    }

    fun radius(value: Any?): RRadius? {
        val map = value.m() ?: return null
        val x = map["x"].d() ?: return null
        val y = map["y"].d() ?: x
        return RRadius(x.toFloat(), y.toFloat())
    }

    /** borderRadius：[topStart, topEnd, bottomStart, bottomEnd] */
    fun borderRadius(value: Any?): RCorners? {
        val list = value.ls() ?: return null
        val a = radius(list.getOrNull(0)) ?: return null
        val b = radius(list.getOrNull(1))
        val c = radius(list.getOrNull(2))
        val d = radius(list.getOrNull(3))
        return RCorners(topLeft = a, topRight = b ?: a, bottomLeft = c ?: a, bottomRight = d ?: b ?: a)
    }

    fun borderSide(value: Any?): RSide? {
        val map = value.m() ?: return null
        return RSide(
            color = color(map["color"]) ?: Color.Black,
            width = (map["width"].d() ?: 1.0).toFloat(),
            visible = map["style"].s() != "none",
        )
    }

    /** border：[start, top, end, bottom] */
    fun border(value: Any?): RBorder? {
        val list = value.ls() ?: return null
        val a = borderSide(list.getOrNull(0)) ?: return null
        val b = borderSide(list.getOrNull(1))
        val c = borderSide(list.getOrNull(2))
        val d = borderSide(list.getOrNull(3))
        return RBorder(left = a, top = b ?: a, right = c ?: a, bottom = d ?: b ?: a)
    }

    fun boxShadow(value: Any?): RShadow {
        val map = value.m() ?: return RShadow(Color.Black, 0f, 0f, 0f, 0f)
        val offset = map["offset"].m()
        val ox = offset?.get("x").d()
        val oy = offset?.get("y").d()
        val hasOffset = ox != null && oy != null
        return RShadow(
            color = color(map["color"]) ?: Color.Black,
            dx = if (hasOffset) ox!!.toFloat() else 0f,
            dy = if (hasOffset) oy!!.toFloat() else 0f,
            blurRadius = (map["blurRadius"].d() ?: 0.0).toFloat(),
            spreadRadius = (map["spreadRadius"].d() ?: 0.0).toFloat(),
        )
    }

    private fun shadows(value: Any?): List<RShadow> = value.ls()?.map(::boxShadow).orEmpty()

    private fun colors(value: Any?): List<Color> {
        val list = value.ls()
        if (list.isNullOrEmpty()) return listOf(Color.Black, Color.White)
        return list.map { color(it) ?: Color.Black }
    }

    private fun stops(value: Any?): List<Float>? {
        val list = value.ls()
        if (list.isNullOrEmpty()) return null
        return list.map { (it.d() ?: 0.0).toFloat() }
    }

    private fun tile(value: Any?): RTile = when (value.s()) {
        "repeated" -> RTile.Repeated
        "mirror" -> RTile.Mirror
        "decal" -> RTile.Decal
        else -> RTile.Clamp
    }

    fun gradient(value: Any?): RGradient? {
        val map = value.m() ?: return null
        return when (map["type"].s()) {
            "linear" -> RGradient.Linear(
                begin = alignment(map["begin"]) ?: RAlign.CenterLeft,
                end = alignment(map["end"]) ?: RAlign.CenterRight,
                colors = colors(map["colors"]),
                stops = stops(map["stops"]),
                tile = tile(map["tileMode"]),
            )
            "radial" -> RGradient.Radial(
                center = alignment(map["center"]) ?: RAlign.Center,
                radius = (map["radius"].d() ?: 0.5).toFloat(),
                colors = colors(map["colors"]),
                stops = stops(map["stops"]),
                tile = tile(map["tileMode"]),
            )
            "sweep" -> RGradient.Sweep(
                center = alignment(map["center"]) ?: RAlign.Center,
                startAngle = (map["startAngle"].d() ?: 0.0).toFloat(),
                endAngle = (map["endAngle"].d() ?: (PI * 2)).toFloat(),
                colors = colors(map["colors"]),
                stops = stops(map["stops"]),
                tile = tile(map["tileMode"]),
            )
            else -> null
        }
    }

    fun decoration(value: Any?): RDecoration? {
        val map = value.m() ?: return null
        return when (map["type"].s()) {
            "box" -> RDecoration(
                color = color(map["color"]),
                gradient = gradient(map["gradient"]),
                corners = borderRadius(map["borderRadius"]),
                border = border(map["border"]),
                shadows = shadows(map["boxShadow"]),
                circle = map["shape"].s() == "circle",
                image = decorationImage(map["image"]),
            )
            "shape" -> {
                val shape = map["shape"].m()
                val shapeType = shape?.get("type").s()
                val corners = borderRadius(shape?.get("borderRadius"))
                val sideBorder = borderSide(shape?.get("side"))?.let { RBorder(it, it, it, it) }
                RDecoration(
                    color = color(map["color"]),
                    gradient = gradient(map["gradient"]),
                    corners = when (shapeType) {
                        "stadium" -> RCorners.circular(Float.MAX_VALUE / 4)
                        else -> corners
                    },
                    border = sideBorder,
                    shadows = shadows(map["shadows"]),
                    circle = shapeType == "circle",
                    image = decorationImage(map["image"]),
                )
            }
            else -> null
        }
    }

    private fun decorationImage(value: Any?): RDecorationImage? {
        val map = value.m() ?: return null
        val source = map["source"].s() ?: return null
        return RDecorationImage(source, map["fit"].s(), alignment(map["alignment"]) ?: RAlign.Center)
    }

    fun boxConstraints(value: Any?): RBoxConstraints? {
        val map = value.m() ?: return null
        return RBoxConstraints(
            minWidth = (map["minWidth"].d() ?: 0.0).toFloat(),
            maxWidth = (map["maxWidth"].d() ?: Double.POSITIVE_INFINITY).toFloat(),
            minHeight = (map["minHeight"].d() ?: 0.0).toFloat(),
            maxHeight = (map["maxHeight"].d() ?: Double.POSITIVE_INFINITY).toFloat(),
        )
    }

    fun fontWeight(value: Any?): Int? = when (value.s()) {
        "w100" -> 100
        "w200" -> 200
        "w300" -> 300
        "w400" -> 400
        "w500" -> 500
        "w600" -> 600
        "w700" -> 700
        "w800" -> 800
        "w900" -> 900
        else -> null
    }

    fun textStyle(value: Any?): RTextStyle? {
        val map = value.m() ?: return null
        val decoration: Set<String>? = when (val raw = map["decoration"]) {
            is String -> setOf(raw)
            is List<*> -> raw.mapNotNull { it as? String }.toSet().takeIf { it.isNotEmpty() }
            else -> null
        }
        return RTextStyle(
            color = color(map["color"]),
            backgroundColor = color(map["backgroundColor"]),
            fontSize = map["fontSize"].d()?.toFloat(),
            fontWeight = fontWeight(map["fontWeight"]),
            italic = when (map["fontStyle"].s()) {
                "italic" -> true
                "normal" -> false
                else -> null
            },
            letterSpacing = map["letterSpacing"].d()?.toFloat(),
            wordSpacing = map["wordSpacing"].d()?.toFloat(),
            height = map["height"].d()?.toFloat(),
            leadingEven = when (map["leadingDistribution"].s()) {
                "even" -> true
                "proportional" -> false
                else -> null
            },
            shadows = map["shadows"].ls()?.map { shadow ->
                val s = boxShadow(shadow)
                RTextShadow(s.color, s.dx, s.dy, s.blurRadius)
            }?.takeIf { it.isNotEmpty() },
            decoration = decoration,
            decorationColor = color(map["decorationColor"]),
            decorationStyle = map["decorationStyle"].s(),
            decorationThickness = map["decorationThickness"].d()?.toFloat(),
            fontFamily = map["fontFamily"].s(),
        )
    }
}
