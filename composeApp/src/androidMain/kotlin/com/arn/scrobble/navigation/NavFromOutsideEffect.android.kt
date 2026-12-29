package com.arn.scrobble.navigation

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.util.Consumer
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff.collectAsStateWithInitialValue

@Composable
actual fun NavFromOutsideEffect(
    onNavigate: (PanoRoute) -> Unit,
    isAndroidDialogActivity: Boolean,
) {
    val activity = LocalActivity.current as? ComponentActivity
    val activityRestored = LocalActivityRestoredFlag.current
    val currentUser by PlatformStuff.mainPrefs.data.collectAsStateWithInitialValue { it.currentAccount?.user }

    DisposableEffect(Unit) {
        val consumer = Consumer<Intent> {
            val route = if (isAndroidDialogActivity)
                DeepLinkUtils.parseDialogDeepLink(it, currentUser)
            else
                DeepLinkUtils.parseDeepLink(it)

            if (route != null)
                onNavigate(route)
        }

        activity?.intent?.let {
            if (!activityRestored)
                consumer.accept(it)
        }

        activity?.addOnNewIntentListener(consumer)

        onDispose {
            activity?.removeOnNewIntentListener(consumer)
        }
    }
}