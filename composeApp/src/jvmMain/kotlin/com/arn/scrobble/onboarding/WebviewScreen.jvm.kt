package com.arn.scrobble.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.arn.scrobble.DesktopWebView
import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.api.UserAccountTemp
import com.arn.scrobble.api.lastfm.Sonosphere
import com.arn.scrobble.api.pleroma.PleromaOauthClientCreds
import com.arn.scrobble.icons.HelpAutoMirrored
import com.arn.scrobble.icons.Icons
import com.arn.scrobble.navigation.PanoRoute
import com.arn.scrobble.pref.MainPrefs
import com.arn.scrobble.ui.ButtonWithIcon
import com.arn.scrobble.utils.DesktopStuff
import com.arn.scrobble.utils.Stuff
import okhttp3.HttpUrl
import org.jetbrains.compose.resources.stringResource
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.help
import pano_scrobbler.composeapp.generated.resources.login_in_browser

@Composable
actual fun WebViewScreen(
    initialUrl: String,
    onSetTitle: (String) -> Unit,
    onBack: () -> Unit,
    onNavigate: (PanoRoute) -> Unit,
    modifier: Modifier,
    userAccountTemp: UserAccountTemp?,
    pleromaOauthClientCreds: PleromaOauthClientCreds?,
    viewModel: WebViewVM,
) {
    val title = stringResource(Res.string.login_in_browser)
    var statusText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        onSetTitle(title)

        if (DesktopWebView.inited) {
            val proxy = Requesters.proxy.value

            val (proxyHostField, proxyPort) = when {
                proxy.type != MainPrefs.ProxyPrefs.Type.SYSTEM && !proxy.hasAuth ->
                    proxy.host to proxy.port

                proxy.type == MainPrefs.ProxyPrefs.Type.HTTP && DesktopStuff.IS_WINDOWS ->
                    proxy.host to proxy.port

                // GTK4 webview supports auth
                proxy.type != MainPrefs.ProxyPrefs.Type.SYSTEM && proxy.hasAuth && DesktopStuff.IS_LINUX -> {
                    val url = HttpUrl.Builder()
                        .scheme("http")
                        .host(proxy.host)
                        .username(proxy.user)
                        .password(proxy.pass)
                        .build()

                    "${url.encodedUsername}:${url.encodedPassword}@${proxy.host}" to proxy.port
                }

                proxy.type == MainPrefs.ProxyPrefs.Type.SOCKS5 && proxy.hasAuth && viewModel.tunnelPort != null ->
                    "127.0.0.1" to viewModel.tunnelPort!!

                else ->
                    "" to 0
            }

            DesktopWebView.launchWebView(
                initialUrl,
                viewModel.callbackUrlPrefix ?: Stuff.DEEPLINK_SCHEME,
                if (userAccountTemp?.type == AccountType.SONOSPHERE)
                    Sonosphere.SITE_URL
                else
                    Stuff.LASTFM_URL,
                DesktopStuff.webViewDir.absolutePath,
                proxy.type.ordinal,
                proxyHostField,
                proxyPort
            )
        }

        viewModel.loginState.collect { loginState ->
            handleWebViewStatus(
                loginState,
                onNavigate = onNavigate,
                onSetStatusText = { statusText = it },
                onBack = onBack,
            )
        }
    }

    Column(
        modifier = modifier
    ) {
        ButtonWithIcon(
            onClick = {
                viewModel.webViewHelp()
            },
            icon = Icons.HelpAutoMirrored,
            text = stringResource(Res.string.help),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
        )

        SelectionContainer {
            Text(text = statusText)
        }
    }
}
