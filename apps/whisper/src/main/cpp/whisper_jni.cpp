#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <algorithm>
#include <thread>
#include "whisper.h"

#define LOG_TAG "WhisperJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

extern "C" JNIEXPORT jlong JNICALL
Java_com_yilai_whisper_WhisperBridge_nativeInit(JNIEnv *env, jobject /*thiz*/, jstring model_path) {
    if (model_path == nullptr) {
        LOGE("model_path is null");
        return 0;
    }
    const char *path = env->GetStringUTFChars(model_path, nullptr);
    if (path == nullptr) {
        LOGE("GetStringUTFChars failed for model_path");
        return 0;
    }
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    cparams.flash_attn = false;
    whisper_context *ctx = whisper_init_from_file_with_params(path, cparams);
    env->ReleaseStringUTFChars(model_path, path);
    if (ctx == nullptr) {
        LOGE("Failed to load model");
        return 0;
    }
    LOGI("Model loaded");
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_yilai_whisper_WhisperBridge_nativeTranscribe(
        JNIEnv *env,
        jobject /*thiz*/,
        jlong context_ptr,
        jfloatArray pcm_array,
        jstring language_str) {
    whisper_context *ctx = reinterpret_cast<whisper_context *>(context_ptr);
    if (ctx == nullptr || pcm_array == nullptr || language_str == nullptr) {
        return env->NewStringUTF("");
    }

    jsize len = env->GetArrayLength(pcm_array);
    if (len <= 0) {
        return env->NewStringUTF("");
    }
    std::vector<float> pcm(static_cast<size_t>(len));
    env->GetFloatArrayRegion(pcm_array, 0, len, pcm.data());

    const char *language = env->GetStringUTFChars(language_str, nullptr);
    if (language == nullptr) {
        return env->NewStringUTF("");
    }

    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language = language;
    params.detect_language = false;
    params.translate = false;
    params.print_special = false;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.single_segment = false;
    params.no_context = true;
    params.suppress_blank = true;
    params.n_threads = std::min(4, static_cast<int>(std::thread::hardware_concurrency()));
    if (params.n_threads < 2) params.n_threads = 2;

    int rc = whisper_full(ctx, params, pcm.data(), static_cast<int>(pcm.size()));
    env->ReleaseStringUTFChars(language_str, language);

    if (rc != 0) {
        LOGE("whisper_full failed rc=%d", rc);
        return env->NewStringUTF("");
    }

    std::string text;
    int segments = whisper_full_n_segments(ctx);
    for (int i = 0; i < segments; i++) {
        const char *seg = whisper_full_get_segment_text(ctx, i);
        if (seg != nullptr) text += seg;
    }
    // Trim leading/trailing whitespace and whisper's leading space convention.
    while (!text.empty() && (text.front() == ' ' || text.front() == '\n')) text.erase(text.begin());
    while (!text.empty() && (text.back() == ' ' || text.back() == '\n')) text.pop_back();
    return env->NewStringUTF(text.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_yilai_whisper_WhisperBridge_nativeRelease(JNIEnv * /*env*/, jobject /*thiz*/, jlong context_ptr) {
    whisper_context *ctx = reinterpret_cast<whisper_context *>(context_ptr);
    if (ctx != nullptr) {
        whisper_free(ctx);
        LOGI("Model released");
    }
}
