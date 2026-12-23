package android.net

import java.io.File

/**
 * Desktop-реализация android.net.Uri: иерархический URI с теми же правилами разбора, кодирования и
 * сравнения, что и на Android (equals/hashCode — по строковому представлению).
 *
 * Отличие одно: путь вида «C:/Music» (буква диска Windows) не считается схемой «C».
 */
class Uri private constructor(
    /** Точное строковое представление — то, что вернёт toString(). */
    private val uriString: String
) : Comparable<Uri> {

    private class Encoded(val raw: String) {
        val decoded: String by lazy { UriCodec.decode(raw) }
    }

    private class Parts(raw: String) {
        var opaque = false
        var scheme: String? = null
        var schemeSpecificPart: Encoded? = null
        var authority: Encoded? = null
        var path: Encoded? = null
        var query: Encoded? = null
        var fragment: Encoded? = null

        init {
            var rest = raw
            val hash = rest.indexOf('#')
            if (hash >= 0) {
                fragment = Encoded(rest.substring(hash + 1))
                rest = rest.substring(0, hash)
            }
            val colon = rest.indexOf(':')
            val looksLikeWindowsDrive = colon == 1 && rest[0].isLetter()
            if (colon > 0 && !looksLikeWindowsDrive) {
                val candidate = rest.substring(0, colon)
                val valid = candidate[0].isLetter() &&
                    candidate.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
                if (valid) {
                    scheme = candidate
                    rest = rest.substring(colon + 1)
                }
            }
            opaque = scheme != null && !rest.startsWith("/")
            if (opaque) {
                // opaque-URI (mailto:, about: ...): query формально лежит внутри scheme-specific part
                val q = rest.indexOf('?')
                if (q >= 0) query = Encoded(rest.substring(q + 1))
                schemeSpecificPart = Encoded(rest)
            } else {
                val q = rest.indexOf('?')
                if (q >= 0) {
                    query = Encoded(rest.substring(q + 1))
                    rest = rest.substring(0, q)
                }
                if (rest.startsWith("//")) {
                    val end = rest.indexOf('/', 2)
                    if (end < 0) {
                        authority = Encoded(rest.substring(2))
                        path = Encoded("")
                    } else {
                        authority = Encoded(rest.substring(2, end))
                        path = Encoded(rest.substring(end))
                    }
                } else {
                    path = Encoded(rest)
                }
            }
        }
    }

    private val parsed: Parts by lazy { Parts(uriString) }

    // Свойства — для Kotlin-кода общего модуля (uri.path, uri.scheme …), функции getX() — для вызовов
    // в Java-стиле, как у настоящего android.net.Uri.
    @get:JvmName("opaqueProp") val isOpaque: Boolean get() = parsed.opaque
    fun isOpaque(): Boolean = parsed.opaque
    @get:JvmName("hierarchicalProp") val isHierarchical: Boolean get() = !parsed.opaque
    fun isHierarchical(): Boolean = !parsed.opaque
    @get:JvmName("relativeProp") val isRelative: Boolean get() = parsed.scheme == null
    fun isRelative(): Boolean = parsed.scheme == null
    @get:JvmName("absoluteProp") val isAbsolute: Boolean get() = parsed.scheme != null
    fun isAbsolute(): Boolean = parsed.scheme != null
    fun isEmpty(): Boolean = uriString.isEmpty()

    @get:JvmName("scheme") val scheme: String? get() = parsed.scheme
    fun getScheme(): String? = parsed.scheme
    @get:JvmName("schemeSpecificPart") val schemeSpecificPart: String? get() = parsed.schemeSpecificPart?.decoded
    fun getSchemeSpecificPart(): String? = schemeSpecificPart
    fun getEncodedSchemeSpecificPart(): String? = parsed.schemeSpecificPart?.raw
    @get:JvmName("authority") val authority: String? get() = parsed.authority?.decoded
    fun getAuthority(): String? = authority
    fun getEncodedAuthority(): String? = parsed.authority?.raw

    @get:JvmName("userInfo") val userInfo: String? get() = splitAuthority()?.first
    fun getUserInfo(): String? = userInfo
    @get:JvmName("host") val host: String? get() = splitAuthority()?.second?.substringBeforeLast(':')?.takeIf { it.isNotEmpty() }
    fun getHost(): String? = host
    @get:JvmName("port") val port: Int get() = splitAuthority()?.second?.substringAfterLast(':')?.toIntOrNull() ?: -1
    fun getPort(): Int = port

    private fun splitAuthority(): Pair<String?, String>? {
        val a = parsed.authority?.decoded ?: return null
        val at = a.lastIndexOf('@')
        return if (at >= 0) a.substring(0, at) to a.substring(at + 1) else null to a
    }

    /**
     * Путь файла в виде, пригодном для java.io.File: как и на Android, `Uri.fromFile(f).path`
     * совпадает с абсолютным путём файла. На Windows URI хранит путь со слэшами и с ведущим «/»
     * перед буквой диска (`file:///D:/Music/a.mp3` — иначе буква диска попадает в authority),
     * а здесь он возвращается как `D:\Music\a.mp3`.
     */
    @get:JvmName("path") val path: String? get() = parsed.path?.decoded?.let { if (scheme == "file") nativeFilePath(it) else it }
    fun getPath(): String? = path
    fun getEncodedPath(): String? = parsed.path?.raw
    @get:JvmName("query") val query: String? get() = parsed.query?.decoded
    fun getQuery(): String? = query
    fun getEncodedQuery(): String? = parsed.query?.raw
    @get:JvmName("fragment") val fragment: String? get() = parsed.fragment?.decoded
    fun getFragment(): String? = fragment
    fun getEncodedFragment(): String? = parsed.fragment?.raw

    /** Сегменты пути в декодированном виде (аналог getPathSegments()). */
    @get:JvmName("pathSegments") val pathSegments: List<String>
        get() {
            val p = parsed.path?.raw ?: return emptyList()
            if (p.isEmpty()) return emptyList()
            return p.split('/').filter { it.isNotEmpty() }.map { UriCodec.decode(it) }
        }

    fun getPathSegments(): List<String> = pathSegments

    @get:JvmName("lastPathSegment") val lastPathSegment: String? get() = pathSegments.lastOrNull()
    fun getLastPathSegment(): String? = lastPathSegment

    fun getQueryParameter(key: String): String? {
        val q = parsed.query?.raw ?: return null
        for (pair in q.split('&')) {
            val (k, v) = parseQueryPair(pair) ?: continue
            if (k == key) return v
        }
        return null
    }

    fun getQueryParameters(key: String): List<String> {
        val q = parsed.query?.raw ?: return emptyList()
        val out = ArrayList<String>()
        for (pair in q.split('&')) {
            parseQueryPair(pair)?.let { (k, v) -> if (k == key) out.add(v) }
        }
        return out
    }

    /** Имена параметров запроса в порядке следования; повторяющиеся входят один раз. */
    @get:JvmName("getQueryParameterNames")
    val queryParameterNames: Set<String>
        get() {
            val q = parsed.query?.raw ?: return emptySet()
            val out = LinkedHashSet<String>()
            for (pair in q.split('&')) {
                parseQueryPair(pair)?.let { (k, _) -> out += k }
            }
            return out
        }

    private fun parseQueryPair(pair: String): Pair<String, String>? {
        if (pair.isEmpty()) return null
        val eq = pair.indexOf('=')
        return if (eq >= 0) {
            UriCodec.decode(pair.substring(0, eq)) to UriCodec.decode(pair.substring(eq + 1))
        } else {
            UriCodec.decode(pair) to ""
        }
    }

    fun getBooleanQueryParameter(key: String, defaultValue: Boolean): Boolean {
        val v = getQueryParameter(key) ?: return defaultValue
        return when (v.lowercase()) {
            "1", "true", "on", "yes" -> true
            "0", "false", "off", "no" -> false
            else -> defaultValue
        }
    }

    fun normalizeScheme(): Uri {
        val s = parsed.scheme ?: return this
        val lower = s.lowercase()
        if (lower == s) return this
        return Uri(lower + uriString.substring(s.length))
    }

    fun buildUpon(): Builder = Builder().encodedString(uriString)

    override fun toString(): String = uriString
    override fun equals(other: Any?): Boolean = other is Uri && other.uriString == uriString
    override fun hashCode(): Int = uriString.hashCode()
    override fun compareTo(other: Uri): Int = uriString.compareTo(other.uriString)

    class Builder {
        private var scheme: String? = null
        private var encodedAuthority: String? = null
        private var encodedPath: String? = null
        private var encodedQuery: String? = null
        private var encodedFragment: String? = null

        internal fun encodedString(value: String): Builder {
            val p = Parts(value)
            scheme = p.scheme
            encodedAuthority = p.authority?.raw
            encodedPath = p.path?.raw ?: p.schemeSpecificPart?.raw?.substringBefore('?') ?: ""
            encodedQuery = p.query?.raw
            encodedFragment = p.fragment?.raw
            return this
        }

        fun scheme(scheme: String?): Builder = apply { this.scheme = scheme }
        fun authority(authority: String?): Builder = apply { encodedAuthority = authority?.let { UriCodec.encode(it, AUTHORITY_ALLOW) } }
        fun encodedAuthority(authority: String?): Builder = apply { encodedAuthority = authority }
        fun path(path: String?): Builder = apply { encodedPath = path?.let { UriCodec.encode(fileUriPath(it), if (IS_WINDOWS_FS) "/:" else "/") } }
        fun encodedPath(path: String?): Builder = apply { encodedPath = path?.let { fileUriPath(it) } }
        /** Добавляет декодированный сегмент; null — no-op (как appendPath(null) на Android). */
        fun appendPath(newSegment: String?): Builder =
            if (newSegment == null) this else apply { appendEncodedPath(UriCodec.encode(newSegment, null)) }

        fun appendEncodedPath(newSegment: String?): Builder = apply {
            if (newSegment == null) return@apply
            val base = encodedPath ?: ""
            encodedPath = when {
                // путь всегда начинается с «/», иначе первый сегмент прилипнет к авторитету
                base.isEmpty() -> "/$newSegment"
                base.endsWith("/") -> base + newSegment
                else -> "$base/$newSegment"
            }
        }

        fun query(query: String?): Builder = apply { encodedQuery = query?.let { UriCodec.encode(it, null) } }
        fun encodedQuery(query: String?): Builder = apply { encodedQuery = query }
        fun clearQuery(): Builder = apply { encodedQuery = null }

        fun appendQueryParameter(key: String, value: String): Builder = apply {
            val encodedKey = UriCodec.encode(key, null)
            val encodedValue = UriCodec.encode(value, null)
            val q = encodedQuery
            encodedQuery = if (q.isNullOrEmpty()) "$encodedKey=$encodedValue" else "$q&$encodedKey=$encodedValue"
        }

        fun fragment(fragment: String?): Builder = apply { encodedFragment = fragment?.let { UriCodec.encode(it, null) } }
        fun encodedFragment(fragment: String?): Builder = apply { encodedFragment = fragment }

        fun build(): Uri {
            val sb = StringBuilder()
            scheme?.let { sb.append(it).append(':') }
            if (encodedAuthority != null) sb.append("//").append(encodedAuthority)
            encodedPath?.let { sb.append(it) }
            encodedQuery?.let { sb.append('?').append(it) }
            encodedFragment?.let { sb.append('#').append(it) }
            return Uri(sb.toString())
        }
    }

    companion object {
        @JvmField
        val EMPTY: Uri = Uri("")

        /** Разбирает строку; как и на Android, не выбрасывает исключений на «странном» вводе. */
        fun parse(uriString: String): Uri = Uri(uriString)

        fun fromFile(file: File): Uri =
            Builder().scheme("file").authority("").encodedPath(UriCodec.encode(fileUriPath(file.absolutePath), if (IS_WINDOWS_FS) "/:" else "/")).build()

        fun fromParts(scheme: String?, ssp: String?, fragment: String?): Uri {
            val sb = StringBuilder()
            if (scheme != null) sb.append(scheme).append(':')
            if (ssp != null) sb.append(ssp)
            if (fragment != null) sb.append('#').append(fragment)
            return Uri(sb.toString())
        }

        fun encode(s: String): String = UriCodec.encode(s, null)
        fun encode(s: String, allow: String?): String = UriCodec.encode(s, allow)

        /** Возвращает null только для null-входа; кривые %-последовательности не считаются ошибкой. */
        fun decode(s: String?): String? = s?.let { UriCodec.decode(it) }

        private const val AUTHORITY_ALLOW = "-_.!~'()*[]@:&=+$,;:"
    }
}

/** Кодирование/декодирование по правилам android.net.UriCodec. */
internal object UriCodec {
    private const val SAFE = "_-!.~'()*"

    fun encode(s: String, allow: String?): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val ch = cp.toChar()
            val plain = cp < 0x80 && (ch.isLetterOrDigitAscii() || SAFE.indexOf(ch) >= 0 || (allow != null && allow.indexOf(ch) >= 0))
            if (plain) {
                sb.append(ch)
            } else {
                for (b in String(Character.toChars(cp)).toByteArray(Charsets.UTF_8)) {
                    val v = b.toInt() and 0xFF
                    sb.append('%').append(hex(v shr 4)).append(hex(v and 0xF))
                }
            }
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    private fun Char.isLetterOrDigitAscii(): Boolean =
        this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

    private fun hex(v: Int): Char = if (v < 10) ('0' + v) else ('A' + (v - 10))

    /** Декодирует %-последовательности (UTF-8). Кривые последовательности остаются как есть. */
    fun decode(s: String): String {
        if (s.indexOf('%') < 0) return s
        val out = java.io.ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 < s.length) {
                val hi = Character.digit(s[i + 1], 16)
                val lo = Character.digit(s[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            val cp = s.codePointAt(i)
            val b = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8)
            out.write(b, 0, b.size)
            i += Character.charCount(cp)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}

/** Файловая система с разделителем «\\» и буквами дисков (Windows). */
internal val IS_WINDOWS_FS = File.separatorChar == '\\'

/** `D:/dir/file`, `/D:/dir/file` — путь с буквой диска Windows. */
private val DRIVE_PATH = Regex("^/?[A-Za-z]:(/.*)?")

/**
 * Путь для URI: на Windows — со слэшами и с ведущим «/» перед буквой диска
 * (`D:\Music\a.mp3` → `/D:/Music/a.mp3`); путь UNC (`\\server\share\a.mp3`) — со слэшами.
 * На остальных системах путь не меняется.
 */
internal fun fileUriPath(path: String, windows: Boolean = File.separatorChar == '\\'): String {
    if (!windows) return path
    val p = path.replace('\\', '/')
    // повторное применение ничего не меняет: fromFile и encodedPath зовут её обе
    return if (DRIVE_PATH.matches(p) && !p.startsWith("/")) "/$p" else p
}

/**
 * Обратное преобразование: путь из URI (`/D:/Music/a.mp3`) — в путь файловой системы
 * (`D:\Music\a.mp3`). На остальных системах путь не меняется.
 */
internal fun nativeFilePath(path: String, windows: Boolean = File.separatorChar == '\\'): String {
    if (!windows) return path
    if (DRIVE_PATH.matches(path)) return path.substring(1).replace('/', '\\')
    if (path.startsWith("//")) return "\\" + path.substring(1).replace('/', '\\')
    return path
}
