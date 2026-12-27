@file:OptIn(ExperimentalSerializationApi::class)

package com.arn.scrobble.pref

import com.arn.scrobble.utils.Stuff
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialInfo
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Puts a top-level [MainPrefs] property on the settings export/import allowlist.
 * [PanoSecret] doesn't travel (done one level down), else PrefsPorterTest fails.
 */
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
annotation class Exportable

object PrefsPorter {
    private val serializer get() = MainPrefs.serializer()

    private val exportJson by lazy {
        Json(from = Stuff.myJson) { encodeDefaults = true }
    }

    private class Entry(
        val name: String,
        val aliases: Set<String>,
        val descriptor: SerialDescriptor,
    ) {
        fun matches(key: String) = key == name || key in aliases
    }

    private val allowlist by lazy {
        val d = serializer.descriptor
        (0 until d.elementsCount).mapNotNull { i ->
            val annotations = d.getElementAnnotations(i)
            if (annotations.filterIsInstance<Exportable>().isEmpty())
                return@mapNotNull null
            val name = d.getElementName(i)

            Entry(
                name = name,
                aliases = annotations.filterIsInstance<JsonNames>()
                    .flatMap { it.names.toList() }
                    .toSet(),
                descriptor = d.getElementDescriptor(i),
            )
        }
    }

    fun export(prefs: MainPrefs): JsonObject {
        val full = exportJson.encodeToJsonElement(serializer, prefs).jsonObject

        return JsonObject(
            buildMap {
                for (e in allowlist) {
                    val value = full[e.name] ?: continue
                    put(e.name, withoutSecrets(value, e.descriptor) ?: continue)
                }
            }
        )
    }

    fun sanitizeImport(exported: JsonObject): JsonObject =
        JsonObject(
            buildMap {
                for ((key, value) in exported) {
                    val entry = allowlist.firstOrNull { it.matches(key) } ?: continue
                    put(entry.name, withoutSecrets(value, entry.descriptor) ?: continue)
                }
            }
        )

    /**
     * Applies the output of [sanitizeImport] on top of [current].
     * Keys that are absent keep their current value, and so do secrets.
     */
    fun merge(current: MainPrefs, sanitized: JsonObject): MainPrefs {
        val base = Stuff.myJson.encodeToJsonElement(serializer, current).jsonObject

        val merged = buildMap {
            putAll(base)
            for ((key, value) in sanitized) {
                val existing = base[key]
                // A class is merged key by key, so that the secrets that were dropped keep
                // their value. Everything else, maps and sets too, is replaced as a whole.
                put(
                    key,
                    if (isClass(key) && existing is JsonObject && value is JsonObject)
                        JsonObject(existing + value)
                    else
                        value
                )
            }
        }

        return Stuff.myJson.decodeFromJsonElement(serializer, JsonObject(merged))
    }

    private fun isClass(property: String): Boolean {
        val d = serializer.descriptor
        val i = d.getElementIndex(property)
        return i >= 0 && d.getElementDescriptor(i).kind == StructureKind.CLASS
    }

    private fun SerialDescriptor.isSecret() =
        serialName.removeSuffix("?") == PanoSecret::class.qualifiedName

    /** Returns null if the property is itself a secret. A class loses the secrets in it. */
    private fun withoutSecrets(element: JsonElement, d: SerialDescriptor): JsonElement? {
        if (d.isSecret()) return null
        if (d.kind != StructureKind.CLASS || element !is JsonObject) return element

        return JsonObject(
            element.filterKeys { key ->
                val i = d.getElementIndex(key)
                i < 0 || !d.getElementDescriptor(i).isSecret()
            }
        )
    }
}
