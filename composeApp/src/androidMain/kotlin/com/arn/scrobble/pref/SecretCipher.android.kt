package com.arn.scrobble.pref

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

actual fun createPlatformSecretCipher(): SecretCipher? = AesGcmSecretCipher(KeystoreKeySource)

private object KeystoreKeySource : KeySource {
    private const val PROVIDER = "AndroidKeyStore"
    private fun keyStore() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    override fun load(namespace: String): ByteArray? {
        val key = try {
            keyStore().getKey(namespace, null) as? SecretKey
        } catch (_: UnrecoverableKeyException) {
            null // the key can't be used anymore
        } ?: return null

        return try {
            derive(key, namespace)
        } catch (_: KeyPermanentlyInvalidatedException) {
            null
        }
        // Anything else, such as the Keystore service failing, is thrown as is: temporary
    }

    override fun loadOrCreate(namespace: String): ByteArray {
        load(namespace)?.let { return it }

        // Whatever is under the alias is lost for good. Replace it.
        val keyStore = keyStore()
        if (keyStore.containsAlias(namespace))
            keyStore.deleteEntry(namespace)

        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER).apply {
            init(KeyGenParameterSpec.Builder(namespace, KeyProperties.PURPOSE_SIGN).build())
        }.generateKey()

        return derive(keyStore().getKey(namespace, null) as SecretKey, namespace)
    }

    /**
     * Key is the HMAC-SHA256 of a fixed label, computed by the Keystore
     */
    private fun derive(key: SecretKey, prefix: String): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(key)
            doFinal("$prefix/the-key".toByteArray())
        }
}
