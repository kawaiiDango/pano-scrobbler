package com.arn.scrobble.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arn.scrobble.api.MetadataLookupEntity
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.api.lastfm.Album
import com.arn.scrobble.api.lastfm.Artist
import com.arn.scrobble.api.lastfm.IHasImage
import com.arn.scrobble.api.lastfm.MusicEntry
import com.arn.scrobble.db.CustomMetadataMapping
import com.arn.scrobble.db.PanoDb
import com.arn.scrobble.utils.PlatformFile
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ImageSearchVM(
    private val musicEntry: MusicEntry,
    private val originalMusicEntry: MusicEntry?
) : ViewModel() {
    private val _searchTerm =
        MutableStateFlow<Pair<String, MetadataLookupEntity.Source?>>("" to null)
    private val _searchResults = MutableStateFlow<List<MetadataLookupEntity>?>(null)
    val searchResultsWithImages = _searchResults.map {
        it?.filter { item ->
            item is IHasImage && item.image != null
        }
    }
    private val _searchError = MutableStateFlow<Throwable?>(null)
    val searchError = _searchError.asStateFlow()
    private val hasRedirect =
        (musicEntry is Artist && originalMusicEntry is Artist && musicEntry.name != originalMusicEntry.name) ||
                (musicEntry is Album && originalMusicEntry is Album &&
                        (musicEntry.name != originalMusicEntry.name ||
                                musicEntry.artist!!.name != originalMusicEntry.artist!!.name))

    private val _existingMappings = MutableStateFlow<List<CustomMetadataMapping>>(emptyList())
    val existingMappings = _existingMappings.asStateFlow()
    private val searchType = if (musicEntry is Album) Stuff.TYPE_ALBUMS else Stuff.TYPE_ARTISTS

    init {
        viewModelScope.launch {
            val country = PlatformStuff.mainPrefs.data.map { it.spotifyCountryP }.first()

            _searchTerm
                .filterNot { (term, source) -> term.isBlank() || source == null }
                .collectLatest { (term, source) ->
                    val requester = source?.let { Requesters.getAltMetadataRequester(it) }
                        ?: return@collectLatest

                    val results = when (searchType) {
                        Stuff.TYPE_ALBUMS ->
                            requester.searchAlbums(
                                term,
                                region = country,
                            )

                        Stuff.TYPE_ARTISTS ->
                            requester.searchArtists(
                                term,
                                region = country,
                            )

                        else -> throw IllegalArgumentException("Invalid search type: $searchType")
                    }
                    results.onSuccess {
                        _searchResults.value = it
                        _searchError.value = null
                    }.onFailure { e ->
                        _searchResults.value = null
                        _searchError.value = e
                    }
                }
        }

        viewModelScope.launch {
            val customMapping = withContext(Dispatchers.IO) {
                when (musicEntry) {
                    is Album -> PanoDb.db.getCustomMetadataMappingsDao()
                        .searchAlbum(musicEntry.artist!!.name, musicEntry.name)

                    is Artist -> PanoDb.db.getCustomMetadataMappingsDao()
                        .searchArtist(musicEntry.name)

                    else -> null
                }
            }

            val customMappingOrig = if (hasRedirect)
                withContext(Dispatchers.IO) {
                    when (originalMusicEntry) {
                        is Album -> PanoDb.db.getCustomMetadataMappingsDao()
                            .searchAlbum(originalMusicEntry.artist!!.name, musicEntry.name)

                        is Artist -> PanoDb.db.getCustomMetadataMappingsDao()
                            .searchArtist(originalMusicEntry.name)

                        else -> null
                    }
                }
            else
                null

            _existingMappings.value = listOfNotNull(customMapping, customMappingOrig)
        }
    }

    fun search(term: String, source: MetadataLookupEntity.Source) {
        _searchTerm.value = term to source
    }

    fun deleteExistingMappings() {
        if (existingMappings.value.isNotEmpty()) {
            existingMappings.value
                .filter {
                    it.source == CustomMetadataMapping.FILE_SOURCE
                }.forEach {
                    PlatformFile(it.path).releasePersistableUriPermission(readWrite = false)

                    viewModelScope.launch {
                        withContext(Dispatchers.IO) {
                            PanoDb.db.getCustomMetadataMappingsDao().delete(it)
                        }
                    }
                }
        }
    }

    fun insertCustomMappings(
        item: MetadataLookupEntity?,
        fileUri: String?,
    ) {
        fun createCustomMapping(
            musicEntry: MusicEntry,
            item: MetadataLookupEntity,
        ): CustomMetadataMapping = when (musicEntry) {
            is Album -> CustomMetadataMapping(
                artist = musicEntry.artist!!.name,
                album = musicEntry.name,
                path = item.id,
                source = item.source.name
            )

            is Artist -> CustomMetadataMapping(
                artist = musicEntry.name,
                path = item.id,
                source = item.source.name
            )

            else -> throw IllegalArgumentException("Invalid item type: $musicEntry")
        }

        fun createCustomMapping(
            musicEntry: MusicEntry,
            fileUri: String
        ): CustomMetadataMapping = when (musicEntry) {
            is Album -> CustomMetadataMapping(
                artist = musicEntry.artist!!.name,
                album = musicEntry.name,
                path = fileUri,
                source = CustomMetadataMapping.FILE_SOURCE
            )

            is Artist -> CustomMetadataMapping(
                artist = musicEntry.name,
                path = fileUri,
                source = CustomMetadataMapping.FILE_SOURCE
            )

            else -> throw IllegalArgumentException("Invalid item type: $musicEntry")
        }

        val mappings = mutableListOf<CustomMetadataMapping>()
        if (item != null)
            mappings += createCustomMapping(musicEntry, item)
        else if (fileUri != null)
            mappings += createCustomMapping(musicEntry, fileUri)

        // revoke uri permission for existing mappings
        existingMappings.value.filter {
            it.source == CustomMetadataMapping.FILE_SOURCE
        }.forEach {
            PlatformFile(it.path).releasePersistableUriPermission(false)
        }

        // create another mapping for the redirected artist/album
        if (hasRedirect && originalMusicEntry != null) {
            if (item != null)
                mappings += createCustomMapping(originalMusicEntry, item)
            else if (fileUri != null)
                mappings += createCustomMapping(originalMusicEntry, fileUri)
        }

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                PanoDb.db.getCustomMetadataMappingsDao()
                    .insert(mappings)
            }
        }
    }

    fun setImage(platformFile: PlatformFile) {
        try {
            platformFile.takePersistableUriPermission(readWrite = false)

            insertCustomMappings(null, platformFile.uri)
        } catch (e: SecurityException) {
            viewModelScope.launch {
                Stuff.globalExceptionFlow.emit(e)
            }
        }
    }
}
