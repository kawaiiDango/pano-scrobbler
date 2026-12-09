package com.arn.scrobble.media

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import kotlin.math.min

object SessionArtEncoder {
    private const val MAX_SIDE = 512
    private const val JPEG_QUALITY = 90

    /** Center-crops to a square and scales it to at most [MAX_SIDE] px. Never upscales. */
    fun toUploadJpeg(bitmap: Bitmap): ByteArray {
        // bitmaps from media sessions can be hardware-backed, which cannot be compressed
        val src = if (bitmap.config == Bitmap.Config.HARDWARE)
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        else
            bitmap

        val side = min(src.width, src.height)
        val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val target = min(side, MAX_SIDE)
        val scaled = if (target == side) square else Bitmap.createScaledBitmap(square, target, target, true)

        return ByteArrayOutputStream().use {
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
            it.toByteArray()
        }
    }
}
