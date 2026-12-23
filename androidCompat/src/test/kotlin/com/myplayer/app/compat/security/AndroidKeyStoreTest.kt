package com.myplayer.app.compat.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.myplayer.app.compat.AndroidCompatEnv
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.security.InvalidParameterException
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Security
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Тесты Desktop-хранилища «AndroidKeyStore»: генерация ключей через KeyGenerator,
 * шифрование AES-GCM стандартным Cipher, персистентность между «перезапусками»
 * (новый KeyStore instance + load(null)), удаление записей и права master.key.
 *
 * Каждый тест работает в собственном временном каталоге данных
 * (`AndroidCompatEnv.init(..., dataDir = ...)`), поэтому тесты не зависят от
 * конкретного каталога и не влияют друг на друга.
 */
class AndroidKeyStoreTest {

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("bakabacker-keystore-test").toFile()
        try {
            AndroidCompatEnv.init(dataDir = dir)
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun newKeyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun generateKey(alias: String, keySize: Int = 256): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(keySize)
                .build()
        )
        return generator.generateKey()
    }

    private fun encryptToBase64(key: SecretKey, plain: String): Pair<String, ByteArray> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(ciphertext, Base64.NO_WRAP) to cipher.iv
    }

    private fun decryptFromBase64(key: SecretKey, iv: ByteArray, base64Ciphertext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(Base64.decode(base64Ciphertext, Base64.NO_WRAP))
        return String(plain, Charsets.UTF_8)
    }

    @Test
    fun providerIsInstalledAndUsed() {
        withTempDir {
            // Обращение к KeyProperties внутри generateKey устанавливает провайдер автоматически
            assertNotNull(Security.getProvider(AndroidKeyStoreProvider.NAME))
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            assertEquals("AndroidKeyStore", generator.provider.name)
            val ks = newKeyStore()
            assertEquals("AndroidKeyStore", ks.provider.name)
            assertEquals("AndroidKeyStore", ks.type)
        }
    }

    @Test
    fun generatedAesKeyIs256BitsAndStored() {
        withTempDir { dir ->
            val alias = "test-alias-256"
            val key = generateKey(alias)
            assertEquals("AES", key.algorithm)
            // Осознанное отличие от Android: на Desktop ключ извлекаемый, encoded доступен.
            assertEquals(32, key.encoded.size)

            val ks = newKeyStore()
            assertTrue(ks.containsAlias(alias))
            assertTrue(ks.isKeyEntry(alias))
            assertFalse(ks.isCertificateEntry(alias))
            assertEquals(1, ks.size())
            assertNotNull(ks.getCreationDate(alias))
            assertTrue(ks.aliases().hasMoreElements())

            val stored = ks.getKey(alias, null) as SecretKey
            assertEquals("AES", stored.algorithm)
            assertEquals(key.encoded.toList(), stored.encoded.toList(), "getKey возвращает тот же ключ")

            // Файл хранилища лежит в каталоге данных теста
            assertTrue(File(dir, "keystore/keystore.properties").exists())
        }
    }

    @Test
    fun aesGcmRoundTripThroughKeyStore() {
        withTempDir {
            val alias = "test-alias-roundtrip"
            val generated = generateKey(alias)

            val (base64Ciphertext, iv) = encryptToBase64(generated, "stream-token:secret-value")
            assertEquals(12, iv.size)

            // Ключ, полученный из KeyStore (как это делают клиенты приложения)
            val ks = newKeyStore()
            val stored = ks.getKey(alias, null) as SecretKey
            assertEquals("stream-token:secret-value", decryptFromBase64(stored, iv, base64Ciphertext))
        }
    }

    @Test
    fun differentAliasesProduceDifferentKeys() {
        withTempDir {
            val keyA = generateKey("test-alias-a")
            val keyB = generateKey("test-alias-b")
            assertNotEquals(keyA.encoded.toList(), keyB.encoded.toList())

            val ks = newKeyStore()
            val (cipherA, ivA) = encryptToBase64(keyA, "payload-a")
            val (cipherB, ivB) = encryptToBase64(keyB, "payload-b")
            val storedA = ks.getKey("test-alias-a", null) as SecretKey
            val storedB = ks.getKey("test-alias-b", null) as SecretKey
            assertEquals("payload-a", decryptFromBase64(storedA, ivA, cipherA))
            assertEquals("payload-b", decryptFromBase64(storedB, ivB, cipherB))
        }
    }

    @Test
    fun regeneratingSameAliasReplacesKey() {
        withTempDir {
            val alias = "test-alias-replace"
            val first = generateKey(alias)
            val (cipherText, iv) = encryptToBase64(first, "before-regeneration")

            val second = generateKey(alias)
            assertNotEquals(first.encoded.toList(), second.encoded.toList())

            // Из хранилища извлекается уже новый ключ; старый шифртекст не расшифровывается
            val ks = newKeyStore()
            val stored = ks.getKey(alias, null) as SecretKey
            assertEquals(second.encoded.toList(), stored.encoded.toList())
            val (newCipherText, newIv) = encryptToBase64(stored, "after-regeneration")
            assertEquals("after-regeneration", decryptFromBase64(stored, newIv, newCipherText))
            assertFailsWith<Exception> { decryptFromBase64(stored, iv, cipherText) }
        }
    }

    @Test
    fun persistsAcrossProcessRestart() {
        withTempDir {
            val alias = "test-alias-restart"
            val first = generateKey(alias)
            val (cipherText, iv) = encryptToBase64(first, "must-survive-restart")

            // «Перезапуск процесса»: новый KeyStore instance + load(null)
            val restarted = newKeyStore()
            assertTrue(restarted.containsAlias(alias))
            val stored = restarted.getKey(alias, null) as SecretKey
            assertEquals("must-survive-restart", decryptFromBase64(stored, iv, cipherText))
        }
    }

    @Test
    fun deleteEntryRemovesKey() {
        withTempDir {
            val alias = "test-alias-delete"
            generateKey(alias)
            val ks = newKeyStore()
            assertTrue(ks.containsAlias(alias))
            ks.deleteEntry(alias)
            assertFalse(ks.containsAlias(alias))
            assertNull(ks.getKey(alias, null))
            assertEquals(0, ks.size())
            assertFalse(ks.aliases().hasMoreElements())
        }
    }

    @Test
    fun setKeyEntryStoresImportedSecretKey() {
        withTempDir {
            val alias = "test-alias-import"
            val imported = SecretKeySpec(ByteArray(32) { (it * 7).toByte() }, "AES")
            val ks = newKeyStore()
            ks.setKeyEntry(alias, imported, null, null)

            val stored = ks.getKey(alias, null) as SecretKey
            assertEquals(imported.encoded.toList(), stored.encoded.toList())
            assertTrue(ks.containsAlias(alias))

            ks.deleteEntry(alias)
            assertNull(ks.getKey(alias, null))
        }
    }

    @Test
    fun keyGeneratorRejectsInitWithoutSpec() {
        withTempDir {
            val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
            assertFailsWith<InvalidParameterException> { generator.init(SecureRandom()) }
            assertFailsWith<InvalidParameterException> { generator.init(256, SecureRandom()) }
            assertFailsWith<IllegalStateException> { generator.generateKey() }
        }
    }

    @Test
    fun masterKeyFileHasOwnerOnlyPermissions() {
        withTempDir { dir ->
            generateKey("test-alias-perms")
            val masterKeyFile = File(dir, "keystore/master.key")
            assertTrue(masterKeyFile.exists())
            assertEquals(32, masterKeyFile.length())
            if (AndroidCompatEnv.isLinux) {
                val perms = Files.getPosixFilePermissions(masterKeyFile.toPath())
                assertEquals(
                    setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    perms
                )
            }
        }
    }
}
