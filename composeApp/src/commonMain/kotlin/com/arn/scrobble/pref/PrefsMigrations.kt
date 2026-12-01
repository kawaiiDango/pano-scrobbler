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
        // keep spotifyApi = true for existing installations, but show prompt
        else
            currentData.copy(
                altMetadataSource = MetadataLookupEntity.Source.spotify.name.takeIf { currentData.spotifyApi },
                version = version,
            )
    }

    override suspend fun cleanUp() {

    }
}