package android.graphics

import org.jetbrains.skia.PathEffect as SkPathEffect

/**
 * Desktop-реализация android.graphics.PathEffect и его наследников поверх org.jetbrains.skia.PathEffect.
 */
open class PathEffect internal constructor(internal val skia: SkPathEffect)

/** Пунктир: чередование «штрих/пробел» по [intervals] со смещением [phase]. */
class DashPathEffect(intervals: FloatArray, phase: Float) : PathEffect(
    requireNotNull(intervals.takeIf { it.size >= 2 && it.size % 2 == 0 && it.all { v -> v > 0f } }) {
        "intervals must be even-sized and positive"
    }.let { SkPathEffect.makeDash(it.copyOf(), phase) }
)

/** Скругление углов контура радиусом [radius]. */
class CornerPathEffect(radius: Float) : PathEffect(SkPathEffect.makeCorner(radius))

/** Сумма двух эффектов: применяется сначала [first], затем [second]. */
class SumPathEffect(first: PathEffect, second: PathEffect) : PathEffect(first.skia.makeSum(second.skia))

/** Отрисовка вдоль контура фигурой [shape] с шагом [advance]. */
class PathDashPathEffect(
    shape: Path,
    advance: Float,
    phase: Float,
    style: Style
) : PathEffect(SkPathEffect.makePath1D(shape.skia, advance, phase, style.skia)) {

    /** Стиль отрисовки фигуры вдоль контура. */
    enum class Style(internal val skia: SkPathEffect.Style) {
        TRANSLATE(SkPathEffect.Style.TRANSLATE),
        ROTATE(SkPathEffect.Style.ROTATE),
        MORPH(SkPathEffect.Style.MORPH)
    }
}
