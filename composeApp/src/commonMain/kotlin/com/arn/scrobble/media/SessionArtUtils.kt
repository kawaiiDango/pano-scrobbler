package com.arn.scrobble.media

import java.util.zip.CRC32

expect sealed interface SessionArtImage

expect fun SessionArtImage.contentHash(): Long
expect fun SessionArtImage.metaHash(): Int

/** Center-crops to a square and scales it to at most [maxSide] px. Never upscales. */
expect suspend fun SessionArtImage.encode(
    maxSide: Int = 512,
    quality: Int = 80, // good enough webp equivalent for 90% jpeg
): ByteArray?

sealed interface ImageBytesOrUri {
    class ImageBytes(val bytes: ByteArray) : ImageBytesOrUri
    class ImageUri(val uri: String) : ImageBytesOrUri

    fun contentHash(): Long = when (this) {
        is ImageUri ->
            uri.hashCode().toLong()

        is ImageBytes -> {
            val crc = CRC32()
            crc.update(bytes)
            crc.value
        }
    }


    fun metaHash(): Int = when (this) {
        is ImageUri ->
            uri.hashCode()

        is ImageBytes ->
            bytes.size
    }
}
