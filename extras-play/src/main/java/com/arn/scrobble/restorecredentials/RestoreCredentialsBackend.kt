package com.arn.scrobble.restorecredentials

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CreateRestoreCredentialRequest
import androidx.credentials.CreateRestoreCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetRestoreCredentialOption
import androidx.credentials.RestoreCredential
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.restorecredential.E2eeUnavailableException
import co.touchlab.kermit.Logger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

class RestoreCredentialsBackend(
    private val context: Context,
    override val restoreCredsTransform: suspend () -> ByteArray?,
) : BaseRestoreCredentialsBackend {

    // Main process only. Skip heavyweight Google Play Services in the bg process.
    // todo That also skips updated teal.fm refresh token updates.
    // todo fix redundancy and data length
    override val isSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            Application.getProcessName() == context.packageName

    private val maxPayloadBytes = 16 * 1024 // largeBlob limit, raw bytes

    private val credentialManager by lazy { CredentialManager.create(context) }

    // This file exists once this device has created its own restore key, and holds the hash of
    // the payload that was written to it last.
    // It must not be backed up, otherwise a new device would think it already has its own key.
    private val marker get() = File(context.noBackupFilesDir, "restore_credential_synced.txt")

    private val random = SecureRandom()

    override suspend fun store(): Boolean {
        val bytes = restoreCredsTransform()

        if (bytes == null) {
            clear()
            return false
        }

        if (bytes.size > maxPayloadBytes) return false

        val hash = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(bytes),
            Base64.NO_WRAP
        )
        if (marker.exists() && marker.readText() == hash) return true

        // The second round recreates the key if it vanished, for example after a cleared backup.
        repeat(2) {
            try {
                if (!marker.exists()) {
                    if (!createKey()) return false
                    marker.writeText("")
                }

                if (writeBlob(bytes)) {
                    marker.writeText(hash)
                    return true
                }
            } catch (e: CreateCredentialException) {
                Logger.w(e) { "Could not create the restore key" }
                return false
            } catch (e: GetCredentialException) {
                Logger.w(e) { "Could not write to the restore key" }
            }

            marker.delete()
        }

        return false
    }

    override suspend fun load(): ByteArray? {
        val requestJson = JSONObject()
            .put("challenge", randomBase64Url(32))
            .put("rpId", RP_ID)
            // Silent restore shows no biometric or PIN prompt, so user verification can't be required.
            .put("userVerification", "discouraged")
            .put("extensions", JSONObject().put("largeBlob", JSONObject().put("read", true)))
            .toString()

        val response = try {
            credentialManager.getCredential(
                context,
                GetCredentialRequest(listOf(GetRestoreCredentialOption(requestJson)))
            )
        } catch (_: NoCredentialException) {
            return null
        } catch (e: GetCredentialException) {
            Logger.w(e) { "Could not read the restore key" }
            return null
        }

        val credential = response.credential as? RestoreCredential ?: return null

        val blob = largeBlobResults(credential.authenticationResponseJson)
            ?.optString("blob", "")
            .orEmpty()

        return blob.takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.URL_SAFE) }
    }

    private suspend fun clear() {
        if (!marker.exists()) return

        // A default request only clears non-restore credential state, so both are needed. Also deletes the attached blob.
        try {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
            credentialManager.clearCredentialState(
                ClearCredentialStateRequest(ClearCredentialStateRequest.TYPE_CLEAR_RESTORE_CREDENTIAL)
            )
        } catch (e: ClearCredentialException) {
            Logger.w(e) { "Could not clear the restore key" }
        }

        marker.delete()
    }

    /** @return false if this device's Google Play services can't attach data to the key */
    private suspend fun createKey(): Boolean {
        val requestJson = JSONObject()
            .put("challenge", randomBase64Url(32))
            .put("rp", JSONObject().put("name", "Pano Scrobbler").put("id", RP_ID))
            .put(
                "user", JSONObject()
                    .put("id", randomBase64Url(16))
                    .put("name", "pano-scrobbler")
                    .put("displayName", "Pano Scrobbler")
            )
            .put(
                "pubKeyCredParams",
                JSONArray().put(JSONObject().put("type", "public-key").put("alg", -7))
            )
            .put("attestation", "none")
            .put(
                "authenticatorSelection", JSONObject()
                    .put("requireResidentKey", true)
                    .put("residentKey", "required")
                    .put("userVerification", "required")
            )
            // only negotiates support. Writing happens in writeBlob()
            .put(
                "extensions",
                JSONObject().put("largeBlob", JSONObject().put("support", "preferred"))
            )
            .toString()

        // Cloud backup needs a screen lock and backups turned on. Without them,
        // the key can still move over a direct device-to-device transfer.
        val response = try {
            create(requestJson, isCloudBackupEnabled = true)
        } catch (_: E2eeUnavailableException) {
            create(requestJson, isCloudBackupEnabled = false)
        }

        return largeBlobResults(response.responseJson)?.optBoolean("supported", false) == true
    }

    private suspend fun create(requestJson: String, isCloudBackupEnabled: Boolean) =
        credentialManager.createCredential(
            context,
            CreateRestoreCredentialRequest(requestJson, isCloudBackupEnabled)
        ) as CreateRestoreCredentialResponse

    private suspend fun writeBlob(payload: ByteArray): Boolean {
        val requestJson = JSONObject()
            .put("challenge", randomBase64Url(32))
            .put("rpId", RP_ID)
            .put(
                "extensions",
                JSONObject().put("largeBlob", JSONObject().put("write", base64Url(payload)))
            )
            .toString()

        val response = credentialManager.getCredential(
            context,
            GetCredentialRequest(listOf(GetRestoreCredentialOption(requestJson)))
        )

        val credential = response.credential as? RestoreCredential ?: return false

        return largeBlobResults(credential.authenticationResponseJson)
            ?.optBoolean("written", false) == true
    }

    private fun largeBlobResults(responseJson: String) =
        JSONObject(responseJson)
            .optJSONObject("clientExtensionResults")
            ?.optJSONObject("largeBlob")

    private fun randomBase64Url(bytes: Int) =
        base64Url(ByteArray(bytes).also { random.nextBytes(it) })

    private fun base64Url(bytes: ByteArray) =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private companion object {
        // Restore keys are bound to the package name and signing certificate, so no
        // assetlinks.json is needed, but the relying party id has to look like a domain.
        const val RP_ID = "kawaiidango.github.io"
    }
}
