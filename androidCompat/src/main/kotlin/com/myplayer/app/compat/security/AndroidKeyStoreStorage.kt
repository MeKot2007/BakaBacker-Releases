package com.myplayer.app.compat.security

import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.Properties
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Дисковое хранилище ключей «AndroidKeyStore» для Desktop.
 *
 * Формат на диске (каталог `[appDir]/keystore/`):
 * - `master.key` — мастер-ключ AES-256 (32 случайных байта), права «только владелец»
 *   (POSIX 600; на Windows права наследуются от ACL каталога профиля);
 * - `keystore.properties` — словарь `alias → (алгоритм, закодированный ключ, метаданные)`,
 *   где сам ключ зашифрован AES-GCM мастер-ключом (блоб = nonce || ciphertext, тег 128 бит).
 *
 * Запись атомарная: файл пишется во временный файл, затем переименовывается.
 * Все операции читают актуальное состояние с диска, поэтому несколько `KeyStore`-инстансов
 * (и «перезапуск процесса») всегда видят одни и те же данные.
 */
internal object AndroidKeyStoreStorage {

    /** Запись хранилища: сгенерированный/импортированный ключ и его характеристики. */
    class StoredKey(
        val alias: String,
        val algorithm: String,
        val keyBytes: ByteArray,
        val createdAt: Long,
        val keySizeBits: Int,
        val purposes: Int,
        val blockModes: List<String>,
        val encryptionPaddings: List<String>,
        val digests: List<String>,
        val userAuthenticationRequired: Boolean,
    )

    private const val MASTER_KEY_FILE_NAME = "master.key"
    private const val STORE_FILE_NAME = "keystore.properties"
    private const val MASTER_KEY_BYTES = 32
    private const val GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_NONCE_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val lock = Any()
    private val entryKeyRegex = Regex("""e\.(\d+)\.(\w+)""")

    private fun keystoreDir(): File = File(AndroidCompatEnv.appDir, "keystore").apply { mkdirs() }

    private fun storeFile(): File = File(keystoreDir(), STORE_FILE_NAME)

    private fun masterKeyFile(): File = File(keystoreDir(), MASTER_KEY_FILE_NAME)

    // ---- Публичные операции над хранилищем ----

    /** Возвращает ключ по псевдониму или null, если записи нет. */
    fun get(alias: String): StoredKey? = synchronized(lock) { readEntries()[alias] }

    /** Добавляет запись (перезаписывая существующую с тем же alias). */
    fun put(entry: StoredKey) {
        synchronized(lock) {
            val entries = readEntries()
            entries[entry.alias] = entry
            writeEntries(entries)
        }
    }

    /** Удаляет запись; true, если запись существовала. */
    fun remove(alias: String): Boolean = synchronized(lock) {
        val entries = readEntries()
        val removed = entries.remove(alias) != null
        if (removed) writeEntries(entries)
        removed
    }

    /** Все псевдонимы записей. */
    fun aliases(): Set<String> = synchronized(lock) { readEntries().keys.toSet() }

    /** Есть ли запись с таким псевдонимом. */
    fun contains(alias: String): Boolean = synchronized(lock) { readEntries().containsKey(alias) }

    // ---- Мастер-ключ и шифрование блобов ----

    /** Мастер-ключ AES-256: читается из `master.key` или создаётся при первом обращении. */
    private fun masterKey(): SecretKeySpec = synchronized(lock) {
        val file = masterKeyFile()
        if (file.exists()) {
            val bytes = file.readBytes()
            if (bytes.size != MASTER_KEY_BYTES) {
                throw GeneralSecurityException(
                    "Файл мастер-ключа повреждён: ожидается $MASTER_KEY_BYTES байт, получено ${bytes.size}"
                )
            }
            SecretKeySpec(bytes, "AES")
        } else {
            val bytes = ByteArray(MASTER_KEY_BYTES).also { SecureRandom().nextBytes(it) }
            val tmp = File(keystoreDir(), "$MASTER_KEY_FILE_NAME.tmp")
            tmp.writeBytes(bytes)
            restrictPermissions(tmp)
            moveAtomically(tmp, file)
            SecretKeySpec(bytes, "AES")
        }
    }

    private fun encryptWithMaster(plain: ByteArray): ByteArray {
        val nonce = ByteArray(GCM_NONCE_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey(), GCMParameterSpec(GCM_TAG_BITS, nonce))
        return nonce + cipher.doFinal(plain)
    }

    private fun decryptWithMaster(blob: ByteArray): ByteArray {
        if (blob.size < GCM_NONCE_BYTES + GCM_TAG_BITS / 8) {
            throw GeneralSecurityException("Повреждённый блоб ключа: слишком короткий")
        }
        val nonce = blob.copyOfRange(0, GCM_NONCE_BYTES)
        val ciphertext = blob.copyOfRange(GCM_NONCE_BYTES, blob.size)
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(GCM_TAG_BITS, nonce))
        return cipher.doFinal(ciphertext)
    }

    // ---- Чтение/запись файла хранилища ----

    private fun readEntries(): MutableMap<String, StoredKey> {
        val file = storeFile()
        if (!file.exists()) return mutableMapOf()
        val props = Properties()
        try {
            file.inputStream().use { props.load(it) }
        } catch (e: IOException) {
            throw GeneralSecurityException("Не удалось прочитать файл хранилища ключей: ${file.path}", e)
        }
        val fieldsByIndex = LinkedHashMap<Int, MutableMap<String, String>>()
        for (name in props.stringPropertyNames()) {
            val match = entryKeyRegex.matchEntire(name) ?: continue
            val index = match.groupValues[1].toInt()
            fieldsByIndex.getOrPut(index) { mutableMapOf() }[match.groupValues[2]] = props.getProperty(name)
        }
        val result = LinkedHashMap<String, StoredKey>()
        for ((_, fields) in fieldsByIndex) {
            val alias = fields["alias"] ?: continue
            val algorithm = fields["alg"] ?: continue
            val blobBase64 = fields["blob"] ?: continue
            val keyBytes = try {
                decryptWithMaster(Base64.getDecoder().decode(blobBase64))
            } catch (e: GeneralSecurityException) {
                throw GeneralSecurityException("Не удалось расшифровать ключ «$alias»", e)
            }
            result[alias] = StoredKey(
                alias = alias,
                algorithm = algorithm,
                keyBytes = keyBytes,
                createdAt = fields["created"]?.toLongOrNull() ?: 0L,
                keySizeBits = fields["bits"]?.toIntOrNull() ?: (keyBytes.size * 8),
                purposes = fields["pp"]?.toIntOrNull() ?: 0,
                blockModes = splitCsv(fields["bm"]),
                encryptionPaddings = splitCsv(fields["ep"]),
                digests = splitCsv(fields["dg"]),
                userAuthenticationRequired = fields["ua"] == "1",
            )
        }
        return result
    }

    private fun writeEntries(entries: Map<String, StoredKey>) {
        val props = Properties()
        var index = 0
        for (entry in entries.values.sortedBy { it.alias }) {
            props.setProperty("e.$index.alias", entry.alias)
            props.setProperty("e.$index.alg", entry.algorithm)
            props.setProperty("e.$index.created", entry.createdAt.toString())
            props.setProperty("e.$index.blob", Base64.getEncoder().encodeToString(encryptWithMaster(entry.keyBytes)))
            props.setProperty("e.$index.bits", entry.keySizeBits.toString())
            props.setProperty("e.$index.pp", entry.purposes.toString())
            props.setProperty("e.$index.bm", entry.blockModes.joinToString(","))
            props.setProperty("e.$index.ep", entry.encryptionPaddings.joinToString(","))
            props.setProperty("e.$index.dg", entry.digests.joinToString(","))
            props.setProperty("e.$index.ua", if (entry.userAuthenticationRequired) "1" else "0")
            index++
        }
        val tmp = File(keystoreDir(), "$STORE_FILE_NAME.tmp")
        tmp.outputStream().use { props.store(it, "Baka Backer Desktop: AndroidKeyStore (ключи зашифрованы мастер-ключом)") }
        restrictPermissions(tmp)
        moveAtomically(tmp, storeFile())
    }

    private fun splitCsv(value: String?): List<String> =
        value?.takeIf { it.isNotEmpty() }?.split(',') ?: emptyList()

    // ---- Файловые вспомогательные операции ----

    /** Ограничивает права файла до «только владелец» (POSIX 600); на Windows ничего не делает. */
    private fun restrictPermissions(file: File) {
        try {
            Files.setPosixFilePermissions(
                file.toPath(),
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
            )
        } catch (_: UnsupportedOperationException) {
            // Файловая система без POSIX (Windows): права наследуются от ACL каталога профиля.
        } catch (_: IOException) {
            // Некоторые ФС (например, сетевые маунты) не позволяют менять права — оставляем как есть.
        }
    }

    /** Атомарная запись: tmp + rename, с откатом на неатомарный rename, если ФС его не поддерживает. */
    private fun moveAtomically(tmp: File, target: File) {
        try {
            Files.move(
                tmp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Утилита для SPI: собирает [SecretKey] из байтов записи. */
    internal fun secretKeyOf(entry: StoredKey): SecretKeySpec = SecretKeySpec(entry.keyBytes, entry.algorithm)
}
