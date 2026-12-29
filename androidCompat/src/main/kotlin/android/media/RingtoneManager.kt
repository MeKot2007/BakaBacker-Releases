package android.media

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Desktop-реализация android.media.RingtoneManager (используется общий код только через
 * [getDefaultUri] для будильника/рингтона/уведомлений).
 *
 * На ПК системных рингтонов Android нет; URI по умолчанию строится из штатных системных
 * звуков установленной ОС (Windows %WINDIR%\Media, freedesktop-звуки Linux, /System/Library/Sounds
 * на macOS). Если подходящего системного звука найти не удалось, возвращается null — общий код
 * трактует это как «дефолтного звука нет» и остаётся только вибрация/тишина.
 */
class RingtoneManager(val context: Context? = null) {

    companion object {
        const val TYPE_RINGTONE = 1
        const val TYPE_NOTIFICATION = 2
        const val TYPE_ALARM = 4
        const val TYPE_ALL = TYPE_RINGTONE or TYPE_NOTIFICATION or TYPE_ALARM

        /**
         * URI системного звука по умолчанию для типа (первый найденный в штатных каталогах ОС),
         * либо null, если ОС не предоставляет подходящих звуков.
         */
        @JvmStatic
        fun getDefaultUri(type: Int): Uri? {
            for (name in candidatesFor(type)) {
                val file = File(name)
                if (file.isFile) return Uri.fromFile(file)
            }
            return null
        }

        /** Uri текущего дефолтного звука заданного типа (в Desktop-варианте совпадает с getDefaultUri). */
        @JvmStatic
        fun getActualDefaultRingtoneUri(context: Context?, type: Int): Uri? = getDefaultUri(type)

        private fun candidatesFor(type: Int): List<String> {
            val windowsMedia = windowsMediaDir()
            val candidates = mutableListOf<String>()
            when (type) {
                TYPE_ALARM -> {
                    if (windowsMedia != null) {
                        // Штатные будильники Windows: Alarm01.wav … Alarm10.wav
                        for (i in 1..10) candidates.add("$windowsMedia\\Alarm%02d.wav".format(i))
                    }
                    candidates.add("/usr/share/sounds/freedesktop/stereo/alarm-clock-elapsed.oga")
                    candidates.add("/usr/share/sounds/freedesktop/stereo/alarm-clock-elapsed.ogg")
                    candidates.add("/usr/share/sounds/sf3/alarm-clock-elapsed.oga")
                }
                TYPE_RINGTONE -> {
                    if (windowsMedia != null) {
                        for (i in 1..10) candidates.add("$windowsMedia\\Ring%02d.wav".format(i))
                    }
                    candidates.add("/usr/share/sounds/freedesktop/stereo/phone-incoming-call.oga")
                    candidates.add("/usr/share/sounds/freedesktop/stereo/phone-incoming-call.ogg")
                    for (name in listOf("Purr.aiff", "Submarine.aiff", "Funk.aiff")) {
                        candidates.add("/System/Library/Sounds/$name")
                    }
                }
                TYPE_NOTIFICATION -> {
                    if (windowsMedia != null) {
                        for (name in listOf("Windows Notify.wav", "Windows Notify System Generic.wav", "notify.wav", "chimes.wav", "ding.wav")) {
                            candidates.add("$windowsMedia\\$name")
                        }
                    }
                    candidates.add("/usr/share/sounds/freedesktop/stereo/message-new-instant.oga")
                    candidates.add("/usr/share/sounds/freedesktop/stereo/message-new-instant.ogg")
                    candidates.add("/usr/share/sounds/freedesktop/stereo/complete.oga")
                    for (name in listOf("Pop.aiff", "Glass.aiff")) {
                        candidates.add("/System/Library/Sounds/$name")
                    }
                }
                else -> {
                    // TYPE_ALL и прочие: тот же набор, что для рингтона
                    return candidatesFor(TYPE_RINGTONE)
                }
            }
            return candidates
        }

        private fun windowsMediaDir(): String? {
            val windir = System.getenv("WINDIR") ?: "C:\\Windows"
            val media = File("$windir\\Media")
            return if (media.isDirectory) "$windir\\Media" else null
        }
    }
}
