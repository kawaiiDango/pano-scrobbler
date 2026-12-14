package com.arn.scrobble.pref

import com.arn.scrobble.PanoNativeComponents
import com.arn.scrobble.ui.PanoSnackbarVisuals
import com.arn.scrobble.ui.TouchDragHook
import com.arn.scrobble.utils.DesktopStuff
import com.arn.scrobble.utils.Stuff
import org.jetbrains.compose.resources.stringResource
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.add_to_app_launcher
import pano_scrobbler.composeapp.generated.resources.deezer
import pano_scrobbler.composeapp.generated.resources.disable
import pano_scrobbler.composeapp.generated.resources.done
import pano_scrobbler.composeapp.generated.resources.enable
import pano_scrobbler.composeapp.generated.resources.linux_install_icons
import pano_scrobbler.composeapp.generated.resources.pref_fetch_missing_album
import pano_scrobbler.composeapp.generated.resources.run_on_start
import pano_scrobbler.composeapp.generated.resources.touchscreen_mode
import pano_scrobbler.composeapp.generated.resources.when_using

actual object PlatformSpecificPrefs {
    actual fun prefQuickSettings(filteredItem: FilteredItem, scrobblerEnabled: Boolean) {
        // no-op
    }

    actual fun prefChartsWidget(filteredItem: FilteredItem) {
        // no-op
    }

    actual fun prefNotifications(filteredItem: FilteredItem) {
        // no-op
    }

    actual fun prefPersistentNotification(filteredItem: FilteredItem, notiPersistent: Boolean) {
    }

    actual fun prefAutostart(filteredItem: FilteredItem) {
        // only implemented for Linux
        if (DesktopStuff.IS_LINUX) {
            filteredItem("startup_autostart", Res.string.run_on_start, null) { title ->
                val doneString = stringResource(Res.string.done)

                DropdownPref(
                    text = title,
                    selectedValue = null,
                    values = listOf(true, false),
                    toLabel = {
                        if (it)
                            stringResource(Res.string.enable)
                        else
                            stringResource(Res.string.disable)
                    },
                    copyToSave = {
                        PanoNativeComponents.autoStartLinux(it)
                        val snackbarData = PanoSnackbarVisuals(doneString)
                        Stuff.globalSnackbarFlow.tryEmit(snackbarData)

                        this
                    }
                )
            }
        }
    }

    actual fun prefAddToAppLauncher(filteredItem: FilteredItem) {
        // only implemented for Linux AppImage
        if (DesktopStuff.IS_LINUX && System.getenv("APPIMAGE") != null) {
            filteredItem(
                "app_launcher",
                Res.string.add_to_app_launcher,
                null
            ) { title ->
                val doneString = stringResource(Res.string.done)
                TextPref(
                    text = title,
                    summary = stringResource(Res.string.linux_install_icons),
                    onClick = {
                        DesktopStuff.addAppImageToAppLauncher()
                        val snackbarData = PanoSnackbarVisuals(doneString)
                        Stuff.globalSnackbarFlow.tryEmit(snackbarData)
                    }
                )
            }
        }
    }

    actual fun prefDeezerApi(filteredItem: FilteredItem, enabled: Boolean) {
        if (DesktopStuff.IS_WINDOWS) {
            filteredItem(
                "deezer",
                Res.string.pref_fetch_missing_album,
                Res.string.deezer
            ) { title ->
                SwitchPref(
                    text = title,
                    summary = stringResource(
                        Res.string.when_using,
                        stringResource(Res.string.deezer)
                    ),
                    value = enabled,
                    copyToSave = { copy(deezerApi = it) }
                )
            }
        }
    }

    actual fun onPrefScrobblerToggled(
        scrobblerEnabled: Boolean,
    ) {
    }

    actual fun prefDesktopTouch(filteredItem: FilteredItem, enabled: Boolean) {
        filteredItem("touch_mode", Res.string.touchscreen_mode, null) { title ->
            SwitchPref(
                text = title,
                value = enabled,
                copyToSave = {
                    TouchDragHook.touchMode = it
                    copy(desktopTouchMode = it)
                }
            )
        }
    }
}