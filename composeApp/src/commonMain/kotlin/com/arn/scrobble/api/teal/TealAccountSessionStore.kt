package com.arn.scrobble.api.teal

import com.arn.scrobble.api.UserAccountSerializable
import com.arn.scrobble.pref.PanoSecret
import java.io.IOException

/** Updates only the matching login, preserving concurrent settings changes and logout. */
internal class TealAccountSessionStore(
    private val sessionId: String,
    private val read: () -> UserAccountSerializable,
    private val update: suspend (UserAccountSerializable) -> Unit,
) : TealSessionStore {
    private fun current(): UserAccountSerializable {
        val account = read()
        // an account that can't be opened on this device counts as disconnected
        if (account.authKey.isUnavailable)
            throw IOException("teal.fm account was disconnected.")
        check(TealApiClient.json.decodeFromString<TealSession>(account.authKey.value).id == sessionId) {
            "teal.fm account changed. Retry with the current account."
        }
        return account
    }

    override suspend fun load() =
        TealApiClient.json.decodeFromString<TealSession>(current().authKey.value)

    override suspend fun save(session: TealSession) {
        check(session.id == sessionId)

        val userAccount = current().copy(
            authKey = PanoSecret(TealApiClient.json.encodeToString(session))
        )
        update(userAccount)
    }
}
