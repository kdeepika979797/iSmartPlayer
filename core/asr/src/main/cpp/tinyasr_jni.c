#define _GNU_SOURCE
#include <android/log.h>
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "tinyasr.h"
#include "tinylid.h"

#define LOG_TAG "iSmartTinyASR"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE];
    int n = 0;
    int max = 0;
    int big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[80];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (max > 0 && cap[i] * 10 >= max * 7) {
            CPU_SET(i, &set);
            big++;
        }
    }
    if (big > 4) big = 4;
    if (big > 0) {
        sched_setaffinity(0, sizeof(set), &set);
    }
    return big;
}

static void throw_runtime(JNIEnv *env, const char *msg) {
    jclass cls = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (cls != NULL) {
        (*env)->ThrowNew(env, cls, msg != NULL ? msg : "TinyASR native error");
    }
}

static jstring new_utf8_or_null(JNIEnv *env, const char *str) {
    if (str == NULL) return NULL;
    return (*env)->NewStringUTF(env, str);
}

JNIEXPORT jint JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeGetVersion(JNIEnv *env, jclass clazz) {
    return (jint) tinyasr_version();
}

JNIEXPORT jint JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativePinBigCores(JNIEnv *env, jclass clazz) {
    return (jint) pin_to_big_cores();
}

JNIEXPORT jlong JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeLoadModels(
    JNIEnv *env,
    jclass clazz,
    jstring asrPathObj,
    jstring vadPathObj,
    jstring paraPathObj,
    jint requestedThreads
) {
    if (asrPathObj == NULL || vadPathObj == NULL) {
        throw_runtime(env, "ASR or VAD model path is null");
        return 0L;
    }

    const char *asrPath = (*env)->GetStringUTFChars(env, asrPathObj, NULL);
    const char *vadPath = (*env)->GetStringUTFChars(env, vadPathObj, NULL);
    const char *paraPath = (paraPathObj != NULL) ? (*env)->GetStringUTFChars(env, paraPathObj, NULL) : NULL;

    char err[512];
    err[0] = '\0';
    tinyasr_models *models = tinyasr_load_file(asrPath, vadPath, err, sizeof(err));

    if (models != NULL) {
        if (paraPath != NULL && paraPath[0] != '\0') {
            char paraErr[256];
            paraErr[0] = '\0';
            if (!tinyasr_set_para_file(models, paraPath, paraErr, sizeof(paraErr))) {
                LOGE("Optional tinypar load failed: %s", paraErr);
            }
        }
        int threads = (int) requestedThreads;
        if (threads <= 0) {
            int big = pin_to_big_cores();
            threads = (big > 0) ? big : 2;
        }
        if (threads > 4) threads = 4;
        tinyasr_set_threads(models, (uint32_t) threads);
        LOGI("Loaded TinyASR models (threads=%d, langs=%u)", threads, tinyasr_lang_count(models));
    }

    (*env)->ReleaseStringUTFChars(env, asrPathObj, asrPath);
    (*env)->ReleaseStringUTFChars(env, vadPathObj, vadPath);
    if (paraPathObj != NULL && paraPath != NULL) {
        (*env)->ReleaseStringUTFChars(env, paraPathObj, paraPath);
    }

    if (models == NULL) {
        throw_runtime(env, err[0] != '\0' ? err : "Failed to load TinyASR model files");
        return 0L;
    }
    return (jlong) (uintptr_t) models;
}

JNIEXPORT void JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeFreeModels(JNIEnv *env, jclass clazz, jlong handle) {
    if (handle != 0L) {
        tinyasr_free((tinyasr_models *) (uintptr_t) handle);
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeGetModelLanguages(JNIEnv *env, jclass clazz, jlong handle) {
    jclass strCls = (*env)->FindClass(env, "java/lang/String");
    if (strCls == NULL) return NULL;
    if (handle == 0L) {
        return (*env)->NewObjectArray(env, 0, strCls, NULL);
    }
    tinyasr_models *models = (tinyasr_models *) (uintptr_t) handle;
    uint32_t count = tinyasr_lang_count(models);
    jobjectArray arr = (*env)->NewObjectArray(env, (jsize) count, strCls, NULL);
    if (arr == NULL) return NULL;
    for (uint32_t i = 0; i < count; i++) {
        const char *code = tinyasr_lang(models, i);
        jstring s = new_utf8_or_null(env, code != NULL ? code : "");
        (*env)->SetObjectArrayElement(env, arr, (jsize) i, s);
        if (s != NULL) (*env)->DeleteLocalRef(env, s);
    }
    return arr;
}

JNIEXPORT jlong JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeSessionNew(
    JNIEnv *env,
    jclass clazz,
    jlong modelsHandle,
    jstring langObj,
    jint beam,
    jboolean lowCpu,
    jstring contextTitleObj
) {
    if (modelsHandle == 0L || langObj == NULL) {
        throw_runtime(env, "Models handle or language is null");
        return 0L;
    }
    const char *lang = (*env)->GetStringUTFChars(env, langObj, NULL);
    char err[512];
    err[0] = '\0';
    tinyasr_session *session = tinyasr_session_new(
        (const tinyasr_models *) (uintptr_t) modelsHandle,
        lang,
        NULL,
        (uint32_t) (beam < 0 ? 0 : beam),
        lowCpu ? 1 : 0,
        err,
        sizeof(err)
    );
    (*env)->ReleaseStringUTFChars(env, langObj, lang);

    if (session == NULL) {
        throw_runtime(env, err[0] != '\0' ? err : "Failed to create TinyASR live session");
        return 0L;
    }

    if (contextTitleObj != NULL) {
        const char *ctxTitle = (*env)->GetStringUTFChars(env, contextTitleObj, NULL);
        if (ctxTitle != NULL && ctxTitle[0] != '\0') {
            tinyasr_session_set_context(session, ctxTitle, NULL, NULL, 1.5f);
        }
        if (ctxTitle != NULL) {
            (*env)->ReleaseStringUTFChars(env, contextTitleObj, ctxTitle);
        }
    }
    return (jlong) (uintptr_t) session;
}

JNIEXPORT jstring JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeSessionPush(
    JNIEnv *env,
    jclass clazz,
    jlong sessionHandle,
    jfloatArray pcmArray
) {
    if (sessionHandle == 0L || pcmArray == NULL) return NULL;
    jsize len = (*env)->GetArrayLength(env, pcmArray);
    if (len <= 0) return NULL;
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcmArray, NULL);
    if (pcm == NULL) return NULL;

    const char *json = tinyasr_session_push((tinyasr_session *) (uintptr_t) sessionHandle, pcm, (size_t) len);
    (*env)->ReleaseFloatArrayElements(env, pcmArray, pcm, JNI_ABORT);
    return new_utf8_or_null(env, json);
}

JNIEXPORT jstring JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeSessionFinish(JNIEnv *env, jclass clazz, jlong sessionHandle) {
    if (sessionHandle == 0L) return NULL;
    const char *json = tinyasr_session_finish((tinyasr_session *) (uintptr_t) sessionHandle);
    return new_utf8_or_null(env, json);
}

JNIEXPORT void JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeSessionFree(JNIEnv *env, jclass clazz, jlong sessionHandle) {
    if (sessionHandle != 0L) {
        tinyasr_session_free((tinyasr_session *) (uintptr_t) sessionHandle);
    }
}

JNIEXPORT jlong JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeFileNew(
    JNIEnv *env,
    jclass clazz,
    jlong modelsHandle,
    jstring langObj,
    jint beam,
    jstring contextTitleObj
) {
    if (modelsHandle == 0L || langObj == NULL) {
        throw_runtime(env, "Models handle or language is null");
        return 0L;
    }
    const char *lang = (*env)->GetStringUTFChars(env, langObj, NULL);
    char err[512];
    err[0] = '\0';
    tinyasr_file *file = tinyasr_file_new(
        (const tinyasr_models *) (uintptr_t) modelsHandle,
        lang,
        (uint32_t) (beam < 0 ? 0 : beam),
        err,
        sizeof(err)
    );
    (*env)->ReleaseStringUTFChars(env, langObj, lang);

    if (file == NULL) {
        throw_runtime(env, err[0] != '\0' ? err : "Failed to create TinyASR file transcriber");
        return 0L;
    }

    if (contextTitleObj != NULL) {
        const char *ctxTitle = (*env)->GetStringUTFChars(env, contextTitleObj, NULL);
        if (ctxTitle != NULL && ctxTitle[0] != '\0') {
            tinyasr_file_set_context(file, ctxTitle, NULL, NULL, 1.5f);
        }
        if (ctxTitle != NULL) {
            (*env)->ReleaseStringUTFChars(env, contextTitleObj, ctxTitle);
        }
    }
    return (jlong) (uintptr_t) file;
}

JNIEXPORT void JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeFilePush(
    JNIEnv *env,
    jclass clazz,
    jlong fileHandle,
    jfloatArray pcmArray,
    jint sampleCount
) {
    if (fileHandle == 0L || pcmArray == NULL || sampleCount <= 0) return;
    jsize len = (*env)->GetArrayLength(env, pcmArray);
    if (sampleCount > len) sampleCount = len;
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcmArray, NULL);
    if (pcm == NULL) return;
    tinyasr_file_push((tinyasr_file *) (uintptr_t) fileHandle, pcm, (size_t) sampleCount);
    (*env)->ReleaseFloatArrayElements(env, pcmArray, pcm, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeFileFinish(JNIEnv *env, jclass clazz, jlong fileHandle) {
    if (fileHandle != 0L) {
        tinyasr_file_finish((tinyasr_file *) (uintptr_t) fileHandle);
    }
}

JNIEXPORT jstring JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeFileNext(JNIEnv *env, jclass clazz, jlong fileHandle) {
    if (fileHandle == 0L) return NULL;
    const char *json = tinyasr_file_next((tinyasr_file *) (uintptr_t) fileHandle);
    return new_utf8_or_null(env, json);
}

JNIEXPORT jfloat JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeFileProgress(JNIEnv *env, jclass clazz, jlong fileHandle) {
    if (fileHandle == 0L) return -1.0f;
    return tinyasr_file_progress((const tinyasr_file *) (uintptr_t) fileHandle);
}

JNIEXPORT void JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeFileSetVadThresholds(
    JNIEnv *env,
    jclass clazz,
    jlong fileHandle,
    jfloat vadOn,
    jfloat vadOff
) {
    if (fileHandle != 0L) {
        tinyasr_file_set_vad_thresholds(
            (tinyasr_file *) (uintptr_t) fileHandle,
            (float) vadOn,
            (float) vadOff
        );
    }
}

JNIEXPORT void JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeFileFree(JNIEnv *env, jclass clazz, jlong fileHandle) {
    if (fileHandle != 0L) {
        tinyasr_file_free((tinyasr_file *) (uintptr_t) fileHandle);
    }
}

static uint8_t *read_entire_file(const char *path, size_t *outLen) {
    *outLen = 0;
    if (path == NULL || path[0] == '\0') return NULL;
    FILE *f = fopen(path, "rb");
    if (f == NULL) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) {
        fclose(f);
        return NULL;
    }
    long sz = ftell(f);
    if (sz <= 0 || fseek(f, 0, SEEK_SET) != 0) {
        fclose(f);
        return NULL;
    }
    uint8_t *buf = (uint8_t *) malloc((size_t) sz);
    if (buf == NULL) {
        fclose(f);
        return NULL;
    }
    size_t got = fread(buf, 1, (size_t) sz, f);
    fclose(f);
    if (got != (size_t) sz) {
        free(buf);
        return NULL;
    }
    *outLen = (size_t) sz;
    return buf;
}

JNIEXPORT jlong JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeLidLoad(
    JNIEnv *env,
    jclass clazz,
    jstring lidPathObj,
    jstring vadPathObj,
    jint requestedThreads
) {
    if (lidPathObj == NULL) return 0L;
    const char *lidPath = (*env)->GetStringUTFChars(env, lidPathObj, NULL);
    size_t lidLen = 0;
    uint8_t *lidBytes = read_entire_file(lidPath, &lidLen);
    (*env)->ReleaseStringUTFChars(env, lidPathObj, lidPath);
    if (lidBytes == NULL) return 0L;

    TinylidModel *lid = tinylid_load(lidBytes, lidLen);
    free(lidBytes);
    if (lid == NULL) return 0L;

    if (vadPathObj != NULL) {
        const char *vadPath = (*env)->GetStringUTFChars(env, vadPathObj, NULL);
        size_t vadLen = 0;
        uint8_t *vadBytes = read_entire_file(vadPath, &vadLen);
        (*env)->ReleaseStringUTFChars(env, vadPathObj, vadPath);
        if (vadBytes != NULL) {
            tinylid_set_vad(lid, vadBytes, vadLen);
            free(vadBytes);
        }
    }

    int threads = (int) requestedThreads;
    if (threads <= 0) threads = 2;
    if (threads > 4) threads = 4;
    tinylid_set_threads(lid, (uint32_t) threads);
    return (jlong) (uintptr_t) lid;
}

JNIEXPORT void JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeLidFree(JNIEnv *env, jclass clazz, jlong lidHandle) {
    if (lidHandle != 0L) {
        tinylid_free((TinylidModel *) (uintptr_t) lidHandle);
    }
}

JNIEXPORT jstring JNICALL
Java_com_ismartplayer_core_asr_TinyAsrNative_nativeLidDetect(
    JNIEnv *env,
    jclass clazz,
    jlong lidHandle,
    jfloatArray pcmArray,
    jstring candidatesObj
) {
    if (lidHandle == 0L || pcmArray == NULL) return NULL;
    jsize len = (*env)->GetArrayLength(env, pcmArray);
    if (len <= 0) return NULL;
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcmArray, NULL);
    if (pcm == NULL) return NULL;

    const char *candidates = (candidatesObj != NULL)
        ? (*env)->GetStringUTFChars(env, candidatesObj, NULL)
        : NULL;

    char langOut[64];
    langOut[0] = '\0';
    float prob = 0.0f;
    int32_t rc = tinylid_detect(
        (const TinylidModel *) (uintptr_t) lidHandle,
        pcm,
        (size_t) len,
        candidates,
        langOut,
        sizeof(langOut),
        &prob
    );

    if (candidatesObj != NULL && candidates != NULL) {
        (*env)->ReleaseStringUTFChars(env, candidatesObj, candidates);
    }
    (*env)->ReleaseFloatArrayElements(env, pcmArray, pcm, JNI_ABORT);

    if (rc != 1 || langOut[0] == '\0') return NULL;
    char result[96];
    snprintf(result, sizeof(result), "%s|%.4f", langOut, prob);
    return new_utf8_or_null(env, result);
}
