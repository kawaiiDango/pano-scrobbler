package com.arn.scrobble.pref

import co.touchlab.kermit.Logger
import com.arn.scrobble.PanoNativeComponents
import com.arn.scrobble.utils.DesktopStuff

actual fun createPlatformSecretCipher(): SecretCipher? =
    if (DesktopStuff.IS_WINDOWS) DpapiSecretCipher else null

private object DpapiSecretCipher : SecretCipher {
    // not a secret, only keeps these blobs from being opened by unrelated DPAPI callers
    private val ENTROPY = namespace.encodeToByteArray()

    override fun prepare() {}

    override fun encrypt(plain: ByteArray, mayCreateKey: Boolean): ByteArray? =
        try {
            PanoNativeComponents.protectDataWindows(plain, ENTROPY)
        } catch (e: RuntimeException) {
            Logger.w(e) { "DPAPI failed, secrets stay unsealed for now" }
            null
        }

    // DPAPI answers null when this value can never be opened by this Windows user.
    // Any other failure throws, which is temporary.
    override fun decrypt(sealed: ByteArray): ByteArray? =
        PanoNativeComponents.unprotectDataWindows(sealed, ENTROPY)
}
