package com.arn.scrobble.api.lastfm

import com.arn.scrobble.api.UserAccountSerializable
import com.arn.scrobble.api.cache.CacheStrategy
import com.arn.scrobble.charts.TimePeriod
import io.ktor.http.Url

class Sonosphere(userAccount: UserAccountSerializable) : LastFm(userAccount) {
    override val apiKey = API_KEY
    override val apiSecret = API_KEY

    override suspend fun delete(track: Track): Result<Unit> =
        Result.failure(UnsupportedOperationException("Sonosphere does not support deleting scrobbles with this API"))

    override suspend fun getCharts(
        type: Int,
        timePeriod: TimePeriod,
        page: Int,
        username: String,
        cacheStrategy: CacheStrategy,
        limit: Int,
    ): Result<PageResult<out MusicEntry>> =
        if (timePeriod.lastfmPeriod == null)
            Result.success(createEmptyPageResult())
        else
            super.getCharts(type, timePeriod, page, username, cacheStrategy, limit)

    companion object {
        const val SITE_URL = "https://sonosphere.fm"
        const val API_ROOT = "$SITE_URL/2.0/"
        const val CALLBACK_URL = "$SITE_URL/help"
        const val CALLBACK_URL_PREFIX = "$CALLBACK_URL?"

        // Sonosphere's built-in Pano Scrobbler application uses the same key and secret.
        const val API_KEY = "panoScrobbler"

        internal fun webAuthToken(url: String, expectedState: String?): String? {
            if (expectedState == null || !url.startsWith(CALLBACK_URL_PREFIX)) return null
            val parameters = Url(url).parameters
            if (parameters["state"] != expectedState) return null
            return parameters["token"]?.takeIf { it.isNotBlank() }
        }
    }
}
