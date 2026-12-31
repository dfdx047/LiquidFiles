// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

#include "zip_core.hpp"

#include <jni.h>
#include <string>
#include <unordered_set>
#include <vector>

namespace {

std::string jstring_to_std(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    if (!chars) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

struct JniCallbackBridge {
    JNIEnv* env = nullptr;
    jobject callback = nullptr;
    jmethodID onProgressId = nullptr;
    jmethodID onEntryDoneId = nullptr;
    jmethodID onErrorId = nullptr;

    bool init(JNIEnv* e, jobject cb) {
        env = e;
        callback = cb;
        if (!cb) return true;
        jclass cls = env->GetObjectClass(cb);
        if (!cls) return false;
        onProgressId = env->GetMethodID(cls, "onProgress", "(Ljava/lang/String;JJ)Z");
        onEntryDoneId = env->GetMethodID(cls, "onEntryDone", "(Ljava/lang/String;)V");
        onErrorId = env->GetMethodID(cls, "onError", "(Ljava/lang/String;)V");
        env->DeleteLocalRef(cls);
        return onProgressId && onEntryDoneId && onErrorId;
    }

    bool progress(const char* currentFile, uint64_t done, uint64_t total) const {
        if (!callback || !onProgressId) return true;
        if (env->PushLocalFrame(8) < 0) return false;
        jstring jFile = currentFile ? env->NewStringUTF(currentFile) : nullptr;
        jboolean cont = env->CallBooleanMethod(
            callback,
            onProgressId,
            jFile,
            static_cast<jlong>(done),
            static_cast<jlong>(total)
        );
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            cont = JNI_FALSE;
        }
        env->PopLocalFrame(nullptr);
        return cont == JNI_TRUE;
    }

    void entryDone(const std::string& entryPath) const {
        if (!callback || !onEntryDoneId) return;
        if (env->PushLocalFrame(8) < 0) return;
        jstring jPath = env->NewStringUTF(entryPath.c_str());
        env->CallVoidMethod(callback, onEntryDoneId, jPath);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }
        env->PopLocalFrame(nullptr);
    }

    void error(const std::string& message) const {
        if (!callback || !onErrorId || message.empty()) return;
        if (env->PushLocalFrame(8) < 0) return;
        jstring jMsg = env->NewStringUTF(message.c_str());
        env->CallVoidMethod(callback, onErrorId, jMsg);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
        }
        env->PopLocalFrame(nullptr);
    }
};

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_dfdx047_liquidfiles_data_archive_NativeArchiveBridge_nativeHardwareInfo(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string info = lf_archive::hardware_summary();
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT jint JNICALL
Java_com_dfdx047_liquidfiles_data_archive_NativeArchiveBridge_nativeExtractZip(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jArchivePath,
    jstring jDestDir,
    jobjectArray jCompletedEntries,
    jobject jCallback
) {
    const std::string archivePath = jstring_to_std(env, jArchivePath);
    const std::string destDir = jstring_to_std(env, jDestDir);

    std::unordered_set<std::string> completed;
    if (jCompletedEntries) {
        const jsize n = env->GetArrayLength(jCompletedEntries);
        completed.reserve(static_cast<size_t>(n));
        for (jsize i = 0; i < n; ++i) {
            auto* jStr = static_cast<jstring>(env->GetObjectArrayElement(jCompletedEntries, i));
            if (jStr) {
                completed.insert(jstring_to_std(env, jStr));
                env->DeleteLocalRef(jStr);
            }
        }
    }

    JniCallbackBridge bridge;
    if (!bridge.init(env, jCallback)) {
        return lf_archive::RESULT_ERROR;
    }

    std::string errorOut;
    const int res = lf_archive::extract_zip_parallel(
        archivePath,
        destDir,
        completed,
        [&](const char* file, uint64_t done, uint64_t total) {
            return bridge.progress(file, done, total);
        },
        [&](const std::string& path) {
            bridge.entryDone(path);
        },
        errorOut
    );
    if (res == lf_archive::RESULT_ERROR) {
        bridge.error(errorOut);
    }
    return res;
}

JNIEXPORT jint JNICALL
Java_com_dfdx047_liquidfiles_data_archive_NativeArchiveBridge_nativeVerifyZip(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jArchivePath,
    jobject jCallback
) {
    const std::string archivePath = jstring_to_std(env, jArchivePath);
    JniCallbackBridge bridge;
    if (!bridge.init(env, jCallback)) {
        return lf_archive::RESULT_ERROR;
    }

    std::string errorOut;
    const int res = lf_archive::verify_zip_parallel(
        archivePath,
        [&](const char* file, uint64_t done, uint64_t total) {
            return bridge.progress(file, done, total);
        },
        errorOut
    );
    if (res == lf_archive::RESULT_ERROR) {
        bridge.error(errorOut);
    }
    return res;
}

JNIEXPORT jint JNICALL
Java_com_dfdx047_liquidfiles_data_archive_NativeArchiveBridge_nativeCompressZip(
    JNIEnv* env,
    jobject /* thiz */,
    jobjectArray jSourcePaths,
    jstring jOutputPath,
    jint levelIndex,
    jobject jCallback
) {
    std::vector<std::string> sources;
    if (jSourcePaths) {
        const jsize n = env->GetArrayLength(jSourcePaths);
        sources.reserve(static_cast<size_t>(n));
        for (jsize i = 0; i < n; ++i) {
            auto* jStr = static_cast<jstring>(env->GetObjectArrayElement(jSourcePaths, i));
            if (jStr) {
                sources.push_back(jstring_to_std(env, jStr));
                env->DeleteLocalRef(jStr);
            }
        }
    }
    const std::string outputPath = jstring_to_std(env, jOutputPath);

    JniCallbackBridge bridge;
    if (!bridge.init(env, jCallback)) {
        return lf_archive::RESULT_ERROR;
    }

    std::string errorOut;
    const int res = lf_archive::compress_zip_parallel(
        sources,
        outputPath,
        static_cast<int>(levelIndex),
        [&](const char* file, uint64_t done, uint64_t total) {
            return bridge.progress(file, done, total);
        },
        errorOut
    );
    if (res == lf_archive::RESULT_ERROR) {
        bridge.error(errorOut);
    }
    return res;
}

JNIEXPORT jlong JNICALL
Java_com_dfdx047_liquidfiles_data_archive_NativeArchiveBridge_nativeCrc32(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray jData,
    jint len,
    jlong prevCrc
) {
    if (!jData || len <= 0) return prevCrc;
    jbyte* ptr = env->GetByteArrayElements(jData, nullptr);
    if (!ptr) return prevCrc;
    const uint32_t crc = lf_archive::crc32_hw(
        static_cast<uint32_t>(prevCrc),
        reinterpret_cast<const uint8_t*>(ptr),
        static_cast<size_t>(len)
    );
    env->ReleaseByteArrayElements(jData, ptr, JNI_ABORT);
    return static_cast<jlong>(crc) & 0xFFFFFFFFLL;
}

JNIEXPORT jlong JNICALL
Java_com_dfdx047_liquidfiles_data_archive_NativeArchiveBridge_nativeCrc32Combine(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong crc1,
    jlong crc2,
    jlong len2
) {
    const uint32_t combined = lf_archive::crc32_combine_hw(
        static_cast<uint32_t>(crc1),
        static_cast<uint32_t>(crc2),
        static_cast<uint64_t>(len2)
    );
    return static_cast<jlong>(combined) & 0xFFFFFFFFLL;
}

JNIEXPORT jbyteArray JNICALL
Java_com_dfdx047_liquidfiles_data_archive_NativeArchiveBridge_nativeDeflateBlock(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray jInput,
    jint len,
    jint level,
    jboolean isFinal
) {
    if (!jInput || len < 0) return nullptr;
    jbyte* ptr = env->GetByteArrayElements(jInput, nullptr);
    if (!ptr) return nullptr;
    std::vector<uint8_t> out;
    const bool ok = lf_archive::deflate_raw_block(
        reinterpret_cast<const uint8_t*>(ptr),
        static_cast<size_t>(len),
        static_cast<int>(level),
        isFinal == JNI_TRUE,
        out
    );
    env->ReleaseByteArrayElements(jInput, ptr, JNI_ABORT);
    if (!ok) return nullptr;

    jbyteArray arr = env->NewByteArray(static_cast<jsize>(out.size()));
    if (!arr) return nullptr;
    if (!out.empty()) {
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte*>(out.data()));
    }
    return arr;
}

} // extern "C"
