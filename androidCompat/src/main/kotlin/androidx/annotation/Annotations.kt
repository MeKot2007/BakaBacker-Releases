package androidx.annotation

/**
 * Desktop-реализация androidx.annotation: те же имена аннотаций и члены, что и в библиотеке
 * androidx.annotation-annotation. На Desktop аннотации не исполняются — они нужны, чтобы общий код
 * компилировался без изменений (и для документирования требований потоков/версий API).
 */

/** Аналог kotlin.OptIn из androidx: пометка, что API требует явного согласия на экспериментальное поведение. */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.LOCAL_VARIABLE,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.FILE,
    AnnotationTarget.TYPEALIAS
)
@Retention(AnnotationRetention.SOURCE)
@MustBeDocumented
annotation class OptIn(vararg val markerClass: kotlin.reflect.KClass<*>)

/** Требует версию Android API не ниже [api]; на Desktop всегда выполняется. */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.LOCAL_VARIABLE,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.FILE,
    AnnotationTarget.TYPEALIAS
)
@Retention(AnnotationRetention.BINARY)
annotation class RequiresApi(val api: Int)

/** Подавление lint-предупреждений по именам проверок. */
@Target(
    AnnotationTarget.ANNOTATION_CLASS,
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.LOCAL_VARIABLE,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.FILE,
    AnnotationTarget.TYPEALIAS
)
@Retention(AnnotationRetention.BINARY)
annotation class SuppressLint(vararg val value: String)

/** Помечает класс/член, который не должен обфусцироваться/удаляться (на Desktop — просто маркер). */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.FIELD)
@Retention(AnnotationRetention.BINARY)
annotation class Keep

/** Видимость члена только для тестов: виден всюду, но читателю понятно ограничение. */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.FILE
)
@Retention(AnnotationRetention.BINARY)
annotation class VisibleForTesting(val otherwise: Int = VISIBLE_FOR_TESTING_PRODUCT) {
    companion object {
        const val VISIBLE_FOR_TESTING_PRODUCT = 1
        const val VISIBLE_FOR_TESTING_TESTS = 2
        const val VISIBLE_FOR_TESTING_PACKAGE_PRIVATE = 3
        const val VISIBLE_FOR_TESTING_NONE = 5
    }
}

/** Вызов должен выполняться в главном (UI) потоке. */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION
)
@Retention(AnnotationRetention.BINARY)
annotation class MainThread

/** Вызов должен выполняться в рабочем (не UI) потоке. */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION
)
@Retention(AnnotationRetention.BINARY)
annotation class WorkerThread

/** Вызов может выполняться в любом потоке. */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION
)
@Retention(AnnotationRetention.BINARY)
annotation class AnyThread

/**
 * Помечает код, где выполнена проверка Build.VERSION.SDK_INT внутри выражения [expression]
 * (аналог lint-метаданных androidx для проверки версий до обращения к API).
 */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.FILE
)
@Retention(AnnotationRetention.BINARY)
annotation class ChecksSdkIntAtLeast(
    val api: Int = -1,
    val expression: String = "",
    val requiresApi: Int = -1
)

/** Параметр/член допускает null. */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS
)
@Retention(AnnotationRetention.BINARY)
annotation class Nullable

/** Параметр/член не допускает null. */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS
)
@Retention(AnnotationRetention.BINARY)
annotation class NonNull

/** Требует вызова super-реализации при переопределении. */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class CallSuper

/** Значение — целочисленная константа из набора [def] (IntDef/LongDef-метаданные). */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS
)
@Retention(AnnotationRetention.BINARY)
annotation class IntDef(
    vararg val value: Int,
    val flag: Boolean = false,
    val open: Boolean = false
)

/** Значение — строковая константа из набора [def] (StringDef-метаданные). */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS
)
@Retention(AnnotationRetention.BINARY)
annotation class StringDef(vararg val value: String, val open: Boolean = false)
