package com.arn.scrobble.pref

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SecretTest {

    /** Reverses the bytes and adds the number of the key and a counter, like a nonce. */
    private class FakeCipher : SecretCipher {
        var keyNumber: Int? = null // what the key store holds
        var failing = false // the key store fails this time
        var prepared = 0
        var encrypted = 0
        var decrypted = 0
        private var counter = 0

        override fun prepare() {
            prepared++
        }

        override fun encrypt(plain: ByteArray, mayCreateKey: Boolean): ByteArray? {
            if (failing) return null
            if (keyNumber == null) {
                if (!mayCreateKey) return null
                keyNumber = 1
            }
            encrypted++
            return byteArrayOf(keyNumber!!.toByte(), (counter++).toByte()) + plain.reversedArray()
        }

        override fun decrypt(sealed: ByteArray): ByteArray? {
            if (failing) throw IllegalStateException("the key store is busy")
            decrypted++
            if (keyNumber == null || sealed[0].toInt() != keyNumber) return null
            return sealed.copyOfRange(2, sealed.size).reversedArray()
        }
    }

    private val cipher = FakeCipher()

    @BeforeTest
    fun setUp() {
        cipher.keyNumber = 1
        PanoSecret.installForTests(cipher)
    }

    @AfterTest
    fun tearDown() = PanoSecret.installForTests(null)

    /** What the next launch sees: the same string, with nothing cached. */
    private fun reload(secret: PanoSecret): PanoSecret {
        val stored = secret.forWrite()
        PanoSecret.installForTests(cipher)
        return PanoSecret(stored)
    }

    @Test
    fun sealedValueRoundTripsAndHidesThePlaintext() {
        val secret = PanoSecret.from("hunter2")

        assertTrue(secret.forWrite().startsWith(PanoSecret.PREFIX))
        assertFalse("hunter2" in secret.forWrite())
        assertEquals("hunter2", secret.value)
        assertEquals("hunter2", reload(secret).value)
    }

    @Test
    fun aValueIsOpenedOnceAndNotAtAllIfItWasJustSealed() {
        val secret = PanoSecret.from("hunter2")
        repeat(3) { secret.value }
        assertEquals(0, cipher.decrypted)

        val later = reload(secret)
        repeat(3) { assertEquals("hunter2", later.value) }
        assertEquals(1, cipher.decrypted)
    }

    @Test
    fun theSameTextIsTheSameSecret() {
        assertEquals(PanoSecret.from("abc"), PanoSecret.from("abc"))
        assertEquals(1, cipher.encrypted)
        assertNotEquals(PanoSecret.from("abc"), PanoSecret.from("abd"))
        assertEquals(PanoSecret.from(""), PanoSecret())
    }

    @Test
    fun aSealedOrEmptySecretIsWrittenWithoutTouchingTheCipher() {
        val sealed = PanoSecret.from("abc")
        val before = cipher.encrypted

        assertEquals(sealed.forWrite(), PanoSecret(sealed.forWrite()).forWrite())
        assertEquals("", PanoSecret().forWrite())
        assertEquals(before, cipher.encrypted)
        assertEquals(0, cipher.decrypted)
    }

    @Test
    fun plaintextFromOlderVersionsIsReadAsIsAndSealedByTheNextWrite() {
        val legacy = PanoSecret("legacy-token")

        assertEquals("legacy-token", legacy.value)
        assertFalse(legacy.isUnavailable)
        assertEquals(0, cipher.decrypted)

        val written = legacy.forWrite()
        assertTrue(written.startsWith(PanoSecret.PREFIX))
        assertEquals("legacy-token", reload(PanoSecret(written)).value)
    }

    @Test
    fun theKeyIsOnlyCreatedByAWriteNotByMakingASecret() {
        cipher.keyNumber = null

        val secret = PanoSecret.from("abc")
//        assertEquals("abc", secret.sealed) // couldn't be sealed yet, stays plain
        assertEquals("abc", secret.value)
        assertEquals(null, cipher.keyNumber)

        val written = secret.forWrite()
        assertTrue(written.startsWith(PanoSecret.PREFIX))
        assertEquals(1, cipher.keyNumber)

        // from now on the same text is the sealed string, so nothing changes and nothing is sealed twice
        assertEquals(written, PanoSecret.from("abc").forWrite())
        assertEquals(1, cipher.encrypted)
    }

    @Test
    fun aValueThatCantBeOpenedIsUnavailableAndKeptUntouched() {
        val stored = PanoSecret.from("abc").forWrite()

        cipher.keyNumber = 2 // another key
        PanoSecret.installForTests(cipher)
        val secret = PanoSecret(stored)

        assertTrue(secret.isUnavailable)
        assertTrue(secret.value.isEmpty())
        // written back exactly as it was
        assertEquals(stored, secret.forWrite())

        // and remembered, so it isn't tried again
        val attempts = cipher.decrypted
        secret.value
        assertEquals(attempts, cipher.decrypted)
    }

    @Test
    fun aTemporaryFailureReadsAsEmptyButIsNotRemembered() {
        val stored = PanoSecret.from("abc").forWrite()
        PanoSecret.installForTests(cipher)
        val secret = PanoSecret(stored)

        cipher.failing = true
        assertEquals("", secret.value)
        assertTrue(secret.isUnavailable)
        assertEquals(stored, secret.forWrite())

        cipher.failing = false
        assertEquals("abc", secret.value)
        assertFalse(secret.isUnavailable)
    }

    @Test
    fun aTemporaryFailureWhileSealingStoresTheValueAsItIsForNow() {
        cipher.failing = true
        val secret = PanoSecret.from("abc")
        assertEquals("abc", secret.forWrite())
        assertEquals("abc", secret.forWrite())

        cipher.failing = false
        assertTrue(secret.forWrite().startsWith(PanoSecret.PREFIX))
    }

    @Test
    fun withoutACipherTheValueIsStoredAsItIsAndSealedValuesAreUnavailable() {
        val sealed = PanoSecret.from("abc").forWrite()

        PanoSecret.installForTests(NoCipher)

        assertEquals("abc", PanoSecret.from("abc").forWrite())
        assertEquals("abc", PanoSecret.from("abc").forWrite())
        assertEquals("abc", PanoSecret.from("abc").value)

        val fromElsewhere = PanoSecret(sealed)
        assertTrue(fromElsewhere.isUnavailable)
        assertEquals(sealed, fromElsewhere.forWrite())
    }

    @Test
    fun theKeyIsLoadedWherePrefsAreRead() {
        PanoSecret.prepare()

        assertEquals(1, cipher.prepared)
    }

    @Test
    fun toStringNeverShowsTheValue() {
        assertFalse("hunter2" in PanoSecret.from("hunter2").toString())
        assertFalse("hunter2" in PanoSecret("hunter2").toString())
    }
}
