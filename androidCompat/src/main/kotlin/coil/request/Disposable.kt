package coil.request

import kotlinx.coroutines.Job

/**
 * Хэндл асинхронной загрузки (аналог coil.request.Disposable из Coil 2).
 * [dispose] отменяет загрузку — так AsyncImage отменяет работу при уходе из композиции.
 */
class Disposable internal constructor(private val job: Job) {

    /** true, если загрузка отменена. */
    val isDisposed: Boolean
        get() = job.isCancelled

    /** Отменяет загрузку. Повторный вызов и вызов после завершения — безопасны. */
    fun dispose() {
        job.cancel()
    }

    companion object {
        /** «Пустая» загрузка: уже отменена, dispose ничего не делает. */
        val EMPTY: Disposable = Disposable(Job().apply { cancel() })
    }
}
