package com.arn.scrobble.widget

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import co.touchlab.kermit.Logger
import com.arn.scrobble.R
import com.arn.scrobble.imageloader.PanoImageLoader
import com.arn.scrobble.utils.AndroidStuff
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File

class AppWidgetImageProvider : ContentProvider() {

    private fun imagePlaceholder(ctx: Context): ParcelFileDescriptor? {
        // load the placeholder vector, render it to a bitmap, write to a temp file and return its descriptor
        val cachedFile = ctx.cacheDir.resolve("widget/placeholder.png")

        if (!cachedFile.exists()) {
            cachedFile.parentFile?.mkdirs()
            val placeholderDrawable = ctx.getDrawable(R.drawable.vd_album) ?: return null
            val bitmap = placeholderDrawable.toBitmap()
            // write atomically
            val tmpFile = File.createTempFile("placeholder", ".tmp", cachedFile.parentFile)
            tmpFile.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!tmpFile.renameTo(cachedFile)) {
                tmpFile.delete()
            }
        }

        return ParcelFileDescriptor.open(cachedFile, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun cacheFileOrNull(ctx: Context, name: String): File? {
        if (name == "." || name == ".." || name.any { it == '/' || it == '\\' || it == '\u0000' })
            return null

        val cacheDir = File(ctx.cacheDir, PanoImageLoader.CACHE_DIR_NAME).canonicalFile
        val file = File(cacheDir, name).canonicalFile

        return file.takeIf { it.parentFile == cacheDir && it.isFile }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null

        if (mode != "r") return null

        // don't crash the whole process
        return try {
            openImage(ctx, uri)
        } catch (e: Exception) {
            Logger.d(e) { "openFile failed" }
            null
        }
    }

    private fun openImage(ctx: Context, uri: Uri): ParcelFileDescriptor? {
        // content://<authority>/image/<widgetId>/<index>
        val segments = uri.pathSegments
        if (segments.size != 3 || segments[0] != "image")
            return null

        val widgetId = segments[1].toIntOrNull() ?: return null
        val idx = segments[2].toIntOrNull() ?: return null

        // widget ids are pruned in places, AppWidgetManager.getAppWidgetIds is slow
        val widgetPrefs = runBlocking { AndroidStuff.widgetPrefs.data.first() }
        val dataKey = widgetPrefs.widgets[widgetId]?.dataKey ?: return null
        val item = widgetPrefs.chartsData[dataKey]?.data?.getOrNull(idx) ?: return null

        val cachedImage = item.cachedImage

        if (!cachedImage.isNullOrEmpty()) {
            if (cachedImage.startsWith("content://")) {
                // a user picked image, its permission was persisted by the app
                return try {
                    ctx.contentResolver.openFileDescriptor(cachedImage.toUri(), "r")
                } catch (e: Exception) {
                    Logger.d(e) { "content URI failed" }
                    imagePlaceholder(ctx)
                }
            }

            val cachedFile = cacheFileOrNull(ctx, cachedImage)
            if (cachedFile != null) {
                return ParcelFileDescriptor.open(cachedFile, ParcelFileDescriptor.MODE_READ_ONLY)
            }
        }

        // Not cached — queue it and return placeholder
        ChartsWidgetUpdaterWorker.scheduleImageFetch(ctx, widgetId, dataKey, item)
        return imagePlaceholder(ctx)
    }

    // Unused but required overrides
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/*"
    override fun query(u: Uri, p: Array<String>?, s: String?, sA: Array<String>?, so: String?) =
        null

    override fun insert(u: Uri, v: ContentValues?) = null
    override fun delete(u: Uri, s: String?, sA: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, sA: Array<String>?) = 0
}