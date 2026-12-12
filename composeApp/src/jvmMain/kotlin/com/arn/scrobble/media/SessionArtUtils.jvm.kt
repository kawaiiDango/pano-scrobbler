package com.arn.scrobble.media

import co.touchlab.kermit.Logger
import com.arn.scrobble.api.Requesters
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.URLParserException
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import java.net.URI
import kotlin.io.encoding.Base64
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds

actual typealias SessionArtImage = ImageBytesOrUri

actual fun SessionArtImage.contentHash() = this.contentHash()

actual fun SessionArtImage.metaHash() = this.metaHash()
private const val MAX_FILE_SIZE = 5 * 1024 * 1024

actual suspend fun SessionArtImage.encode(
    maxSide: Int,
    quality: Int
): ByteArray? {
    val src = when (this) {
        is ImageBytesOrUri.ImageUri -> loadFromUri(uri)
        is ImageBytesOrUri.ImageBytes -> bytes
    }

    if (src == null || src.isEmpty()) return null

    return try {
        cropAndEncode(src, maxSide, quality)
    } catch (e: IllegalStateException) {
        Logger.d { "Failed to decode image: ${e.message}" }
        null
    }
}

private suspend fun loadFromUri(uri: String): ByteArray? = when {
    uri.startsWith("file:", true) -> readFile(uri)
    uri.startsWith("data:image/") -> decodeBase64(uri) // mpris can have base64
    else -> fetchHttp(uri)
}

private fun readFile(uri: String): ByteArray? {
    // for browsers etc. the file may disappear when playing stops
    val file = File(URI(uri.replace(" ", "%20")))
    if (!file.canRead() || !file.isFile || file.length() !in 1..MAX_FILE_SIZE) {
        Logger.w { "Cannot read file: $uri" }
        return null
    }
    return file.readBytes()
}

private fun decodeBase64(uri: String): ByteArray? {
    val base64Data = uri.substringAfter("base64,", "")
    if (base64Data.isEmpty()) return null

    return try {
        Base64.decode(base64Data)
    } catch (e: IllegalArgumentException) {
        Logger.w { "Failed to decode base64 image data: ${e.message}" }
        null
    }
}

private suspend fun fetchHttp(url: String): ByteArray? {
    val httpUrl = try {
        Url(url)
    } catch (_: URLParserException) {
        return null
    }

    if (httpUrl.protocol != URLProtocol.HTTP) return null

    return try {
        Requesters.genericKtorClient.get(httpUrl) {
            timeout {
                // these are usually localhost or lan URLs, should be fast
                requestTimeoutMillis = 3.seconds.inWholeMilliseconds
            }
        }
            .takeIf {
                it.status.isSuccess() &&
                        it.contentType()?.match(ContentType.Image.Any) == true
            }
            ?.bodyAsBytes()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.w { "Failed to fetch image ${e.message}" }
        null
    }
}

// Skia sniffs the format from the bytes, so the extension doesn't matter
private fun cropAndEncode(src: ByteArray, maxSide: Int, quality: Int): ByteArray =
    Image.makeFromEncoded(src).use { src ->
        val side = min(src.width, src.height)
        val target = min(side, maxSide)

        val srcRect = Rect.makeXYWH(
            ((src.width - side) / 2).toFloat(),
            ((src.height - side) / 2).toFloat(),
            side.toFloat(),
            side.toFloat()
        )
        val dstRect = Rect.makeWH(target.toFloat(), target.toFloat())

        Surface.makeRasterN32Premul(target, target).use { surface ->
            surface.canvas.drawImageRect(
                src,
                srcRect,
                dstRect,
                FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                null,
                true
            )

            surface.makeImageSnapshot().use { snapshot ->
                val data = snapshot.encodeToData(EncodedImageFormat.WEBP, quality)
                    ?: error("encoding failed")
                data.use { it.bytes }
            }
        }
    }
