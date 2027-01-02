package com.ismartplayer.core.asr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * Pure-Kotlin JSON parser for TinyASR `models.json`, live session events, and file-mode word arrays.
 * Uses `Json.parseToJsonElement` (no reflection or `@Serializable` plugin required), so it runs
 * identically under Android R8 and JVM unit tests.
 */
object TinyAsrJsonParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun normalizeCode(code: String): String =
        code.trim().replace('_', '-').lowercase(Locale.ROOT)

    fun parseManifest(rawJson: String, maxLibraryVersion: Int): List<AsrManifestEntry> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray ?: return emptyList()
        val entries = root.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val langsEl = obj["languages"] as? JsonArray ?: return@mapNotNull null
            val langs = langsEl.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
            val url = obj["model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val version = obj["version"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            if (langs.isEmpty() || url.isBlank() || version > maxLibraryVersion) return@mapNotNull null
            AsrManifestEntry(languages = langs, modelUrl = url, version = version)
        }
        return resolveManifest(entries, maxLibraryVersion)
    }

    /**
     * Applies TinyASR's version resolution rule: for each normalized language/helper code, keep the
     * entry with the highest version <= `maxLibraryVersion`. Returns unique entries preserving order.
     */
    fun resolveManifest(entries: List<AsrManifestEntry>, maxLibraryVersion: Int): List<AsrManifestEntry> {
        val bestByCode = linkedMapOf<String, AsrManifestEntry>()
        for (entry in entries) {
            if (entry.version > maxLibraryVersion) continue
            for (lang in entry.languages) {
                val key = normalizeCode(lang)
                val existing = bestByCode[key]
                if (existing == null || entry.version >= existing.version) {
                    bestByCode[key] = entry
                }
            }
        }
        return bestByCode.values.distinctBy { it.modelUrl }
    }

    fun parseSessionEvents(rawJson: String?): AsrSessionEvents {
        if (rawJson.isNullOrBlank()) return AsrSessionEvents()
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray
            ?: return AsrSessionEvents()

        val committed = mutableListOf<AsrWord>()
        var replaced: List<AsrWord>? = null
        var hasPartial = false
        var open = emptyList<AsrWord>()
        var tail = emptyList<AsrWord>()
        var eouProb: Double? = null

        for (el in root) {
            val obj = el as? JsonObject ?: continue
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "commit" -> {
                    val words = parseWordsArray(obj["words"] as? JsonArray)
                    committed.addAll(words)
                }
                "replace" -> {
                    replaced = parseWordsArray(obj["words"] as? JsonArray)
                }
                "partial" -> {
                    hasPartial = true
                    open = parseWordsArray(obj["open"] as? JsonArray)
                    tail = parseWordsArray(obj["tail"] as? JsonArray)
                }
                "eou" -> {
                    eouProb = obj["p"]?.jsonPrimitive?.doubleOrNull
                }
            }
        }
        return AsrSessionEvents(
            committedWords = committed,
            replacedWords = replaced,
            hasPartial = hasPartial,
            openWords = open,
            tailWords = tail,
            endOfUtteranceProbability = eouProb
        )
    }

    fun parseFileWords(rawJson: String?): List<AsrWord> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray
            ?: return emptyList()
        return parseWordsArray(root)
    }

    private fun parseWordsArray(arr: JsonArray?): List<AsrWord> {
        if (arr == null || arr.isEmpty()) return emptyList()
        val out = ArrayList<AsrWord>(arr.size)
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val text = obj["text"]?.jsonPrimitive?.contentOrNull ?: continue
            if (text.isEmpty()) continue
            val start = obj["start"]?.jsonPrimitive?.doubleOrNull ?: 0.0
            val end = obj["end"]?.jsonPrimitive?.doubleOrNull ?: start
            val join = obj["join"]?.jsonPrimitive?.booleanOrNull ?: false
            out.add(AsrWord(text = text, startSec = start.coerceAtLeast(0.0), endSec = end.coerceAtLeast(start.coerceAtLeast(0.0)), join = join))
        }
        return out
    }
}
