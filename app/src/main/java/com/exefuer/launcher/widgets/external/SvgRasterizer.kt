package com.exefuer.launcher.widgets.external

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.InputStreamReader
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/**
 * 极简 SVG 栅格化器：把第三方 `res/raw` 里的 SVG 转成位图，供卡片图标/背景使用。
 *
 * 支持子集：
 * - 元素：`svg`、`g`（仅分组，忽略 transform）、`path`、`circle`、`rect`、`line`、`polygon`
 * - 路径命令：`M L H V C S Q T A Z`（大小写均支持，含相对坐标）
 * - 样式：`fill` / `fill-opacity` / `stroke` / `stroke-width` / `opacity`（纯色；`none` 表示不画）
 *
 * 不支持（静默忽略，不影响其余内容）：渐变、滤镜、遮罩、clipPath、`use`、`text`、transform。
 * 解析失败返回 null，由调用方回退到内置图标/表盘配色。
 */
object SvgRasterizer {

    private const val TAG = "SvgRasterizer"

    /** 解析并绘制成方形位图；[sizePx] 为最终长边像素。 */
    fun rasterize(resources: Resources, rawResId: Int, sizePx: Int): ImageBitmap? {
        val shapes = runCatching { parse(resources, rawResId) }.getOrElse { error ->
            Log.w(TAG, "parse svg failed", error)
            return null
        }
        if (shapes.shapes.isEmpty()) return null

        val viewBox = shapes.viewBox
        val side = sizePx.coerceIn(16, 1024)
        val scale = side / maxOf(viewBox.width(), viewBox.height()).coerceAtLeast(1f)
        val bitmap = runCatching {
            Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null
        val canvas = Canvas(bitmap)
        canvas.translate(
            (side - viewBox.width() * scale) / 2f - viewBox.left * scale,
            (side - viewBox.height() * scale) / 2f - viewBox.top * scale,
        )
        canvas.scale(scale, scale)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        shapes.shapes.forEach { shape ->
            shape.fillColor?.let { color ->
                fillPaint.color = color
                canvas.drawPath(shape.path, fillPaint)
            }
            if (shape.strokeColor != null && shape.strokeWidth > 0f) {
                strokePaint.color = shape.strokeColor
                strokePaint.strokeWidth = shape.strokeWidth
                canvas.drawPath(shape.path, strokePaint)
            }
        }
        return bitmap.asImageBitmap()
    }

    // ------------------------------------------------------------- parsing

    private class ParsedSvg(val viewBox: RectF, val shapes: List<SvgShape>)

    private class SvgShape(
        val path: Path,
        val fillColor: Int?,
        val strokeColor: Int?,
        val strokeWidth: Float,
    )

    private fun parse(resources: Resources, rawResId: Int): ParsedSvg {
        // res/raw 里的 SVG 是原样复制的文本，不是编译后的二进制 XML，
        // 所以不能用 Resources.getXml()，要走 openRawResource + 通用 PullParser。
        resources.openRawResource(rawResId).use { input ->
            val parser = XmlPullParserFactory.newInstance()
                .apply { isNamespaceAware = false }
                .newPullParser()
                .apply { setInput(InputStreamReader(input, Charsets.UTF_8)) }
            return parseInternal(parser)
        }
    }

    private fun parseInternal(parser: XmlPullParser): ParsedSvg {
        val shapes = mutableListOf<SvgShape>()
        var viewBox = RectF(0f, 0f, 24f, 24f)
        var width = 0f
        var height = 0f

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.lowercase()) {
                    "svg" -> {
                        width = parseLength(parser.getAttributeValue(null, "width"))
                        height = parseLength(parser.getAttributeValue(null, "height"))
                        parser.getAttributeValue(null, "viewBox")
                            ?.split(Regex("[\\s,]+"))
                            ?.mapNotNull { it.toFloatOrNull() }
                            ?.takeIf { it.size == 4 }
                            ?.let { viewBox = RectF(it[0], it[1], it[0] + it[2], it[1] + it[3]) }
                    }

                    "path" -> {
                        val d = parser.getAttributeValue(null, "d") ?: continue
                        val path = Path()
                        if (PathDataParser.parse(d, path)) {
                            shapes += buildShape(path, parser)
                        }
                    }

                    "circle" -> {
                        val cx = parser.float("cx")
                        val cy = parser.float("cy")
                        val r = parser.float("r")
                        if (r > 0f) shapes += buildShape(circlePath(cx, cy, r), parser)
                    }

                    "rect" -> {
                        val x = parser.float("x")
                        val y = parser.float("y")
                        val w = parser.float("width")
                        val h = parser.float("height")
                        val rx = parser.float("rx").coerceAtMost(minOf(w, h) / 2f)
                        if (w > 0f && h > 0f) {
                            val path = Path()
                            if (rx > 0f) {
                                path.addRoundRect(RectF(x, y, x + w, y + h), rx, rx, Path.Direction.CW)
                            } else {
                                path.addRect(RectF(x, y, x + w, y + h), Path.Direction.CW)
                            }
                            shapes += buildShape(path, parser)
                        }
                    }

                    "line" -> {
                        val path = Path().apply {
                            moveTo(parser.float("x1"), parser.float("y1"))
                            lineTo(parser.float("x2"), parser.float("y2"))
                        }
                        // 线只描边：没写 stroke 时用 fill 颜色兜底，否则会完全看不见
                        val stroke = parser.color("stroke") ?: parser.color("fill")
                        val width = parser.float("stroke-width").takeIf { it > 0f } ?: 1f
                        shapes += SvgShape(path, fillColor = null, strokeColor = stroke, strokeWidth = width)
                    }

                    "polygon" -> {
                        val points = parser.getAttributeValue(null, "points")
                            ?.split(Regex("[\\s,]+"))
                            ?.mapNotNull { it.toFloatOrNull() }
                            ?: emptyList()
                        if (points.size >= 6) {
                            val path = Path()
                            path.moveTo(points[0], points[1])
                            var i = 2
                            while (i + 1 < points.size) {
                                path.lineTo(points[i], points[i + 1])
                                i += 2
                            }
                            path.close()
                            shapes += buildShape(path, parser)
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (viewBox.width() <= 0f || viewBox.height() <= 0f) {
            if (width > 0f && height > 0f) viewBox = RectF(0f, 0f, width, height)
        }
        return ParsedSvg(viewBox, shapes)
    }

    private fun buildShape(path: Path, parser: XmlPullParser): SvgShape {
        val opacity = parser.float("opacity", 1f).coerceIn(0f, 1f)
        val fillOpacity = parser.float("fill-opacity", 1f).coerceIn(0f, 1f) * opacity
        val strokeOpacity = parser.float("stroke-opacity", 1f).coerceIn(0f, 1f) * opacity
        val fill = parser.color("fill")?.withAlpha(fillOpacity)
            ?: if (parser.getAttributeValue(null, "fill") == null) 0xFF000000.toInt() else null
        val stroke = parser.color("stroke")?.withAlpha(strokeOpacity)
        return SvgShape(
            path = path,
            fillColor = fill,
            strokeColor = stroke,
            strokeWidth = parser.float("stroke-width").takeIf { it > 0f } ?: 1f,
        )
    }

    private fun XmlPullParser.float(name: String, fallback: Float = 0f): Float =
        getAttributeValue(null, name)?.let(::parseLength)?.takeIf { it.isFinite() } ?: fallback

    private fun XmlPullParser.color(name: String): Int? = parseColor(getAttributeValue(null, name))

    /** 支持 `12`、`12px`、`12.5`、`50%`（相对 viewBox 时按 24 处理，够用即可）。 */
    private fun parseLength(raw: String?): Float {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return 0f
        return when {
            text.endsWith("%") -> (text.dropLast(1).toFloatOrNull() ?: 0f) * 0.24f
            text.endsWith("px") -> text.dropLast(2).toFloatOrNull() ?: 0f
            else -> text.toFloatOrNull() ?: 0f
        }
    }

    private fun parseColor(raw: String?): Int? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (text.equals("none", true) || text.equals("transparent", true)) return null
        if (text.startsWith("#")) {
            val hex = text.drop(1)
            return runCatching {
                when (hex.length) {
                    3 -> Color.rgb(
                        hex[0].digit() * 17,
                        hex[1].digit() * 17,
                        hex[2].digit() * 17,
                    )

                    6 -> 0xFF000000.toInt() or hex.toLong(16).toInt()
                    8 -> hex.toLong(16).toInt()
                    else -> null
                }
            }.getOrNull()
        }
        if (text.startsWith("rgb", true)) {
            val numbers = text.substringAfter('(').substringBefore(')')
                .split(',')
                .mapNotNull { it.trim().toIntOrNull() }
            if (numbers.size >= 3) return Color.rgb(numbers[0], numbers[1], numbers[2])
        }
        return when (text.lowercase()) {
            "black" -> Color.BLACK
            "white" -> Color.WHITE
            "gray", "grey" -> Color.GRAY
            "red" -> Color.RED
            "green" -> Color.GREEN
            "blue" -> Color.BLUE
            "transparent" -> null
            else -> null
        }
    }

    private fun Char.digit(): Int = when {
        this in '0'..'9' -> this - '0'
        this in 'a'..'f' -> this - 'a' + 10
        this in 'A'..'F' -> this - 'A' + 10
        else -> 0
    }

    private fun Int.withAlpha(alpha: Float): Int {
        val a = (Color.alpha(this) * alpha.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(this), Color.green(this), Color.blue(this))
    }

    private fun circlePath(cx: Float, cy: Float, r: Float): Path = Path().apply {
        // 用四段三次贝塞尔近似圆，避免依赖 arcTo 的方向参数
        val k = 0.5522847f * r
        moveTo(cx, cy - r)
        cubicTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
        cubicTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
        cubicTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
        cubicTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
        close()
    }
}

/**
 * SVG `path` 的 `d` 属性解析器（M L H V C S Q T A Z，含相对坐标）。
 * 只构建几何，不处理样式。
 */
internal object PathDataParser {

    fun parse(data: String, path: Path): Boolean {
        val tokens = Tokenizer(data)
        var current = FloatArray(2)
        var start = FloatArray(2)
        var lastCommand = ' '
        var lastControl: FloatArray? = null
        var produced = false

        while (true) {
            val command = tokens.nextCommand() ?: break
            val absolute = command.isUpperCase()
            val cmd = command.uppercaseChar()
            when (cmd) {
                'M', 'L' -> {
                    var first = true
                    while (true) {
                        val x = tokens.nextNumber() ?: break
                        val y = tokens.nextNumber() ?: break
                        val px = if (absolute) x else current[0] + x
                        val py = if (absolute) y else current[1] + y
                        if (first && cmd == 'M') {
                            path.moveTo(px, py)
                            start = floatArrayOf(px, py)
                        } else {
                            path.lineTo(px, py)
                        }
                        current = floatArrayOf(px, py)
                        produced = true
                        first = false
                        lastCommand = cmd
                        if (!tokens.hasMoreNumbers()) break
                    }
                }

                'H' -> {
                    while (true) {
                        val x = tokens.nextNumber() ?: break
                        val px = if (absolute) x else current[0] + x
                        path.lineTo(px, current[1])
                        current = floatArrayOf(px, current[1])
                        produced = true
                        lastCommand = 'H'
                        if (!tokens.hasMoreNumbers()) break
                    }
                }

                'V' -> {
                    while (true) {
                        val y = tokens.nextNumber() ?: break
                        val py = if (absolute) y else current[1] + y
                        path.lineTo(current[0], py)
                        current = floatArrayOf(current[0], py)
                        produced = true
                        lastCommand = 'V'
                        if (!tokens.hasMoreNumbers()) break
                    }
                }

                'C' -> {
                    while (true) {
                        val x1 = tokens.nextNumber() ?: break
                        val y1 = tokens.nextNumber() ?: break
                        val x2 = tokens.nextNumber() ?: break
                        val y2 = tokens.nextNumber() ?: break
                        val x = tokens.nextNumber() ?: break
                        val y = tokens.nextNumber() ?: break
                        val c1 = points(absolute, current, x1, y1)
                        val c2 = points(absolute, current, x2, y2)
                        val end = points(absolute, current, x, y)
                        path.cubicTo(c1[0], c1[1], c2[0], c2[1], end[0], end[1])
                        lastControl = c2
                        current = end
                        produced = true
                        lastCommand = 'C'
                        if (!tokens.hasMoreNumbers()) break
                    }
                }

                'S' -> {
                    while (true) {
                        val x2 = tokens.nextNumber() ?: break
                        val y2 = tokens.nextNumber() ?: break
                        val x = tokens.nextNumber() ?: break
                        val y = tokens.nextNumber() ?: break
                        val c2 = points(absolute, current, x2, y2)
                        val reflect = if (lastCommand == 'C' || lastCommand == 'S') {
                            lastControl?.let {
                                floatArrayOf(2 * current[0] - it[0], 2 * current[1] - it[1])
                            }
                        } else null
                        val c1 = reflect ?: current
                        val end = points(absolute, current, x, y)
                        path.cubicTo(c1[0], c1[1], c2[0], c2[1], end[0], end[1])
                        lastControl = c2
                        current = end
                        produced = true
                        lastCommand = 'S'
                        if (!tokens.hasMoreNumbers()) break
                    }
                }

                'Q' -> {
                    while (true) {
                        val qx = tokens.nextNumber() ?: break
                        val qy = tokens.nextNumber() ?: break
                        val x = tokens.nextNumber() ?: break
                        val y = tokens.nextNumber() ?: break
                        val control = points(absolute, current, qx, qy)
                        val end = points(absolute, current, x, y)
                        path.quadTo(control[0], control[1], end[0], end[1])
                        lastControl = control
                        current = end
                        produced = true
                        lastCommand = 'Q'
                        if (!tokens.hasMoreNumbers()) break
                    }
                }

                'T' -> {
                    while (true) {
                        val x = tokens.nextNumber() ?: break
                        val y = tokens.nextNumber() ?: break
                        val reflect = if (lastCommand == 'Q' || lastCommand == 'T') {
                            lastControl?.let {
                                floatArrayOf(2 * current[0] - it[0], 2 * current[1] - it[1])
                            }
                        } else null
                        val control = reflect ?: current
                        val end = points(absolute, current, x, y)
                        path.quadTo(control[0], control[1], end[0], end[1])
                        lastControl = control
                        current = end
                        produced = true
                        lastCommand = 'T'
                        if (!tokens.hasMoreNumbers()) break
                    }
                }

                'A' -> {
                    while (true) {
                        val rx = tokens.nextNumber() ?: break
                        val ry = tokens.nextNumber() ?: break
                        val rotation = tokens.nextNumber() ?: break
                        val largeArc = tokens.nextNumber() ?: break
                        val sweep = tokens.nextNumber() ?: break
                        val x = tokens.nextNumber() ?: break
                        val y = tokens.nextNumber() ?: break
                        val end = points(absolute, current, x, y)
                        arcToCubic(
                            path,
                            from = current,
                            to = end,
                            rx = abs(rx),
                            ry = abs(ry),
                            rotationDeg = rotation,
                            largeArc = largeArc >= 0.5f,
                            sweep = sweep >= 0.5f,
                        )
                        current = end
                        produced = true
                        lastCommand = 'A'
                        if (!tokens.hasMoreNumbers()) break
                    }
                }

                'Z' -> {
                    path.close()
                    current = start.copyOf()
                    produced = true
                    lastCommand = 'Z'
                }
            }
        }
        return produced
    }

    private fun points(absolute: Boolean, current: FloatArray, x: Float, y: Float): FloatArray =
        if (absolute) floatArrayOf(x, y) else floatArrayOf(current[0] + x, current[1] + y)

    /**
     * SVG 椭圆弧 → 三次贝塞尔（端点参数化 → 中心参数化 → 分段逼近，每段 ≤ 90°）。
     * 参考 SVG 规范 F.6.5 / F.6.6。
     */
    private fun arcToCubic(
        path: Path,
        from: FloatArray,
        to: FloatArray,
        rx: Float,
        ry: Float,
        rotationDeg: Float,
        largeArc: Boolean,
        sweep: Boolean,
    ) {
        if (rx <= 0f || ry <= 0f) {
            path.lineTo(to[0], to[1])
            return
        }
        val phi = Math.toRadians(rotationDeg.toDouble())
        val cosPhi = cos(phi)
        val sinPhi = sin(phi)
        val dx2 = (from[0] - to[0]) / 2.0
        val dy2 = (from[1] - to[1]) / 2.0
        val x1p = cosPhi * dx2 + sinPhi * dy2
        val y1p = -sinPhi * dx2 + cosPhi * dy2

        var rxA = rx.toDouble()
        var ryA = ry.toDouble()
        val lambda = (x1p * x1p) / (rxA * rxA) + (y1p * y1p) / (ryA * ryA)
        if (lambda > 1.0) {
            val scale = sqrt(lambda)
            rxA *= scale
            ryA *= scale
        }

        val sign = if (largeArc != sweep) 1.0 else -1.0
        val numerator = rxA * rxA * ryA * ryA - rxA * rxA * y1p * y1p - ryA * ryA * x1p * x1p
        val denominator = rxA * rxA * y1p * y1p + ryA * ryA * x1p * x1p
        val coef = sign * sqrt((numerator / denominator).coerceAtLeast(0.0))
        val cxp = coef * (rxA * y1p / ryA)
        val cyp = coef * (-ryA * x1p / rxA)
        val cx = cosPhi * cxp - sinPhi * cyp + (from[0] + to[0]) / 2.0
        val cy = sinPhi * cxp + cosPhi * cyp + (from[1] + to[1]) / 2.0

        fun angle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
            val dot = ux * vx + uy * vy
            val len = sqrt(ux * ux + uy * uy) * sqrt(vx * vx + vy * vy)
            var a = kotlin.math.acos((dot / len.coerceAtLeast(1e-9)).coerceIn(-1.0, 1.0))
            if (ux * vy - uy * vx < 0) a = -a
            return a
        }

        val theta1 = angle(1.0, 0.0, (x1p - cxp) / rxA, (y1p - cyp) / ryA)
        var delta = angle(
            (x1p - cxp) / rxA,
            (y1p - cyp) / ryA,
            (-x1p - cxp) / rxA,
            (-y1p - cyp) / ryA,
        )
        if (!sweep && delta > 0) delta -= 2 * Math.PI
        if (sweep && delta < 0) delta += 2 * Math.PI

        val segments = ceil(abs(delta) / (Math.PI / 2)).toInt().coerceAtLeast(1)
        val step = delta / segments
        val k = 4.0 / 3.0 * kotlin.math.tan(step / 4.0)

        var t = theta1
        var startX = from[0]
        var startY = from[1]
        repeat(segments) {
            val endAngle = t + step
            val cosA = cos(t)
            val sinA = sin(t)
            val cosB = cos(endAngle)
            val sinB = sin(endAngle)

            fun px(c: Double, s: Double) = cx + rxA * c * cosPhi - ryA * s * sinPhi
            fun py(c: Double, s: Double) = cy + rxA * c * sinPhi + ryA * s * cosPhi

            val p1x = px(cosA - k * sinA, sinA + k * cosA)
            val p1y = py(cosA - k * sinA, sinA + k * cosA)
            val p2x = px(cosB + k * sinB, sinB - k * cosB)
            val p2y = py(cosB + k * sinB, sinB - k * cosB)
            val p3x = px(cosB, sinB)
            val p3y = py(cosB, sinB)

            path.cubicTo(
                p1x.toFloat(), p1y.toFloat(),
                p2x.toFloat(), p2y.toFloat(),
                p3x.toFloat(), p3y.toFloat(),
            )
            startX = p3x.toFloat()
            startY = p3y.toFloat()
            t = endAngle
        }
        // 数值误差导致的端点漂移：补一条极短直线收尾
        if (abs(startX - to[0]) > 0.01f || abs(startY - to[1]) > 0.01f) {
            path.lineTo(to[0], to[1])
        }
    }

    /** 把 `d` 字符串拆成「命令字符 + 数字」的流。 */
    private class Tokenizer(private val source: String) {
        private var index = 0
        private var pendingCommand: Char? = null

        fun nextCommand(): Char? {
            pendingCommand?.let {
                pendingCommand = null
                return it
            }
            while (index < source.length) {
                val c = source[index]
                if (c.isWhitespace() || c == ',') {
                    index++
                    continue
                }
                if (c.isLetter()) {
                    index++
                    return c
                }
                // 数字出现在命令前：隐式重复上一条命令（这里不支持，直接跳过）
                index++
            }
            return null
        }

        fun nextNumber(): Float? {
            while (index < source.length && (source[index].isWhitespace() || source[index] == ',')) index++
            if (index >= source.length) return null
            val start = index
            if (source[index] == '-' || source[index] == '+') index++
            var seenDot = false
            while (index < source.length) {
                val c = source[index]
                if (c.isDigit()) {
                    index++
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                    index++
                } else if ((c == 'e' || c == 'E') && index + 1 < source.length) {
                    index++
                    if (index < source.length && (source[index] == '-' || source[index] == '+')) index++
                } else {
                    break
                }
            }
            return source.substring(start, index).toFloatOrNull()
        }

        fun hasMoreNumbers(): Boolean {
            var i = index
            while (i < source.length && (source[i].isWhitespace() || source[i] == ',')) i++
            if (i >= source.length) return false
            val c = source[i]
            return c.isDigit() || c == '-' || c == '+' || c == '.'
        }
    }
}
