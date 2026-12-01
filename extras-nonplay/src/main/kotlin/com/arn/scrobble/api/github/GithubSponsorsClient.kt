package com.arn.scrobble.api.github

import com.arn.scrobble.api.license.LicenseCheckResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class GithubSponsorClient(
    private val httpPost: suspend (url: String, formParameters: Map<String, String>, body: String) -> String,
    private val url: String,
    private val sku: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun requestDeviceCode(): DeviceCodeResult =
        try {
            val response = httpPost(
                DEVICE_CODE_URL,
                mapOf(
                    "client_id" to CLIENT_ID
                ),
                ""
            )

            val dto = json.decodeFromString<DeviceCodeDto>(response)

            val deviceCode = dto.device_code
            val userCode = dto.user_code
            val verificationUri = dto.verification_uri

            if (deviceCode != null && userCode != null && verificationUri != null) {
                DeviceCodeResult.Success(
                    DeviceCode(
                        deviceCode = deviceCode,
                        userCode = userCode,
                        verificationUri = verificationUri,
                        expiresInSeconds = dto.expires_in ?: 900,
                        intervalSeconds = dto.interval ?: 5,
                    )
                )
            } else {
                // e.g. "device_flow_disabled"
                DeviceCodeResult.Failed(dto.error ?: "unexpected response")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DeviceCodeResult.Failed(e.message ?: "network error")
        }

    // Polls GitHub directly at the interval GitHub asks for. Cancel to abort
    suspend fun awaitAccessToken(code: DeviceCode): AccessTokenResult {
        val start = TimeSource.Monotonic.markNow()
        val lifetime = code.expiresInSeconds.seconds
        var intervalSeconds = code.intervalSeconds.coerceAtLeast(MIN_INTERVAL_SECONDS)
        var consecutiveFailures = 0

        while (start.elapsedNow() < lifetime) {
            delay(intervalSeconds.seconds)

            val dto = try {
                pollOnce(code.deviceCode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // flaky network while the user is busy in the browser: keep trying for a while
                consecutiveFailures++
                if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                    return AccessTokenResult.Failed(e.message ?: "network error")
                }
                continue
            }
            consecutiveFailures = 0

            val accessToken = dto.access_token
            if (accessToken != null) {
                return AccessTokenResult.Success(accessToken)
            }

            when (dto.error) {
                "authorization_pending" -> Unit // user hasn't finished yet
                "slow_down" -> intervalSeconds = dto.interval ?: (intervalSeconds + 5)
                "expired_token" -> return AccessTokenResult.Failed("expired")
                "access_denied" -> return AccessTokenResult.Failed("denied")
                "device_flow_disabled" -> return AccessTokenResult.Failed("disabled")
                else -> return AccessTokenResult.Failed(dto.error ?: "unexpected response")
            }
        }

        return AccessTokenResult.Failed("expired")
    }

    private suspend fun pollOnce(deviceCode: String): AccessTokenDto {
        val body = httpPost(
            ACCESS_TOKEN_URL,
            mapOf(
                "client_id" to CLIENT_ID,
                "device_code" to deviceCode,
                "grant_type" to DEVICE_GRANT_TYPE,
            ),
            ""
        )

        return json.decodeFromString<AccessTokenDto>(body)
    }

    suspend fun claimLicense(accessToken: String, did: String): LicenseCheckResponse =
        try {
            val body = httpPost(
                url,
                emptyMap(),
                json.encodeToString(
                    ClaimRequest(sku = sku, access_token = accessToken, did = did),
                )
            )

            return json.decodeFromString<LicenseCheckResponse>(body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // includes non-JSON answers, e.g. a Cloudflare error page
            LicenseCheckResponse(-1, e.toString(), null)
        }

    private companion object {
        const val DEVICE_CODE_URL = "https://github.com/login/device/code"
        const val ACCESS_TOKEN_URL = "https://github.com/login/oauth/access_token"
        const val DEVICE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"
        const val MIN_INTERVAL_SECONDS = 5
        const val MAX_CONSECUTIVE_FAILURES = 3
        const val CLIENT_ID = "Ov23liFrw7kEo5BuBc8j"
    }
}

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int,
)

sealed interface DeviceCodeResult {
    data class Success(val code: DeviceCode) : DeviceCodeResult
    data class Failed(val reason: String) : DeviceCodeResult
}

sealed interface AccessTokenResult {
    data class Success(val accessToken: String) : AccessTokenResult
    data class Failed(val reason: String) : AccessTokenResult
}

// All fields nullable on purpose: GitHub reports errors as HTTP 200 with `error` set.
@Serializable
private data class DeviceCodeDto(
    val device_code: String? = null,
    val user_code: String? = null,
    val verification_uri: String? = null,
    val expires_in: Int? = null,
    val interval: Int? = null,
    val error: String? = null,
)

@Serializable
private data class AccessTokenDto(
    val access_token: String? = null,
    val interval: Int? = null,
    val error: String? = null,
)

@Serializable
private data class ClaimRequest(
    val sku: String,
    val did: String,
    val access_token: String,
)