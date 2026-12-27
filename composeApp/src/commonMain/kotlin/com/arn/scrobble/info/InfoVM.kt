package com.arn.scrobble.info

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.api.Scrobblables
import com.arn.scrobble.api.ScrobbleEverywhere
import com.arn.scrobble.api.lastfm.Album
import com.arn.scrobble.api.lastfm.Artist
import com.arn.scrobble.api.lastfm.LastFm
import com.arn.scrobble.api.lastfm.MusicEntry
import com.arn.scrobble.api.lastfm.ScrobbleData
import com.arn.scrobble.api.lastfm.Track
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext


class InfoVM(
    initialEntry: MusicEntry,
    username: String,
) : ViewModel() {

    private val _infoMap = MutableStateFlow<Map<Int, MusicEntry>?>(null)
    val infoMap = _infoMap.asStateFlow()
    private val _infoLoaded = MutableStateFlow(false)
    val infoLoaded = _infoLoaded.asStateFlow()
    private val _lang = MutableStateFlow<String?>(null)
    lateinit var originalEntriesMap: Map<Int, MusicEntry>

    private val _userTags = MutableStateFlow<Map<Int, Set<String>>>(emptyMap())
    val userTags = _userTags.asStateFlow()
    val userTagsHistory = PlatformStuff.mainPrefs.data.map { it.tagHistory }.stateIn(
        viewModelScope,
        SharingStarted.Lazily,
        emptyList()
    )

    init {
        viewModelScope.launch {
            val _username =
                if (PlatformStuff.mainPrefs.data.map { it.currentAccountType }
                        .first() == AccountType.LASTFM)
                    username
                else
                    null

            val infos = createInitialData(initialEntry)

            _userTags.emit(emptyMap())
            _infoMap.emit(infos)

            val useLastFm = PlatformStuff.mainPrefs.data
                .map { it.lastfmApiAlways || it.currentAccountType == AccountType.LASTFM }
                .first()

            if (useLastFm) {
                _lang.value =
                    PlatformStuff.mainPrefs.data.map { it.wikiLangs.firstOrNull() }.first()

                _lang.collectLatest { lang ->
                    _infoLoaded.emit(false)
                    _infoMap.value = withContext(Dispatchers.IO) {
                        fetchInfos(infos, _username, lang.takeIf { it != "en" })
                    }
                    _infoLoaded.emit(true)
                }
            } else {
                _infoLoaded.emit(true)
            }
        }
    }

    fun setLoved(track: Track, loved: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            ScrobbleEverywhere.loveOrUnlove(ScrobbleData.fromTrack(track), loved)
        }
    }

    fun setLang(lang: String) {
        _lang.value = lang
    }

    private fun createInitialData(entryp: MusicEntry): Map<Int, MusicEntry> {
        val entriesMap = mutableMapOf<Int, MusicEntry>()

        when (entryp) {
            is Track -> {
                val entry = entryp.copy(playcount = null, listeners = null)
                entriesMap[Stuff.TYPE_TRACKS] = entry.copy(album = null)
                entriesMap[Stuff.TYPE_ARTISTS] = entry.artist
                entry.album?.let { entriesMap[Stuff.TYPE_ALBUMS] = it.copy(artist = entry.artist) }
            }

            is Album -> {
                val entry = entryp.copy(playcount = null, listeners = null)
                entriesMap[Stuff.TYPE_ALBUMS] = entry
                entriesMap[Stuff.TYPE_ARTISTS] = entry.artist!!
            }

            is Artist -> {
                entriesMap[Stuff.TYPE_ARTISTS] = entryp.copy(playcount = null, listeners = null)
            }
        }
        originalEntriesMap = entriesMap

        return entriesMap
    }

    private suspend fun fetchInfos(
        infoMapp: Map<Int, MusicEntry>,
        username: String?,
        lang: String?,
    ) = supervisorScope {
        val infoMap = infoMapp.toMutableMap()

        var album = infoMap[Stuff.TYPE_ALBUMS] as? Album
        val artist = infoMap[Stuff.TYPE_ARTISTS] as? Artist
        val track = infoMap[Stuff.TYPE_TRACKS] as? Track

        var trackFetched: Track? = null

        if (track != null) {
            Requesters.lastfmUnauthedRequester.getTrackInfo(track, username, lang = lang)
                .onSuccess {
                    infoMap[Stuff.TYPE_TRACKS] = it
                    trackFetched = it
                    if (album == null)
                        album = it.album
                }
        }

        if (artist != null) {
            Requesters.lastfmUnauthedRequester.getArtistInfo(artist, username, lang = lang)
                .onSuccess {
                    infoMap[Stuff.TYPE_ARTISTS] = it
                }
        }

        if (trackFetched?.album?.artist != null && trackFetched.album.artist.name.lowercase() != artist?.name?.lowercase()) {
            Requesters.lastfmUnauthedRequester.getArtistInfo(
                trackFetched.album.artist,
                username,
                lang = lang
            )
                .onSuccess {
                    infoMap[Stuff.TYPE_ALBUM_ARTISTS] = it
                }
        }

        if (album != null) {
            Requesters.lastfmUnauthedRequester.getAlbumInfo(album, username, lang = lang)
                .onSuccess {
                    infoMap[Stuff.TYPE_ALBUMS] = it
                }
        }

        infoMap.toMap()
    }

    // user tags

    fun loadUserTagsIfNeeded(type: Int) {
        if (type in userTags.value)
            return
        val entry = infoMap.value?.get(type) ?: return

        viewModelScope.launch(Dispatchers.IO) {
            populateTagHistoryIfNeeded()

            val tags = (Scrobblables.current() as? LastFm)
                ?.getUserTagsFor(entry)
                ?.map {
                    it.toptags.tag.map { it.name }
                        .toSet()
                }
                ?.getOrNull() ?: emptySet()

            _userTags.value += (type to tags)

        }
    }

    fun clearUserTags(type: Int) {
        _userTags.value -= type
    }

    fun deleteUserTag(type: Int, tag: String) {
        val existingTags = userTags.value[type] ?: return
        val entry = infoMap.value?.get(type) ?: return

        viewModelScope.launch(Dispatchers.IO) {
            val tags = existingTags.filter { it != tag }.toSet()
            _userTags.value += (type to tags)

            (Scrobblables.current() as? LastFm)
                ?.removeUserTagFor(entry, tag)

        }
    }

    fun addUserTag(type: Int, newTags: String) {
        val existingTags = userTags.value[type] ?: return
        val entry = infoMap.value?.get(type) ?: return

        viewModelScope.launch(Dispatchers.IO) {
            val newTagsList = splitTags(newTags)

            if (newTagsList.isEmpty())
                return@launch

            val tags = existingTags + newTagsList

            _userTags.value += (type to tags)

            PlatformStuff.mainPrefs.updateData {
                it.copy(
                    tagHistory = (it.tagHistory + newTagsList).distinct()
                        .take(Stuff.MAX_HISTORY_ITEMS)
                )
            }

            (Scrobblables.current() as? LastFm)
                ?.addUserTagsFor(entry, newTagsList.joinToString(","))
        }
    }

    private suspend fun populateTagHistoryIfNeeded() {
        val mainPrefs = PlatformStuff.mainPrefs
        if (mainPrefs.data.map { it.userTopTagsFetched }.first()) return

        (Scrobblables.current() as? LastFm)
            ?.userGetTopTags(limit = 20)
            ?.map { it.toptags.tag }
            ?.onSuccess {
                val tags = it.reversed().map { it.name }
                mainPrefs.updateData {
                    it.copy(tagHistory = tags, userTopTagsFetched = true)
                }
            }
    }

    private fun splitTags(tags: String) = tags.split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}