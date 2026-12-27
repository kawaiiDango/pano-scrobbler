package com.arn.scrobble.restorecredentials

interface BaseRestoreCredentialsBackend {
    /** False where this can't work: the FOSS variant, sdkint < 28. */
    val isSupported: Boolean
    val restoreCredsTransform: suspend () -> ByteArray?

    /**
     * @return true if the payload is now stored on this device and will move to the next one.
     * A payload that is already stored is not stored again.
     */
    suspend fun store(): Boolean

    /** @return the payload that came from the previous device, or null if there is none. */
    suspend fun load(): ByteArray?
}
