package android.graphics

import org.jetbrains.skia.BlendMode

/**
 * Desktop-реализация android.graphics.Xfermode: режим наложения при отрисовке.
 */
open class Xfermode

/**
 * Desktop-реализация android.graphics.PorterDuffXfermode: режим смешивания по Портеру-Даффу,
 * транслируется напрямую в org.jetbrains.skia.BlendMode.
 */
class PorterDuffXfermode(mode: PorterDuff.Mode) : Xfermode() {
    internal val blendMode: BlendMode = mode.skia
}

/** Desktop-реализация android.graphics.PorterDuff: константы режимов смешивания. */
class PorterDuff private constructor() {

    /** Режим смешивания Портера-Даффа. */
    enum class Mode(internal val skia: BlendMode) {
        CLEAR(BlendMode.CLEAR),
        SRC(BlendMode.SRC),
        DST(BlendMode.DST),
        SRC_OVER(BlendMode.SRC_OVER),
        DST_OVER(BlendMode.DST_OVER),
        SRC_IN(BlendMode.SRC_IN),
        DST_IN(BlendMode.DST_IN),
        SRC_OUT(BlendMode.SRC_OUT),
        DST_OUT(BlendMode.DST_OUT),
        SRC_ATOP(BlendMode.SRC_ATOP),
        DST_ATOP(BlendMode.DST_ATOP),
        XOR(BlendMode.XOR),
        DARKEN(BlendMode.DARKEN),
        LIGHTEN(BlendMode.LIGHTEN),
        MULTIPLY(BlendMode.MULTIPLY),
        SCREEN(BlendMode.SCREEN),
        ADD(BlendMode.PLUS),
        OVERLAY(BlendMode.OVERLAY)
    }
}
