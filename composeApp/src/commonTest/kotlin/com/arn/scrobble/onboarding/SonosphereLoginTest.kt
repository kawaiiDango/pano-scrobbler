package com.arn.scrobble.onboarding

import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.lastfm.Sonosphere
import com.arn.scrobble.navigation.PanoRoute
import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SonosphereLoginTest {
    @Test
    fun webLoginAcceptsOnlyTheCallbackForThisAttempt() {
        val route = assertIs<PanoRoute.WebView>(LoginDestinations.route(AccountType.SONOSPHERE))
        val authUrl = Url(route.url)
        val callback = assertNotNull(authUrl.parameters["cb"])
        val state = assertNotNull(Url(callback).parameters["state"])
        val otherRoute = assertIs<PanoRoute.WebView>(LoginDestinations.route(AccountType.SONOSPHERE))
        val otherCallback = assertNotNull(Url(otherRoute.url).parameters["cb"])

        assertEquals("sonosphere.fm", authUrl.host)
        assertEquals("panoScrobbler", authUrl.parameters["api_key"])
        assertNull(authUrl.parameters["token"])
        assertNotEquals(callback, otherCallback)
        assertEquals("approved-token", Sonosphere.webAuthToken("$callback&token=approved-token", state))
        assertNull(Sonosphere.webAuthToken("$otherCallback&token=approved-token", state))
        assertNull(Sonosphere.webAuthToken("$callback&token=", state))
        assertNull(Sonosphere.webAuthToken("https://example.com/help?state=$state&token=approved-token", state))
    }
}
