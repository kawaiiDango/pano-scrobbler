package com.arn.scrobble.pref

/** Seals nothing, like Linux: secrets are stored as they are. */
internal object NoCipher : SecretCipher {
    override fun prepare() {}

    override fun encrypt(plain: ByteArray, mayCreateKey: Boolean): ByteArray? = null

    override fun decrypt(sealed: ByteArray): ByteArray? = null
}
