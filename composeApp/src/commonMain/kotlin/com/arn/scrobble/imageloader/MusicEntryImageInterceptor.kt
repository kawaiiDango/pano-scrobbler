package com.arn.scrobble.imageloader

import androidx.collection.LruCache
import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ImageResult
import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.api.lastfm.Album
import com.arn.scrobble.api.lastfm.Artist
import com.arn.scrobble.api.lastfm.Track
import com.arn.scrobble.db.CustomMetadataMapping
import com.arn.scrobble.db.PanoDb
import com.arn.scrobble.utils.PlatformStuff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

class MusicEntryImageInterceptor : Interceptor {

    private val delayMs = 400L
    private val musicEntryCache by lazy { LruCache<String, FetchedImageUrls>(500) }
    private val semaphore = Semaphore(1)
    private val customMappingsDao by lazy { PanoDb.db.getCustomMetadataMappingsDao() }
    private val artistSearchApproximate by lazy { PlatformStuff.mainPrefs.data.map { it.artistSearchApproximate } }
    private val altMetadataSource by lazy { PlatformStuff.mainPrefs.data.map { it.altMetadataSourceP } }

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val musicEntryImageReq =
            chain.request.data as? MusicEntryImageReq ?: return chain.proceed()

        val fetchedImageUrls = resolveUrls(musicEntryImageReq)

        val fetchedImageUrl = if (musicEntryImageReq.isHeroImage) {
            fetchedImageUrls?.largeImage ?: fetchedImageUrls?.mediumImage
        } else {
            fetchedImageUrls?.mediumImage
        }

        val request = chain.request.newBuilder()
            .data(fetchedImageUrl ?: "")
            .listener(
                onError = { req, err ->
                    // cache the errors too, to avoid repeated failed fetches
                    // e.g. coil3.network.HttpException: HTTP 404
                    val httpException = err.throwable as? HttpException
                    if (httpException != null && httpException.response.code >= 400) {
                        val key = MusicEntryReqKeyer.genKey(musicEntryImageReq)
                        musicEntryCache.put(key, FetchedImageUrls(null))
                    }
                }
            )
            .build()

        return chain.withRequest(request).proceed()
    }

    private suspend fun requester() =
        altMetadataSource.first()
            ?.let { Requesters.getAltMetadataRequester(it) }

    suspend fun resolveUrls(musicEntryImageReq: MusicEntryImageReq): FetchedImageUrls? {
        suspend fun <T> networkCallWithSemaphore(block: suspend () -> Result<T>): Result<T>? {
            return if (!musicEntryImageReq.allowNetwork) null
            else
                semaphore.withPermit {
                    delay(delayMs.milliseconds)
                    block()
                }
        }

        suspend fun CustomMetadataMapping.lookupById(): FetchedImageUrls? {
            if (source == CustomMetadataMapping.FILE_SOURCE)
                return FetchedImageUrls(path)

            val requester = requester() ?: return null

            if (source != requester.source.name)
                return null

            return networkCallWithSemaphore {
                if (album.isNotEmpty())
                    requester.albumById(path)
                else
                    requester.artistById(path)
            }
                ?.map { FetchedImageUrls(it?.image?.medium, it?.image?.large) }
                ?.recover { FetchedImageUrls(null) }
                ?.getOrNull()
        }

        suspend fun customAlbumArtMapping(
            artistName: String,
            albumName: String
        ): FetchedImageUrls? =
            customMappingsDao.searchAlbum(artistName, albumName)?.lookupById()

        val entry = musicEntryImageReq.musicEntry
        val key = MusicEntryReqKeyer.genKey(musicEntryImageReq)
        val cachedOptional = musicEntryCache[key]

        if (cachedOptional != null) {
            return cachedOptional
        }

        val fetchedImageUrls = withContext(Dispatchers.IO) {
            when (entry) {
                is Artist -> {
                    val customMapping = customMappingsDao.searchArtist(entry.name)
                    val imageUrls = if (customMapping != null) {
                        customMapping.lookupById()
                    } else {
                        val requester = requester()
                        if (requester != null) {
                            networkCallWithSemaphore {
                                requester.searchArtists(
                                    entry.name,
                                    region = PlatformStuff.mainPrefs.data.map { it.spotifyCountryP }
                                        .first(),
                                    limit = 3
                                )
                            }
                                ?.recover { emptyList() }
                                ?.getOrNull()
                                .let { artists ->
                                    val caseInsensitiveMatch = artists?.find {
                                        it.name.equals(entry.name, ignoreCase = true) &&
                                                it.image != null
                                    }

                                    val approximateMatch = artists?.firstOrNull()

                                    val artistItem = if (artistSearchApproximate.first())
                                        caseInsensitiveMatch ?: approximateMatch
                                    else
                                        caseInsensitiveMatch

                                    if (artistItem != null)
                                        FetchedImageUrls(
                                            artistItem.image?.medium,
                                            artistItem.image?.large
                                        )
                                    else if (artists != null)
                                        FetchedImageUrls(null)
                                    else
                                        null
                                }
                        } else
                            null
                    }
                    imageUrls
                }

                is Album,
                is Track -> {
                    val album = when (entry) {
                        is Album -> entry
                        is Track -> entry.album
                    }

                    val artist = when (entry) {
                        is Track -> entry.album?.artist ?: entry.artist
                        is Album -> entry.artist
                    }
                    var fetchedAlbumImageUrls: FetchedImageUrls? = null

                    val customMappingUrls = if (album != null && artist != null) {
                        customAlbumArtMapping(artist.name, album.name)
                    } else {
                        null
                    }

                    if (customMappingUrls != null) {
                        fetchedAlbumImageUrls = customMappingUrls
                    } else {
                        val needFetch =
                            album?.image?.medium == null || album.image.medium.contains(StarMapper.STAR_PATTERN)

                        if (!needFetch) {
                            fetchedAlbumImageUrls =
                                FetchedImageUrls(album.image.medium, album.image.large)
                        } else if (musicEntryImageReq.fetchAlbumInfoIfMissing &&
                            musicEntryImageReq.accountType == AccountType.LASTFM
                        ) {
                            val dao = PanoDb.db.getSeenEntitiesDao()
                            val seenAlbum = when (entry) {
                                is Album -> {
                                    dao.getAlbumWithFetchedArt(
                                        entry.artist!!.name,
                                        entry.name
                                    )
                                }

                                is Track -> {
                                    val bestAlbums = dao.getBestAlbumsForTrack(
                                        entry.artist.name,
                                        entry.name
                                    )

                                    val bestAlbumWithArt =
                                        bestAlbums.firstOrNull {
                                            it.artUpdatedAt != null &&
                                                    it.artUrl?.contains(StarMapper.STAR_PATTERN) == false
                                        }

                                    bestAlbumWithArt ?: bestAlbums.firstOrNull()
                                }
                            }

                            if (seenAlbum != null)
                                fetchedAlbumImageUrls = if (seenAlbum.artUrl != null)
                                    FetchedImageUrls.upgradeStoredUrl(seenAlbum.artUrl)
                                else FetchedImageUrls(null)

                            // if the image from cache was still a placeholder, don't do a lookup

                            when (entry) {
                                is Album -> {
                                    if (seenAlbum == null) {
                                        fetchedAlbumImageUrls = networkCallWithSemaphore {
                                            Requesters.lastfmUnauthedRequester.getAlbumInfo(entry)
                                        }?.map {
                                            FetchedImageUrls(it.image?.medium, it.image?.large)
                                        }?.recover {
                                            FetchedImageUrls(null)
                                        }?.getOrNull()
                                    }
                                }

                                is Track -> {
                                    if (seenAlbum == null) {
                                        val t = dao.getTrack(
                                            entry.artist.name,
                                            entry.name
                                        )
                                        fetchedAlbumImageUrls = if (t?.trackInfoFetchedAt == null) {
                                            networkCallWithSemaphore {
                                                Requesters.lastfmUnauthedRequester.getTrackInfo(
                                                    entry
                                                )
                                            }?.map {
                                                FetchedImageUrls(
                                                    it.album?.image?.medium,
                                                    it.album?.image?.large
                                                )
                                            }?.recover {
                                                FetchedImageUrls(null)
                                            }?.getOrNull()
                                        } else
                                            FetchedImageUrls(null)
                                    } else {
                                        val customMapping = customAlbumArtMapping(
                                            seenAlbum.artist,
                                            seenAlbum.album
                                        )

                                        if (customMapping != null) {
                                            fetchedAlbumImageUrls = customMapping
                                        } else {
                                            if (seenAlbum.artUpdatedAt == null) {
                                                fetchedAlbumImageUrls = networkCallWithSemaphore {
                                                    Requesters.lastfmUnauthedRequester.getAlbumInfo(
                                                        Album(
                                                            seenAlbum.album,
                                                            Artist(entry.artist.name)
                                                        )
                                                    )
                                                }?.map {
                                                    FetchedImageUrls(
                                                        it.image?.medium,
                                                        it.image?.large
                                                    )
                                                }?.recover {
                                                    FetchedImageUrls(null)
                                                }?.getOrNull()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    fetchedAlbumImageUrls
                }
            }
        }

        if (fetchedImageUrls != null)
            musicEntryCache.put(key, fetchedImageUrls)

        return fetchedImageUrls
    }

    fun clearCacheForEntry(req: MusicEntryImageReq) {
        val key = MusicEntryReqKeyer.genKey(req)
        musicEntryCache.remove(key)

        if (req.musicEntry is Album) {
            // remove all tracks of the album
            val nullAlbumKey = key.replaceFirst("|album=${req.musicEntry.name}", "|album=null")

            musicEntryCache.snapshot().keys
                .filter { it.startsWith("$key|") || it.startsWith("$nullAlbumKey|") }
                .forEach { musicEntryCache.remove(it) }
        }
    }

    data class FetchedImageUrls(val mediumImage: String?, val largeImage: String?) {
        constructor(singleSizeImg: String?) : this(singleSizeImg, singleSizeImg)

        companion object {
            fun upgradeStoredUrl(storedUrl: String): FetchedImageUrls {
                var url = storedUrl
                val largeUrl: String

                val domain = url.removePrefix("https://").substringBefore("/")
                if ("lastfm" in domain.substringBefore(".") && domain.endsWith(".fastly.net")) {
                    url = url.replaceFirst(
                        "https://lastfm.freetls.fastly.net/",
                        "https://lastfm-img.freetls.fastly.net/"
                    )

                    if (arrayOf(".jpg", ".jpeg", ".png").any { url.endsWith(it) })
                        url = url.substringBeforeLast(".") + ".webp"

                    largeUrl = url.replaceFirst("300x300", "600x600")
                } else
                    largeUrl = url

                return FetchedImageUrls(url, largeUrl)
            }
        }
    }
}