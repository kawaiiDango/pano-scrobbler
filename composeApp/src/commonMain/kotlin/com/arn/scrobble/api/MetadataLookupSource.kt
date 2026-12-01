package com.arn.scrobble.api

import com.arn.scrobble.api.lastfm.IHasImage
import com.arn.scrobble.api.lastfm.ImagesUrls
import kotlinx.serialization.Serializable

interface MetadataLookupSource {

    suspend fun searchTracks(
        q: String,
        limit: Int = DEFAULT_LIMIT,
        region: String = DEFAULT_REGION,
    ): Result<List<TrackItem>>

    suspend fun searchAlbums(
        q: String,
        limit: Int = DEFAULT_LIMIT,
        region: String = DEFAULT_REGION,
    ): Result<List<AlbumItem>>

    suspend fun searchArtists(
        q: String,
        limit: Int = DEFAULT_LIMIT,
        region: String = DEFAULT_REGION,
    ): Result<List<ArtistItem>>

    suspend fun albumById(
        id: String,
        region: String = DEFAULT_REGION,
    ): Result<AlbumItem?>

    suspend fun artistById(
        id: String,
        region: String = DEFAULT_REGION,
    ): Result<ArtistItem?>

    val source: MetadataLookupEntity.Source

    private companion object {
        const val DEFAULT_REGION = "US"
        const val DEFAULT_LIMIT = 10 // 10 is the max allowed for Spotify
    }
}


sealed interface MetadataLookupEntity {
    val id: String
    val name: String
    val source: Source

    enum class Source {
        deezer, spotify
    }
}


@Serializable
data class ArtistItem(
    override val id: String,
    override val name: String,
    override val image: ImagesUrls?,
    override val source: MetadataLookupEntity.Source
) : MetadataLookupEntity, IHasImage

@Serializable
data class TrackItem(
    override val id: String,
    override val name: String,
    val album: AlbumItem?,
    val artists: List<ArtistItem>,
    override val source: MetadataLookupEntity.Source
) : MetadataLookupEntity

@Serializable
data class AlbumItem(
    override val id: String,
    override val name: String,
    val artists: List<ArtistItem>,
    override val image: ImagesUrls?,
    override val source: MetadataLookupEntity.Source
) : MetadataLookupEntity, IHasImage

