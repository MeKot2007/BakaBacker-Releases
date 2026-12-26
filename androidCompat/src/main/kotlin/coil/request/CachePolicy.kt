package coil.request

/**
 * Политика использования кэшей для конкретного запроса (аналог coil.request.CachePolicy из Coil 2).
 */
enum class CachePolicy {

    /** Кэш читается и заполняется. */
    ENABLED,

    /** Кэш заполняется, но не читается. */
    WRITE_ONLY,

    /** Кэш читается, но не заполняется. */
    READ_ONLY,

    /** Кэш не используется. */
    DISABLED;

    /** Разрешено ли чтение из кэша. */
    val readEnabled: Boolean
        get() = this == ENABLED || this == READ_ONLY

    /** Разрешена ли запись в кэш. */
    val writeEnabled: Boolean
        get() = this == ENABLED || this == WRITE_ONLY
}
