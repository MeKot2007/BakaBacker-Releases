package android.graphics

/**
 * Desktop-реализация android.graphics.PathMeasure: измерение контуров и вырезание сегментов.
 */
class PathMeasure() {

    internal val skia = org.jetbrains.skia.PathMeasure()

    constructor(path: Path?, forceClosed: Boolean) : this() {
        setPath(path, forceClosed)
    }

    fun setPath(path: Path?, forceClosed: Boolean) {
        if (path != null) skia.setPath(path.skia, forceClosed) else skia.setPath(org.jetbrains.skia.Path(), forceClosed)
    }

    /** Длина текущего контура. */
    fun length(): Float = skia.length

    fun isClosed(): Boolean = skia.isClosed

    /** Переходит к следующему контуру (false, если контуров больше нет). */
    fun nextContour(): Boolean = skia.nextContour()

    /** Позиция и касательная на дистанции [distance]; false, если за пределами контура. */
    fun getPosTan(distance: Float, pos: FloatArray?, tan: FloatArray?): Boolean {
        if (distance < 0f || distance > length()) return false
        val point = skia.getPosition(distance) ?: return false
        val tangent = skia.getTangent(distance) ?: return false
        if (pos != null && pos.size >= 2) {
            pos[0] = point.x
            pos[1] = point.y
        }
        if (tan != null && tan.size >= 2) {
            tan[0] = tangent.x
            tan[1] = tangent.y
        }
        return true
    }

    /**
     * Вырезает сегмент [startF]..[stopF] в [dst] (в метрах контура); сегмент начинается
     * с moveTo, если [startWithMoveTo] — как Android.
     */
    fun getSegment(startF: Float, stopF: Float, dst: Path?, startWithMoveTo: Boolean): Boolean {
        if (dst == null) return false
        val start = if (startF < 0f) 0f else startF
        val stop = if (stopF > length()) length() else stopF
        if (stop - start <= 1.0E-7f) {
            dst.rewind()
            return false
        }
        return skia.getSegment(start, stop, dst.skia, startWithMoveTo)
    }
}
