package com.arn.scrobble.api.lastfm

import com.arn.scrobble.api.cache.ExpirationPolicy
import com.arn.scrobble.utils.Stuff
import io.ktor.http.Url
import io.ktor.http.encodedPath
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.concurrent.TimeUnit

class DefaultExpirationPolicy : ExpirationPolicy {

    private val ONE_WEEK = TimeUnit.DAYS.toMillis(7)
    private val THREE_MINUTES = TimeUnit.MINUTES.toMillis(3)
    private val ONE_MONTH = TimeUnit.DAYS.toMillis(30)
    private val ONE_YEAR = TimeUnit.DAYS.toMillis(365)

    private val lastFmHost = Stuff.LASTFM_API_ROOT.toHttpUrl().host
    private val libreFmHost = Stuff.LIBREFM_API_ROOT.toHttpUrl().host
    private val sonosphereHost = Sonosphere.API_ROOT.toHttpUrl().host
    private val listenBrainzHost = Stuff.LISTENBRAINZ_API_ROOT.toHttpUrl().host
    private val spotifyApiHost = "api.spotify.com"
    private val deezerApiHost = "api.deezer.com"

    override fun getExpirationTime(url: Url): Long {
        return when (url.host) {
            lastFmHost, libreFmHost -> forLastFm(url)
            sonosphereHost -> if (url.encodedPath == "/2.0/") forLastFm(url) else -1
            listenBrainzHost -> forListenBrainz(url)
            spotifyApiHost -> forSpotify(url)
            deezerApiHost -> forDeezer(url)
            else -> -1
        }
    }

    private fun forLastFm(url: Url): Long {
        val method = url.parameters["method"]?.lowercase()
        val username = url.parameters["username"]
        val page = url.parameters["page"]
        if (method == null || page != null && page != "1") {
            // cache only the first page
            return -1
        }

        return when (method) {
            "artist.getsimilar",
            "tag.getsimilar",
            "geo.gettopartists",
            "geo.gettoptracks",
            "tag.gettopalbums",
            "tag.gettopartists",
            "tag.gettoptags",
            "tag.gettoptracks",
            "user.gettoptags",
            "user.getlovedtracks",
            "user.getrecenttracks",
            "user.getfriends",
            "track.getsimilar",
            "artist.gettopalbums",
            "artist.gettoptracks" -> ONE_WEEK

            "track.getinfo",
            "album.getinfo",
            "artist.getinfo" -> {
                if (username != null)
                    THREE_MINUTES
                else
                    ONE_MONTH
            }

            "track.gettoptags",
            "album.gettoptags",
            "artist.gettoptags" -> ONE_MONTH

            "user.gettopalbums",
            "user.gettopartists",
            "user.gettoptracks",
            "user.getweeklyalbumchart",
            "user.getweeklyartistchart",
            "user.getweeklytrackchart",
            "user.getweeklychartlist" -> THREE_MINUTES

            else -> -1
        }
    }

    private fun forListenBrainz(url: Url): Long {
        return when (url.segments.lastOrNull()) {
            "playing-now",
            "listens",
            "following",
            "get-feedback",
                -> ONE_WEEK

            "artists",
            "releases",
            "recordings",
                -> THREE_MINUTES

            else -> -1
        }
    }

    private fun forSpotify(url: Url) = when {
        url.segments.last() == "search" -> ONE_MONTH
        url.segments[url.segments.size - 2] == "artists" -> ONE_MONTH // artist images can change
        url.segments[url.segments.size - 2] == "albums" -> ONE_YEAR // album arts usually don't change
        else -> -1
    }

    private fun forDeezer(url: Url) = when (url.segments[url.segments.size - 2]) {
        "search" -> ONE_MONTH
        "artist" -> ONE_MONTH // artist images can change
        "album" -> ONE_YEAR // album arts usually don't change
        else -> -1
    }
}
