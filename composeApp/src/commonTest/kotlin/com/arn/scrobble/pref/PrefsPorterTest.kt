@file:OptIn(ExperimentalSerializationApi::class)

package com.arn.scrobble.pref

import com.arn.scrobble.api.AccountType
import com.arn.scrobble.api.UserAccountSerializable
import com.arn.scrobble.api.UserCached
import com.arn.scrobble.edits.RegexPreset
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrefsPorterTest {

    @BeforeTest
    fun setUp() = PanoSecret.installForTests(NoCipher)

    @AfterTest
    fun tearDown() = PanoSecret.installForTests(null)

    // lazy: making a secret uses the cipher, which setUp() installs
    private val withSecrets by lazy {
        MainPrefs(
            scrobbleAccounts = listOf(
                UserAccountSerializable(
                    type = AccountType.LASTFM,
                    user = UserCached("alice", "https://last.fm/user/alice", "", "", 0L),
                    authKey = PanoSecret.from("session-key"),
                )
            ),
            proxy = MainPrefs.ProxyPrefs(
                user = PanoSecret.from("proxy-user"),
                pass = PanoSecret.from("proxy-pass")
            ),
            discordRpc = MainPrefs.DiscordRpcPrefs(
                uploadApiUrl = PanoSecret.from("https://zipline.example"),
                uploadApiToken = PanoSecret.from("upload-token"),
            ),
            receipt = PanoSecret.from("receipt"),
            receiptSignature = PanoSecret.from("signature"),
        )
    }

    @Test
    fun exportHasNoSecretsAndNoNonAllowlistedKeys() {
        val exported = PrefsPorter.export(withSecrets)
        val text = exported.toString()

        for (secret in listOf(
            "session-key",
            "proxy-user",
            "proxy-pass",
            "zipline.example",
            "upload-token",
            "receipt",
            "signature"
        ))
            assertFalse(secret in text, secret)

        for (key in listOf("scrobbleAccounts", "proxy", "cookies", "receipt", "windowState"))
            assertFalse(key in exported, key)

        // the secrets are dropped from an exported object, the rest of it is kept
        assertTrue("statusLine" in text)
        assertFalse("uploadApiUrl" in text)
        assertFalse("uploadApiToken" in text)
    }

    @Test
    fun importAcceptsOldKeyNamesAndIgnoresEverythingElse() {
        val file = buildJsonObject {
            put("master", false)
            put("delay_secs", 100)
            put(
                "app_whitelist",
                buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("a.b")) })
            put("scrobbleAccounts", buildJsonArray { })
            put("version", 1)
        }

        val merged = PrefsPorter.merge(MainPrefs(version = 8), PrefsPorter.sanitizeImport(file))

        assertFalse(merged.scrobblerEnabled)
        assertEquals(100, merged.delaySecsP)
        assertEquals(setOf("a.b"), merged.allowedPackages)
        assertEquals(8, merged.version)
    }

    @Test
    fun importNeverTouchesExistingSecretsEvenFromOldFilesThatContainedThem() {
        // older versions exported the whole discordRpc object, with its secrets in it
        val oldExport = buildJsonObject {
            put("discordRpc", buildJsonObject {
                put("enabled", true)
                put("uploadApiUrl", "https://other.example")
                put("uploadApiToken", "token-from-file")
            })
        }

        val merged = PrefsPorter.merge(withSecrets, PrefsPorter.sanitizeImport(oldExport))

        assertTrue(merged.discordRpc.enabled)
        assertEquals(PanoSecret.from("https://zipline.example"), merged.discordRpc.uploadApiUrl)
        assertEquals(PanoSecret.from("upload-token"), merged.discordRpc.uploadApiToken)
        assertEquals(withSecrets.scrobbleAccounts, merged.scrobbleAccounts)
        assertEquals(withSecrets.proxy, merged.proxy)
    }

    @Test
    fun importReplacesAMapAsAWholeInsteadOfMergingIt() {
        val source = MainPrefs(
            regexPresetsApps = mapOf(RegexPreset.parse_title.name to setOf("a"))
        )
        val current = MainPrefs(
            regexPresetsApps = mapOf(RegexPreset.parse_title_with_fallback.name to setOf("b"))
        )

        val merged =
            PrefsPorter.merge(current, PrefsPorter.sanitizeImport(PrefsPorter.export(source)))

        assertEquals(setOf("a"), merged.getRegexPresetApps(RegexPreset.parse_title))
        assertEquals(emptySet(), merged.getRegexPresetApps(RegexPreset.parse_title_with_fallback))
    }

    @Test
    fun exportThenImportRestoresSettings() {
        val source =
            MainPrefs(scrobblerEnabled = false, firstDayOfWeek = 2, regexPresets = setOf("x"))

        val merged =
            PrefsPorter.merge(MainPrefs(), PrefsPorter.sanitizeImport(PrefsPorter.export(source)))

        assertEquals(source.scrobblerEnabled, merged.scrobblerEnabled)
        assertEquals(source.firstDayOfWeek, merged.firstDayOfWeek)
        assertEquals(source.regexPresets, merged.regexPresets)
    }

    /**
     * PrefsPorter drops secrets from an exported property, and from the class it is, one level
     * down. A secret anywhere deeper would be exported.
     */
    @Test
    fun noExportablePropertyHasASecretDeeperThanPrefsPorterLooks() {
        val prefs = MainPrefs.serializer().descriptor

        for (i in 0 until prefs.elementsCount) {
            if (prefs.getElementAnnotations(i).none { it is Exportable }) continue

            val property = prefs.getElementDescriptor(i)

            for (j in 0 until property.elementsCount) {
                val child = property.getElementDescriptor(j)

                // handled, but only inside a class: not in a list or a map
                if (property.kind == StructureKind.CLASS && child.isSecret()) continue

                assertFalse(
                    child.containsSecret(),
                    "${prefs.getElementName(i)}.${property.getElementName(j)}"
                )
            }
        }
    }

    private fun SerialDescriptor.isSecret() =
        serialName.removeSuffix("?") == PanoSecret::class.qualifiedName

    private fun SerialDescriptor.containsSecret(depth: Int = 0): Boolean =
        isSecret() || depth < 8 &&
                (0 until elementsCount).any { getElementDescriptor(it).containsSecret(depth + 1) }
}
