package com.arn.scrobble.pref

import co.touchlab.kermit.Logger
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A key from Linux keyring or from the Flatpak secret portal can plug into
 * [AesGcmSecretCipher] as a [KeySource], like the Keystore does on Android.
 */
internal interface KeySource {
    /**
     * @return the key, or null if there is none: it was never created, or it is lost for good.
     * @throws Exception if the key store can't tell right now.
     */
    fun load(namespace: String): ByteArray?

    /**
     * Returns the key, and creates it first if [load] would return null. A key that is lost for
     * good is replaced.
     */
    fun loadOrCreate(namespace: String): ByteArray
}

/**
 * [prepare] and [decrypt] only load. The key is
 * created only by [encrypt] with `mayCreateKey`, which is while a write runs. Every DataStore
 * write holds its exclusive cross-process file lock, so two processes can't both create a key.
 * Reads take no such lock, which is why they must never create one.
 *
 * Failures of the key store:
 * - there is no key, or it is lost for good: sealed values stay unreadable
 *   ([PanoSecret.isUnavailable]) until a write creates a new key.
 * - anything else is temporary: [encrypt] returns null, so [PanoSecret] stores the value as it
 *   is, [decrypt] throws, and nothing is deleted. The key store is asked again after [RETRY_MS].
 */
internal class AesGcmSecretCipher(
    private val keySource: KeySource,
    private val now: () -> Long = System::currentTimeMillis,
) : SecretCipher {

    private val lock = Any()

    @Volatile
    private var key: SecretKeySpec? = null

    // [KeySource.load] has answered, with a key or with "there is none". Guarded by lock.
    private var loaded = false

    // Guarded by lock
    private var retryAt = 0L

    private val random = SecureRandom()

    override fun prepare() = synchronized(lock) { load() }

    override fun encrypt(plain: ByteArray, mayCreateKey: Boolean): ByteArray? {
        val aesKey = key ?: synchronized(lock) {
            load()
            key ?: if (loaded && mayCreateKey) create() else null
        } ?: return null

        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(namespace.toByteArray())

        return nonce + cipher.doFinal(plain)
    }

    override fun decrypt(sealed: ByteArray): ByteArray? {
        val aesKey = key ?: synchronized(lock) {
            load()
            check(loaded) { "The OS key store isn't answering" }
            key
        } ?: return null // there is no key, so nothing that was sealed can be opened

        if (sealed.size <= NONCE_BYTES + TAG_BITS / 8) return null

        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                aesKey,
                GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES)
            )
            cipher.updateAAD(namespace.toByteArray())

            cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
        } catch (_: GeneralSecurityException) {
            // The tag fails if the key or the bytes are wrong
            null
        }
    }

    // Only call with the lock held
    private fun load() {
        if (loaded || now() < retryAt) return

        try {
            keySource.load(namespace)?.let { key = SecretKeySpec(it, "AES") }
            loaded = true
        } catch (e: Exception) {
            failed(e)
        }
    }

    // Only call with the lock held, after load() has answered
    private fun create(): SecretKeySpec? {
        if (now() < retryAt) return null

        return try {
            SecretKeySpec(keySource.loadOrCreate(namespace), "AES").also { key = it }
        } catch (e: Exception) {
            failed(e)
            null
        }
    }

    private fun failed(e: Exception) {
        Logger.w(e) { "The OS key store failed, secrets stay unsealed for a while" }
        retryAt = now() + RETRY_MS
    }

    internal companion object {
        const val RETRY_MS = 60_000L
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
    }
}
