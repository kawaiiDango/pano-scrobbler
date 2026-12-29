package com.arn.scrobble.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import androidx.paging.filter
import com.arn.scrobble.api.Scrobblables
import com.arn.scrobble.api.UserCached
import com.arn.scrobble.api.UserCached.Companion.toUserCached
import com.arn.scrobble.api.lastfm.ApiException
import com.arn.scrobble.api.lastfm.LastFm
import com.arn.scrobble.ui.PanoSnackbarVisuals
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.redactedMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.getString
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.no_scrobbles
import pano_scrobbler.composeapp.generated.resources.pin_limit_reached
import kotlin.time.Duration.Companion.milliseconds


class FriendsVM(user: UserCached, private val showPinned: Boolean) : ViewModel() {
    private val mainPrefs = PlatformStuff.mainPrefs
    private val _friendsExtraDataMap = MutableStateFlow<Map<String, FriendExtraData>>(emptyMap())
    val friendsExtraDataMap = _friendsExtraDataMap.asStateFlow()
    private val _totalCount = MutableStateFlow(0)
    val totalFriends = _totalCount.asStateFlow()

    val pinnedFriends =
        if (showPinned)
            mainPrefs.data.map {
                it.pinnedFriends[it.currentAccountType] ?: emptyList()
            }
                .distinctUntilChanged()
                .map {
                    it.distinctBy { it.name } // hotfix for crash
                        .sortedBy { it.order }
                }
                .stateIn(viewModelScope, SharingStarted.Lazily, null)
        else
            MutableStateFlow<List<UserCached>>(emptyList()).asStateFlow()

    private val friendsRecentsMutex = Mutex()

    private val _lastFriendsRefreshTime = MutableStateFlow<Long?>(null)
    val lastFriendsRefreshTime = _lastFriendsRefreshTime.asStateFlow()
    private var pinnedFriendsUpdated = false

    val friends = Pager(
        config = PagingConfig(
            pageSize = Stuff.DEFAULT_PAGE_SIZE,
            initialLoadSize = Stuff.DEFAULT_PAGE_SIZE,
            prefetchDistance = 4,
            enablePlaceholders = true
        ),
        pagingSourceFactory = {
            FriendsPagingSource(
                user.name,
                onSetLastFriendsRefreshTime = { _lastFriendsRefreshTime.value = it },
                setTotal = { _totalCount.value = it }
            )
        }
    ).flow
        .cachedIn(viewModelScope)
        .combine(pinnedFriends.filterNotNull()) { pagingData, pinnedFriends ->
            val keysTillNow = pinnedFriends.map { it.name }.toMutableSet()
            val pinnedFriendsToUpdate = mutableListOf<UserCached>()
            val updatePins = !pinnedFriendsUpdated && showPinned

            val pd = pagingData.filter {
                val key = it.name
                val keep = key !in keysTillNow
                keysTillNow += key
                if (!keep && updatePins) {
                    pinnedFriendsToUpdate += it
                }
                keep
            }

            if (updatePins) {
                pinnedFriendsUpdated = true
                viewModelScope.launch {
                    updatePins(pinnedFriendsToUpdate, pinnedFriends)
                }
            }

            pd
        }
        .cachedIn(viewModelScope)

    private var loadedInitialCachedVersion = false
    private val _sortedFriends = MutableStateFlow<List<UserCached>?>(null)
    val sortedFriends = _sortedFriends.asStateFlow()

    suspend fun loadFriendsRecents(username: String) {
        if (friendsExtraDataMap.value[username]?.errorMessage != null) return

        delay(Stuff.FRIENDS_RECENTS_DELAY.milliseconds)

        _friendsExtraDataMap.value += username to friendsRecentsMutex.withLock {
            Scrobblables.current()!!.getRecents(
                1,
                username,
                limit = 1,
                includeNowPlaying = true,
            )
        }.mapCatching { pr ->
            if (pr.entries.isEmpty())
                throw ApiException(-1, getString(Res.string.no_scrobbles))

            FriendExtraData(
                track = pr.entries.first(),
                playCount = pr.attr.total,
                lastUpdated = System.currentTimeMillis()
            )
        }.getOrElse {
            FriendExtraData(
                track = null,
                playCount = null,
                lastUpdated = System.currentTimeMillis(),
                errorMessage = it.redactedMessage
            )
        }
    }

    fun addPinAndSave(user: UserCached) {
        if (!showPinned) return
        val pinnedFriends = pinnedFriends.value ?: return

        val newUser = user.copy(order = pinnedFriends.size)

        if (pinnedFriends.size < Stuff.MAX_PINNED_FRIENDS) {
            viewModelScope.launch {
                mainPrefs.updateData {
                    it.copy(
                        pinnedFriends = it.pinnedFriends +
                                (it.currentAccountType to (it.pinnedFriends.getOrDefault(
                                    it.currentAccountType, emptySet()
                                ) + newUser))
                    )
                }
            }
        } else {
            viewModelScope.launch {
                val snackbarData = PanoSnackbarVisuals(
                    getString(
                        Res.string.pin_limit_reached,
                        Stuff.MAX_PINNED_FRIENDS
                    ),
                    isError = true
                )
                Stuff.globalSnackbarFlow.emit(snackbarData)
            }
        }
    }

    fun removePinAndSave(user: UserCached) {
        viewModelScope.launch {
            mainPrefs.updateData {
                it.copy(
                    pinnedFriends = it.pinnedFriends +
                            (it.currentAccountType to (it.pinnedFriends.getOrDefault(
                                it.currentAccountType, emptySet()
                            ) - user))
                )
            }
        }
    }


    fun savePins(pinnedFriends: List<UserCached>) {
        viewModelScope.launch {
            mainPrefs.updateData {
                it.copy(pinnedFriends = it.pinnedFriends + (it.currentAccountType to pinnedFriends))
            }
        }
    }

    fun movePin(pinnedFriends: List<UserCached>, from: Int, to: Int): List<UserCached> {
        if (from < 0 || from >= pinnedFriends.size || to < 0 || to >= pinnedFriends.size) return pinnedFriends
        if (from == to) return pinnedFriends

        val newList = pinnedFriends.toMutableList()
        val friend = newList.removeAt(from)
        newList.add(to, friend)

        return newList.mapIndexed { index, it ->
            it.copy(order = index)
        }
    }

    fun sortByTime(friends: List<UserCached>) {
        val now = System.currentTimeMillis()
        _sortedFriends.value = friends.sortedByDescending {
            if (friendsExtraDataMap.value[it.name]?.errorMessage != null)
                0 //put users with errors at the end
            else
                friendsExtraDataMap.value[it.name]?.track?.date ?: now
        }
    }

    fun clearSortedFriends() {
        _sortedFriends.value = null
    }

    fun markExtraDataAsStale() {
        _friendsExtraDataMap.value = _friendsExtraDataMap.value.mapValues { (key, value) ->
            value.copy(lastUpdated = 0)
        }
    }

    private suspend fun updatePins(
        pinnedFriends: List<UserCached>,
        updatedPinnedFriends: List<UserCached>
    ) {
        if (!showPinned) return

        val lastfmSession = Scrobblables.current() as? LastFm ?: return
        var modifiedCount = 0
        val now = System.currentTimeMillis()
        val updatedPinnedFriendsNames = updatedPinnedFriends.map { it.name }.toSet()

        val otherPinnedFriends = pinnedFriends
            .filter { it.name !in updatedPinnedFriendsNames && now - it.lastUpdated > Stuff.PINNED_FRIENDS_CACHE_TIME }
            .map { userSerializable ->
                lastfmSession.userGetInfo(userSerializable.name)
                    .map { user ->
                        modifiedCount++
                        user.toUserCached(isSelf = false, order = userSerializable.order)
                    }.getOrDefault(userSerializable)
            }

        if (modifiedCount > 0) {
            mainPrefs.updateData {
                val currentAccountPinned = buildList {
                    addAll(updatedPinnedFriends)
                    addAll(otherPinnedFriends)
                    addAll(it.pinnedFriends[it.currentAccountType].orEmpty())
                }
                    .distinctBy { it.name } // newPinnedFriends wins on dupes
                    .sortedBy { it.order }

                it.copy(
                    pinnedFriends = it.pinnedFriends + (it.currentAccountType to currentAccountPinned)
                )
            }
        }
    }
}