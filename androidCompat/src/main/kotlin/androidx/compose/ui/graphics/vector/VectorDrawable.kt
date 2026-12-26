package androidx.compose.ui.graphics.vector

import org.w3c.dom.Element
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Краска элемента VectorDrawable: сплошной цвет (ARGB) или градиент. */
internal sealed interface VectorPaint {
    data class Solid(val color: Int) : VectorPaint

    data class Gradient(
        val kind: Kind,
        val stops: List<Pair<Float, Int>>,
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val centerX: Float,
        val centerY: Float,
        val radius: Float
    ) : VectorPaint {
        enum class Kind { LINEAR, RADIAL, SWEEP }
    }
}

internal enum class VectorCap { BUTT, ROUND, SQUARE }
internal enum class VectorJoin { MITER, ROUND, BEVEL }

internal sealed interface DrawableVectorNode

internal class DrawableVectorPath(
    val name: String,
    val pathData: List<PathNode>,
    val evenOdd: Boolean,
    val fill: VectorPaint?,
    val fillAlpha: Float,
    val stroke: VectorPaint?,
    val strokeAlpha: Float,
    val strokeWidth: Float,
    val cap: VectorCap,
    val join: VectorJoin,
    val miter: Float,
    val trimStart: Float,
    val trimEnd: Float,
    val trimOffset: Float
) : DrawableVectorNode

/**
 * Группа. Как и в загрузчике векторов Android → Compose, `<clip-path>` открывает вложенную группу
 * с clip-контуром: всё, что следует за ним в родительской группе, рисуется внутри неё.
 */
internal class DrawableVectorGroup(
    val name: String,
    val rotation: Float,
    val pivotX: Float,
    val pivotY: Float,
    val scaleX: Float,
    val scaleY: Float,
    val translateX: Float,
    val translateY: Float,
    val clipPathData: List<PathNode>?
) : DrawableVectorNode {
    val children = ArrayList<DrawableVectorNode>()
}

/**
 * Разобранный Android VectorDrawable: одна модель на два рендерера —
 * [VectorDrawableLoader] (ImageVector для Compose) и растровый рендер для BitmapFactory.
 */
internal class VectorDrawable(
    val name: String,
    val widthDp: Float,
    val heightDp: Float,
    val viewportWidth: Float,
    val viewportHeight: Float,
    val autoMirror: Boolean,
    val root: DrawableVectorGroup
) {
    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

        fun parse(input: InputStream, resourceName: String): VectorDrawable {
            val factory = DocumentBuilderFactory.newInstance()
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            factory.isNamespaceAware = true
            val element = factory.newDocumentBuilder().parse(input).documentElement
            require(element.localName == "vector") { "Not a <vector> drawable: <${element.localName}>" }
            return parseVector(element, resourceName)
        }

        private fun parseVector(element: Element, name: String): VectorDrawable {
            val viewportWidth = element.attr("viewportWidth")?.toFloatOrNull() ?: Float.NaN
            val viewportHeight = element.attr("viewportHeight")?.toFloatOrNull() ?: Float.NaN
            val root = DrawableVectorGroup("", 0f, 0f, 0f, 1f, 1f, 0f, 0f, null)
            parseChildren(element, root)
            return VectorDrawable(
                name = name,
                widthDp = dimension(element.attr("width")),
                heightDp = dimension(element.attr("height")),
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
                autoMirror = element.attr("autoMirrored") == "true",
                root = root
            )
        }

        /** «24dp» → 24. По умолчанию — 24, как у дефолтного размера иконки. */
        private fun dimension(raw: String?): Float {
            val value = raw?.trim()?.lowercase() ?: return 24f
            return value.removeSuffix("dp").removeSuffix("dip").removeSuffix("sp").trim().toFloatOrNull() ?: 24f
        }

        private fun Element.attr(name: String): String? =
            getAttributeNS(ANDROID_NS, name).ifEmpty { getAttribute("android:$name") }.ifEmpty { null }

        private fun Element.float(name: String, default: Float): Float = attr(name)?.toFloatOrNull() ?: default

        private fun parseChildren(parent: Element, group: DrawableVectorGroup) {
            // текущая группа для новых узлов: меняется, когда встречается <clip-path>
            var current = group
            val children = parent.childNodes
            for (i in 0 until children.length) {
                val element = children.item(i) as? Element ?: continue
                when (element.localName) {
                    "path" -> parsePath(element)?.let { current.children.add(it) }
                    "clip-path" -> {
                        val clip = element.attr("pathData")?.let { PathDataParser.parse(it) } ?: continue
                        val clipGroup = DrawableVectorGroup("clip_${clip.hashCode()}", 0f, 0f, 0f, 1f, 1f, 0f, 0f, clip)
                        current.children.add(clipGroup)
                        current = clipGroup
                    }
                    "group" -> {
                        val nested = DrawableVectorGroup(
                            name = element.attr("name") ?: "",
                            rotation = element.float("rotation", 0f),
                            pivotX = element.float("pivotX", 0f),
                            pivotY = element.float("pivotY", 0f),
                            scaleX = element.float("scaleX", 1f),
                            scaleY = element.float("scaleY", 1f),
                            translateX = element.float("translateX", 0f),
                            translateY = element.float("translateY", 0f),
                            clipPathData = null
                        )
                        current.children.add(nested)
                        parseChildren(element, nested)
                    }
                }
            }
        }

        private fun parsePath(element: Element): DrawableVectorPath? {
            val pathData = element.attr("pathData")?.let { PathDataParser.parse(it) } ?: return null
            val fill = paint(element, "fillColor")
            val stroke = paint(element, "strokeColor")
            if (fill == null && stroke == null) return null
            return DrawableVectorPath(
                name = element.attr("name") ?: "",
                pathData = pathData,
                evenOdd = element.attr("fillType") == "evenOdd",
                fill = fill,
                fillAlpha = element.float("fillAlpha", 1f),
                stroke = stroke,
                strokeAlpha = element.float("strokeAlpha", 1f),
                strokeWidth = element.float("strokeWidth", 1f),
                cap = when (element.attr("strokeLineCap")) {
                    "round" -> VectorCap.ROUND
                    "square" -> VectorCap.SQUARE
                    else -> VectorCap.BUTT
                },
                join = when (element.attr("strokeLineJoin")) {
                    "round" -> VectorJoin.ROUND
                    "bevel" -> VectorJoin.BEVEL
                    else -> VectorJoin.MITER
                },
                miter = element.float("strokeMiterLimit", 4f),
                trimStart = element.float("trimPathStart", 0f),
                trimEnd = element.float("trimPathEnd", 1f),
                trimOffset = element.float("trimPathOffset", 0f)
            )
        }

        /** Цвет атрибута: inline-градиент `<aapt:attr name="android:…"><gradient …/></aapt:attr>` либо литерал. */
        private fun paint(element: Element, attribute: String): VectorPaint? {
            val inline = (0 until element.childNodes.length)
                .asSequence()
                .mapNotNull { element.childNodes.item(it) as? Element }
                .firstOrNull { it.localName == "attr" && it.getAttribute("name") == "android:$attribute" }
            if (inline != null) {
                val gradient = (0 until inline.childNodes.length)
                    .asSequence()
                    .mapNotNull { inline.childNodes.item(it) as? Element }
                    .firstOrNull { it.localName == "gradient" }
                    ?: return null
                return gradient(gradient)
            }
            return parseColor(element.attr(attribute))?.let { VectorPaint.Solid(it) }
        }

        private fun gradient(g: Element): VectorPaint.Gradient {
            val stops = (0 until g.childNodes.length)
                .asSequence()
                .mapNotNull { g.childNodes.item(it) as? Element }
                .filter { it.localName == "item" }
                .mapNotNull { item -> parseColor(item.attr("color"))?.let { item.float("offset", 0f) to it } }
                .sortedBy { it.first }
                .toList()
            return VectorPaint.Gradient(
                kind = when (g.attr("type")) {
                    "radial" -> VectorPaint.Gradient.Kind.RADIAL
                    "sweep" -> VectorPaint.Gradient.Kind.SWEEP
                    else -> VectorPaint.Gradient.Kind.LINEAR
                },
                stops = when (stops.size) {
                    0 -> listOf(0f to 0xFF000000.toInt(), 1f to 0xFF000000.toInt())
                    1 -> listOf(0f to stops[0].second, 1f to stops[0].second)
                    else -> stops
                },
                startX = g.float("startX", 0f),
                startY = g.float("startY", 0f),
                endX = g.float("endX", 0f),
                endY = g.float("endY", 0f),
                centerX = g.float("centerX", Float.NaN),
                centerY = g.float("centerY", Float.NaN),
                radius = g.float("gradientRadius", Float.NaN)
            )
        }

        /** Литералы #RGB, #RRGGBB, #AARRGGBB. Ссылки @color/… и ?attr/… в векторах приложения не используются. */
        private fun parseColor(raw: String?): Int? {
            val value = raw?.trim()?.takeIf { it.startsWith("#") } ?: return null
            val hex = value.substring(1)
            return when (hex.length) {
                3 -> {
                    val r = hex.substring(0, 1).toInt(16) * 17
                    val g = hex.substring(1, 2).toInt(16) * 17
                    val b = hex.substring(2, 3).toInt(16) * 17
                    0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
                }
                // #RRGGBB на Android непрозрачный
                6 -> (hex.toLong(16) or 0xFF000000L).toInt()
                8 -> hex.toLong(16).toInt()
                else -> null
            }
        }
    }
}
