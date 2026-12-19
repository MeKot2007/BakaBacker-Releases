package android.security.keystore

/**
 * Desktop-реализация android.security.keystore.KeyPermanentlyInvalidatedException:
 * ключ стал недействительным (например, из-за смены биометрии). На Desktop ключи не
 * привязываются к биометрии, поэтому исключение не выбрасывается самим провайдером;
 * класс оставлен для совместимости API общего кода.
 */
class KeyPermanentlyInvalidatedException : IllegalStateException {
    constructor() : super()
    constructor(message: String?) : super(message)
    constructor(message: String?, cause: Throwable?) : super(message, cause)
    constructor(cause: Throwable?) : super(cause)
}
