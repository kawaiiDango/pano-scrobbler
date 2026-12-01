package com.arn.scrobble.api.deezer

import com.arn.scrobble.api.AlbumItem
import com.arn.scrobble.api.ArtistItem
import com.arn.scrobble.api.MetadataLookupEntity
import com.arn.scrobble.api.MetadataLookupSource
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.api.Requesters.getResult
import com.arn.scrobble.api.TrackItem
import com.arn.scrobble.api.lastfm.ImagesUrls
import io.ktor.client.request.parameter
import kotlinx.serialization.Serializable

class DeezerRequester : MetadataLookupSource {
    private val client get() = Requesters.genericKtorClient

    override suspend fun searchTracks(
        q: String,
        limit: Int,
        region: String
    ) =
        client.getResult<DeezerSearchResponse<DeezerTrack>>("https://api.deezer.com/search/track") {
//            parameter("q", "artist:\"$artist\" track:\"$track\"") // {"data":[],"total":0}
            parameter("q", q)
            parameter("order", "RANKING")
            parameter("limit", limit)
        }.map {
            it.data.map { it.toTrackItem() }
        }

    override suspend fun searchAlbums(
        q: String,
        limit: Int,
        region: String
    ) =
        client.getResult<DeezerSearchResponse<DeezerAlbum>>("https://api.deezer.com/search/album") {
            parameter("q", q)
            parameter("order", "RANKING")
            parameter("limit", limit)
        }.map {
            it.data.map { it.toAlbumItem() }
        }

    override suspend fun searchArtists(
        q: String,
        limit: Int,
        region: String
    ) =
        client.getResult<DeezerSearchResponse<DeezerArtist>>("https://api.deezer.com/search/artist") {
            parameter("q", q)
            parameter("order", "RANKING")
            parameter("limit", limit)
        }.map {
            it.data.map { it.toArtistItem() }
        }

    override suspend fun albumById(
        id: String,
        region: String
    ): Result<AlbumItem> {
        return client.getResult<DeezerAlbum>("https://api.deezer.com/album/$id")
            .map { it.toAlbumItem() }
    }

    override suspend fun artistById(
        id: String,
        region: String
    ) =
        client.getResult<DeezerArtist>("https://api.deezer.com/artist/$id")
            .map { it.toArtistItem() }

    override val source = MetadataLookupEntity.Source.deezer

    private fun String?.skipPlaceholderImage(): String? = this?.takeUnless {
        it.isBlank() ||
                "/images/artist//" in it ||
                "/images/cover//" in it ||
                DEEZER_EMPTY_HASH in it
    }

    private fun createImageUrls(medium: String?, large: String?): ImagesUrls? {
        val med = medium.skipPlaceholderImage()
        val large = large.skipPlaceholderImage() ?: med
        return if (med == null || large == null) null
        else ImagesUrls(med, large)
    }

    private fun DeezerTrack.toTrackItem() = TrackItem(
        id = id.toString(),
        name = title,
        album = album.toAlbumItem(),
        artists = listOf(artist.toArtistItem()),
        source = source,
    )

    private fun DeezerAlbum.toAlbumItem() = AlbumItem(
        id = id.toString(),
        name = title,
        artists = listOfNotNull(artist?.toArtistItem()),
        image = createImageUrls(cover_medium, cover_big),
        source = source,
    )

    private fun DeezerArtist.toArtistItem() = ArtistItem(
        id = id.toString(),
        name = name,
        image = createImageUrls(picture_medium, picture_big),
        source = source,
    )

    @Serializable
    private data class DeezerSearchResponse<T>(
        val data: List<T>,
        val total: Int
    ) {
        init {
            if (total > 0 && data.isEmpty()) {
                // geo-blocked response
                throw IllegalStateException("Invalid Deezer search response")
            }
        }
    }

    @Serializable
    private data class DeezerTrack(
        val id: Long,
        val title: String,
        val duration: Int,
        val artist: DeezerArtist,
        val album: DeezerAlbum,
        val contributors: List<DeezerArtist>? = null,
    )

    @Serializable
    private data class DeezerArtist(
        val id: Long,
        val name: String,
        val picture_medium: String?,
        val picture_big: String?,
    )

    @Serializable
    private data class DeezerAlbum(
        val id: Long,
        val title: String,
        val cover_medium: String?,
        val cover_big: String?,
        val artist: DeezerArtist? = null, // /search/track does not have this
    )

    private companion object {
        const val DEEZER_EMPTY_HASH = "d41d8cd98f00b204e9800998ecf8427e"
    }

}