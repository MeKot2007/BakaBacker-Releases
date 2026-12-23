package com.myplayer.app.compat.security

import android.security.keystore.KeyGenParameterSpec
import java.security.InvalidAlgorithmParameterException
import java.security.InvalidParameterException
import java.security.SecureRandom
import java.security.spec.AlgorithmParameterSpec
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * SPI генерации ключей для провайдера «AndroidKeyStore» (зарегистрирован как KeyGenerator.AES).
 *
 * Поведение как на Android: ключ генерируется из [SecureRandom], немедленно сохраняется в
 * хранилище под псевдонимом из [KeyGenParameterSpec] (перезапись существующего) и возвращается
 * вызывающему коду. Init без [KeyGenParameterSpec] запрещён, как на Android.
 *
 * Осознанное отличие от Android: возвращается обычный [SecretKeySpec] с доступным `encoded`
 * (на Android ключи keystore — неизвлекаемые, `encoded == null`). Это позволяет общему коду
 * шифровать стандартным `Cipher.getInstance("AES/GCM/NoPadding")` без изменений.
 */
class AndroidKeyStoreKeyGeneratorSpi : KeyGeneratorSpi() {

    private var spec: KeyGenParameterSpec? = null

    override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
        spec = params as? KeyGenParameterSpec
            ?: throw InvalidAlgorithmParameterException(
                "AndroidKeyStore KeyGenerator supports only KeyGenParameterSpec, got ${params?.javaClass?.name}"
            )
    }

    override fun engineInit(keysize: Int, random: SecureRandom?) {
        throw InvalidParameterException("AndroidKeyStore KeyGenerator requires KeyGenParameterSpec")
    }

    override fun engineInit(random: SecureRandom?) {
        throw InvalidParameterException("AndroidKeyStore KeyGenerator requires KeyGenParameterSpec")
    }

    override fun engineGenerateKey(): SecretKey {
        val s = spec ?: throw IllegalStateException("KeyGenerator not initialized with KeyGenParameterSpec")
        val keySizeBits = if (s.keySize > 0) s.keySize else DEFAULT_KEY_SIZE_BITS
        requireBitsValid(keySizeBits)
        val keyBytes = ByteArray(keySizeBits / 8).also { SecureRandom().nextBytes(it) }
        val alias = s.keystoreAlias
        AndroidKeyStoreStorage.put(
            AndroidKeyStoreStorage.StoredKey(
                alias = alias,
                algorithm = KEY_ALGORITHM,
                keyBytes = keyBytes,
                createdAt = System.currentTimeMillis(),
                keySizeBits = keySizeBits,
                purposes = s.purposes,
                blockModes = s.blockModes.toList(),
                encryptionPaddings = s.encryptionPaddings.toList(),
                digests = s.digests.toList(),
                userAuthenticationRequired = s.isUserAuthenticationRequired,
            )
        )
        return SecretKeySpec(keyBytes, KEY_ALGORITHM)
    }

    private fun requireBitsValid(keySizeBits: Int) {
        if (keySizeBits < MIN_KEY_SIZE_BITS || keySizeBits % 8 != 0) {
            throw InvalidParameterException(
                "Некорректный размер ключа: $keySizeBits бит (нужно >= $MIN_KEY_SIZE_BITS и кратно 8)"
            )
        }
    }

    private companion object {
        const val KEY_ALGORITHM = "AES"
        const val DEFAULT_KEY_SIZE_BITS = 256
        const val MIN_KEY_SIZE_BITS = 64
    }
}
