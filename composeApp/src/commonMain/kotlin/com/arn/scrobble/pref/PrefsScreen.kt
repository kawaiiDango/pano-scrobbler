package com.arn.scrobble.pref

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.result.ResultEffect
import com.arn.scrobble.BuildKonfig
import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.MetadataLookupEntity
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.billing.LocalLicenseValidState
import com.arn.scrobble.crashreporter.CrashReporterConfig
import com.arn.scrobble.db.PanoDb
import com.arn.scrobble.icons.Api
import com.arn.scrobble.icons.BugReport
import com.arn.scrobble.icons.Dns
import com.arn.scrobble.icons.EditNote
import com.arn.scrobble.icons.HourglassEmpty
import com.arn.scrobble.icons.Icons
import com.arn.scrobble.icons.Info
import com.arn.scrobble.icons.MoreHoriz
import com.arn.scrobble.icons.MusicNote
import com.arn.scrobble.icons.Person
import com.arn.scrobble.icons.SwapVert
import com.arn.scrobble.icons.Timer
import com.arn.scrobble.icons.ToggleOff
import com.arn.scrobble.icons.Translate
import com.arn.scrobble.main.MainViewModel
import com.arn.scrobble.main.ScrobblerState
import com.arn.scrobble.navigation.PanoRoute
import com.arn.scrobble.navigation.TimePickerResult
import com.arn.scrobble.ui.PanoDropdownMenu
import com.arn.scrobble.ui.PanoLazyColumn
import com.arn.scrobble.ui.SearchEffect
import com.arn.scrobble.ui.SimpleHeaderItem
import com.arn.scrobble.ui.accountTypeLabel
import com.arn.scrobble.ui.accountTypeStringRes
import com.arn.scrobble.ui.getActivityOrNull
import com.arn.scrobble.utils.LocaleUtils
import com.arn.scrobble.utils.LocaleUtils.format
import com.arn.scrobble.utils.PanoNotifications
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.Stuff.collectAsStateWithInitialValue
import com.arn.scrobble.utils.setAppLocale
import com.arn.scrobble.work.CommonWorkState
import com.arn.scrobble.work.DigestWork
import com.arn.scrobble.work.DigestWorker
import com.arn.scrobble.work.UpdaterWork
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.album_art
import pano_scrobbler.composeapp.generated.resources.also_available_on
import pano_scrobbler.composeapp.generated.resources.android
import pano_scrobbler.composeapp.generated.resources.apps_that_support_this
import pano_scrobbler.composeapp.generated.resources.artist_image
import pano_scrobbler.composeapp.generated.resources.auto
import pano_scrobbler.composeapp.generated.resources.automation
import pano_scrobbler.composeapp.generated.resources.cache
import pano_scrobbler.composeapp.generated.resources.charts_custom
import pano_scrobbler.composeapp.generated.resources.copy_sk
import pano_scrobbler.composeapp.generated.resources.country_for_api
import pano_scrobbler.composeapp.generated.resources.crashlytics
import pano_scrobbler.composeapp.generated.resources.debug_menu
import pano_scrobbler.composeapp.generated.resources.deezer
import pano_scrobbler.composeapp.generated.resources.delete_account
import pano_scrobbler.composeapp.generated.resources.delete_receipt
import pano_scrobbler.composeapp.generated.resources.demo_mode
import pano_scrobbler.composeapp.generated.resources.desktop
import pano_scrobbler.composeapp.generated.resources.disable
import pano_scrobbler.composeapp.generated.resources.discord_rich_presence
import pano_scrobbler.composeapp.generated.resources.external_metadata
import pano_scrobbler.composeapp.generated.resources.first_artist
import pano_scrobbler.composeapp.generated.resources.grant_notification_access
import pano_scrobbler.composeapp.generated.resources.lastfm
import pano_scrobbler.composeapp.generated.resources.min_track_duration
import pano_scrobbler.composeapp.generated.resources.nothing
import pano_scrobbler.composeapp.generated.resources.notification_channel_blocked
import pano_scrobbler.composeapp.generated.resources.num_hours
import pano_scrobbler.composeapp.generated.resources.pause_for
import pano_scrobbler.composeapp.generated.resources.pref_about
import pano_scrobbler.composeapp.generated.resources.pref_auto_detect
import pano_scrobbler.composeapp.generated.resources.pref_blocked_metadata
import pano_scrobbler.composeapp.generated.resources.pref_check_updates
import pano_scrobbler.composeapp.generated.resources.pref_crashlytics_enabled
import pano_scrobbler.composeapp.generated.resources.pref_delay
import pano_scrobbler.composeapp.generated.resources.pref_delay_mins
import pano_scrobbler.composeapp.generated.resources.pref_delay_per
import pano_scrobbler.composeapp.generated.resources.pref_enabled_apps_summary
import pano_scrobbler.composeapp.generated.resources.pref_export
import pano_scrobbler.composeapp.generated.resources.pref_export_desc
import pano_scrobbler.composeapp.generated.resources.pref_fetch_missing_album
import pano_scrobbler.composeapp.generated.resources.pref_first_day_of_week
import pano_scrobbler.composeapp.generated.resources.pref_imexport
import pano_scrobbler.composeapp.generated.resources.pref_import
import pano_scrobbler.composeapp.generated.resources.pref_link_heart_button_rating
import pano_scrobbler.composeapp.generated.resources.pref_link_rating_to_loved
import pano_scrobbler.composeapp.generated.resources.pref_locale
import pano_scrobbler.composeapp.generated.resources.pref_master
import pano_scrobbler.composeapp.generated.resources.pref_misc
import pano_scrobbler.composeapp.generated.resources.pref_notify_updates
import pano_scrobbler.composeapp.generated.resources.pref_now_playing
import pano_scrobbler.composeapp.generated.resources.pref_offline_info
import pano_scrobbler.composeapp.generated.resources.pref_oss_credits
import pano_scrobbler.composeapp.generated.resources.pref_personalization
import pano_scrobbler.composeapp.generated.resources.pref_prevent_duplicate_ambient_scrobbles
import pano_scrobbler.composeapp.generated.resources.pref_privacy_policy
import pano_scrobbler.composeapp.generated.resources.pref_scrobble_from
import pano_scrobbler.composeapp.generated.resources.pref_search_in_source
import pano_scrobbler.composeapp.generated.resources.pref_search_url_template
import pano_scrobbler.composeapp.generated.resources.pref_show_scrobble_sources
import pano_scrobbler.composeapp.generated.resources.pref_show_scrobble_sources_desc
import pano_scrobbler.composeapp.generated.resources.pref_spotify_artist_search_approximate
import pano_scrobbler.composeapp.generated.resources.pref_spotify_non_music
import pano_scrobbler.composeapp.generated.resources.pref_spotify_remote
import pano_scrobbler.composeapp.generated.resources.pref_themes
import pano_scrobbler.composeapp.generated.resources.pref_translate
import pano_scrobbler.composeapp.generated.resources.pref_translate_credits
import pano_scrobbler.composeapp.generated.resources.proxy
import pano_scrobbler.composeapp.generated.resources.rate_limit_warn
import pano_scrobbler.composeapp.generated.resources.regex_rules
import pano_scrobbler.composeapp.generated.resources.scrobble_services
import pano_scrobbler.composeapp.generated.resources.scrobbles
import pano_scrobbler.composeapp.generated.resources.search_missing
import pano_scrobbler.composeapp.generated.resources.simple_edits
import pano_scrobbler.composeapp.generated.resources.spotify
import pano_scrobbler.composeapp.generated.resources.system
import pano_scrobbler.composeapp.generated.resources.when_not_using
import pano_scrobbler.composeapp.generated.resources.wiki_lang_selector
import java.util.Calendar
import java.util.Locale
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds


@Composable
fun PrefsScreen(
    searchFieldState: TextFieldState,
    onNavigate: (PanoRoute) -> Unit,
    mainViewModel: MainViewModel,
    modifier: Modifier = Modifier,
) {
    val onNavigateToBilling = { onNavigate(PanoRoute.Billing) }

    val mainPrefs = remember { PlatformStuff.mainPrefs }
    val scrobblerState by mainViewModel.scrobblerStateFlow.collectAsStateWithLifecycle()

    val scrobblerEnabled by mainPrefs.data.collectAsStateWithInitialValue { it.scrobblerEnabled }
    val scrobblerPausedTill by mainPrefs.data.collectAsStateWithInitialValue { it.scrobblerPausedTill }
    val allowedPackages by mainPrefs.data.collectAsStateWithInitialValue { it.allowedPackages }
    val scrobbleSpotifyRemote by mainPrefs.data.collectAsStateWithInitialValue { it.scrobbleSpotifyRemote }
    val scrobbleSpotifyNonMusic by mainPrefs.data.collectAsStateWithInitialValue { it.scrobbleSpotifyNonMusic }
    val autoDetectApps by mainPrefs.data.collectAsStateWithInitialValue { it.autoDetectApps }
    val delayPercent by mainPrefs.data.collectAsStateWithInitialValue { it.delayPercentP }
    val delaySecs by mainPrefs.data.collectAsStateWithInitialValue { it.delaySecsP }
    val minDurationSecs by mainPrefs.data.collectAsStateWithInitialValue { it.minDurationSecsP }
    val showScrobbleSources by mainPrefs.data.collectAsStateWithInitialValue { it.showScrobbleSources }
    val searchInSource by mainPrefs.data.collectAsStateWithInitialValue { it.searchInSource }
    val searchUrlTemplate by mainPrefs.data.collectAsStateWithInitialValue { p ->
        p.searchUrlTemplate.takeIf { !p.usePlayFromSearchP }
    }
    val linkHeartButtonToRating by mainPrefs.data.collectAsStateWithInitialValue { it.linkHeartButtonToRating }
    val linkRatingToLoved by mainPrefs.data.collectAsStateWithInitialValue { it.linkRatingToLoved }
    val firstDayOfWeek by mainPrefs.data.collectAsStateWithInitialValue { it.firstDayOfWeek }
    val locale by LocaleUtils.locale.collectAsStateWithLifecycle()
    val lastfmApiAlways by mainPrefs.data.collectAsStateWithInitialValue { it.lastfmApiAlways }
    val fetchAlbum by mainPrefs.data.collectAsStateWithInitialValue { it.fetchAlbum }
    val spotifyArtistSearchApproximate by
    mainPrefs.data.collectAsStateWithInitialValue { it.artistSearchApproximate }
    val preventDuplicateAmbientScrobbles by
    mainPrefs.data.collectAsStateWithInitialValue { it.preventDuplicateAmbientScrobbles }
    val submitNowPlaying by
    mainPrefs.data.collectAsStateWithInitialValue { it.submitNowPlaying }
    val wikiLangs by
    mainPrefs.data.collectAsStateWithInitialValue { it.wikiLangs }
    val notiPersistent by
    mainPrefs.data.collectAsStateWithInitialValue { it.notiPersistent }
    val checkForUpdates by
    mainPrefs.data.collectAsStateWithInitialValue { it.autoUpdates }
    val altMetadataSource by
    mainPrefs.data.collectAsStateWithInitialValue { it.altMetadataSourceP }
    val spotifyCountryP by
    mainPrefs.data.collectAsStateWithInitialValue { it.spotifyCountryP }
    val deezerApi by
    mainPrefs.data.collectAsStateWithInitialValue { it.deezerApi }
    val extractFirstArtistPackages by
    mainPrefs.data.collectAsStateWithInitialValue { it.extractFirstArtistPackages }
    val desktopTouchMode by mainPrefs.data.collectAsStateWithInitialValue { it.desktopTouchMode }
    val demoMode by mainPrefs.data.collectAsStateWithInitialValue { it.demoModeP }
    val proxy by Requesters.proxy.collectAsStateWithLifecycle()
    val userAccounts by
    mainPrefs.data.collectAsStateWithInitialValue { p -> p.scrobbleAccountsFiltered.associateBy { it.type } }
    val updateProgress by remember {
        UpdaterWork.getProgress().filter { it.state == CommonWorkState.RUNNING }
    }.collectAsStateWithLifecycle(null)

    val numSimpleEdits by if (Stuff.isInDemoMode) {
        remember { mutableIntStateOf(1000) }
    } else {
        PanoDb.db.getSimpleEditsDao().count().collectAsStateWithLifecycle(0)
    }
    val numRegexEdits by if (Stuff.isInDemoMode) {
        remember { mutableIntStateOf(30) }
    } else {
        PanoDb.db.getRegexEditsDao().count().collectAsStateWithLifecycle(0)
    }
    val numBlockedMetadata by if (Stuff.isInDemoMode) {
        remember { mutableIntStateOf(1000) }
    } else {
        PanoDb.db.getBlockedMetadataDao().count().collectAsStateWithLifecycle(0)
    }
    var crashReporterEnabled by remember { mutableStateOf(CrashReporterConfig.isEnabled) }
    val isLicenseValid = LocalLicenseValidState.current

    val maybeActivity = getActivityOrNull()

    var searchText by rememberSaveable { mutableStateOf(searchFieldState.text) }
    val searchActive = searchText.isNotBlank()
    val keysToTitleRes = remember { mutableMapOf<String, TitleStringResource>() }
    var filteredKeys by remember { mutableStateOf(setOf<String>()) }
    var localeChanged by remember { mutableStateOf(false) }

    SearchEffect(searchFieldState) {
        searchText = it
    }

    LaunchedEffect(searchText, localeChanged) {
        if (searchActive) {
            val fk = mutableSetOf<String>()
            var prevHeaderKey: String? = null

            for ([k, v] in keysToTitleRes) {
                val isHeader = k.startsWith("header_")

                if (isHeader) {
                    prevHeaderKey = k
                } else {
                    // init if needed

                    if (v.string == null || localeChanged) {
                        v.string = if (v.formatRes == null)
                            getString(v.res)
                        else {
                            getString(
                                v.res,
                                getString(v.formatRes)
                            )
                        }
                    }

                    if (v.string?.contains(searchText, ignoreCase = true) == true ||
                        k.split("_").any { it.startsWith(searchText, ignoreCase = true) }
                    ) {
                        if (prevHeaderKey != null) {
                            fk += prevHeaderKey
                            prevHeaderKey = null
                        }

                        fk += k
                    }
                }
            }

            localeChanged = false
            filteredKeys = fk
        }
    }

    if (!PlatformStuff.isDesktop && !PlatformStuff.isTv) {
        LaunchedEffect(Unit) {
            snapshotFlow { firstDayOfWeek }
                .drop(1) // only for changes
                .collect {
                    val [nextWeek, nextMonth] = DigestWorker.nextWeekAndMonth()

                    DigestWork.schedule(
                        nextWeek,
                        nextMonth,
                    )
                }
        }
    }

    LaunchedEffect(scrobblerEnabled) {
        mainViewModel.updateScrobblerServiceState(scrobblerEnabled)
    }

    ResultEffect<TimePickerResult> { res ->
        val then = Calendar.getInstance()
        then.set(Calendar.HOUR_OF_DAY, res.hour)
        then.set(Calendar.MINUTE, res.minute)

        // if the selected time is in the past, add a day
        if (then.timeInMillis <= System.currentTimeMillis()) {
            then.add(Calendar.DAY_OF_MONTH, 1)
        }

        mainPrefs.updateData { p ->
            p.copy(
                scrobblerEnabled = true,
                scrobblerPausedTill = then.timeInMillis
            )
        }
    }

    PanoLazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        fun filteredItem(
            key: String,
            titleRes: StringResource,
            formatRes: StringResource? = null,
            content: @Composable (title: String) -> Unit
        ) {
            keysToTitleRes.computeIfAbsent(key) {
                TitleStringResource(titleRes, formatRes)
            }

            if (key in filteredKeys || !searchActive) {
                item(key) {
                    val titleStr = if (formatRes == null)
                        stringResource(titleRes)
                    else
                        stringResource(titleRes, stringResource(formatRes))

                    content(titleStr)
                }
            }
        }

        fun filteredHeader(
            keySuffix: String,
            titleRes: StringResource,
            imageVector: ImageVector,
        ) {
            val key = "header_$keySuffix"

            keysToTitleRes.computeIfAbsent(key) {
                TitleStringResource(titleRes, null)
            }

            if (key in filteredKeys || !searchActive) {
                item(key) {
                    SimpleHeaderItem(
                        text = stringResource(titleRes),
                        icon = imageVector,
                        modifier = Modifier
                            .fillMaxWidth()
                    )
                }
            }
        }

        filteredHeader("scrobbling", Res.string.scrobbles, Icons.MusicNote)

//            PlatformSpecificPrefs.prefScrobbler(
//                ::filteredItem,
//                scrobblerEnabled,
//                scrobblerState != ScrobblerState.NLSDisabled,
//                onNavigate
//            )

        filteredItem("scrobble_enabled", Res.string.pref_master, null) { title ->
            val scope = rememberCoroutineScope()
            val nlsEnabled = scrobblerState != ScrobblerState.NLSDisabled
            var dropdownShown by remember { mutableStateOf(false) }
            var now by remember(scrobblerPausedTill) { mutableLongStateOf(System.currentTimeMillis()) }
            val isPaused = scrobblerPausedTill > now
            val summary = if (!nlsEnabled)
                stringResource(Res.string.grant_notification_access)
            else if (isPaused)
                stringResource(Res.string.pause_for) + ": " +
                        Stuff.humanReadableDuration(scrobblerPausedTill - now)
            else
                stringResource(Res.string.pref_offline_info)

            if (isPaused && nlsEnabled) {
                LaunchedEffect(Unit) {
                    while (isActive) {
                        delay(1.seconds)
                        now = System.currentTimeMillis()
                    }
                }
            }

            SwitchPref(
                text = title,
                summary = summary,
                value = scrobblerEnabled && nlsEnabled && !isPaused,
                copyToSave = {
                    if (!nlsEnabled) {
                        onNavigate(PanoRoute.Onboarding)
                        this
                    } else if (!it) {
                        dropdownShown = true
                        this
                    } else {
                        PlatformSpecificPrefs.onPrefScrobblerToggled(it)
                        copy(scrobblerEnabled = it, scrobblerPausedTill = -1L)
                    }
                }
            )

            Box(
                modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.End)
            ) {
                PanoDropdownMenu(
                    expanded = dropdownShown,
                    onDismissRequest = { dropdownShown = false },
                ) {
                    item(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.ToggleOff,
                                contentDescription = null
                            )
                        },
                        text = {
                            Text(stringResource(Res.string.disable))
                        },
                        onClick = {
                            scope.launch {
                                mainPrefs.updateData { p ->
                                    p.copy(
                                        scrobblerEnabled = false,
                                        scrobblerPausedTill = -1L
                                    )
                                }
                            }
                            PlatformSpecificPrefs.onPrefScrobblerToggled(false)
                            dropdownShown = false
                        }
                    )

                    arrayOf(
                        30.minutes,
                        1.hours,
                        2.hours,
                        4.hours,
                    ).forEach {
                        item(
                            text = {
                                val formattedDuration = if (it.inWholeHours >= 1)
                                    pluralStringResource(
                                        Res.plurals.num_hours,
                                        it.inWholeHours.toInt(),
                                        it.inWholeHours.toInt()
                                    )
                                else
                                    Stuff.humanReadableDuration(it.inWholeMilliseconds)
                                Text(
                                    stringResource(Res.string.pause_for) + ": " + formattedDuration
                                )
                            },
                            onClick = {
                                scope.launch {
                                    mainPrefs.updateData { p ->
                                        p.copy(
                                            scrobblerEnabled = true,
                                            scrobblerPausedTill = System.currentTimeMillis() + it.inWholeMilliseconds
                                        )
                                    }
                                }
                                dropdownShown = false
                            }
                        )
                    }

                    if (!PlatformStuff.isTv) {
                        // the time picker has trapped focus issues on TV
                        item(
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Timer,
                                    contentDescription = null
                                )
                            },
                            text = {
                                Text(
                                    stringResource(Res.string.pause_for) + ": " + stringResource(Res.string.charts_custom)
                                )
                            },
                            onClick = {
                                dropdownShown = false

                                val [h, m] = Calendar.getInstance().let {
                                    it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE)
                                }
                                onNavigate(PanoRoute.Modal.TimePicker(h, m))
                            }
                        )
                    }
                }
            }
        }

        PlatformSpecificPrefs.prefQuickSettings(::filteredItem, scrobblerEnabled)

        PlatformSpecificPrefs.prefAutostart(::filteredItem)

        PlatformSpecificPrefs.prefAddToAppLauncher(::filteredItem)

        filteredItem("allowed_apps", Res.string.pref_scrobble_from) { title ->
            Column(Modifier.fillMaxWidth()) {
                AppIconsPref(
                    packageNames = allowedPackages,
                    title = title,
                    onClick = {
                        onNavigate(
                            PanoRoute.AppList(
                                saveType = AppListSaveType.Scrobbling,
                                preSelectedPackages = allowedPackages.toList(),
                                isSingleSelect = false,
                            )
                        )
                    }
                )
                Text(
                    text = "ⓘ " + stringResource(Res.string.pref_enabled_apps_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(ListItemDefaults.ContentPadding)
                )
            }
        }

        if (!PlatformStuff.isTv && !PlatformStuff.isDesktop) {
            filteredItem("auto_detect", Res.string.pref_auto_detect) { title ->
                val notiEnabled =
                    remember { PanoNotifications.isNotiChannelEnabled(Stuff.CHANNEL_NOTI_NEW_APP) }

                SwitchPref(
                    text = title,
                    summary = if (!notiEnabled) stringResource(Res.string.notification_channel_blocked) else null,
                    value = notiEnabled && autoDetectApps,
                    enabled = notiEnabled,
                    copyToSave = { copy(autoDetectApps = it) },
                )
            }
        }

        if (PlatformStuff.supportsSpotifyRemote) {
            filteredItem(
                "spotify_remote",
                Res.string.pref_spotify_remote
            ) { title ->
                SwitchPref(
                    text = title,
                    value = scrobbleSpotifyRemote,
                    copyToSave = { copy(scrobbleSpotifyRemote = it) }
                )
            }
        }

        if (!PlatformStuff.isDesktop) {
            filteredItem(
                "spotify_podcasts",
                Res.string.pref_spotify_non_music
            ) { title ->
                SwitchPref(
                    text = title,
                    value = scrobbleSpotifyNonMusic,
                    copyToSave = { copy(scrobbleSpotifyNonMusic = it) }
                )
            }
        }

        filteredItem(
            "first_artist",
            Res.string.first_artist
        ) { title ->
            AppIconsPref(
                packageNames = extractFirstArtistPackages,
                title = title,
                enabled = (allowedPackages.size + extractFirstArtistPackages.size) > 0,
                onClick = {
                    onNavigate(
                        PanoRoute.AppList(
                            saveType = AppListSaveType.ExtractFirstArtist,
                            packagesOverride = (allowedPackages union extractFirstArtistPackages).toList(),
                            preSelectedPackages = extractFirstArtistPackages.toList(),
                            isSingleSelect = false,
                        )
                    )
                }
            )
        }

        filteredItem("now_playing", Res.string.pref_now_playing) { title ->
            SwitchPref(
                text = title,
                value = submitNowPlaying,
                copyToSave = { copy(submitNowPlaying = it) }
            )
        }

        filteredItem("minimum_duration", Res.string.min_track_duration) { title ->
            SliderPref(
                text = title,
                value = minDurationSecs.toFloat(),
                copyToSave = { copy(minDurationSecs = it) },
                min = MainPrefs.PREF_MIN_DURATON_SECS_MIN,
                max = MainPrefs.PREF_MIN_DURATON_SECS_MAX,
                default = MainPrefs.PREF_MIN_DURATON_SECS_DEFAULT,
                increments = 5,
                stringRepresentation = { Stuff.humanReadableDuration(it * 1000L) }
            )
        }

        if (!PlatformStuff.isTv) {
            filteredItem("discord_rich_presence", Res.string.discord_rich_presence, null) { title ->
                TextPref(
                    text = title,
                    onClick = { onNavigate(PanoRoute.DiscordRpcSettings) }
                )
            }
        }

        PlatformSpecificPrefs.prefPersistentNotification(::filteredItem, notiPersistent)

        if (!PlatformStuff.isDesktop && !PlatformStuff.isTv) {
            filteredItem(
                "duplicate_ambient",
                Res.string.pref_prevent_duplicate_ambient_scrobbles
            ) { title ->
                SwitchPref(
                    text = title,
                    value = preventDuplicateAmbientScrobbles,
                    copyToSave = { copy(preventDuplicateAmbientScrobbles = it) }
                )
            }
        }

        filteredHeader("delay", Res.string.pref_delay, Icons.HourglassEmpty)

        filteredItem("delay_percent", Res.string.pref_delay_per) { title ->
            SliderPref(
                text = title,
                value = delayPercent.toFloat(),
                copyToSave = { copy(delayPercent = it) },
                min = MainPrefs.PREF_DELAY_PER_MIN,
                max = MainPrefs.PREF_DELAY_PER_MAX,
                default = MainPrefs.PREF_DELAY_PER_DEFAULT,
                increments = 1,
                stringRepresentation = { "${it}%" }
            )
        }

        filteredItem("delay_minutes", Res.string.pref_delay_mins) { title ->
            Column(Modifier.fillMaxWidth()) {
                SliderPref(
                    text = title,
                    value = delaySecs.toFloat(),
                    copyToSave = { copy(delaySecs = it) },
                    min = MainPrefs.PREF_DELAY_SECS_MIN,
                    max = MainPrefs.PREF_DELAY_SECS_MAX,
                    default = MainPrefs.PREF_DELAY_SECS_DEFAULT,
                    increments = 5,
                    stringRepresentation = { Stuff.humanReadableDuration(it * 1000L) },
                )

                if (delaySecs <= 59) {
                    Text(
                        text = "ⓘ " + stringResource(Res.string.rate_limit_warn),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(ListItemDefaults.ContentPadding)
                    )
                }
            }
        }

        filteredHeader("lists", Res.string.simple_edits, Icons.EditNote)

        filteredItem("simple_edits", Res.string.simple_edits) { title ->
            TextPref(
                text = title + ": " + numSimpleEdits.format(),
                onClick = {
                    onNavigate(PanoRoute.SimpleEdits)
                }
            )
        }

        filteredItem("regex_edits", Res.string.regex_rules) { title ->
            TextPref(
                text = title + ": " + numRegexEdits.format(),
                onClick = {
                    onNavigate(PanoRoute.RegexEdits)
                }
            )
        }

        filteredItem("blocked_metadata", Res.string.pref_blocked_metadata) { title ->
            TextPref(
                text = title + ": " + numBlockedMetadata.format(),
                onClick = {
                    onNavigate(PanoRoute.BlockedMetadatas)
                },
                locked = !isLicenseValid,
            )
        }

        filteredHeader("personalization", Res.string.pref_personalization, Icons.Person)

        filteredItem("themes", Res.string.pref_themes) { title ->
            TextPref(
                text = title,
                onClick = {
                    onNavigate(PanoRoute.ThemeChooser)
                }
            )
        }

        PlatformSpecificPrefs.prefChartsWidget(::filteredItem)

        filteredItem(
            "scrobble_app",
            Res.string.pref_show_scrobble_sources
        ) { title ->
            SwitchPref(
                text = title,
                summary = stringResource(Res.string.pref_show_scrobble_sources_desc),
                value = showScrobbleSources,
                onNavigateToBilling = onNavigateToBilling.takeIf { !isLicenseValid },
                copyToSave = { copy(showScrobbleSources = it) }
            )
        }

        if (!PlatformStuff.isDesktop) {
            filteredItem(
                "search_app",
                Res.string.pref_search_in_source
            ) { title ->
                SwitchPref(
                    text = title,
                    summary = stringResource(Res.string.apps_that_support_this),
                    value = searchInSource,
                    onNavigateToBilling = onNavigateToBilling.takeIf { !isLicenseValid },
                    enabled = showScrobbleSources,
                    copyToSave = { copy(searchInSource = it) }
                )
            }
        }

        if (!PlatformStuff.isTv) {
            filteredItem(
                "search_url",
                Res.string.pref_search_url_template
            ) { title ->
                TextPref(
                    text = title,
                    summary = searchUrlTemplate,
                    onClick = {
                        onNavigate(PanoRoute.Modal.MediaSearchPref)
                    }
                )
            }
        }

        if (!PlatformStuff.isTv && !PlatformStuff.isDesktop) {
            filteredItem(
                "heart_button_rating",
                Res.string.pref_link_heart_button_rating
            ) { title ->
                SwitchPref(
                    text = title,
                    summary = stringResource(Res.string.apps_that_support_this),
                    value = linkHeartButtonToRating,
                    onNavigateToBilling = onNavigateToBilling.takeIf { !isLicenseValid },
                    copyToSave = { copy(linkHeartButtonToRating = it) }
                )
            }
        }

        if (PlatformStuff.supportsMediaUserRating) {
            filteredItem(
                "rating_heart_button",
                Res.string.pref_link_rating_to_loved
            ) { title ->
                SwitchPref(
                    text = title,
                    summary = stringResource(Res.string.apps_that_support_this),
                    value = linkRatingToLoved,
                    onNavigateToBilling = onNavigateToBilling.takeIf { !isLicenseValid },
                    copyToSave = { copy(linkRatingToLoved = it) }
                )
            }
        }

        filteredItem(
            "week_day",
            Res.string.pref_first_day_of_week
        ) { title ->
            val autoString = stringResource(Res.string.auto)

            val valuesToDays = remember {
                val cal = Calendar.getInstance()

                var autoDayName = ""

                val days = cal.getDisplayNames(
                    Calendar.DAY_OF_WEEK,
                    Calendar.LONG,
                    Locale.getDefault()
                )!!
                    .map { [k, v] ->
                        if (v == cal.firstDayOfWeek)
                            autoDayName = k
                        v to k
                    }
                    .toMap()

                (days + (-1 to "$autoString: $autoDayName")).toSortedMap()
            }

            DropdownPref(
                text = title,
                selectedValue = firstDayOfWeek,
                values = valuesToDays.keys,
                toLabel = { valuesToDays[it] ?: autoString },
                copyToSave = { copy(firstDayOfWeek = it) }
            )
        }

        PlatformSpecificPrefs.prefNotifications(::filteredItem)

        filteredHeader("additional_metatadata", Res.string.external_metadata, Icons.Api)

        filteredItem("lastfm", Res.string.lastfm) { title ->
            SwitchPref(
                text = title,
                value = lastfmApiAlways,
                summary = stringResource(
                    Res.string.when_not_using,
                    stringResource(Res.string.lastfm)
                ),
                copyToSave = { copy(lastfmApiAlways = it) }
            )
        }

        filteredItem(
            "fetch_missing_album",
            Res.string.pref_fetch_missing_album,
            Res.string.cache
        ) { title ->
            SwitchPref(
                text = stringResource(
                    Res.string.pref_fetch_missing_album,
                    stringResource(Res.string.cache) + " & " +
                            stringResource(Res.string.lastfm)
                ),
                value = fetchAlbum,
                copyToSave = { copy(fetchAlbum = it) }
            )
        }

        filteredItem("fetch_missing_metdtata", Res.string.spotify) { title ->
            DropdownPref(
                text = stringResource(
                    Res.string.search_missing,
                    stringResource(Res.string.artist_image) + ", " +
                            stringResource(Res.string.album_art)
                ),
                selectedValue = altMetadataSource?.name ?: "none",
                values = MetadataLookupEntity.Source.entries.map { it.name } + "none",
                toLabel = {
                    when (it) {
                        MetadataLookupEntity.Source.spotify.name -> stringResource(Res.string.spotify)
                        MetadataLookupEntity.Source.deezer.name -> stringResource(Res.string.deezer)
                        else -> stringResource(Res.string.nothing)
                    }
                },
                copyToSave = { copy(altMetadataSource = it) }
            )
        }

        filteredItem(
            "spotify_country",
            Res.string.country_for_api,
            Res.string.spotify
        ) { title ->
            val countryCodes = remember { Locale.getISOCountries().toList() }

            DropdownPref(
                text = title,
                selectedValue = spotifyCountryP,
                values = countryCodes,
                toLabel = { it },
                copyToSave = { copy(spotifyCountry = it) },
                enabled = altMetadataSource == MetadataLookupEntity.Source.spotify
            )
        }

        filteredItem(
            "spotify_search_approximate",
            Res.string.pref_spotify_artist_search_approximate
        ) { title ->
            SwitchPref(
                text = title,
                value = spotifyArtistSearchApproximate,
                copyToSave = { copy(artistSearchApproximate = it) },
                enabled = altMetadataSource != null
            )
        }

        PlatformSpecificPrefs.prefDeezerApi(::filteredItem, deezerApi)

        filteredHeader("languages", Res.string.pref_locale, Icons.Translate)

        filteredItem("languages_locales", Res.string.pref_locale) { title ->
            val autoString = stringResource(Res.string.auto)

            val localesMap = remember(locale) {
                val autoEntry = mapOf("auto" to autoString)
                LocaleUtils.localesMap.let {
                    autoEntry + it
                }
            }

            DropdownPref(
                text = title,
                selectedValue = locale ?: "auto",
                values = localesMap.keys,
                toLabel = { localesMap[it] ?: autoString },
                copyToSave = {
                    val l = it.takeIf { it != "auto" }
                    LocaleUtils.setAppLocale(lang = l, maybeActivity)
                    localeChanged = true
                    this
                }
            )
        }

        filteredItem("languages_lastfm_wiki", Res.string.wiki_lang_selector) { title ->
            MultiSelectDropdownPref(
                text = title,
                checkedValues = wikiLangs,
                values = setOf("en") + Stuff.lastfmSupportedLanguageOverrides,
                toLabel = { LocaleUtils.langCodesMap[it] ?: it },
                toSummary = { it },
                copyToSave = { copy(wikiLangs = it.ifEmpty { setOf("en") }) },
                canReorder = true,
            )
        }

        filteredItem("translate", Res.string.pref_translate) { title ->
            TextPref(
                text = title,
                onClick = {
                    PlatformStuff.openInBrowser(Stuff.CROWDIN_URL)
                }
            )
        }

        filteredItem("translation_credits", Res.string.pref_translate_credits) { title ->
            TextPref(
                text = title,
                onClick = {
                    onNavigate(PanoRoute.Translators)
                }
            )
        }

        filteredHeader("imexport", Res.string.pref_imexport, Icons.SwapVert)

        filteredItem("export_backup", Res.string.pref_export) { title ->
            TextPref(
                text = title,
                summary = stringResource(Res.string.pref_export_desc),
                onClick = {
                    onNavigate(PanoRoute.Export)
                }
            )
        }

        filteredItem("import_restore", Res.string.pref_import) { title ->
            TextPref(
                text = title,
                onClick = {
                    onNavigate(PanoRoute.Import)
                }
            )
        }

        filteredHeader("services", Res.string.scrobble_services, Icons.Dns)

        AccountType.entries
            .filterNot {
                PlatformStuff.isTv && it == AccountType.FILE
            }
            .forEach { accountType ->
                val [strRes, formatRes] = accountTypeStringRes(accountType)
                filteredItem(
                    accountType.name,
                    strRes,
                    formatRes
                ) { title ->
                    AccountPref(
                        accountTypeLabel(accountType),
                        type = accountType,
                        userAccount = userAccounts[accountType],
                        onNavigate = onNavigate
                    )
                }
            }

        filteredItem(key = "delete", Res.string.delete_account) { title ->
            TextPref(
                text = title,
                onClick = {
                    onNavigate(PanoRoute.DeleteAccount)
                }
            )
        }

        filteredHeader("misc", Res.string.pref_misc, Icons.MoreHoriz)

        filteredItem("proxy", Res.string.proxy) { title ->
            val proxyText = proxy.host + ":" + proxy.port

            TextPref(
                text = title,
                summary = when (proxy.type) {
                    MainPrefs.ProxyPrefs.Type.HTTP -> "http://$proxyText"
                    MainPrefs.ProxyPrefs.Type.SOCKS5 -> "socks5://$proxyText"
                    MainPrefs.ProxyPrefs.Type.SYSTEM -> stringResource(Res.string.system)
                },
                onClick = {
                    onNavigate(PanoRoute.Modal.ProxyPref)
                }
            )
        }

        if (!PlatformStuff.noUpdateCheck) {
            filteredItem(
                MainPrefs::autoUpdates.name,
                Res.string.pref_notify_updates,
                null
            ) { title ->
                SwitchPref(
                    text = title,
                    value = checkForUpdates,
                    copyToSave = {
                        if (!it)
                            UpdaterWork.cancel()
                        else
                            UpdaterWork.schedule(true)

                        copy(autoUpdates = it)
                    }
                )
            }

            filteredItem("check_for_updates", Res.string.pref_check_updates, null) { title ->
                TextPref(
                    text = updateProgress?.message ?: title,
                    enabled = updateProgress == null,
                    onClick = {
                        if (updateProgress == null)
                            UpdaterWork.schedule(true)
                    }
                )
            }
        }

        if (!PlatformStuff.isTv) {
            filteredItem("automation_tasker", Res.string.automation) { title ->
                TextPref(
                    text = title,
                    onClick = {
                        onNavigate(PanoRoute.AutomationInfo)
                    },
                    locked = !isLicenseValid,
                )
            }
        }

        if (CrashReporterConfig.isAvailable) {
            filteredItem(
                "crash_crashlytics",
                Res.string.pref_crashlytics_enabled
            ) { title ->
                SwitchPref(
                    text = title,
                    summary = stringResource(Res.string.crashlytics),
                    value = crashReporterEnabled,
                    copyToSave = {
                        crashReporterEnabled = it
                        CrashReporterConfig.isEnabled = it
                        this
                    }
                )
            }
        }

        PlatformSpecificPrefs.prefDesktopTouch(::filteredItem, desktopTouchMode)

        filteredHeader("about", Res.string.pref_about, Icons.Info)

        filteredItem(key = "oss_credits_licenses", Res.string.pref_oss_credits) { title ->
            TextPref(
                text = title,
                onClick = {
                    onNavigate(PanoRoute.OssCredits)
                }
            )
        }

        filteredItem(key = "privacy_policy", Res.string.pref_privacy_policy) { title ->
            TextPref(
                text = title,
                onClick = {
                    onNavigate(PanoRoute.PrivacyPolicy)
                }
            )
        }

        filteredItem(
            key = "about_version",
            Res.string.also_available_on,
            if (PlatformStuff.isDesktop)
                Res.string.android
            else
                Res.string.desktop
        ) { title ->
            TextPref(
                text = title,
                summary = Stuff.HOMEPAGE_URL + "\n" +
                        ("v" + BuildKonfig.VER_NAME + if (BuildKonfig.DEBUG) " (Debug)" else ""),
                onClick = {
                    onNavigate(PanoRoute.Modal.ShowLink(Stuff.HOMEPAGE_URL))
                }
            )
        }

        if (BuildKonfig.DEBUG) {
            filteredHeader("debug", Res.string.debug_menu, Icons.BugReport)

            filteredItem(MainPrefs::demoModeP.name, Res.string.demo_mode) { title ->
                SwitchPref(
                    text = title,
                    value = demoMode,
                    copyToSave = { copy(demoMode = it) }
                )
            }

            filteredItem("copy_sk", Res.string.copy_sk) { title ->
                val scope = rememberCoroutineScope()

                TextPref(
                    text = title,
                    onClick = {
                        scope.launch {
                            PlatformStuff.mainPrefs.data
                                .map { p ->
                                    p.scrobbleAccountsFiltered.firstOrNull {
                                        it.type == AccountType.LASTFM
                                    }?.authKey
                                }.first()
                                ?.let {
                                    PlatformStuff.copyToClipboard(it.value)
                                }
                        }
                    }
                )
            }

            filteredItem("delete_receipt", Res.string.delete_receipt) { title ->
                val scope = rememberCoroutineScope()

                TextPref(
                    text = title,
                    onClick = {
                        scope.launch {
                            mainPrefs.updateData {
                                it.copy(receipt = null, receiptSignature = null)
                            }
                        }
                    }
                )
            }
        }
    }
}

typealias FilteredItem = (
    key: String,
    titleRes: StringResource,
    formatRes: StringResource?,
    content: @Composable (title: String) -> Unit
) -> Unit

private data class TitleStringResource(
    val res: StringResource,
    val formatRes: StringResource?,
    var string: String? = null
)

