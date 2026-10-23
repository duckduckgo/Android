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

package com.duckduckgo.duckchat.internal.locallm

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.anvil.annotations.ContributesViewModel
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.contextual.LatestPageContextStore
import com.duckduckgo.savedsites.api.SavedSitesRepository
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.logcat
import org.json.JSONObject
import java.io.File
import java.util.Date
import java.util.concurrent.Executors
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class LocalLlmChatViewModel @Inject constructor(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val latestPageContextStore: LatestPageContextStore,
    private val tabRepository: TabRepository,
    private val savedSitesRepository: SavedSitesRepository,
) : ViewModel() {

    sealed class Message {
        abstract val id: Long

        data class User(override val id: Long, val text: String, val image: Bitmap? = null) : Message()

        data class Assistant(
            override val id: Long,
            val model: String,
            val text: String = "",
            val metrics: String = "",
            val isGenerating: Boolean = true,
        ) : Message()
    }

    data class Page(val title: String, val url: String, val content: String)

    data class ViewState(
        val modelsDir: String = "",
        val models: List<File> = emptyList(),
        val selectedModel: File? = null,
        val selectedModelHasVision: Boolean = false,
        val page: Page? = null,
        val messages: List<Message> = emptyList(),
        val isBusy: Boolean = false,
    )

    private data class Turn(val role: String, val content: String)

    private data class Item(val title: String, val url: String)

    private val _viewState = MutableStateFlow(ViewState())
    val viewState: StateFlow<ViewState> = _viewState.asStateFlow()

    // Native calls are confined to one thread so the model is never freed mid-generation.
    private val llmExecutor = Executors.newSingleThreadExecutor()
    private val llmDispatcher = llmExecutor.asCoroutineDispatcher()
    private var handle = 0L
    private var loadedModel: File? = null
    private var stopRequested = false
    private var nextId = 0L
    private val turns = mutableListOf<Turn>()
    private var pageUrlInChat: String? = null
    private var projectors: List<File> = emptyList()

    // Held in memory only, for follow-up questions about the same photo; never written anywhere.
    private var chatImage: ByteArray? = null

    init {
        // The page can arrive after the screen opens when the Duck.ai menu requested it on the way in.
        viewModelScope.launch {
            latestPageContextStore.serializedPageContext.collect { serialized ->
                _viewState.update { it.copy(page = serialized?.let(::parsePage)) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch(dispatchers.io()) {
            val dir = context.getExternalFilesDir(MODELS_DIR)?.apply { mkdirs() }
            val files = dir?.listFiles { file -> file.extension == "gguf" }?.sortedBy { it.name }.orEmpty()
            projectors = files.filter { it.name.startsWith(PROJECTOR_PREFIX) }
            val models = files - projectors.toSet()
            _viewState.update { state ->
                val selected = state.selectedModel?.takeIf { it in models } ?: models.firstOrNull()
                state.copy(
                    modelsDir = dir?.absolutePath.orEmpty(),
                    models = models,
                    selectedModel = selected,
                    selectedModelHasVision = selected?.let(::projectorFor) != null,
                )
            }
        }
    }

    /** Switching model starts a fresh chat, so one model's answers can't shape the next one's. */
    fun onModelSelected(index: Int) {
        val model = _viewState.value.models.getOrNull(index) ?: return
        if (_viewState.value.isBusy) return
        resetChat()
        _viewState.update { it.copy(selectedModel = model, selectedModelHasVision = projectorFor(model) != null) }
    }

    fun onNewChatClicked() {
        if (_viewState.value.isBusy) return
        resetChat()
    }

    private fun resetChat() {
        turns.clear()
        pageUrlInChat = null
        chatImage = null
        _viewState.update { it.copy(messages = emptyList()) }
    }

    fun onStopClicked() {
        stopRequested = true
    }

    fun onPromptSubmitted(text: String) {
        if (text.isBlank()) return
        chat(display = text, page = null, instruction = text, maxNewTokens = CHAT_MAX_TOKENS)
    }

    fun onSummarizeClicked() {
        val page = _viewState.value.page ?: return
        val instruction = context.getString(R.string.duckAIContextualPromptSummarize)
        chat(display = "$instruction: ${page.title}", page = page, instruction = instruction, maxNewTokens = SUMMARY_MAX_TOKENS)
    }

    fun onSuggestPromptsClicked() {
        val page = _viewState.value.page ?: return
        chat(display = "Suggest prompts: ${page.title}", page = page, instruction = SUGGESTIONS_INSTRUCTION, maxNewTokens = SUGGESTIONS_MAX_TOKENS)
    }

    /** [jpeg] is the downscaled photo sent to the model; [thumbnail] is only shown in the chat. */
    fun onImagePicked(jpeg: ByteArray, thumbnail: Bitmap) {
        val model = _viewState.value.selectedModel ?: return
        val projector = projectorFor(model) ?: return
        run(display = IMAGE_DISPLAY, image = thumbnail) { metrics ->
            val start = SystemClock.elapsedRealtime()
            if (!LlamaBridge.nativeLoadVision(handle, projector.absolutePath)) return@run "Failed to load ${projector.name}"
            metrics.appendLine("vision load: ${SystemClock.elapsedRealtime() - start} ms, image: ${jpeg.size / 1024} KB")
            // Only one photo is kept per chat; earlier ones become plain text so the prompt has a single marker.
            turns.replaceAll { if (MEDIA_MARKER in it.content) it.copy(content = it.content.replace(MEDIA_MARKER, "[earlier photo]")) else it }
            chatImage = jpeg
            turns += Turn(USER, "$MEDIA_MARKER\n$IMAGE_INSTRUCTION")
            reply(metrics, IMAGE_MAX_TOKENS)
        }
    }

    fun onGroupTabsClicked() {
        group(display = "Group my open tabs", instruction = LABEL_TABS_INSTRUCTION) {
            tabRepository.getTabs().filter { !it.url.isNullOrBlank() }.map { Item(it.title.orEmpty(), it.url.orEmpty()) }
        }
    }

    fun onGroupBookmarksClicked() {
        group(display = "Group my bookmarks", instruction = LABEL_BOOKMARKS_INSTRUCTION) {
            savedSitesRepository.getBookmarksTree().map { Item(it.title, it.url) }
        }
    }

    /**
     * The page goes into the conversation once; later page actions send only their [instruction] and rely
     * on the page already in context, which also lets the native side reuse it from the KV cache.
     */
    private fun chat(display: String, page: Page?, instruction: String, maxNewTokens: Int) {
        run(display) { metrics ->
            val content = if (page != null && page.url != pageUrlInChat) {
                pageUrlInChat = page.url
                metrics.appendLine("page: ${page.content.length} chars")
                "${page.asContent()}\n\n$instruction"
            } else {
                instruction
            }
            turns += Turn(USER, content)
            reply(metrics, maxNewTokens)
        }
    }

    /** Sends the conversation; while a photo is in the chat it goes along with every turn so follow-ups can see it. */
    private fun reply(metrics: StringBuilder, maxNewTokens: Int): String {
        val image = chatImage
        val callback = MetricsCallback(metrics, reusedLabel = "reused")
        val roles = turns.map { it.role }.toTypedArray()
        val contents = turns.mapIndexed { index, turn -> if (index == 0) "$PRIVATE_ASSISTANT_PREAMBLE\n\n${turn.content}" else turn.content }
            .toTypedArray()
        val raw = if (image != null) {
            LlamaBridge.nativeChatWithImage(handle, roles, contents, image, maxNewTokens, callback)
        } else {
            LlamaBridge.nativeChat(handle, roles, contents, maxNewTokens, callback)
        }
        callback.finish()
        turns += Turn(ASSISTANT, raw)
        return raw
    }

    private fun group(display: String, instruction: String, load: suspend () -> List<Item>) {
        run(display) { metrics ->
            val items = withContext(dispatchers.io()) { load() }.take(MAX_ITEMS)
            if (items.isEmpty()) return@run "Nothing to group."
            val callback = MetricsCallback(metrics, reusedLabel = null)
            val raw = LlamaBridge.nativeClassify(
                handle,
                instruction,
                items.map { it.describe() }.toTypedArray(),
                CATEGORY_GRAMMAR,
                callback,
            )
            callback.finish()
            metrics.appendLine("${items.size} items")
            formatGroups(raw, items).also {
                turns += Turn(USER, display)
                turns += Turn(ASSISTANT, it)
            }
        }
    }

    /** Adds the user message and a generating placeholder, loads the model if needed, then runs [generate]. */
    private fun run(display: String, image: Bitmap? = null, generate: suspend (StringBuilder) -> String) {
        val state = _viewState.value
        val model = state.selectedModel ?: return
        if (state.isBusy) return
        stopRequested = false
        val assistantId = nextId + 1
        _viewState.update {
            it.copy(
                isBusy = true,
                messages = it.messages + Message.User(nextId, display, image) + Message.Assistant(assistantId, model.nameWithoutExtension),
            )
        }
        nextId += 2

        viewModelScope.launch(llmDispatcher) {
            val metrics = StringBuilder()
            if (loadedModel != model) {
                if (handle != 0L) LlamaBridge.nativeFree(handle)
                val loadStart = SystemClock.elapsedRealtime()
                handle = LlamaBridge.nativeLoad(model.absolutePath, CONTEXT_SIZE)
                if (handle == 0L) {
                    loadedModel = null
                    finishAssistant(assistantId, "Failed to load ${model.name}", "")
                    return@launch
                }
                loadedModel = model
                metrics.appendLine("load: ${SystemClock.elapsedRealtime() - loadStart} ms")
            }
            currentAssistantId = assistantId
            val text = generate(metrics)
            metrics.append(memoryStats())
            // The chat is private: only timings leave the screen, never prompts or answers.
            logcat { "LocalLlm ${model.name}\n$metrics" }
            appendRunLog(model, metrics.toString().trim())
            finishAssistant(assistantId, text, metrics.toString().trim())
        }
    }

    private var currentAssistantId = -1L

    private inner class MetricsCallback(
        private val metrics: StringBuilder,
        private val reusedLabel: String?,
    ) : GenerationCallback {
        private val start = SystemClock.elapsedRealtime()
        private var firstTokenAt = 0L
        private var pieces = 0

        override fun onPromptProcessed(promptTokens: Int, reusedTokens: Int) {
            metrics.append("prompt: $promptTokens tokens")
            if (reusedLabel != null) metrics.append(", $reusedLabel: $reusedTokens")
            metrics.appendLine()
        }

        override fun onToken(piece: String): Boolean {
            if (firstTokenAt == 0L) firstTokenAt = SystemClock.elapsedRealtime()
            pieces++
            appendToAssistant(piece)
            return !stopRequested
        }

        fun finish() {
            val end = SystemClock.elapsedRealtime()
            if (firstTokenAt > 0) {
                metrics.appendLine("time to first token: ${firstTokenAt - start} ms")
                val decodeSeconds = (end - firstTokenAt) / 1000.0
                if (decodeSeconds > 0) metrics.appendLine("decode: %.1f tokens/s".format(pieces / decodeSeconds))
            }
            metrics.appendLine("total: ${end - start} ms, $pieces pieces")
        }
    }

    private fun appendToAssistant(piece: String) {
        _viewState.update { state ->
            state.copy(
                messages = state.messages.map {
                    if (it is Message.Assistant && it.id == currentAssistantId) it.copy(text = it.text + piece) else it
                },
            )
        }
    }

    private suspend fun finishAssistant(id: Long, text: String, metrics: String) = withContext(dispatchers.main()) {
        _viewState.update { state ->
            state.copy(
                isBusy = false,
                messages = state.messages.map {
                    if (it is Message.Assistant && it.id == id) it.copy(text = text, metrics = metrics, isGenerating = false) else it
                },
            )
        }
    }

    override fun onCleared() {
        stopRequested = true
        llmExecutor.execute { if (handle != 0L) LlamaBridge.nativeFree(handle) }
        llmExecutor.shutdown()
    }

    /** Timings only, so runs can be compared after the fact; prompts and answers are never written. */
    private fun appendRunLog(model: File, metrics: String) {
        runCatching {
            File(context.getExternalFilesDir(null), RUN_LOG).appendText("===== ${Date()} | ${Build.MODEL} | ${model.name}\n$metrics\n\n")
        }.onFailure { logcat { "LocalLlm failed to write run log: $it" } }
    }

    /** Pairs a model with its vision projector by name, e.g. LFM2-VL-1.6B-Q4_0 with mmproj-LFM2-VL-1.6B-Q8_0. */
    private fun projectorFor(model: File): File? {
        val base = model.nameWithoutExtension.substringBeforeLast("-Q").substringBeforeLast("-q")
        return projectors.firstOrNull { it.name.startsWith("$PROJECTOR_PREFIX$base-") }
    }

    private fun Page.asContent(): String = "Title: $title\nURL: $url\n\n$content"

    private fun Item.describe(): String = "${title.take(MAX_TITLE_LENGTH)} (${url.toUri().host.orEmpty().removePrefix("www.")})"

    /** Groups the URLs by the category the model gave each item; falls back to the raw output if nothing parses. */
    private fun formatGroups(raw: String, items: List<Item>): String {
        val labels = mutableMapOf<Int, String>()
        raw.lines().forEach { line ->
            val match = LABEL_LINE.find(line) ?: return@forEach
            val index = match.groupValues[1].toInt() - 1
            if (index in items.indices) labels.putIfAbsent(index, match.groupValues[2])
        }
        if (labels.isEmpty()) return raw
        return buildString {
            labels.entries.groupBy({ it.value }, { items[it.key].url })
                .entries.sortedByDescending { it.value.size }
                .forEach { (category, urls) ->
                    appendLine("**$category** (${urls.size})")
                    urls.forEach { appendLine("- $it") }
                    appendLine()
                }
            if (labels.size < items.size) appendLine("Unlabelled: ${items.size - labels.size}")
        }.trim()
    }

    private fun parsePage(serialized: String): Page? = runCatching {
        val json = JSONObject(serialized)
        Page(json.optString("title"), json.optString("url"), json.optString("content"))
    }.getOrNull()?.takeIf { it.content.isNotBlank() }

    /** VmHWM is the process peak RSS, so it only reflects this run if the app was restarted before it. */
    private fun memoryStats(): String = runCatching {
        File("/proc/self/status").readLines()
            .filter { it.startsWith("VmRSS") || it.startsWith("VmHWM") }
            .joinToString("\n") { it.replace(Regex("\\s+"), " ") }
    }.getOrDefault("")

    companion object {
        private const val MODELS_DIR = "models"
        private const val RUN_LOG = "runs.log"
        private const val PROJECTOR_PREFIX = "mmproj-"
        private const val MEDIA_MARKER = "<__media__>"
        private const val IMAGE_MAX_TOKENS = 384
        private const val IMAGE_DISPLAY = "What is in this photo?"
        private const val IMAGE_INSTRUCTION =
            "What is in this photo? If it shows a plant, animal or mushroom, name it as specifically as you can, " +
                "give the common and scientific name if you know them, and say how confident you are. " +
                "Never say whether anything is safe to eat, touch or keep as a pet."

        // Sent with the first message only, since some chat templates (Gemma) have no system role.
        private const val PRIVATE_ASSISTANT_PREAMBLE =
            "You are a private assistant running entirely on this device. Answer helpfully and briefly. " +
                "If you are not sure, say so instead of guessing. For medical, legal or financial questions give general " +
                "information only and suggest a professional, and for emergencies tell the user to contact emergency services."
        private const val CONTEXT_SIZE = 8192
        private const val USER = "user"
        private const val ASSISTANT = "assistant"
        private const val CHAT_MAX_TOKENS = 768
        private const val SUMMARY_MAX_TOKENS = 512
        private const val SUGGESTIONS_MAX_TOKENS = 128
        private const val MAX_ITEMS = 200
        private const val MAX_TITLE_LENGTH = 80
        private val CATEGORIES = listOf(
            "Daily Drivers",
            "Project Folders",
            "HR & Admin",
            "Client Portals",
            "Marketing & Analytics",
            "Class Portals",
            "Research Databases",
            "Online Courses",
            "Student Tools",
            "Banking & Credit",
            "Investments",
            "Bills & Utilities",
            "Taxes",
            "Frequent Retailers",
            "Wishlists",
            "Coupons & Rewards",
            "Video Streaming",
            "Audio & Music",
            "Gaming",
            "Social & Community",
            "Current Events",
            "Tech & Industry",
            "Culture & Long-form",
            "Coding & Dev",
            "Design Assets",
            "Life Hacks",
            "Language & Writing",
            "Recipes & Cooking",
            "Travel & Trips",
            "Health & Wellness",
            "DIY & Crafts",
            "Read Later",
            "Active Buying",
            "Event Planning",
            "Other",
        )
        private val LABEL_LINE = Regex("^(\\d+): (.+)$")
        private val CATEGORY_GRAMMAR = "root ::= " + CATEGORIES.joinToString(" | ") { "\"$it\"" }
        private val LABEL_INSTRUCTION_RULES =
            "Pick the one category from this list that best fits the website below: ${CATEGORIES.joinToString()}. " +
                "Answer with the category only."
        private val LABEL_TABS_INSTRUCTION = "I have this website open in a browser tab. $LABEL_INSTRUCTION_RULES"
        private val LABEL_BOOKMARKS_INSTRUCTION = "I have bookmarked this website. $LABEL_INSTRUCTION_RULES"
        private const val SUGGESTIONS_INSTRUCTION =
            "Suggest 3 short questions a reader might ask an AI assistant about this page. " +
                "Reply with one question per line, with no numbering and no other text."
    }
}
