#include "pocketai_llama.h"

#ifdef __ANDROID__
#include <android/log.h>
#include <sys/auxv.h>
#include <asm/hwcap.h>
#define LOG_TAG "PocketAI_Native"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#include <cstdio>
#define LOGI(...) do { printf("[INFO] "); printf(__VA_ARGS__); printf("\n"); } while(0)
#define LOGW(...) do { printf("[WARN] "); printf(__VA_ARGS__); printf("\n"); } while(0)
#define LOGE(...) do { fprintf(stderr, "[ERROR] "); fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while(0)
#endif

#include <chrono>
#include <cstring>
#include <thread>
#include <memory>
#include <unordered_map>
#include <mutex>
#include <atomic>
#include <vector>
#include <algorithm>

// Check for official llama.cpp b3800 headers when source directory is present
#ifndef HAS_LLAMA_CPP
#if __has_include("llama.h")
#define HAS_LLAMA_CPP 1
#else
#define HAS_LLAMA_CPP 0
#endif
#endif

#if HAS_LLAMA_CPP
#include "llama.h"
#endif

// Global JavaVM reference cached on library load
static JavaVM* g_vm = nullptr;

// Thread-safe handle registry to prevent use-after-free across concurrent stopInference & freeModel calls
static std::mutex g_registry_mutex;
static std::unordered_map<jlong, std::shared_ptr<PocketAiModelContext>> g_context_registry;
static std::atomic<jlong> g_next_handle_id{1001L};

#ifdef AEGIS_DEBUG_BUILD
// Injectable CPU feature override for debug simulation tests (-1 = use real hardware getauxval)
static std::atomic<jint> g_simulated_cpu_features_mask{-1};
#endif

static jint detectCpuFeaturesBitmask() {
#ifdef AEGIS_DEBUG_BUILD
    jint override_mask = g_simulated_cpu_features_mask.load();
    if (override_mask >= 0) {
        return override_mask;
    }
#endif
    jint flags = 0;
#if defined(__ANDROID__) && defined(__aarch64__)
    unsigned long hwcap = getauxval(AT_HWCAP);
    unsigned long hwcap2 = getauxval(AT_HWCAP2);

    #ifndef HWCAP_ASIMD
    #define HWCAP_ASIMD (1UL << 1)
    #endif
    #ifndef HWCAP_FPHP
    #define HWCAP_FPHP (1UL << 9)
    #endif
    #ifndef HWCAP_ASIMDHP
    #define HWCAP_ASIMDHP (1UL << 10)
    #endif
    #ifndef HWCAP_ASIMDDP
    #define HWCAP_ASIMDDP (1UL << 20)
    #endif
    #ifndef HWCAP_SVE
    #define HWCAP_SVE (1UL << 22)
    #endif
    #ifndef HWCAP2_I8MM
    #define HWCAP2_I8MM (1UL << 13)
    #endif

    if (hwcap & HWCAP_ASIMD) flags |= (1 << 0);
    if ((hwcap & HWCAP_FPHP) && (hwcap & HWCAP_ASIMDHP)) flags |= (1 << 1);
    if (hwcap & HWCAP_ASIMDDP) flags |= (1 << 2);
    if (hwcap2 & HWCAP2_I8MM) flags |= (1 << 3);
    if (hwcap & HWCAP_SVE) flags |= (1 << 4);
#endif
    return flags;
}

static std::shared_ptr<PocketAiModelContext> getActiveContext(jlong handle) {
    if (handle == 0L) return nullptr;
    std::lock_guard<std::mutex> lock(g_registry_mutex);
    auto it = g_context_registry.find(handle);
    if (it != g_context_registry.end()) {
        return it->second;
    }
    return nullptr;
}

// RAII helper for JVM thread attachment and detachment
struct ScopedJniEnv {
    JNIEnv* env = nullptr;
    bool attached = false;

    ScopedJniEnv() {
        if (g_vm == nullptr) return;
        jint res = g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (res == JNI_EDETACHED) {
            if (g_vm->AttachCurrentThread(&env, nullptr) == JNI_OK) {
                attached = true;
            }
        }
    }

    ~ScopedJniEnv() {
        if (attached && g_vm != nullptr) {
            g_vm->DetachCurrentThread();
        }
    }

    bool isValid() const { return env != nullptr; }
};

// RAII helper for JNI Global References to prevent leaks on early exits or exceptions
class ScopedGlobalRef {
private:
    JNIEnv* env_;
    jobject global_ref_;

public:
    ScopedGlobalRef(JNIEnv* env, jobject local_ref) : env_(env), global_ref_(nullptr) {
        if (env_ != nullptr && local_ref != nullptr) {
            global_ref_ = env_->NewGlobalRef(local_ref);
        }
    }

    ~ScopedGlobalRef() {
        if (global_ref_ != nullptr && env_ != nullptr) {
            env_->DeleteGlobalRef(global_ref_);
            global_ref_ = nullptr;
        }
    }

    jobject get() const { return global_ref_; }
    bool isValid() const { return global_ref_ != nullptr; }

    ScopedGlobalRef(const ScopedGlobalRef&) = delete;
    ScopedGlobalRef& operator=(const ScopedGlobalRef&) = delete;
};

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {
    g_vm = vm;
    LOGI("JNI_OnLoad: JavaVM pointer cached successfully.");
    return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL JNI_OnUnload(JavaVM* vm, void* reserved) {
    std::lock_guard<std::mutex> lock(g_registry_mutex);
    g_context_registry.clear();
    g_vm = nullptr;
    LOGI("JNI_OnUnload: Context registry cleared.");
}

static jlong initModelInternal(
    JNIEnv* env,
    jstring model_path,
    jint n_ctx,
    jint n_threads,
    jint n_threads_batch,
    jint n_batch,
    jint n_ubatch,
    jboolean use_mmap,
    jboolean use_gpu
) {
    auto init_start = std::chrono::steady_clock::now();
    try {
        if (model_path == nullptr) {
            LOGE("nativeInitModel: model_path is null");
            return 0L;
        }

        const char* path_chars = env->GetStringUTFChars(model_path, nullptr);
        if (path_chars == nullptr) {
            LOGE("nativeInitModel: Failed to extract path string");
            return 0L;
        }

        auto context = std::make_shared<PocketAiModelContext>();
        context->model_path = std::string(path_chars);
        context->n_ctx = n_ctx > 0 ? n_ctx : 2048;
        context->n_threads = n_threads > 0 ? n_threads : 4;
        context->n_threads_batch = n_threads_batch > 0 ? n_threads_batch : context->n_threads;
        context->n_batch = n_batch > 0 ? n_batch : 256;
        context->n_ubatch = n_ubatch > 0 ? n_ubatch : context->n_batch;
        context->use_mmap = use_mmap;
        context->is_cancelled.store(false);
        context->is_freed.store(false);

        env->ReleaseStringUTFChars(model_path, path_chars);

#if HAS_LLAMA_CPP
        // Pre-load GGUF tensor-level ISA safety check (inspects every tensor, not just model metadata)
        jint pre_cpu_flags = detectCpuFeaturesBitmask();
        bool pre_has_dotprod = (pre_cpu_flags & (1 << 2)) != 0;
        bool pre_has_i8mm = (pre_cpu_flags & (1 << 3)) != 0;
        bool pre_has_sve = (pre_cpu_flags & (1 << 4)) != 0;

        struct gguf_init_params gparams = { /* .no_alloc = */ true, /* .ctx = */ nullptr };
        struct gguf_context* gctx = gguf_init_from_file(context->model_path.c_str(), gparams);
        if (gctx != nullptr) {
            int n_tensors = gguf_get_n_tensors(gctx);
            bool unsupported_tensor = false;
            for (int ti = 0; ti < n_tensors; ++ti) {
                enum ggml_type ttype = gguf_get_tensor_type(gctx, ti);
                if (ttype == GGML_TYPE_Q4_0_4_4 && !pre_has_dotprod) {
                    LOGE("nativeInitModel: Tensor %d uses Q4_0_4_4 (SDOT) but CPU lacks DOTPROD.", ti);
                    unsupported_tensor = true;
                    break;
                }
                if (ttype == GGML_TYPE_Q4_0_4_8 && (!pre_has_i8mm || !ggml_cpu_has_matmul_int8())) {
                    LOGE("nativeInitModel: Tensor %d uses Q4_0_4_8 (I8MM) but backend/CPU lacks I8MM.", ti);
                    unsupported_tensor = true;
                    break;
                }
                if (ttype == GGML_TYPE_Q4_0_8_8 && !pre_has_sve) {
                    LOGE("nativeInitModel: Tensor %d uses Q4_0_8_8 (SVE) but CPU lacks SVE.", ti);
                    unsupported_tensor = true;
                    break;
                }
            }
            gguf_free(gctx);
            if (unsupported_tensor) {
                return 0L;
            }
        }

        // Pinned release: llama.cpp b3800 backend initialization
        static std::once_flag backend_flag;
        std::call_once(backend_flag, []() {
            llama_backend_init();
            LOGI("llama_backend_init executed for b3800 runtime.");
        });

        // 1. Model params with kernel memory mapping (use_mmap)
        llama_model_params model_params = llama_model_default_params();
        model_params.use_mmap = context->use_mmap;
        model_params.use_mlock = false; // Never lock memory into RAM on mobile devices
        model_params.n_gpu_layers = use_gpu ? 32 : 0;

        llama_model* model = llama_load_model_from_file(context->model_path.c_str(), model_params);
        if (model == nullptr) {
            LOGE("nativeInitModel: Failed to load llama_model from '%s'", context->model_path.c_str());
            return 0L;
        }
        context->model_ptr = model;

        // Runtime ISA safety guard: prevent Q4_0_4_4 / Q4_0_4_8 / Q4_0_8_8 interleaved kernels
        // (which embed .inst sdot/i8mm/sve opcodes in ggml-aarch64.c) from running on CPUs lacking them.
        char model_desc[128] = {0};
        llama_model_desc(model, model_desc, sizeof(model_desc));
        jint cpu_flags = detectCpuFeaturesBitmask();
        bool has_dotprod = (cpu_flags & (1 << 2)) != 0;
        bool has_i8mm_or_sve = (cpu_flags & ((1 << 3) | (1 << 4))) != 0;
        if ((std::strstr(model_desc, "Q4_0_4") != nullptr || std::strstr(model_desc, "q4_0_4") != nullptr) && !has_dotprod) {
            LOGE("nativeInitModel: Refusing %s — CPU lacks ARMv8.2 DotProd required by Q4_0_4_x kernels.", model_desc);
            llama_free_model(model);
            context->model_ptr = nullptr;
            return 0L;
        }
        if ((std::strstr(model_desc, "Q4_0_8") != nullptr || std::strstr(model_desc, "q4_0_8") != nullptr) && !has_i8mm_or_sve) {
            LOGE("nativeInitModel: Refusing %s — CPU lacks I8MM/SVE required by Q4_0_8_8 kernels.", model_desc);
            llama_free_model(model);
            context->model_ptr = nullptr;
            return 0L;
        }

        // 2. Context params
        llama_context_params ctx_params = llama_context_default_params();
        ctx_params.n_ctx = context->n_ctx;
        ctx_params.n_threads = context->n_threads;
        ctx_params.n_threads_batch = context->n_threads_batch;
        ctx_params.n_batch = context->n_batch;
        ctx_params.n_ubatch = context->n_ubatch;

        llama_context* ctx = llama_new_context_with_model(model, ctx_params);
        if (ctx == nullptr) {
            LOGE("nativeInitModel: Failed to create llama_context");
            llama_free_model(model);
            context->model_ptr = nullptr;
            return 0L;
        }
        context->ctx_ptr = ctx;

        auto init_end = std::chrono::steady_clock::now();
        long init_ms = std::chrono::duration_cast<std::chrono::milliseconds>(init_end - init_start).count();
        LOGI("nativeInitModel: Successfully loaded b3800 model in %ld ms (ctx=%d, threads=%d, threads_batch=%d, batch=%d, ubatch=%d, mmap=%d)",
             init_ms, context->n_ctx, context->n_threads, context->n_threads_batch, context->n_batch, context->n_ubatch, context->use_mmap);

        jlong handle = g_next_handle_id.fetch_add(1);
        {
            std::lock_guard<std::mutex> lock(g_registry_mutex);
            g_context_registry[handle] = context;
        }

        return handle;
#else
        LOGE("nativeInitModel: llama.cpp source tree is not compiled into this binary.");
        return 0L;
#endif
    } catch (const std::exception& e) {
        LOGE("nativeInitModel: Standard exception caught: %s", e.what());
        return 0L;
    } catch (...) {
        LOGE("nativeInitModel: Unknown exception caught");
        return 0L;
    }
}

JNIEXPORT jlong JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeInitModel(
    JNIEnv* env,
    jclass clazz,
    jstring model_path,
    jint n_ctx,
    jint n_threads,
    jboolean use_mmap,
    jboolean use_gpu
) {
    return initModelInternal(env, model_path, n_ctx, n_threads, n_threads, 512, 512, use_mmap, use_gpu);
}

JNIEXPORT jlong JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeInitModelWithConfig(
    JNIEnv* env,
    jclass clazz,
    jstring model_path,
    jint n_ctx,
    jint n_threads,
    jint n_threads_batch,
    jint n_batch,
    jint n_ubatch,
    jboolean use_mmap,
    jboolean use_gpu
) {
    return initModelInternal(env, model_path, n_ctx, n_threads, n_threads_batch, n_batch, n_ubatch, use_mmap, use_gpu);
}

JNIEXPORT void JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeSetThreads(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jint n_threads,
    jint n_threads_batch
) {
    try {
        auto context = getActiveContext(handle);
        if (context == nullptr) return;
        std::lock_guard<std::recursive_mutex> lock(context->execution_mutex);
        if (context->is_freed.load() || context->ctx_ptr == nullptr) return;
        int32_t t = n_threads > 0 ? n_threads : 4;
        int32_t tb = n_threads_batch > 0 ? n_threads_batch : t;
        context->n_threads = t;
        context->n_threads_batch = tb;
#if HAS_LLAMA_CPP
        llama_set_n_threads(reinterpret_cast<llama_context*>(context->ctx_ptr), t, tb);
        LOGI("nativeSetThreads: Updated handle %ld -> n_threads=%d, n_threads_batch=%d", handle, t, tb);
#endif
    } catch (const std::exception& e) {
        LOGE("nativeSetThreads: Exception: %s", e.what());
    } catch (...) {
        LOGE("nativeSetThreads: Unknown exception");
    }
}

JNIEXPORT void JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeFreeModel(
    JNIEnv* env,
    jclass clazz,
    jlong handle
) {
    try {
        if (handle == 0L) return;

        std::shared_ptr<PocketAiModelContext> context;
        {
            // Atomically remove handle from registry so subsequent calls safely fail fast
            std::lock_guard<std::mutex> lock(g_registry_mutex);
            auto it = g_context_registry.find(handle);
            if (it != g_context_registry.end()) {
                context = it->second;
                g_context_registry.erase(it);
            }
        }

        if (context == nullptr) {
            return; // Already freed or invalid handle
        }

        // Deliver cancellation and freed flags immediately to stop active loops
        context->is_cancelled.store(true);
        context->is_freed.store(true);

        // Wait for active inference thread or any operation holding execution_mutex to finish
        std::lock_guard<std::recursive_mutex> lock(context->execution_mutex);

#if HAS_LLAMA_CPP
        // Strictly ordered destruction: sampler -> context -> model
        if (context->sampler_ptr != nullptr) {
            llama_sampler_free(reinterpret_cast<llama_sampler*>(context->sampler_ptr));
            context->sampler_ptr = nullptr;
        }
        if (context->ctx_ptr != nullptr) {
            llama_free(reinterpret_cast<llama_context*>(context->ctx_ptr));
            context->ctx_ptr = nullptr;
        }
        if (context->model_ptr != nullptr) {
            llama_free_model(reinterpret_cast<llama_model*>(context->model_ptr));
            context->model_ptr = nullptr;
        }
#endif

        LOGI("nativeFreeModel: Context handle %ld deallocated cleanly.", handle);
    } catch (const std::exception& e) {
        LOGE("nativeFreeModel: Standard exception caught: %s", e.what());
    } catch (...) {
        LOGE("nativeFreeModel: Unknown exception caught");
    }
}

JNIEXPORT jintArray JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeTokenize(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jstring text,
    jboolean add_bos
) {
    try {
        auto context = getActiveContext(handle);
        if (context == nullptr || text == nullptr) return nullptr;

        std::lock_guard<std::recursive_mutex> lock(context->execution_mutex);
        if (context->is_freed.load() || context->model_ptr == nullptr) {
            return nullptr;
        }

        const char* text_chars = env->GetStringUTFChars(text, nullptr);
        if (text_chars == nullptr) return nullptr;

        std::vector<int32_t> tokens;

#if HAS_LLAMA_CPP
        auto* model = reinterpret_cast<llama_model*>(context->model_ptr);
        int32_t text_len = static_cast<int32_t>(strlen(text_chars));
        int32_t max_tokens = text_len + 16;
        tokens.resize(max_tokens);

        int32_t n_tokens = llama_tokenize(
            model,
            text_chars,
            text_len,
            tokens.data(),
            max_tokens,
            add_bos,
            true
        );

        if (n_tokens < 0) {
            tokens.resize(-n_tokens);
            n_tokens = llama_tokenize(
                model,
                text_chars,
                text_len,
                tokens.data(),
                tokens.size(),
                add_bos,
                true
            );
        }

        env->ReleaseStringUTFChars(text, text_chars);

        if (n_tokens > 0) {
            tokens.resize(n_tokens);
            jintArray result = env->NewIntArray(tokens.size());
            if (result != nullptr) {
                env->SetIntArrayRegion(result, 0, tokens.size(), tokens.data());
            }
            return result;
        } else {
            return nullptr;
        }
#else
        env->ReleaseStringUTFChars(text, text_chars);
        LOGE("nativeTokenize: llama.cpp source is not compiled into this binary.");
        return nullptr;
#endif
    } catch (const std::exception& e) {
        LOGE("nativeTokenize: Standard exception caught: %s", e.what());
        return nullptr;
    } catch (...) {
        LOGE("nativeTokenize: Unknown exception caught");
        return nullptr;
    }
}

JNIEXPORT jstring JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeDetokenize(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jint token
) {
    try {
        auto context = getActiveContext(handle);
        if (context == nullptr) return env->NewStringUTF("");

        std::lock_guard<std::recursive_mutex> lock(context->execution_mutex);
        if (context->is_freed.load() || context->model_ptr == nullptr) {
            return env->NewStringUTF("");
        }

#if HAS_LLAMA_CPP
        auto* model = reinterpret_cast<llama_model*>(context->model_ptr);
        char piece_buf[128];
        int32_t n_chars = llama_token_to_piece(model, token, piece_buf, sizeof(piece_buf), 0, false);
        if (n_chars > 0) {
            piece_buf[n_chars] = '\0';
            return env->NewStringUTF(piece_buf);
        }
#endif

        return env->NewStringUTF("");
    } catch (const std::exception& e) {
        LOGE("nativeDetokenize: Standard exception caught: %s", e.what());
        return env->NewStringUTF("");
    } catch (...) {
        LOGE("nativeDetokenize: Unknown exception caught");
        return env->NewStringUTF("");
    }
}

JNIEXPORT void JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeStartInference(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jstring prompt,
    jfloat temperature,
    jfloat top_p,
    jint top_k,
    jfloat repeat_penalty,
    jint max_new_tokens,
    jobject callback
) {
    try {
        auto context = getActiveContext(handle);
        if (context == nullptr || callback == nullptr || prompt == nullptr) {
            LOGE("nativeStartInference: Invalid arguments (context, callback, or prompt is null)");
            return;
        }

        // RAII Global Reference guarantees deletion on all paths (normal exit or error)
        ScopedGlobalRef globalCallback(env, callback);
        if (!globalCallback.isValid()) {
            LOGE("nativeStartInference: Failed to create global ref for callback");
            return;
        }

        // Cache method IDs and immediately free local reference to class object
        jclass cbClass = env->GetObjectClass(globalCallback.get());
        if (cbClass == nullptr) {
            LOGE("nativeStartInference: Failed to get callback class");
            return;
        }
        jmethodID onTokenMethod = env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;I)Z");
        jmethodID onCompleteMethod = env->GetMethodID(cbClass, "onComplete", "(IIFJ)V");
        jmethodID onErrorMethod = env->GetMethodID(cbClass, "onError", "(Ljava/lang/String;)V");
        env->DeleteLocalRef(cbClass);

        if (onTokenMethod == nullptr || onCompleteMethod == nullptr || onErrorMethod == nullptr) {
            LOGE("nativeStartInference: Failed to resolve NativeInferenceCallback method IDs");
            return;
        }

        std::unique_lock<std::recursive_mutex> lock(context->execution_mutex);

        // Check if context was freed while waiting to acquire execution_mutex
        if (context->is_freed.load()) {
            LOGW("nativeStartInference: Model context was freed before inference began");
            jstring errMsg = env->NewStringUTF("Model context has been freed or is invalid.");
            env->CallVoidMethod(globalCallback.get(), onErrorMethod, errMsg);
            if (env->ExceptionCheck()) env->ExceptionClear();
            if (errMsg != nullptr) env->DeleteLocalRef(errMsg);
            return;
        }

#if HAS_LLAMA_CPP
        if (context->model_ptr == nullptr || context->ctx_ptr == nullptr) {
            jstring errMsg = env->NewStringUTF("Model or context pointer is null.");
            env->CallVoidMethod(globalCallback.get(), onErrorMethod, errMsg);
            if (env->ExceptionCheck()) env->ExceptionClear();
            if (errMsg != nullptr) env->DeleteLocalRef(errMsg);
            return;
        }

        context->is_cancelled.store(false);

        auto* model = reinterpret_cast<llama_model*>(context->model_ptr);
        auto* ctx = reinterpret_cast<llama_context*>(context->ctx_ptr);

        auto start_time = std::chrono::steady_clock::now();
        int32_t prompt_tokens_count = 0;
        int32_t completion_tokens_count = 0;

        // Tokenize prompt
        const char* prompt_chars = env->GetStringUTFChars(prompt, nullptr);
        if (prompt_chars == nullptr) {
            jstring errMsg = env->NewStringUTF("Failed to extract prompt string.");
            env->CallVoidMethod(globalCallback.get(), onErrorMethod, errMsg);
            if (env->ExceptionCheck()) env->ExceptionClear();
            if (errMsg != nullptr) env->DeleteLocalRef(errMsg);
            return;
        }

        int32_t prompt_len = static_cast<int32_t>(strlen(prompt_chars));
        int32_t max_p_tokens = prompt_len + 32;
        std::vector<llama_token> p_tokens(max_p_tokens);
        int32_t n_p_tokens = llama_tokenize(model, prompt_chars, prompt_len, p_tokens.data(), max_p_tokens, true, true);

        if (n_p_tokens < 0) {
            p_tokens.resize(-n_p_tokens);
            n_p_tokens = llama_tokenize(model, prompt_chars, prompt_len, p_tokens.data(), p_tokens.size(), true, true);
        }
        env->ReleaseStringUTFChars(prompt, prompt_chars);

        if (n_p_tokens > 0) {
            p_tokens.resize(n_p_tokens);
            prompt_tokens_count = n_p_tokens;
        } else {
            p_tokens.clear();
        }

        // Clear previous KV cache and decode prompt in chunks <= n_batch
        llama_kv_cache_clear(ctx);
        if (!p_tokens.empty()) {
            const size_t n_ctx_limit = static_cast<size_t>(llama_n_ctx(ctx));
            if (p_tokens.size() >= n_ctx_limit) {
                const size_t keep = n_ctx_limit > 128 ? (n_ctx_limit - 128) : (n_ctx_limit / 2);
                LOGW("nativeStartInference: Prompt tokens (%zu) >= n_ctx (%zu), keeping last %zu tokens.",
                     p_tokens.size(), n_ctx_limit, keep);
                p_tokens.erase(p_tokens.begin(), p_tokens.end() - keep);
                prompt_tokens_count = static_cast<int32_t>(p_tokens.size());
            }

            const size_t batch_cap = std::max<size_t>(1, static_cast<size_t>(llama_n_batch(ctx)));
            llama_batch p_batch = llama_batch_init(batch_cap, 0, 1);

            for (size_t offset = 0; offset < p_tokens.size(); offset += batch_cap) {
                if (context->is_cancelled.load() || context->is_freed.load()) {
                    llama_batch_free(p_batch);
                    LOGW("nativeStartInference: Cancelled during prompt evaluation.");
                    return;
                }
                const size_t chunk_size = std::min(batch_cap, p_tokens.size() - offset);
                p_batch.n_tokens = static_cast<int32_t>(chunk_size);
                for (size_t i = 0; i < chunk_size; ++i) {
                    const size_t tok_idx = offset + i;
                    p_batch.token[i] = p_tokens[tok_idx];
                    p_batch.pos[i] = static_cast<llama_pos>(tok_idx);
                    p_batch.n_seq_id[i] = 1;
                    p_batch.seq_id[i][0] = 0;
                    p_batch.logits[i] = (tok_idx == p_tokens.size() - 1);
                }

                int decode_res = llama_decode(ctx, p_batch);
                if (decode_res != 0) {
                    llama_batch_free(p_batch);
                    LOGE("nativeStartInference: Failed to decode prompt batch at offset %zu, ret = %d", offset, decode_res);
                    jstring errMsg = env->NewStringUTF("Failed to decode prompt batch.");
                    env->CallVoidMethod(globalCallback.get(), onErrorMethod, errMsg);
                    if (env->ExceptionCheck()) env->ExceptionClear();
                    if (errMsg != nullptr) env->DeleteLocalRef(errMsg);
                    return;
                }
            }
            llama_batch_free(p_batch);
            LOGI("nativeStartInference: Successfully decoded %zu prompt tokens.", p_tokens.size());
        }
        auto prompt_done_time = std::chrono::steady_clock::now();

        // Setup sampler chain
        llama_sampler* smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (repeat_penalty > 1.0f) {
            llama_sampler_chain_add(smpl, llama_sampler_init_penalties(
                llama_n_vocab(model),
                llama_token_eos(model),
                llama_token_nl(model),
                64,
                repeat_penalty,
                0.0f,
                0.0f,
                true,
                false
            ));
        }
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(top_k > 0 ? top_k : 40));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(top_p > 0.0f ? top_p : 0.9f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature > 0.0f ? temperature : 0.7f));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(42));
        context->sampler_ptr = smpl;

        // Pre-allocate single token batch for auto-regressive generation
        llama_batch token_batch = llama_batch_init(1, 0, 1);
        token_batch.n_tokens = 1;
        token_batch.n_seq_id[0] = 1;
        token_batch.seq_id[0][0] = 0;
        token_batch.logits[0] = 1;

        // Bounded generation loop
        int32_t max_tokens = max_new_tokens > 0 ? std::min(max_new_tokens, 2048) : 512;
        bool had_callback_exception = false;
        bool first_token_recorded = false;
        auto first_token_time = prompt_done_time;
        while (completion_tokens_count < max_tokens) {
            // Check cancellation signal before every token iteration
            if (context->is_cancelled.load() || context->is_freed.load()) {
                LOGI("nativeStartInference: Inference cancelled by signal.");
                break;
            }

            llama_token new_token_id = llama_sampler_sample(smpl, ctx, -1);

            char piece_buf[128];
            int32_t n_piece = llama_token_to_piece(model, new_token_id, piece_buf, sizeof(piece_buf), 0, false);
            if (n_piece > 0) {
                piece_buf[n_piece] = '\0';
            } else {
                piece_buf[0] = '\0';
            }

            if (llama_token_is_eog(model, new_token_id) || (n_piece > 0 && strstr(piece_buf, "<|im_end|>") != nullptr)) {
                LOGI("nativeStartInference: Reached end of generation (token %d).", new_token_id);
                break;
            }

            if (!first_token_recorded) {
                first_token_time = std::chrono::steady_clock::now();
                first_token_recorded = true;
            }

            LOGI("nativeStartInference: Token %d [%s]", new_token_id, piece_buf);

            jstring pieceStr = env->NewStringUTF(piece_buf);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                pieceStr = env->NewStringUTF("");
            }
            jboolean keep_going = env->CallBooleanMethod(globalCallback.get(), onTokenMethod, pieceStr, (jint)new_token_id);

            // Clean up JNI local reference to prevent local reference table overflow
            if (pieceStr != nullptr) {
                env->DeleteLocalRef(pieceStr);
            }

            // Check if Kotlin callback threw an exception (e.g. cancellation)
            if (env->ExceptionCheck()) {
                LOGW("nativeStartInference: Exception thrown by Kotlin onToken callback, aborting.");
                env->ExceptionClear();
                had_callback_exception = true;
                context->is_cancelled.store(true);
                break;
            }

            if (!keep_going) {
                context->is_cancelled.store(true);
                break;
            }

            // Decode generated token into KV cache
            llama_pos current_pos = prompt_tokens_count + completion_tokens_count;
            token_batch.token[0] = new_token_id;
            token_batch.pos[0] = current_pos;
            if (llama_decode(ctx, token_batch) != 0) {
                LOGW("nativeStartInference: llama_decode failed on token evaluation.");
                break;
            }

            completion_tokens_count++;
        }

        llama_batch_free(token_batch);
        llama_sampler_free(smpl);
        context->sampler_ptr = nullptr;
        lock.unlock();

        if (!had_callback_exception) {
            auto end_time = std::chrono::steady_clock::now();
            long total_ms = std::chrono::duration_cast<std::chrono::milliseconds>(end_time - start_time).count();
            long prompt_ms = std::chrono::duration_cast<std::chrono::milliseconds>(prompt_done_time - start_time).count();
            long pure_gen_ms = std::chrono::duration_cast<std::chrono::milliseconds>(end_time - prompt_done_time).count();
            long ttft_ms = first_token_recorded
                ? std::chrono::duration_cast<std::chrono::milliseconds>(first_token_time - start_time).count()
                : total_ms;
            float prompt_tps = prompt_ms > 0 ? (prompt_tokens_count * 1000.0f / prompt_ms) : 0.0f;
            float pure_gen_tps = pure_gen_ms > 0 ? (completion_tokens_count * 1000.0f / pure_gen_ms) : 0.0f;

            LOGI("nativeStartInference: Metrics | threads=%d threads_batch=%d batch=%d | prompt_tok=%d prompt_ms=%ld prompt_tps=%.2f | ttft_ms=%ld | gen_tok=%d pure_gen_ms=%ld pure_gen_tps=%.2f | total_ms=%ld",
                 context->n_threads, context->n_threads_batch, context->n_batch,
                 prompt_tokens_count, prompt_ms, prompt_tps, ttft_ms,
                 completion_tokens_count, pure_gen_ms, pure_gen_tps, total_ms);
            LOGI("nativeStartInference: Completed! Prompt tokens: %d, Completion tokens: %d, Elapsed: %ld ms, TPS: %.2f",
                 prompt_tokens_count, completion_tokens_count, total_ms, pure_gen_tps);

            env->CallVoidMethod(globalCallback.get(), onCompleteMethod, prompt_tokens_count, completion_tokens_count, pure_gen_tps, (jlong)total_ms);
            if (env->ExceptionCheck()) env->ExceptionClear();
        } else {
            LOGW("nativeStartInference: Suppressing onComplete because a callback exception occurred.");
            jstring errMsg = env->NewStringUTF("Inference cancelled due to callback exception.");
            env->CallVoidMethod(globalCallback.get(), onErrorMethod, errMsg);
            if (env->ExceptionCheck()) env->ExceptionClear();
            if (errMsg != nullptr) env->DeleteLocalRef(errMsg);
        }

#else
        jstring errMsg = env->NewStringUTF("llama.cpp native binary is awaiting NDK compilation.");
        env->CallVoidMethod(globalCallback.get(), onErrorMethod, errMsg);
        if (env->ExceptionCheck()) env->ExceptionClear();
        if (errMsg != nullptr) env->DeleteLocalRef(errMsg);
#endif

    } catch (const std::exception& e) {
        LOGE("nativeStartInference: Standard exception caught: %s", e.what());
    } catch (...) {
        LOGE("nativeStartInference: Unknown exception caught");
    }
}

JNIEXPORT void JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeStopInference(
    JNIEnv* env,
    jclass clazz,
    jlong handle
) {
    try {
        auto context = getActiveContext(handle);
        if (context == nullptr) {
            return; // Safely ignore already released or unknown handle
        }
        // Non-blocking: sets atomic cancellation flag without acquiring execution_mutex
        context->is_cancelled.store(true);
        LOGI("nativeStopInference: Cancellation signal delivered to handle %ld.", handle);
    } catch (const std::exception& e) {
        LOGE("nativeStopInference: Standard exception caught: %s", e.what());
    } catch (...) {
        LOGE("nativeStopInference: Unknown exception caught");
    }
}

JNIEXPORT jboolean JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeIsEos(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jint token
) {
    try {
        auto context = getActiveContext(handle);
        if (context == nullptr) return JNI_TRUE;

        std::lock_guard<std::recursive_mutex> lock(context->execution_mutex);
        if (context->is_freed.load() || context->model_ptr == nullptr) {
            return JNI_TRUE;
        }

#if HAS_LLAMA_CPP
        auto* model = reinterpret_cast<llama_model*>(context->model_ptr);
        return llama_token_is_eog(model, token) ? JNI_TRUE : JNI_FALSE;
#endif

        return JNI_FALSE;
    } catch (const std::exception& e) {
        LOGE("nativeIsEos: Standard exception caught: %s", e.what());
        return JNI_TRUE;
    } catch (...) {
        LOGE("nativeIsEos: Unknown exception caught");
        return JNI_TRUE;
    }
}

JNIEXPORT jlong JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeGetAllocatedBytes(
    JNIEnv* env,
    jclass clazz,
    jlong handle
) {
    try {
        auto context = getActiveContext(handle);
        if (context == nullptr) return 0L;

        std::lock_guard<std::recursive_mutex> lock(context->execution_mutex);
        if (context->is_freed.load() || context->ctx_ptr == nullptr) {
            return 0L;
        }

#if HAS_LLAMA_CPP
        return static_cast<jlong>(llama_state_get_size(reinterpret_cast<llama_context*>(context->ctx_ptr)));
#endif

        return 0L;
    } catch (const std::exception& e) {
        LOGE("nativeGetAllocatedBytes: Standard exception caught: %s", e.what());
        return 0L;
    } catch (...) {
        LOGE("nativeGetAllocatedBytes: Unknown exception caught");
        return 0L;
    }
}

JNIEXPORT jint JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeGetCpuFeatures(
    JNIEnv* env,
    jclass clazz
) {
    jint flags = detectCpuFeaturesBitmask();
#if defined(__ANDROID__) && defined(__aarch64__)
#ifdef AEGIS_DEBUG_BUILD
    LOGI("nativeGetCpuFeatures: simulated=%d hwcap=0x%lx hwcap2=0x%lx flags=0x%x",
         g_simulated_cpu_features_mask.load(), getauxval(AT_HWCAP), getauxval(AT_HWCAP2), flags);
#else
    LOGI("nativeGetCpuFeatures: hwcap=0x%lx hwcap2=0x%lx flags=0x%x",
         getauxval(AT_HWCAP), getauxval(AT_HWCAP2), flags);
#endif
#endif
    return flags;
}

JNIEXPORT void JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeSetSimulatedCpuFeatures(
    JNIEnv* env,
    jclass clazz,
    jint mask
) {
#ifdef AEGIS_DEBUG_BUILD
    g_simulated_cpu_features_mask.store(mask);
    LOGI("nativeSetSimulatedCpuFeatures: mask=%d", mask);
#else
    (void) mask;
    LOGW("nativeSetSimulatedCpuFeatures: ignored in release build.");
#endif
}

JNIEXPORT jboolean JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeCanExecuteKernelType(
    JNIEnv* env,
    jclass clazz,
    jstring kernel_type
) {
    if (kernel_type == nullptr) return JNI_FALSE;
    const char* kstr = env->GetStringUTFChars(kernel_type, nullptr);
    if (kstr == nullptr) return JNI_FALSE;

    jint cpu_flags = detectCpuFeaturesBitmask();
    bool has_neon = (cpu_flags & (1 << 0)) != 0;
    bool has_fp16 = (cpu_flags & (1 << 1)) != 0;
    bool has_dotprod = (cpu_flags & (1 << 2)) != 0;
    bool has_i8mm = (cpu_flags & (1 << 3)) != 0;
    bool has_sve = (cpu_flags & (1 << 4)) != 0;

    bool supported = false;
    if (std::strcmp(kstr, "Q4_0_4_4") == 0) {
        supported = has_neon && has_dotprod;
    } else if (std::strcmp(kstr, "Q4_0_4_8") == 0) {
#if HAS_LLAMA_CPP
        supported = has_neon && has_i8mm && (ggml_cpu_has_matmul_int8() != 0);
#else
        supported = has_neon && has_i8mm;
#endif
    } else if (std::strcmp(kstr, "Q4_0_8_8") == 0) {
        supported = has_sve;
    } else if (std::strcmp(kstr, "FP16_VA") == 0) {
#if HAS_LLAMA_CPP
        supported = has_fp16 && (ggml_cpu_has_fp16_va() != 0);
#else
        supported = false;
#endif
    } else if (std::strcmp(kstr, "Q4_K_M") == 0 || std::strcmp(kstr, "Q4_0") == 0) {
        supported = has_neon; // Portable ARMv8-A NEON fallback
    }

    env->ReleaseStringUTFChars(kernel_type, kstr);
    return supported ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
