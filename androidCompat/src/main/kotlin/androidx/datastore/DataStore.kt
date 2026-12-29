package androidx.datastore

import kotlinx.coroutines.flow.Flow

/** Desktop-реализация androidx.datastore.DataStore: поток данных и атомарное обновление. */
interface DataStore<T> {
    /** Текущее значение и все последующие изменения. */
    val data: Flow<T>

    /** Атомарно обновляет значение: transform получает текущее состояние и возвращает новое. */
    suspend fun updateData(transform: suspend (T) -> T): T
}
