package com.arn.scrobble.discordrpc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arn.scrobble.BuildKonfig
import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.MetadataLookupEntity
import com.arn.scrobble.icons.Icons
import com.arn.scrobble.icons.ResetSettings
import com.arn.scrobble.pref.DropdownPref
import com.arn.scrobble.pref.MainPrefs
import com.arn.scrobble.pref.MultiSelectDropdownPref
import com.arn.scrobble.pref.PanoSecret
import com.arn.scrobble.pref.SliderPref
import com.arn.scrobble.pref.SwitchPref
import com.arn.scrobble.ui.HighlighterOutputTransformation
import com.arn.scrobble.ui.PanoOutlinedSecureTextField
import com.arn.scrobble.ui.PanoOutlinedTextField
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.Stuff.collectAsStateWithInitialValue
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.album_art
import pano_scrobbler.composeapp.generated.resources.album_art_now_playing_desc
import pano_scrobbler.composeapp.generated.resources.always_enabled
import pano_scrobbler.composeapp.generated.resources.api_url
import pano_scrobbler.composeapp.generated.resources.appwidget_show
import pano_scrobbler.composeapp.generated.resources.art_upload_desc
import pano_scrobbler.composeapp.generated.resources.art_upload_setup_needed
import pano_scrobbler.composeapp.generated.resources.available_placeholders
import pano_scrobbler.composeapp.generated.resources.button_url
import pano_scrobbler.composeapp.generated.resources.choose_an_app
import pano_scrobbler.composeapp.generated.resources.deezer
import pano_scrobbler.composeapp.generated.resources.discord_app_name
import pano_scrobbler.composeapp.generated.resources.discord_compact_view_line
import pano_scrobbler.composeapp.generated.resources.discord_rpc_album_art_sources
import pano_scrobbler.composeapp.generated.resources.discord_rpc_android_bug
import pano_scrobbler.composeapp.generated.resources.enable
import pano_scrobbler.composeapp.generated.resources.external_metadata
import pano_scrobbler.composeapp.generated.resources.hide
import pano_scrobbler.composeapp.generated.resources.is_turned_off
import pano_scrobbler.composeapp.generated.resources.lastfm
import pano_scrobbler.composeapp.generated.resources.lastfm_now_playing
import pano_scrobbler.composeapp.generated.resources.librefm
import pano_scrobbler.composeapp.generated.resources.line_n
import pano_scrobbler.composeapp.generated.resources.listenbrainz
import pano_scrobbler.composeapp.generated.resources.loved
import pano_scrobbler.composeapp.generated.resources.media_player
import pano_scrobbler.composeapp.generated.resources.media_player_art_url
import pano_scrobbler.composeapp.generated.resources.not_found
import pano_scrobbler.composeapp.generated.resources.nothing
import pano_scrobbler.composeapp.generated.resources.pref_token_label
import pano_scrobbler.composeapp.generated.resources.profile
import pano_scrobbler.composeapp.generated.resources.reset
import pano_scrobbler.composeapp.generated.resources.settings
import pano_scrobbler.composeapp.generated.resources.show_paused_for
import pano_scrobbler.composeapp.generated.resources.show_track_url
import pano_scrobbler.composeapp.generated.resources.spotify
import pano_scrobbler.composeapp.generated.resources.upload_to
import pano_scrobbler.composeapp.generated.resources.zipline


@Composable
fun DiscordRpcScreen(
    modifier: Modifier = Modifier,
) {
    val settings by PlatformStuff.mainPrefs.data.collectAsStateWithInitialValue { it.discordRpc }
    val defaultSettings = remember { MainPrefs.DiscordRpcPrefs() }
    val line1Format = rememberTextFieldState(settings.line1Format)
    val line2Format = rememberTextFieldState(settings.line2Format)
    val line3Format = rememberTextFieldState(settings.line3Format)
    val nameFormat = rememberTextFieldState(settings.nameFormat)
    val uploadApiUrl = rememberTextFieldState(settings.uploadApiUrl.value)
    val uploadApiToken = rememberTextFieldState(settings.uploadApiToken.value)
    val buttonType by remember(settings.buttonType) {
        mutableStateOf(
            MainPrefs.DiscordRpcPrefs.ButtonType.entries.find { it.name == settings.buttonType }
                ?: MainPrefs.DiscordRpcPrefs.ButtonType.PANO_SCROBBLER
        )
    }
    val line by remember(settings.statusLine) {
        mutableStateOf(
            when (settings.statusLine) {
                1 -> MainPrefs.DiscordRpcPrefs.Line.Line1
                2 -> MainPrefs.DiscordRpcPrefs.Line.Line2
                else -> MainPrefs.DiscordRpcPrefs.Line.None
            }
        )
    }
    val accountTypes by PlatformStuff.mainPrefs.data.collectAsStateWithInitialValue {
        it.scrobbleAccountsFiltered.map { it.type }.toSet()
    }
    val altMetadataSource by
    PlatformStuff.mainPrefs.data.collectAsStateWithInitialValue { it.altMetadataSourceP }

    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val outputTransformation = remember {
        HighlighterOutputTransformation(
            stringsToHighlight = DiscordRpcPlaceholder.entries.map { "\$" + it.name },
            highlightColor = tertiaryColor
        )
    }

    val discordAndroidPackages by rememberSaveable {
        mutableStateOf(
            DiscordRpcPlatform.findDiscordRpcPackages()
        )
    }

    val enabled =
        settings.enabled && (PlatformStuff.isDesktop || discordAndroidPackages.isNotEmpty())

    val ziplineSelected =
        MainPrefs.DiscordRpcPrefs.AlbumArtSources.Upload in settings.albumArtSourcesP

    DisposableEffect(Unit) {
        onDispose {
            Stuff.appScope.launch {
                PlatformStuff.mainPrefs.updateData { p ->
                    val url = uploadApiUrl.text.trim().toString()
                        .takeIf { Stuff.isValidUrl(it) }.orEmpty()
                    val token = uploadApiToken.text.trim().toString()
                    val ziplineConfigured = url.isNotBlank() && token.isNotBlank()
                    val sources = p.discordRpc.albumArtSourcesP
                        .let {
                            if (ziplineConfigured)
                                it
                            else
                                it.filterNot { source ->
                                    source == MainPrefs.DiscordRpcPrefs.AlbumArtSources.Upload
                                }
                        }
                        .map { source -> source.name }
                        .toSet()

                    p.copy(
                        discordRpc = p.discordRpc.copy(
                            line1Format = line1Format.text.trim().toString()
                                .ifEmpty { defaultSettings.line1Format },
                            line2Format = line2Format.text.trim().toString()
                                .ifEmpty { defaultSettings.line2Format },
                            line3Format = line3Format.text.trim().toString(), // line 3 can be empty
                            nameFormat = nameFormat.text.trim().toString(), // name can be empty
                            // A secret that can't be opened on this device shows up as empty here.
                            // Keep it as it is, unless something else was typed over it.
                            uploadApiUrl = p.discordRpc.uploadApiUrl.takeIf { it.value == url }
                                ?: PanoSecret.from(url),
                            uploadApiToken = p.discordRpc.uploadApiToken.takeIf { it.value == token }
                                ?: PanoSecret.from(token),
                            albumArtSources = sources
                        )
                    )
                }
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        if (!PlatformStuff.isDesktop) {
            if (discordAndroidPackages.size == 1 &&
                Stuff.PACKAGE_DISCORD in discordAndroidPackages &&
                settings.appId == Stuff.PACKAGE_DISCORD
            ) {
            } else {
                DropdownPref(
                    text = stringResource(Res.string.choose_an_app),
                    selectedValue = settings.appId,
                    values = discordAndroidPackages,
                    toLabel = {
                        if (discordAndroidPackages.isEmpty())
                            stringResource(Res.string.not_found) + ": " + "Discord app"
                        else if (it !in discordAndroidPackages)
                            stringResource(Res.string.not_found) + ": " + it
                        else
                            it
                    },
                    copyToSave = {
                        copy(
                            discordRpc = settings.copy(appId = it)
                        )
                    },
                    enabled = discordAndroidPackages.isNotEmpty(),
                    isError = settings.appId !in discordAndroidPackages
                )
            }

            Text(
                text = stringResource(Res.string.discord_rpc_android_bug),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        SwitchPref(
            text = stringResource(Res.string.enable),
            value = settings.enabled,
            enabled = PlatformStuff.isDesktop || discordAndroidPackages.isNotEmpty(),
            copyToSave = {
                copy(
                    discordRpc = settings.copy(enabled = it)
                )
            }
        )

        SwitchPref(
            text = stringResource(Res.string.album_art),
            value = settings.albumArt,
            enabled = enabled,
            copyToSave = {
                copy(
                    discordRpc = settings.copy(albumArt = it)
                )
            }
        )

        MultiSelectDropdownPref(
            text = stringResource(Res.string.discord_rpc_album_art_sources),
            checkedValues = (listOf(MainPrefs.DiscordRpcPrefs.AlbumArtSources.MediaPlayerUrl.name) +
                    settings.albumArtSourcesP.map { it.name }).toSet(),
            enabled = enabled && settings.albumArt,
            values = remember {
                MainPrefs.DiscordRpcPrefs.AlbumArtSources.entries.map { it.name }.toSet()
            },
            disabledItems = setOfNotNull(
                MainPrefs.DiscordRpcPrefs.AlbumArtSources.MediaPlayerUrl.name,
                if (altMetadataSource == null) MainPrefs.DiscordRpcPrefs.AlbumArtSources.AltMetadataSource.name else null,
                if (AccountType.LASTFM !in accountTypes) MainPrefs.DiscordRpcPrefs.AlbumArtSources.LastfmNowPlaying.name else null,
            ),
            toLabel = {
                when (it) {
                    MainPrefs.DiscordRpcPrefs.AlbumArtSources.LastfmNowPlaying.name ->
                        stringResource(Res.string.lastfm_now_playing)

                    MainPrefs.DiscordRpcPrefs.AlbumArtSources.MediaPlayerUrl.name ->
                        stringResource(Res.string.media_player)

                    MainPrefs.DiscordRpcPrefs.AlbumArtSources.AltMetadataSource.name ->
                        when (altMetadataSource) {
                            MetadataLookupEntity.Source.spotify -> stringResource(Res.string.spotify)
                            MetadataLookupEntity.Source.deezer -> stringResource(Res.string.deezer)
                            else -> stringResource(Res.string.nothing)
                        }

                    MainPrefs.DiscordRpcPrefs.AlbumArtSources.Upload.name ->
                        stringResource(Res.string.upload_to, stringResource(Res.string.zipline))

                    else -> stringResource(Res.string.nothing)
                }
            },
            toSupportingText = {
                when (it) {
                    MainPrefs.DiscordRpcPrefs.AlbumArtSources.LastfmNowPlaying.name ->
                        stringResource(Res.string.album_art_now_playing_desc)

                    MainPrefs.DiscordRpcPrefs.AlbumArtSources.MediaPlayerUrl.name ->
                        stringResource(Res.string.media_player_art_url) + "\n" + stringResource(Res.string.always_enabled)

                    MainPrefs.DiscordRpcPrefs.AlbumArtSources.AltMetadataSource.name -> {
                        if (altMetadataSource == null)
                            stringResource(
                                Res.string.is_turned_off,
                                stringResource(Res.string.spotify) + "/" + stringResource(Res.string.deezer),
                                stringResource(Res.string.external_metadata)
                            )
                        else
                            null
                    }

                    MainPrefs.DiscordRpcPrefs.AlbumArtSources.Upload.name ->
                        stringResource(Res.string.art_upload_setup_needed)

                    else -> null
                }
            },
            canReorder = false,
            copyToSave = {
                copy(
                    discordRpc = settings.copy(albumArtSources = it)
                )
            }
        )

        if (ziplineSelected) {
            Text(
                text = stringResource(Res.string.settings) + ": " + stringResource(Res.string.zipline) + " (Experimental)",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
            PanoOutlinedTextField(
                state = uploadApiUrl,
                label = { Text(stringResource(Res.string.api_url)) },
                placeholder = { Text("https://my-instance.com/api/upload") },
                isError = uploadApiUrl.text.trim().isEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
            PanoOutlinedSecureTextField(
                state = uploadApiToken,
                label = { Text(stringResource(Res.string.pref_token_label)) },
                isError = uploadApiToken.text.trim().isEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
            Text(
                stringResource(Res.string.art_upload_desc),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
        }

        SwitchPref(
            text = stringResource(Res.string.show_track_url),
            value = settings.detailsUrl,
            enabled = enabled,
            copyToSave = {
                copy(
                    discordRpc = settings.copy(detailsUrl = it)
                )
            }
        )

        SwitchPref(
            text = stringResource(Res.string.appwidget_show) + ": " + stringResource(Res.string.loved),
            value = settings.lovedState,
            enabled = enabled,
            copyToSave = {
                copy(
                    discordRpc = settings.copy(lovedState = it)
                )
            }
        )

        Text(
            outputTransformation.highlightToAnnotatedString(
                stringResource(
                    Res.string.available_placeholders,
                    DiscordRpcPlaceholder.entries.joinToString { "\$" + it.name }
                )),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        PanoOutlinedTextField(
            line1Format,
            label = { Text(stringResource(Res.string.line_n, 1)) },
            outputTransformation = outputTransformation,
            isError = line1Format.text.trim().isEmpty(),
            trailingIcon = {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    enabled = line1Format.text != defaultSettings.line1Format,
                    onClick = {
                        line1Format.setTextAndPlaceCursorAtEnd(defaultSettings.line1Format)
                    }
                ) {
                    Icon(
                        imageVector = Icons.ResetSettings,
                        contentDescription = stringResource(Res.string.reset)
                    )
                }
            },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        PanoOutlinedTextField(
            line2Format,
            label = { Text(stringResource(Res.string.line_n, 2)) },
            outputTransformation = outputTransformation,
            isError = line2Format.text.trim().isEmpty(),
            trailingIcon = {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    enabled = line2Format.text != defaultSettings.line2Format,
                    onClick = {
                        line2Format.setTextAndPlaceCursorAtEnd(defaultSettings.line2Format)
                    }
                ) {
                    Icon(
                        imageVector = Icons.ResetSettings,
                        contentDescription = stringResource(Res.string.reset)
                    )
                }
            },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        PanoOutlinedTextField(
            line3Format,
            label = { Text(stringResource(Res.string.line_n, 3)) },
            outputTransformation = outputTransformation,
            trailingIcon = {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    enabled = line3Format.text != defaultSettings.line3Format,
                    onClick = {
                        line3Format.setTextAndPlaceCursorAtEnd(defaultSettings.line3Format)
                    }
                ) {
                    Icon(
                        imageVector = Icons.ResetSettings,
                        contentDescription = stringResource(Res.string.reset)
                    )
                }
            },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        PanoOutlinedTextField(
            nameFormat,
            label = { Text(stringResource(Res.string.discord_app_name)) },
            outputTransformation = outputTransformation,
            trailingIcon = {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    enabled = nameFormat.text != defaultSettings.nameFormat,
                    onClick = {
                        nameFormat.setTextAndPlaceCursorAtEnd(defaultSettings.nameFormat)
                    }
                ) {
                    Icon(
                        imageVector = Icons.ResetSettings,
                        contentDescription = stringResource(Res.string.reset)
                    )
                }
            },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        DropdownPref(
            text = stringResource(Res.string.discord_compact_view_line),
            selectedValue = line,
            values = MainPrefs.DiscordRpcPrefs.Line.entries,
            toLabel = {
                when (it) {
                    MainPrefs.DiscordRpcPrefs.Line.Line1 -> stringResource(Res.string.line_n, 1)
                    MainPrefs.DiscordRpcPrefs.Line.Line2 -> stringResource(Res.string.line_n, 2)
                    MainPrefs.DiscordRpcPrefs.Line.None -> stringResource(Res.string.discord_app_name)
                }
            },
            copyToSave = {
                copy(
                    discordRpc = settings.copy(
                        statusLine = it.ordinal
                    )
                )
            },
            enabled = enabled,
        )

        DropdownPref(
            text = stringResource(Res.string.button_url),
            selectedValue = buttonType,
            values = MainPrefs.DiscordRpcPrefs.ButtonType.entries.filter {
                when (it) {
                    MainPrefs.DiscordRpcPrefs.ButtonType.LASTFM_PROFILE -> AccountType.LASTFM in accountTypes
                    MainPrefs.DiscordRpcPrefs.ButtonType.LISTENBRAINZ_PROFILE -> AccountType.LISTENBRAINZ in accountTypes
                    MainPrefs.DiscordRpcPrefs.ButtonType.LIBREFM_PROFILE -> AccountType.LIBREFM in accountTypes
                    else -> true
                } || it == buttonType
            },
            toLabel = {
                when (it) {
                    MainPrefs.DiscordRpcPrefs.ButtonType.PANO_SCROBBLER -> BuildKonfig.APP_NAME
                    MainPrefs.DiscordRpcPrefs.ButtonType.LASTFM_PROFILE ->
                        stringResource(Res.string.lastfm) + " " + stringResource(Res.string.profile)

                    MainPrefs.DiscordRpcPrefs.ButtonType.LISTENBRAINZ_PROFILE ->
                        stringResource(Res.string.listenbrainz) + " " + stringResource(Res.string.profile)

                    MainPrefs.DiscordRpcPrefs.ButtonType.LIBREFM_PROFILE ->
                        stringResource(Res.string.librefm) + " " + stringResource(Res.string.profile)

                    MainPrefs.DiscordRpcPrefs.ButtonType.NONE ->
                        stringResource(Res.string.hide)
                }
            },
            copyToSave = {
                copy(
                    discordRpc = settings.copy(
                        buttonType = it.name
                    )
                )
            },
            enabled = enabled,
        )

        SliderPref(
            text = stringResource(Res.string.show_paused_for),
            value = settings.showPausedForSecs.toFloat(),
            enabled = enabled,
            min = 0,
            max = 600,
            default = defaultSettings.showPausedForSecs,
            increments = 10,
            stringRepresentation = { Stuff.humanReadableDuration(it * 1000L) },
            copyToSave = {
                copy(
                    discordRpc = settings.copy(showPausedForSecs = it)
                )
            },
        )
    }
}