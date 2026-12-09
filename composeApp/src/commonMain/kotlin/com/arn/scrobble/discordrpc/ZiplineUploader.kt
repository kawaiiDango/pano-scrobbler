package com.arn.scrobble.discordrpc

import co.touchlab.kermit.Logger
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.pref.MainPrefs
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Uploads a cover JPEG to the user's own Zipline instance and returns a direct https URL for Discord.
 * Uploads are temporary: each one gets [EXPIRY] on the server. Discord fetches the image once
 * and caches it itself, so a short lifetime is enough.
 * https://github.com/diced/zipline: POST /api/upload, token in the authorization header.
 */
object ZiplineUploader {
    private const val UPLOAD_TIMEOUT_MS = 20_000L
    private const val EXPIRY = "1h"

    // a cached url must still be alive on the server, so stay well under EXPIRY
    private const val TTL_MS = 30 * 60 * 1000L
    private const val MAX_CACHED = 16

    private val lock = Mutex()

    // (instance url, jpeg contentHashCode) -> (url, uploadedAt)
    private val uploaded = LinkedHashMap<Pair<String, Int>, Pair<String, Long>>()

    /** Returns a URL for [jpeg] on the Zipline instance from [prefs], uploading it if not cached. Null on failure. */
    suspend fun upload(jpeg: ByteArray, prefs: MainPrefs.DiscordRpcPrefs): String? {
        val base = prefs.ziplineUrl.trim().trimEnd('/')
        val token = prefs.ziplineToken.trim()
        if (base.isEmpty() || token.isEmpty()) return null

        val key = base to jpeg.contentHashCode()

        // one upload at a time, so concurrent calls for the same cover wait for the first one
        return lock.withLock {
            val now = System.currentTimeMillis()

            uploaded[key]?.let { (url, at) ->
                if (now - at < TTL_MS)
                    return@withLock url
                uploaded.remove(key)
            }

            val url = try {
                withTimeoutOrNull(UPLOAD_TIMEOUT_MS) { uploadTo(base, token, jpeg) }
            } catch (e: Exception) {
                Logger.w { "art upload to zipline failed: ${e.message}" }
                null
            }

            // Discord only accepts https image URLs
            val httpsUrl = url?.takeIf { it.startsWith("https://") }
            if (httpsUrl != null) {
                uploaded[key] = httpsUrl to now
                while (uploaded.size > MAX_CACHED)
                    uploaded.remove(uploaded.keys.first())
            } else {
                Logger.w { "art upload to zipline gave no https url" }
            }

            httpsUrl
        }
    }

    private suspend fun uploadTo(base: String, token: String, jpeg: ByteArray): String? {
        val response = Requesters.genericKtorClient.submitFormWithBinaryData(
            url = "$base/api/upload",
            formData = formData {
                append("file", jpeg, Headers.build {
                    append(HttpHeaders.ContentType, "image/jpeg")
                    append(HttpHeaders.ContentDisposition, "filename=\"art.jpg\"")
                })
            },
        ) {
            header(HttpHeaders.Authorization, token)
            header("x-zipline-deletes-at", EXPIRY)
        }

        // answers with {"files":[{"url": ...}]}
        return Json.parseToJsonElement(response.bodyAsText())
            .jsonObject["files"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("url")?.jsonPrimitive?.content
    }
}
