package android.content

import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import java.util.ArrayList

/** Desktop-реализация android.content.ComponentName. */
class ComponentName : java.io.Serializable {
    private val pkg: String?
    private val cls: String?

    constructor(pkg: String?, cls: String?) {
        this.pkg = pkg
        this.cls = cls
    }

    constructor(context: Context, cls: Class<*>) : this(context.packageName, cls.name)

    val packageName: String? get() = pkg
    val className: String? get() = cls

    override fun equals(other: Any?): Boolean =
        other is ComponentName && other.pkg == pkg && other.cls == cls

    override fun hashCode(): Int = pkg.hashCode() xor cls.hashCode()
    override fun toString(): String = "ComponentInfo{$pkg/$cls}"
}

/** Desktop-реализация android.content.IntentFilter. */
class IntentFilter {
    private val actions = ArrayList<String>()
    private val categories = ArrayList<String>()

    constructor()
    constructor(action: String) {
        addAction(action)
    }

    fun addAction(action: String?) {
        if (action != null && action !in actions) actions.add(action)
    }

    fun addCategory(category: String?) {
        if (category != null && category !in categories) categories.add(category)
    }

    fun hasAction(action: String?): Boolean = action != null && action in actions
    fun hasCategory(category: String?): Boolean = category != null && category in categories
    fun countActions(): Int = actions.size
    fun actions(): Iterator<String> = actions.iterator()

    internal fun matches(intent: Intent): Boolean {
        if (actions.isNotEmpty() && !hasAction(intent.action)) return false
        if (categories.isNotEmpty() && intent.categories?.none { it in categories } != false) return false
        return true
    }
}

/** Desktop-реализация android.content.Intent: тот же набор полей, extras и флагов, что и на Android. */
class Intent : Cloneable {
    companion object {
        const val ACTION_MAIN = "android.intent.action.MAIN"
        const val ACTION_VIEW = "android.intent.action.VIEW"
        const val ACTION_EDIT = "android.intent.action.EDIT"
        const val ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT"
        const val ACTION_PICK = "android.intent.action.PICK"
        const val ACTION_SEND = "android.intent.action.SEND"
        const val ACTION_SENDTO = "android.intent.action.SENDTO"
        const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
        const val ACTION_CHOOSER = "android.intent.action.CHOOSER"
        const val ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT"
        const val ACTION_OPEN_DOCUMENT_TREE = "android.intent.action.OPEN_DOCUMENT_TREE"
        const val ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT"
        const val ACTION_BOOT_COMPLETED = "android.intent.action.BOOT_COMPLETED"
        const val ACTION_SHUTDOWN = "android.intent.action.ACTION_SHUTDOWN"
        const val ACTION_SCREEN_ON = "android.intent.action.SCREEN_ON"
        const val ACTION_SCREEN_OFF = "android.intent.action.SCREEN_OFF"
        const val ACTION_USER_PRESENT = "android.intent.action.USER_PRESENT"
        const val ACTION_TIME_TICK = "android.intent.action.TIME_TICK"
        const val ACTION_HEADSET_PLUG = "android.intent.action.HEADSET_PLUG"
        const val ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS"
        const val ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION = "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION"
        const val ACTION_MANAGE_OVERLAY_PERMISSION = "android.settings.action.MANAGE_OVERLAY_PERMISSION"
        const val ACTION_REQUEST_SCHEDULE_EXACT_ALARM = "android.settings.REQUEST_SCHEDULE_EXACT_ALARM"
        const val ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS = "android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"
        const val ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS = "android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS"
        const val ACTION_MANAGE_UNKNOWN_APP_SOURCES = "android.settings.MANAGE_UNKNOWN_APP_SOURCES"
        const val ACTION_BLUETOOTH_SETTINGS = "android.settings.BLUETOOTH_SETTINGS"
        const val ACTION_MANAGE_DEFAULT_APPS_SETTINGS = "android.settings.MANAGE_DEFAULT_APPS_SETTINGS"

        const val CATEGORY_DEFAULT = "android.intent.category.DEFAULT"
        const val CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE"
        const val CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER"
        const val CATEGORY_ALTERNATIVE = "android.intent.category.ALTERNATIVE"

        const val FLAG_GRANT_READ_URI_PERMISSION = 0x00000001
        const val FLAG_GRANT_WRITE_URI_PERMISSION = 0x00000002
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000
        const val FLAG_ACTIVITY_SINGLE_TOP = 0x20000000
        const val FLAG_ACTIVITY_CLEAR_TOP = 0x04000000
        const val FLAG_ACTIVITY_CLEAR_TASK = 0x00008000
        const val FLAG_ACTIVITY_NO_USER_ACTION = 0x00000004
        const val FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS = 0x00800000
        const val FLAG_RECEIVER_REGISTERED_ONLY = 0x40000000
        const val FLAG_RECEIVER_EXPORTED = 0x2
        const val FLAG_RECEIVER_NOT_EXPORTED = 0x4

        const val EXTRA_TEXT = "android.intent.extra.TEXT"
        const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"
        const val EXTRA_STREAM = "android.intent.extra.STREAM"
        const val EXTRA_EMAIL = "android.intent.extra.EMAIL"
        const val EXTRA_TITLE = "android.intent.extra.TITLE"
        const val EXTRA_INTENT = "android.intent.extra.INTENT"
        const val EXTRA_PACKAGE_NAME = "android.intent.extra.PACKAGE_NAME"
        const val EXTRA_NOT_UNKNOWN_SOURCE = "android.intent.extra.NOT_UNKNOWN_SOURCE"
        const val EXTRA_RETURN_RESULT = "android.intent.extra.RETURN_RESULT"
        const val EXTRA_INITIAL_INTENTS = "android.intent.extra.INITIAL_INTENTS"
        const val EXTRA_CHOSEN_COMPONENT = "android.intent.extra.CHOSEN_COMPONENT"
        const val EXTRA_ALLOW_MULTIPLE = "android.intent.extra.ALLOW_MULTIPLE"
        const val EXTRA_LOCAL_ONLY = "android.intent.extra.LOCAL_ONLY"
        const val ACTION_REQUEST_PERMISSIONS = "android.intent.action.REQUEST_PERMISSIONS"
        const val EXTRA_PERMISSIONS = "android.intent.extra.PERMISSIONS"
        const val EXTRA_INITIAL_URI = "android.intent.extra.INITIAL_URI"

        const val URI_INTENT_SCHEME = 1
        const val URI_ANDROID_APP_SCHEME = 2
        const val EXTRA_MIME_TYPES = "android.intent.extra.MIME_TYPES"

        fun createChooser(target: Intent?, title: CharSequence?): Intent {
            val chooser = Intent(ACTION_CHOOSER)
            if (target != null) chooser.putExtra(EXTRA_INTENT, target)
            if (title != null) chooser.putExtra(EXTRA_TITLE, title)
            return chooser
        }
    }

    @set:JvmName("actionProp")
    var action: String? = null
    @set:JvmName("dataProp")
    var data: Uri? = null
    @set:JvmName("typeProp")
    var type: String? = null
    @set:JvmName("componentProp")
    var component: ComponentName? = null
    @set:JvmName("packageProp")
    var `package`: String? = null
    @set:JvmName("flagsProp")
    @get:JvmName("flagsProp")
    var flags: Int = 0
    @set:JvmName("extrasProp")
    var extras: Bundle? = null
    @set:JvmName("categoriesProp")
    var categories: MutableSet<String>? = null

    constructor()

    /** Копирующий конструктор. */
    constructor(other: Intent) : this() {
        action = other.action
        data = other.data
        type = other.type
        component = other.component
        `package` = other.`package`
        flags = other.flags
        extras = other.extras?.let { Bundle(it) }
        categories = other.categories?.toMutableSet()
    }

    constructor(action: String?) : this() {
        setAction(action)
    }

    constructor(action: String?, uri: Uri?) : this(action) {
        setData(uri)
    }

    constructor(context: Context, cls: Class<*>) : this() {
        component = ComponentName(context, cls)
    }

    constructor(action: String?, uri: Uri?, context: Context, cls: Class<*>) : this(action, uri) {
        component = ComponentName(context, cls)
    }

    fun setAction(action: String?): Intent = apply { this.action = action }
    fun setData(data: Uri?): Intent = apply { this.data = data }
    fun setType(type: String?): Intent = apply { this.type = type }
    fun setDataAndType(data: Uri?, type: String?): Intent = apply {
        this.data = data
        this.type = type
    }
    fun setClass(context: Context, cls: Class<*>): Intent = apply { component = ComponentName(context, cls) }
    fun setClassName(packageName: String, className: String): Intent = apply { component = ComponentName(packageName, className) }
    fun setComponent(component: ComponentName?): Intent = apply { this.component = component }
    fun setPackage(packageName: String?): Intent = apply { `package` = packageName }
    fun addCategory(category: String?): Intent = apply { (categories ?: LinkedHashSet<String>().also { categories = it }).add(category!!) }
    fun removeCategory(category: String?): Intent = apply { categories?.remove(category) }
    fun addFlags(flags: Int): Intent = apply { this.flags = this.flags or flags }
    fun setFlags(flags: Int): Intent = apply { this.flags = flags }
    fun getFlags(): Int = flags

    fun resolveActivity(pm: PackageManager?): ComponentName? = component

    fun putExtra(name: String?, value: String?): Intent = apply { ensureExtras().putString(name, value) }
    fun putExtra(name: String?, value: CharSequence?): Intent = apply { ensureExtras().putCharSequence(name, value) }
    fun putExtra(name: String?, value: Boolean): Intent = apply { ensureExtras().putBoolean(name, value) }
    fun putExtra(name: String?, value: Int): Intent = apply { ensureExtras().putInt(name, value) }
    fun putExtra(name: String?, value: Long): Intent = apply { ensureExtras().putLong(name, value) }
    fun putExtra(name: String?, value: Float): Intent = apply { ensureExtras().putFloat(name, value) }
    fun putExtra(name: String?, value: Double): Intent = apply { ensureExtras().putDouble(name, value) }
    fun putExtra(name: String?, value: Uri?): Intent = apply { ensureExtras().putParcelable(name, value) }
    fun putExtra(name: String?, value: Bundle?): Intent = apply { ensureExtras().putBundle(name, value) }
    fun putExtra(name: String?, value: Intent?): Intent = apply { ensureExtras().putParcelable(name, value) }
    fun putExtra(name: String?, value: IntArray?): Intent = apply { ensureExtras().putIntArray(name, value) }
    fun putExtra(name: String?, value: LongArray?): Intent = apply { ensureExtras().putLongArray(name, value) }
    fun putExtra(name: String?, value: Array<String>?): Intent = apply { ensureExtras().putStringArray(name, value) }
    fun putExtra(name: String?, value: ArrayList<String>?): Intent = apply { ensureExtras().putStringArrayList(name, value) }
    fun putExtra(name: String?, value: java.io.Serializable?): Intent = apply { ensureExtras().putSerializable(name, value) }
    fun putIntegerArrayListExtra(name: String?, value: ArrayList<Int>?): Intent = apply { ensureExtras().putIntegerArrayList(name, value) }

    fun putExtras(src: Bundle?): Intent = apply { src?.let { ensureExtras().putAll(it) } }
    fun putExtras(src: Intent?): Intent = apply { src?.extras?.let { ensureExtras().putAll(it) } }
    fun replaceExtras(src: Bundle?): Intent = apply { extras = src?.let { Bundle(it) } }
    fun removeExtra(name: String?): Intent = apply { extras?.remove(name) }

    fun getStringExtra(name: String?): String? = extras?.getString(name)
    fun getStringArrayExtra(name: String?): Array<String>? = extras?.getStringArray(name)
    fun getCharSequenceExtra(name: String?): CharSequence? = extras?.getCharSequence(name)
    fun getBooleanExtra(name: String?, defaultValue: Boolean): Boolean = extras?.getBoolean(name, defaultValue) ?: defaultValue
    fun getIntExtra(name: String?, defaultValue: Int): Int = extras?.getInt(name, defaultValue) ?: defaultValue
    fun getLongExtra(name: String?, defaultValue: Long): Long = extras?.getLong(name, defaultValue) ?: defaultValue
    fun getFloatExtra(name: String?, defaultValue: Float): Float = extras?.getFloat(name, defaultValue) ?: defaultValue
    fun getDoubleExtra(name: String?, defaultValue: Double): Double = extras?.getDouble(name, defaultValue) ?: defaultValue
    fun getBundleExtra(name: String?): Bundle? = extras?.getBundle(name)
    fun getIntArrayExtra(name: String?): IntArray? = extras?.getIntArray(name)
    fun getStringArrayListExtra(name: String?): ArrayList<String>? = extras?.getStringArrayList(name)
    fun getIntegerArrayListExtra(name: String?): ArrayList<Int>? = extras?.getIntegerArrayList(name)
    fun hasExtra(name: String?): Boolean = extras?.containsKey(name) == true

    @Suppress("UNCHECKED_CAST")
    fun <T> getParcelableExtra(name: String?): T? = extras?.getParcelable(name) as? T

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getParcelableExtra(name: String?, clazz: Class<T>): T? = extras?.getParcelable(name)?.let { if (clazz.isInstance(it)) it as T else null }

    fun <T : java.io.Serializable> getSerializableExtra(name: String?): T? {
        @Suppress("UNCHECKED_CAST")
        return extras?.getSerializable(name) as? T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : java.io.Serializable> getSerializableExtra(name: String?, clazz: Class<T>): T? =
        extras?.getSerializable(name)?.let { if (clazz.isInstance(it)) it as T else null }

    /** URI-представление Intent'а (android.intent.scheme): «intent:#Intent;…;end». */
    fun toUri(flags: Int): String {
        val sb = StringBuilder("intent:")
        data?.let { sb.append(it) }
        sb.append("#Intent;")
        action?.let { sb.append("action=").append(it).append(';') }
        `package`?.let { sb.append("package=").append(it).append(';') }
        component?.let { sb.append("component=").append(it.packageName).append('/').append(it.className).append(';') }
        type?.let { sb.append("type=").append(it).append(';') }
        if (flags and URI_INTENT_SCHEME != 0) sb.append("launchFlags=0x").append(Integer.toHexString(flags)).append(';')
        sb.append("end")
        return sb.toString()
    }

    private fun ensureExtras(): Bundle = extras ?: Bundle().also { extras = it }

    public override fun clone(): Intent = Intent(this)

    override fun toString(): String {
        val sb = StringBuilder("Intent { ")
        action?.let { sb.append("act=").append(it).append(' ') }
        data?.let { sb.append("dat=").append(it).append(' ') }
        type?.let { sb.append("typ=").append(it).append(' ') }
        component?.let { sb.append("cmp=").append(it).append(' ') }
        extras?.let { sb.append(it) }
        sb.append('}')
        return sb.toString()
    }
}
