package com.arn.scrobble.discordrpc

import androidx.collection.LruCache
import co.touchlab.kermit.Logger
import com.arn.scrobble.api.Requesters
import com.arn.scrobble.discordrpc.CoverUploader.EXPIRY
import com.arn.scrobble.media.MediaTrackerKey
import com.arn.scrobble.media.SessionArtImage
import com.arn.scrobble.media.encode
import com.arn.scrobble.pref.MainPrefs
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Uploads a cover to the user's own Zipline instance and returns a direct https URL for Discord.
 * Uploads are temporary: each one gets [EXPIRY] on the server. Discord fetches the image once
 * and caches it itself, so a short lifetime is enough.
 * https://github.com/diced/zipline: POST /api/upload, token in the authorization header.
 */
object CoverUploader {
    private const val UPLOAD_TIMEOUT_MS = 20_000L
    private const val EXPIRY = "1h"

    // a cached url must still be alive on the server, so stay well under EXPIRY
    private const val TTL_MS = 30 * 60 * 1000L

    private val uploadLock = Mutex()
    private var lastApiUrl = ""

    // (srcImage contentHash) -> (url, uploadedAt)
    private val uploaded = LruCache<Long, Pair<String, Long>>(50)

    private val encodeJobs = ConcurrentHashMap<MediaTrackerKey, Job>()
    private val enqueued = LruCache<Long, Pair<MediaTrackerKey, ByteArray>>(6)

    /**
     * The Android media listener puts a cover
     * when a track comes without an art url; the Discord art fallback waits for it briefly, since
     * the bitmap can arrive after the now playing activity.
     */

    suspend fun enqueue(
        owner: MediaTrackerKey,
        sessionArtImage: SessionArtImage,
        contentHash: Long
    ) = coroutineScope {
        Logger.d { "enqueuing cover hash $contentHash" }

        val job = launch(start = CoroutineStart.LAZY) {
            if (getCachedUrl(contentHash) != null || enqueued[contentHash] != null)
                return@launch

            ensureActive()
            val img = sessionArtImage.encode()
            ensureActive()
            if (img != null) {
                enqueued.put(contentHash, owner to img)
            }
        }

        // cancel the prev
        encodeJobs.put(owner, job)?.cancel()
        job.start()

        try {
            job.join()
        } finally {
            encodeJobs.remove(owner, job)
        }
    }

    fun dequeue(owner: MediaTrackerKey) {
        encodeJobs.remove(owner)?.cancel()
        enqueued.snapshot().mapNotNull { [hash, pair] ->
            if (owner == pair.first)
                hash
            else
                null
        }.forEach { hash ->
            enqueued.remove(hash)
        }
    }

    fun getCachedUrl(key: Long): String? {
        val now = System.currentTimeMillis()

        uploaded[key]?.let { [url, at] ->
            if (now - at < TTL_MS)
                return url
            uploaded.remove(key)
        }
        return null
    }

    /** Returns a URL for the image on the Zipline instance from [prefs], uploading it if not cached. Null on failure. */
    suspend fun cachedOrUploadedUrl(
        key: Long,
        prefs: MainPrefs.DiscordRpcPrefs
    ): String? {
        val apiUrl = prefs.uploadApiUrl.value.trim().trimEnd('/')
        val token = prefs.uploadApiToken.value.trim()
        if (apiUrl.isEmpty() || token.isEmpty()) return null

        if (apiUrl != lastApiUrl) {
            lastApiUrl = apiUrl
            uploaded.evictAll()
        }

        // one upload at a time, so concurrent calls for the same cover wait for the first one
        return uploadLock.withLock {
            val cachedUrl = getCachedUrl(key)
            if (cachedUrl != null) return cachedUrl
            delay(3.seconds)
            val bytes = enqueued[key]?.second

            if (bytes == null) {
                Logger.w { "no image for key $key" }
                return null
            }

            val url = try {
                withTimeoutOrNull(UPLOAD_TIMEOUT_MS.milliseconds) {
                    uploadTo(apiUrl, token, bytes)
                }
            } catch (e: Exception) {
                Logger.w { "art upload to zipline failed: ${e.message}" }
                if (e is CancellationException) {
                    currentCoroutineContext().ensureActive()
                }
                null
            }

            // Discord only accepts https image URLs
            val httpsUrl = url?.takeIf { it.startsWith("https://") }
            if (httpsUrl != null) {
                uploaded.put(key, httpsUrl to System.currentTimeMillis())
            } else {
                Logger.w { "art upload to zipline gave no https url" }
            }

            httpsUrl
        }
    }

    private suspend fun uploadTo(apiUrl: String, token: String, bytes: ByteArray): String? {
        val response = Requesters.genericKtorClient.submitFormWithBinaryData(
            url = apiUrl,
            formData = formData {
                append("file", bytes, Headers.build {
                    append(HttpHeaders.ContentType, "image/webp")
                    append(HttpHeaders.ContentDisposition, "filename=\"art.webp\"")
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
