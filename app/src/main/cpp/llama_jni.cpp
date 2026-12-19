#include <jni.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "chat.h"
#include "common.h"
#include "ggml-backend.h"
#include "llama.h"
#include "logging.h"
#include "sampling.h"

namespace {

constexpr int kBatchSize = 256;

std::mutex g_mutex;
std::atomic<bool> g_cancel{false};

bool g_backend_initialized = false;
llama_model * g_model = nullptr;
llama_context * g_ctx = nullptr;
const llama_vocab * g_vocab = nullptr;
common_sampler * g_sampler = nullptr;
std::unique_ptr<common_batch> g_batch;
common_chat_templates_ptr g_templates;
int g_n_ctx = 0;
int g_n_threads = 4;
int g_generated = 0;
int g_max_tokens = 0;
llama_pos g_pos = 0;
std::string g_pending_utf8;
std::string g_last_error;

void layla_log_callback(enum ggml_log_level level, const char * text, void * /*user_data*/) {
    if (!text) return;
    if (level == GGML_LOG_LEVEL_ERROR) {
        LOGe("%s", text);
    } else if (level == GGML_LOG_LEVEL_WARN) {
        LOGw("%s", text);
    } else {
        LOGi("%s", text);
    }
}

void free_session_resources() {
    if (g_sampler) {
        common_sampler_free(g_sampler);
        g_sampler = nullptr;
    }
    g_batch.reset();
    g_pending_utf8.clear();
}

void free_all_resources() {
    free_session_resources();
    g_templates.reset();
    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_vocab = nullptr;
    g_n_ctx = 0;
    g_generated = 0;
    g_pos = 0;
}

bool is_valid_utf8(const std::string & s) {
    const auto * bytes = reinterpret_cast<const unsigned char *>(s.data());
    const size_t len = s.size();
    size_t i = 0;
    while (i < len) {
        const unsigned char c = bytes[i];
        int num;
        if ((c & 0x80) == 0x00) num = 1;
        else if ((c & 0xE0) == 0xC0) num = 2;
        else if ((c & 0xF0) == 0xE0) num = 3;
        else if ((c & 0xF8) == 0xF0) num = 4;
        else return false;
        if (i + num > len) return false;
        for (int k = 1; k < num; ++k) {
            if ((bytes[i + k] & 0xC0) != 0x80) return false;
        }
        i += num;
    }
    return true;
}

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

jstring utf8_to_jstring(JNIEnv * env, const std::string & s) {
    std::vector<jchar> out;
    out.reserve(s.size());
    size_t i = 0;
    const size_t len = s.size();
    while (i < len) {
        const unsigned char c = static_cast<unsigned char>(s[i]);
        uint32_t cp = 0xFFFD;
        int extra = 0;
        if (c < 0x80) {
            cp = c;
        } else if ((c & 0xE0) == 0xC0) {
            cp = c & 0x1F;
            extra = 1;
        } else if ((c & 0xF0) == 0xE0) {
            cp = c & 0x0F;
            extra = 2;
        } else if ((c & 0xF8) == 0xF0) {
            cp = c & 0x07;
            extra = 3;
        }
        ++i;
        bool ok = true;
        for (int k = 0; k < extra; ++k) {
            if (i >= len || (static_cast<unsigned char>(s[i]) & 0xC0) != 0x80) {
                ok = false;
                break;
            }
            cp = (cp << 6) | (static_cast<unsigned char>(s[i]) & 0x3F);
            ++i;
        }
        if (!ok) cp = 0xFFFD;
        if (cp <= 0xFFFF) {
            out.push_back(static_cast<jchar>(cp));
        } else {
            cp -= 0x10000;
            out.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            out.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        }
    }
    return env->NewString(out.data(), static_cast<jsize>(out.size()));
}

std::vector<common_chat_msg> read_messages(JNIEnv * env, jobjectArray roles, jobjectArray contents) {
    std::vector<common_chat_msg> messages;
    if (!roles || !contents) return messages;
    const jsize n = std::min(env->GetArrayLength(roles), env->GetArrayLength(contents));
    messages.reserve(static_cast<size_t>(n));
    for (jsize i = 0; i < n; ++i) {
        auto role = static_cast<jstring>(env->GetObjectArrayElement(roles, i));
        auto content = static_cast<jstring>(env->GetObjectArrayElement(contents, i));
        common_chat_msg msg;
        msg.role = jstring_to_utf8(env, role);
        msg.content = jstring_to_utf8(env, content);
        messages.push_back(std::move(msg));
        if (role) env->DeleteLocalRef(role);
        if (content) env->DeleteLocalRef(content);
    }
    return messages;
}

std::string format_messages(const std::vector<common_chat_msg> & messages) {
    if (g_templates) {
        common_chat_templates_inputs inputs;
        inputs.messages = messages;
        inputs.add_generation_prompt = true;
        inputs.use_jinja = true;
        inputs.enable_thinking = false;
        try {
            common_chat_params params = common_chat_templates_apply(g_templates.get(), inputs);
            const std::string prompt = params.prompt.str();
            if (!prompt.empty()) return prompt;
        } catch (const std::exception & e) {
            LOGw("Chat template apply failed: %s", e.what());
        } catch (...) {
            LOGw("Chat template apply failed with unknown error");
        }
    }
    // Fallback: plain ChatML assembly.
    std::string out;
    for (const auto & m : messages) {
        out += "<|im_start|>" + m.role + "\n" + m.content + "<|im_end|>\n";
    }
    out += "<|im_start|>assistant\n";
    return out;
}

std::string build_prompt_from_arrays(JNIEnv * env, jobjectArray roles, jobjectArray contents) {
    return format_messages(read_messages(env, roles, contents));
}

int count_prompt_tokens(const std::string & prompt) {
    if (!g_ctx) return prompt.size() / 4 + 1;
    const std::vector<llama_token> tokens = common_tokenize(g_ctx, prompt, false, true);
    return static_cast<int>(tokens.size());
}

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeInit(JNIEnv * env, jobject /*thiz*/, jstring j_lib_dir) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_backend_initialized) return;
    llama_log_set(layla_log_callback, nullptr);
    if (j_lib_dir) {
        const std::string dir = jstring_to_utf8(env, j_lib_dir);
        if (!dir.empty()) {
            ggml_backend_load_all_from_path(dir.c_str());
        }
    }
    llama_backend_init();
    g_backend_initialized = true;
    LOGi("llama backend initialized");
}

extern "C" JNIEXPORT jint JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeLoadModel(
        JNIEnv * env,
        jobject /*thiz*/,
        jstring j_model_path,
        jint n_ctx,
        jint n_threads
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    free_all_resources();
    g_last_error.clear();

    const std::string model_path = jstring_to_utf8(env, j_model_path);
    if (model_path.empty()) {
        g_last_error = "Model path is empty";
        return 1;
    }

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;
    llama_model * model = llama_model_load_from_file(model_path.c_str(), mparams);
    if (!model) {
        g_last_error = "Failed to load GGUF model: " + model_path;
        LOGe("%s", g_last_error.c_str());
        return 1;
    }

    const int online_cpus = static_cast<int>(sysconf(_SC_NPROCESSORS_ONLN));
    const int auto_threads = std::max(2, std::min(6, online_cpus - 2));
    g_n_threads = n_threads > 0 ? n_threads : auto_threads;

    const int trained_ctx = llama_model_n_ctx_train(model);
    int requested_ctx = n_ctx > 0 ? static_cast<int>(n_ctx) : 4096;
    if (trained_ctx > 0) {
        requested_ctx = std::min(requested_ctx, trained_ctx);
    }
    g_n_ctx = std::max(512, requested_ctx);

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(g_n_ctx);
    cparams.n_batch = kBatchSize;
    cparams.n_ubatch = kBatchSize;
    cparams.n_threads = g_n_threads;
    cparams.n_threads_batch = g_n_threads;

    llama_context * ctx = llama_init_from_model(model, cparams);
    if (!ctx) {
        llama_model_free(model);
        g_last_error = "Failed to create llama context";
        return 2;
    }

    g_model = model;
    g_ctx = ctx;
    g_vocab = llama_model_get_vocab(model);
    g_templates = common_chat_templates_init(model, "");
    g_pos = 0;
    g_generated = 0;
    g_n_ctx = static_cast<int>(llama_n_ctx(ctx));
    LOGi("Loaded model: %s (n_ctx=%d, threads=%d)", model_path.c_str(), g_n_ctx, g_n_threads);
    return 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeUnload(JNIEnv * /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    free_all_resources();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeContextSize(JNIEnv * /*env*/, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return g_n_ctx;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeLastError(JNIEnv * env, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return utf8_to_jstring(env, g_last_error);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeFormatPrompt(
        JNIEnv * env,
        jobject /*thiz*/,
        jobjectArray roles,
        jobjectArray contents
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return utf8_to_jstring(env, build_prompt_from_arrays(env, roles, contents));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeCountTokens(
        JNIEnv * env,
        jobject /*thiz*/,
        jobjectArray roles,
        jobjectArray contents
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    const std::string prompt = build_prompt_from_arrays(env, roles, contents);
    if (!g_model || !g_ctx) {
        return static_cast<jint>(prompt.size() / 4 + 1);
    }
    return static_cast<jint>(count_prompt_tokens(prompt));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeStart(
        JNIEnv * env,
        jobject /*thiz*/,
        jobjectArray roles,
        jobjectArray contents,
        jint max_tokens,
        jfloat temperature,
        jfloat top_p,
        jint top_k,
        jfloat min_p,
        jfloat repeat_penalty,
        jint seed
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    free_session_resources();
    g_cancel.store(false);
    g_last_error.clear();

    if (!g_model || !g_ctx || !g_vocab) {
        g_last_error = "No model loaded";
        return 1;
    }

    const std::string prompt = build_prompt_from_arrays(env, roles, contents);
    std::vector<llama_token> tokens = common_tokenize(g_ctx, prompt, false, true);
    if (tokens.empty()) {
        g_last_error = "Failed to tokenize prompt";
        return 2;
    }

    int limit = max_tokens > 0 ? static_cast<int>(max_tokens) : 256;
    // Leave room for the prompt plus generation inside the KV cache. Without this clamp a
    // large max_tokens setting can push decoding past n_ctx and abort inside llama.cpp.
    int max_prompt_tokens = g_n_ctx - limit - 8;
    if (max_prompt_tokens < 32) max_prompt_tokens = std::max(16, g_n_ctx - 16);
    if (static_cast<int>(tokens.size()) > max_prompt_tokens) {
        // Safety truncation from the left, keeping the newest tokens.
        tokens.erase(tokens.begin(), tokens.begin() + (static_cast<int>(tokens.size()) - max_prompt_tokens));
    }
    const int available = g_n_ctx - static_cast<int>(tokens.size()) - 1;
    limit = std::min(limit, std::max(1, available));

    llama_memory_clear(llama_get_memory(g_ctx), true);

    const llama_pos n_prompt = static_cast<llama_pos>(tokens.size());
    g_batch = std::make_unique<common_batch>(g_ctx);
    for (size_t i = 0; i < tokens.size(); i += kBatchSize) {
        if (g_cancel.load()) {
            g_last_error = "Cancelled";
            return 3;
        }
        const size_t chunk = std::min(static_cast<size_t>(kBatchSize), tokens.size() - i);
        g_batch->clear();
        for (size_t j = 0; j < chunk; ++j) {
            const bool want_logits = (i + j == tokens.size() - 1);
            g_batch->add(tokens[i + j], static_cast<llama_pos>(i + j), 0, want_logits);
        }
        if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, g_batch->get()) != 0) {
            g_last_error = "Prompt evaluation failed (out of memory?)";
            return 4;
        }
    }

    common_params_sampling sparams;
    sparams.seed = seed >= 0 ? static_cast<uint32_t>(seed) : static_cast<uint32_t>(LLAMA_DEFAULT_SEED);
    sparams.temp = temperature;
    sparams.top_p = top_p;
    sparams.top_k = top_k;
    sparams.min_p = min_p;
    sparams.penalty_repeat = repeat_penalty;
    sparams.penalty_last_n = 64;
    sparams.n_prev = 64;
    sparams.ignore_eos = false;

    common_sampler * sampler = common_sampler_init(g_model, sparams);
    if (!sampler) {
        g_last_error = "Failed to init sampler";
        return 5;
    }

    g_sampler = sampler;
    g_pos = n_prompt;
    g_generated = 0;
    g_max_tokens = limit;
    g_pending_utf8.clear();
    return 0;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeNext(JNIEnv * env, jobject /*thiz*/) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_ctx || !g_vocab || !g_sampler) return nullptr;

    while (true) {
        if (g_cancel.load() || g_generated >= g_max_tokens) {
            free_session_resources();
            return nullptr;
        }

        const llama_token id = common_sampler_sample(g_sampler, g_ctx, -1);
        if (id < 0 || llama_vocab_is_eog(g_vocab, id)) {
            free_session_resources();
            return nullptr;
        }
        common_sampler_accept(g_sampler, id, true);

        g_pending_utf8 += common_token_to_piece(g_ctx, id, false);

        if (!g_batch) {
            g_batch = std::make_unique<common_batch>(g_ctx);
        }
        g_batch->clear();
        g_batch->add(id, g_pos, 0, true);
        if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, g_batch->get()) != 0) {
            LOGe("llama_process failed during decode");
            free_session_resources();
            return nullptr;
        }
        g_pos += 1;
        g_generated += 1;

        // Emit once the buffered bytes form complete UTF-8 (an unfinished multi-byte
        // sequence stays buffered until the next token supplies the remaining bytes).
        if (!g_pending_utf8.empty() && is_valid_utf8(g_pending_utf8)) {
            const std::string out = g_pending_utf8;
            g_pending_utf8.clear();
            return utf8_to_jstring(env, out);
        }
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_laylaopen_data_ai_LlamaBridge_nativeStop(JNIEnv * /*env*/, jobject /*thiz*/) {
    g_cancel.store(true);
}
