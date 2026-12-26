package android.os

import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File

/**
 * Desktop-реализация android.os.Environment.
 *
 * «Внешняя память» на ПК — домашний каталог пользователя: общедоступные папки Music/Pictures/…
 * там, куда их положила система (XDG user dirs на Linux, профиль на Windows/macOS).
 */
object Environment {
    const val DIRECTORY_MUSIC = "Music"
    const val DIRECTORY_PODCASTS = "Podcasts"
    const val DIRECTORY_RINGTONES = "Ringtones"
    const val DIRECTORY_ALARMS = "Alarms"
    const val DIRECTORY_NOTIFICATIONS = "Notifications"
    const val DIRECTORY_PICTURES = "Pictures"
    const val DIRECTORY_MOVIES = "Movies"
    const val DIRECTORY_DOWNLOADS = "Download"
    const val DIRECTORY_DCIM = "DCIM"
    const val DIRECTORY_DOCUMENTS = "Documents"
    const val DIRECTORY_SCREENSHOTS = "Screenshots"
    const val DIRECTORY_AUDIOBOOKS = "Audiobooks"

    const val MEDIA_MOUNTED = "mounted"
    const val MEDIA_UNMOUNTED = "unmounted"
    const val MEDIA_SHARED = "shared"
    const val MEDIA_BAD_REMOVAL = "bad_removal"
    const val MEDIA_UNMOUNTABLE = "unmountable"
    const val MEDIA_REMOVED = "removed"
    const val MEDIA_CHECKING = "checking"
    const val MEDIA_NOFS = "nofs"
    const val MEDIA_EJECTING = "ejecting"

    /** Папки по умолчанию для типов без собственной XDG-записи. */
    private val XDG_KEYS: Map<String, String> = mapOf(
        DIRECTORY_MUSIC to "XDG_MUSIC_DIR",
        DIRECTORY_PICTURES to "XDG_PICTURES_DIR",
        DIRECTORY_MOVIES to "XDG_VIDEOS_DIR",
        DIRECTORY_DOWNLOADS to "XDG_DOWNLOAD_DIR",
        DIRECTORY_DOCUMENTS to "XDG_DOCUMENTS_DIR"
    )

    private val xdgDirs: Map<String, File> by lazy { readXdgUserDirs() }

    /** Корень «внешней памяти»: домашний каталог. */
    fun getExternalStorageDirectory(): File = AndroidCompatEnv.userHome

    /** Общедоступная папка пользователя (Music, Pictures, …); создаётся при первом обращении. */
    fun getExternalStoragePublicDirectory(type: String): File =
        xdgDirs[type] ?: File(AndroidCompatEnv.userHome, type)

    fun isExternalStorageEmulated(): Boolean = true

    fun isExternalStorageRemovable(): Boolean = false

    fun getExternalStorageState(): String = MEDIA_MOUNTED

    fun getExternalStorageState(path: File?): String = MEDIA_MOUNTED

    /**
     * Путь из RELATIVE_PATH («Pictures/BakaBacker») к общедоступной папке: первый сегмент —
     * стандартная папка (берётся с учётом XDG), остальные — вложенность внутри неё.
     */
    fun resolveRelativePath(relativePath: String): File {
        val clean = relativePath.trim().trimStart('/').trimEnd('/')
        val firstSegment = clean.substringBefore('/', "")
        val rest = clean.substringAfter('/', "")
        val base = getExternalStoragePublicDirectory(firstSegment)
        return if (rest.isEmpty()) base else File(base, rest)
    }

    /** ~/.config/user-dirs.dirs: XDG_MUSIC_DIR="$HOME/Music" и т.п. */
    private fun readXdgUserDirs(): Map<String, File> {
        if (AndroidCompatEnv.isWindows || AndroidCompatEnv.isMac) return emptyMap()
        val file = File(AndroidCompatEnv.userHome, ".config/user-dirs.dirs")
        if (!file.isFile) return emptyMap()
        val result = HashMap<String, File>()
        for (line in runCatching { file.readLines() }.getOrDefault(emptyList())) {
            val match = XDG_LINE.matchEntire(line.trim()) ?: continue
            val (key, raw) = match.destructured
            val type = XDG_KEYS.entries.firstOrNull { it.value == key }?.key ?: continue
            val expanded = raw.replace("\$HOME", AndroidCompatEnv.userHome.absolutePath)
            val dir = File(expanded)
            if (dir.isAbsolute) result[type] = dir
        }
        return result
    }

    private val XDG_LINE = Regex("""^([A-Z_]+)="([^"]*)"\s*$""")
}
