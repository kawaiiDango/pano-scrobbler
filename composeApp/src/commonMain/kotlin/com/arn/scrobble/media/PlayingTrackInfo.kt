package com.arn.scrobble.media

import com.arn.scrobble.api.lastfm.FULL_ARTIST_CREDIT_TAG
import com.arn.scrobble.api.lastfm.ScrobbleData
import com.arn.scrobble.api.listenbrainz.ListenBrainzMbidResolver
import com.arn.scrobble.utils.MetadataUtils
import com.arn.scrobble.utils.PlatformStuff
import kotlinx.serialization.Serializable
import java.util.Objects
import kotlin.math.abs

class PlayingTrackInfo(
    val appId: String, // normalized app id
    val notiKey: String,
    cachedTrackInfo: PlayingTrackInfo?,
) {
    enum class ScrobbledState {
        NONE,
        PREPARED,
        PREPROCESSED,
        ADDITIONAL_METADATA_FETCHED,
        NOW_PLAYING_SUBMITTED,
        SCROBBLE_SUBMITTED,
        CANCELLED,
    }

    @JvmInline
    @Serializable
    value class ArtUrlState(private val _url: String?) {
        val url: String?
            get() = _url

        companion object {
            val None = ArtUrlState(null)
        }
    }

    var title: String = ""
        private set
    var origTitle: String = ""
        private set

    var album: String = ""
        private set

    var origAlbum: String = ""
        private set

    var artist: String = ""
        private set
    var origArtist: String = ""
        private set

    var albumArtist: String = ""
        private set
    var origAlbumArtist: String = ""
        private set

    var trackNumber: Int = 0
        private set

    // https URLs only
    var artUrlState: ArtUrlState = ArtUrlState.None
        private set

    var normalizedUrlHost: String? = null
        private set

    var durationMillis: Long = 0
        private set

    private val extraTags: MutableMap<String, String> = mutableMapOf()

    var hash: Int = 0
        private set

    var localAlbumArtMetaHash: Int = 0
        private set

    var localAlbumArtHash: Long = 0
        private set

    var isPlaying: Boolean = false
        private set

    var userLoved: Boolean = false
        private set

    var userLovedMayEcho: Boolean = false
        private set

    // cached values
    private var timelineStartTime: Long = cachedTrackInfo?.timelineStartTime ?: 0L
    var playStartTime: Long = cachedTrackInfo?.playStartTime ?: 0L
        private set

    // baseline for timePlayed; unlike playStartTime, advances on every resume,
    // so pause gaps don't count as played time
    private var segmentStartTime: Long = cachedTrackInfo?.segmentStartTime ?: 0L
    var scrobbledState: ScrobbledState = cachedTrackInfo?.scrobbledState ?: ScrobbledState.NONE
        private set
    var timePlayed: Long = cachedTrackInfo?.timePlayed ?: 0L
        private set
    var lastScrobbleHash: Int = cachedTrackInfo?.lastScrobbleHash ?: 0
        private set

    val sessionStartTime = PlatformStuff.monotonicTimeMs()

    fun putOriginals(
        artist: String,
        title: String,
        album: String,
        albumArtist: String,
        trackNumber: Int,
        durationMillis: Long,
        normalizedUrlHost: String?,
        extraTags: Map<String, String>,
        setPlayStartTime: Boolean = true,
    ) {
        val prevHash = hash

        origArtist = artist
        this.artist = artist
        origTitle = title
        this.title = title
        origAlbum = album
        this.album = album
        origAlbumArtist = albumArtist
        this.albumArtist = albumArtist
        this.trackNumber = trackNumber

        this.durationMillis = durationMillis
        hash = Objects.hash(albumArtist, artist, album, title, appId, notiKey)
        this.normalizedUrlHost = normalizedUrlHost

        if (prevHash != hash) { // don't clear cover art for repeats
            artUrlState = ArtUrlState.None
            localAlbumArtHash = 0
            localAlbumArtMetaHash = 0
        }

        this.extraTags.clear()
        this.extraTags.putAll(extraTags)

        if (setPlayStartTime) {
            timePlayed = 0L
            playStartTime = if (isPlaying) System.currentTimeMillis() else 0L
            segmentStartTime = playStartTime
        }

        // if a radio station session disappears and reappears, don't count that as a repeat
        if (prevHash != 0 || durationMillis > 0 || hash != lastScrobbleHash && lastScrobbleHash != 0) {
            scrobbledState = ScrobbledState.NONE
        }
    }


    fun setArtUrl(artUrl: String?) {
        this.artUrlState = ArtUrlState(artUrl)
    }

    // this is only done for desktop
    fun setTimelineStartTime(seekPosition: Long): Boolean {
        if (seekPosition == -1L)
            return false

        if (durationMillis <= 0) {
            if (timelineStartTime != 0L) {
                timelineStartTime = 0L
                return true
            }
            return false
        }

        val startTime = System.currentTimeMillis() - seekPosition

        // only change if delta is significant
        if (abs(timelineStartTime - startTime) > 1000) {
            timelineStartTime = startTime
            return true
        }

        return false
    }

    fun prepareForScrobbling() {
        lastScrobbleHash = hash

        if (scrobbledState < ScrobbledState.PREPROCESSED) {
            artist = MetadataUtils.sanitizeArtist(origArtist)
            album = MetadataUtils.sanitizeAlbum(origAlbum)
            albumArtist = MetadataUtils.sanitizeAlbumArtist(origAlbumArtist)
            userLoved = false
            userLovedMayEcho = false
            scrobbledState = ScrobbledState.PREPARED
        }

        isPlaying = true

        if (playStartTime <= 0L)
            playStartTime = System.currentTimeMillis()
        if (segmentStartTime <= 0L)
            segmentStartTime = System.currentTimeMillis()
    }

    fun loved(userLoved: Boolean, mayEcho: Boolean) {
        this.userLoved = userLoved
        this.userLovedMayEcho = mayEcho
    }

    fun resetTimePlayed() {
        timePlayed = 0L
        playStartTime = System.currentTimeMillis()
        segmentStartTime = playStartTime
    }

    fun resetMetadata() {
        putOriginals(
            artist = origArtist,
            title = origTitle,
            album = origAlbum,
            albumArtist = origAlbumArtist,
            trackNumber = trackNumber,
            durationMillis = durationMillis,
            normalizedUrlHost = normalizedUrlHost,
            extraTags = extraTags,
        )
    }

    fun addTimePlayed() {
        if (segmentStartTime > 0L)
            timePlayed += System.currentTimeMillis() - segmentStartTime
        segmentStartTime = 0L
    }

    fun paused() {
        isPlaying = false
    }

    fun resumed() {
        isPlaying = true
        if (playStartTime <= 0L)
            playStartTime = System.currentTimeMillis()
        if (segmentStartTime <= 0L)
            segmentStartTime = System.currentTimeMillis()
    }

    fun toScrobbleData(useOriginals: Boolean) = ScrobbleData(
        track = if (useOriginals) origTitle else title,
        artist = if (useOriginals) origArtist else artist,
        album = (if (useOriginals) origAlbum else album).ifEmpty { null },
        albumArtist = (if (useOriginals) origAlbumArtist else albumArtist).ifEmpty { null },
        timestamp = playStartTime,
        duration = durationMillis.takeIf { it > 0 },
        appId = appId,
        extraTags = extraTags.let {
            if (useOriginals)
                it.filterKeys { it != FULL_ARTIST_CREDIT_TAG && it != ListenBrainzMbidResolver.RECORDING_MSID }
            else
                it
        },
    )

    fun toTrackPlayingEvent() = PlayingTrackNotifyEvent.TrackPlaying(
        notiKey = notiKey,
        scrobbleData = toScrobbleData(false),
        origScrobbleData = toScrobbleData(true),
        hash = hash,
        localAlbumArtHash = localAlbumArtHash,
        nowPlaying = scrobbledState < ScrobbledState.SCROBBLE_SUBMITTED,
        userLoved = userLoved,
        artUrlState = artUrlState,
        timelineStartTime = timelineStartTime,
        preprocessed = scrobbledState >= ScrobbledState.PREPROCESSED,
    )

    fun putPreprocessedData(
        sd: ScrobbleData,
        loved: Boolean,
        additionalMetadataFetched: Boolean
    ) {
        title = sd.track
        album = sd.album.orEmpty()
        artist = sd.artist
        sd.extraTags[FULL_ARTIST_CREDIT_TAG]?.let { extraTags[FULL_ARTIST_CREDIT_TAG] = it }
        albumArtist = sd.albumArtist.orEmpty()
        userLoved = loved
        userLovedMayEcho = false

        scrobbledState = if (additionalMetadataFetched)
            ScrobbledState.ADDITIONAL_METADATA_FETCHED
        else
            ScrobbledState.PREPROCESSED
    }

    fun putLocalAlbumArtHash(metaHash: Int, contentHash: Long) {
        localAlbumArtMetaHash = metaHash
        localAlbumArtHash = contentHash
    }

    fun nowPlayingSubmitted(msid: String?) {
        scrobbledState = ScrobbledState.NOW_PLAYING_SUBMITTED
        if (msid != null)
            extraTags[ListenBrainzMbidResolver.RECORDING_MSID] = msid
    }

    fun scrobbled() {
        scrobbledState = ScrobbledState.SCROBBLE_SUBMITTED
    }

    fun cancelled() {
        scrobbledState = ScrobbledState.CANCELLED
    }

    override fun toString(): String {
        return "PlayingTrackInfo(appId='$appId', notiKey='$notiKey', title='$title', origTitle='$origTitle', album='$album', origAlbum='$origAlbum', artist='$artist', origArtist='$origArtist', albumArtist='$albumArtist', origAlbumArtist='$origAlbumArtist', trackNumber=$trackNumber, artUrl=$artUrlState, normalizedUrlHost=$normalizedUrlHost, durationMillis=$durationMillis, hash=${hash.toHexString()}, isPlaying=$isPlaying, userLoved=$userLoved, userLovedMayEcho=$userLovedMayEcho, timelineStartTime=$timelineStartTime, playStartTime=$playStartTime, scrobbledState=$scrobbledState, timePlayed=$timePlayed, lastScrobbleHash=${lastScrobbleHash.toHexString()})"
    }
}
