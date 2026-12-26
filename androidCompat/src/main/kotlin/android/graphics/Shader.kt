package android.graphics

import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.GradientStyle
import org.jetbrains.skia.SamplingMode

/**
 * Desktop-реализация android.graphics.Shader: заливка градиентами поверх org.jetbrains.skia.Shader.
 */
open class Shader internal constructor(internal val skia: org.jetbrains.skia.Shader) {

    /** Режим замощения за пределами градиента. */
    enum class TileMode(internal val skia: FilterTileMode) {
        CLAMP(FilterTileMode.CLAMP),
        REPEAT(FilterTileMode.REPEAT),
        MIRROR(FilterTileMode.MIRROR),
        DECAL(FilterTileMode.DECAL)
    }

    internal companion object {
        // цвета передаются как ARGB int (непремультиплированные), как и у Android
        internal fun style(tileMode: TileMode): GradientStyle =
            GradientStyle(tileMode.skia, false, org.jetbrains.skia.Matrix33.IDENTITY)
    }
}

/** Линейный градиент от (x0, y0) к (x1, y1). */
class LinearGradient(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    colors: IntArray,
    positions: FloatArray?,
    tileMode: TileMode
) : Shader(
    org.jetbrains.skia.Shader.Companion.makeLinearGradient(
        x0, y0, x1, y1, colors.copyOf(), positions?.copyOf(), Shader.style(tileMode)
    )
) {
    /** Вариант Android с двумя цветами без позиций. */
    constructor(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        color0: Int,
        color1: Int,
        tileMode: TileMode
    ) : this(x0, y0, x1, y1, intArrayOf(color0, color1), null, tileMode)
}

/** Радиальный градиент с центром (centerX, centerY) и радиусом [radius]. */
class RadialGradient(
    centerX: Float,
    centerY: Float,
    radius: Float,
    colors: IntArray,
    positions: FloatArray?,
    tileMode: TileMode
) : Shader(
    org.jetbrains.skia.Shader.Companion.makeRadialGradient(
        centerX, centerY, radius, colors.copyOf(), positions?.copyOf(), Shader.style(tileMode)
    )
) {
    constructor(
        centerX: Float,
        centerY: Float,
        radius: Float,
        color0: Int,
        color1: Int,
        tileMode: TileMode
    ) : this(centerX, centerY, radius, intArrayOf(color0, color1), null, tileMode)
}

/** Круговой (sweep) градиент вокруг точки (centerX, centerY), от 0° по часовой. */
class SweepGradient(
    centerX: Float,
    centerY: Float,
    colors: IntArray,
    positions: FloatArray?
) : Shader(
    org.jetbrains.skia.Shader.Companion.makeSweepGradient(
        centerX, centerY, colors.copyOf(), positions?.copyOf(), Shader.style(TileMode.CLAMP)
    )
) {
    constructor(centerX: Float, centerY: Float, color0: Int, color1: Int) :
        this(centerX, centerY, intArrayOf(color0, color1), null)
}

/** Заливка растровым изображением с замощением [tileX]/[tileY]. */
class BitmapShader(
    bitmap: Bitmap,
    tileX: TileMode,
    tileY: TileMode
) : Shader(
    bitmap.skia.makeShader(tileX.skia, tileY.skia, SamplingMode.LINEAR, null)
)
