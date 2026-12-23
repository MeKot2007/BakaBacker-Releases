package coil.decode

/**
 * Откуда загружено изображение (аналог coil.decode.DataSource из Coil 2).
 */
enum class DataSource {

    /** Данные взяты из кэша в памяти. */
    MEMORY_CACHE,

    /** Данные были уже в памяти (ImageBitmap, skia Image и т.п.) — декодирование не выполнялось. */
    MEMORY,

    /** Данные прочитаны с диска (локальный файл, ресурс, кэш на диске). */
    DISK,

    /** Данные скачаны по сети. */
    NETWORK;

    /** true, если данные взяты из кэша в памяти. */
    val isFromMemory: Boolean
        get() = this == MEMORY_CACHE || this == MEMORY
}
