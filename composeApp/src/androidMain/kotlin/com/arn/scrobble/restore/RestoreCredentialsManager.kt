package com.arn.scrobble.restore

import co.touchlab.kermit.Logger
import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.UserAccountSerializable
import com.arn.scrobble.api.UserCached
import com.arn.scrobble.pref.MainPrefs
import com.arn.scrobble.pref.PanoSecret
import com.arn.scrobble.restorecredentials.BaseRestoreCredentialsBackend
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.VariantStuff
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

object RestoreCredentialsManager {
    @Serializable
    private class SecretsBlob(
        // no defaults for v
        val v: Int,
        val accounts: List<Account> = emptyList(),
        val currentType: AccountType? = null,
        // only useful together, so they are only ever carried together
        val uploadApiUrl: String? = null,
        val uploadApiToken: String? = null,
    ) {
        @Serializable
        class Account(
            val type: AccountType,
            val user: UserCached,
            val authKey: String,
            val apiRoot: String? = null,
            val tlsTrustAll: Boolean = false,
            val canScrobble: Boolean = true,
        )
    }

    /**
     * @return null if there is nothing worth carrying over, that is, no usable login.
     */
    fun encode(prefs: MainPrefs): ByteArray? {
        val accounts = prefs.scrobbleAccountsFiltered
            .filter {
                it.type != AccountType.FILE &&
                        it.authKey.value.isNotEmpty()
            }
            .map {
                SecretsBlob.Account(
                    type = it.type,
                    user = it.user,
                    authKey = it.authKey.value,
                    apiRoot = it.apiRoot,
                    tlsTrustAll = it.tlsTrustAll,
                    canScrobble = it.canScrobble,
                )
            }

        if (accounts.isEmpty()) return null

        val upload = prefs.discordRpc
        val hasUpload = upload.uploadApiUrl.value.isNotEmpty() &&
                upload.uploadApiToken.value.isNotEmpty()

        val bytes = Stuff.myJson.encodeToString(
            SecretsBlob(
                v = 1,
                accounts = accounts,
                currentType = prefs.currentAccountType,
                uploadApiUrl = upload.uploadApiUrl.value.takeIf { hasUpload },
                uploadApiToken = upload.uploadApiToken.value.takeIf { hasUpload },
            )
        ).encodeToByteArray()

        return bytes
    }

    private fun decode(bytes: ByteArray): SecretsBlob? =
        try {
            Stuff.myJson.decodeFromString<SecretsBlob>(bytes.decodeToString())
        } catch (e: Exception) {
            Logger.w(e) { "The restored payload is unreadable" }
            null
        }

    /**
     * Fills in what this device is missing. Never replaces a login that works, because the
     * payload can be a day older than it, and a token that has been rotated since is dead.
     */
    private fun applyTo(prefs: MainPrefs, blob: SecretsBlob): MainPrefs {
        var accounts = prefs.scrobbleAccounts

        for (restored in blob.accounts) {
            val i = accounts.indexOfFirst { it.type == restored.type }

            val account = UserAccountSerializable(
                type = restored.type,
                user = restored.user,
                authKey = PanoSecret.from(restored.authKey),
                apiRoot = restored.apiRoot,
                tlsTrustAll = restored.tlsTrustAll,
                canScrobble = restored.canScrobble,
            )

            accounts = when {
                i < 0 -> accounts + account

                // The login didn't survive the move. The payload is newer than what Auto Backup
                // brought, so it also wins if that was another user.
                accounts[i].authKey.isUnavailable ->
                    accounts.toMutableList().also { it[i] = account }

                else -> accounts
            }
        }

        var discordRpc = prefs.discordRpc
        if (discordRpc.uploadApiUrl.value.isEmpty() &&
            discordRpc.uploadApiToken.value.isEmpty() &&
            blob.uploadApiUrl != null &&
            blob.uploadApiToken != null
        ) {
            discordRpc = discordRpc.copy(
                uploadApiUrl = PanoSecret.from(blob.uploadApiUrl),
                uploadApiToken = PanoSecret.from(blob.uploadApiToken),
            )
        }

        val usableTypes = accounts
            .filterNot { it.authKey.isUnavailable }
            .map { it.type }

        val currentAccountType = listOfNotNull(prefs.currentAccountType, blob.currentType)
            .firstOrNull { it in usableTypes }
            ?: usableTypes.firstOrNull()
            ?: prefs.currentAccountType

        return prefs.copy(
            scrobbleAccounts = accounts,
            discordRpc = discordRpc,
            currentAccountType = currentAccountType,
        )
    }

    private val backend: BaseRestoreCredentialsBackend?
        get() = VariantStuff.restoreCredentialsBackend.takeIf { it.isSupported }

    /**
     * For the first launch on a new device, when no background restore happened:
     * the device was offline during setup, or there was no app data backup.
     * Cheap, and safe to call on every launch.
     */
    fun launchFallbackRestore(scope: CoroutineScope) {
        if (backend == null) return

        scope.launch(Dispatchers.IO) {
            try {
                restoreIfNeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(e) { "Restoring logins failed" }
            }
        }
    }

    /** @return true if at least one login came back */
    suspend fun restoreIfNeeded(): Boolean {
        val backend = backend ?: return false

        val prefs = PlatformStuff.mainPrefs.data.first()

        // What Auto Backup leaves behind: logins that can't be opened on this device, or none
        val needsRestore = prefs.scrobbleAccounts.isEmpty() ||
                prefs.scrobbleAccounts.any { it.authKey.isUnavailable }
        if (!needsRestore) return false

        val blob = backend.load()?.let { decode(it) } ?: return false

        PlatformStuff.mainPrefs.updateData { applyTo(it, blob) }
        Logger.i { "Restored ${blob.accounts.size} login(s) from the previous device" }

        return true
    }
}
