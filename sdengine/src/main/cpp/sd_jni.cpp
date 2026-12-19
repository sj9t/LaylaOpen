#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

#include "logging.h"
#include "stable-diffusion.h"

namespace {

std::mutex g_mutex;
std::mutex g_cancel_mutex;
sd_ctx_t * g_ctx = nullptr;
std::atomic<int> g_progress{0};
std::atomic<bool> g_cancel_requested{false};
std::string g_last_error;

std::string jstring_to_utf8(JNIEnv * env, jstring jstr) {
    if (!jstr) return "";
    const jsize len = env->GetStringLength(jstr);
    const jchar * chars = env->GetStringChars(jstr, nullptr);
    if (!chars) return "";
    std::string out;
    out.reserve(static_cast<size_t>(len) * 2);
    for (jsize i = 0; i < len; ++i) {
        uint32_t cp = chars[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < len) {
            const uint32_t low = chars[i + 1];
            if (low >= 0xDC00 && low <= 0xDFFF) {
                cp = 0x10000 + ((cp - 0xD800) << 10) + (low - 0xDC00);
                ++i;
            }
        }
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
        } else if (cp < 0x800) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp < 0x10000) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    }
    env->ReleaseStringChars(jstr, chars);
    return out;
}

// NewStringUTF expects Modified UTF-8; convert standard UTF-8 (including surrogate pairs) safely.
jstring utf8_to_jstring(JNIEnv * env, const std::string & s) {
    std::vector<jchar> out;
    out.reserve(s.size());
    size_t i = 0;
    const size_t len = s.size();
    while (i < len) {
        const unsigned char c = static_cast<unsigned char>(s[i]);
        uint32_t cp = 0xFFFD;
        int extra = 0;
        if (c < 0x80) cp = c;
        else if ((c & 0xE0) == 0xC0) { cp = c & 0x1F; extra = 1; }
        else if ((c & 0xF0) == 0xE0) { cp = c & 0x0F; extra = 2; }
        else if ((c & 0xF8) == 0xF0) { cp = c & 0x07; extra = 3; }
        ++i;
        bool ok = true;
        for (int k = 0; k < extra; ++k) {
            if (i >= len || (static_cast<unsigned char>(s[i]) & 0xC0) != 0x80) { ok = false; break; }
            cp = (cp << 6) | (static_cast<unsigned char>(s[i]) & 0x3F);
            ++i;
        }
        if (!ok) cp = 0xFFFD;
        if (cp <= 0xFFFF) out.push_back(static_cast<jchar>(cp));
        else {
            cp -= 0x10000;
            out.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            out.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        }
    }
    return env->NewString(out.data(), static_cast<jsize>(out.size()));
}

void progress_callback(const sd_generation_progress_t * progress, void * /*data*/) {
    if (!progress) return;
    if (progress->total > 0) {
        int pct = static_cast<int>((progress->completed * 100) / progress->total);
        pct = std::max(0, std::min(100, pct));
        g_progress.store(pct);
    }
}

bool set_error_from_sdk(const char * context) {
    const char * err = sd_get_last_error();
    g_last_error = std::string(context ? context : "SD error");
    if (err && err[0] != '\0') {
        g_last_error += ": ";
        g_last_error += err;
    }
    LOGe("%s", g_last_error.c_str());
    return false;
}

void free_ctx() {
    // Serialise destruction against nativeCancel(), which may be called from the UI thread.
    std::lock_guard<std::mutex> cancel_lock(g_cancel_mutex);
    if (g_ctx) {
        sd_ctx_free(g_ctx);
        g_ctx = nullptr;
    }
}

} // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_laylaopen_sd_SdEngine_nativeLoadModel(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_model_path,
        jint n_threads
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    free_ctx();
    g_last_error.clear();

    const std::string model_path = jstring_to_utf8(env, j_model_path);
    if (model_path.empty()) {
        g_last_error = "Model path is empty";
        return 1;
    }

    sd_ctx_opt_t * opt = sd_ctx_opt_create();
    if (!opt) {
        g_last_error = "Failed to allocate context options";
        return 2;
    }

    bool ok = sd_opt_set_string(opt, "model_path", model_path.c_str()) == SD_STATUS_OK;
    if (ok && n_threads > 0) {
        ok = sd_opt_set_int(opt, "n_threads", static_cast<int64_t>(n_threads)) == SD_STATUS_OK;
    }
    if (!ok) {
        set_error_from_sdk("Invalid context option");
        sd_opt_free(opt);
        return 3;
    }

    sd_ctx_t * ctx = nullptr;
    const sd_status_t status = sd_ctx_create(opt, &ctx);
    sd_opt_free(opt);
    if (status != SD_STATUS_OK || !ctx) {
        set_error_from_sdk("Failed to create diffusion context");
        return 4;
    }

    sd_progress_options_t popt{};
    popt.console_progress = false;
    popt.preview.mode = "none";
    popt.preview.interval = 0;
    popt.preview.denoised = false;
    popt.preview.noisy = false;
    sd_ctx_set_progress_callback(ctx, progress_callback, nullptr, &popt);

    g_ctx = ctx;
    LOGi("stable-diffusion context created for %s", model_path.c_str());
    return 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_laylaopen_sd_SdEngine_nativeUnload(JNIEnv * /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    free_ctx();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_laylaopen_sd_SdEngine_nativeProgress(JNIEnv * /*env*/, jobject /*thiz*/) {
    return g_progress.load();
}

extern "C" JNIEXPORT void JNICALL
Java_com_laylaopen_sd_SdEngine_nativeCancel(JNIEnv * /*env*/, jobject /*thiz*/) {
    g_cancel_requested.store(true);
    // Never take g_mutex here: nativeGenerate holds it for the whole synchronous generation.
    std::lock_guard<std::mutex> lock(g_cancel_mutex);
    if (g_ctx) {
        sd_cancel_generation(g_ctx, SD_CANCEL_ALL);
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_laylaopen_sd_SdEngine_nativeLastError(JNIEnv * env, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    std::string out = g_last_error;
    return utf8_to_jstring(env, out);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_laylaopen_sd_SdEngine_nativeGenerate(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_prompt,
        jstring j_negative,
        jint width,
        jint height,
        jint steps,
        jfloat cfg,
        jint seed,
        jintArray j_out_size
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_progress.store(0);
    g_cancel_requested.store(false);

    if (!g_ctx) {
        g_last_error = "No diffusion model loaded";
        return nullptr;
    }
    if (!j_out_size || env->GetArrayLength(j_out_size) < 2) {
        g_last_error = "Output size array must hold at least 2 ints";
        return nullptr;
    }

    const std::string prompt = jstring_to_utf8(env, j_prompt);
    const std::string negative = jstring_to_utf8(env, j_negative);
    if (prompt.empty()) {
        g_last_error = "Prompt is empty";
        return nullptr;
    }

    sd_img_gen_opt_t * opt = sd_img_gen_opt_create();
    if (!opt) {
        g_last_error = "Failed to allocate image options";
        return nullptr;
    }

    bool ok = true;
    ok = ok && sd_opt_set_string(opt, "prompt", prompt.c_str()) == SD_STATUS_OK;
    if (!negative.empty()) {
        ok = ok && sd_opt_set_string(opt, "negative_prompt", negative.c_str()) == SD_STATUS_OK;
    }
    ok = ok && sd_opt_set_int(opt, "width", width) == SD_STATUS_OK;
    ok = ok && sd_opt_set_int(opt, "height", height) == SD_STATUS_OK;
    ok = ok && sd_opt_set_int(opt, "seed", seed) == SD_STATUS_OK;
    ok = ok && sd_opt_set_int(opt, "sample.steps", steps) == SD_STATUS_OK;
    ok = ok && sd_opt_set_float(opt, "sample.guidance.txt_cfg", static_cast<double>(cfg)) == SD_STATUS_OK;
    ok = ok && sd_opt_set_int(opt, "batch_count", 1) == SD_STATUS_OK;
    if (!ok) {
        set_error_from_sdk("Invalid image generation option");
        sd_opt_free(opt);
        return nullptr;
    }

    sd_result_t * result = nullptr;
    const sd_status_t status = sd_generate_image(g_ctx, opt, &result);
    sd_opt_free(opt);
    if (status != SD_STATUS_OK || !result) {
        g_progress.store(0);
        if (status == SD_STATUS_CANCELLED) {
            g_last_error = "Generation cancelled";
        } else {
            set_error_from_sdk("Image generation failed");
        }
        if (result) sd_result_free(result);
        return nullptr;
    }

    if (sd_result_get_image_count(result) < 1) {
        g_last_error = "Generation returned no images";
        sd_result_free(result);
        return nullptr;
    }

    const sd_tensor_t * image = sd_result_get_image(result, 0);
    if (!image || sd_tensor_type(image) != SD_TENSOR_U8 || sd_tensor_rank(image) != 3) {
        g_last_error = "Unexpected image tensor format";
        sd_result_free(result);
        return nullptr;
    }

    const int64_t channels = sd_tensor_dim(image, 0);
    const int64_t w = sd_tensor_dim(image, 1);
    const int64_t h = sd_tensor_dim(image, 2);
    if (channels < 3 || channels > 4 || w <= 0 || h <= 0 || w > 4096 || h > 4096) {
        g_last_error = "Unsupported image dimensions";
        sd_result_free(result);
        return nullptr;
    }

    const uint8_t * src = static_cast<const uint8_t *>(sd_tensor_data(image));
    if (!src) {
        g_last_error = "Image tensor had no data";
        sd_result_free(result);
        return nullptr;
    }

    const size_t pixel_count = static_cast<size_t>(w) * static_cast<size_t>(h);
    std::vector<uint8_t> rgba(pixel_count * 4);
    const size_t C = static_cast<size_t>(channels);
    const size_t W = static_cast<size_t>(w);
    for (size_t y = 0; y < static_cast<size_t>(h); ++y) {
        for (size_t x = 0; x < W; ++x) {
            const size_t src_base = C * (x + W * y);
            const size_t dst_base = (y * W + x) * 4;
            rgba[dst_base + 0] = src[src_base + 0];
            rgba[dst_base + 1] = src[src_base + 1];
            rgba[dst_base + 2] = src[src_base + 2];
            rgba[dst_base + 3] = channels == 4 ? src[src_base + 3] : 255;
        }
    }

    sd_result_free(result);

    jint dims[2] = {static_cast<jint>(w), static_cast<jint>(h)};
    env->SetIntArrayRegion(j_out_size, 0, 2, dims);

    jbyteArray out = env->NewByteArray(static_cast<jsize>(rgba.size()));
    if (!out) {
        g_last_error = "Out of memory allocating output image";
        return nullptr;
    }
    env->SetByteArrayRegion(out, 0, static_cast<jsize>(rgba.size()), reinterpret_cast<const jbyte *>(rgba.data()));
    g_progress.store(100);
    return out;
}
