package android.content.res

import java.io.InputStream
import java.util.Locale

/** Desktop-реализация android.util.DisplayMetrics (плотность 1: логический пиксель равен физическому). */
class DisplayMetrics {
    var widthPixels: Int = 0
    var heightPixels: Int = 0
    var density: Float = 1f
    var densityDpi: Int = DENSITY_DEFAULT
    var scaledDensity: Float = 1f
    var xdpi: Float = 96f
    var ydpi: Float = 96f

    companion object {
        const val DENSITY_DEFAULT = 160
        const val DENSITY_LOW = 120
        const val DENSITY_MEDIUM = 160
        const val DENSITY_HIGH = 240
        const val DENSITY_XHIGH = 320
        const val DENSITY_XXHIGH = 480
        const val DENSITY_XXXHIGH = 640
    }
}

/** Desktop-реализация android.content.res.Configuration. */
class Configuration {
    var locale: Locale = Locale.getDefault()
    var orientation: Int = ORIENTATION_UNDEFINED
    var screenWidthDp: Int = 0
    var screenHeightDp: Int = 0
    var smallestScreenWidthDp: Int = 0
    var fontScale: Float = 1f
    var uiMode: Int = UI_MODE_TYPE_DESK
    var nightMode: Int = UI_MODE_NIGHT_UNDEFINED

    companion object {
        const val ORIENTATION_UNDEFINED = 0
        const val ORIENTATION_PORTRAIT = 1
        const val ORIENTATION_LANDSCAPE = 2
        const val UI_MODE_TYPE_NORMAL = 1
        const val UI_MODE_TYPE_DESK = 2
        const val UI_MODE_NIGHT_UNDEFINED = 0
        const val UI_MODE_NIGHT_NO = 1
        const val UI_MODE_NIGHT_YES = 2
        const val UI_MODE_NIGHT_MASK = 0x30
        const val UI_MODE_TYPE_MASK = 0x0F
    }
}

/** Desktop-реализация android.util.TypedValue (только форма: значения из values/ на Desktop не поставляются). */
class TypedValue {
    var type: Int = TYPE_NULL
    var data: Int = 0
    var string: CharSequence? = null
    var assetCookie: Int = 0
    var changingConfigurations: Int = 0

    fun clear() {
        type = TYPE_NULL
        data = 0
        string = null
    }

    companion object {
        const val TYPE_NULL = 0x00
        const val TYPE_REFERENCE = 0x01
        const val TYPE_ATTRIBUTE = 0x02
        const val TYPE_STRING = 0x03
        const val TYPE_FLOAT = 0x04
        const val TYPE_DIMENSION = 0x05
        const val TYPE_INT_BOOLEAN = 0x12
    }
}

/**
 * Desktop-реализация android.content.res.Resources.
 *
 * Доступны drawable / raw / mipmap (общие для Android и Desktop); строковые и прочие values/
 * в общий код не входят — на Android они остаются в :app.
 */
class Resources private constructor() {
    val displayMetrics: DisplayMetrics = DisplayMetrics()
    val configuration: Configuration = Configuration()

    class NotFoundException(name: String?) : RuntimeException("Resource \"$name\" is not found")

    private fun missing(id: Int): Nothing = throw NotFoundException("id=0x${Integer.toHexString(id)}")

    /** Аналог getIdentifier(name, defType, defPackage): 0, если ресурса нет. */
    fun getIdentifier(name: String?, defType: String?, defPackage: String?): Int =
        DesktopResources.identifier(name, defType)

    @Throws(NotFoundException::class)
    fun openRawResource(id: Int): InputStream = DesktopResources.open(id) ?: missing(id)

    /** Значок приложения (mipmap либо drawable) в PNG; null — ресурс не читается. */
    fun iconPng(id: Int): ByteArray? = DesktopResources.iconPng(id)

    @Throws(NotFoundException::class)
    fun openRawResourceFd(id: Int): AssetFileDescriptor = DesktopResources.openFd(id) ?: missing(id)

    @Throws(NotFoundException::class)
    fun openRawResource(id: Int, value: TypedValue) {
        openRawResource(id).close()
    }

    @Throws(NotFoundException::class)
    fun getText(id: Int): CharSequence {
        val entry = DesktopResources.entry(id) ?: missing(id)
        if (entry.type != "raw") throw NotFoundException("Not a text resource: ${entry.path}")
        return DesktopResources.open(id)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: missing(id)
    }

    @Throws(NotFoundException::class)
    fun getString(id: Int): String = getText(id).toString()

    @Throws(NotFoundException::class)
    fun getColor(id: Int): Int = throw NotFoundException("Color resources are not shipped to desktop")

    @Throws(NotFoundException::class)
    fun getDimension(id: Int): Float = throw NotFoundException("Dimension resources are not shipped to desktop")

    fun getDimensionPixelSize(id: Int): Int = getDimension(id).toInt()

    @Throws(NotFoundException::class)
    fun getBoolean(id: Int): Boolean = throw NotFoundException("Boolean resources are not shipped to desktop")

    @Throws(NotFoundException::class)
    fun getInt(id: Int): Int = throw NotFoundException("Integer resources are not shipped to desktop")

    fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any): String = getString(id)
    fun getQuantityText(id: Int, quantity: Int): CharSequence = getString(id)

    fun getValue(name: String, outValue: TypedValue, resolveRefs: Boolean) {
        outValue.clear()
    }

    companion object {
        val instance: Resources by lazy { Resources() }
    }
}
