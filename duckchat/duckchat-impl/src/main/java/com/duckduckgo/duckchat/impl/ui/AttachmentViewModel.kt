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

package com.duckduckgo.duckchat.impl.ui

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.util.Base64
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStatePublisher
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.helper.PendingChatAttachment
import com.duckduckgo.duckchat.impl.helper.PendingChatAttachmentsStore
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.models.DuckAiModelManager
import com.duckduckgo.duckchat.impl.models.ImageLimits
import com.duckduckgo.duckchat.impl.models.ModelState
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.models.forTab
import com.duckduckgo.duckchat.impl.nativeinput.EffectiveModel
import com.duckduckgo.duckchat.impl.nativeinput.EffectiveModelProvider
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputErrorScope
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputErrorStore
import com.duckduckgo.duckchat.impl.nativeinput.footer.imagefailure.ImageAttachmentFailures
import com.duckduckgo.duckchat.impl.pixel.AttachMenuItem
import com.duckduckgo.duckchat.impl.pixel.AttachmentEntryPoint
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelSurface
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.TabAttachmentSource
import com.duckduckgo.duckchat.impl.pixel.TabPickerSource
import com.duckduckgo.duckchat.impl.pixel.TabSubmissionOutcome
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachmentProcessor
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.LimitsHandler
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PageContextAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PastedText
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PendingImageAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PromptLength
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PromptLimits
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.TextSelectionAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.SubmittedFile
import com.duckduckgo.duckchat.impl.ui.nativeinput.edit.SubmittedImage
import com.duckduckgo.duckchat.impl.ui.nativeinput.file.FileAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.file.FileAttachmentProcessor
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachmentPayloadBuilder
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachmentRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabAttachmentResolver
import com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment.TabPickerContent
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionPayloadBuilder
import com.duckduckgo.duckchat.impl.ui.nativeinput.textselection.TextSelectionRepository
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.AvailableTools
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.fireToolSelected
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.modelFor
import com.duckduckgo.duckchat.impl.wideevents.DuckAiSelectionJourneyWideEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import javax.inject.Inject

@SuppressLint("StaticFieldLeak")
@ContributesViewModel(ViewScope::class)
class AttachmentViewModel @Inject constructor(
    private val duckChatInternal: DuckChatInternal,
    private val dispatchers: DispatcherProvider,
    private val modelManager: DuckAiModelManager,
    private val limitsHandler: LimitsHandler,
    private val fileAttachmentProcessor: FileAttachmentProcessor,
    private val context: Context,
    nativeInputStateProvider: NativeInputStateProvider,
    private val nativeInputStatePublisher: NativeInputStatePublisher,
    private val duckChatPixels: DuckChatPixels,
    private val textSelectionRepository: TextSelectionRepository,
    private val textSelectionPayloadBuilder: TextSelectionPayloadBuilder,
    private val selectionJourney: DuckAiSelectionJourneyWideEvent,
    availableTools: AvailableTools,
    effectiveModelProvider: EffectiveModelProvider,
    private val errorStore: NativeInputErrorStore,
    private val pendingChatAttachmentsStore: PendingChatAttachmentsStore,
    private val imageAttachmentProcessor: ImageAttachmentProcessor,
    private val tabAttachmentRepository: TabAttachmentRepository,
    private val tabAttachmentResolver: TabAttachmentResolver,
    private val duckChatFeature: DuckChatFeature,
    private val browserMode: BrowserMode,
    private val imageAttachmentFailures: ImageAttachmentFailures,
) : ViewModel() {

    var textSelectionsTabId: String? = null
        private set
    private var textSelectionsJob: Job? = null
    private var tabAttachmentsTabId: String? = null
    private var tabAttachmentsJob: Job? = null
    private var tabPagesJob: Job? = null
    private var tabSubmission: TabSubmission? = null

    private data class TabSubmission(val pages: JSONArray?, val attachedCount: Int)

    enum class ImageSource(val pixelValue: String) {
        CAMERA("camera"),
        PHOTO_LIBRARY("photo_library"),
        PASTE("paste"),
    }

    data class AttachmentState(
        val images: List<ImageAttachment> = emptyList(),
        val pendingImage: PendingImageAttachment? = null,
        val files: List<FileAttachment> = emptyList(),
        val pageContext: PageContextAttachment? = null,
        val textSelections: List<TextSelectionAttachment> = emptyList(),
        val pastedTexts: List<PastedText> = emptyList(),
        val promptLength: PromptLength? = null,
        val promptLengthError: String? = null,
        val tabAttachments: List<TabAttachment> = emptyList(),
        val textSelectionLimitError: String? = null,
        val imageLimitError: String? = null,
        val fileLimitError: String? = null,
        val fileSizeError: String? = null,
        val oversizedFileIds: Set<String> = emptySet(),
        val tooManyPagesFileIds: Set<String> = emptySet(),
        val filePageCountError: String? = null,
        val fileTotalSizeError: String? = null,
        val supportsUpload: Boolean = false,
        val supportsImageUpload: Boolean = false,
        val supportedFileTypes: List<String> = emptyList(),
    ) {
        val hasAttachments: Boolean
            get() = hasStandaloneAttachments || pendingImage != null || pageContext != null || textSelections.isNotEmpty() ||
                tabAttachments.isNotEmpty()
        val hasStandaloneAttachments: Boolean get() = images.isNotEmpty() || isImageLoading || files.isNotEmpty() || pastedTexts.isNotEmpty()

        /** A loading image blocks sending. */
        val isImageLoading: Boolean get() = pendingImage != null

        /** True when the send button is disabled: an image is still loading, the prompt is too long, or an attachment is over a limit. */
        val blocksSending: Boolean get() = isImageLoading || promptLength?.isOverLimit == true || hasAttachments && (
            imageLimitError != null ||
                fileLimitError != null ||
                fileSizeError != null ||
                filePageCountError != null ||
                fileTotalSizeError != null
            )
        val acceptedMimeTypes: List<String> get() {
            val types = mutableListOf<String>()
            if (supportedFileTypes.isNotEmpty()) types.addAll(supportedFileTypes)
            if (supportsImageUpload) types.add("image/*")
            return types.ifEmpty { listOf("image/*") }
        }
    }

    @VisibleForTesting
    internal val imageAttachments = MutableStateFlow<List<ImageAttachment>>(emptyList())
    private val pendingImage = MutableStateFlow<PendingImageAttachment?>(null)
    private val pendingImageJob = ConflatedJob()
    private val _fileAttachments = MutableStateFlow<List<FileAttachment>>(emptyList())
    private val _pageContextAttachment = MutableStateFlow<PageContextAttachment?>(null)
    private val _textSelections = MutableStateFlow<List<TextSelectionAttachment>>(emptyList())
    private val _textSelectionLimitReached = MutableStateFlow(false)
    private val _pastedTexts = MutableStateFlow<List<PastedText>>(emptyList())
    private val typedLength = MutableStateFlow(0)
    private val pastedTextEnabled: StateFlow<Boolean> = duckChatFeature.nativeInputPastedText().enabled()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val _tabAttachments = MutableStateFlow<List<TabAttachment>>(emptyList())

    private val isDuckAiModeFlow: StateFlow<Boolean> = nativeInputStateProvider.state
        .map { it.inputContext != NativeInputState.InputContext.BROWSER }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val surface: StateFlow<DuckChatPixelSurface> = nativeInputStateProvider.state
        .map { DuckChatPixelSurface.from(it.inputContext) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DuckChatPixelSurface.ADDRESS_BAR)

    /** Attachment limit errors show in the input footer instead of inside the card. */
    val errorFooterEnabled: StateFlow<Boolean> = duckChatFeature.nativeInputErrorFooter().enabled()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var reportedLimitError: Pair<NativeInputErrorScope, NativeInputError>? = null

    // Outlives a detach, so a reattached view does not show a temporary error again while its condition still holds.
    private var shownTemporaryError: Pair<NativeInputErrorScope, NativeInputError>? = null

    /** The attach menu also holds the tools, behind the button's add icon. */
    val isMergedMenu: StateFlow<Boolean> = duckChatFeature.unifiedToggleInputSimplifiedPromptBox().enabled()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val visibleTools: StateFlow<Set<Tool>> = availableTools.tools
        .stateIn(viewModelScope, SharingStarted.Eagerly, Tool.entries.toSet())

    private val selectedTool: StateFlow<Tool?> = nativeInputStateProvider.state
        .map { state -> state.selectedTool?.let { Tool.from(it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // Starts from the global selection so attachments work before a tab has published any state. An ongoing chat
    // follows its own model, not the global one, once that model is known.
    private val attachmentModelState: StateFlow<ModelState> = combine(
        modelManager.modelState,
        nativeInputStateProvider.state.onStart<NativeInputState?> { emit(null) },
        effectiveModelProvider.effectiveModel.onStart { emit(EffectiveModel.Unresolved) },
    ) { modelState, inputState, effective ->
        val tabState = inputState?.let(modelState::forTab) ?: modelState
        effective.modelFor(inputState?.chatId)?.let { tabState.copy(selectedModelId = it) } ?: tabState
    }.stateIn(viewModelScope, SharingStarted.Eagerly, modelManager.modelState.value)

    val attachmentState: StateFlow<AttachmentState> = combine(
        combine(
            combine(imageAttachments, pendingImage, ::Pair),
            _fileAttachments,
            _pageContextAttachment,
            _textSelections,
            _textSelectionLimitReached,
        ) { (images, pending), files, pageContext, selections, limitReached ->
            AttachmentLists(images, pending, files, pageContext, selections, limitReached)
        },
        attachmentModelState,
        combine(limitsHandler.conversationImagesSent, limitsHandler.conversationFilesUsed) { imgSent, filesUsed -> Pair(imgSent, filesUsed) },
        isDuckAiModeFlow,
        combine(_pastedTexts, typedLength, pastedTextEnabled, ::Triple),
    ) {
            (images, pending, files, pageContext, selections, selectionLimitReached),
            modelState,
            (conversationImagesSent, conversationFilesUsed),
            isDuckAiMode,
            (pastes, typed, pasteEnabled),
        ->
        val conversationFilesSent = conversationFilesUsed.count
        val conversationFileSizeSentBytes = conversationFilesUsed.sizeBytes
        val model = modelState.models.find { it.id == modelState.selectedModelId }
        val supportsImageUpload = modelState.supportsImageUpload(duckChatInternal.isImageUploadEnabled())
        val supportedFileTypes = model?.supportedFileTypes.orEmpty()
        val imageLimits = modelState.attachmentLimits.images
        val fileLimits = modelState.attachmentLimits.files
        val currentImageCount = images.size
        val totalImages = currentImageCount + if (isDuckAiMode) conversationImagesSent else 0
        val totalFiles = files.size + if (isDuckAiMode) conversationFilesSent else 0
        val totalFileSizeBytes = files.sumOf { it.sizeBytes } + if (isDuckAiMode) conversationFileSizeSentBytes else 0L
        val promptLength = if (pasteEnabled) {
            PromptLimits.evaluate(typed, pastes, hasImage = images.isNotEmpty(), maxCharactersWithImage = imageLimits.maxInputCharsWithAttachments)
        } else {
            null
        }
        AttachmentState(
            images = images,
            pendingImage = pending,
            files = files,
            pageContext = pageContext,
            textSelections = selections,
            pastedTexts = pastes,
            promptLength = promptLength,
            promptLengthError = promptLength?.takeIf { it.isOverLimit }?.let {
                val excess = it.count - it.limit
                context.resources.getQuantityString(R.plurals.duckAiPromptTooLong, excess, excess)
            },
            textSelectionLimitError = computeTextSelectionLimitError(selectionLimitReached),
            imageLimitError = computeImageLimitError(currentImageCount, totalImages, imageLimits),
            fileLimitError = computeFileLimitError(totalFiles, fileLimits.maxPerConversation),
            fileSizeError = computeFileSizeError(files, fileLimits.maxFileSizeBytes),
            oversizedFileIds = files.filter { it.sizeBytes > fileLimits.maxFileSizeBytes }.mapTo(mutableSetOf()) { it.id },
            filePageCountError = computeFilePageCountError(files, fileLimits.maxPagesPerFile),
            tooManyPagesFileIds = files.filter { (it.pageCount ?: 0) > fileLimits.maxPagesPerFile }.mapTo(mutableSetOf()) { it.id },
            fileTotalSizeError = computeFileTotalSizeError(totalFileSizeBytes, fileLimits.maxTotalFileSizeBytes),
            supportsUpload = supportsImageUpload || supportedFileTypes.isNotEmpty(),
            supportsImageUpload = supportsImageUpload,
            supportedFileTypes = supportedFileTypes,
        )
    }.combine(_tabAttachments) { state, tabAttachments -> state.copy(tabAttachments = tabAttachments) }
        .stateIn(scope = viewModelScope, started = SharingStarted.Eagerly, initialValue = AttachmentState())

    /**
     * The merged menu shows no selection and its rows only turn a tool on; the chip turns it off. Returns
     * whether [tool] became selected, so picking the active tool again changes nothing.
     */
    fun onToolPickedFromMergedMenu(tool: Tool): Boolean {
        if (tool == selectedTool.value) return false
        duckChatPixels.fireToolSelected(tool, surface.value)
        return true
    }

    fun onAttachMenuShown() {
        duckChatPixels.fireAttachMenuShown(surface.value)
    }

    fun onAttachMenuItemSelected(item: AttachMenuItem) {
        duckChatPixels.fireAttachMenuItemSelected(item, surface.value)
    }

    fun onImagesPicked(uris: List<Uri>, source: ImageSource) {
        viewModelScope.launch {
            uris.forEach { uri ->
                val attachment = withContext(dispatchers.io()) { imageAttachmentProcessor.process(uri) }
                if (attachment == null) {
                    duckChatPixels.fireImageValidationFailed(IMAGE_VALIDATION_OTHER, surface.value)
                    return@forEach
                }
                imageAttachments.update { it + attachment }
                fireImageAcceptedOrRejectedPixel(source)
            }
        }
    }

    /**
     * Takes attachments that are already encoded (an edit of a sent message) straight into state:
     * no validation or limit accounting, because an edit can only remove attachments.
     */
    fun adopt(
        images: List<SubmittedImage>,
        files: List<SubmittedFile>,
        pastedTexts: List<String> = emptyList(),
    ) {
        viewModelScope.launch {
            // Base64 decode + bitmap decode of full attachment payloads is real work — off the
            // calling thread (typically main, via EditPromptActivity.onCreate), same as onImagesPicked.
            val adoptedImages = withContext(dispatchers.io()) {
                images.map { image ->
                    val bytes = decodeBase64(image.data)
                    // The image stays in state even when it cannot be rendered, so submitting preserves it
                    // and the user can still remove it.
                    val bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: placeholderBitmap()
                    ImageAttachment(
                        id = UUID.randomUUID().toString(),
                        bitmap = bitmap,
                        base64Data = image.data,
                        format = image.format,
                    )
                }
            }
            val adoptedFiles = withContext(dispatchers.io()) {
                files.map { file ->
                    FileAttachment(
                        id = UUID.randomUUID().toString(),
                        uri = Uri.EMPTY,
                        fileName = file.fileName,
                        mimeType = file.mimeType,
                        sizeBytes = decodeBase64(file.data)?.size?.toLong() ?: 0L,
                        base64Data = file.data,
                    )
                }
            }
            val toRecycle = imageAttachments.value
            imageAttachments.value = adoptedImages
            _fileAttachments.value = adoptedFiles
            _pastedTexts.value = pastedTexts.map { PastedText(id = UUID.randomUUID().toString(), content = it) }
            viewModelScope.launch { toRecycle.forEach { it.bitmap.recycle() } }
        }
    }

    private fun decodeBase64(data: String): ByteArray? = runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull()

    private fun placeholderBitmap(): Bitmap =
        Bitmap.createBitmap(PLACEHOLDER_BITMAP_SIZE_PX, PLACEHOLDER_BITMAP_SIZE_PX, Bitmap.Config.ARGB_8888)

    fun onFilesPicked(uris: List<Uri>, entryPoint: AttachmentEntryPoint) {
        viewModelScope.launch {
            for (uri in uris) {
                val attachment = fileAttachmentProcessor.processFile(context, uri)
                if (attachment == null) {
                    duckChatPixels.fireFileValidationFailed(FILE_VALIDATION_OTHER, surface.value, entryPoint)
                    continue
                }
                _fileAttachments.update { it + attachment }
                fireFileAcceptedOrRejectedPixel(attachment, entryPoint)
            }
        }
    }

    fun onMixedAttachmentsPicked(uris: List<Uri>, imageSource: ImageSource, entryPoint: AttachmentEntryPoint) {
        viewModelScope.launch {
            val imageUris = withContext(dispatchers.io()) {
                uris.filter { context.contentResolver.getType(it)?.startsWith("image/") == true }
            }
            val fileUris = uris - imageUris.toSet()
            imageUris.forEach { uri ->
                val attachment = withContext(dispatchers.io()) { imageAttachmentProcessor.process(uri) }
                if (attachment == null) {
                    duckChatPixels.fireImageValidationFailed(IMAGE_VALIDATION_OTHER, surface.value)
                    return@forEach
                }
                imageAttachments.update { it + attachment }
                fireImageAcceptedOrRejectedPixel(imageSource)
            }
            for (uri in fileUris) {
                val attachment = fileAttachmentProcessor.processFile(context, uri)
                if (attachment == null) {
                    duckChatPixels.fireFileValidationFailed(FILE_VALIDATION_OTHER, surface.value, entryPoint)
                    continue
                }
                _fileAttachments.update { it + attachment }
                fireFileAcceptedOrRejectedPixel(attachment, entryPoint)
            }
        }
    }

    /**
     * Fired once per picked file, after it has been added to the list. Files are always added; limit
     * violations are reflected as derived error state rather than an explicit rejection, so this is the
     * single transition point where we can attribute a reason to a freshly-picked file exactly once.
     */
    private fun fireFileAcceptedOrRejectedPixel(added: FileAttachment, entryPoint: AttachmentEntryPoint) {
        val reason = resolveFileValidationReason(added)
        if (reason != null) {
            duckChatPixels.fireFileValidationFailed(reason, surface.value, entryPoint)
        } else {
            duckChatPixels.fireFileAttached(surface.value, entryPoint)
        }
    }

    /**
     * Fired once per picked image, after it has been added to the list. Mirrors the file flow: images are
     * always added and limit violations surface as derived error state, so this is the single transition
     * point where a freshly-picked image is attributed as attached or as a validation failure exactly once.
     */
    private fun fireImageAcceptedOrRejectedPixel(source: ImageSource) {
        val reason = resolveImageValidationReason()
        if (reason != null) {
            duckChatPixels.fireImageValidationFailed(reason, surface.value)
        } else {
            duckChatPixels.fireImageAttached(source.pixelValue, surface.value)
        }
    }

    private fun resolveImageValidationReason(): String? {
        val imageLimits = modelManager.modelState.value.attachmentLimits.images
        val isDuckAiMode = isDuckAiModeFlow.value
        val currentImageCount = imageAttachments.value.size
        val totalImages = currentImageCount + if (isDuckAiMode) limitsHandler.conversationImagesSent.value else 0
        return when {
            currentImageCount > imageLimits.maxPerTurn -> IMAGE_VALIDATION_COUNT_EXCEEDED
            totalImages > imageLimits.maxPerConversation -> IMAGE_VALIDATION_COUNT_EXCEEDED
            else -> null
        }
    }

    private fun resolveFileValidationReason(added: FileAttachment): String? {
        val fileLimits = modelManager.modelState.value.attachmentLimits.files
        val isDuckAiMode = isDuckAiModeFlow.value
        val files = _fileAttachments.value
        val conversationFilesUsed = limitsHandler.conversationFilesUsed.value
        val totalFiles = files.size + if (isDuckAiMode) conversationFilesUsed.count else 0
        val totalFileSizeBytes = files.sumOf { it.sizeBytes } + if (isDuckAiMode) conversationFilesUsed.sizeBytes else 0L
        return when {
            added.sizeBytes > fileLimits.maxFileSizeBytes -> FILE_VALIDATION_SIZE_EXCEEDED
            totalFileSizeBytes > fileLimits.maxTotalFileSizeBytes -> FILE_VALIDATION_SIZE_EXCEEDED
            totalFiles > fileLimits.maxPerConversation -> FILE_VALIDATION_COUNT_EXCEEDED
            (added.pageCount ?: 0) > fileLimits.maxPagesPerFile -> FILE_VALIDATION_PAGE_COUNT_EXCEEDED
            else -> null
        }
    }

    fun removeImageAttachment(id: String, isEditMode: Boolean = false) {
        var toRecycle: Bitmap? = null
        var removed = false
        imageAttachments.update { list ->
            val match = list.find { it.id == id }
            toRecycle = match?.bitmap
            removed = match != null
            list.filter { it.id != id }
        }
        if (removed) {
            duckChatPixels.fireImageRemoved(surface.value)
            if (isEditMode) duckChatPixels.fireEditPromptImageRemoved(surface.value)
        }
        viewModelScope.launch { toRecycle?.recycle() }
    }

    fun removePendingImage() {
        pendingImageJob.cancel()
        pendingImage.value = null
    }

    fun removeFileAttachment(id: String, isEditMode: Boolean = false) {
        var removed = false
        _fileAttachments.update { list ->
            removed = list.any { it.id == id }
            list.filter { it.id != id }
        }
        if (removed) {
            duckChatPixels.fireFileRemoved(surface.value)
            if (isEditMode) duckChatPixels.fireEditPromptFileRemoved(surface.value)
        }
    }

    private data class AttachmentLists(
        val images: List<ImageAttachment>,
        val pendingImage: PendingImageAttachment?,
        val files: List<FileAttachment>,
        val pageContext: PageContextAttachment?,
        val textSelections: List<TextSelectionAttachment>,
        val textSelectionLimitReached: Boolean,
    )

    fun addAttachments(tabId: String, textSelection: String?, files: List<Uri>) {
        textSelection?.let {
            textSelectionRepository.add(tabId, it, url = "")
            bindTextSelections(tabId)
        }

        attachFromOtherApp(files, ImageSource.PHOTO_LIBRARY, AttachmentEntryPoint.SHARE)
    }

    fun onContentPasted(uris: List<Uri>): Boolean {
        if (!duckChatFeature.nativeInputPasteAttachments().isEnabled()) return false
        attachFromOtherApp(uris, ImageSource.PASTE, AttachmentEntryPoint.PASTE)
        return true
    }

    private fun attachFromOtherApp(uris: List<Uri>, imageSource: ImageSource, entryPoint: AttachmentEntryPoint) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val modelState = attachmentModelState.first { it.models.isNotEmpty() }
            val attachable = withContext(dispatchers.io()) { uris.filter { it.isAllowedSource() && it.isAttachable(modelState) } }
            if (attachable.isNotEmpty()) onMixedAttachmentsPicked(attachable, imageSource, entryPoint)
        }
    }

    /**
     * Attaches what the app stored under [token] for this chat. The source and model checks in [addAttachments] guard
     * files that other apps hand over, so they are not applied to it. When [startsNewChat], the new chat moves to the attachment's
     * model; a running chat keeps its own.
     */
    fun addPendingAttachments(tabId: String, token: String, startsNewChat: Boolean = true) {
        when (val attachment = pendingChatAttachmentsStore.take(token, browserMode)) {
            is PendingChatAttachment.Image -> loadPendingImage(tabId, attachment, startsNewChat)
            is PendingChatAttachment.Tabs -> viewModelScope.launch {
                val tabs = withContext(dispatchers.io()) { tabAttachmentResolver.attachable(attachment.tabIds, browserMode) }
                tabs.forEach {
                    if (tabAttachmentRepository.add(tabId, it)) duckChatPixels.fireTabAttached(TabAttachmentSource.TAB_MANAGER, surface.value)
                }
            }
            null -> Unit
        }
    }

    // Sending is blocked until the image arrives. A new chat switches to a model that supports images, and drops the image if there
    // is none. A running chat keeps its model and always takes the image.
    private fun loadPendingImage(tabId: String, attachment: PendingChatAttachment.Image, startsNewChat: Boolean) {
        pendingImageJob += viewModelScope.launch {
            imageAttachmentFailures.clear(tabId)
            pendingImage.value = PendingImageAttachment(id = UUID.randomUUID().toString())
            if (startsNewChat) {
                val model = attachment.model.await()
                if (model == null) {
                    pendingImage.value = null
                    return@launch
                }
                startNewChatOn(tabId, model)
            }
            val image = try {
                attachment.image.await()
            } catch (e: CancellationException) {
                // Clearing the browser mode's data cancels the download too; unless it also ended this input, the image failed.
                currentCoroutineContext().ensureActive()
                null
            }
            pendingImage.value = null
            if (image == null) {
                imageAttachmentFailures.report(tabId)
            } else {
                imageAttachments.update { it + image }
            }
        }.also { job ->
            job.invokeOnCompletion {
                attachment.image.cancel()
                attachment.model.cancel()
            }
        }
    }

    // With new chats starting on the default model, only this tab's next chat moves to the model; otherwise the user's selection does.
    private suspend fun startNewChatOn(tabId: String, model: AIChatModel) {
        if (model.id == modelManager.modelState.value.selectedModelId) return
        if (duckChatFeature.resetModelForNewChats().isEnabled()) {
            nativeInputStatePublisher.update(tabId) { it.copy(newChatModelId = model.id) }
        } else {
            modelManager.selectModel(model)
        }
    }

    // Excludes attachments from the app's providers (or file://), except Downloads.
    private fun Uri.isAllowedSource(): Boolean {
        if (scheme != ContentResolver.SCHEME_CONTENT) return false
        val authority = this.authority?.substringAfterLast('@') ?: return false
        val isDuckDuckGoProvider = context.packageManager.resolveContentProvider(authority, 0)?.packageName == context.packageName
        return !isDuckDuckGoProvider || (authority == "${context.packageName}.provider" && isInDownloads())
    }

    private fun Uri.isInDownloads(): Boolean {
        if (pathSegments.firstOrNull() != "external_files") return false
        val root = Environment.getExternalStorageDirectory()
        val downloads = File(root, Environment.DIRECTORY_DOWNLOADS)
        val file = File(root, pathSegments.drop(1).joinToString("/"))
        return runCatching { file.canonicalFile.startsWith(downloads.canonicalFile) }.getOrDefault(false)
    }

    private fun Uri.isAttachable(modelState: ModelState): Boolean {
        val type = context.contentResolver.getType(this)?.lowercase() ?: return false
        val model = modelState.models.find { it.id == modelState.selectedModelId } ?: return false
        val images = if (model.supportsImageUpload && duckChatInternal.isImageUploadEnabled()) listOf("image/*") else emptyList()
        return (model.supportedFileTypes + images).map { it.lowercase() }.any { accepted ->
            accepted == type || (accepted.endsWith("/*") && type.startsWith(accepted.removeSuffix("*")))
        }
    }

    fun bindTextSelections(tabId: String) {
        textSelectionsTabId = tabId
        textSelectionsJob?.cancel()
        textSelectionsJob = viewModelScope.launch {
            launch { textSelectionRepository.limitReached(tabId).collect { _textSelectionLimitReached.value = it } }
            textSelectionRepository.selections(tabId).collect { selections ->
                _textSelections.value = selections.map { TextSelectionAttachment(id = it.id, text = it.text) }
            }
        }
    }

    fun removeTextSelection(id: String) {
        textSelectionsTabId?.let { textSelectionRepository.remove(it, id) }
    }

    fun getTextSelectionsJson(): JSONArray? {
        val tabId = textSelectionsTabId ?: return null
        val selections = textSelectionRepository.consume(tabId)
        if (selections.isNotEmpty()) selectionJourney.onPromptSubmitted(tabId)
        return textSelectionPayloadBuilder.toJson(selections)
    }

    fun onTextInserted(text: CharSequence): Boolean {
        if (!pastedTextEnabled.value || !PromptLimits.convertsToPastedText(text)) return false
        _pastedTexts.update { it + PastedText(id = UUID.randomUUID().toString(), content = text.toString()) }
        duckChatPixels.firePastedTextAttached(surface.value)
        return true
    }

    fun onPastedTextSheetOpened() {
        duckChatPixels.firePastedTextSheetOpened(surface.value)
    }

    fun updatePastedText(id: String, content: String) {
        _pastedTexts.update { list -> list.map { if (it.id == id) it.copy(content = content) else it } }
        duckChatPixels.firePastedTextEdited(surface.value)
    }

    fun removePastedText(id: String) {
        var removed = false
        _pastedTexts.update { list ->
            removed = list.any { it.id == id }
            list.filter { it.id != id }
        }
        if (removed) duckChatPixels.firePastedTextRemoved(surface.value)
    }

    fun setTypedLength(length: Int) {
        typedLength.value = length
    }

    fun getPastedTexts(): List<PastedText> = _pastedTexts.value

    fun getPastedTextsJson(): JSONArray? {
        val pastes = _pastedTexts.value
        if (pastes.isEmpty()) return null
        return JSONArray().apply {
            pastes.forEach { put(JSONObject().put("content", it.content)) }
        }
    }

    fun bindTabAttachments(tabId: String) {
        tabAttachmentsTabId = tabId
        tabAttachmentsJob?.cancel()
        tabAttachmentsJob = viewModelScope.launch {
            tabAttachmentRepository.attachments(tabId).collect { _tabAttachments.value = it }
        }
    }

    /** Whether the attach menu offers Add Tabs: this input takes tab attachments and they are turned on. */
    fun offersTabPicker(): Boolean = tabAttachmentsTabId != null && duckChatFeature.chatTabAttachments().isEnabled()

    /**
     * What the tab picker shows, or null when this input doesn't offer it. The input's own tab is listed first. Attached tabs that
     * can't be attached any more are listed last, so they still count toward the limit and can be unticked.
     */
    suspend fun tabPickerContent(): TabPickerContent? {
        if (!offersTabPicker()) return null
        val inputTabId = tabAttachmentsTabId ?: return null
        val candidates = withContext(dispatchers.io()) { tabAttachmentResolver.attachableTabs(browserMode) }
        val attached = tabAttachmentRepository.attachments(inputTabId).value
        val candidateIds = candidates.mapTo(HashSet()) { it.tabId }
        return TabPickerContent(
            candidates = candidates.sortedByDescending { it.tabId == inputTabId } + attached.filter { it.tabId !in candidateIds },
            currentTabId = inputTabId,
            attachedTabIds = attached.mapTo(HashSet()) { it.tabId },
            limit = tabAttachmentRepository.limit(),
        )
    }

    fun onTabPickerShown() {
        duckChatPixels.fireTabPickerShown(TabPickerSource.TAB_PICKER, surface.value)
    }

    fun onTabPickerCanceled() {
        duckChatPixels.fireTabPickerCanceled(TabPickerSource.TAB_PICKER, surface.value)
    }

    /** Attaches the ticked [candidates] that weren't attached yet, and removes the attached ones that were unticked. */
    fun onTabPickerConfirmed(
        candidates: List<TabAttachment>,
        selectedTabIds: Set<String>,
    ) {
        val inputTabId = tabAttachmentsTabId ?: return
        val attachedTabIds = tabAttachmentRepository.attachments(inputTabId).value.mapTo(HashSet()) { it.tabId }
        candidates.filter { it.tabId in attachedTabIds && it.tabId !in selectedTabIds }.forEach { removeTabAttachment(it.tabId) }
        candidates.filter { it.tabId in selectedTabIds && it.tabId !in attachedTabIds }.forEach { attachTab(it, TabAttachmentSource.TAB_PICKER) }
    }

    /** @return false when the tab was refused: no input is bound, the tab is already attached or the limit is reached. */
    fun attachTab(attachment: TabAttachment, source: TabAttachmentSource): Boolean {
        val inputTabId = tabAttachmentsTabId ?: return false
        val attached = tabAttachmentRepository.add(inputTabId, attachment)
        if (attached) duckChatPixels.fireTabAttached(source, surface.value)
        return attached
    }

    fun removeTabAttachment(tabId: String) {
        val inputTabId = tabAttachmentsTabId ?: return
        val removed = tabAttachmentRepository.attachments(inputTabId).value.any { it.tabId == tabId }
        tabAttachmentRepository.remove(inputTabId, tabId)
        if (removed) duckChatPixels.fireTabRemoved(surface.value)
    }

    /**
     * Runs [send] for a prompt, after reading the pages of the attached tabs when there are any. The read suspends and the
     * hosts send from a synchronous callback, so it happens before them and [takeTabAttachmentsForPrompt] hands them the result
     * while [send] runs. With no tab attached, [send] runs straight away.
     */
    fun withTabAttachments(send: () -> Unit) {
        // The prompt is still in the input while its pages are read, so a second submit would send it twice.
        if (tabPagesJob?.isActive == true) return
        val attachments = tabAttachmentsTabId?.let { tabAttachmentRepository.consume(it) }.orEmpty()
        if (attachments.isEmpty()) return send()
        tabPagesJob = viewModelScope.launch {
            val pages = withContext(dispatchers.io()) { tabAttachmentResolver.resolve(attachments, browserMode) }
            tabSubmission = TabSubmission(TabAttachmentPayloadBuilder.toJson(pages), attachments.size)
            try {
                send()
            } finally {
                tabSubmission = null
            }
        }
    }

    fun takeTabAttachmentsForPrompt(): JSONArray? {
        val submission = tabSubmission ?: return null
        tabSubmission = null
        val submissionSurface = surface.value
        val sentCount = submission.pages?.length() ?: 0
        duckChatPixels.fireTabsSent(sentCount, submissionSurface)
        if (sentCount < submission.attachedCount) {
            val outcome = if (sentCount == 0) TabSubmissionOutcome.ALL else TabSubmissionOutcome.PARTIAL
            duckChatPixels.fireTabsSubmissionIncomplete(outcome, submissionSurface)
        }
        return submission.pages
    }

    fun setPageContext(attachment: PageContextAttachment) {
        _pageContextAttachment.value = attachment
    }

    fun removePageContext() {
        _pageContextAttachment.value = null
    }

    fun getPageContext(): PageContextAttachment? = _pageContextAttachment.value

    fun clearAttachments() {
        val toRecycle = imageAttachments.value
        imageAttachments.value = emptyList()
        _fileAttachments.value = emptyList()
        _pageContextAttachment.value = null
        _textSelections.value = emptyList()
        _pastedTexts.value = emptyList()
        tabAttachmentsTabId?.let { tabAttachmentRepository.consume(it) }
        viewModelScope.launch { toRecycle.forEach { it.bitmap.recycle() } }
    }

    /**
     * Shows [message] as the footer error for [scope], or clears it when either is null. Repeats are dropped, so a
     * state refresh does not push the limit error back over a newer error, or bring back a temporary one that expired.
     */
    fun reportLimitError(
        scope: NativeInputErrorScope?,
        message: String?,
        lifetime: NativeInputError.Lifetime = NativeInputError.Lifetime.PERSISTENT,
    ) {
        val next = if (scope != null && message != null) scope to NativeInputError(LIMIT_ERROR_KEY, message, lifetime) else null
        if (scope != null && message == null) shownTemporaryError = null
        if (next == reportedLimitError) return
        reportedLimitError?.let { (previousScope, _) -> errorStore.clear(previousScope, LIMIT_ERROR_KEY) }
        if (next != null && next != shownTemporaryError) errorStore.show(next.first, next.second)
        if (next?.second?.lifetime == NativeInputError.Lifetime.TEMPORARY) shownTemporaryError = next
        reportedLimitError = next
    }

    override fun onCleared() {
        reportLimitError(null, null)
        super.onCleared()
    }

    fun clearAttachmentsForNewChat() {
        clearAttachments()
        limitsHandler.setConversationImagesUsed(0)
        limitsHandler.setConversationFilesUsed(0, 0L)
    }

    fun getImageAttachments(): List<ImageAttachment> = imageAttachments.value

    fun getFileAttachments(): List<FileAttachment> = _fileAttachments.value

    fun getImageAttachmentsJson(): JSONArray? {
        val images = imageAttachments.value
        if (images.isEmpty()) return null
        return JSONArray().apply {
            images.forEach { attachment ->
                put(
                    JSONObject().apply {
                        put("data", attachment.base64Data)
                        put("format", attachment.format)
                    },
                )
            }
        }
    }

    fun getFileAttachmentsJson(): JSONArray? {
        val files = _fileAttachments.value
        if (files.isEmpty()) return null
        return JSONArray().apply {
            files.forEach { attachment ->
                put(
                    JSONObject().apply {
                        put("data", attachment.base64Data)
                        put("fileName", attachment.fileName)
                        put("mimeType", attachment.mimeType)
                    },
                )
            }
        }
    }

    private fun computeTextSelectionLimitError(limitReached: Boolean): String? =
        if (limitReached) {
            context.getString(R.string.duckAiTextSelectionLimitReached, TextSelectionRepository.MAX_SELECTIONS)
        } else {
            null
        }

    private fun computeImageLimitError(
        currentCount: Int,
        totalImages: Int,
        limits: ImageLimits,
    ): String? = when {
        currentCount > limits.maxPerTurn ->
            context.getString(R.string.duckChatImageAttachmentLimitPerMessage, limits.maxPerTurn)
        totalImages > limits.maxPerConversation ->
            context.getString(R.string.duckChatImageAttachmentLimitPerConversation, limits.maxPerConversation)
        else -> null
    }

    private fun computeFileLimitError(
        totalFiles: Int,
        maxPerConversation: Int,
    ): String? {
        if (totalFiles <= maxPerConversation) return null
        return context.getString(R.string.duckChatFileAttachmentLimitPerConversationError, maxPerConversation)
    }

    private fun computeFileSizeError(
        files: List<FileAttachment>,
        maxFileSizeBytes: Long,
    ): String? {
        if (files.none { it.sizeBytes > maxFileSizeBytes }) return null
        val maxFileSizeMb = (maxFileSizeBytes / (1024 * 1024)).toInt()
        return context.getString(R.string.duckChatFileAttachmentTooLargeError, maxFileSizeMb)
    }

    private fun computeFilePageCountError(
        files: List<FileAttachment>,
        maxPagesPerFile: Int,
    ): String? {
        if (files.none { (it.pageCount ?: 0) > maxPagesPerFile }) return null
        return context.getString(R.string.duckChatFileAttachmentTooManyPagesError, maxPagesPerFile)
    }

    private fun computeFileTotalSizeError(
        totalFileSizeBytes: Long,
        maxTotalFileSizeBytes: Long,
    ): String? {
        if (totalFileSizeBytes <= maxTotalFileSizeBytes) return null
        val maxTotalFileSizeMb = (maxTotalFileSizeBytes / (1024 * 1024)).toInt()
        return context.getString(R.string.duckChatFileAttachmentTotalSizeLimitExceededError, maxTotalFileSizeMb)
    }

    companion object {
        private const val PLACEHOLDER_BITMAP_SIZE_PX = 96
        private const val LIMIT_ERROR_KEY = "attachment_limit"
        private const val FILE_VALIDATION_SIZE_EXCEEDED = "size_exceeded"
        private const val FILE_VALIDATION_COUNT_EXCEEDED = "count_exceeded"
        private const val FILE_VALIDATION_PAGE_COUNT_EXCEEDED = "page_count_exceeded"
        private const val FILE_VALIDATION_OTHER = "other"
        private const val IMAGE_VALIDATION_COUNT_EXCEEDED = "count_exceeded"
        private const val IMAGE_VALIDATION_OTHER = "other"
    }
}
