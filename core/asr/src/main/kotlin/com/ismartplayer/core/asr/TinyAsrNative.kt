package com.ismartplayer.core.asr

/**
 * Safe JNI facade over `libismart_tinyasr.so` (which links Telegram's Apache-2.0 `libtinyasr.a`).
 * Gracefully reports `isAvailable = false` on builds or ABIs where the native library is absent
 * (e.g., x86_64 emulators or non-native JVM unit tests).
 */
object TinyAsrNative {

    val isAvailable: Boolean = try {
        System.loadLibrary("ismart_tinyasr")
        true
    } catch (_: Throwable) {
        false
    }

    fun versionOrDefault(): Int =
        if (isAvailable) runCatching { nativeGetVersion() }.getOrDefault(TinyAsrConstants.DEFAULT_LIBRARY_VERSION)
        else TinyAsrConstants.DEFAULT_LIBRARY_VERSION

    @JvmStatic external fun nativeGetVersion(): Int
    @JvmStatic external fun nativePinBigCores(): Int

    @JvmStatic external fun nativeLoadModels(
        asrPath: String,
        vadPath: String,
        paraPath: String?,
        requestedThreads: Int
    ): Long

    @JvmStatic external fun nativeFreeModels(handle: Long)
    @JvmStatic external fun nativeGetModelLanguages(handle: Long): Array<String>

    @JvmStatic external fun nativeSessionNew(
        modelsHandle: Long,
        lang: String,
        beam: Int,
        lowCpu: Boolean,
        contextTitle: String?
    ): Long

    @JvmStatic external fun nativeSessionPush(sessionHandle: Long, pcm: FloatArray): String?
    @JvmStatic external fun nativeSessionFinish(sessionHandle: Long): String?
    @JvmStatic external fun nativeSessionFree(sessionHandle: Long)

    @JvmStatic external fun nativeFileNew(
        modelsHandle: Long,
        lang: String,
        beam: Int,
        contextTitle: String?
    ): Long

    @JvmStatic external fun nativeFilePush(fileHandle: Long, pcm: FloatArray, sampleCount: Int)
    @JvmStatic external fun nativeFileFinish(fileHandle: Long)
    @JvmStatic external fun nativeFileNext(fileHandle: Long): String?
    @JvmStatic external fun nativeFileProgress(fileHandle: Long): Float
    @JvmStatic external fun nativeFileSetVadThresholds(fileHandle: Long, vadOn: Float, vadOff: Float)
    @JvmStatic external fun nativeFileFree(fileHandle: Long)

    @JvmStatic external fun nativeLidLoad(lidPath: String, vadPath: String?, requestedThreads: Int): Long
    @JvmStatic external fun nativeLidFree(lidHandle: Long)
    @JvmStatic external fun nativeLidDetect(lidHandle: Long, pcm: FloatArray, candidatesCsv: String?): String?
}
