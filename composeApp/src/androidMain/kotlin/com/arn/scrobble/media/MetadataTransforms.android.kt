package com.arn.scrobble.media

import android.media.MediaMetadata
import android.media.Rating
import androidx.core.net.toUri
import com.arn.scrobble.api.listenbrainz.ListenBrainzMbidResolver
import com.arn.scrobble.utils.MetadataUtils
import com.arn.scrobble.utils.Stuff

actual typealias PlatformMediaMetadata = MediaMetadata

actual fun transformMediaMetadata(
    trackInfo: PlayingTrackInfo,
    metadata: PlatformMediaMetadata,
): Pair<MetadataInfo, Boolean> {
    var albumArtist = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.trim() ?: ""
    // do not scrobble empty artists, ads will get scrobbled
    var artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim() ?: ""
    var album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim() ?: ""
    var title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim() ?: ""
    val trackNumber = metadata.getLong(MediaMetadata.METADATA_KEY_TRACK_NUMBER).toInt()
    val userRating = metadata.getRating(MediaMetadata.METADATA_KEY_USER_RATING)
    // only remote images, used for the Discord Rich Presence
    val artUrl = arrayOf(
        SPOTIFY_ART_HTTPS_URI,
        MediaMetadata.METADATA_KEY_ART_URI,
        MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
        MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
    ).firstNotNullOfOrNull { key ->
        metadata.getString(key)?.trim()?.let(::toRemoteImageUrl)
    }
    var durationMillis = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
    if (durationMillis < -1 || trackInfo.appId in Stuff.IGNORE_DURATION)
        durationMillis = -1

    val extraTags = mutableMapOf<String, String>()

    metadata.keySet()
        .filter {
            it in ListenBrainzMbidResolver.MUSICBRAINZ_KEY_SET
        }
        .forEach { key ->
            metadata.getString(key)?.ifEmpty { null }?.let { value ->
                extraTags[key] = value
            }
        }

//    metadata.getLong(Stuff.METADATA_KEY_YOUTUBE_WIDTH).takeIf { it != 0L }
//        ?.let { extrasMap[Stuff.METADATA_KEY_YOUTUBE_WIDTH] = it.toString() }
//
//    metadata.getLong(Stuff.METADATA_KEY_YOUTUBE_HEIGHT).takeIf { it != 0L }
//        ?.let { extrasMap[Stuff.METADATA_KEY_YOUTUBE_HEIGHT] = it.toString() }
//
//    metadata.getString(Stuff.METADATA_KEY_AM_ARTIST_ID)
//        ?.let { extrasMap[Stuff.METADATA_KEY_AM_ARTIST_ID] = it }


    when (trackInfo.appId) {
        Stuff.PACKAGE_PANDORA -> {
            artist = artist.replace("^Ofln - ".toRegex(), "")
            albumArtist = ""
        }

        Stuff.PACKAGE_PODCAST_ADDICT -> {
            if (albumArtist != "") {
                artist = albumArtist
                albumArtist = ""
            }
            val idx = artist.lastIndexOf(" • ")
            if (idx != -1)
                artist = artist.take(idx)
        }

        Stuff.PACKAGE_SONOS -> {
            metadata.getString(MediaMetadata.METADATA_KEY_COMPOSER)?.let {
                artist = it
                albumArtist = ""
            }
        }

        Stuff.PACKAGE_SONOS2 -> {
            // https://github.com/kawaiiDango/pano-scrobbler/issues/909

            val parts = artist.split(" • ")
            if (parts.size >= 2) {
                artist = parts[0]
                album = parts[1]
                albumArtist = ""
            }
        }

        Stuff.PACKAGE_DIFM -> {
            val extra = " - $album"
            if (artist.endsWith(extra))
                artist = artist.dropLast(extra.length)
            title = album
            album = ""
            albumArtist = ""
        }

        Stuff.PACKAGE_HUAWEI_MUSIC -> {
            val extra = " - $album"
            if (artist.endsWith(extra))
                artist = artist.dropLast(extra.length)
            albumArtist = ""
        }

        Stuff.PACKAGE_YANDEX_MUSIC -> {
            albumArtist = ""
        }

        Stuff.PACKAGE_SPOTIFY -> {
            // this is for removing "smart shuffle" etc
            val idx = artist.lastIndexOf(" • ")
            if (idx != -1)
                artist = artist.take(idx)
        }

        Stuff.PACKAGE_NINTENDO_MUSIC -> {
            if (artist.isEmpty())
                artist = Stuff.ARTIST_NINTENDO_MUSIC
        }

        Stuff.PACKAGE_APPLE_MUSIC_CLASSICAL -> {
            // Apple Music Classical puts the full name of the composer in the album artist tag
            if (albumArtist.isNotEmpty()) {
                artist = albumArtist
                albumArtist = ""
            }
        }

        /*
        Stuff.PACKAGE_APPLE_MUSIC -> {
            // https://developer.apple.com/documentation/applemusicapi/songs/attributes-data.dictionary
            //
            // com.apple.android.music.playback.metadata.SHOW_COMPOSER_AS_ARTIST becomes 1 in that case

            val isClassical =
                metadata.getLong("com.apple.android.music.playback.metadata.SHOW_COMPOSER_AS_ARTIST") == 1L

            if (isClassical) {
                val composer = metadata.getString(MediaMetadata.METADATA_KEY_COMPOSER)
                if (!composer.isNullOrEmpty()) {
                    artist = composer
                    albumArtist = ""
                }
            }
        }

         */
    }

    var ignoreScrobble = metadata.getLong(METADATA_KEY_ADVERTISEMENT) != 0L

    if (("|TelegramMediaSession" in trackInfo.notiKey || "|telegramAudioPlayer" in trackInfo.notiKey) &&
        MetadataUtils.isTgVoiceMessage(artist) &&
        artist == albumArtist &&
        album.isEmpty()
    ) {
        ignoreScrobble = true
    }

//    if (trackInfo.appId in Stuff.IGNORE_ARTIST_META)
//        trackInfo.artist = trackInfo.artist.substringBeforeLast(" - Topic")

    // auto generated artist channels usually have square videos
//    val canDoFallbackScrobble = trackInfo.ignoreOrigArtist && (
//            trackInfo.appId in Stuff.IGNORE_ARTIST_META_WITH_FALLBACK ||
//                    youtubeHeight > 0 && youtubeWidth > 0 && youtubeHeight == youtubeWidth
//            )

    val metadataInfo = MetadataInfo(
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        trackNumber = trackNumber,
        duration = durationMillis,
        artUrl = artUrl,
        normalizedUrlHost = null,
        userRating = userRating?.toFloat(),
        extraTags = extraTags
    )

    return metadataInfo to ignoreScrobble
}

/**
 * from bl4zee1g's fork
 * Accepts https urls, and unwraps content:// urls from image proxy providers
 * that carry the original location in the _HOST_ and _PROTOCOL_ query params,
 * like content://com.soundcloud.android.imageProvider/a/b.jpg?_HOST_=i1.sndcdn.com&_PROTOCOL_=https
 */

private fun toRemoteImageUrl(uriString: String): String? {
    if (uriString.startsWith("https://")) return uriString

    val uri = uriString.toUri()
    if (uri.scheme != "content") return null

    val host = uri.getQueryParameter("_HOST_")?.takeIf { it.isNotEmpty() } ?: return null
    if (uri.getQueryParameter("_PROTOCOL_") != "https") return null

    return "https://$host${uri.encodedPath.orEmpty()}"
}

private fun Rating.toFloat(): Float? {
    if (!isRated) return 0f

    return when (ratingStyle) {
        Rating.RATING_THUMB_UP_DOWN -> if (isThumbUp) 1f else 0f
        Rating.RATING_HEART -> if (hasHeart()) 1f else 0f

        // these can be -1 if unrated
        Rating.RATING_3_STARS -> starRating / 3f
        Rating.RATING_4_STARS -> starRating / 4f
        Rating.RATING_5_STARS -> starRating / 5f
        Rating.RATING_PERCENTAGE -> percentRating / 100f

        else -> null
    }
}

private const val METADATA_KEY_ADVERTISEMENT = "android.media.metadata.ADVERTISEMENT"
private const val SPOTIFY_ART_HTTPS_URI = "com.spotify.music.extra.ART_HTTPS_URI"
