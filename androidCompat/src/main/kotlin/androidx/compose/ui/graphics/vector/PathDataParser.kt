package androidx.compose.ui.graphics.vector

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Разбор pathData из Android VectorDrawable / SVG в узлы [PathNode] для Desktop.
 *
 * Поддерживаются команды M/m L/l H/h V/v C/c S/s Q/q T/t A/a Z/z, включая неявный повтор
 * команды. Дуги (A) разворачиваются в кубические кривые Безье с точностью до 90° на сегмент.
 */
internal object PathDataParser {
    fun parse(pathData: String): List<PathNode> = Parser(pathData).parse()

    private class Parser(private val s: String) {
        private val nodes = ArrayList<PathNode>()
        private var i = 0

        // Текущая точка, старт подвида и последняя контрольная точка кривой (для отражения в S/s, T/t)
        private var cx = 0f
        private var cy = 0f
        private var startX = 0f
        private var startY = 0f
        private var ctrlX = 0f
        private var ctrlY = 0f
        private var previousCommand = ' '

        fun parse(): List<PathNode> {
            var command = ' '
            while (true) {
                skipSeparators()
                if (i >= s.length) break
                if (s[i].isLetter()) {
                    command = s[i]
                    i++
                } else if (command == ' ') {
                    throw IllegalArgumentException("Malformed path data: \"$s\"")
                }
                when (command) {
                    'M' -> {
                        moveTo(number(), number())
                        command = 'L'
                    }
                    'm' -> {
                        moveTo(cx + number(), cy + number())
                        command = 'l'
                    }
                    'L' -> lineTo(number(), number())
                    'l' -> lineTo(cx + number(), cy + number())
                    'H' -> lineTo(number(), cy)
                    'h' -> lineTo(cx + number(), cy)
                    'V' -> lineTo(cx, number())
                    'v' -> lineTo(cx, cy + number())
                    'C' -> curveTo(number(), number(), number(), number(), number(), number())
                    'c' -> curveTo(cx + number(), cy + number(), cx + number(), cy + number(), cx + number(), cy + number())
                    'S' -> {
                        val (rx, ry) = reflectedControl()
                        curveTo(rx, ry, number(), number(), number(), number())
                    }
                    's' -> {
                        val (rx, ry) = reflectedControl()
                        curveTo(rx, ry, cx + number(), cy + number(), cx + number(), cy + number())
                    }
                    'Q' -> quadTo(number(), number(), number(), number())
                    'q' -> quadTo(cx + number(), cy + number(), cx + number(), cy + number())
                    'T' -> {
                        val (rx, ry) = reflectedControl()
                        quadTo(rx, ry, number(), number())
                    }
                    't' -> {
                        val (rx, ry) = reflectedControl()
                        quadTo(rx, ry, cx + number(), cy + number())
                    }
                    'A' -> arcTo(number(), number(), number(), flag(), flag(), number(), number())
                    'a' -> arcTo(number(), number(), number(), flag(), flag(), cx + number(), cy + number())
                    'Z', 'z' -> {
                        nodes.add(PathNode.Close)
                        cx = startX
                        cy = startY
                    }
                    else -> throw IllegalArgumentException("Unsupported path command '$command' in: \"$s\"")
                }
                previousCommand = command
            }
            return nodes
        }

        private fun skipSeparators() {
            while (i < s.length && (s[i].isWhitespace() || s[i] == ',')) i++
        }

        private fun number(): Float {
            skipSeparators()
            val start = i
            if (i < s.length && (s[i] == '-' || s[i] == '+')) i++
            var seenDigit = false
            var seenDot = false
            while (i < s.length) {
                val c = s[i]
                if (c.isDigit()) {
                    seenDigit = true
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                } else {
                    // вторая точка — начало следующего числа, записанного без разделителя («4.4.1» = 4.4 и .1)
                    break
                }
                i++
            }
            if (!seenDigit) throw IllegalArgumentException("Number expected at position $i in: \"$s\"")
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                var j = i + 1
                if (j < s.length && (s[j] == '-' || s[j] == '+')) j++
                var expDigits = 0
                while (j < s.length && s[j].isDigit()) {
                    j++
                    expDigits++
                }
                if (expDigits > 0) i = j
            }
            return s.substring(start, i).toFloat()
        }

        /** Флаг дуги — одиночная цифра 0/1 (может стоять вплотную к следующему числу). */
        private fun flag(): Boolean {
            skipSeparators()
            require(i < s.length && (s[i] == '0' || s[i] == '1')) { "Arc flag expected at position $i in: \"$s\"" }
            return s[i++] == '1'
        }

        private fun moveTo(x: Float, y: Float) {
            nodes.add(PathNode.MoveTo(x, y))
            cx = x
            cy = y
            startX = x
            startY = y
            ctrlX = x
            ctrlY = y
        }

        private fun lineTo(x: Float, y: Float) {
            nodes.add(PathNode.LineTo(x, y))
            cx = x
            cy = y
            ctrlX = x
            ctrlY = y
        }

        private fun quadTo(x1: Float, y1: Float, x2: Float, y2: Float) {
            // Квадратичная кривая как кубическая Безье (контрольные точки на 2/3 хорды)
            val c1x = cx + 2f / 3f * (x1 - cx)
            val c1y = cy + 2f / 3f * (y1 - cy)
            curveTo(c1x, c1y, x2 + 2f / 3f * (x1 - x2), y2 + 2f / 3f * (y1 - y2), x2, y2)
            // Для T/t отражается исходная контрольная точка квадратичной кривой
            ctrlX = x1
            ctrlY = y1
        }

        private fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) {
            nodes.add(PathNode.CurveTo(x1, y1, x2, y2, x, y))
            ctrlX = x2
            ctrlY = y2
            cx = x
            cy = y
        }

        /** Контрольная точка, отражённая относительно текущей точки (как в SVG для S/s и T/t). */
        private fun reflectedControl(): Pair<Float, Float> {
            val reflectsCurve = previousCommand in "CcSsQqTt"
            return if (reflectsCurve) 2 * cx - ctrlX to 2 * cy - ctrlY else cx to cy
        }

        /** Дуга SVG (конечные точки, радиусы, поворот оси) → последовательность кубических Безье. */
        private fun arcTo(rxIn: Float, ryIn: Float, rotationDeg: Float, largeArc: Boolean, sweep: Boolean, x: Float, y: Float) {
            val x1 = cx.toDouble()
            val y1 = cy.toDouble()
            val x2 = x.toDouble()
            val y2 = y.toDouble()
            if (rxIn == 0f || ryIn == 0f || (x1 == x2 && y1 == y2)) {
                lineTo(x, y)
                return
            }
            var rx = abs(rxIn).toDouble()
            var ry = abs(ryIn).toDouble()
            val phi = Math.toRadians(rotationDeg.toDouble())
            val cosPhi = cos(phi)
            val sinPhi = sin(phi)
            val dx2 = (x1 - x2) / 2.0
            val dy2 = (y1 - y2) / 2.0
            val x1p = cosPhi * dx2 + sinPhi * dy2
            val y1p = cosPhi * dy2 - sinPhi * dx2
            val lambda = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry)
            if (lambda > 1.0) {
                val scale = sqrt(lambda)
                rx *= scale
                ry *= scale
            }
            val numerator = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
            val denominator = rx * rx * y1p * y1p + ry * ry * x1p * x1p
            val coef = (if (largeArc == sweep) -1.0 else 1.0) * sqrt(max(0.0, numerator / denominator))
            val cxp = coef * (rx * y1p / ry)
            val cyp = coef * -(ry * x1p / rx)
            val arcCx = cosPhi * cxp - sinPhi * cyp + (x1 + x2) / 2.0
            val arcCy = sinPhi * cxp + cosPhi * cyp + (y1 + y2) / 2.0

            val ux = (x1p - cxp) / rx
            val uy = (y1p - cyp) / ry
            val vx = (-x1p - cxp) / rx
            val vy = (-y1p - cyp) / ry
            val theta1 = angle(1.0, 0.0, ux, uy)
            var dTheta = angle(ux, uy, vx, vy)
            if (!sweep && dTheta > 0.0) {
                dTheta -= 2.0 * PI
            } else if (sweep && dTheta < 0.0) {
                dTheta += 2.0 * PI
            }

            val segments = ceil(abs(dTheta) / (PI / 2.0) - 1e-9).toInt().coerceAtLeast(1)
            val delta = dTheta / segments
            val t = 4.0 / 3.0 * tan(delta / 4.0)
            var px = x1
            var py = y1
            for (seg in 0 until segments) {
                val a1 = theta1 + seg * delta
                val a2 = theta1 + (seg + 1) * delta
                val ex = cosPhi * rx * cos(a2) - sinPhi * ry * sin(a2) + arcCx
                val ey = sinPhi * rx * cos(a2) + cosPhi * ry * sin(a2) + arcCy
                val d1x = -cosPhi * rx * sin(a1) - sinPhi * ry * cos(a1)
                val d1y = -sinPhi * rx * sin(a1) + cosPhi * ry * cos(a1)
                val d2x = -cosPhi * rx * sin(a2) - sinPhi * ry * cos(a2)
                val d2y = -sinPhi * rx * sin(a2) + cosPhi * ry * cos(a2)
                nodes.add(
                    PathNode.RelativeCurveTo(
                        (px + t * d1x - px).toFloat(),
                        (py + t * d1y - py).toFloat(),
                        (ex - t * d2x - px).toFloat(),
                        (ey - t * d2y - py).toFloat(),
                        (ex - px).toFloat(),
                        (ey - py).toFloat()
                    )
                )
                px = ex
                py = ey
            }
            cx = x
            cy = y
            ctrlX = x
            ctrlY = y
        }

        /** Угол от вектора u к вектору v со знаком (через векторное произведение). */
        private fun angle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
            val dot = ux * vx + uy * vy
            val len = sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy))
            var a = acos((dot / len).coerceIn(-1.0, 1.0))
            if (ux * vy - uy * vx < 0.0) a = -a
            return a
        }
    }
}
