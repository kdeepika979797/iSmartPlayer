package com.ismartplayer.core.asr

enum class AsrPackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    INSTALLED,
    ERROR
}

data class AsrWord(
    val text: String,
    val startSec: Double,
    val endSec: Double,
    val join: Boolean = false
)

data class AsrSubtitleSegment(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class AsrSessionEvents(
    val committedWords: List<AsrWord> = emptyList(),
    val replacedWords: List<AsrWord>? = null,
    val hasPartial: Boolean = false,
    val openWords: List<AsrWord> = emptyList(),
    val tailWords: List<AsrWord> = emptyList(),
    val endOfUtteranceProbability: Double? = null
)

data class AsrManifestEntry(
    val languages: List<String>,
    val modelUrl: String,
    val version: Int
) {
    val fileName: String
        get() = modelUrl.substringAfterLast('/').substringBefore('?')

    val unpackedFileName: String
        get() = fileName.removeSuffix(".gz")

    val isHelper: Boolean
        get() = languages.size == 1 && languages.first().lowercase() in HELPER_CODES

    val helperCode: String?
        get() = if (isHelper) languages.first().lowercase() else null

    companion object {
        val HELPER_CODES = setOf("tinylid", "tinypar", "silero-vad")
    }
}

data class AsrPackItem(
    val id: String,
    val title: String,
    val languages: List<String>,
    val languageLabels: String,
    val modelUrl: String,
    val unpackedFileName: String,
    val version: Int,
    val isHelper: Boolean,
    val approxSizeLabel: String,
    val status: AsrPackStatus = AsrPackStatus.NOT_DOWNLOADED,
    val downloadProgress: Float = 0f,
    val installedSizeBytes: Long = 0L,
    val errorMessage: String? = null
)

data class AsrCatalogState(
    val nativeAvailable: Boolean = false,
    val libraryVersion: Int = TinyAsrConstants.DEFAULT_LIBRARY_VERSION,
    val isRefreshing: Boolean = false,
    val packs: List<AsrPackItem> = emptyList(),
    val installedLanguageCodes: List<String> = emptyList(),
    val hasVadInstalled: Boolean = false,
    val hasLidInstalled: Boolean = false,
    val hasParaInstalled: Boolean = false,
    val loadedPackName: String? = null,
    val totalDiskBytes: Long = 0L,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class LiveCaptionUiState(
    val active: Boolean = false,
    val loadingModel: Boolean = false,
    val usingLookahead: Boolean = false,
    val languageCode: String = "",
    val text: String = "",
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class AsrGenerationUiState(
    val generating: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val savedFilePath: String? = null
)

object TinyAsrConstants {
    const val PINNED_UPSTREAM_COMMIT = "82df8aaa266baacd80f54f80459028dd24e55b31"
    const val DEFAULT_LIBRARY_VERSION = 10
    const val SAMPLE_RATE_HZ = 16_000
    const val MODELS_MANIFEST_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json"
    const val HELPER_VAD = "silero-vad"
    const val HELPER_LID = "tinylid"
    const val HELPER_PARA = "tinypar"
    const val AUTO_LANGUAGE = "auto"

    /**
     * Exact v10 fallback manifest mirroring TelegramMessenger/TinyASR `models.json`
     * so browsing/downloading works even if the manifest URL is unreachable momentarily.
     */
    const val FALLBACK_MODELS_JSON = """
[
  { "languages": ["tinylid"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/tinylid.bin.gz", "version": 10 },
  { "languages": ["tinypar"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/tinypar.tpar.gz", "version": 10 },
  { "languages": ["silero-vad"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/silero_vad.onnx.gz", "version": 10 },
  { "languages": ["en", "ru", "uk"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-ru-uk.tzf.gz", "version": 10 },
  { "languages": ["hi", "hi-Deva", "mr", "mr-Deva", "ur"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/hi-mr-ur.tzf.gz", "version": 10 },
  { "languages": ["ta", "te", "kn", "ml"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ta-te-kn-ml.tzf.gz", "version": 10 },
  { "languages": ["bn"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/bn.tzf.gz", "version": 10 },
  { "languages": ["gu", "pa", "si", "or", "as"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/gu-bn-pa-si-or-as.tzf.gz", "version": 10 },
  { "languages": ["es", "it", "pt"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-es-it-pt.tzf.gz", "version": 10 },
  { "languages": ["fr", "de"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/fr-de.tzf.gz", "version": 10 },
  { "languages": ["zh-Hans", "zh-Hant"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/zh.tzf.gz", "version": 10 },
  { "languages": ["ja", "ja-Hira", "ja-Kana"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ja.tzf.gz", "version": 10 },
  { "languages": ["ko"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ko.tzf.gz", "version": 10 },
  { "languages": ["yue"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/yue.tzf.gz", "version": 10 },
  { "languages": ["ar", "ar-EG", "ar-Levantine", "ar-Gulf", "ar-IQ", "ar-MA", "ar-DZ", "ar-TN", "ar-LY", "ar-SD", "ar-YE", "ar-MR"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ar.tzf.gz", "version": 10 },
  { "languages": ["fa"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/fa.tzf.gz", "version": 10 },
  { "languages": ["tr", "az"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/tr-az.tzf.gz", "version": 10 },
  { "languages": ["id", "ms"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/id-ms.tzf.gz", "version": 10 },
  { "languages": ["vi"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/vi.tzf.gz", "version": 10 },
  { "languages": ["th", "lo"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/th-lo.tzf.gz", "version": 10 },
  { "languages": ["pl", "cs", "sk"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/pl-cs-sk.tzf.gz", "version": 10 },
  { "languages": ["nl", "sv", "no-Bokmål", "no-Nynorsk", "da", "is", "af"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/nl-sv-no-da-is-af.tzf.gz", "version": 10 },
  { "languages": ["ro", "sq"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ro-sq.tzf.gz", "version": 10 },
  { "languages": ["hu", "fi", "et"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/hu-fi-et.tzf.gz", "version": 10 },
  { "languages": ["el"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/el.tzf.gz", "version": 10 },
  { "languages": ["bg", "sr", "sr-Latn", "hr", "bs", "sl", "mk"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/bg-sr-hr-bs-sl-mk.tzf.gz", "version": 10 },
  { "languages": ["be"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/be.tzf.gz", "version": 10 },
  { "languages": ["lt", "lv"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/lt-lv.tzf.gz", "version": 10 },
  { "languages": ["he"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/he.tzf.gz", "version": 10 },
  { "languages": ["am"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/am.tzf.gz", "version": 10 },
  { "languages": ["ku-Kurmanji", "ku-Sorani"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ku.tzf.gz", "version": 10 },
  { "languages": ["my"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/my.tzf.gz", "version": 10 },
  { "languages": ["km"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-km.tzf.gz", "version": 10 },
  { "languages": ["uz-Latn", "uz-Latin-Russian", "uz-Cyrl"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/uz.tzf.gz", "version": 10 },
  { "languages": ["kk", "ky"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/kk-ky.tzf.gz", "version": 10 },
  { "languages": ["tg"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/tg.tzf.gz", "version": 10 },
  { "languages": ["tk"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/tk.tzf.gz", "version": 10 },
  { "languages": ["mn"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/mn.tzf.gz", "version": 10 },
  { "languages": ["tt", "ba"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/tt-ba.tzf.gz", "version": 10 },
  { "languages": ["ka", "hy"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ka-hy.tzf.gz", "version": 10 }
]
    """
}
