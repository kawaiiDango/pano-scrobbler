package com.arn.scrobble.api.spotify

import com.arn.scrobble.BuildKonfig
import com.arn.scrobble.api.AlbumItem
import com.arn.scrobble.api.ArtistItem
import com.arn.scrobble.api.MetadataLookupEntity
import com.arn.scrobble.api.MetadataLookupSource
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.api.Requesters.getResult
import com.arn.scrobble.api.Requesters.parseJsonBody
import com.arn.scrobble.api.TrackItem
import com.arn.scrobble.api.invalidatableLazy
import com.arn.scrobble.api.lastfm.ImagesUrls
import com.arn.scrobble.utils.Stuff
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.parameters
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

class SpotifyRequester : MetadataLookupSource {
    private val _client = invalidatableLazy {
        Requesters.genericKtorClient.config {
            install(Auth) {
                val refreshToken = Stuff.xorWithKey(
                    BuildKonfig.SPOTIFY_REFRESH_TOKEN,
                    BuildKonfig.APP_ID
                )

                bearer {
                    loadTokens {
                        BearerTokens(
                            "null",
                            refreshToken
                        )
                    }

                    refreshTokens {
                        val tokenResponse = client.submitForm(
                            url = "https://accounts.spotify.com/api/token",
                            formParameters = parameters {
                                append("grant_type", "client_credentials")
                            }
                        ) {
                            markAsRefreshTokenRequest()

                            header(
                                HttpHeaders.Authorization,
                                "Basic $refreshToken"
                            )
                        }.parseJsonBody<SpotifyTokenResponse>()

                        BearerTokens(
                            tokenResponse.access_token,
                            refreshToken
                        )
                    }

                    sendWithoutRequest {
                        when (it.url.host) {
                            "accounts.spotify.com" -> false
                            else -> true
                        }
                    }
                }
            }
        }
    }

    private val client by _client

    fun invalidateClient() = _client.invalidate()

    private val hasRefreshToken = BuildKonfig.SPOTIFY_REFRESH_TOKEN.isNotBlank()

    private inline fun <R> withRefreshToken(block: () -> Result<R>): Result<R> =
        if (hasRefreshToken) {
            block()
        } else {
            Result.failure(IllegalStateException("Spotify API key is not configured"))
        }

    private suspend inline fun <reified T> search(
        query: String,
        type: SpotifySearchType,
        market: String,
        limit: Int, // 10 is the max now
    ) = withRefreshToken {
        client.getResult<SpotifySearchResponse<T>>("https://api.spotify.com/v1/search") {
            parameter("q", query)
            parameter("type", type.name)
            parameter("limit", limit.coerceAtMost(10))
            parameter("market", market)
        }
    }

    override suspend fun searchTracks(q: String, limit: Int, region: String) =
        search<SpotifyTrack>(
            q,
            SpotifySearchType.track,
            region,
            limit
        ).map {
            it.results.items.map { it.toTrackItem() }
        }


    override suspend fun searchAlbums(q: String, limit: Int, region: String) =
        search<SpotifyAlbum>(
            q,
            SpotifySearchType.album,
            region,
            limit
        ).map { it.results.items.map { it.toAlbumItem() } }

    override suspend fun searchArtists(q: String, limit: Int, region: String) =
        search<SpotifyArtist>(
            q,
            SpotifySearchType.artist,
            region,
            limit
        ).map { it.results.items.map { it.toArtistItem() } }

    override suspend fun artistById(id: String, region: String) = withRefreshToken {
        client.getResult<SpotifyArtist>("https://api.spotify.com/v1/artists/$id") {
            parameter("market", region)
        }.map { it.toArtistItem() }
    }

    override suspend fun albumById(
        id: String,
        region: String
    ) = withRefreshToken {
        client.getResult<SpotifyAlbum>("https://api.spotify.com/v1/albums/$id") {
            parameter("market", region)
        }.map { it.toAlbumItem() }
    }

    override val source = MetadataLookupEntity.Source.spotify

    private fun createImageUrls(images: List<SpotifyImage>?): ImagesUrls? {
        val med = images?.getOrNull(images.size - 2)?.url
        val large = images?.firstOrNull()?.url ?: med

        return if (med == null || large == null) null
        else ImagesUrls(med, large)
    }

    private fun SpotifyTrack.toTrackItem() = TrackItem(
        id = id,
        name = name,
        album = album?.toAlbumItem(),
        artists = artists.map { it.toArtistItem() },
        source = source,
    )

    private fun SpotifyAlbum.toAlbumItem() = AlbumItem(
        id = id,
        name = name,
        artists = artists.map { it.toArtistItem() },
        image = createImageUrls(this.images),
        source = source,
    )

    private fun SpotifyArtist.toArtistItem() = ArtistItem(
        id = id,
        name = name,
        image = createImageUrls(this.images),
        source = source,
    )


    @Serializable
    private data class SpotifySearchItems<T>(
        val items: List<T>,
        val total: Int,
    )

    private enum class SpotifySearchType {
        track, artist, album
    }

    @Serializable
    private data class SpotifyTokenResponse(
        val access_token: String,
        val expires_in: Int,
    )

    @Serializable
    private data class SpotifySearchResponse<T>(
        @JsonNames("artists", "albums", "tracks")
        val results: SpotifySearchItems<T> = SpotifySearchItems(emptyList(), 0),
    )

    @Serializable
    data class SpotifyArtist(
        val id: String,
        val name: String,
        val images: List<SpotifyImage>? = null,
    )

    @Serializable
    data class SpotifyImage(
        val height: Int,
        val url: String,
        val width: Int
    )

    @Serializable
    data class SpotifyTrack(
        val id: String,
        val name: String,
        val album: SpotifyAlbum?,
        val artists: List<SpotifyArtist>
    )

    @Serializable
    data class SpotifyAlbum(
        val id: String,
        val name: String,
        val artists: List<SpotifyArtist>,
        val images: List<SpotifyImage>? = null,
    )
}