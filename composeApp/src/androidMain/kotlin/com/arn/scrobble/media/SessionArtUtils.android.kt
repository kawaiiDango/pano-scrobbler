package com.arn.scrobble.media

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Objects
import java.util.zip.CRC32
import kotlin.math.min

actual sealed interface SessionArtImage {
    class AndroidBitmap(val bitmap: Bitmap) : SessionArtImage
}

private const val HASH_SIDE = 32

// Hashes a downscaled copy instead of every pixel. Also converts hardware bitmaps to software.
actual fun SessionArtImage.contentHash(): Long {
    val bitmap = (this as SessionArtImage.AndroidBitmap).bitmap

    if (bitmap.width == 0 || bitmap.height == 0) return 0

    // createScaledBitmap returns the same instance for same dimensions
    val dim =
        if (bitmap.width == HASH_SIDE && bitmap.height == HASH_SIDE) HASH_SIDE + 1 else HASH_SIDE

    val small = bitmap.scale(dim, dim, false)
    val buffer = ByteBuffer.allocateDirect(small.byteCount)
    small.copyPixelsToBuffer(buffer)
    if (small !== bitmap)
        small.recycle()

    buffer.rewind()

    val crc = CRC32() // Uses fast JNI code
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        crc.update(buffer)
    } else {
        crc.update(buffer.array())
    }
    return crc.value
}

actual fun SessionArtImage.metaHash(): Int {
    val bitmap = (this as SessionArtImage.AndroidBitmap).bitmap
    return Objects.hash(bitmap.byteCount, bitmap.width, bitmap.height)
}

actual suspend fun SessionArtImage.encode(
    maxSide: Int,
    quality: Int
): ByteArray? {
    val src = (this as SessionArtImage.AndroidBitmap).bitmap
    if (src.width == 0 || src.height == 0)
        return null

    val side = min(src.width, src.height)
    val target = min(side, maxSide)
    // bitmaps from media sessions can be hardware-backed, which cannot be compressed
    val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            src.config == Bitmap.Config.HARDWARE
    val needsCrop = src.width != src.height

    // crop and scale in a single pass, also converts hardware bitmaps to software
    val out = if (!isHardware && !needsCrop && target == side) {
        src
    } else {
        val matrix = if (target == side) null else Matrix().apply {
            setScale(target.toFloat() / side, target.toFloat() / side)
        }
        Bitmap.createBitmap(
            src,
            (src.width - side) / 2,
            (src.height - side) / 2,
            side,
            side,
            matrix,
            true
        )
    }

    try {
        return ByteArrayOutputStream(target * target / 4).use {
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                Bitmap.CompressFormat.WEBP_LOSSY
            else
                Bitmap.CompressFormat.WEBP
            if (!out.compress(format, quality, it))
                return null
            it.toByteArray()
        }
    } finally {
        if (out !== src) out.recycle()
    }
}
