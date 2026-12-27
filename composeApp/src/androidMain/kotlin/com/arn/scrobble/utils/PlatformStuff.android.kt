package com.arn.scrobble.utils

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.SearchManager
import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.net.toUri
import androidx.datastore.core.MultiProcessDataStoreFactory
import androidx.room3.ExperimentalRoomApi
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import co.touchlab.kermit.Logger
import com.arn.scrobble.BuildKonfig
import com.arn.scrobble.api.lastfm.Album
import com.arn.scrobble.api.lastfm.Artist
import com.arn.scrobble.api.lastfm.MusicEntry
import com.arn.scrobble.api.lastfm.Track
import com.arn.scrobble.db.PanoDb
import com.arn.scrobble.main.ScrobblerState
import com.arn.scrobble.media.NLService
import com.arn.scrobble.pref.MainPrefs
import com.arn.scrobble.ui.PanoSnackbarVisuals
import com.arn.scrobble.utils.AndroidStuff.applicationContext
import com.arn.scrobble.utils.AndroidStuff.toast
import com.arn.scrobble.utils.Stuff.globalSnackbarFlow
import io.ktor.http.encodeURLPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.copied
import pano_scrobbler.composeapp.generated.resources.no_browser
import pano_scrobbler.composeapp.generated.resources.no_player
import pano_scrobbler.composeapp.generated.resources.tv_url_notice
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Proxy
import java.util.concurrent.TimeUnit

actual object PlatformStuff {

    actual val mainPrefs by lazy {
        MultiProcessDataStoreFactory.create(
            serializer = MainPrefs.dataStoreSerializer,
            migrations = MainPrefs.migrations(),
            corruptionHandler = null,
            produceFile = {
                File(filesDir, MainPrefs.FILE_NAME)
            },
        )
    }

    actual val filesDir by lazy { applicationContext.filesDir!! }

    actual val cacheDir by lazy { applicationContext.cacheDir!! }

    actual val logsDir by lazy { File(filesDir, "logs").also { it.mkdirs() } }

    actual fun getDeviceIdentifier(): String {
        val name = Build.BRAND + "|" + Build.MODEL + "|" + Build.DEVICE + "|" + Build.BOARD
        return Stuff.sha256Truncated(name)
    }

    actual val isJava8OrGreater = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    actual val hasSystemLocaleStore = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    actual val appIdPlaceholder = "<package_name>"

    actual val isTv by lazy {
        val uiModeManager =
            applicationContext.getSystemService(UiModeManager::class.java)!!
        uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }

    actual val supportsDynamicColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    actual val supportsBlur by lazy { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isTv }

    actual val supportsSpotifyRemote
        get() = !isTv

    actual const val supportsMediaUserRating = true

    actual const val isDesktop = false
    actual val touchMode get() = !isTv

    actual val noUpdateCheck get() = !VariantStuff.isNonPlay

    actual suspend fun checkScrobblerState(requestRebind: Boolean): ScrobblerState {
        // check NLS enabled
        // adapted from NotificationManagerCompat.java
        val cr = applicationContext.contentResolver

        val enabledNotificationListeners = try {
            Settings.Secure.getString(cr, "enabled_notification_listeners")
        } catch (e: SecurityException) {
            Logger.w(e) { "checkScrobblerState: no permission to read enabled_notification_listeners" }
            null
        }

        val nlsComponentStr = "${applicationContext.packageName}/${NLService::class.qualifiedName}"
        // check for the exact component name instead of just package name
        if (enabledNotificationListeners == null || enabledNotificationListeners.split(":")
                .none { it == nlsComponentStr }
        )
            return ScrobblerState.NLSDisabled


        // check pref
        if (!mainPrefs.data.map { it.scrobblerEnabled }.first())
            return ScrobblerState.Disabled

        // check NLS running

        val serviceComponent = ComponentName(applicationContext, NLService::class.java)
        val manager =
            applicationContext.getSystemService(ActivityManager::class.java)!!
        val nlsRunning = try {
            manager.getRunningServices(Integer.MAX_VALUE)
                ?.find { it.service == serviceComponent }
                ?.let { it.clientCount > 0 } == true
        } catch (e: SecurityException) {
            Logger.e(e) { "isScrobblerRunning: no permission to get running services" }
            true // just assume true to suppress the error message, if we don't have permission
        }

        if (!nlsRunning) {
            val fgNoti = AndroidStuff.mandatoryPersistentNoti ||
                    mainPrefs.data.map { it.notiPersistent }.first()

            // check kill reason
            val killedReason = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                AndroidStuff.getScrobblerExitReasons().firstOrNull()
                    ?.let { exitInfo ->
                        val reasonStr = exitInfo.toString()
                        val regex =
                            """reason=\d+ \(([^)]+)\).*?subreason=\d+ \(([^)]+)\)""".toRegex()
                        val match = regex.find(reasonStr)

                        val isProbablySystemKill = exitInfo.reason in arrayOf(
                            ApplicationExitInfo.REASON_OTHER,
                            ApplicationExitInfo.REASON_LOW_MEMORY,
                            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
                            ApplicationExitInfo.REASON_UNKNOWN,
                            ApplicationExitInfo.REASON_SIGNALED,
                            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
                            ApplicationExitInfo.REASON_PERMISSION_CHANGE,
                            ApplicationExitInfo.REASON_DEPENDENCY_DIED,
                            ApplicationExitInfo.REASON_USER_REQUESTED, // xiaomi misreports it
                        )

                        ScrobblerState.KilledReason(
                            reasonCode = exitInfo.reason,
                            reason = match?.groupValues[1]?.takeIf { it != "UNKNOWN" } ?: "",
                            subReason = match?.groupValues[2]?.takeIf { it != "UNKNOWN" }
                                ?: "",
                            desc = exitInfo.description ?: "",
                            pssMb = (exitInfo.pss / 1024).toInt(),
                            importance = exitInfo.importance,
                            isProbablySystemKill = isProbablySystemKill,
                            fgNoti = fgNoti,
                        )
                    }
            else
                null

            if (requestRebind) {
                AndroidStuff.requestRebindFromContentProvider(cr)
            }

            return ScrobblerState.Killed(killedReason)
        }

        // running
        return ScrobblerState.Running
    }


    actual fun openInBrowser(url: String) {
        if (isTv) {
            Stuff.appScope.launch {
                globalSnackbarFlow.emit(
                    PanoSnackbarVisuals(
                        message = getString(Res.string.tv_url_notice) + "\n" + url,
                        isError = false,
                        longDuration = true
                    )
                )
            }
            return
        }

        try {
            val uri = Stuff.localizeLastfmUrl(url).toUri()

            val browserIntent = Intent(Intent.ACTION_VIEW, uri)
            browserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            applicationContext.startActivity(browserIntent)
        } catch (e: ActivityNotFoundException) {
            Stuff.appScope.launch {
                globalSnackbarFlow.emit(
                    PanoSnackbarVisuals(
                        message = getString(Res.string.no_browser),
                        isError = true,
                    )
                )
            }
        }
    }


    actual suspend fun launchSearchIntent(
        musicEntry: MusicEntry,
        appId: String?,
    ) {
        val searchUrlTemplate = mainPrefs.data.map { p ->
            p.searchUrlTemplate.takeIf { !p.usePlayFromSearchP }
        }.first()

        val searchQuery = when (musicEntry) {
            is Artist -> musicEntry.name
            is Album -> musicEntry.artist!!.name + " " + musicEntry.name
            is Track -> musicEntry.artist.name + " " + musicEntry.name
        }

        if (searchQuery.isBlank())
            return

        if (searchUrlTemplate != null) {
            val searchUrl = searchUrlTemplate.replace(
                "\$query",
                searchQuery.encodeURLPath()
            )
            openInBrowser(searchUrl)
            return
        }

        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            when (musicEntry) {
                is Artist -> {
                    putExtra(
                        MediaStore.EXTRA_MEDIA_FOCUS,
                        MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE
                    )
                    putExtra(MediaStore.EXTRA_MEDIA_ARTIST, musicEntry.name)
                }

                is Album -> {
                    putExtra(
                        MediaStore.EXTRA_MEDIA_FOCUS,
                        MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE
                    )
                    putExtra(MediaStore.EXTRA_MEDIA_ARTIST, musicEntry.artist!!.name)
                    putExtra(MediaStore.EXTRA_MEDIA_ALBUM, musicEntry.name)
                }

                is Track -> {
                    putExtra(
                        MediaStore.EXTRA_MEDIA_FOCUS,
                        MediaStore.Audio.Media.ENTRY_CONTENT_TYPE
                    )
                    putExtra(MediaStore.EXTRA_MEDIA_ARTIST, musicEntry.artist.name)
                    putExtra(MediaStore.EXTRA_MEDIA_TITLE, musicEntry.name)
                    if (!musicEntry.album?.name.isNullOrEmpty()) {
                        putExtra(MediaStore.EXTRA_MEDIA_ALBUM, musicEntry.album.name)
                    }
                }
            }

            putExtra(SearchManager.QUERY, searchQuery)

            if (appId != null)
                `package` = appId
        }
        try {
            applicationContext.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            if (appId != null) {
                try {
                    intent.`package` = null
                    applicationContext.startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    applicationContext.toast(getString(Res.string.no_player))
                }
            } else
                applicationContext.toast(getString(Res.string.no_player))
        }
    }

    @OptIn(ExperimentalRoomApi::class)
    actual fun getDatabaseBuilder(): RoomDatabase.Builder<PanoDb> {
        val dbFile = applicationContext.getDatabasePath("pendingScrobbles")
        return Room.databaseBuilder<PanoDb>(
            context = applicationContext,
            name = dbFile.absolutePath
        )
            .setDriver(AndroidSQLiteDriver())
            // may fix Exception java.lang.IllegalStateException: Cannot perform this operation because there is no current transaction.
            // Exception android.database.sqlite.SQLiteDatabaseLockedException: database is locked (code 5 SQLITE_BUSY)
            // may fix multiprocess android.database.sqlite.SQLiteDatabaseLockedException: database is locked (code 5 SQLITE_BUSY[5])
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .setQueryCoroutineContext(Dispatchers.IO.limitedParallelism(1))
//            MultiInstanceInvalidation runs in the main process, keeping all the static caches alive
//            .enableMultiInstanceInvalidation()
            // larger timeout reduces chances of Fatal Exception: java.lang.IllegalStateException: Cannot perform this operation because there is no current transaction.
            .setAutoCloseTimeout(30, TimeUnit.MINUTES)
    }

    private val appLabelCache = mutableMapOf<String, String>()
    actual fun loadApplicationLabel(appId: String): String {
        return appLabelCache[appId] ?: try {
            val label = applicationContext.packageManager.getApplicationLabel(
                applicationContext.packageManager.getApplicationInfo(appId, 0)
            ).toString()
            appLabelCache[appId] = label
            label

        } catch (e: PackageManager.NameNotFoundException) {
            appLabelCache[appId] = ""
            ""
        }
    }

    actual fun doesAppExist(appId: String): Boolean {
        return try {
            applicationContext.packageManager.getPackageInfo(appId, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    actual fun copyToClipboard(text: String) {
        val clipboard =
            applicationContext.getSystemService(ClipboardManager::class.java)!!
        val clip = ClipData.newPlainText(BuildKonfig.APP_NAME, text)
        clipboard.setPrimaryClip(clip)

        // Starting in Android 13, the system displays a standard visual confirmation when content is added to the clipboard.

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Stuff.appScope.launch {
                globalSnackbarFlow.emit(
                    PanoSnackbarVisuals(
                        getString(Res.string.copied),
                    )
                )
            }
        }
    }

    actual suspend fun writeBitmapToStream(imageBitmap: ImageBitmap, stream: OutputStream) {
        withContext(Dispatchers.IO) {
            stream.use {
                imageBitmap.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 95, it)
            }
        }
    }

    actual fun getLocalIpAddresses(): List<String> {
        val connectivityManager =
            applicationContext.getSystemService(ConnectivityManager::class.java)!!
        val activeNetwork = connectivityManager.activeNetwork
        val linkProperties = connectivityManager.getLinkProperties(activeNetwork)

        return linkProperties?.linkAddresses
            ?.filter {
                val inetAddress = it.address
                !inetAddress.isLoopbackAddress && inetAddress is Inet4Address
            }
            ?.mapNotNull { it.address.hostAddress }
            .orEmpty()
    }

    actual fun monotonicTimeMs() = SystemClock.elapsedRealtime()

    actual fun getSystemSocksProxy(): Proxy? = null // desktop only
}