package com.arn.scrobble.api.lastfm

import androidx.annotation.Keep
import androidx.room3.ColumnInfo
import androidx.room3.ColumnTypeConverters
import com.arn.scrobble.api.listenbrainz.ListenBrainzMbidResolver
import com.arn.scrobble.db.StringMapTypeConverter
import kotlinx.serialization.Serializable

internal const val FULL_ARTIST_CREDIT_TAG = "com.arn.scrobble.full_artist_credit"

@Keep
@Serializable
data class ScrobbleData(
    val artist: String,
    val track: String,
    val album: String?,
    val timestamp: Long,
    val trackNumber: Int? = null,
    val albumArtist: String?,
    val duration: Long?,
    val appId: String?,

    @ColumnInfo(defaultValue = "")
    @field:ColumnTypeConverters(StringMapTypeConverter::class)
    val extraTags: Map<String, String> = emptyMap(),
) {
    fun safeDuration() = duration?.takeIf { it in (30_000..3600_000) }

    fun toTrack() = Track(
        name = track,
        artist = Artist(artist),
        date = timestamp,
        album = album?.ifEmpty { null }
            ?.let { Album(album, Artist(albumArtist.orEmpty().ifEmpty { artist })) },
        duration = duration,
    )

    fun trimmed() = copy(
        artist = artist.trim(),
        track = track.trim(),
        album = album?.trim()?.ifEmpty { null },
        albumArtist = albumArtist?.trim()?.ifEmpty { null },
    )

    companion object {
        fun fromTrack(track: Track) = ScrobbleData(
            artist = track.artist.name,
            track = track.name,
            album = track.album?.name,
            timestamp = track.date ?: (System.currentTimeMillis() / 1000),
            albumArtist = track.album?.artist?.name,
            duration = track.duration,
            appId = null,
            extraTags = buildMap {
                track.mbid?.let { put(ListenBrainzMbidResolver.MUSICBRAINZ_TRACKID, it) }
                track.msid?.let { put(ListenBrainzMbidResolver.RECORDING_MSID, it) }
            }
        )
    }
}
