package com.arn.scrobble.pref

import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AesGcmSecretCipherTest {

    /** Stands in for the OS key store, which keeps a key between "launches". */
    private class FakeKeySource : KeySource {
        var key: ByteArray? = null
        var busy = false
        var loads = 0
        var creates = 0
        private var generation = 0

        @Synchronized
        override fun load(namespace: String): ByteArray? {
            loads++
            if (busy) throw IllegalStateException("key store busy")
            return key
        }

        @Synchronized
        override fun loadOrCreate(namespace: String): ByteArray {
            if (busy) throw IllegalStateException("key store busy")
            key?.let { return it }

            creates++
            generation++
            return ByteArray(32) { (it + generation).toByte() }.also { key = it }
        }
    }

    private var time = 0L
    private val plain = "session-key".encodeToByteArray()
    private val source = FakeKeySource()

    private fun cipher() = AesGcmSecretCipher(source) { time }

    @Test
    fun readingNeverCreatesAKey() {
        val cipher = cipher()

        cipher.prepare()
        assertNull(cipher.decrypt(ByteArray(64)))
        assertNull(cipher.encrypt(plain, mayCreateKey = false))
        assertEquals(0, source.creates)

        val sealed = assertNotNull(cipher.encrypt(plain, mayCreateKey = true))
        assertEquals(1, source.creates)
        assertContentEquals(plain, cipher.decrypt(sealed))
    }

    @Test
    fun theKeyIsLoadedOnceAndKeptInMemory() {
        source.loadOrCreate("dummy_namespace")
        val cipher = cipher()

        cipher.prepare()
        cipher.prepare()
        repeat(5) {
            val sealed = assertNotNull(cipher.encrypt(plain, mayCreateKey = false))
            assertContentEquals(plain, cipher.decrypt(sealed))
        }

        assertEquals(1, source.loads)
    }

    @Test
    fun anotherLaunchOpensWhatWasSealed() {
        val sealed = assertNotNull(cipher().encrypt(plain, mayCreateKey = true))

        assertContentEquals(plain, cipher().decrypt(sealed))
    }

    @Test
    fun everyValueGetsItsOwnNonceAndTamperingIsDetected() {
        val cipher = cipher()

        val a = assertNotNull(cipher.encrypt(plain, mayCreateKey = true))
        val b = assertNotNull(cipher.encrypt(plain, mayCreateKey = true))
        assertFalse(a.contentEquals(b))

        a[a.lastIndex] = (a.last() + 1).toByte()
        assertNull(cipher.decrypt(a))
        assertNull(cipher.decrypt(ByteArray(3)))
    }

    @Test
    fun aLostKeyLeavesOldValuesUnreadableUntilAWriteCreatesANewOne() {
        val old = assertNotNull(cipher().encrypt(plain, mayCreateKey = true))

        source.key = null // wiped
        val afterLoss = cipher()

        assertNull(afterLoss.decrypt(old))
        assertNull(afterLoss.encrypt(plain, mayCreateKey = false))
        assertNull(source.key)

        val fresh = assertNotNull(afterLoss.encrypt(plain, mayCreateKey = true))
        assertContentEquals(plain, afterLoss.decrypt(fresh))
        assertNull(afterLoss.decrypt(old))
    }

    @Test
    fun aTemporaryFailureMeansPlaintextAndDeletesNothing() {
        val sealed = assertNotNull(cipher().encrypt(plain, mayCreateKey = true))
        val keyBefore = source.key!!.copyOf()

        source.busy = true
        val cipher = cipher()
        cipher.prepare()

        assertNull(cipher.encrypt(plain, mayCreateKey = true))
        assertFailsWith<IllegalStateException> { cipher.decrypt(sealed) }
        assertContentEquals(keyBefore, source.key)

        // the key store is back, but the cipher is still waiting out its retry delay
        source.busy = false
        val loadsDuringDelay = source.loads
        assertNull(cipher.encrypt(plain, mayCreateKey = true))
        assertEquals(loadsDuringDelay, source.loads)

        time += AesGcmSecretCipher.RETRY_MS + 1
        assertNotNull(cipher.encrypt(plain, mayCreateKey = true))
        assertContentEquals(plain, cipher.decrypt(sealed))
    }

    @Test
    fun aFailureToCreateTheKeyIsTemporaryToo() {
        val cipher = cipher()
        cipher.prepare()

        source.busy = true
        assertNull(cipher.encrypt(plain, mayCreateKey = true))
        assertEquals(0, source.creates)

        source.busy = false
        assertNull(cipher.encrypt(plain, mayCreateKey = true)) // retry delay

        time += AesGcmSecretCipher.RETRY_MS + 1
        assertNotNull(cipher.encrypt(plain, mayCreateKey = true))
        assertEquals(1, source.creates)
    }

    @Test
    fun threadsRacingToSealTheFirstValueCreateOneKey() {
        val cipher = cipher()
        cipher.prepare()

        val start = CountDownLatch(1)
        val results = arrayOfNulls<ByteArray>(8)
        val threads = results.indices.map { i ->
            thread {
                start.await()
                results[i] = cipher.encrypt(plain, mayCreateKey = true)
            }
        }
        start.countDown()
        threads.forEach { it.join() }

        assertEquals(1, source.creates)
        results.forEach { assertContentEquals(plain, cipher.decrypt(assertNotNull(it))) }
    }
}
