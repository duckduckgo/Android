/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include <android/log.h>
#include <jni.h>
#include <sched.h>
#include <unistd.h>
#include <algorithm>
#include <fstream>
#include <string>
#include <vector>

#include "chat.h"
#include "common.h"
#include "ggml-cpu.h"
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"
#include "sampling.h"

#define TAG "LocalLlm"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

constexpr int BATCH_SIZE = 512;
constexpr int PROMPT_OVERHEAD_TOKENS = 64;
constexpr float SAMPLER_TEMP = 0.3f;
constexpr int MAX_LABEL_TOKENS = 16;

struct LocalLlm {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    ggml_threadpool *threadpool = nullptr;
    mtmd_context *vision = nullptr;
    std::string vision_path;
    int n_threads = 0;
    common_chat_templates_ptr templates;
    int n_ctx = 0;
    // Tokens currently held in the KV cache for sequence 0, so the next chat turn can skip a shared prefix.
    llama_tokens cached;
};

static void log_callback(ggml_log_level level, const char *text, void *) {
    __android_log_print(level == GGML_LOG_LEVEL_ERROR ? ANDROID_LOG_ERROR : ANDROID_LOG_DEBUG, TAG, "%s", text);
}

static bool is_valid_utf8(const std::string &s) {
    const auto *bytes = (const unsigned char *) s.c_str();
    while (*bytes) {
        int num;
        if ((*bytes & 0x80) == 0x00) num = 1;
        else if ((*bytes & 0xE0) == 0xC0) num = 2;
        else if ((*bytes & 0xF0) == 0xE0) num = 3;
        else if ((*bytes & 0xF8) == 0xF0) num = 4;
        else return false;
        bytes++;
        for (int i = 1; i < num; ++i) {
            if ((*bytes & 0xC0) != 0x80) return false;
            bytes++;
        }
    }
    return true;
}

// NewStringUTF expects modified UTF-8 and rejects 4-byte sequences (emoji), so decode real UTF-8 in Java.
static jstring to_jstring(JNIEnv *env, const std::string &s) {
    jbyteArray bytes = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(bytes, 0, (jsize) s.size(), (const jbyte *) s.data());
    jclass string_class = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(string_class, "<init>", "([BLjava/lang/String;)V");
    jstring charset = env->NewStringUTF("UTF-8");
    auto result = (jstring) env->NewObject(string_class, ctor, bytes, charset);
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(charset);
    env->DeleteLocalRef(string_class);
    return result;
}

static std::string to_string(JNIEnv *env, jstring s) {
    const char *chars = env->GetStringUTFChars(s, nullptr);
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

static long max_freq_khz(int cpu) {
    std::ifstream in("/sys/devices/system/cpu/cpu" + std::to_string(cpu) + "/cpufreq/cpuinfo_max_freq");
    long khz = 0;
    in >> khz;
    return khz;
}

/**
 * ggml waits for its slowest thread on every op, so one thread scheduled on an efficiency core
 * throttles the whole run. Pin to every core faster than the slowest cluster instead.
 */
static ggml_threadpool_params big_core_threadpool_params() {
    const int n_cpus = (int) sysconf(_SC_NPROCESSORS_CONF);
    std::vector<long> freqs(n_cpus);
    for (int i = 0; i < n_cpus; i++) freqs[i] = max_freq_khz(i);
    const long slowest = *std::min_element(freqs.begin(), freqs.end());

    ggml_threadpool_params tp_params = ggml_threadpool_params_default(0);
    std::string cores;
    for (int i = 0; i < n_cpus && i < GGML_MAX_N_THREADS; i++) {
        // Single-cluster devices have nothing slower to avoid, so they use every core.
        if (freqs[i] > slowest || freqs.front() == freqs.back()) {
            tp_params.cpumask[i] = true;
            tp_params.n_threads++;
            cores += std::to_string(i) + " ";
        }
    }
    tp_params.strict_cpu = true;
    LOGI("threadpool: %d threads pinned to cores %s", tp_params.n_threads, cores.c_str());
    return tp_params;
}

/**
 * The vision encoder spawns its own worker threads with no affinity control. Threads inherit the creator's
 * affinity, so restricting the calling thread to the same cores as the threadpool keeps them off the slow cores.
 */
static void pin_current_thread(const ggml_threadpool_params &tp_params) {
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < GGML_MAX_N_THREADS && i < CPU_SETSIZE; i++) {
        if (tp_params.cpumask[i]) CPU_SET(i, &set);
    }
    if (sched_setaffinity(0, sizeof(set), &set) != 0) LOGE("failed to pin the calling thread");
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_duckduckgo_duckchat_internal_locallm_LlamaBridge_nativeLoad(
        JNIEnv *env, jobject, jstring jpath, jint n_ctx) {
    llama_log_set(log_callback, nullptr);
    llama_backend_init();

    const std::string path = to_string(env, jpath);
    llama_model *model = llama_model_load_from_file(path.c_str(), llama_model_default_params());
    if (!model) {
        LOGE("failed to load model %s", path.c_str());
        return 0;
    }

    llama_context_params params = llama_context_default_params();
    params.n_ctx = n_ctx;
    params.n_batch = BATCH_SIZE;
    params.n_ubatch = BATCH_SIZE;
    ggml_threadpool_params tp_params = big_core_threadpool_params();
    pin_current_thread(tp_params);
    params.n_threads = tp_params.n_threads;
    params.n_threads_batch = tp_params.n_threads;
    llama_context *ctx = llama_init_from_model(model, params);
    if (!ctx) {
        LOGE("failed to create context");
        llama_model_free(model);
        return 0;
    }

    auto *llm = new LocalLlm();
    llm->model = model;
    llm->ctx = ctx;
    llm->n_threads = tp_params.n_threads;
    llm->threadpool = ggml_threadpool_new(&tp_params);
    llama_attach_threadpool(ctx, llm->threadpool, llm->threadpool);
    llm->templates = common_chat_templates_init(model, "");
    llm->n_ctx = n_ctx;
    LOGI("loaded %s, %s", path.c_str(), llama_print_system_info());
    return reinterpret_cast<jlong>(llm);
}

static bool decode_from(LocalLlm *llm, common_batch &batch, const llama_tokens &tokens, llama_pos start) {
    for (int i = 0; i < (int) tokens.size(); i += BATCH_SIZE) {
        const int n = std::min((int) tokens.size() - i, BATCH_SIZE);
        batch.clear();
        for (int j = 0; j < n; j++) {
            batch.add(tokens[i + j], start + i + j, 0, i + j == (int) tokens.size() - 1);
        }
        if (llama_process(llm->ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) return false;
    }
    return true;
}

/** Samples the reply after a decoded prompt, streaming valid UTF-8 pieces to onToken and appending to [llm->cached]. */
static std::string generate_reply(JNIEnv *env, LocalLlm *llm, common_batch &batch, llama_pos pos, int max_new_tokens,
                                  jobject callback, jmethodID on_token) {
    const llama_vocab *vocab = llama_model_get_vocab(llm->model);
    common_params_sampling sparams;
    sparams.temp = SAMPLER_TEMP;
    common_sampler *sampler = common_sampler_init(llm->model, sparams);

    std::string output;
    std::string pending_piece;
    for (int i = 0; i < max_new_tokens; i++) {
        const llama_token token = common_sampler_sample(sampler, llm->ctx, -1);
        common_sampler_accept(sampler, token, true);
        if (llama_vocab_is_eog(vocab, token)) break;

        pending_piece += common_token_to_piece(llm->ctx, token, false);
        batch.clear();
        batch.add(token, pos++, 0, true);
        const bool decoded = llama_process(llm->ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) == 0;
        if (decoded) llm->cached.push_back(token);

        if (is_valid_utf8(pending_piece)) {
            output += pending_piece;
            jstring piece = to_jstring(env, pending_piece);
            const bool keep_going = env->CallBooleanMethod(callback, on_token, piece);
            env->DeleteLocalRef(piece);
            pending_piece.clear();
            if (!keep_going) break;
        }
        if (!decoded) break;
    }
    common_sampler_free(sampler);
    return output;
}

/**
 * Generates the next assistant turn for the conversation in [jroles]/[jcontents]. Oldest turns are dropped,
 * then the last message is truncated, until the prompt fits beside [max_new_tokens]. Tokens shared with the
 * previous call's prompt and reply are reused from the KV cache.
 */
extern "C" JNIEXPORT jstring JNICALL
Java_com_duckduckgo_duckchat_internal_locallm_LlamaBridge_nativeChat(
        JNIEnv *env, jobject, jlong handle, jobjectArray jroles, jobjectArray jcontents,
        jint max_new_tokens, jobject callback) {
    auto *llm = reinterpret_cast<LocalLlm *>(handle);
    const llama_vocab *vocab = llama_model_get_vocab(llm->model);

    jclass cb_class = env->GetObjectClass(callback);
    jmethodID on_prompt = env->GetMethodID(cb_class, "onPromptProcessed", "(II)V");
    jmethodID on_token = env->GetMethodID(cb_class, "onToken", "(Ljava/lang/String;)Z");

    common_chat_templates_inputs inputs;
    inputs.add_generation_prompt = true;
    inputs.use_jinja = true;
    inputs.enable_thinking = false;
    for (int i = 0; i < env->GetArrayLength(jroles); i++) {
        auto jrole = (jstring) env->GetObjectArrayElement(jroles, i);
        auto jcontent = (jstring) env->GetObjectArrayElement(jcontents, i);
        common_chat_msg msg;
        msg.role = to_string(env, jrole);
        msg.content = to_string(env, jcontent);
        inputs.messages.push_back(msg);
        env->DeleteLocalRef(jrole);
        env->DeleteLocalRef(jcontent);
    }

    const int budget = llm->n_ctx - max_new_tokens - PROMPT_OVERHEAD_TOKENS;
    llama_tokens prompt;
    int truncated = 0;
    while (true) {
        prompt = common_tokenize(llm->ctx, common_chat_templates_apply(llm->templates.get(), inputs).prompt.str(), true, true);
        if ((int) prompt.size() <= budget) break;
        if (inputs.messages.size() > 1) {
            truncated += 1;
            inputs.messages.erase(inputs.messages.begin());
            continue;
        }
        auto &last = inputs.messages.back();
        auto tokens = common_tokenize(vocab, last.content, false, false);
        const int keep = std::max(0, (int) tokens.size() - ((int) prompt.size() - budget));
        tokens.resize(keep);
        last.content = common_detokenize(vocab, tokens, false);
        truncated += (int) prompt.size() - budget;
    }

    size_t reuse = 0;
    while (reuse < llm->cached.size() && reuse < prompt.size() && llm->cached[reuse] == prompt[reuse]) reuse++;
    // Keep at least one token to decode so the last position produces logits.
    if (reuse == prompt.size()) reuse--;
    if (reuse < llm->cached.size() && !llama_memory_seq_rm(llama_get_memory(llm->ctx), 0, (llama_pos) reuse, -1)) {
        // Recurrent state can't be trimmed back; start over.
        llama_memory_clear(llama_get_memory(llm->ctx), false);
        reuse = 0;
    }
    if (reuse == 0) llama_memory_clear(llama_get_memory(llm->ctx), false);

    common_batch batch(llm->ctx);
    const llama_tokens pending(prompt.begin() + (long) reuse, prompt.end());
    if (!decode_from(llm, batch, pending, (llama_pos) reuse)) {
        llm->cached.clear();
        return env->NewStringUTF("ERROR: prompt decode failed");
    }
    llm->cached = prompt;
    LOGI("chat: %zu prompt tokens, %zu reused, %d dropped or truncated", prompt.size(), reuse, truncated);
    env->CallVoidMethod(callback, on_prompt, (jint) prompt.size(), (jint) reuse);

    return to_jstring(env, generate_reply(env, llm, batch, (llama_pos) prompt.size(), max_new_tokens, callback, on_token));
}

/** Loads the model's vision projector ([jpath], an mmproj GGUF) once; later calls with the same path are no-ops. */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_duckduckgo_duckchat_internal_locallm_LlamaBridge_nativeLoadVision(JNIEnv *env, jobject, jlong handle, jstring jpath) {
    auto *llm = reinterpret_cast<LocalLlm *>(handle);
    const std::string path = to_string(env, jpath);
    if (llm->vision && llm->vision_path == path) return JNI_TRUE;
    if (llm->vision) mtmd_free(llm->vision);

    mtmd_helper_log_set(log_callback, nullptr);
    mtmd_context_params params = mtmd_context_params_default();
    params.use_gpu = false;
    params.n_threads = llm->n_threads;
    params.print_timings = true;
    llm->vision = mtmd_init_from_file(path.c_str(), llm->model, params);
    llm->vision_path = llm->vision ? path : "";
    if (!llm->vision) LOGE("failed to load vision projector %s", path.c_str());
    return llm->vision ? JNI_TRUE : JNI_FALSE;
}

/**
 * Like nativeChat, but the last message carries [jimage] (encoded JPEG/PNG bytes) where the media marker
 * appears in its content. Images can't be reused from the cache, so the whole prompt is evaluated again.
 */
extern "C" JNIEXPORT jstring JNICALL
Java_com_duckduckgo_duckchat_internal_locallm_LlamaBridge_nativeChatWithImage(
        JNIEnv *env, jobject, jlong handle, jobjectArray jroles, jobjectArray jcontents, jbyteArray jimage,
        jint max_new_tokens, jobject callback) {
    auto *llm = reinterpret_cast<LocalLlm *>(handle);
    if (!llm->vision) return env->NewStringUTF("ERROR: no vision projector loaded for this model");

    jclass cb_class = env->GetObjectClass(callback);
    jmethodID on_prompt = env->GetMethodID(cb_class, "onPromptProcessed", "(II)V");
    jmethodID on_token = env->GetMethodID(cb_class, "onToken", "(Ljava/lang/String;)Z");

    common_chat_templates_inputs inputs;
    inputs.add_generation_prompt = true;
    inputs.use_jinja = true;
    inputs.enable_thinking = false;
    for (int i = 0; i < env->GetArrayLength(jroles); i++) {
        auto jrole = (jstring) env->GetObjectArrayElement(jroles, i);
        auto jcontent = (jstring) env->GetObjectArrayElement(jcontents, i);
        common_chat_msg msg;
        msg.role = to_string(env, jrole);
        msg.content = to_string(env, jcontent);
        inputs.messages.push_back(msg);
        env->DeleteLocalRef(jrole);
        env->DeleteLocalRef(jcontent);
    }
    const std::string prompt = common_chat_templates_apply(llm->templates.get(), inputs).prompt.str();

    const jsize n_bytes = env->GetArrayLength(jimage);
    std::vector<unsigned char> bytes(n_bytes);
    env->GetByteArrayRegion(jimage, 0, n_bytes, reinterpret_cast<jbyte *>(bytes.data()));
    mtmd_helper_bitmap_wrapper image = mtmd_helper_bitmap_init_from_buf(
            llm->vision, bytes.data(), bytes.size(), false, mtmd_helper_init_opt_default());
    if (!image.bitmap) return env->NewStringUTF("ERROR: could not decode the image");

    mtmd_input_chunks *chunks = mtmd_input_chunks_init();
    mtmd_input_text text{prompt.c_str(), prompt.size(), true, true};
    const mtmd_bitmap *bitmaps[] = {image.bitmap};
    const int32_t tokenized = mtmd_tokenize(llm->vision, chunks, &text, bitmaps, 1);
    mtmd_bitmap_free(image.bitmap);
    if (tokenized != 0) {
        mtmd_input_chunks_free(chunks);
        return env->NewStringUTF("ERROR: could not tokenize the image prompt");
    }

    llama_memory_clear(llama_get_memory(llm->ctx), false);
    llm->cached.clear();
    llama_pos n_past = 0;
    const int32_t evaluated = mtmd_helper_eval_chunks(llm->vision, llm->ctx, chunks, 0, 0, BATCH_SIZE, true, &n_past);
    const auto n_tokens = (jint) mtmd_helper_get_n_tokens(chunks);
    mtmd_input_chunks_free(chunks);
    if (evaluated != 0) return env->NewStringUTF("ERROR: image prompt evaluation failed");
    LOGI("image chat: %d prompt tokens including the image", n_tokens);
    env->CallVoidMethod(callback, on_prompt, n_tokens, 0);

    common_batch batch(llm->ctx);
    return to_jstring(env, generate_reply(env, llm, batch, n_past, max_new_tokens, callback, on_token));
}

/**
 * Labels each of [jitems] on its own: the [instruction] prefix is decoded once and snapshotted, then
 * each item is appended to a restored copy of that state and answered under [grammar]. Asking for one label per
 * call stops small models from echoing a list instead of reading the item. Calls onToken once per item
 * with "n: label\n".
 */
extern "C" JNIEXPORT jstring JNICALL
Java_com_duckduckgo_duckchat_internal_locallm_LlamaBridge_nativeClassify(
        JNIEnv *env, jobject, jlong handle, jstring jinstruction, jobjectArray jitems,
        jstring jgrammar, jobject callback) {
    auto *llm = reinterpret_cast<LocalLlm *>(handle);
    const llama_vocab *vocab = llama_model_get_vocab(llm->model);

    jclass cb_class = env->GetObjectClass(callback);
    jmethodID on_prompt = env->GetMethodID(cb_class, "onPromptProcessed", "(II)V");
    jmethodID on_token = env->GetMethodID(cb_class, "onToken", "(Ljava/lang/String;)Z");

    // Format the turn once with a marker where the item goes, so the template's own wrapping ends up
    // split into a cacheable head and a per-item tail.
    const std::string marker = "<<ITEM>>";
    common_chat_msg msg;
    msg.role = "user";
    msg.content = to_string(env, jinstruction) + "\n\nWebsite: " + marker;
    const std::string formatted = common_chat_format_single(llm->templates.get(), {}, msg, true, true);
    const size_t at = formatted.find(marker);
    if (at == std::string::npos) return env->NewStringUTF("ERROR: chat template dropped the item marker");
    const std::string head = formatted.substr(0, at);
    const std::string tail = formatted.substr(at + marker.size()) + "Category: ";

    llama_memory_clear(llama_get_memory(llm->ctx), false);
    llm->cached.clear();
    common_batch batch(llm->ctx);
    const auto head_tokens = common_tokenize(llm->ctx, head, true, true);
    if (!decode_from(llm, batch, head_tokens, 0)) return env->NewStringUTF("ERROR: prefix decode failed");
    const llama_pos head_len = (llama_pos) head_tokens.size();
    env->CallVoidMethod(callback, on_prompt, (jint) head_len, 0);

    // Hybrid models such as LFM2 keep a recurrent state that can't be trimmed back to the prefix,
    // so snapshot the whole sequence state once and restore it before every item.
    std::vector<uint8_t> prefix_state(llama_state_seq_get_size(llm->ctx, 0));
    llama_state_seq_get_data(llm->ctx, prefix_state.data(), prefix_state.size(), 0);

    common_params_sampling sparams;
    sparams.temp = 0.0f;
    sparams.grammar = common_grammar(COMMON_GRAMMAR_TYPE_USER, to_string(env, jgrammar));

    std::string output;
    const int n_items = env->GetArrayLength(jitems);
    for (int item = 0; item < n_items; item++) {
        auto jitem = (jstring) env->GetObjectArrayElement(jitems, item);
        const auto item_tokens = common_tokenize(llm->ctx, to_string(env, jitem) + tail, false, true);
        env->DeleteLocalRef(jitem);

        llama_memory_clear(llama_get_memory(llm->ctx), false);
        if (llama_state_seq_set_data(llm->ctx, prefix_state.data(), prefix_state.size(), 0) == 0) {
            LOGE("failed to restore prefix state");
            break;
        }
        if (!decode_from(llm, batch, item_tokens, head_len)) {
            LOGE("item %d decode failed", item + 1);
            break;
        }
        // common_sampler_reset leaves the grammar in its finished state, so each item needs a fresh sampler.
        common_sampler *sampler = common_sampler_init(llm->model, sparams);

        std::string label;
        llama_pos pos = head_len + (llama_pos) item_tokens.size();
        for (int i = 0; i < MAX_LABEL_TOKENS; i++) {
            const llama_token token = common_sampler_sample(sampler, llm->ctx, -1);
            common_sampler_accept(sampler, token, true);
            if (llama_vocab_is_eog(vocab, token)) break;
            label += common_token_to_piece(llm->ctx, token, false);
            batch.clear();
            batch.add(token, pos++, 0, true);
            if (llama_process(llm->ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) break;
        }

        common_sampler_free(sampler);

        const std::string line = std::to_string(item + 1) + ": " + label + "\n";
        output += line;
        jstring piece = to_jstring(env, line);
        const bool keep_going = env->CallBooleanMethod(callback, on_token, piece);
        env->DeleteLocalRef(piece);
        if (!keep_going) break;
    }
    return to_jstring(env, output);
}

extern "C" JNIEXPORT void JNICALL
Java_com_duckduckgo_duckchat_internal_locallm_LlamaBridge_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto *llm = reinterpret_cast<LocalLlm *>(handle);
    llm->templates.reset();
    if (llm->vision) mtmd_free(llm->vision);
    llama_free(llm->ctx);
    ggml_threadpool_free(llm->threadpool);
    llama_model_free(llm->model);
    delete llm;
}
