#ifndef POCKETAI_LLAMA_H
#define POCKETAI_LLAMA_H

/**
 * PocketAI Native AI Engine Interface
 * Pinned llama.cpp Release: b3800
 */

#include <jni.h>
#include <string>
#include <atomic>
#include <mutex>
#include <vector>
#include <memory>
#include <unordered_map>

#ifdef __cplusplus
extern "C" {
#endif

// JNI initialization lifecycle hook
JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved);
JNIEXPORT void JNICALL JNI_OnUnload(JavaVM* vm, void* reserved);

/**
 * PocketAI native model runtime context.
 * Encapsulates model handles, context handles, samplers, and cancellation flags.
 */
struct PocketAiModelContext {
    void* model_ptr = nullptr;     // Pointer to llama_model
    void* ctx_ptr = nullptr;       // Pointer to llama_context
    void* sampler_ptr = nullptr;   // Pointer to llama_sampler
    std::atomic<bool> is_cancelled{false};
    std::atomic<bool> is_freed{false};
    std::recursive_mutex execution_mutex;
    std::string model_path;
    int32_t n_ctx = 2048;
    int32_t n_threads = 2;
    int32_t n_threads_batch = 4;
    int32_t n_batch = 512;
    int32_t n_ubatch = 512;
    bool use_mmap = true;
};

// JNI exports matching com.pocketai.app.inference.LlamaNativeBridge

JNIEXPORT jlong JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeInitModel(
    JNIEnv* env,
    jclass clazz,
    jstring model_path,
    jint n_ctx,
    jint n_threads,
    jboolean use_mmap,
    jboolean use_gpu
);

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
);

JNIEXPORT void JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeSetThreads(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jint n_threads,
    jint n_threads_batch
);

JNIEXPORT void JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeFreeModel(
    JNIEnv* env,
    jclass clazz,
    jlong handle
);

JNIEXPORT jintArray JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeTokenize(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jstring text,
    jboolean add_bos
);

JNIEXPORT jstring JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeDetokenize(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jint token
);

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
);

JNIEXPORT void JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeStopInference(
    JNIEnv* env,
    jclass clazz,
    jlong handle
);

JNIEXPORT jboolean JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeIsEos(
    JNIEnv* env,
    jclass clazz,
    jlong handle,
    jint token
);

JNIEXPORT jlong JNICALL
Java_com_pocketai_app_inference_LlamaNativeBridge_nativeGetAllocatedBytes(
    JNIEnv* env,
    jclass clazz,
    jlong handle
);

#ifdef __cplusplus
}
#endif

#endif // POCKETAI_LLAMA_H
