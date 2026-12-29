package com.myplayer.app.compat.security

import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * SPI хранилища ключей «AndroidKeyStore» (тип KeyStore «AndroidKeyStore») для Desktop.
 *
 * Данные хранятся на диске (см. [AndroidKeyStoreStorage]); `load(null)` не требует потока —
 * состояние читается с диска при каждом обращении, поэтому разные `KeyStore`-инстансы в
 * одном процессе и «перезапуск процесса» всегда видят одни и те же записи.
 *
 * Осознанное отличие от Android: `getKey` возвращает обычный [SecretKeySpec] с доступным
 * `encoded` (на Android ключи — неизвлекаемые объекты keystore, у которых `encoded == null`).
 * Это позволяет использовать стандартный SunJCE `Cipher` («AES/GCM/NoPadding») без
 * переопределения криптопровайдеров.
 */
class AndroidKeyStoreSpi : KeyStoreSpi() {

    override fun engineLoad(stream: InputStream?, password: CharArray?) {
        // Поток и пароль игнорируются (как на Android): хранилище всегда отображается
        // на каталог приложения на диске; записи читаются лениво при каждой операции.
    }

    override fun engineStore(stream: OutputStream?, password: CharArray?) {
        // Как на Android: у AndroidKeyStore нет операции store() — каждая мутация
        // уже сохранена на диск атомарно.
        throw UnsupportedOperationException("store() not supported")
    }

    override fun engineGetKey(alias: String?, password: CharArray?): Key? {
        if (alias == null) return null
        val entry = AndroidKeyStoreStorage.get(alias) ?: return null
        return try {
            AndroidKeyStoreStorage.secretKeyOf(entry)
        } catch (e: Exception) {
            throw UnrecoverableKeyException("Не удалось восстановить ключ «$alias»: ${e.message}")
        }
    }

    override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<Certificate>?) {
        if (alias == null) throw KeyStoreException("alias == null")
        if (chain != null) throw KeyStoreException("certificate chain is not supported for AndroidKeyStore secret keys")
        if (key !is SecretKey) throw KeyStoreException("AndroidKeyStore SPI поддерживает только SecretKey, получено: ${key?.algorithm}")
        val encoded = key.encoded
            ?: throw KeyStoreException("Ключ «${key.algorithm}» не отдаёт закодированные байты (encoded == null)")
        AndroidKeyStoreStorage.put(
            AndroidKeyStoreStorage.StoredKey(
                alias = alias,
                algorithm = key.algorithm,
                keyBytes = encoded,
                createdAt = System.currentTimeMillis(),
                keySizeBits = encoded.size * 8,
                purposes = 0,
                blockModes = emptyList(),
                encryptionPaddings = emptyList(),
                digests = emptyList(),
                userAuthenticationRequired = false,
            )
        )
    }

    override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<Certificate>?) {
        // Как на Android: запись ключа из «голых» байтов не поддерживается — только
        // setKeyEntry с SecretKey или генерация через KeyGenerator.
        throw KeyStoreException("setKeyEntry(alias, byte[], chain) is not supported")
    }

    override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) {
        throw KeyStoreException("certificate entries are not supported")
    }

    override fun engineGetCertificate(alias: String?): Certificate? = null

    override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null

    override fun engineGetCertificateAlias(certificate: Certificate?): String? = null

    override fun engineIsCertificateEntry(alias: String?): Boolean = false

    override fun engineIsKeyEntry(alias: String?): Boolean = alias != null && AndroidKeyStoreStorage.contains(alias)

    /** Дата создания записи (сохраняется при генерации/импорте ключа). */
    override fun engineGetCreationDate(alias: String?): Date? {
        val resolvedAlias = alias ?: return null
        val entry = AndroidKeyStoreStorage.get(resolvedAlias) ?: return null
        return Date(entry.createdAt)
    }

    override fun engineDeleteEntry(alias: String?) {
        if (alias == null) throw KeyStoreException("alias == null")
        AndroidKeyStoreStorage.remove(alias)
    }

    override fun engineContainsAlias(alias: String?): Boolean = alias != null && AndroidKeyStoreStorage.contains(alias)

    override fun engineAliases(): Enumeration<String> =
        Collections.enumeration(AndroidKeyStoreStorage.aliases().sorted())

    override fun engineSize(): Int = AndroidKeyStoreStorage.aliases().size
}
