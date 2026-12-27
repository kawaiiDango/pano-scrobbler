package com.arn.scrobble.restorecredentials

/** no Google Play services in this variant */
class RestoreCredentialsBackend(
    context: Any?,
    override val restoreCredsTransform: suspend () -> ByteArray?,
) : BaseRestoreCredentialsBackend {
    override val isSupported = false

    override suspend fun store() = false

    override suspend fun load(): ByteArray? = null
}
