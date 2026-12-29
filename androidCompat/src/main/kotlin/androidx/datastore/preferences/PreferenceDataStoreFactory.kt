package androidx.datastore.preferences

import android.content.Context
import androidx.datastore.DataStore
import androidx.datastore.preferences.core.PreferenceDataStore
import androidx.datastore.preferences.core.Preferences
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.properties.ReadOnlyProperty

/** Один экземпляр DataStore на файл в рамках процесса — как требует контракт androidx. */
private val instances = ConcurrentHashMap<String, DataStore<Preferences>>()

private fun storeFor(file: File): DataStore<Preferences> = instances.getOrPut(file.absolutePath) { PreferenceDataStore(file) }

/**
 * Desktop-реализация androidx.datastore.preferences.preferencesDataStore.
 *
 * Свойство-делегат отдаёт DataStore файла files/datastore/<name>.preferences_pb:
 * `private val Context.settingsDataStore by preferencesDataStore(name = "settings")`.
 */
fun preferencesDataStore(name: String): ReadOnlyProperty<Context, DataStore<Preferences>> {
    require(name.isNotBlank()) { "DataStore name must not be blank" }
    return ReadOnlyProperty { context, _ -> storeFor(File(context.filesDir, "datastore/$name.preferences_pb")) }
}

/** Создание DataStore по абсолютному пути (аналог PreferenceDataStoreFactory.create с produceFile). */
object PreferenceDataStoreFactory {
    fun create(produceFile: () -> File): DataStore<Preferences> {
        val file = produceFile()
        require(file.isAbsolute) { "DataStore file must be an absolute path: ${file.path}" }
        return storeFor(file)
    }
}
