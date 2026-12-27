package com.arn.scrobble.api

import co.touchlab.kermit.Logger
import com.arn.scrobble.api.cache.CacheStrategy
import com.arn.scrobble.api.file.FileScrobblable
import com.arn.scrobble.api.lastfm.Album
import com.arn.scrobble.api.lastfm.ApiException
import com.arn.scrobble.api.lastfm.Artist
import com.arn.scrobble.api.lastfm.GnuFm
import com.arn.scrobble.api.lastfm.LastFm
import com.arn.scrobble.api.lastfm.MusicEntry
import com.arn.scrobble.api.lastfm.PageAttr
import com.arn.scrobble.api.lastfm.PageResult
import com.arn.scrobble.api.lastfm.ScrobbleData
import com.arn.scrobble.api.lastfm.Track
import com.arn.scrobble.api.lastfm.User
import com.arn.scrobble.api.listenbrainz.ListenBrainz
import com.arn.scrobble.api.pleroma.Pleroma
import com.arn.scrobble.api.teal.Teal
import com.arn.scrobble.charts.ListeningActivity
import com.arn.scrobble.charts.TimePeriod
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.Stuff.stateInWithCache
import com.arn.scrobble.utils.VariantStuff
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable


abstract class Scrobblable(val userAccount: UserAccountSerializable) {

    abstract suspend fun updateNowPlaying(scrobbleData: ScrobbleData): Result<ScrobbleResult>

    abstract suspend fun scrobble(scrobbleData: ScrobbleData): Result<ScrobbleResult>

    abstract suspend fun scrobble(scrobbleDatas: List<ScrobbleData>): Result<ScrobbleResult>

    abstract suspend fun loveOrUnlove(
        scrobbleData: ScrobbleData,
        love: Boolean
    ): Result<ScrobbleResult>

    abstract suspend fun delete(track: Track): Result<Unit>

    abstract suspend fun getRecents(
        page: Int,
        username: String = userAccount.user.name,
        cached: Boolean = false,
        from: Long = -1,
        to: Long = -1,
        includeNowPlaying: Boolean = false,
        limit: Int = 50,
    ): Result<PageResult<Track>>

    abstract suspend fun getLoves(
        page: Int,
        username: String = userAccount.user.name,
        cacheStrategy: CacheStrategy = CacheStrategy.NETWORK_ONLY,
        limit: Int = 50,
    ): Result<PageResult<Track>>

    abstract suspend fun getFriends(
        page: Int,
        username: String = userAccount.user.name,
        cached: Boolean = false,
        limit: Int = 50,
    ): Result<PageResult<User>>

    abstract suspend fun loadDrawerData(username: String): Result<DrawerData>?

    abstract suspend fun getCharts(
        type: Int,
        timePeriod: TimePeriod,
        page: Int,
        username: String = userAccount.user.name,
        cacheStrategy: CacheStrategy = CacheStrategy.CACHE_FIRST,
        limit: Int = if (timePeriod.lastfmPeriod != null || timePeriod.listenBrainzRange != null) 50 else -1,
    ): Result<PageResult<out MusicEntry>>

    abstract suspend fun getListeningActivity(
        timePeriod: TimePeriod,
        user: UserCached?,
        cacheStrategy: CacheStrategy = CacheStrategy.NETWORK_ONLY,
    ): ListeningActivity


    suspend fun getChartsWithStonks(
        type: Int,
        timePeriod: TimePeriod,
        prevTimePeriod: TimePeriod?,
        page: Int,
        username: String = userAccount.user.name,
        networkOnly: Boolean = false,
        limit: Int = if (timePeriod.lastfmPeriod != null || timePeriod.listenBrainzRange != null) 50 else -1,
    ): Result<PageResult<out MusicEntry>> {
        Logger.i { this::getChartsWithStonks.name + " $type timePeriod: $timePeriod prevTimePeriod: $prevTimePeriod" }

        // remove play counts and all the extra data
        fun toHashableEntry(entry: MusicEntry): MusicEntry = when (entry) {
            is Artist -> Artist(entry.name)

            is Album -> Album(entry.name, artist = Artist(entry.artist!!.name))

            is Track -> Track(
                entry.name,
                artist = Artist(entry.artist.name),
                album = entry.album?.let { Album(it.name) })
        }

        val prevCharts =
            if (prevTimePeriod != null && userAccount.type == AccountType.LASTFM)
                getCharts(
                    type,
                    prevTimePeriod,
                    1,
                    username,
                    CacheStrategy.CACHE_FIRST_ONE_DAY,
                    -1
                ).getOrNull()
            else
                null

        val prevChartsMap = prevCharts?.entries?.associate {
            toHashableEntry(it) to it.rank!!
        } ?: emptyMap()

        val cacheStrategy = if (networkOnly)
            CacheStrategy.NETWORK_ONLY
        else
            CacheStrategy.CACHE_FIRST

        val currentCharts = getCharts(type, timePeriod, page, username, cacheStrategy, limit)

        val doStonks =
            (limit == -1 || page * limit < (0.7 * prevChartsMap.size)) && (prevChartsMap.isNotEmpty())

        currentCharts
            .onSuccess { pr ->
                pr.entries.forEach {
                    val hashableEntry = toHashableEntry(it)
                    val prevRank = prevChartsMap[hashableEntry]
                    if (doStonks) {
                        it.stonksDelta = if (prevRank != null)
                            prevRank - it.rank!!
                        else
                            Int.MAX_VALUE
                    }
                }
            }
        return currentCharts
    }

    fun <T> createEmptyPageResult() = PageResult(
        PageAttr(1, 1, 0),
        listOf<T>(),
    )
}

data class ScrobbleResult(val ignored: Boolean, val msid: String? = null)

@Serializable
enum class AccountType(val id: Int) {
    LASTFM(0),
    LISTENBRAINZ(3),
    LIBREFM(1),
    CUSTOM_LISTENBRAINZ(4),
    CUSTOM_LISTENBRAINZ_2(8),
    CUSTOM_LISTENBRAINZ_3(9),
    GNUFM(2),

    //    MALOJA(5),
    TEALFM(10),
    PLEROMA(6),
    FILE(7);

    val isCustom get() = this == CUSTOM_LISTENBRAINZ || this == CUSTOM_LISTENBRAINZ_2 || this == CUSTOM_LISTENBRAINZ_3 || this == GNUFM
}

object Scrobblables {
    private val scrobblablesCache = hashMapOf<UserAccountSerializable, Scrobblable>()

    // todo remove this non-suspend version
    val currentAccount = PlatformStuff.mainPrefs.data
        .stateInWithCache(Stuff.appScope) { p -> p.scrobbleAccountsFiltered.find { it.type == p.currentAccountType } }

    suspend fun all(): Collection<Scrobblable> {
        val accounts =
            PlatformStuff.mainPrefs.data.first().scrobbleAccountsFiltered.distinctBy { it.type }

        if (scrobblablesCache.keys != accounts) {
            synchronized(scrobblablesCache) {
                // delete all scrobblables that are not in the accounts list
                // was getting ConcurrentModificationException here, so use @Synchronized
                scrobblablesCache.keys.removeIf { it !in accounts }

                // create new scrobblables for the accounts that are not in the cache
                accounts.forEach { userAccount ->
                    if (userAccount !in scrobblablesCache) {
                        scrobblablesCache[userAccount] = accountToScrobblable(userAccount)
                    }
                }
            }
        }

        return scrobblablesCache.values
    }

    suspend fun current(): Scrobblable? {
        val currentAccountType = PlatformStuff.mainPrefs.data.first().currentAccountType
        return all().firstOrNull { it.userAccount.type == currentAccountType }
    }

    suspend fun deleteAllByType(type: AccountType) {
        PlatformStuff.mainPrefs.updateData {
            // includes the accounts that can't be opened here, they are kept as they are
            val remainingAccounts = it.scrobbleAccounts.filterNot { it.type == type }
            val usableAccounts = remainingAccounts.filterNot { it.authKey.isUnavailable }
            var currentAccountType = it.currentAccountType
            if (usableAccounts.find { it.type == currentAccountType } == null) {
                // if current account type is not in the list, set it to the first one
                currentAccountType = usableAccounts.firstOrNull()?.type ?: AccountType.LASTFM
            }
            val remainingDrawerData = it.drawerData.filterKeys { it != type }

            it.copy(
                scrobbleAccounts = remainingAccounts,
                drawerData = remainingDrawerData,
                currentAccountType = currentAccountType,
                cookies = if (type == AccountType.LASTFM)
                    emptyMap()
                else
                    it.cookies
            )
        }

        VariantStuff.restoreCredentialsBackend.store()
    }

    suspend fun upsert(userAccount: UserAccountSerializable) {
        PlatformStuff.mainPrefs.updateData {
            val accounts = it.scrobbleAccounts.toMutableList()

            // different type, but the exact same api url
            if (accounts.any { it.type != userAccount.type && !it.authKey.isUnavailable && it.apiRoot == userAccount.apiRoot }) {
                throw ApiException(-1, "Account already exists")
            }

            val updateIndex = accounts.indexOfFirst { it.type == userAccount.type }
            if (updateIndex >= 0) {
                accounts[updateIndex] = userAccount
            } else {
                accounts.add(userAccount)
            }

            it.copy(
                scrobbleAccounts = accounts,
                currentAccountType = userAccount.type
            )
        }

        VariantStuff.restoreCredentialsBackend.store()
    }

    private fun accountToScrobblable(userAccount: UserAccountSerializable): Scrobblable {
        return when (userAccount.type) {
            AccountType.LASTFM -> LastFm(userAccount)
            AccountType.LIBREFM,
            AccountType.GNUFM,
                -> GnuFm(userAccount)

            AccountType.LISTENBRAINZ,
            AccountType.CUSTOM_LISTENBRAINZ,
            AccountType.CUSTOM_LISTENBRAINZ_2,
            AccountType.CUSTOM_LISTENBRAINZ_3,
                -> ListenBrainz(userAccount)

            AccountType.PLEROMA -> Pleroma(userAccount)

            AccountType.FILE -> FileScrobblable(userAccount)
            AccountType.TEALFM -> Teal(userAccount)
        }
    }
}