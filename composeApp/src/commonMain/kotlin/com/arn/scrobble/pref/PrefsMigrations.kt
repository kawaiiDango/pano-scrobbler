package com.arn.scrobble.pref

import androidx.datastore.core.DataMigration
import com.arn.scrobble.api.MetadataLookupEntity


class MainPrefsMigration6 : DataMigration<MainPrefs> {
    private val version = 7

    override suspend fun shouldMigrate(currentData: MainPrefs) =
        currentData.version < version

    override suspend fun migrate(currentData: MainPrefs): MainPrefs {
        return if (currentData.changelogSeenHashcode == null) // first install
            currentData.copy(
                version = version,
            )
        // keep altMetadataSource = spotifyApi for existing installations
        else
            currentData.copy(
                altMetadataSource = MetadataLookupEntity.Source.spotify.name.takeIf { currentData.spotifyApi },
                version = version,
            )
    }

    override suspend fun cleanUp() {

    }
}

class MainPrefsMigration8 : DataMigration<MainPrefs> {
    private val version = 8

    override suspend fun shouldMigrate(currentData: MainPrefs) =
        currentData.version < version

    override suspend fun migrate(currentData: MainPrefs) =
        currentData.copy(
            pinnedFriends = currentData.pinnedFriends.mapValues { [_, users] ->
                users.map {
                    it.copy(isSelf = false)
                }
            },
            version = version
        )

    override suspend fun cleanUp() {
    }
}
