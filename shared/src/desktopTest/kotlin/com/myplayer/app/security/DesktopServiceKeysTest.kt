package com.myplayer.app.security

import com.myplayer.app.DesktopSecretStorage
import com.myplayer.app.ServiceSecretBox
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.desktopKeyProtectorSchemes
import com.myplayer.app.desktopKeyProtectors
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ключи сервисов на Desktop и шифрование секретов. Проверки работают с временным каталогом
 * и подставными средствами защиты — связка ключей владельца машины не затрагивается.
 */
class DesktopServiceKeysTest {
    private companion object {
        const val ALIAS = "BakaBackerTestServiceKey"
    }

    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("baka-keys-test").toFile()
        AndroidCompatEnv.init(appName = "BakaBackerKeysTest", dataDir = dir)
    }

    @AfterTest
    fun tearDown() {
        DesktopSecretStorage.keys = null
        dir.deleteRecursively()
    }

    private fun securityDir() = File(dir, "security")

    private fun storage(vararg protectors: KeyProtector): DesktopServiceKeys =
        DesktopServiceKeys(securityDir()) { protectors.toList() }.also { DesktopSecretStorage.keys = it }

    /** Средство защиты с заданным именем; [wrapFails] — как будто ОС не дала ключ. */
    private class FakeProtector(override val scheme: String, private val wrapFails: Boolean = false) : KeyProtector {
        override fun wrap(key: ByteArray): ByteArray? = if (wrapFails) null else ByteArray(key.size) { (key[it] + 1).toByte() }

        override fun unwrap(wrapped: ByteArray): ByteArray = ByteArray(wrapped.size) { (wrapped[it] - 1).toByte() }
    }

    @Test
    fun `secret round-trips through the secret box`() {
        storage(FileKeyProtector)
        val secret = "y0_oauth_token_1234567890".toByteArray()
        val sealed = assertNotNull(ServiceSecretBox.seal(ALIAS, secret), "ключ файла всегда доступен")
        assertTrue(sealed.first.isNotBlank() && sealed.second.isNotBlank(), "шифртекст и вектор в Base64")
        assertContentEquals(secret, ServiceSecretBox.unseal(ALIAS, sealed.first, sealed.second))

        val again = assertNotNull(ServiceSecretBox.seal(ALIAS, secret))
        assertNotEquals(sealed.first, again.first, "при каждой записи новый вектор — шифртексты разные")
        assertNotEquals(sealed.second, again.second)
    }

    @Test
    fun `key survives the application restart`() {
        storage(FileKeyProtector)
        val sealed = assertNotNull(ServiceSecretBox.seal(ALIAS, "cookie-header".toByteArray()))
        // новое хранилище над тем же каталогом данных — как после перезапуска
        val restored = storage(FileKeyProtector)
        val key = assertNotNull(restored.keyFor(ALIAS))
        assertEquals(32, key.size, "AES-256")
        assertContentEquals("cookie-header".toByteArray(), ServiceSecretBox.unseal(ALIAS, sealed.first, sealed.second))
    }

    @Test
    fun `services do not read each other's secrets`() {
        storage(FileKeyProtector)
        val sealedYandex = assertNotNull(ServiceSecretBox.seal("BakaBackerYandexAuthKey", "yandex".toByteArray()))
        val sealedSoundCloud = assertNotNull(ServiceSecretBox.seal("BakaBackerSoundCloudAuthKey", "soundcloud".toByteArray()))
        assertNull(ServiceSecretBox.unseal("BakaBackerSoundCloudAuthKey", sealedYandex.first, sealedYandex.second))
        assertNull(ServiceSecretBox.unseal("BakaBackerYandexAuthKey", sealedSoundCloud.first, sealedSoundCloud.second))
    }

    @Test
    fun `tampered or truncated secret is rejected`() {
        storage(FileKeyProtector)
        val sealed = assertNotNull(ServiceSecretBox.seal(ALIAS, "secret".toByteArray()))
        val tampered = sealed.first.toCharArray().also { it[0] = if (it[0] == 'A') 'B' else 'A' }.concatToString()
        assertNull(ServiceSecretBox.unseal(ALIAS, tampered, sealed.second))
        assertNull(ServiceSecretBox.unseal(ALIAS, "!!!!", sealed.second), "не Base64")
        assertNull(ServiceSecretBox.unseal(ALIAS, sealed.first, "!!!!"))
    }

    @Test
    fun `without a key the secret box refuses and the store keeps the plain fallback`() {
        storage()
        assertNull(ServiceSecretBox.seal(ALIAS, "secret".toByteArray()), "ключа нет — шифровать нечем")
    }

    @Test
    fun `the strongest available protector is chosen and remembered`() {
        val keys = DesktopServiceKeys(securityDir()) { listOf(FakeProtector("strong", wrapFails = true), FakeProtector("weak")) }
        val key = assertNotNull(keys.keyFor(ALIAS))
        val lines = securityDir().listFiles()!!.single().readLines()
        assertEquals(listOf("BAKA-KEY 1", "weak"), lines.take(2), "сильное средство не сработало — записан резерв")

        // после перезапуска порядок средств мог измениться: ключ открывает то, которым закрыт
        val reopened = DesktopServiceKeys(securityDir()) { listOf(FakeProtector("other"), FakeProtector("weak")) }
        assertContentEquals(key, reopened.keyFor(ALIAS))

        // если ключ вовсе не восстановить (связка ключей очищена), создаётся новый:
        // старые токены расшифровать нечем, вход в сервисы придётся повторить
        val rekeyed = DesktopServiceKeys(securityDir()) { listOf(FakeProtector("other")) }
        assertNotNull(rekeyed.keyFor(ALIAS))
        assertEquals("other", securityDir().listFiles()!!.single().readLines()[1])
    }

    @Test
    fun `secret service keeps the key in the keyring and leaves a marker on disk`() {
        var stored: ByteArray? = null
        val runner: ToolRunner = { args, stdin ->
            when {
                args.contains("store") -> { stored = stdin; 0 to null }
                args.contains("lookup") -> 0 to stored
                else -> 1 to null
            }
        }
        val keys = DesktopServiceKeys(securityDir()) { listOf(SecretServiceProtector(ALIAS, runner), FileKeyProtector) }
        val key = assertNotNull(keys.keyFor(ALIAS), "связка ключей приняла ключ")
        assertContentEquals(key, stored, "в связку ушёл сам ключ")
        val lines = securityDir().listFiles()!!.single().readLines()
        assertEquals("secret-service", lines[1])
        assertFalse(lines[2].isNotEmpty(), "на диске — только пометка")

        // новый процесс: ключ читается из связки, файла с ключом нет
        val reopened = DesktopServiceKeys(securityDir()) { listOf(SecretServiceProtector(ALIAS, runner)) }
        assertContentEquals(key, reopened.keyFor(ALIAS))
    }

    @Test
    fun `keyring failure falls back to the key file`() {
        val runner: ToolRunner = { _, _ -> 1 to null }
        val keys = DesktopServiceKeys(securityDir()) { listOf(SecretServiceProtector(ALIAS, runner), FileKeyProtector) }
        assertNotNull(keys.keyFor(ALIAS))
        assertEquals("file", securityDir().listFiles()!!.single().readLines()[1])
    }

    @Test
    fun `key file is readable by the owner only`() {
        storage(FileKeyProtector)
        assertNotNull(ServiceSecretBox.seal(ALIAS, "secret".toByteArray()))
        val file = securityDir().listFiles()!!.single()
        val permissions = try {
            Files.getPosixFilePermissions(file.toPath())
        } catch (e: UnsupportedOperationException) {
            return
        }
        assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), permissions)
    }

    @Test
    fun `protectors go from the system store to the key file`() {
        assertEquals(listOf("dpapi", "file"), desktopKeyProtectorSchemes(isWindows = true, isLinux = false, inTests = false))
        assertEquals(listOf("secret-service", "file"), desktopKeyProtectorSchemes(isWindows = false, isLinux = true, inTests = false))
        assertEquals(listOf("file"), desktopKeyProtectorSchemes(isWindows = false, isLinux = false, inTests = false))
        assertEquals(listOf("file"), desktopKeyProtectorSchemes(isWindows = true, isLinux = true, inTests = true))
        // в проверках хранилище ключей никогда не выходит в связку ключей или DPAPI владельца машины
        assertEquals(listOf("file"), desktopKeyProtectors(ALIAS).map { it.scheme })
    }

    @Test
    fun `tool runner reports a missing program`() {
        val (code, out) = runSystemTool(listOf("baka-tool-that-does-not-exist"), null)
        assertEquals(-1, code)
        assertNull(out)
    }
}
