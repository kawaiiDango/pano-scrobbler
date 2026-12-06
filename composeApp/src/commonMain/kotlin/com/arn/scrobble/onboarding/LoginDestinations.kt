package com.arn.scrobble.onboarding

import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.api.UserAccountTemp
import com.arn.scrobble.api.lastfm.Sonosphere
import com.arn.scrobble.navigation.PanoRoute
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import io.ktor.http.URLBuilder
import io.ktor.http.set
import java.util.UUID

object LoginDestinations {
    fun route(accountType: AccountType): PanoRoute = when (accountType) {
        AccountType.LASTFM -> {
            val userAccountTemp = UserAccountTemp(
                AccountType.LASTFM,
                "",
            )

            if (!PlatformStuff.isTv) {

                val urlBuilder = URLBuilder("https://www.last.fm/api/auth")
                urlBuilder.set {
                    parameters.append("api_key", Requesters.lastfmUnauthedRequester.apiKey)
                    parameters.append("cb", "${Stuff.DEEPLINK_SCHEME}://auth/lastfm")
                }

                PanoRoute.WebView(
                    url = urlBuilder.buildString(),
                    userAccountTemp = userAccountTemp
                )
            } else {
                PanoRoute.OobLastfmLibreFmAuth(
                    userAccountTemp = userAccountTemp,
                )
            }
        }

        AccountType.SONOSPHERE -> {
            val callback = URLBuilder(Sonosphere.CALLBACK_URL).apply {
                parameters.append("state", UUID.randomUUID().toString())
            }.buildString()
            val authUrl = URLBuilder("${Sonosphere.SITE_URL}/api/auth").apply {
                parameters.append("api_key", Sonosphere.API_KEY)
                parameters.append("cb", callback)
            }.buildString()

            PanoRoute.WebView(
                url = authUrl,
                userAccountTemp = UserAccountTemp(AccountType.SONOSPHERE, "", Sonosphere.API_ROOT),
            )
        }

        AccountType.LIBREFM -> {
            val userAccountTemp = UserAccountTemp(
                AccountType.LIBREFM,
                "",
                Stuff.LIBREFM_API_ROOT
            )

            PanoRoute.OobLastfmLibreFmAuth(
                userAccountTemp = userAccountTemp,
            )
        }

        AccountType.GNUFM -> PanoRoute.LoginGnufm
        AccountType.LISTENBRAINZ -> PanoRoute.LoginListenBrainz
        AccountType.CUSTOM_LISTENBRAINZ -> PanoRoute.LoginCustomListenBrainz(1)
        AccountType.CUSTOM_LISTENBRAINZ_2 -> PanoRoute.LoginCustomListenBrainz(2)
        AccountType.CUSTOM_LISTENBRAINZ_3 -> PanoRoute.LoginCustomListenBrainz(3)
        AccountType.PLEROMA -> PanoRoute.LoginPleroma
        AccountType.FILE -> PanoRoute.LoginFile
        AccountType.TEALFM -> PanoRoute.LoginTeal
    }
}
