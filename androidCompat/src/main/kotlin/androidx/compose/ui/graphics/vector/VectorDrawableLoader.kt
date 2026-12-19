package androidx.compose.ui.graphics.vector

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.dp
import java.io.InputStream

/**
 * Загрузчик Android VectorDrawable (drawable-ресурс .xml) в [ImageVector] для Desktop —
 * тот же ресурс, что и на Android, рисуется обычным `Image(vector, …)`/painterResource.
 */
object VectorDrawableLoader {

    fun load(input: InputStream, resourceName: String): ImageVector {
        val model = VectorDrawable.parse(input, resourceName)
        val builder = ImageVector.Builder(
            name = model.name,
            defaultWidth = model.widthDp.dp,
            defaultHeight = model.heightDp.dp,
            viewportWidth = model.viewportWidth,
            viewportHeight = model.viewportHeight,
            autoMirror = model.autoMirror
        )
        addGroup(model.root, builder, model)
        return builder.build()
    }

    private fun addGroup(group: DrawableVectorGroup, builder: ImageVector.Builder, model: VectorDrawable) {
        builder.addGroup(
            name = group.name,
            rotate = group.rotation,
            pivotX = group.pivotX,
            pivotY = group.pivotY,
            scaleX = group.scaleX,
            scaleY = group.scaleY,
            translationX = group.translateX,
            translationY = group.translateY,
            clipPathData = group.clipPathData ?: emptyList()
        )
        for (node in group.children) {
            when (node) {
                is DrawableVectorGroup -> addGroup(node, builder, model)
                is DrawableVectorPath -> addPath(node, builder, model)
            }
        }
        builder.clearGroup()
    }

    private fun addPath(path: DrawableVectorPath, builder: ImageVector.Builder, model: VectorDrawable) {
        builder.addPath(
            pathData = path.pathData,
            pathFillType = if (path.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
            name = path.name,
            fill = path.fill?.let { brush(it, model) },
            fillAlpha = path.fillAlpha,
            stroke = path.stroke?.let { brush(it, model) },
            strokeAlpha = path.strokeAlpha,
            strokeLineWidth = path.strokeWidth,
            strokeLineCap = when (path.cap) {
                VectorCap.ROUND -> StrokeCap.Round
                VectorCap.SQUARE -> StrokeCap.Square
                VectorCap.BUTT -> StrokeCap.Butt
            },
            strokeLineJoin = when (path.join) {
                VectorJoin.ROUND -> StrokeJoin.Round
                VectorJoin.BEVEL -> StrokeJoin.Bevel
                VectorJoin.MITER -> StrokeJoin.Miter
            },
            strokeLineMiter = path.miter,
            trimPathStart = path.trimStart,
            trimPathEnd = path.trimEnd,
            trimPathOffset = path.trimOffset
        )
    }

    private fun brush(paint: VectorPaint, model: VectorDrawable): Brush = when (paint) {
        is VectorPaint.Solid -> SolidColor(Color(paint.color))
        is VectorPaint.Gradient -> {
            val stops = paint.stops.map { it.first to Color(it.second) }.toTypedArray()
            when (paint.kind) {
                VectorPaint.Gradient.Kind.RADIAL -> Brush.radialGradient(
                    colorStops = stops,
                    center = Offset(
                        if (paint.centerX.isNaN()) model.viewportWidth / 2f else paint.centerX,
                        if (paint.centerY.isNaN()) model.viewportHeight / 2f else paint.centerY
                    ),
                    radius = if (paint.radius.isNaN()) maxOf(model.viewportWidth, model.viewportHeight) / 2f else paint.radius
                )
                VectorPaint.Gradient.Kind.SWEEP -> Brush.sweepGradient(
                    colorStops = stops,
                    center = Offset(
                        if (paint.centerX.isNaN()) model.viewportWidth / 2f else paint.centerX,
                        if (paint.centerY.isNaN()) model.viewportHeight / 2f else paint.centerY
                    )
                )
                VectorPaint.Gradient.Kind.LINEAR -> {
                    // По умолчанию (без startX/startY/endX/endY) градиент горизонтальный на всю ширину
                    val default = paint.startX == 0f && paint.startY == 0f && paint.endX == 0f && paint.endY == 0f
                    Brush.linearGradient(
                        colorStops = stops,
                        start = Offset(paint.startX, paint.startY),
                        end = if (default) Offset(model.viewportWidth, 0f) else Offset(paint.endX, paint.endY)
                    )
                }
            }
        }
    }
}
