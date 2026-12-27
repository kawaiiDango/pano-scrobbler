package com.arn.scrobble.utils

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.app.PendingIntent
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.datastore.core.DataStoreFactory
import co.touchlab.kermit.Logger
import com.arn.scrobble.BuildKonfig
import com.arn.scrobble.automation.Automation
import com.arn.scrobble.pref.WidgetPrefs
import com.arn.scrobble.pref.WidgetPrefsSerializer
import java.io.File

object AndroidStuff {
    private val STARTUPMGR_INTENTS = listOf(
        // https://stackoverflow.com/questions/48166206/how-to-start-power-manager-of-all-android-manufactures-to-enable-background-and/48166241#48166241
        //pkg, class
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.PurviewTabActivity",
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.asus.mobilemanager" to "com.asus.mobilemanager.entry.FunctionActivity",
        "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
        "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity",
        "com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity",
        "com.transsion.phonemanager" to "com.itel.autobootmanager.activity.AutoBootMgrActivity",
        "com.evenwell.powersaving.g3" to "com.evenwell.powersaving.g3.exception.PowerSaverExceptionActivity",
    )

    lateinit var applicationContext: Context
        private set

    fun ensureApplicationContext(context: Context) {
        // context.applicationContext is null during Application.attachBaseContext()
        val appContext = context.applicationContext ?: context
        // Prefer the real Application object once we have it
        if (!::applicationContext.isInitialized || context is Application) {
            applicationContext = appContext
        }
    }

    val isMainProcess by lazy {
        val procName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // For API 28+ we can use Application.getProcessName()
            Application.getProcessName()
        } else {
            runCatching {
                // The file is NUL-terminated (and possibly NUL-padded)
                File("/proc/self/cmdline").readText().substringBefore('\u0000')
            }.getOrNull()
        }

        procName == BuildKonfig.APP_ID
    }

    const val updateCurrentOrImmutable =
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    val updateCurrentOrMutable =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT

    val mandatoryPersistentNoti =
        Build.VERSION.SDK_INT == 37 && Build.getMinorSdkVersion(Build.VERSION.SDK_INT_FULL) >= 2
                || Build.VERSION.SDK_INT > 37

//    @RequiresApi(Build.VERSION_CODES.Q)
//    @Throws(IOException::class)
//    fun savePictureQ(
//        displayName: String,
//        mimeType: String,
//        block: (OutputStream) -> Unit,
//    ) {
//        val values = ContentValues().apply {
//            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
//            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
//            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
//        }
//
//        var uri: Uri? = null
//
//        runCatching {
//            with(application.contentResolver) {
//                insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.also {
//                    uri = it // Keep uri reference so it can be removed on failure
//                    openOutputStream(it)?.use {
//                        block(it)
//                    } ?: throw IOException("Failed to open output stream.")
//
//                } ?: throw IOException("Failed to create new MediaStore record.")
//            }
//        }.getOrElse {
//            uri?.let { orphanUri ->
//                // Don't leave an orphan entry in the MediaStore
//                application.contentResolver.delete(orphanUri, null, null)
//            }
//
//            throw it
//        }
//    }

//    fun isDkmaNeeded(): Boolean {
//        val manufacturer = Build.MANUFACTURER.lowercase()
//
//        return manufacturer in arrayOf(
//            Stuff.MANUFACTURER_HUAWEI,
//            Stuff.MANUFACTURER_XIAOMI,
//            Stuff.MANUFACTURER_SAMSUNG,
//            Stuff.MANUFACTURER_ONEPLUS,
//            Stuff.MANUFACTURER_OPPO,
//            Stuff.MANUFACTURER_MEIZU,
//            Stuff.MANUFACTURER_VIVO,
//        )
//    }

    val widgetPrefs by lazy {
        DataStoreFactory.create(
            serializer = WidgetPrefsSerializer,
            corruptionHandler = null,
            produceFile = {
                File(PlatformStuff.filesDir, WidgetPrefs.FILE_NAME)
            }
        )
    }


    fun Bundle?.dump(): String {
        this ?: return "null"
        var s = ""
        for (key in keySet().sortedDescending()) {
            s += try {
                val value = get(key) ?: "null"
                "$key= $value, "
            } catch (e: Exception) {
                "$key= $e, "
            }
        }
        return s
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun getScrobblerExitReasons(afterTime: Long = -1): List<ApplicationExitInfo> {
        return try {
            val activityManager =
                applicationContext.getSystemService(ActivityManager::class.java)!!
            val exitReasons = activityManager.getHistoricalProcessExitReasons(null, 0, 30)

            exitReasons.filter {
                it.processName == "${applicationContext.packageName}:${Stuff.SCROBBLER_PROCESS_NAME}"
//                        && it.reason == ApplicationExitInfo.REASON_OTHER
                        && it.timestamp > afterTime
            }
        } catch (e: Exception) {
            emptyList()
        }
        // Caused by java.lang.IllegalArgumentException at getHistoricalProcessExitReasons
        // Comparison method violates its general contract!
        // probably a samsung bug
    }

    fun requestRebindFromContentProvider(cr: ContentResolver) {
        try {
            val requestRebindResult = cr.query(
                "content://${Automation.PREFIX}/${Automation.ANDROID_REQUEST_REBIND}".toUri(),
                null,
                null,
                null,
                null,
            )
            requestRebindResult?.close()
        } catch (e: Exception) {
            Logger.w(e) { "requestRebindFromContentProvider failed" }
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        return applicationContext.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(applicationContext.packageName)
            ?: false
    }

    fun getStartupMgrIntents(pkg: String): List<Intent> {
        if (PlatformStuff.isTv)
            return emptyList()

        return STARTUPMGR_INTENTS.filter { it.first == pkg }.map { [_, klass] ->
            Intent().setComponent(ComponentName(pkg, klass)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun findStartupMgrIntentPkg(context: Context): String? {
        if (PlatformStuff.isTv)
            return null

        val packages = STARTUPMGR_INTENTS.map { it.first }.toSet()
        return packages.firstOrNull {
            try {
                context.packageManager.getApplicationInfo(it, 0)
                true
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    fun MediaMetadata.dump() {
        val data = keySet().joinToString(separator = "\n") {
            var value: String? = getString(it)
            if (value == null)
                value = getLong(it).toString()
            if (value == "0")
                value = getBitmap(it)?.toString()
            if (value == null)
                value = getRating(it)?.toString()
            "$it: $value"
        }
        Logger.d { "MediaMetadata\n$data" }
    }

    fun Context.toast(text: String, len: Int = Toast.LENGTH_SHORT) {
        try {
            Toast.makeText(this, text, len).show()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun Context.toast(@StringRes textRes: Int, len: Int = Toast.LENGTH_SHORT) {
        try {
            Toast.makeText(this, textRes, len).show()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun ComponentActivity.prolongSplashScreen(stopShowing: () -> Boolean) {
        // Set up an OnPreDrawListener to the root view.
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    // Check whether the initial data is ready.
                    return if (stopShowing()) {
                        // The content is ready. Start drawing.
                        content.viewTreeObserver.removeOnPreDrawListener(this)
                        true
                    } else {
                        // The content isn't ready. Suspend.
                        false
                    }
                }
            }
        )
    }

}