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

/**
 * A secret that was never sealed is sealed by [PanoSecret]'s serializer on the next write, and
 * plaintext written by older versions is read as is. This migration only exists to force one
 * write, so that existing installs get their secrets sealed on the first launch instead of on the
 * next unrelated change.
 */
class MainPrefsMigrationSealSecrets : DataMigration<MainPrefs> {
    private val version = 8

    override suspend fun shouldMigrate(currentData: MainPrefs) =
        currentData.version < version

    override suspend fun migrate(currentData: MainPrefs) =
        currentData.copy(version = version)

    override suspend fun cleanUp() {
    }
}
