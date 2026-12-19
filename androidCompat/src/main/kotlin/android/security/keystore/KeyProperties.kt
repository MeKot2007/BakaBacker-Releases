package android.security.keystore

import com.myplayer.app.compat.security.AndroidKeyStore

/**
 * Desktop-реализация android.security.keystore.KeyProperties: константы характеристик ключей
 * AndroidKeyStore. Значения совпадают с настоящим Android (строки и битовые маски).
 *
 * При первом обращении к объекту автоматически устанавливается JCA-провайдер «AndroidKeyStore»,
 * чтобы `KeyStore.getInstance("AndroidKeyStore")` и `KeyGenerator.getInstance("AES", "AndroidKeyStore")`
 * работали сразу после первого использования констант (как на Android).
 */
object KeyProperties {
    /** Алгоритмы ключей. */
    const val KEY_ALGORITHM_AES = "AES"
    const val KEY_ALGORITHM_EC = "EC"
    const val KEY_ALGORITHM_RSA = "RSA"
    const val KEY_ALGORITHM_HMAC_SHA1 = "HmacSHA1"
    const val KEY_ALGORITHM_HMAC_SHA224 = "HmacSHA224"
    const val KEY_ALGORITHM_HMAC_SHA256 = "HmacSHA256"
    const val KEY_ALGORITHM_HMAC_SHA384 = "HmacSHA384"
    const val KEY_ALGORITHM_HMAC_SHA512 = "HmacSHA512"

    /** Назначения ключа (битовые маски). */
    const val PURPOSE_ENCRYPT = 1
    const val PURPOSE_DECRYPT = 2
    const val PURPOSE_SIGN = 4
    const val PURPOSE_VERIFY = 8
    const val PURPOSE_WRAP_KEY = 32
    const val PURPOSE_AGREE_KEY = 128

    /** Режимы блочного шифрования. */
    const val BLOCK_MODE_ECB = "ECB"
    const val BLOCK_MODE_CBC = "CBC"
    const val BLOCK_MODE_CTR = "CTR"
    const val BLOCK_MODE_GCM = "GCM"

    /** Схемы паддинга для шифрования. */
    const val ENCRYPTION_PADDING_NONE = "NoPadding"
    const val ENCRYPTION_PADDING_RSA_PKCS1 = "PKCS1Padding"
    const val ENCRYPTION_PADDING_RSA_OAEP = "OAEPPadding"

    /** Схемы паддинга для подписи. */
    const val SIGNATURE_PADDING_RSA_PKCS1 = "PKCS1"
    const val SIGNATURE_PADDING_RSA_PSS = "PSS"

    /** Дайджесты. */
    const val DIGEST_NONE = "NONE"
    const val DIGEST_MD5 = "MD5"
    const val DIGEST_SHA1 = "SHA-1"
    const val DIGEST_SHA224 = "SHA-224"
    const val DIGEST_SHA256 = "SHA-256"
    const val DIGEST_SHA384 = "SHA-384"
    const val DIGEST_SHA512 = "SHA-512"

    /** Требования к аутентификации пользователя. */
    const val AUTH_BIOMETRIC_STRONG = 1
    const val AUTH_DEVICE_CREDENTIAL = 2
    const val KEY_AUTH_DURATION_MAX: Int = -1

    /** Источник ключа (см. KeyInfo). */
    const val ORIGIN_UNKNOWN = 0
    const val ORIGIN_GENERATED = 1
    const val ORIGIN_IMPORTED = 2
    const val ORIGIN_IMPORTED_ENCRYPTED = 3

    /** Срок действия ключа по отношению к событиям биометрии. */
    const val SECURITY_LEVEL_STRONGBOX = 2
    const val SECURITY_LEVEL_TRUSTED_ENVIRONMENT = 1
    const val SECURITY_LEVEL_SOFTWARE = 0

    init {
        // Гарантируем, что к моменту сборки KeyGenParameterSpec / обращения к хранилищу
        // провайдер «AndroidKeyStore» уже зарегистрирован в java.security.Security.
        AndroidKeyStore.install()
    }
}
