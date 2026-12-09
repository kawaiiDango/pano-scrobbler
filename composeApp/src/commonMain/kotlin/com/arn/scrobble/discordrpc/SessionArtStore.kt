package com.arn.scrobble.discordrpc

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Media player covers as JPEG, keyed by track hash. The Android media listener puts a cover
 * when a track comes without an art url; the Discord art fallback waits for it briefly, since
 * the bitmap can arrive after the now playing activity.
 */
object SessionArtStore {
    private const val MAX_PENDING = 8
    private const val WAIT_MS = 3_000L

    private val lock = Any()
    private val covers = LinkedHashMap<Int, CompletableDeferred<ByteArray>>()

    fun put(hash: Int, jpeg: ByteArray) {
        synchronized(lock) {
            val existing = covers[hash]
            if (existing != null && !existing.isCompleted) {
                existing.complete(jpeg)
            } else {
                covers[hash] = CompletableDeferred(jpeg)
            }
            while (covers.size > MAX_PENDING)
                covers.remove(covers.keys.first())
        }
    }

    suspend fun await(hash: Int): ByteArray? {
        val deferred = synchronized(lock) {
            covers.getOrPut(hash) { CompletableDeferred() }
        }
        val jpeg = withTimeoutOrNull(WAIT_MS) { deferred.await() }
        synchronized(lock) { covers.remove(hash) }
        return jpeg
    }
}
