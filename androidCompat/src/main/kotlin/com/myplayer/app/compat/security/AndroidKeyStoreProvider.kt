package com.myplayer.app.compat.security

import java.security.Provider

/**
 * JCA-провайдер «AndroidKeyStore» для Desktop: замена аппаратного хранилища ключей Android.
 *
 * Предоставляет:
 * - `KeyStore.AndroidKeyStore` — персистентное хранилище ([AndroidKeyStoreSpi]);
 * - `KeyGenerator.AES` — генерация ключей с сохранением в хранилище
 *   ([AndroidKeyStoreKeyGeneratorSpi]).
 *
 * Симметричные шифры (`Cipher AES/GCM/NoPadding`) остаются у JDK (SunJCE): провайдер отдаёт
 * совместимые с SunJCE ключи ([javax.crypto.spec.SecretKeySpec]), поэтому общему коду
 * достаточно вызвать `Security.addProvider(...)` один раз — обычно это делает
 * [AndroidKeyStore.install] при первом обращении к `android.security.keystore.*` или из
 * `AndroidCompatEnv.init`.
 */
class AndroidKeyStoreProvider : Provider(NAME, VERSION_STRING, INFO) {

    init {
        putService(
            Provider.Service(
                this,
                "KeyStore",
                "AndroidKeyStore",
                AndroidKeyStoreSpi::class.java.name,
                null,
                null
            )
        )
        putService(
            Provider.Service(
                this,
                "KeyGenerator",
                "AES",
                AndroidKeyStoreKeyGeneratorSpi::class.java.name,
                null,
                null
            )
        )
    }

    companion object {
        const val NAME = "AndroidKeyStore"
        const val VERSION_STRING = "1.0"
        const val INFO = "Baka Backer Desktop AndroidKeyStore compatibility provider"
    }
}
