package com.myplayer.app.audio

import android.util.Log
import com.sun.jna.Library
import com.sun.jna.Native
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Дробный разделитель для нативного кода. JVM при старте переводит процесс в системную локаль,
 * а FFmpeg читает числа функциями libc: `atof` в демуксере HLS превращает `#EXTINF:9.987` в 9,
 * если разделитель — запятая (русская, немецкая локали), и длина трека с перемоткой сбиваются.
 * Поэтому перед разбором формата числовая категория локали возвращается к «C».
 *
 * Вызывается при каждом открытии, а не один раз: GTK (диалоги выбора файла) при своей
 * инициализации снова ставит системную локаль. Если libc недоступна через JNA, источник
 * открывается как есть.
 */
internal object NumericLocale {
    private const val TAG = "NumericLocale"

    /** Приватное объявление `setlocale` — готового в JNA нет. */
    internal interface CLocale : Library {
        /** null в [locale] — вернуть текущее имя локали категории. */
        fun setlocale(category: Int, locale: String?): String?
    }

    /** Категория LC_NUMERIC: 1 в libc (Linux, macOS), 4 в библиотеке времени выполнения Windows. */
    private val category = if (isWindows) 4 else 1

    /** В Windows сборка FFmpeg может быть связана с любой из двух библиотек времени выполнения — локаль ставится в обеих. */
    private val libraries = if (isWindows) listOf("ucrtbase", "msvcrt") else listOf("c")

    @Volatile
    private var setters: List<CLocale>? = null

    private val unavailable = AtomicBoolean(false)

    private val isWindows get() = System.getProperty("os.name").startsWith("Windows")

    private fun bind(name: String): CLocale = Native.load(name, CLocale::class.java)

    private fun setters(): List<CLocale> = setters ?: libraries.map { bind(it) }.also { setters = it }

    /** Устанавливает точку дробным разделителем, если стоит что-то другое. */
    fun ensureDecimalPoint() {
        if (unavailable.get()) return
        try {
            setters().forEach { if (it.setlocale(category, null) != "C") it.setlocale(category, "C") }
        } catch (e: LinkageError) {
            unavailable.set(true)
            Log.w(TAG, "libc недоступна: дробный разделитель локали не проверен", e)
        } catch (e: RuntimeException) {
            unavailable.set(true)
            Log.w(TAG, "Не удалось обратиться к setlocale: дробный разделитель локали не проверен", e)
        }
    }

    /** Внутренние проверки: привязка к libc, чтобы ставить локаль и читать её обратно. */
    internal fun binding(): CLocale = setters().first()

    internal fun numericCategory(): Int = category
}
