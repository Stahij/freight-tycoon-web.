#include <jni.h>
#include <llama.h>
#include <algorithm>
#include <mutex>
#include <string>
#include <vector>

namespace {
std::mutex g_mutex;
llama_model *g_model = nullptr;
llama_context *g_context = nullptr;
const llama_vocab *g_vocab = nullptr;
bool g_backend_initialized = false;

jstring javaString(JNIEnv *env, const std::string &value) {
    return env->NewStringUTF(value.c_str());
}
void unloadLocked() {
    if (g_context) { llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_vocab = nullptr;
}
std::string tokenPiece(llama_token token) {
    char buffer[512];
    int32_t n = llama_token_to_piece(g_vocab, token, buffer, sizeof(buffer), 0, true);
    if (n >= 0) return std::string(buffer, static_cast<size_t>(n));
    std::vector<char> larger(static_cast<size_t>(-n));
    n = llama_token_to_piece(g_vocab, token, larger.data(), static_cast<int32_t>(larger.size()), 0, true);
    return n > 0 ? std::string(larger.data(), static_cast<size_t>(n)) : std::string();
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_serverhost_ai_LocalLlmNative_nativeLoadModel(JNIEnv *env, jobject, jstring modelPath, jint requestedThreads) {
    std::lock_guard<std::mutex> guard(g_mutex);
    unloadLocked();
    const char *path = env->GetStringUTFChars(modelPath, nullptr);
    if (!path) return javaString(env, "Could not read model path.");
    if (!g_backend_initialized) { llama_backend_init(); g_backend_initialized = true; }

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.use_mmap = true;
    mp.use_mlock = false;
    g_model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(modelPath, path);
    if (!g_model) return javaString(env, "llama.cpp could not load the GGUF model.");

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 2048;
    cp.n_batch = 2048;
    cp.n_ubatch = 512;
    const int threads = std::max(2, std::min(4, static_cast<int>(requestedThreads)));
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.offload_kqv = false;
    g_context = llama_init_from_model(g_model, cp);
    if (!g_context) { unloadLocked(); return javaString(env, "Could not create llama.cpp context."); }
    g_vocab = llama_model_get_vocab(g_model);
    if (!g_vocab) { unloadLocked(); return javaString(env, "Model vocabulary is unavailable."); }
    return nullptr;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_serverhost_ai_LocalLlmNative_nativeGenerate(JNIEnv *env, jobject, jstring javaPrompt, jint requestedTokens) {
    std::lock_guard<std::mutex> guard(g_mutex);
    if (!g_model || !g_context || !g_vocab) return javaString(env, "Local model is not loaded.");
    const char *chars = env->GetStringUTFChars(javaPrompt, nullptr);
    if (!chars) return javaString(env, "Could not read prompt.");
    const std::string prompt(chars);
    env->ReleaseStringUTFChars(javaPrompt, chars);

    std::vector<llama_token> tokens(2048);
    const int32_t count = llama_tokenize(g_vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
        tokens.data(), static_cast<int32_t>(tokens.size()), true, true);
    if (count <= 0 || count >= static_cast<int32_t>(tokens.size()))
        return javaString(env, "Prompt is empty or exceeds the 2048-token context.");

    llama_batch batch = llama_batch_init(2048, 0, 1);
    if (!batch.token) return javaString(env, "Could not allocate inference batch.");
    batch.n_tokens = count;
    for (int32_t i = 0; i < count; ++i) {
        batch.token[i] = tokens[static_cast<size_t>(i)];
        batch.pos[i] = i;
        batch.n_seq_id[i] = 1;
        batch.seq_id[i][0] = 0;
        batch.logits[i] = (i == count - 1) ? 1 : 0;
    }
    if (llama_decode(g_context, batch) != 0) {
        llama_batch_free(batch);
        return javaString(env, "llama.cpp prompt evaluation failed.");
    }

    llama_sampler_chain_params sp = llama_sampler_chain_default_params();
    llama_sampler *sampler = llama_sampler_chain_init(sp);
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(30));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.90f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.20f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(42));

    const int limit = std::max(16, std::min(256, static_cast<int>(requestedTokens)));
    std::string output;
    output.reserve(2048);
    int32_t position = count;
    for (int i = 0; i < limit && position < 2048; ++i) {
        const llama_token token = llama_sampler_sample(sampler, g_context, -1);
        if (llama_vocab_is_eog(g_vocab, token)) break;
        llama_sampler_accept(sampler, token);
        output += tokenPiece(token);
        batch.n_tokens = 1;
        batch.token[0] = token;
        batch.pos[0] = position++;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;
        if (llama_decode(g_context, batch) != 0) {
            output += "\n[Generation stopped: decode error.]";
            break;
        }
    }
    llama_sampler_free(sampler);
    llama_batch_free(batch);
    return javaString(env, output);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_serverhost_ai_LocalLlmNative_nativeUnloadModel(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> guard(g_mutex);
    unloadLocked();
}
