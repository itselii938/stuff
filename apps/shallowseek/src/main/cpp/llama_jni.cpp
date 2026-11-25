#include <android/log.h>
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cstdint>
#include <cstring>
#include <exception>
#include <memory>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#include "chat.h"
#include "common.h"
#include "ggml-backend.h"
#include "llama.h"
#include "sampling.h"

namespace {

constexpr const char * kLogTag = "ShallowSeekLlama";

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  kLogTag, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  kLogTag, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, kLogTag, __VA_ARGS__)

std::mutex g_state_mutex;
std::mutex g_err_mutex;

llama_model *             g_model = nullptr;
llama_context *           g_ctx   = nullptr;
common_chat_templates_ptr g_templates;
std::string               g_loaded_path;
std::string               g_loaded_info_json;
std::string               g_last_error;
std::string               g_last_llama_err;

std::atomic<bool> g_backend_initialized{false};
std::atomic<bool> g_abort_requested{false};

void set_last_error(const std::string & msg) {
    std::lock_guard<std::mutex> lock(g_err_mutex);
    g_last_error = msg;
}

std::string get_last_error_copy() {
    std::lock_guard<std::mutex> lock(g_err_mutex);
    if (!g_last_error.empty()) {
        return g_last_error;
    }
    return g_last_llama_err;
}

void clear_last_errors() {
    std::lock_guard<std::mutex> lock(g_err_mutex);
    g_last_error.clear();
    g_last_llama_err.clear();
}

void android_log_callback(enum ggml_log_level level, const char * text, void * /*user_data*/) {
    if (!text) return;
    int prio = ANDROID_LOG_INFO;
    switch (level) {
        case GGML_LOG_LEVEL_ERROR: prio = ANDROID_LOG_ERROR; break;
        case GGML_LOG_LEVEL_WARN:  prio = ANDROID_LOG_WARN;  break;
        case GGML_LOG_LEVEL_INFO:  prio = ANDROID_LOG_INFO;  break;
        case GGML_LOG_LEVEL_DEBUG: prio = ANDROID_LOG_DEBUG; break;
        default:                   prio = ANDROID_LOG_DEFAULT; break;
    }
    if (level == GGML_LOG_LEVEL_ERROR) {
        std::string line(text);
        while (!line.empty() && (line.back() == '\n' || line.back() == '\r')) {
            line.pop_back();
        }
        if (!line.empty()) {
            std::lock_guard<std::mutex> lock(g_err_mutex);
            g_last_llama_err = line;
        }
    }
    if (level <= GGML_LOG_LEVEL_INFO) {
        __android_log_write(prio, kLogTag, text);
    }
}

bool abort_callback(void * /*user_data*/) {
    return g_abort_requested.load(std::memory_order_relaxed);
}

std::string bytes_to_string(JNIEnv * env, jbyteArray arr) {
    if (!arr) return {};
    const jsize len = env->GetArrayLength(arr);
    if (len <= 0) return {};
    std::string out(static_cast<size_t>(len), '\0');
    env->GetByteArrayRegion(arr, 0, len, reinterpret_cast<jbyte *>(&out[0]));
    return out;
}

jbyteArray string_to_jbytes(JNIEnv * env, const std::string & s) {
    const jsize len = static_cast<jsize>(s.size());
    jbyteArray arr = env->NewByteArray(len);
    if (arr && len > 0) {
        env->SetByteArrayRegion(arr, 0, len, reinterpret_cast<const jbyte *>(s.data()));
    }
    return arr;
}

std::string jstring_to_ascii_string(JNIEnv * env, jstring s) {
    if (!s) return {};
    const char * chars = env->GetStringUTFChars(s, nullptr);
    if (!chars) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

std::string json_escape(const std::string & input) {
    std::ostringstream os;
    os << '"';
    for (unsigned char c : input) {
        switch (c) {
            case '"':  os << "\\\""; break;
            case '\\': os << "\\\\"; break;
            case '\b': os << "\\b";  break;
            case '\f': os << "\\f";  break;
            case '\n': os << "\\n";  break;
            case '\r': os << "\\r";  break;
            case '\t': os << "\\t";  break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", static_cast<unsigned int>(c));
                    os << buf;
                } else {
                    os << static_cast<char>(c);
                }
                break;
        }
    }
    os << '"';
    return os.str();
}

bool is_valid_utf8(const std::string & s) {
    const unsigned char * bytes = reinterpret_cast<const unsigned char *>(s.data());
    size_t i = 0;
    const size_t n = s.size();
    while (i < n) {
        int extra = 0;
        const unsigned char c = bytes[i];
        if ((c & 0x80) == 0x00) {
            extra = 0;
        } else if ((c & 0xE0) == 0xC0) {
            extra = 1;
        } else if ((c & 0xF0) == 0xE0) {
            extra = 2;
        } else if ((c & 0xF8) == 0xF0) {
            extra = 3;
        } else {
            return false;
        }
        if (i + static_cast<size_t>(extra) >= n) {
            return false;
        }
        for (int k = 1; k <= extra; ++k) {
            if ((bytes[i + k] & 0xC0) != 0x80) {
                return false;
            }
        }
        i += static_cast<size_t>(extra) + 1;
    }
    return true;
}

std::string sanitize_lossy_utf8(const std::string & s) {
    // Strip incomplete trailing multi-byte sequence if any remained at stream end.
    size_t keep = s.size();
    while (keep > 0 && !is_valid_utf8(s.substr(0, keep))) {
        --keep;
    }
    return s.substr(0, keep);
}

void free_loaded_locked() {
    g_templates.reset();
    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_loaded_path.clear();
    g_loaded_info_json.clear();
}

const char * kv_type_name(ggml_type t) {
    switch (t) {
        case GGML_TYPE_Q8_0: return "q8_0";
        case GGML_TYPE_F16:  return "f16";
        case GGML_TYPE_Q4_0: return "q4_0";
        default:             return "other";
    }
}

bool contains_case_insensitive(const std::string & haystack, const std::string & needle) {
    if (needle.empty()) return false;
    auto it = std::search(
        haystack.begin(), haystack.end(),
        needle.begin(), needle.end(),
        [](unsigned char a, unsigned char b) {
            return std::tolower(a) == std::tolower(b);
        }
    );
    return it != haystack.end();
}

bool model_looks_like_reasoning(const llama_model * model, const common_chat_templates * tmpls, const std::string & desc) {
    if (tmpls && common_chat_templates_support_enable_thinking(tmpls)) {
        return true;
    }
    if (model) {
        const char * raw_tmpl = llama_model_chat_template(model, nullptr);
        if (raw_tmpl) {
            std::string t(raw_tmpl);
            if (t.find("<think>") != std::string::npos ||
                t.find("<|thought|>") != std::string::npos ||
                t.find("enable_thinking") != std::string::npos) {
                return true;
            }
        }
    }
    return contains_case_insensitive(desc, "gemma4") ||
           contains_case_insensitive(desc, "gemma-4") ||
           contains_case_insensitive(desc, "deepseek") ||
           contains_case_insensitive(desc, "qwen3");
}

bool ends_with(const std::string & str, const std::string & suffix) {
    return !suffix.empty() &&
           str.size() >= suffix.size() &&
           str.compare(str.size() - suffix.size(), suffix.size(), suffix) == 0;
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeInitBackend(
    JNIEnv * env,
    jobject /*thiz*/,
    jstring jnativeLibDir
) {
    try {
        bool expected = false;
        if (!g_backend_initialized.compare_exchange_strong(expected, true)) {
            return;
        }
        llama_log_set(android_log_callback, nullptr);
        const std::string libDir = jstring_to_ascii_string(env, jnativeLibDir);
        if (!libDir.empty()) {
            LOGI("Loading ggml backends from %s", libDir.c_str());
            ggml_backend_load_all_from_path(libDir.c_str());
        } else {
            ggml_backend_load_all();
        }
        if (ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU) == nullptr) {
            // Fallback via linker namespace if native libs are mapped inside APK without extraction.
            static const char * const kCpuCandidates[] = {
                "libggml-cpu-android_armv9.2_2.so",
                "libggml-cpu-android_armv9.2_1.so",
                "libggml-cpu-android_armv9.0_1.so",
                "libggml-cpu-android_armv8.6_1.so",
                "libggml-cpu-android_armv8.2_2.so",
                "libggml-cpu-android_armv8.2_1.so",
                "libggml-cpu-android_armv8.0_1.so",
            };
            for (const char * cand : kCpuCandidates) {
                if (ggml_backend_load(cand) != nullptr) {
                    LOGI("Loaded fallback CPU backend: %s", cand);
                    break;
                }
            }
        }
        llama_backend_init();
        LOGI("llama.cpp backend initialized (regs=%zu, devs=%zu)",
             ggml_backend_reg_count(), ggml_backend_dev_count());
    } catch (const std::exception & e) {
        LOGE("nativeInitBackend exception: %s", e.what());
        set_last_error(e.what());
        g_backend_initialized.store(false);
    } catch (...) {
        LOGE("nativeInitBackend unknown exception");
        set_last_error("Unknown nativeInitBackend error");
        g_backend_initialized.store(false);
    }
}

JNIEXPORT jbyteArray JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeGetLastError(
    JNIEnv * env,
    jobject /*thiz*/
) {
    return string_to_jbytes(env, get_last_error_copy());
}

JNIEXPORT jbyteArray JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeProbeModel(
    JNIEnv * env,
    jobject /*thiz*/,
    jbyteArray jmodelPathUtf8
) {
    const std::string modelPath = bytes_to_string(env, jmodelPathUtf8);
    if (modelPath.empty()) {
        return string_to_jbytes(env, "{\"ok\":false,\"error\":\"Empty model path\"}");
    }

    try {
        llama_model_params mparams = llama_model_default_params();
        mparams.n_gpu_layers = 0;
        mparams.load_mode    = LLAMA_LOAD_MODE_MMAP;
        mparams.lazy_mode    = LLAMA_LAZY_MODE_AUTO;
        mparams.vocab_only   = true;

        std::unique_ptr<llama_model, decltype(&llama_model_free)> model(
            llama_model_load_from_file(modelPath.c_str(), mparams),
            &llama_model_free
        );
        if (!model) {
            return string_to_jbytes(
                env,
                "{\"ok\":false,\"error\":" + json_escape("Failed to read GGUF metadata") + "}"
            );
        }

        char desc[256] = {0};
        llama_model_desc(model.get(), desc, sizeof(desc));

        const int32_t  trainCtx  = llama_model_n_ctx_train(model.get());
        const uint64_t nParams   = llama_model_n_params(model.get());
        const uint64_t modelSize = llama_model_size(model.get());
        const bool     hasDecoder = llama_model_has_decoder(model.get());

        common_chat_templates_ptr tmpls;
        try {
            tmpls = common_chat_templates_init(model.get(), "");
        } catch (...) {
            tmpls.reset();
        }
        const bool explicitTemplate = tmpls && common_chat_templates_was_explicit(tmpls.get());
        const bool supportsThinking = model_looks_like_reasoning(model.get(), tmpls.get(), desc);

        std::ostringstream os;
        os << "{"
           << "\"ok\":true,"
           << "\"desc\":" << json_escape(desc) << ","
           << "\"nCtxTrain\":" << trainCtx << ","
           << "\"nParams\":" << nParams << ","
           << "\"modelBytes\":" << modelSize << ","
           << "\"hasDecoder\":" << (hasDecoder ? "true" : "false") << ","
           << "\"explicitTemplate\":" << (explicitTemplate ? "true" : "false") << ","
           << "\"supportsThinking\":" << (supportsThinking ? "true" : "false") << ","
           << "\"supportsTools\":false"
           << "}";
        return string_to_jbytes(env, os.str());
    } catch (const std::exception & e) {
        return string_to_jbytes(env, "{\"ok\":false,\"error\":" + json_escape(e.what()) + "}");
    } catch (...) {
        return string_to_jbytes(env, "{\"ok\":false,\"error\":\"Unknown probe exception\"}");
    }
}

JNIEXPORT jbyteArray JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeLoadModel(
    JNIEnv * env,
    jobject /*thiz*/,
    jbyteArray jmodelPathUtf8,
    jint jrequestedCtx,
    jint jnBatch,
    jint jnUbatch,
    jint jnThreads,
    jboolean juseMmap,
    jboolean juseQ8Kv
) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    clear_last_errors();
    free_loaded_locked();
    g_abort_requested.store(false, std::memory_order_relaxed);

    const std::string modelPath = bytes_to_string(env, jmodelPathUtf8);
    if (modelPath.empty()) {
        set_last_error("Empty GGUF file path");
        return string_to_jbytes(env, "");
    }

    try {
        llama_model_params mparams = llama_model_default_params();
        mparams.n_gpu_layers = 0;
        mparams.load_mode    = (juseMmap == JNI_TRUE) ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;
        mparams.lazy_mode    = LLAMA_LAZY_MODE_AUTO;

        LOGI("Loading GGUF model: %s (mmap=%d)", modelPath.c_str(), (juseMmap == JNI_TRUE) ? 1 : 0);
        llama_model * model = llama_model_load_from_file(modelPath.c_str(), mparams);
        if (!model) {
            const std::string err = get_last_error_copy();
            set_last_error(err.empty() ? "llama_model_load_from_file returned null" : err);
            return string_to_jbytes(env, "");
        }

        const int32_t trainCtx = llama_model_n_ctx_train(model);
        int32_t targetCtx = std::max(512, static_cast<int32_t>(jrequestedCtx));
        if (trainCtx > 0) {
            targetCtx = std::min(targetCtx, trainCtx);
        }

        const int32_t batchSize  = std::max(32, static_cast<int32_t>(jnBatch));
        const int32_t ubatchSize = std::min(batchSize, std::max(16, static_cast<int32_t>(jnUbatch)));
        const int32_t threads    = std::max(1, std::min(8, static_cast<int32_t>(jnThreads)));

        struct KvCandidate {
            ggml_type k;
            ggml_type v;
            llama_flash_attn_type fa;
        };

        std::vector<KvCandidate> kvCandidates;
        if (juseQ8Kv == JNI_TRUE) {
            kvCandidates.push_back({GGML_TYPE_Q8_0, GGML_TYPE_Q8_0, LLAMA_FLASH_ATTN_TYPE_ENABLED});
            kvCandidates.push_back({GGML_TYPE_Q8_0, GGML_TYPE_Q8_0, LLAMA_FLASH_ATTN_TYPE_AUTO});
            kvCandidates.push_back({GGML_TYPE_Q8_0, GGML_TYPE_F16,  LLAMA_FLASH_ATTN_TYPE_AUTO});
        }
        kvCandidates.push_back({GGML_TYPE_F16, GGML_TYPE_F16, LLAMA_FLASH_ATTN_TYPE_AUTO});

        std::vector<int32_t> ctxCandidates;
        ctxCandidates.push_back(targetCtx);
        if (targetCtx > 2048) ctxCandidates.push_back(2048);
        if (targetCtx > 1024) ctxCandidates.push_back(1024);
        if (targetCtx > 512)  ctxCandidates.push_back(512);

        llama_context * ctx = nullptr;
        ggml_type chosenK = GGML_TYPE_F16;
        ggml_type chosenV = GGML_TYPE_F16;

        for (int32_t ctxCandidate : ctxCandidates) {
            for (const auto & kv : kvCandidates) {
                llama_context_params cparams = llama_context_default_params();
                cparams.n_ctx           = static_cast<uint32_t>(ctxCandidate);
                cparams.n_batch         = static_cast<uint32_t>(batchSize);
                cparams.n_ubatch        = static_cast<uint32_t>(std::min(ubatchSize, ctxCandidate));
                cparams.n_threads       = threads;
                cparams.n_threads_batch = threads;
                cparams.type_k          = kv.k;
                cparams.type_v          = kv.v;
                cparams.flash_attn_type = kv.fa;
                cparams.abort_callback  = abort_callback;
                cparams.abort_callback_data = nullptr;

                try {
                    ctx = llama_init_from_model(model, cparams);
                    if (ctx) {
                        chosenK = kv.k;
                        chosenV = kv.v;
                        break;
                    }
                } catch (const std::exception & e) {
                    LOGW("Context candidate (ctx=%d, k=%s, v=%s, fa=%d) rejected: %s",
                         ctxCandidate, kv_type_name(kv.k), kv_type_name(kv.v), static_cast<int>(kv.fa), e.what());
                    ctx = nullptr;
                }
            }
            if (ctx) break;
        }

        if (!ctx) {
            llama_model_free(model);
            const std::string err = get_last_error_copy();
            set_last_error(err.empty() ? "Not enough free RAM to allocate GGUF KV cache/context" : err);
            return string_to_jbytes(env, "");
        }

        common_chat_templates_ptr tmpls;
        try {
            tmpls = common_chat_templates_init(model, "");
        } catch (const std::exception & e) {
            LOGW("Default chat template failed (%s); falling back to chatml", e.what());
            tmpls = common_chat_templates_init(model, "chatml");
        }

        char desc[256] = {0};
        llama_model_desc(model, desc, sizeof(desc));

        const uint32_t actualCtx        = llama_n_ctx(ctx);
        const bool     supportsThinking = model_looks_like_reasoning(model, tmpls.get(), desc);

        std::ostringstream os;
        os << "{"
           << "\"desc\":" << json_escape(desc) << ","
           << "\"actualCtx\":" << actualCtx << ","
           << "\"nCtxTrain\":" << trainCtx << ","
           << "\"nBatch\":" << llama_n_batch(ctx) << ","
           << "\"nUbatch\":" << llama_n_ubatch(ctx) << ","
           << "\"nThreads\":" << llama_n_threads(ctx) << ","
           << "\"mmap\":" << (juseMmap == JNI_TRUE ? "true" : "false") << ","
           << "\"kvK\":" << json_escape(kv_type_name(chosenK)) << ","
           << "\"kvV\":" << json_escape(kv_type_name(chosenV)) << ","
           << "\"supportsThinking\":" << (supportsThinking ? "true" : "false") << ","
           << "\"supportsTools\":false"
           << "}";

        g_model            = model;
        g_ctx              = ctx;
        g_templates        = std::move(tmpls);
        g_loaded_path      = modelPath;
        g_loaded_info_json = os.str();

        LOGI("Loaded GGUF context: %s", g_loaded_info_json.c_str());
        return string_to_jbytes(env, g_loaded_info_json);
    } catch (const std::exception & e) {
        free_loaded_locked();
        set_last_error(e.what());
        return string_to_jbytes(env, "");
    } catch (...) {
        free_loaded_locked();
        set_last_error("Unknown native error loading GGUF model");
        return string_to_jbytes(env, "");
    }
}

JNIEXPORT jbyteArray JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeGetBackendInfo(
    JNIEnv * env,
    jobject /*thiz*/
) {
    std::ostringstream os;
    const size_t nDevs = ggml_backend_dev_count();
    os << "devs=" << nDevs << ";";
    for (size_t i = 0; i < nDevs; ++i) {
        ggml_backend_dev_t dev = ggml_backend_dev_get(i);
        const char * name = dev ? ggml_backend_dev_name(dev) : "?";
        const char * desc = dev ? ggml_backend_dev_description(dev) : "?";
        if (i > 0) os << ",";
        os << name << "(" << desc << ")";
    }
    return string_to_jbytes(env, os.str());
}

JNIEXPORT jbyteArray JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeGetLoadedInfo(
    JNIEnv * env,
    jobject /*thiz*/
) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    return string_to_jbytes(env, g_loaded_info_json);
}

JNIEXPORT jint JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeGenerateStream(
    JNIEnv * env,
    jobject /*thiz*/,
    jobjectArray jroles,
    jobjectArray jcontentsUtf8,
    jboolean jenableThinking,
    jfloat jtemperature,
    jint jmaxOutputTokens,
    jobject jcallback
) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    clear_last_errors();
    g_abort_requested.store(false, std::memory_order_relaxed);

    if (!g_model || !g_ctx) {
        set_last_error("No GGUF model loaded");
        return -1;
    }

    jclass cbClass = env->GetObjectClass(jcallback);
    jmethodID onDeltaMethod = cbClass ? env->GetMethodID(cbClass, "onDelta", "([B[B)V") : nullptr;
    if (cbClass) env->DeleteLocalRef(cbClass);
    if (!onDeltaMethod) {
        set_last_error("StreamCallback.onDelta method not found");
        return -2;
    }

    auto emit_bytes = [&](const std::string & thinking, const std::string & content) {
        if (thinking.empty() && content.empty()) return;
        jbyteArray jthink = string_to_jbytes(env, thinking);
        jbyteArray jcont  = string_to_jbytes(env, content);
        env->CallVoidMethod(jcallback, onDeltaMethod, jthink, jcont);
        if (jthink) env->DeleteLocalRef(jthink);
        if (jcont)  env->DeleteLocalRef(jcont);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            g_abort_requested.store(true, std::memory_order_relaxed);
        }
    };

    try {
        const jsize msgCount = jroles ? env->GetArrayLength(jroles) : 0;
        const jsize cntCount = jcontentsUtf8 ? env->GetArrayLength(jcontentsUtf8) : 0;
        const jsize count = std::min(msgCount, cntCount);

        common_chat_templates_inputs inputs;
        inputs.add_generation_prompt = true;
        inputs.use_jinja             = true;
        inputs.reasoning_format      = COMMON_REASONING_FORMAT_DEEPSEEK;
        inputs.enable_thinking       = (jenableThinking == JNI_TRUE);

        for (jsize i = 0; i < count; ++i) {
            jstring jrole = static_cast<jstring>(env->GetObjectArrayElement(jroles, i));
            jbyteArray jcontent = static_cast<jbyteArray>(env->GetObjectArrayElement(jcontentsUtf8, i));

            common_chat_msg msg;
            msg.role    = jstring_to_ascii_string(env, jrole);
            msg.content = bytes_to_string(env, jcontent);
            inputs.messages.push_back(std::move(msg));

            if (jrole)    env->DeleteLocalRef(jrole);
            if (jcontent) env->DeleteLocalRef(jcontent);
        }

        const llama_vocab * vocab = llama_model_get_vocab(g_model);
        std::unique_ptr<common_chat_session> session;
        try {
            if (!g_templates) {
                g_templates = common_chat_templates_init(g_model, "");
            }
            session = std::make_unique<common_chat_session>(g_templates.get(), vocab, inputs);
        } catch (const std::exception & e) {
            LOGW("Chat template application failed (%s), retrying with chatml", e.what());
            auto fallbackTmpl = common_chat_templates_init(g_model, "chatml");
            inputs.enable_thinking = false;
            session = std::make_unique<common_chat_session>(fallbackTmpl.get(), vocab, inputs);
        }

        // Tokenize template parts while keeping user-input parts unparsed for special tokens.
        std::vector<llama_token> promptTokens;
        const auto & parts = session->prompt().parts;
        for (size_t i = 0; i < parts.size(); ++i) {
            auto partTokens = common_tokenize(
                vocab,
                parts[i].text,
                /*add_special=*/(i == 0),
                /*parse_special=*/!parts[i].is_input
            );
            promptTokens.insert(promptTokens.end(), partTokens.begin(), partTokens.end());
        }

        const int32_t nCtx   = static_cast<int32_t>(llama_n_ctx(g_ctx));
        const int32_t nBatch = std::max(1, static_cast<int32_t>(llama_n_batch(g_ctx)));

        if (promptTokens.empty()) {
            set_last_error("Formatted prompt tokenized to 0 tokens");
            return -3;
        }
        if (static_cast<int32_t>(promptTokens.size()) >= nCtx - 16) {
            // Trim oldest middle tokens while keeping the recent tail within context headroom.
            const int32_t keepLimit = std::max(64, nCtx - 128);
            if (static_cast<int32_t>(promptTokens.size()) > keepLimit) {
                const llama_token bos = promptTokens.front();
                const size_t tailStart = promptTokens.size() - static_cast<size_t>(keepLimit - 1);
                std::vector<llama_token> trimmed;
                trimmed.reserve(static_cast<size_t>(keepLimit));
                trimmed.push_back(bos);
                trimmed.insert(trimmed.end(), promptTokens.begin() + static_cast<ptrdiff_t>(tailStart), promptTokens.end());
                promptTokens.swap(trimmed);
            }
        }

        llama_memory_clear(llama_get_memory(g_ctx), false);

        common_batch batch(g_ctx);
        const int32_t nPrompt = static_cast<int32_t>(promptTokens.size());
        for (int32_t i = 0; i < nPrompt; i += nBatch) {
            if (g_abort_requested.load(std::memory_order_relaxed)) {
                return 1;
            }
            const int32_t cur = std::min(nPrompt - i, nBatch);
            batch.clear();
            for (int32_t j = 0; j < cur; ++j) {
                const bool wantLogit = (i + j == nPrompt - 1);
                batch.add(promptTokens[static_cast<size_t>(i + j)], i + j, 0, wantLogit);
            }
            const int32_t decRes = llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get());
            if (decRes != 0) {
                if (g_abort_requested.load(std::memory_order_relaxed)) {
                    return 1;
                }
                set_last_error("llama_process failed during prompt prefill");
                return -4;
            }
        }

        common_params_sampling sparams;
        sparams.temp = std::max(0.0f, static_cast<float>(jtemperature));
        sparams.top_k = 40;
        sparams.top_p = 0.95f;
        sparams.min_p = 0.05f;
        session->apply_sampling(sparams);

        std::unique_ptr<common_sampler, decltype(&common_sampler_free)> sampler(
            common_sampler_init(g_model, sparams),
            &common_sampler_free
        );
        if (!sampler) {
            set_last_error("common_sampler_init failed");
            return -5;
        }

        int32_t nCur = nPrompt;
        const int32_t maxTokens = std::max(1, std::min(static_cast<int32_t>(jmaxOutputTokens), nCtx - nPrompt - 2));
        int32_t generated = 0;

        common_chat_input pendingChunk;
        std::string rawGenerated;
        const auto & stops = session->additional_stops();

        while (generated < maxTokens && nCur < nCtx - 1) {
            if (g_abort_requested.load(std::memory_order_relaxed)) {
                break;
            }

            const llama_token id = common_sampler_sample(sampler.get(), g_ctx, -1);
            common_sampler_accept(sampler.get(), id, true);

            if (llama_vocab_is_eog(vocab, id)) {
                break;
            }

            const std::string piece = common_token_to_piece(g_ctx, id, /*special=*/true);
            rawGenerated += piece;

            bool hitStop = false;
            for (const auto & stop : stops) {
                if (ends_with(rawGenerated, stop)) {
                    hitStop = true;
                    break;
                }
            }

            pendingChunk.append(piece, id);
            if (is_valid_utf8(pendingChunk.text) && !hitStop) {
                const common_chat_msg prev = session->msg();
                const common_chat_msg & nxt = session->feed(pendingChunk);
                const auto diffs = common_chat_msg_diff::compute_diffs(prev, nxt);
                for (const auto & d : diffs) {
                    emit_bytes(d.reasoning_content_delta, d.content_delta);
                }
                pendingChunk = common_chat_input();
            }

            if (hitStop || g_abort_requested.load(std::memory_order_relaxed)) {
                break;
            }

            batch.clear();
            batch.add(id, nCur, 0, true);
            const int32_t decRes = llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get());
            if (decRes != 0) {
                if (g_abort_requested.load(std::memory_order_relaxed)) {
                    break;
                }
                set_last_error("llama_process failed during generation");
                return -6;
            }

            ++nCur;
            ++generated;
        }

        // Flush any remaining partial chunk when ending cleanly.
        if (!pendingChunk.empty() && !is_valid_utf8(pendingChunk.text)) {
            pendingChunk.text = sanitize_lossy_utf8(pendingChunk.text);
        }
        const common_chat_msg prev = session->msg();
        const common_chat_msg & nxt = session->finish(pendingChunk);
        const auto diffs = common_chat_msg_diff::compute_diffs(prev, nxt);
        for (const auto & d : diffs) {
            emit_bytes(d.reasoning_content_delta, d.content_delta);
        }

        return g_abort_requested.load(std::memory_order_relaxed) ? 1 : 0;
    } catch (const std::exception & e) {
        set_last_error(e.what());
        return -7;
    } catch (...) {
        set_last_error("Unknown native error during GGUF generation");
        return -8;
    }
}

JNIEXPORT void JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeCancelGeneration(
    JNIEnv * /*env*/,
    jobject /*thiz*/
) {
    g_abort_requested.store(true, std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_com_yilai_ai_data_local_LlamaBridge_nativeUnloadModel(
    JNIEnv * /*env*/,
    jobject /*thiz*/
) {
    g_abort_requested.store(true, std::memory_order_relaxed);
    std::lock_guard<std::mutex> lock(g_state_mutex);
    free_loaded_locked();
}

} // extern "C"
