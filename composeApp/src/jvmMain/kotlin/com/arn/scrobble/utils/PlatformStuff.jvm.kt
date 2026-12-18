package com.arn.scrobble.utils

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.datastore.core.DataStoreFactory
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import co.touchlab.kermit.Logger
import com.arn.scrobble.PanoNativeComponents
import com.arn.scrobble.api.lastfm.Album
import com.arn.scrobble.api.lastfm.Artist
import com.arn.scrobble.api.lastfm.MusicEntry
import com.arn.scrobble.api.lastfm.Track
import com.arn.scrobble.db.PanoDb
import com.arn.scrobble.main.ScrobblerState
import com.arn.scrobble.pref.MainPrefs
import com.arn.scrobble.ui.PanoSnackbarVisuals
import com.arn.scrobble.ui.TouchDragHook
import com.arn.scrobble.utils.Stuff.stateInWithCache
import io.ktor.http.encodeURLPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI


actual object PlatformStuff {

    actual const val isJava8OrGreater = true

    actual const val isTv = false

    actual const val supportsDynamicColors = false

    actual const val supportsBlur = true

    actual const val isDesktop = true

    actual const val hasSystemLocaleStore = false

    actual val touchMode get() = TouchDragHook.touchMode

    actual val supportsSpotifyRemote = DesktopStuff.IS_WINDOWS

    actual val supportsMediaUserRating = DesktopStuff.IS_LINUX

    actual val noUpdateCheck = DesktopStuff.IS_LINUX && System.getenv("APPDIR").isNullOrEmpty()

    actual val appIdPlaceholder
        get() =
            if (DesktopStuff.IS_LINUX)
                "<app_name> or <MPRIS_ID>"
            else
                "<app_name> or <AUMID>"


    actual val filesDir by lazy {
        File(DesktopStuff.appDataRoot, "data").also { it.mkdirs() }
    }

    actual val cacheDir by lazy {
        File(DesktopStuff.appDataRoot, "cache").also { it.mkdirs() }
    }

    actual val logsDir by lazy { File(DesktopStuff.appDataRoot, "logs").also { it.mkdirs() } }

    actual val mainPrefs by lazy {
        DataStoreFactory.create(
            serializer = MainPrefs.dataStoreSerializer,
            migrations = MainPrefs.migrations(),
            corruptionHandler = null,
            produceFile = {
                File(filesDir, MainPrefs.FILE_NAME)
            },
        )
    }

    actual fun openInBrowser(url: String) {
        val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null

        when {
            DesktopStuff.IS_LINUX -> {
                // some systems report desktop.isSupported = true but it does nothing
                // so force xdg open
                val url2 = if (url.startsWith("http", ignoreCase = true))
                    Stuff.localizeLastfmUrl(url)
                else
                    url
                PanoNativeComponents.openUrlLinux(url2)
            }

            desktop != null &&
                    url.startsWith("mailto:", ignoreCase = true) &&
                    desktop.isSupported(Desktop.Action.MAIL)
                -> {
                desktop.mail(URI(url))
            }

            desktop != null &&
                    url.startsWith("http", ignoreCase = true) &&
                    desktop.isSupported(Desktop.Action.BROWSE)
                -> {
                desktop.browse(URI(Stuff.localizeLastfmUrl(url)))
            }

            desktop != null &&
                    url.startsWith("file", ignoreCase = true) &&
                    desktop.isSupported(Desktop.Action.OPEN)
                -> {
                desktop.open(File(URI(url)))
            }
        }
    }

    actual suspend fun checkScrobblerState(requestRebind: Boolean): ScrobblerState {
        // check pref
        return if (!mainPrefs.data.map { it.scrobblerEnabled }.first())
            ScrobblerState.Disabled
        else
            ScrobblerState.Running
    }

    actual fun getDeviceIdentifier(): String {
        return Stuff.sha256Truncated(PanoNativeComponents.getMachineId())
    }

    actual suspend fun launchSearchIntent(
        musicEntry: MusicEntry,
        appId: String?,
    ) {
        val searchUrlTemplate = mainPrefs.data.map { it.searchUrlTemplate }.first()

        var searchQuery = when (musicEntry) {
            is Artist -> {
                musicEntry.name
            }

            is Album -> {
                musicEntry.artist!!.name + " " + musicEntry.name
            }

            is Track -> {
                musicEntry.artist.name + " " + musicEntry.name
            }
        }

        searchQuery = searchQuery.encodeURLPath()
        val searchUrl = searchUrlTemplate.replace(
            "\$query",
            searchQuery
        )
        openInBrowser(searchUrl)
    }

    actual fun getDatabaseBuilder(): RoomDatabase.Builder<PanoDb> {
        val dbFile = File(filesDir, "panodb.db")
        return Room.databaseBuilder<PanoDb>(
            name = dbFile.absolutePath
        )
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)

    }

    private val seenApps by lazy { mainPrefs.data.stateInWithCache(Stuff.appScope) { it.seenApps } }
    actual fun loadApplicationLabel(appId: String): String =
        seenApps.value[appId] ?: ""

    actual fun doesAppExist(appId: String): Boolean {
        return seenApps.value.containsKey(appId)
    }

    actual fun copyToClipboard(text: String) {
        val stringSelection = StringSelection(text)
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        clipboard.setContents(stringSelection, null)
        Stuff.globalSnackbarFlow.tryEmit(
            PanoSnackbarVisuals("Copied")
        )
    }

    actual suspend fun writeBitmapToStream(imageBitmap: ImageBitmap, stream: OutputStream) =
        withContext(Dispatchers.IO) {
            val image = imageBitmap.asSkiaBitmap().let { Image.makeFromBitmap(it) }
            stream.use {
                try {
                    val data = image.encodeToData(
                        EncodedImageFormat.JPEG,
                        95
                    )!!
                    it.write(data.bytes)
                } catch (e: Exception) {
                    Logger.e(e) { "Failed to write bitmap to stream" }
                }
            }
        }

    actual fun getLocalIpAddresses(): List<String> {
        return try {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { it.inetAddresses.asSequence() }
                .filter {
                    !it.isLoopbackAddress && it is Inet4Address
                }
                .mapNotNull {
                    it.hostAddress
                }
                .toList()
        } catch (e: Exception) {
            Logger.e(e) { "Failed to get local IP address" }
            emptyList()
        }
    }

    actual fun monotonicTimeMs(): Long = System.nanoTime() / 1_000_000L

    actual fun getSystemSocksProxy(): Proxy? {
        val socksUrl = "socket://www.example.com"
        val proxySelector = ProxySelector.getDefault()
        val proxies = proxySelector.select(URI(socksUrl))

        if (proxies.isNotEmpty()) {
            val firstProxy = proxies[0]
            if (firstProxy.type() == Proxy.Type.SOCKS &&
                firstProxy.address() != null
//                        firstProxy.protocolVersion() == 5
            ) {
                val addr = firstProxy?.address()
                if (addr is InetSocketAddress) {
                    return firstProxy
                }
            }
        }

        return null
    }
}