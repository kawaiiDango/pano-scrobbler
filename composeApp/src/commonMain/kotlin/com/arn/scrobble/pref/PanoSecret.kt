package com.arn.scrobble.pref

import androidx.collection.LruCache
import co.touchlab.kermit.Logger
import com.arn.scrobble.BuildKonfig
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.io.encoding.Base64

@Serializable(with = SecretSerializer::class)
@JvmInline
value class PanoSecret internal constructor(private val stored: String) {
    constructor() : this("")

    /** The plain text, or an empty string if this secret can't be opened right now. */
    val value: String get() = open()

    /** Stored, but not readable on this device. Treated as "signed out". */
    val isUnavailable: Boolean get() = stored.isNotEmpty() && value.isEmpty()

    private fun open(): String {
        // Empty, or not sealed: written before secrets were sealed, or stored as it is by seal()
        if (!stored.startsWith(PREFIX)) return stored

        opened[this]?.let { return it }

        // Sealed on another device, which is all that a platform without a cipher can see
        val cipher = cipher ?: return ""

        val plain = try {
            cipher.decrypt(base64.decode(stored.substring(PREFIX.length)))?.decodeToString()
        } catch (_: IllegalArgumentException) {
            null // not base64, so nothing can open it
        } catch (e: Exception) {
            // Failed this time only. Not remembered: the next call tries again.
            Logger.w(e) { "The OS key store failed, a secret reads as empty for now" }
            return ""
        }

        if (plain == null)
            Logger.w { "A stored secret can't be opened on this device" }

        opened.put(this, plain.orEmpty())
        if (plain != null) sealedFor.put(plain, stored)

        return plain.orEmpty()
    }

    /**
     * What to write for [stored]. A sealed or an empty secret is written as it is, without
     * touching the cipher, so an unrelated write costs nothing. Only a secret that was never
     * sealed is sealed here, which also creates the key if there is none yet. That covers
     * plaintext from older versions, and what [PanoSecret.from] couldn't seal.
     */
    fun forWrite(): String =
        if (stored.isEmpty() || stored.startsWith(PREFIX))
            stored
        else
            seal(stored, mayCreateKey = true)

    override fun toString() = "Secret(***)"

    companion object {
        /**
         * Seals [plain] if that can be done now. It never creates the key, that is left to the
         * write that stores the secret, see [forWrite]. Two secrets made from the same text are equal.
         */
        fun from(plain: String) = PanoSecret(seal(plain, mayCreateKey = false))

        const val PREFIX = "s1:"

        private const val CACHE_SIZE = 40

        private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

        // Sealed secret -> plain text. An empty text marks a secret that can never be opened here.
        private val opened = LruCache<PanoSecret, String>(CACHE_SIZE)

        // Plain text -> the string stored for it. A text always gets the same string, so equal
        // secrets stay equal, despite the random nonce of every sealing.
        private val sealedFor = LruCache<String, String>(CACHE_SIZE)

        @Volatile
        private var testCipher: SecretCipher? = null

        private val platformCipher by lazy { createPlatformSecretCipher() }

        private val cipher get() = testCipher ?: platformCipher

        internal fun installForTests(cipher: SecretCipher?) {
            testCipher = cipher
            opened.evictAll()
            sealedFor.evictAll()
        }

        /**
         * Loads the key. It blocks, so it belongs where the prefs are read, which is already on an IO
         * thread, and not in [PanoSecret.value], which can be called from anywhere.
         */
        fun prepare() {
            cipher?.prepare()
        }

        /**
         * @return the string to store for [plain]: sealed, or [plain] itself if it can't be sealed
         * now.
         */
        private fun seal(plain: String, mayCreateKey: Boolean): String {
            if (plain.isEmpty()) return plain

            sealedFor[plain]?.let { return it }

            // See SecretCipher.encrypt: null means "store it as it is"
            val sealed = cipher?.encrypt(plain.encodeToByteArray(), mayCreateKey)
                ?: return plain

            val stored = PREFIX + base64.encode(sealed)

            sealedFor.put(plain, stored)
            opened.put(PanoSecret(stored), plain)

            return stored
        }

    }
}

/** Seals and opens single values. One implementation per platform. */
interface SecretCipher {
    /**
     * Loads what is needed to seal and open: the key. Called once per process by
     * [PanoSecret.prepare], from the thread that reads the prefs, and it blocks.
     * Never creates a key, and does nothing if it was called before.
     */
    fun prepare()

    /**
     * Returns the sealed bytes, or null if the value can't be sealed right now: there is no key
     * and [mayCreateKey] is false, or the OS key store is failing. [PanoSecret] then stores the
     * value as it is, and a later write seals it. A failure of the OS is never thrown, only a
     * bug is.
     *
     * @param mayCreateKey true only while a write is running. Every DataStore write holds an
     * exclusive cross-process lock, so two processes can't create a key at once.
     */
    fun encrypt(plain: ByteArray, mayCreateKey: Boolean): ByteArray?

    /**
     * Returns null if these bytes can never be opened here: sealed with another key, corrupted,
     * or there is no key. Throws if it failed this time only, and the caller must not remember
     * that.
     */
    fun decrypt(sealed: ByteArray): ByteArray?

    val namespace: String
        get() = "${BuildKonfig.APP_ID}/s1"

}

/**
 * The cipher of this platform, or null where secrets are not encrypted
 */
expect fun createPlatformSecretCipher(): SecretCipher?

object SecretSerializer : KSerializer<PanoSecret> {
    override val descriptor =
        PrimitiveSerialDescriptor(PanoSecret::class.qualifiedName!!, PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: PanoSecret) =
        encoder.encodeString(value.forWrite())

    /** Decoding doesn't touch crypto */
    override fun deserialize(decoder: Decoder) = PanoSecret(decoder.decodeString())
}
