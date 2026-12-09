package com.arn.scrobble.media

import android.annotation.SuppressLint
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager.OnActiveSessionsChangedListener
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import co.touchlab.kermit.Logger
import com.arn.scrobble.BuildKonfig
import com.arn.scrobble.discordrpc.SessionArtStore
import com.arn.scrobble.media.PlayerActions.love
import com.arn.scrobble.media.PlayerActions.unlove
import com.arn.scrobble.pref.MainPrefs
import com.arn.scrobble.utils.AndroidStuff
import com.arn.scrobble.utils.AndroidStuff.dump
import com.arn.scrobble.utils.AndroidStuff.toast
import com.arn.scrobble.utils.PanoNotifications
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.Stuff.stateInWithCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.mute
import pano_scrobbler.composeapp.generated.resources.skip
import java.util.Objects

class SessListener(
    scope: CoroutineScope,
    scrobbleQueue: ScrobbleQueue,
) : MediaListener(scope, scrobbleQueue), OnActiveSessionsChangedListener {

    private val audioManager by lazy {
        AndroidStuff.applicationContext.getSystemService(AudioManager::class.java)!!
    }

    override val notifyTimelineUpdates = true
    private val mainPrefs = PlatformStuff.mainPrefs
    private var platformControllers = emptyList<MediaController>()

    private val autoDetectApps =
        mainPrefs.data.stateInWithCache(scope) { it.autoDetectApps }

    private val autoDetectAppsNotiEnbled by lazy {
        PanoNotifications.isNotiChannelEnabled(Stuff.CHANNEL_NOTI_NEW_APP)
    }

    private val blockedPackages =
        mainPrefs.data.stateInWithCache(scope) { it.blockedPackages }

    private val scrobbleSpotifyNonMusic =
        mainPrefs.data.stateInWithCache(scope) { it.scrobbleSpotifyNonMusic }

    init {
        scope.launch {
            combine(
                scrobblerEnabled, // also done in NLService
                allowedPackages,
                blockedPackages,
                autoDetectApps,
            ) { scrobblerEnabled, allowed, blocked, autoDetect ->
                Objects.hash(scrobblerEnabled, allowed, blocked, autoDetect)
            }
                .distinctUntilChanged()
                .collect {
                    onActiveSessionsChanged(platformControllers)
                    val tokensToKeep = sessionTrackers
                        .filter { [k, v] ->
                            shouldScrobble(v.trackInfo.appId)
                        }
                        .keys
                    removeSessions(tokensToKeep)
                }
        }
    }

    override fun shouldScrobble(rawAppId: String): Boolean {
        val should = scrobblerEnabled.value &&
                (rawAppId in allowedPackages.value ||
                        (autoDetectApps.value && rawAppId !in blockedPackages.value && autoDetectAppsNotiEnbled))
        return should
    }

    fun isAppAllowListed(appId: String): Boolean {
        return appId in allowedPackages.value
    }

    @Synchronized
    override fun onActiveSessionsChanged(controllers: List<MediaController>?) {

        Logger.i {
            "controllers: " + controllers?.joinToString {
                "${it.packageName}|${it.tagCompat}@" + it.sessionToken.hashCode().toHexString()
            }
        }

        if (controllers == null)
            return

        this.platformControllers = controllers

        if (!scrobblerEnabled.value)
            return

        val controllersFiltered = controllers.mapNotNull {
            if (shouldScrobble(it.packageName) &&
                it.sessionToken !in sessionTrackers
            )
                MediaController(AndroidStuff.applicationContext, it.sessionToken)
            else null
        }

//        val tokens = mutableSetOf<MediaSession.Token>()
        for (controller in controllersFiltered) {
//            if (shouldScrobble(controller.packageName)) {
//                tokens.add(controller.sessionToken) // Only add tokens that we don't already have.
//                if (controller.sessionToken !in controllersMap) {

            val appId = controller.packageName
            val sessionId = controller.tagCompat

            val notiKey = "$appId|$sessionId"

            val playingTrackInfo = createTrackInfo(controller.packageName, notiKey)

            val sessionTracker = AndroidSessionTracker(controller, playingTrackInfo)

            sessionTrackers[controller.sessionToken] = sessionTracker
        }

        // Now remove old sessions that are no longer active.
//        removeSessions(tokens)
    }

    override fun isMediaPlaying() = platformControllers.any { it.isMediaPlaying() }

    private val MediaController.tagCompat
        @SuppressLint("NewApi")
        get() = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> tag
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.O_MR1 -> tag
            else -> "greylist-max-o"
        }

    override fun mute(hash: Int) {
        // if pano didnt mute this, dont unmute later
        if (mutedHash == null && audioManager.isStreamMute(AudioManager.STREAM_MUSIC))
            return

        val tracker = findTrackerByHash(hash)
        if (tracker != null) {
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_MUTE,
                0
            )
            Logger.i { "mute: done" }

            mutedHash = hash
            tracker.isMuted = true

            scope.launch(Dispatchers.Main) {
                AndroidStuff.applicationContext.toast(getString(Res.string.mute))
            }
        }
    }

    override fun unmute(clearMutedHash: Boolean) {
        if (mutedHash != null) {
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_UNMUTE,
                0
            )
            Logger.i { "unmute: done" }

            val tracker = findTrackerByHash(mutedHash!!)
            tracker?.isMuted = false

            if (clearMutedHash)
                mutedHash = null
        }
    }


    //        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
    // MediaController.getTag() exists on Android 10 and lower but is marked as @hide

    private fun MediaController.isMediaPlaying() =
        playbackState?.state in arrayOf(
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_BUFFERING
        ) && !metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrEmpty()

    inner class AndroidSessionTracker(
        private val controller: MediaController,
        trackInfo: PlayingTrackInfo,
    ) : SessionTracker(controller.sessionToken, trackInfo) {

        override fun skip() {
            controller.transportControls.skipToNext()

            scope.launch(Dispatchers.Main) {
                AndroidStuff.applicationContext.toast(getString(Res.string.skip))
            }
        }

        override fun love() {
            controller.love()
        }

        override fun unlove() {
            controller.unlove()
        }

        override fun stop() {
            pause()
            controller.unregisterCallback(callback)
        }

        override fun onBeforeScrobble() {
            if (trackInfo.appId !in allowedPackages.value) {
                scope.launch {
                    PanoNotifications.notifyAppDetected(
                        trackInfo.appId,
                        PlatformStuff.loadApplicationLabel(trackInfo.appId)
                    )
                }
            }
        }

        val callback = object : MediaController.Callback() {

            init {
                controller.registerCallback(this)
                onPlaybackStateChanged(controller.playbackState)
                onMetadataChanged(controller.metadata)

                if (BuildKonfig.DEBUG) {
                    onExtrasChanged(controller.extras)
                    onAudioInfoChanged(controller.playbackInfo)
                }
            }

            @Synchronized
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                metadata ?: return

//            if (BuildKonfig.DEBUG)
//                metadata.dump()

                val mediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
                val ignoreSpotifyNonMusic = !scrobbleSpotifyNonMusic.value && mediaId != null && (
                        mediaId.startsWith("spotify:episode:") ||
                                mediaId.startsWith("spotify:chapter:")
                        )

                val [metadataInfo, ignoreScrobble] = transformMediaMetadata(trackInfo, metadata)

                metadataChanged(metadataInfo, ignoreScrobble || ignoreSpotifyNonMusic)

                // media players like Navic publish no art url, so keep the cover bitmap for the Zipline fallback
                if (metadataInfo.artUrl == null)
                    storeSessionArt(trackInfo.hash, metadata)
            }

            // only encodes and stores the cover when the Zipline source is enabled
            private fun storeSessionArt(hash: Int, metadata: MediaMetadata) {
                val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                    ?: return

                Stuff.appScope.launch(Dispatchers.IO) {
                    val prefs = PlatformStuff.mainPrefs.data.first().discordRpc
                    if (MainPrefs.DiscordRpcPrefs.AlbumArtSources.ZiplineUpload in prefs.albumArtSourcesP)
                        SessionArtStore.put(hash, SessionArtEncoder.toUploadJpeg(bitmap))
                }
            }

            @Synchronized
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                state ?: return

                val [playbackInfo, ignoreScrobble] = transformPlaybackState(
                    trackInfo,
                    state,
                    scrobbleSpotifyRemote.value
                )

                playbackStateChanged(playbackInfo, ignoreScrobble)
            }

            override fun onSessionDestroyed() {
                Logger.d { "onSessionDestroyed ${trackInfo.appId}" }
                stop()
                sessionTrackers.remove(controller.sessionToken)
            }

            override fun onExtrasChanged(extras: Bundle?) {
                Logger.d { "extras updated ${trackInfo.appId}: ${extras.dump()}" }
            }

            override fun onSessionEvent(event: String, extras: Bundle?) {
                Logger.d { "onSessionEvent ${trackInfo.appId}: $event ${extras.dump()}" }
            }

            override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
                Logger.d { "audioinfo updated ${trackInfo.appId}: $info" }
            }
        }
    }
}
