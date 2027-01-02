package com.ismartplayer.core.asr

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages TinyASR's on-demand model catalog, downloads, atomic unpacking, disk cleanup,
 * and single active native model / `tinylid` instance lifecycle inside `noBackupFilesDir/tinyasr`.
 */
@Singleton
class TinyAsrModelManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val modelsDir: File = File(context.noBackupFilesDir, "tinyasr").apply { mkdirs() }
    private val manifestCacheFile: File = File(modelsDir, "models_manifest.json")
    private val metaFile: File = File(modelsDir, "installed_meta.json")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val libraryVersion: Int = TinyAsrNative.versionOrDefault()
    private val downloadProgressMap = ConcurrentHashMap<String, Float>()
    private val downloadErrorMap = ConcurrentHashMap<String, String>()
    private var currentEntries: List<AsrManifestEntry> = emptyList()

    private val _catalogState = MutableStateFlow(
        AsrCatalogState(
            nativeAvailable = TinyAsrNative.isAvailable,
            libraryVersion = libraryVersion
        )
    )
    val catalogState: StateFlow<AsrCatalogState> = _catalogState.asStateFlow()

    @Volatile private var loadedModelFileName: String? = null
    @Volatile private var loadedModelHandle: Long = 0L
    @Volatile private var loadedHasPara: Boolean = false
    @Volatile private var loadedModelLanguages: List<String> = emptyList()
    @Volatile private var loadedLidHandle: Long = 0L
    private val handleLock = Any()

    init {
        loadCachedOrFallbackManifest()
        publishState()
    }

    suspend fun refreshManifest(): Result<Unit> = withContext(Dispatchers.IO) {
        _catalogState.update { it.copy(isRefreshing = true, errorMessage = null) }
        try {
            val req = Request.Builder()
                .url(TinyAsrConstants.MODELS_MANIFEST_URL)
                .header("User-Agent", "iSmartPlayer/1.0 (Android)")
                .build()
            val bodyText = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} fetching TinyASR catalog")
                resp.body?.string()?.takeIf { it.isNotBlank() } ?: error("Empty catalog response")
            }
            val parsed = TinyAsrJsonParser.parseManifest(bodyText, libraryVersion)
            if (parsed.isEmpty()) error("No compatible models found for TinyASR v$libraryVersion")
            manifestCacheFile.writeText(bodyText, Charsets.UTF_8)
            currentEntries = parsed
            publishState(statusMessage = "Language catalog updated (${parsed.count { !it.isHelper }} packs)")
            Result.success(Unit)
        } catch (e: Exception) {
            loadCachedOrFallbackManifest()
            _catalogState.update {
                it.copy(
                    isRefreshing = false,
                    errorMessage = "Using cached catalog: ${e.message ?: "network error"}"
                )
            }
            Result.failure(e)
        }
    }

    suspend fun downloadPack(packId: String): Result<File> = withContext(Dispatchers.IO) {
        val entry = currentEntries.firstOrNull { it.unpackedFileName == packId }
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown pack: $packId"))

        // Auto-fetch required Silero VAD helper whenever downloading a speech language pack.
        if (!entry.isHelper && !isHelperInstalled(TinyAsrConstants.HELPER_VAD)) {
            val vadEntry = currentEntries.firstOrNull { it.helperCode == TinyAsrConstants.HELPER_VAD }
            if (vadEntry != null) {
                val vadRes = downloadSingleEntry(vadEntry)
                if (vadRes.isFailure) return@withContext vadRes
            }
        }
        downloadSingleEntry(entry)
    }

    suspend fun deletePack(packId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val entry = currentEntries.firstOrNull { it.unpackedFileName == packId }
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown pack: $packId"))

        synchronized(handleLock) {
            if (loadedModelFileName == entry.unpackedFileName) {
                releaseLoadedModelsLocked()
            }
            if (entry.helperCode == TinyAsrConstants.HELPER_LID && loadedLidHandle != 0L) {
                TinyAsrNative.nativeLidFree(loadedLidHandle)
                loadedLidHandle = 0L
            }
            if (entry.helperCode == TinyAsrConstants.HELPER_VAD) {
                releaseLoadedModelsLocked()
                if (loadedLidHandle != 0L) {
                    TinyAsrNative.nativeLidFree(loadedLidHandle)
                    loadedLidHandle = 0L
                }
            }
        }

        val file = File(modelsDir, entry.unpackedFileName)
        if (file.exists()) file.delete()
        File(modelsDir, "${entry.unpackedFileName}.tmp").delete()
        val meta = readInstalledMeta().toMutableMap()
        meta.remove(entry.unpackedFileName)
        writeInstalledMeta(meta)
        downloadErrorMap.remove(entry.unpackedFileName)
        downloadProgressMap.remove(entry.unpackedFileName)
        publishState(statusMessage = "Deleted ${entry.unpackedFileName}")
        Result.success(Unit)
    }

    fun isHelperInstalled(helperCode: String): Boolean {
        val entry = currentEntries.firstOrNull { it.helperCode == helperCode } ?: return false
        val file = File(modelsDir, entry.unpackedFileName)
        return file.exists() && file.length() > 0L
    }

    fun installedLanguageCodes(): List<String> {
        val codes = linkedSetOf<String>()
        for (entry in currentEntries) {
            if (entry.isHelper) continue
            val file = File(modelsDir, entry.unpackedFileName)
            if (file.exists() && file.length() > 0L) {
                codes.addAll(entry.languages)
            }
        }
        return codes.toList()
    }

    fun resolvePackForLanguage(langCode: String): AsrManifestEntry? {
        val norm = TinyAsrJsonParser.normalizeCode(langCode)
        val base = norm.substringBefore('-')
        // Exact match first among installed packs.
        for (entry in currentEntries) {
            if (entry.isHelper) continue
            val file = File(modelsDir, entry.unpackedFileName)
            if (!file.exists() || file.length() <= 0L) continue
            if (entry.languages.any { TinyAsrJsonParser.normalizeCode(it) == norm }) {
                return entry
            }
        }
        // Base-language match next (e.g. `hi` -> `hi-mr-ur.tzf`).
        for (entry in currentEntries) {
            if (entry.isHelper) continue
            val file = File(modelsDir, entry.unpackedFileName)
            if (!file.exists() || file.length() <= 0L) continue
            if (entry.languages.any { TinyAsrJsonParser.normalizeCode(it).substringBefore('-') == base }) {
                return entry
            }
        }
        return null
    }

    fun resolveExactLanguageCode(entry: AsrManifestEntry, requestedLang: String): String {
        val norm = TinyAsrJsonParser.normalizeCode(requestedLang)
        val base = norm.substringBefore('-')
        return entry.languages.firstOrNull { TinyAsrJsonParser.normalizeCode(it) == norm }
            ?: entry.languages.firstOrNull { TinyAsrJsonParser.normalizeCode(it).substringBefore('-') == base }
            ?: entry.languages.first()
    }

    /**
     * Loads the given language pack into native memory (replacing any previously loaded pack so peak
     * RAM stays bounded around ~100-120 MiB). Must be called on the dedicated ASR worker thread.
     */
    fun ensureModelsLoadedFor(langCode: String, loadPara: Boolean = true): Result<Pair<Long, String>> {
        if (!TinyAsrNative.isAvailable) {
            return Result.failure(
                IllegalStateException("TinyASR native library is unavailable on this device ABI (requires arm64-v8a).")
            )
        }
        val entry = resolvePackForLanguage(langCode)
            ?: return Result.failure(
                IllegalStateException("Language pack for '${TinyAsrFormatters.friendlyLanguageName(langCode)}' is not downloaded yet. Open Subtitle Settings → Offline AI Captions to download it.")
            )
        val vadEntry = currentEntries.firstOrNull { it.helperCode == TinyAsrConstants.HELPER_VAD }
            ?: return Result.failure(IllegalStateException("Silero VAD entry missing from catalog."))
        val asrFile = File(modelsDir, entry.unpackedFileName)
        val vadFile = File(modelsDir, vadEntry.unpackedFileName)
        if (!vadFile.exists() || vadFile.length() <= 0L) {
            return Result.failure(IllegalStateException("Silero VAD helper (~2 MB) is missing. Download it in Subtitle Settings → Offline AI Captions."))
        }
        val paraFile = if (loadPara) {
            currentEntries.firstOrNull { it.helperCode == TinyAsrConstants.HELPER_PARA }
                ?.let { File(modelsDir, it.unpackedFileName) }
                ?.takeIf { it.exists() && it.length() > 0L }
        } else {
            null
        }
        val effectiveHasPara = paraFile != null

        val resolvedLang = resolveExactLanguageCode(entry, langCode)
        synchronized(handleLock) {
            if (loadedModelHandle != 0L &&
                loadedModelFileName == entry.unpackedFileName &&
                loadedHasPara == effectiveHasPara
            ) {
                return Result.success(loadedModelHandle to resolvedLang)
            }
            releaseLoadedModelsLocked()
            return try {
                val handle = TinyAsrNative.nativeLoadModels(
                    asrPath = asrFile.absolutePath,
                    vadPath = vadFile.absolutePath,
                    paraPath = paraFile?.absolutePath,
                    requestedThreads = 0 // pin to big cores automatically
                )
                if (handle == 0L) {
                    error("TinyASR returned null model handle")
                }
                loadedModelHandle = handle
                loadedModelFileName = entry.unpackedFileName
                loadedHasPara = effectiveHasPara
                loadedModelLanguages = runCatching { TinyAsrNative.nativeGetModelLanguages(handle).toList() }
                    .getOrDefault(entry.languages)
                publishState()
                val actualLang = loadedModelLanguages.firstOrNull {
                    TinyAsrJsonParser.normalizeCode(it) == TinyAsrJsonParser.normalizeCode(resolvedLang)
                } ?: resolvedLang
                Result.success(handle to actualLang)
            } catch (e: Throwable) {
                // Remove potentially corrupted file so user can cleanly redownload.
                if (e.message?.contains("corrupt", ignoreCase = true) == true ||
                    e.message?.contains("invalid", ignoreCase = true) == true
                ) {
                    asrFile.delete()
                }
                publishState()
                Result.failure(IllegalStateException("Failed to load ${entry.unpackedFileName}: ${e.message}", e))
            }
        }
    }

    /**
     * Attempts spoken language detection across installed packs using `tinylid` if installed.
     * Returns `(detectedCode, probability)` or `null` when unavailable or no speech detected.
     */
    fun detectInstalledLanguage(mono16kPcm: FloatArray): Pair<String, Float>? {
        if (!TinyAsrNative.isAvailable || mono16kPcm.isEmpty()) return null
        val installed = installedLanguageCodes()
        if (installed.isEmpty()) return null
        if (installed.size == 1) return installed.first() to 1.0f

        val lidEntry = currentEntries.firstOrNull { it.helperCode == TinyAsrConstants.HELPER_LID } ?: return null
        val lidFile = File(modelsDir, lidEntry.unpackedFileName)
        if (!lidFile.exists() || lidFile.length() <= 0L) return null
        val vadFile = currentEntries.firstOrNull { it.helperCode == TinyAsrConstants.HELPER_VAD }
            ?.let { File(modelsDir, it.unpackedFileName) }
            ?.takeIf { it.exists() && it.length() > 0L }

        val candidatesCsv = installed.groupBy { TinyAsrJsonParser.normalizeCode(it).substringBefore('-') }
            .values
            .joinToString(",") { it.first() }

        val result = synchronized(handleLock) {
            if (loadedLidHandle == 0L) {
                loadedLidHandle = runCatching {
                    TinyAsrNative.nativeLidLoad(lidFile.absolutePath, vadFile?.absolutePath, 2)
                }.getOrDefault(0L)
            }
            if (loadedLidHandle == 0L) return null
            runCatching { TinyAsrNative.nativeLidDetect(loadedLidHandle, mono16kPcm, candidatesCsv) }.getOrNull()
        } ?: return null

        val parts = result.split('|')
        if (parts.size != 2) return null
        val code = parts[0].trim()
        val prob = parts[1].trim().toFloatOrNull() ?: 0f
        return if (code.isNotBlank()) code to prob else null
    }

    fun releaseLoadedModels() {
        synchronized(handleLock) {
            releaseLoadedModelsLocked()
            if (loadedLidHandle != 0L) {
                runCatching { TinyAsrNative.nativeLidFree(loadedLidHandle) }
                loadedLidHandle = 0L
            }
        }
        publishState()
    }

    private fun releaseLoadedModelsLocked() {
        if (loadedModelHandle != 0L) {
            runCatching { TinyAsrNative.nativeFreeModels(loadedModelHandle) }
            loadedModelHandle = 0L
            loadedModelFileName = null
            loadedHasPara = false
            loadedModelLanguages = emptyList()
        }
    }

    private fun downloadSingleEntry(entry: AsrManifestEntry): Result<File> {
        val id = entry.unpackedFileName
        val destFile = File(modelsDir, id)
        val tmpFile = File(modelsDir, "$id.tmp")
        downloadErrorMap.remove(id)
        downloadProgressMap[id] = 0.01f
        publishState()

        return try {
            val req = Request.Builder()
                .url(entry.modelUrl)
                .header("User-Agent", "iSmartPlayer/1.0 (Android)")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} downloading $id")
                val body = resp.body ?: error("Empty download body for $id")
                val totalBytes = body.contentLength()
                var readBytes = 0L

                val rawStream = object : java.io.FilterInputStream(BufferedInputStream(body.byteStream(), 32 * 1024)) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        val n = super.read(b, off, len)
                        if (n > 0) {
                            readBytes += n
                            val pct = if (totalBytes > 0) {
                                (readBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                            } else {
                                (downloadProgressMap[id] ?: 0.1f).coerceAtMost(0.9f)
                            }
                            val prev = downloadProgressMap[id] ?: 0f
                            if (pct - prev >= 0.03f || pct >= 0.99f) {
                                downloadProgressMap[id] = pct
                                publishState()
                            }
                        }
                        return n
                    }
                }

                val streamToCopy = if (entry.fileName.endsWith(".gz", ignoreCase = true)) {
                    GZIPInputStream(rawStream, 32 * 1024)
                } else {
                    rawStream
                }

                tmpFile.delete()
                streamToCopy.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                        }
                        output.flush()
                    }
                }
            }
            if (!tmpFile.exists() || tmpFile.length() <= 0L) {
                error("Unpacked file was empty for $id")
            }
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            val meta = readInstalledMeta().toMutableMap()
            meta[id] = entry.version
            writeInstalledMeta(meta)
            downloadProgressMap.remove(id)
            publishState(statusMessage = "Downloaded ${friendlyTitle(entry)}")
            Result.success(destFile)
        } catch (e: Exception) {
            tmpFile.delete()
            downloadProgressMap.remove(id)
            downloadErrorMap[id] = e.message ?: "Download failed"
            publishState()
            Result.failure(e)
        }
    }

    private fun loadCachedOrFallbackManifest() {
        val raw = manifestCacheFile.takeIf { it.exists() }?.readText(Charsets.UTF_8)
            ?: TinyAsrConstants.FALLBACK_MODELS_JSON
        val parsed = TinyAsrJsonParser.parseManifest(raw, libraryVersion)
        currentEntries = if (parsed.isNotEmpty()) {
            parsed
        } else {
            TinyAsrJsonParser.parseManifest(TinyAsrConstants.FALLBACK_MODELS_JSON, libraryVersion)
        }
    }

    private fun readInstalledMeta(): Map<String, Int> {
        if (!metaFile.exists()) return emptyMap()
        return runCatching {
            val obj = json.parseToJsonElement(metaFile.readText(Charsets.UTF_8)) as? JsonObject ?: return emptyMap()
            obj.entries.mapNotNull { (k, v) ->
                val ver = v.jsonPrimitive.intOrNull ?: return@mapNotNull null
                k to ver
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun writeInstalledMeta(meta: Map<String, Int>) {
        val body = meta.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
            val safeKey = k.replace("\"", "")
            "\"$safeKey\":$v"
        }
        runCatching { metaFile.writeText(body, Charsets.UTF_8) }
    }

    private fun friendlyTitle(entry: AsrManifestEntry): String = when (entry.helperCode) {
        TinyAsrConstants.HELPER_VAD -> "Silero VAD (Required)"
        TinyAsrConstants.HELPER_LID -> "Language Detector (tinylid)"
        TinyAsrConstants.HELPER_PARA -> "Paragraph Formatter (tinypar)"
        else -> {
            val primary = entry.languages
                .map { it.substringBefore('-').substringBefore('_') }
                .distinct()
                .take(4)
                .joinToString(" • ") { TinyAsrFormatters.friendlyLanguageName(it) }
            val extra = entry.languages
                .map { it.substringBefore('-').substringBefore('_') }
                .distinct().size - 4
            if (extra > 0) "$primary +$extra more" else primary
        }
    }

    private fun approxSize(entry: AsrManifestEntry): String = when (entry.helperCode) {
        TinyAsrConstants.HELPER_VAD -> "~2 MB"
        TinyAsrConstants.HELPER_LID -> "~4 MB"
        TinyAsrConstants.HELPER_PARA -> "~0.7 MB"
        else -> "~30–38 MB"
    }

    private fun priorityOrder(entry: AsrManifestEntry): Int = when {
        entry.helperCode == TinyAsrConstants.HELPER_VAD -> 0
        entry.helperCode == TinyAsrConstants.HELPER_LID -> 1
        entry.helperCode == TinyAsrConstants.HELPER_PARA -> 2
        "en" in entry.languages -> 10
        "hi" in entry.languages -> 11
        "te" in entry.languages || "ta" in entry.languages -> 12
        "bn" in entry.languages -> 13
        "gu" in entry.languages || "pa" in entry.languages -> 14
        "es" in entry.languages -> 15
        "fr" in entry.languages -> 16
        else -> 50
    }

    private fun publishState(statusMessage: String? = null) {
        val sorted = currentEntries.sortedWith(compareBy({ priorityOrder(it) }, { it.unpackedFileName }))
        var totalDisk = 0L
        val items = sorted.map { entry ->
            val id = entry.unpackedFileName
            val file = File(modelsDir, id)
            val exists = file.exists() && file.length() > 0L
            if (exists) totalDisk += file.length()
            val dlProgress = downloadProgressMap[id]
            val err = downloadErrorMap[id]
            val status = when {
                dlProgress != null -> AsrPackStatus.DOWNLOADING
                exists -> AsrPackStatus.INSTALLED
                err != null -> AsrPackStatus.ERROR
                else -> AsrPackStatus.NOT_DOWNLOADED
            }
            val labelList = entry.languages.joinToString(", ") {
                if (entry.isHelper) it else it
            }
            AsrPackItem(
                id = id,
                title = friendlyTitle(entry),
                languages = entry.languages,
                languageLabels = if (entry.isHelper) {
                    when (entry.helperCode) {
                        TinyAsrConstants.HELPER_VAD -> "Detects speech vs silence/noise (MIT)"
                        TinyAsrConstants.HELPER_LID -> "Auto-detects 78 spoken languages"
                        TinyAsrConstants.HELPER_PARA -> "Improves long-form line breaks (optional)"
                        else -> labelList
                    }
                } else {
                    "Codes: $labelList"
                },
                modelUrl = entry.modelUrl,
                unpackedFileName = id,
                version = entry.version,
                isHelper = entry.isHelper,
                approxSizeLabel = approxSize(entry),
                status = status,
                downloadProgress = dlProgress ?: if (exists) 1f else 0f,
                installedSizeBytes = if (exists) file.length() else 0L,
                errorMessage = err
            )
        }
        _catalogState.update {
            it.copy(
                nativeAvailable = TinyAsrNative.isAvailable,
                libraryVersion = libraryVersion,
                isRefreshing = false,
                packs = items,
                installedLanguageCodes = installedLanguageCodes(),
                hasVadInstalled = isHelperInstalled(TinyAsrConstants.HELPER_VAD),
                hasLidInstalled = isHelperInstalled(TinyAsrConstants.HELPER_LID),
                hasParaInstalled = isHelperInstalled(TinyAsrConstants.HELPER_PARA),
                loadedPackName = loadedModelFileName,
                totalDiskBytes = totalDisk,
                statusMessage = statusMessage ?: it.statusMessage
            )
        }
    }
}
