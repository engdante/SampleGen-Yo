// JNI bridge between Kotlin and libsa3 (C ABI V1 of sa3.cpp).
#include <jni.h>
#include <android/log.h>
#include <cstring>
#include <string>
#include "libsa3_v1.h"

#define LOG_TAG "sa3jni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

static JavaVM* g_vm = nullptr;

static const sa3_api_v1* api() {
    static const sa3_api_v1* a = sa3_get_api(SA3_ABI_VERSION_1);
    return a;
}

static void throw_java(JNIEnv* env, const char* cls, const std::string& msg) {
    jclass c = env->FindClass(cls);
    if (!c) { env->ExceptionClear(); c = env->FindClass("java/lang/RuntimeException"); }
    env->ThrowNew(c, msg.c_str());
}

struct CallbackCtx {
    jobject listener;      // global reference
    jmethodID onProgress;  // (IIIF)V
    jmethodID isCancelled; // ()Z
};

// Callbacks may arrive on another thread - attach it to the JVM when needed.
struct EnvGuard {
    JNIEnv* env = nullptr;
    bool attached = false;
    EnvGuard() {
        if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_EDETACHED) {
            if (g_vm->AttachCurrentThread(&env, nullptr) == JNI_OK) attached = true; else env = nullptr;
        }
    }
    ~EnvGuard() { if (attached) g_vm->DetachCurrentThread(); }
};

static void SA3_CALL on_progress(void* user, const sa3_progress_v1* p) {
    auto* cb = static_cast<CallbackCtx*>(user);
    if (!cb || !p) return;
    EnvGuard g;
    if (!g.env) return;
    g.env->CallVoidMethod(cb->listener, cb->onProgress, (jint)p->stage, (jint)p->step, (jint)p->total,
                          (jfloat)p->fraction);
    if (g.env->ExceptionCheck()) g.env->ExceptionClear();
}

static int32_t SA3_CALL should_cancel(void* user) {
    auto* cb = static_cast<CallbackCtx*>(user);
    if (!cb) return 0;
    EnvGuard g;
    if (!g.env) return 0;
    jboolean r = g.env->CallBooleanMethod(cb->listener, cb->isCancelled);
    if (g.env->ExceptionCheck()) { g.env->ExceptionClear(); return 0; }
    return r ? 1 : 0;
}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_samplegen_yo_ml_Sa3Native_version(JNIEnv* env, jobject) {
    const sa3_api_v1* a = api();
    return env->NewStringUTF(a ? a->runtime_version() : "libsa3 unavailable");
}

static const char* opt(JNIEnv* env, jstring s) { return s ? env->GetStringUTFChars(s, nullptr) : nullptr; }
static void rel(JNIEnv* env, jstring s, const char* c) { if (s && c) env->ReleaseStringUTFChars(s, c); }

extern "C" JNIEXPORT jlong JNICALL
Java_com_samplegen_yo_ml_Sa3Native_create(JNIEnv* env, jobject, jstring jdir, jstring jvariant, jstring jdit,
                                          jstring jt5, jstring jae, jint threads) {
    const sa3_api_v1* a = api();
    if (!a) { throw_java(env, "java/lang/IllegalStateException", "libsa3 ABI v1 unavailable"); return 0; }

    sa3_error_v1 err; std::memset(&err, 0, sizeof err); err.size = sizeof err; a->error_init(&err);
    sa3_context_config_v1 cfg; std::memset(&cfg, 0, sizeof cfg); cfg.size = sizeof cfg; a->context_config_init(&cfg);

    const char* dir = opt(env, jdir); const char* variant = opt(env, jvariant); const char* dit = opt(env, jdit);
    const char* t5 = opt(env, jt5); const char* ae = opt(env, jae);
    cfg.models_dir = dir;
    cfg.variant = variant;
    cfg.dit_encoding = dit;
    cfg.text_encoder_encoding = t5;
    cfg.autoencoder_encoding = ae;
    cfg.device = "cpu";
    cfg.cpu_threads = threads;

    sa3_context* ctx = nullptr;
    sa3_status_v1 st = a->context_create(&cfg, &ctx, &err);
    rel(env, jdir, dir); rel(env, jvariant, variant); rel(env, jdit, dit); rel(env, jt5, t5); rel(env, jae, ae);
    if (st != SA3_STATUS_OK_V1) {
        throw_java(env, st == SA3_STATUS_OUT_OF_MEMORY_V1 ? "java/lang/OutOfMemoryError" : "java/lang/RuntimeException",
                   std::string("Failed to load the model: ") + err.message);
        return 0;
    }
    LOGI("context created (%s)", a->runtime_version());
    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT jobject JNICALL
Java_com_samplegen_yo_ml_Sa3Native_generate(JNIEnv* env, jobject, jlong handle, jstring jprompt, jdouble seconds,
                                            jlong seed, jint steps, jobject listener) {
    const sa3_api_v1* a = api();
    auto* ctx = reinterpret_cast<sa3_context*>(handle);
    if (!a || !ctx) { throw_java(env, "java/lang/IllegalStateException", "Model is not loaded"); return nullptr; }

    jclass lcls = env->GetObjectClass(listener);
    CallbackCtx cb{};
    cb.listener = env->NewGlobalRef(listener);
    cb.onProgress = env->GetMethodID(lcls, "onProgress", "(IIIF)V");
    cb.isCancelled = env->GetMethodID(lcls, "isCancelled", "()Z");

    sa3_error_v1 err; std::memset(&err, 0, sizeof err); err.size = sizeof err; a->error_init(&err);
    sa3_request_v1 req; std::memset(&req, 0, sizeof req); req.size = sizeof req; a->request_init(&req);
    const char* prompt = env->GetStringUTFChars(jprompt, nullptr);
    req.operation = SA3_OPERATION_GENERATE_V1;
    req.prompt = prompt;
    req.duration_seconds = seconds;
    req.seed = seed;
    if (steps > 0) req.steps = steps;
    req.on_progress = on_progress;
    req.should_cancel = should_cancel;
    req.callback_user = &cb;

    sa3_result_v1 res; std::memset(&res, 0, sizeof res); res.size = sizeof res; a->result_init(&res);
    sa3_status_v1 st = a->generate(ctx, &req, &res, &err);
    env->ReleaseStringUTFChars(jprompt, prompt);
    env->DeleteGlobalRef(cb.listener);

    if (st == SA3_STATUS_CANCELLED_V1) {
        a->result_free(&res);
        throw_java(env, "com/samplegen/yo/ml/GenerationCancelled", "Cancelled");
        return nullptr;
    }
    if (st != SA3_STATUS_OK_V1) {
        a->result_free(&res);
        throw_java(env, st == SA3_STATUS_OUT_OF_MEMORY_V1 ? "java/lang/OutOfMemoryError" : "java/lang/RuntimeException",
                   std::string(err.message[0] ? err.message : "generation failed"));
        return nullptr;
    }

    // The result is planar or interleaved - always return planar [ch][n].
    const jsize n = (jsize)res.n_samples;
    const int ch = (int)res.n_channels;
    jfloatArray arr = env->NewFloatArray(n * ch);
    if (arr) {
        if (res.layout == SA3_AUDIO_PLANAR_V1) {
            env->SetFloatArrayRegion(arr, 0, n * ch, res.samples);
        } else {
            jfloat* dst = env->GetFloatArrayElements(arr, nullptr);
            for (jsize s = 0; s < n; ++s)
                for (int c = 0; c < ch; ++c) dst[(size_t)c * n + s] = res.samples[(size_t)s * ch + c];
            env->ReleaseFloatArrayElements(arr, dst, 0);
        }
    }
    const jint sr = (jint)res.sample_rate;
    const jlong usedSeed = (jlong)res.seed;
    a->result_free(&res);
    if (!arr) return nullptr; // OutOfMemoryError already thrown

    jclass rcls = env->FindClass("com/samplegen/yo/ml/Sa3Result");
    jmethodID ctor = env->GetMethodID(rcls, "<init>", "([FIIJ)V");
    return env->NewObject(rcls, ctor, arr, (jint)ch, sr, usedSeed);
}

extern "C" JNIEXPORT void JNICALL
Java_com_samplegen_yo_ml_Sa3Native_destroy(JNIEnv*, jobject, jlong handle) {
    const sa3_api_v1* a = api();
    if (a && handle) a->context_destroy(reinterpret_cast<sa3_context*>(handle));
}
