package android.security.keystore

import com.myplayer.app.compat.security.AndroidKeyStore
import java.security.spec.AlgorithmParameterSpec

/**
 * Desktop-реализация android.security.keystore.KeyGenParameterSpec: параметры генерации ключа
 * в хранилище «AndroidKeyStore». Экземпляр создаётся только через [Builder].
 *
 * Первое обращение к классу устанавливает JCA-провайдер «AndroidKeyStore» (как на Android,
 * где константы и спеки из этого пакета неразрывно связаны с хранилищем).
 *
 * На Desktop все параметры ключа сохраняются в метаданных записи и доступны через геттеры;
 * ограничения аппаратного TEE (неотчуждаемость ключа) не воспроизводятся — см. KDoc провайдера.
 */
class KeyGenParameterSpec private constructor(
    keystoreAlias: String,
    purposes: Int,
    keySize: Int,
    blockModes: Array<String>,
    encryptionPaddings: Array<String>,
    digests: Array<String>,
    signaturePaddings: Array<String>,
    randomizedEncryptionRequired: Boolean,
    userAuthenticationRequired: Boolean,
    userAuthenticationValidityDurationSeconds: Int
) : AlgorithmParameterSpec {

    private val keystoreAliasField: String = keystoreAlias
    private val purposesField: Int = purposes
    private val keySizeField: Int = keySize
    private val blockModesField: Array<String> = blockModes.copyOf()
    private val encryptionPaddingsField: Array<String> = encryptionPaddings.copyOf()
    private val digestsField: Array<String> = digests.copyOf()
    private val signaturePaddingsField: Array<String> = signaturePaddings.copyOf()
    private val randomizedEncryptionRequiredField: Boolean = randomizedEncryptionRequired
    private val userAuthenticationRequiredField: Boolean = userAuthenticationRequired
    private val userAuthValiditySecondsField: Int = userAuthenticationValidityDurationSeconds

    /** Псевдоним записи в хранилище. */
    @get:JvmName("keystoreAliasProp")
    val keystoreAlias: String get() = keystoreAliasField

    /** Псевдоним записи в хранилище (Java-форма). */
    fun getKeystoreAlias(): String = keystoreAlias

    /** Битовая маска назначений ключа (PURPOSE_*). */
    @get:JvmName("purposesProp")
    val purposes: Int get() = purposesField

    /** Битовая маска назначений ключа (Java-форма). */
    fun getPurposes(): Int = purposes

    /** Размер ключа в битах; -1 — «по умолчанию для алгоритма» (на Desktop — 256 для AES). */
    @get:JvmName("keySizeProp")
    val keySize: Int get() = keySizeField

    /** Размер ключа в битах (Java-форма). */
    fun getKeySize(): Int = keySize

    /** Режимы блочного шифрования (BLOCK_MODE_*); защитная копия. */
    @get:JvmName("blockModesProp")
    val blockModes: Array<String> get() = blockModesField.copyOf()

    /** Режимы блочного шифрования (Java-форма). */
    fun getBlockModes(): Array<String> = blockModes

    /** Схемы паддинга шифрования (ENCRYPTION_PADDING_*); защитная копия. */
    @get:JvmName("encryptionPaddingsProp")
    val encryptionPaddings: Array<String> get() = encryptionPaddingsField.copyOf()

    /** Схемы паддинга шифрования (Java-форма). */
    fun getEncryptionPaddings(): Array<String> = encryptionPaddings

    /** Дайджесты (DIGEST_*); защитная копия. */
    @get:JvmName("digestsProp")
    val digests: Array<String> get() = digestsField.copyOf()

    /** Дайджесты (Java-форма). */
    fun getDigests(): Array<String> = digests

    /** Схемы паддинга подписи (SIGNATURE_PADDING_*); защитная копия. */
    @get:JvmName("signaturePaddingsProp")
    val signaturePaddings: Array<String> get() = signaturePaddingsField.copyOf()

    /** Схемы паддинга подписи (Java-форма). */
    fun getSignaturePaddings(): Array<String> = signaturePaddings

    /** Требуется ли случайный IV при каждом шифровании (на Desktop всегда соблюдается — GCM). */
    @get:JvmName("randomizedEncRequiredProp")
    val isRandomizedEncryptionRequired: Boolean get() = randomizedEncryptionRequiredField

    /** Требуется ли случайный IV (Java-форма). */
    fun isRandomizedEncryptionRequired(): Boolean = isRandomizedEncryptionRequired

    /** Требуется ли аутентификация пользователя для использования ключа. */
    @get:JvmName("userAuthRequiredProp")
    val isUserAuthenticationRequired: Boolean get() = userAuthenticationRequiredField

    /** Требуется ли аутентификация пользователя (Java-форма). */
    fun isUserAuthenticationRequired(): Boolean = isUserAuthenticationRequired

    /**
     * Время жизни подтверждения аутентификации в секундах; -1 — требуется на каждое использование.
     * На Desktop аутентификация пользователя не выполняется (см. отчёт модуля).
     */
    @get:JvmName("userAuthValiditySecondsProp")
    val userAuthenticationValidityDurationSeconds: Int get() = userAuthValiditySecondsField

    /** Время жизни подтверждения аутентификации (Java-форма). */
    fun getUserAuthenticationValidityDurationSeconds(): Int = userAuthenticationValidityDurationSeconds

    companion object {
        init {
            // Провайдер «AndroidKeyStore» должен быть доступен, как только общий код
            // начинает собирать спеки для генерации ключей.
            AndroidKeyStore.install()
        }
    }

    /**
     * Построитель KeyGenParameterSpec с той же семантикой сеттеров, что и на Android.
     */
    class Builder(private val keystoreAlias: String, private val purposes: Int) {
        private var keySize: Int = -1
        private var blockModes: Array<String> = emptyArray()
        private var encryptionPaddings: Array<String> = emptyArray()
        private var digests: Array<String> = emptyArray()
        private var signaturePaddings: Array<String> = emptyArray()
        private var randomizedEncryptionRequired: Boolean = true
        private var userAuthenticationRequired: Boolean = false
        private var userAuthenticationValidityDurationSeconds: Int = -1

        init {
            require(keystoreAlias.isNotEmpty()) { "keystoreAlias must not be empty" }
            require(purposes != 0) { "purposes must not be 0" }
        }

        /** Размер ключа в битах. */
        fun setKeySize(keySize: Int): Builder {
            require(keySize >= 0) { "keySize must not be negative" }
            this.keySize = keySize
            return this
        }

        /** Режимы блочного шифрования (например, BLOCK_MODE_GCM). Повторный вызов заменяет список. */
        fun setBlockModes(vararg blockModes: String): Builder {
            this.blockModes = copyToArray(blockModes)
            return this
        }

        /** Схемы паддинга шифрования (например, ENCRYPTION_PADDING_NONE). Повторный вызов заменяет список. */
        fun setEncryptionPaddings(vararg paddings: String): Builder {
            this.encryptionPaddings = copyToArray(paddings)
            return this
        }

        /** Дайджесты для подписи/MAC (например, DIGEST_SHA256). Повторный вызов заменяет список. */
        fun setDigests(vararg digests: String): Builder {
            this.digests = copyToArray(digests)
            return this
        }

        /** Схемы паддинга подписи. Повторный вызов заменяет список. */
        fun setSignaturePaddings(vararg paddings: String): Builder {
            this.signaturePaddings = copyToArray(paddings)
            return this
        }

        /** Требовать новый случайный IV для каждого шифрования (по умолчанию true). */
        fun setRandomizedEncryptionRequired(required: Boolean): Builder {
            this.randomizedEncryptionRequired = required
            return this
        }

        /** Требовать аутентификацию пользователя для использования ключа. */
        fun setUserAuthenticationRequired(required: Boolean): Builder {
            this.userAuthenticationRequired = required
            return this
        }

        /** Время жизни подтверждения аутентификации в секундах (или -1 — на каждое использование). */
        fun setUserAuthenticationValidityDurationSeconds(seconds: Int): Builder {
            require(seconds >= -1) { "seconds must not be less than -1" }
            this.userAuthenticationValidityDurationSeconds = seconds
            return this
        }

        /** Копирует vararg-массив в обычный Array<String> (без out-вариации). */
        private fun copyToArray(values: Array<out String>): Array<String> = Array(values.size) { values[it] }

        /** Собирает спецификацию. */
        fun build(): KeyGenParameterSpec = KeyGenParameterSpec(
            keystoreAlias = keystoreAlias,
            purposes = purposes,
            keySize = keySize,
            blockModes = blockModes,
            encryptionPaddings = encryptionPaddings,
            digests = digests,
            signaturePaddings = signaturePaddings,
            randomizedEncryptionRequired = randomizedEncryptionRequired,
            userAuthenticationRequired = userAuthenticationRequired,
            userAuthenticationValidityDurationSeconds = userAuthenticationValidityDurationSeconds
        )
    }
}
