package com.arn.scrobble.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.UserAccountTemp
import com.arn.scrobble.api.lastfm.LastFm
import com.arn.scrobble.api.lastfm.Sonosphere
import com.arn.scrobble.api.pleroma.Pleroma
import com.arn.scrobble.api.pleroma.PleromaOauthClientCreds
import com.arn.scrobble.pref.MainPrefs
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.redactedMessage
import io.ktor.http.Cookie
import io.ktor.http.CookieEncoding
import io.ktor.http.Url
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch


class WebViewVM(
    private val userAccountTemp: UserAccountTemp?,
    private val pleromaCreds: PleromaOauthClientCreds?,
    initialUrl: String,
) : ViewModel() {
    val loginState = MutableStateFlow<WebViewLoginState>(WebViewLoginState.None)
    val callbackUrlAndCookies =
        MutableSharedFlow<Pair<String, Map<String, String>>>(extraBufferCapacity = 1)

    private val sonosphereState = if (userAccountTemp?.type == AccountType.SONOSPHERE)
        Url(initialUrl).parameters["cb"]?.let { Url(it).parameters["state"] }
    else
        null
    val callbackUrlPrefix = if (userAccountTemp?.type == AccountType.SONOSPHERE)
        Sonosphere.CALLBACK_URL_PREFIX
    else
        null

    private var tunnel: Socks5ProxyTunnel? = null
    val tunnelPort: Int?
        get() = tunnel?.localPort

    init {
        platformInit()

        if (userAccountTemp != null) {
            viewModelScope.launch {
                callbackUrlAndCookies.collect { (urlString, cookies) ->
                    if (callbackUrlPrefix != null) {
                        if (loginState.value != WebViewLoginState.None) return@collect
                        val token = Sonosphere.webAuthToken(urlString, sonosphereState) ?: return@collect
                        loginState.value = WebViewLoginState.Processing
                        platformClear()
                        loginFinished(LastFm.authAndGetSession(userAccountTemp.copy(authKey = token)))
                        return@collect
                    }

                    val url = Url(urlString)
                    val path = url.segments.lastOrNull() ?: return@collect
                    if (url.protocol.name != Stuff.DEEPLINK_SCHEME) return@collect

                    when (path) {
                        "lastfm" -> {
                            val token = url.parameters["token"] ?: return@collect
                            val httpUrl = Url(Stuff.LASTFM_URL)
                            val cookieObjs = cookies.mapNotNull { (name, value) ->
                                if (name.isNotBlank() && value.isNotBlank()) {
                                    Cookie(
                                        name,
                                        value,
                                        CookieEncoding.RAW,
                                        domain = httpUrl.host,
                                        path = "/",
                                        expires = GMTDate(System.currentTimeMillis() + 1000L * 60 * 60 * 24 * 30 * 11),
                                        secure = true,
                                    )
                                } else null
                            }

                            launch {
                                LastFm.authAndGetSession(
                                    userAccountTemp.copy(authKey = token),
                                    cookieObjs
                                ).let {
                                    loginFinished(it)
                                }
                            }
                        }

                        "librefm" -> {
                            val token = url.parameters["token"] ?: return@collect

                            launch {
                                LastFm.authAndGetSession(
                                    userAccountTemp.copy(authKey = token),
                                ).let { loginFinished(it) }
                            }
                        }

                        "pleroma" -> {
                            val token = url.parameters["code"] ?: return@collect
                            launch {
                                Pleroma.authAndGetSession(
                                    userAccountTemp.copy(authKey = token),
                                    pleromaCreds!!
                                ).let { loginFinished(it) }

                            }
                        }

                        else -> return@collect
                    }
                    platformClear()
                    loginState.value = WebViewLoginState.Processing
                }
            }
        }
    }

    private fun loginFinished(result: Result<*>) {
        loginState.value =
            if (result.isSuccess)
                WebViewLoginState.Success
            else
                WebViewLoginState.Failed(
                    result.exceptionOrNull()?.redactedMessage ?: "Unknown error"
                )
    }

    fun webViewHelp() {
        loginState.value = WebViewLoginState.Unavailable
    }

    fun startProxyRelay(
        upstreamProxy: MainPrefs.ProxyPrefs,
    ): Int {
        tunnel?.close()

        // Need the local tunnel to strip auth
        val t = Socks5ProxyTunnel(
            upstreamHost = upstreamProxy.host,
            upstreamPort = upstreamProxy.port,
            username = upstreamProxy.user,
            password = upstreamProxy.pass,
            scope = viewModelScope,
        )
        val localPort = t.start()
        tunnel = t

        return localPort
    }

    override fun onCleared() {
        tunnel?.close()
        tunnel = null

        // clear cookies
        platformClear()
    }
}

expect fun WebViewVM.platformInit()

expect fun WebViewVM.platformClear()
