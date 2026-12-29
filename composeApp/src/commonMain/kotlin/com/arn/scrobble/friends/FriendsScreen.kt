package com.arn.scrobble.friends

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes.Companion.Cookie7Sided
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedToggleButton
import androidx.compose.material3.OutlinedToggleButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.result.ResultEffect
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import co.touchlab.kermit.Logger
import com.arn.scrobble.api.UserCached
import com.arn.scrobble.api.lastfm.Track
import com.arn.scrobble.billing.LocalLicenseValidState
import com.arn.scrobble.icons.DragHandle
import com.arn.scrobble.icons.Error
import com.arn.scrobble.icons.History
import com.arn.scrobble.icons.Icons
import com.arn.scrobble.icons.Keep
import com.arn.scrobble.icons.KeepOff
import com.arn.scrobble.icons.KeyboardArrowDown
import com.arn.scrobble.icons.KeyboardArrowUp
import com.arn.scrobble.icons.OpenInBrowser
import com.arn.scrobble.icons.Search
import com.arn.scrobble.main.PanoPullToRefresh
import com.arn.scrobble.navigation.PanoRoute
import com.arn.scrobble.navigation.PanoTab
import com.arn.scrobble.navigation.PullToRefreshResult
import com.arn.scrobble.ui.AutoRefreshEffect
import com.arn.scrobble.ui.AvatarOrInitials
import com.arn.scrobble.ui.DraggableItem
import com.arn.scrobble.ui.ListLoadError
import com.arn.scrobble.ui.MusicEntryListItem
import com.arn.scrobble.ui.PanoDropdownMenu
import com.arn.scrobble.ui.PanoLazyColumn
import com.arn.scrobble.ui.PanoPullToRefreshStateForTab
import com.arn.scrobble.ui.dragContainer
import com.arn.scrobble.ui.emptyText
import com.arn.scrobble.ui.getMusicEntryPlaceholderItem
import com.arn.scrobble.ui.myColors
import com.arn.scrobble.ui.rememberDragDropState
import com.arn.scrobble.ui.shimmerWindowBounds
import com.arn.scrobble.utils.LocaleUtils.format
import com.arn.scrobble.utils.PanoTimeFormatter
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.following
import pano_scrobbler.composeapp.generated.resources.from
import pano_scrobbler.composeapp.generated.resources.move_down
import pano_scrobbler.composeapp.generated.resources.move_up
import pano_scrobbler.composeapp.generated.resources.network_error
import pano_scrobbler.composeapp.generated.resources.no_friends
import pano_scrobbler.composeapp.generated.resources.num_scrobbles_noti
import pano_scrobbler.composeapp.generated.resources.pin
import pano_scrobbler.composeapp.generated.resources.profile
import pano_scrobbler.composeapp.generated.resources.scrobbles
import pano_scrobbler.composeapp.generated.resources.search
import pano_scrobbler.composeapp.generated.resources.since_time
import pano_scrobbler.composeapp.generated.resources.sort
import pano_scrobbler.composeapp.generated.resources.track
import pano_scrobbler.composeapp.generated.resources.unpin
import kotlin.time.Duration.Companion.seconds

private const val PINNED_PREFIX = "pinned_"
private const val UNPINNED_PREFIX = "unpinned_"

@Composable
fun FriendsScreen(
    user: UserCached,
    pullToRefreshState: PullToRefreshState,
    onSetRefreshing: (PanoPullToRefreshStateForTab) -> Unit,
    onNavigate: (PanoRoute) -> Unit,
    onTitleChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    showPinned: Boolean = LocalLicenseValidState.current && user.isSelf,
    viewModel: FriendsVM = viewModel(key = user.key<FriendsVM>()) { FriendsVM(user, showPinned) },
) {
    val scope = rememberCoroutineScope()
    val friends = viewModel.friends.collectAsLazyPagingItems()
    val totalFriends by viewModel.totalFriends.collectAsStateWithLifecycle()
    val friendsExtraDataMap by viewModel.friendsExtraDataMap.collectAsStateWithLifecycle()
    val friendsExtraDataMapState = remember { mutableStateMapOf<String, FriendExtraData>() }
    val pinnedFriends by viewModel.pinnedFriends.collectAsStateWithLifecycle()
    var pinnedFriendsReordered by remember { mutableStateOf(pinnedFriends.orEmpty()) }

    val pinnedUsernamesSet by remember(pinnedFriendsReordered) {
        mutableStateOf(pinnedFriends.orEmpty().map { it.name }.toSet())
    }
    val sortedFriends by viewModel.sortedFriends.collectAsStateWithLifecycle()
    val lastFriendsRefreshTime by viewModel.lastFriendsRefreshTime.collectAsStateWithLifecycle()
    var lastFriendsRecentsRefreshTime by rememberSaveable(lastFriendsRefreshTime) {
        mutableStateOf(lastFriendsRefreshTime)
    }
    val sortable by remember(
        friends.loadState.append,
        friends.itemCount,
        sortedFriends,
        friendsExtraDataMapState.size
    ) {
        derivedStateOf {
            friends.loadState.append is LoadState.NotLoading &&
                    friends.loadState.append.endOfPaginationReached &&
                    friends.itemCount > 1 &&
                    sortedFriends == null &&
                    friendsExtraDataMapState.size >= friends.itemCount
        }
    }

    val listState = rememberLazyListState()
    val dragDropState =
        rememberDragDropState(
            listState,
            onDragEnd = {
                pinnedFriendsReordered.let { viewModel.savePins(it) }
            }
        ) { fromIndex, toIndex ->
            pinnedFriendsReordered =
                viewModel.movePin(pinnedFriendsReordered, fromIndex, toIndex)
        }

    val followingText = stringResource(Res.string.following)

    LaunchedEffect(pinnedFriends) {
        val pf = pinnedFriends
        if (showPinned && pf != null) {
            pinnedFriendsReordered = pf
        }
    }

    LaunchedEffect(friendsExtraDataMap) {
        friendsExtraDataMapState.putAll(friendsExtraDataMap)
    }

    LaunchedEffect(totalFriends) {
        if (totalFriends > 0)
            onTitleChange("$followingText: " + totalFriends.format())
        else
            onTitleChange(followingText)
    }

    LaunchedEffect(listState, lastFriendsRecentsRefreshTime) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.key } }
            .collectLatest { visibleKeys ->
                visibleKeys
                    .filterIsInstance<String>()
                    .map { key ->
                        if (key.startsWith(PINNED_PREFIX))
                            key.removePrefix(PINNED_PREFIX)
                        else if (key.startsWith(UNPINNED_PREFIX))
                            key.removePrefix(UNPINNED_PREFIX)
                        else key
                    }
                    .forEach { username ->
                        val cachedData = friendsExtraDataMapState[username]
                        if (cachedData == null ||
                            (System.currentTimeMillis() - cachedData.lastUpdated > Stuff.FRIENDS_REFRESH_INTERVAL_S.seconds.inWholeMilliseconds)
                        ) {
                            Logger.d { "Loading extra data for friend: $username" }
                            viewModel.loadFriendsRecents(username)
                        }
                    }
            }
    }

    LifecycleResumeEffect(friends.loadState.refresh) {
        onSetRefreshing(
            if (friends.loadState.refresh is LoadState.Loading) {
                PanoPullToRefreshStateForTab.Refreshing
            } else {
                PanoPullToRefreshStateForTab.NotRefreshing
            }
        )

        onPauseOrDispose {
            onSetRefreshing(PanoPullToRefreshStateForTab.Disabled)
        }
    }


    ResultEffect<PullToRefreshResult> {
        if (it.tab == PanoTab.Following) {
            if (friends.loadState.refresh !is LoadState.Loading) {
                viewModel.markExtraDataAsStale()
                viewModel.clearSortedFriends()
                friends.refresh()
            }
        }
    }


    AutoRefreshEffect(
        firstPageLoadedTime = lastFriendsRecentsRefreshTime,
        interval = Stuff.FRIENDS_REFRESH_INTERVAL_S.seconds,
        doRefresh = {
            if (sortedFriends == null && listState.firstVisibleItemIndex < 4) {
                viewModel.markExtraDataAsStale()
                lastFriendsRecentsRefreshTime = System.currentTimeMillis()
                true
            } else {
                false
            }
        },
        lazyPagingItems = friends,
    )

    PanoPullToRefresh(
        state = pullToRefreshState,
        isRefreshing = friends.loadState.refresh is LoadState.Loading,
        modifier = modifier,
    ) {
        PanoLazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxSize()
                .dragContainer(dragDropState)
        ) {
            if (friends.loadState.refresh is LoadState.NotLoading &&
                friends.itemCount == 0 && pinnedFriendsReordered.isEmpty()
            )
                emptyText { stringResource(Res.string.no_friends) }

            if (sortedFriends != null) {
                items(
                    sortedFriends!!,
                    key = { UNPINNED_PREFIX + it.name }
                ) { friend ->
                    FriendItem(
                        friend,
                        extraData = friendsExtraDataMapState[friend.name],
                        canPinUnpin = false,
                        onNavigateToScrobbles = {
                            onNavigate(PanoRoute.OthersHomePager(it))
                        },
                        onNavigateToTrackInfo = { track, user ->
                            onNavigate(
                                PanoRoute.Modal.MusicEntryInfo(
                                    track = track,
                                    user = user,
                                )
                            )
                        },
                        modifier = Modifier.animateItem()
                    )
                }
                return@PanoLazyColumn // return early
            }

            itemsIndexed(
                pinnedFriendsReordered,
                key = { idx, friend -> PINNED_PREFIX + friend.name }
            ) { idx, friend ->
                DraggableItem(dragDropState, idx) { dragHandleModifier ->
                    FriendItem(
                        friend,
                        extraData = friendsExtraDataMapState[friend.name],
                        pinIndex = idx,
                        canPinUnpin = true,
                        onPinUnpin = { pin ->
                            if (pin && friend.name !in pinnedUsernamesSet)
                                viewModel.addPinAndSave(friend)
                            else if (!pin && friend.name in pinnedUsernamesSet)
                                viewModel.removePinAndSave(friend)
                        },
                        isLastPin = idx == pinnedFriendsReordered.size - 1,
                        onMove = { f, t ->
                            pinnedFriendsReordered =
                                viewModel.movePin(pinnedFriendsReordered, f, t)
                        },
                        onNavigateToScrobbles = {
                            onNavigate(PanoRoute.OthersHomePager(it))
                        },
                        onNavigateToTrackInfo = { track, user ->
                            onNavigate(
                                PanoRoute.Modal.MusicEntryInfo(
                                    track = track,
                                    user = user,
                                )
                            )
                        },
                        dragHandleModifier = dragHandleModifier
                    )
                }
            }

            items(
                friends.itemCount,
                key = friends.itemKey { UNPINNED_PREFIX + it.name }
            ) { idx ->
                val friend = friends[idx]

                if (friend == null) {
                    FriendItemShimmer(
                        modifier = Modifier.animateItem()
                    )
                } else {
                    FriendItem(
                        friend,
                        extraData = friendsExtraDataMapState[friend.name],
                        canPinUnpin = user.isSelf,
                        onPinUnpin = { pin ->
                            if (showPinned) {
                                if (pin && friend.name !in pinnedUsernamesSet)
                                    viewModel.addPinAndSave(friend)
                                else if (!pin && friend.name in pinnedUsernamesSet)
                                    viewModel.removePinAndSave(friend)
                            } else {
                                onNavigate(PanoRoute.Billing)
                            }
                        },
                        onNavigateToScrobbles = {
                            onNavigate(PanoRoute.OthersHomePager(it))
                        },
                        onNavigateToTrackInfo = { track, user ->
                            onNavigate(
                                PanoRoute.Modal.MusicEntryInfo(
                                    track = track,
                                    user = user,
                                )
                            )
                        },
                        modifier = Modifier.animateItem()
                    )
                }
            }

            friends.apply {
                when {
                    loadState.refresh is LoadState.Loading &&
                            pinnedFriendsReordered.size == pinnedFriends?.size // has loaded from disk
                        -> {
                        items(8) { // don't put key here, top items are not scrolled to initially, otherwise
                            FriendItemShimmer(
                                modifier = Modifier.animateItem()
                            )
                        }
                    }

                    loadState.hasError -> {
                        val error = when {
                            loadState.refresh is LoadState.Error -> loadState.refresh as LoadState.Error
                            loadState.append is LoadState.Error -> loadState.append as LoadState.Error
                            else -> null
                        }

                        if (error != null) {
                            item {
                                ListLoadError(
                                    modifier = Modifier.animateItem(),
                                    throwable = error.error,
                                    onRetry = { retry() })
                            }
                        }
                    }
                }
            }

            if (sortable) {
                item {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                    ) {
                        OutlinedButton(
                            shapes = ButtonDefaults.shapes(),
                            onClick = {
                                viewModel.sortByTime(friends.itemSnapshotList.items)
                                scope.launch { listState.animateScrollToItem(0) }
                            },
                            modifier = Modifier
                                .padding(16.dp)
                        ) {
                            Text(text = stringResource(Res.string.sort))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendItemShimmer(
    modifier: Modifier = Modifier
) {
    val friend = remember {
        UserCached(
            name = " ",
            url = "",
            realname = "",
            country = "",
            registeredTime = 0L,
            largeImage = "",
            isSelf = false,
        )
    }
    FriendItem(
        friend,
        forShimmer = true,
        extraData = null,
        canPinUnpin = false,
        onNavigateToScrobbles = {},
        onNavigateToTrackInfo = { _, _ -> },
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FriendItem(
    friend: UserCached,
    extraData: FriendExtraData?,
    canPinUnpin: Boolean,
    onNavigateToScrobbles: (UserCached) -> Unit,
    onNavigateToTrackInfo: (Track, UserCached) -> Unit,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
    forShimmer: Boolean = false,
    pinIndex: Int? = null,
    onPinUnpin: (Boolean) -> Unit = {},
    onMove: (Int, Int) -> Unit = { _, _ -> },
    isLastPin: Boolean = false,
) {
    val playCount = extraData?.playCount
    val track = extraData?.track
    val scope = rememberCoroutineScope()
    var detailsShown by remember { mutableStateOf(false) }
    val avatarShape = if (pinIndex == null) CircleShape else Cookie7Sided.toShape()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        OutlinedToggleButton(
            checked = detailsShown,
            onCheckedChange = {
                detailsShown = it
            },
            colors = OutlinedToggleButtonDefaults.myColors(),
            shapes = ToggleButtonDefaults.shapesFor(ToggleButtonSize.Small).let {
                it.copy(shape = it.pressedShape)
            },
            border = null,
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            enabled = !forShimmer,
            modifier = Modifier
                .width(84.dp)
                .then(if (canPinUnpin) dragHandleModifier else Modifier)
        ) {
            Box(
                modifier = Modifier.fillMaxWidth()
            ) {
                if (pinIndex != null) {
                    Icon(
                        imageVector = Icons.DragHandle,
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                ) {
                    AvatarOrInitials(
                        avatarUrl = friend.largeImage,
                        avatarName = friend.name,
                        textStyle = MaterialTheme.typography.titleLarge,
                        modifier = Modifier
                            .width(72.dp)
                            .aspectRatio(1f)
                            .clip(avatarShape)
                            .shimmerWindowBounds(forShimmer)
                            .then(
                                if (pinIndex != null)
                                    Modifier.border(
                                        width = 2.dp,
                                        color = LocalContentColor.current,
                                        shape = avatarShape
                                    )
                                else
                                    Modifier
                            )
                    )

                    Text(
                        text = if (Stuff.isInDemoMode) "user" else friend.name,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        fontWeight = if (pinIndex != null)
                            FontWeight.Bold
                        else
                            null,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                    )
                }
            }
        }

        if (extraData?.errorMessage != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Error,
                    contentDescription = stringResource(Res.string.network_error),
                )

                Text(
                    text = extraData.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            MusicEntryListItem(
                entry = track ?: getMusicEntryPlaceholderItem(Stuff.TYPE_TRACKS, showDate = true),
                onEntryClick = {
                    if (track != null)
                        onNavigateToTrackInfo(track, friend)
                },
                forShimmer = track == null,
                modifier = Modifier
                    .shimmerWindowBounds(track == null)
            )
        }

        if (detailsShown) {
            PanoDropdownMenu(
                expanded = true,
                onDismissRequest = { detailsShown = false },
                headerContent = {
                    MenuDefaults.DropdownMenuGroupLabel {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                        ) {
                            Text(
                                text = friend.realname.ifEmpty { friend.name },
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                            )

                            if (friend.country.isNotEmpty() && friend.country != "None")
                                Text(
                                    text = stringResource(
                                        Res.string.from,
                                        friend.country + " " + Stuff.getCountryFlag(friend.country)
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )

                            if (playCount != null) {
                                Text(
                                    text = pluralStringResource(
                                        Res.plurals.num_scrobbles_noti,
                                        playCount,
                                        playCount.format()
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }

                            if (friend.registeredTime > Stuff.TIME_2002)
                                Text(
                                    stringResource(
                                        Res.string.since_time,
                                        PanoTimeFormatter.day(friend.registeredTime)
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                        }
                    }
                }
            ) {
                if (pinIndex != null) {
                    custom {
                        PinControls(
                            isPinned = true,
                            onPinUnpin = onPinUnpin,
                            onMoveUp = if (pinIndex > 0) {
                                {
                                    onMove(pinIndex, pinIndex - 1)
                                }
                            } else
                                null,
                            onMoveDown = if (!isLastPin) {
                                {
                                    onMove(pinIndex, pinIndex + 1)
                                }
                            } else
                                null,
                        )
                    }
                }

                item(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.History,
                            contentDescription = null,
                        )
                    },
                    text = {
                        Text(stringResource(Res.string.scrobbles))
                    },
                    onClick = {
                        detailsShown = false
                        onNavigateToScrobbles(friend)
                    },
                )

                if (pinIndex == null && canPinUnpin) {
                    item(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Keep,
                                contentDescription = null,
                            )
                        },
                        text = {
                            Text(stringResource(Res.string.pin))
                        },
                        onClick = {
                            onPinUnpin(true)
                        },
                    )
                }

                if (track is Track) {
                    item(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Search,
                                contentDescription = null,
                            )
                        },
                        text = {
                            Text(
                                stringResource(Res.string.search) + ": " +
                                        stringResource(Res.string.track)
                            )
                        },
                        onClick = {
                            detailsShown = false

                            scope.launch {
                                PlatformStuff.launchSearchIntent(track, null)
                            }
                        },
                    )
                }

                if (friend.url.isNotEmpty() && !PlatformStuff.isTv) {
                    item(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.OpenInBrowser,
                                contentDescription = null,
                            )
                        },
                        text = {
                            Text(
                                stringResource(Res.string.profile)
                            )
                        },
                        onClick = {
                            detailsShown = false

                            PlatformStuff.openInBrowser(friend.url)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PinControls(
    isPinned: Boolean,
    onPinUnpin: (Boolean) -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(
            ButtonGroupDefaults.ConnectedSpaceBetween,
            Alignment.CenterHorizontally
        ),
    ) {
        if (isPinned) {
            FilledTonalToggleButton(
                enabled = onMoveUp != null,
                checked = false,
                onCheckedChange = {
                    onMoveUp?.invoke()
                },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes()
            ) {
                Icon(
                    imageVector =
                        Icons.KeyboardArrowUp,
                    contentDescription = stringResource(Res.string.move_up),
                )
            }
        }

        FilledTonalToggleButton(
            checked = isPinned,
            onCheckedChange = {
                onPinUnpin(!isPinned)
            },
            shapes = ButtonGroupDefaults.connectedMiddleButtonShapes()
        ) {
            Icon(
                imageVector = if (isPinned) Icons.KeepOff else Icons.Keep,
                contentDescription = stringResource(
                    if (isPinned) Res.string.unpin else Res.string.pin
                )
            )
        }

        if (isPinned) {
            FilledTonalToggleButton(
                enabled = onMoveDown != null,
                checked = false,
                onCheckedChange = {
                    onMoveDown?.invoke()
                },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()
            ) {
                Icon(
                    imageVector = Icons.KeyboardArrowDown,
                    contentDescription = stringResource(Res.string.move_down),
                )
            }
        }
    }
}