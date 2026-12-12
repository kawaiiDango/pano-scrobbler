package com.arn.scrobble.media


import co.touchlab.kermit.Logger
import com.arn.scrobble.BuildKonfig
import com.arn.scrobble.api.ScrobbleEverywhere
import com.arn.scrobble.billing.LicenseState
import com.arn.scrobble.discordrpc.CoverUploader
import com.arn.scrobble.discordrpc.DiscordRpc
import com.arn.scrobble.pref.MainPrefs
import com.arn.scrobble.utils.PanoNotifications
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.Stuff.stateInWithCache
import com.arn.scrobble.utils.VariantStuff
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Objects
import kotlin.math.abs
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds

abstract class MediaListener(
    protected val scope: CoroutineScope,
    private val scrobbleQueue: ScrobbleQueue,
) {
    private data class ScrobbleTimingPrefs(
        val delayPercent: Int,
        val delaySecs: Int,
        val minDurationSecs: Int,
    )

    private val mainPrefs = PlatformStuff.mainPrefs

    protected val allowedPackages = mainPrefs.data.stateInWithCache(scope) { it.allowedPackages }

    protected val scrobblerEnabled =
        mainPrefs.data.stateInWithCache(scope) { it.scrobblerEnabled && it.scrobbleAccounts.count { it.canScrobble } > 0 }
    protected val scrobbleSpotifyRemote =
        mainPrefs.data.stateInWithCache(scope) { it.scrobbleSpotifyRemote }

    private var scrobblerPausedTill = -1L

    protected abstract val notifyTimelineUpdates: Boolean

    private val scrobbleTimingPrefs =
        PlatformStuff.mainPrefs.data.stateInWithCache(scope) {
            ScrobbleTimingPrefs(
                delayPercent = it.delayPercentP,
                delaySecs = it.delaySecsP,
                minDurationSecs = it.minDurationSecsP
            )
        }

    protected val needAlbumArtBytes =
        combine(
            mainPrefs.data.map {
                val d = it.discordRpc
                d.enabled &&
                        MainPrefs.DiscordRpcPrefs.AlbumArtSources.Upload in d.albumArtSourcesP &&
                        d.uploadApiUrl.isNotEmpty() && d.uploadApiToken.isNotEmpty()
            },
            DiscordRpc.wasUnsuccessful
        ) { uploadAlbumArt, wasUnsuccessful ->
            uploadAlbumArt && !wasUnsuccessful
        }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, false)

    protected val sessionTrackers = mutableMapOf<MediaTrackerKey, SessionTracker>()
    private val cachedInfos = mutableMapOf<String, PlayingTrackInfo>()
    protected var mutedHash: Int? = null

    private var scrobbleLockKey: MediaTrackerKey? = null

    init {
        scope.launch {
            mainPrefs.data.map { it.scrobblerPausedTill }
                .distinctUntilChanged()
                .collect {
                    pauseAllSessionsTill(it)
                }
        }
    }

    private fun PlayingTrackInfo.isEligibleForScrobble() = isPlaying &&
            title.isNotEmpty() &&
            artist.isNotEmpty() &&
            scrobbledState < PlayingTrackInfo.ScrobbledState.CANCELLED

    // Called right before a session wants to actually submit a scrobble.
    @Synchronized
    private fun claimScrobbleLock(
        requesterKey: MediaTrackerKey,
        onWon: () -> Unit,
        onLost: (winnerTrackInfo: PlayingTrackInfo) -> Unit,
    ) {
        val holderKey = scrobbleLockKey

        if (holderKey == null || holderKey == requesterKey) {
            scrobbleLockKey = requesterKey
            onWon()
            return
        }

        val holder = sessionTrackers[holderKey]

        if (holder == null || !holder.trackInfo.isEligibleForScrobble()) {
            // stale holder, take over outright
            scrobbleLockKey = requesterKey
            onWon()
            return
        }

        // genuine contention - give it SCROBBLE_LOCK_GRACE_S to resolve itself
        scope.launch {
            delay(SCROBBLE_LOCK_GRACE_S.seconds)

            synchronized(this@MediaListener) {
                if (scrobbleLockKey != holderKey)
                    return@synchronized // already resolved some other way in the meantime

                val holderTrackInfo = sessionTrackers[holderKey]?.trackInfo
                val requesterTrackInfo = sessionTrackers[requesterKey]?.trackInfo

                val holderStillPlaying = holderTrackInfo?.isEligibleForScrobble() ?: false

                if (holderStillPlaying) {
                    val holderAppId = holderTrackInfo.appId
                    val requesterAppId = requesterTrackInfo?.appId

                    Logger.i { "duplicate detected, requester=$requesterAppId holder=$holderAppId" }
                    Logger.d { "requesterTrackInfo:$requesterTrackInfo\nholderTrackInfo:$holderTrackInfo" }

                    onLost(holderTrackInfo)
                } else {
                    scrobbleLockKey = requesterKey
                    onWon()
                }
            }
        }
    }

    @Synchronized
    private fun releaseScrobbleLockIfHeldBy(key: MediaTrackerKey) {
        if (scrobbleLockKey == key) {
            scrobbleLockKey = null
            promoteNextEligibleTracker()
        }
    }

    private fun promoteNextEligibleTracker() {
        sessionTrackers.values
            .filter {
                it.trackInfo.isEligibleForScrobble() && !scrobbleQueue.has(it.trackInfo.hash)
            }
            .minByOrNull { it.trackInfo.sessionStartTime }
            ?.scrobble()
    }

    abstract fun isMediaPlaying(): Boolean

    fun findTrackerByHash(hash: Int) =
        sessionTrackers.values.find { it.trackInfo.hash == hash }

    fun findPlayingTracker() =
        sessionTrackers.values.find { it.trackInfo.isPlaying }

    fun createTrackInfo(appId: String, notiKey: String): PlayingTrackInfo {
        val trackInfo = PlayingTrackInfo(
            appId,
            notiKey,
            cachedInfos[appId]
        )

        cachedInfos[appId] = trackInfo

        return trackInfo
    }

    abstract fun mute(hash: Int)

    abstract fun unmute(clearMutedHash: Boolean)

    @Synchronized
    fun removeSessions(
        keysToKeep: Set<MediaTrackerKey>,
    ) {
        val it = sessionTrackers.iterator()
        while (it.hasNext()) {
            val [sessionKey, sessionTracker] = it.next()
            if (sessionKey !in keysToKeep) {
                sessionTracker.stop()
                releaseScrobbleLockIfHeldBy(sessionKey)
                it.remove()
            }
        }
    }

    private fun pauseAllSessionsTill(time: Long) {
        scrobblerPausedTill = time

        if (time > System.currentTimeMillis())
            sessionTrackers.values.forEach { it.pause() }
    }

    abstract fun shouldScrobble(rawAppId: String): Boolean

    abstract inner class SessionTracker(
        private val key: MediaTrackerKey,
        val trackInfo: PlayingTrackInfo,
    ) {

        private var lastPlaybackState: CommonPlaybackState? = null
        var isMuted = false
        var lastDuration = trackInfo.durationMillis
            private set
        private var lastUserRating: Float? = null

        fun scrobble() {
            Logger.d { "playing: timePlayed=${trackInfo.timePlayed} title=${trackInfo.title} hash=${trackInfo.hash.toHexString()}" }

            scrobbleQueue.remove(trackInfo.lastScrobbleHash)

            // if another player tried to scrobble, unmute whatever was muted
            // if self was muted, clear the muted hash too
            unmute(clearMutedHash = isMuted)

            // don't scrobble < n seconds
            // -subtract some to round off. Sometimes 30 second tracks are reported as 29988ms
            var finalDelay = if (trackInfo.durationMillis > 0) {
                min(
                    trackInfo.durationMillis * scrobbleTimingPrefs.value.delayPercent / 100,
                    scrobbleTimingPrefs.value.delaySecs.seconds.inWholeMilliseconds
                ).coerceAtLeast(scrobbleTimingPrefs.value.minDurationSecs * 1000L - 600L)
            } else {
                30.seconds.inWholeMilliseconds
            }

            finalDelay = (finalDelay - trackInfo.timePlayed)
                .coerceAtLeast(2000)// deal with negative or 0 delay

            claimScrobbleLock(
                requesterKey = key,
                onWon = {
                    onBeforeScrobble()

                    scrobbleQueue.scrobble(
                        trackInfo = trackInfo,
                        delay = finalDelay,
                    )
                },
                onLost = { winnerTrackInfo ->
                    scrobbleQueue.remove(trackInfo.hash)
                    if (winnerTrackInfo.notiKey != trackInfo.notiKey)
                        PanoNotifications.removeNotificationByKey(trackInfo.notiKey)
                },
            )
        }


        fun metadataChanged(
            metadata: MetadataInfo,
            ignoreScrobble: Boolean,
        ) {
            val sameAsOld =
                metadata.artist == trackInfo.origArtist &&
                        metadata.title == trackInfo.origTitle &&
                        metadata.album == trackInfo.origAlbum &&
                        metadata.albumArtist == trackInfo.origAlbumArtist

            /* tolerance for duration
            Elisa does this
            duration=182877
            duration=182903
            duration=182928
            duration=182954
            duration=182980
            duration=183006
            duration=183031
            ...
             */

            // ignore duration >0 -> <=0 but accept <=0 -> positive
            // some players flap between -1000/-1/0 and the real value
            val onlyDurationUpdated = sameAsOld && metadata.duration > 0 &&
                    (trackInfo.durationMillis <= 0 || abs(metadata.duration - trackInfo.durationMillis) > 1000L)

            if (BuildKonfig.DEBUG || (!sameAsOld || onlyDurationUpdated))
                Logger.i { "$metadata $lastPlaybackState ${hashCode().toHexString()}" }

            if (!sameAsOld || onlyDurationUpdated) {
                trackInfo.putOriginals(
                    artist = metadata.artist,
                    title = metadata.title,
                    album = metadata.album,
                    albumArtist = metadata.albumArtist,
                    trackNumber = metadata.trackNumber,
                    durationMillis = metadata.duration,
                    normalizedUrlHost = metadata.normalizedUrlHost,
                    extraTags = metadata.extraTags,
                )

                if (metadata.artUrl != null)
                    trackInfo.setArtUrl(if (onlyDurationUpdated) trackInfo.artUrlState.url else metadata.artUrl)

                if (mutedHash != null && trackInfo.hash != mutedHash && lastPlaybackState == CommonPlaybackState.Playing)
                    unmute(clearMutedHash = isMuted)

                if (System.currentTimeMillis() < scrobblerPausedTill)
                    return

                if (ignoreScrobble || metadata.artist.isEmpty() || metadata.title.isEmpty()) {
                    ignoreScrobble()
                } else if ((!scrobbleQueue.has(trackInfo.hash) || onlyDurationUpdated) &&
                    lastPlaybackState == CommonPlaybackState.Playing
                ) {
                    // for cases:
                    // - meta is sent after play
                    // - "gapless playback", where playback state never changes
                    scrobble()
                }
            }

            checkRatingChanged(metadata.userRating, lastUserRating, sameAsOld)

            lastUserRating = metadata.userRating
            lastDuration = metadata.duration
        }

        fun ignoreScrobble() {
            // scrobbling may have already started from onMetadataChanged
            scrobbleQueue.remove(trackInfo.lastScrobbleHash)
            PanoNotifications.removeNotificationByKey(trackInfo.notiKey)
            trackInfo.cancelled()
            // do not scrobble again
            lastPlaybackState = CommonPlaybackState.None

            releaseScrobbleLockIfHeldBy(key)
        }

        fun playbackStateChanged(
            playbackInfo: PlaybackInfo,
            ignoreScrobble: Boolean,
        ) {
            if (System.currentTimeMillis() < scrobblerPausedTill)
                return

            if (BuildKonfig.DEBUG || (lastPlaybackState != playbackInfo.state))
                Logger.i { "$playbackInfo lastPlaybackState: $lastPlaybackState ${hashCode().toHexString()}" }

            if (ignoreScrobble) {
                ignoreScrobble()
                return
            }

//            val positionDelta = playbackInfo.position - lastPosition
            val isPossiblyAtStart = trackInfo.durationMillis > 0 &&
                    playbackInfo.position in 0..START_POS_LIMIT
//                        (playbackInfo.position < START_POS_LIMIT ||
//                        trackInfo.durationMillis > 0 && positionDelta < trackInfo.durationMillis * 0.5
//                        )

            val timelineChanged = playbackInfo.state == CommonPlaybackState.Playing &&
                    trackInfo.setTimelineStartTime(playbackInfo.position)

            val playbackStateChanged = lastPlaybackState != playbackInfo.state

            if (!playbackStateChanged /* bandcamp does this */ &&
                !(playbackInfo.state == CommonPlaybackState.Playing && isPossiblyAtStart) &&
                (!notifyTimelineUpdates || !timelineChanged)
            )
                return

            when (playbackInfo.state) {
                CommonPlaybackState.Paused,
                CommonPlaybackState.Stopped,
                CommonPlaybackState.None,
                    -> {
                    pause()
                    Logger.d { "paused timePlayed=${trackInfo.timePlayed}" }
                }

                CommonPlaybackState.Playing -> {
                    if (mutedHash != null && trackInfo.hash != mutedHash)
                        unmute(clearMutedHash = isMuted)

                    if (!isMuted && trackInfo.hash == mutedHash)
                        mute(trackInfo.hash)

                    if (trackInfo.scrobbledState < PlayingTrackInfo.ScrobbledState.CANCELLED) {
                        trackInfo.resumed()

                        if (trackInfo.hash != trackInfo.lastScrobbleHash ||
                            (isPossiblyAtStart && (!notifyTimelineUpdates || timelineChanged))
                        )
                            trackInfo.resetTimePlayed()

                        if (!scrobbleQueue.has(trackInfo.hash) &&
                            (isPossiblyAtStart ||
                                    trackInfo.scrobbledState < PlayingTrackInfo.ScrobbledState.SCROBBLE_SUBMITTED &&
                                    // ignore state=playing, pos=lowValue spam
                                    !(!playbackStateChanged &&
                                            trackInfo.lastScrobbleHash == trackInfo.hash &&
                                            System.currentTimeMillis() - trackInfo.playStartTime < START_POS_LIMIT * 2
                                            )
                                    )
                        ) {
                            if (isPossiblyAtStart &&
                                trackInfo.lastScrobbleHash == trackInfo.hash &&
                                trackInfo.scrobbledState == PlayingTrackInfo.ScrobbledState.SCROBBLE_SUBMITTED
                            ) {
                                // normal repeat. Run edits, now playing etc. again
                                trackInfo.resetMetadata()
                            }

                            scrobble()
                        } else if ((timelineChanged && notifyTimelineUpdates || playbackStateChanged) &&
                            trackInfo.scrobbledState <= PlayingTrackInfo.ScrobbledState.SCROBBLE_SUBMITTED
                        ) {
                            // update notification
                            notifyPlayingTrackEvent(trackInfo.toTrackPlayingEvent())
                        }
                    }
                }

                CommonPlaybackState.Waiting,
                CommonPlaybackState.Other -> {
                }
            }

            if (playbackInfo.state != CommonPlaybackState.Waiting)
                lastPlaybackState = playbackInfo.state

        }

        private fun checkRatingChanged(newRating: Float?, oldRating: Float?, trackIsSame: Boolean) {
            val ratingBool =
                if (newRating != null && oldRating != null && newRating != oldRating && trackIsSame) {
                    newRating >= 0.75f
                } else {
                    Logger.d { "newRating=$newRating, skipping" }
                    return
                }

            if (trackInfo.userLovedMayEcho && trackInfo.userLoved != ratingBool || !trackInfo.userLovedMayEcho) {
                Logger.d { "ratingEvent=$ratingBool" }
                Stuff.appScope.launch(Dispatchers.IO) {
                    val linkRatingToLoved =
                        VariantStuff.billingRepository.licenseState.filterNot { it == LicenseState.UNKNOWN }
                            .first() == LicenseState.VALID
                                && PlatformStuff.mainPrefs.data.map { it.linkRatingToLoved }.first()
                    if (linkRatingToLoved) {
                        trackInfo.loved(userLoved = ratingBool, mayEcho = false)
                        val trackPlaying = trackInfo.toTrackPlayingEvent()
                        globalTrackEventFlow.emit(trackPlaying)

                        ScrobbleEverywhere.loveOrUnlove(
                            trackPlaying.scrobbleData,
                            love = ratingBool
                        )
                    }
                }
            }
        }

        open fun pause() {
            if (lastPlaybackState == CommonPlaybackState.Playing) {
                if (scrobbleQueue.has(trackInfo.lastScrobbleHash))
                    trackInfo.addTimePlayed()
                else
                    trackInfo.resetTimePlayed()
            }
            trackInfo.paused()

            scrobbleQueue.remove(trackInfo.lastScrobbleHash)
            PanoNotifications.removeNotificationByKey(trackInfo.notiKey)
            if (isMuted)
                unmute(clearMutedHash = false)

            releaseScrobbleLockIfHeldBy(key)

            DiscordRpc.paused(trackInfo.hash)
        }

        open fun stop() {
            DiscordRpc.paused(trackInfo.hash)
            CoverUploader.dequeue(key)
        }

        abstract fun love()
        abstract fun unlove()
        abstract fun skip()
        abstract fun onBeforeScrobble()
        fun onAlbumArt(artImage: SessionArtImage) {
            if (!trackInfo.artUrlState.url.isNullOrEmpty())
                return

            val metaHash = Objects.hash(artImage.metaHash(), trackInfo.hash)
            if (metaHash == trackInfo.localAlbumArtMetaHash)
                return

            Stuff.appScope.launch(Dispatchers.IO) {
                val contentHash = artImage.contentHash()
                trackInfo.putLocalAlbumArtHash(metaHash, contentHash)
                CoverUploader.enqueue(key, artImage, contentHash)
            }
        }
    }

    companion object {
        private const val START_POS_LIMIT = 1500L

        // how long a newly-arriving session is given to find out whether the
        // current lock holder is just lingering through a state-update lag
        // (transition overlap) vs. genuinely still playing (real concurrency)
        private const val SCROBBLE_LOCK_GRACE_S = 8
    }
}
