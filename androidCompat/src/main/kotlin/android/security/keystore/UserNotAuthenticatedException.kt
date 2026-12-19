package android.security.keystore

/**
 * Desktop-реализация android.security.keystore.UserNotAuthenticatedException:
 * ключ требует аутентификации пользователя, которая ещё не выполнена. На Desktop
 * ключи не требуют аутентификации (провайдер всегда «аутентифицирован»), поэтому
 * исключение не выбрасывается; класс оставлен для совместимости API общего кода.
 */
class UserNotAuthenticatedException : IllegalStateException {
    constructor() : super()
    constructor(message: String?) : super(message)
    constructor(message: String?, cause: Throwable?) : super(message, cause)
    constructor(cause: Throwable?) : super(cause)
}
