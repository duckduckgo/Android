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

package com.duckduckgo.duckchat.impl.ui.nativeinput.views

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.text.Editable
import android.text.InputFilter
import android.text.TextUtils
import android.text.TextWatcher
import android.view.ActionMode
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewTreeObserver
import android.webkit.ValueCallback
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.OnReceiveContentListener
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.menu.applyMenuRadiusClipping
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.utils.ViewViewModelFactory
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.models.Tool
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputHost
import com.duckduckgo.duckchat.impl.nativeinput.NewChatHintCommand
import com.duckduckgo.duckchat.impl.nativeinput.NewChatHintCommands
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputErrorScope
import com.duckduckgo.duckchat.impl.pixel.AttachMenuItem
import com.duckduckgo.duckchat.impl.pixel.AttachmentEntryPoint
import com.duckduckgo.duckchat.impl.ui.AttachmentViewModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PageContextAttachment
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.PastedText
import com.duckduckgo.duckchat.impl.ui.nativeinput.file.FileAttachmentsContainerView
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@SuppressLint("ViewConstructor")
@InjectWith(ViewScope::class)
class AttachmentView(
    context: Context,
) : FrameLayout(context) {

    @Inject lateinit var viewModelFactory: ViewViewModelFactory

    @Inject lateinit var nativeInputStateProvider: NativeInputStateProvider

    @Inject lateinit var faviconManager: FaviconManager

    @Inject lateinit var newChatHintCommands: NewChatHintCommands

    var host: NativeInputHost? = null
    var isEditMode: Boolean = false

    private var viewModel: AttachmentViewModel? = null

    /** The contextual sheet is the only surface that offers page context. */
    private val isContextual: Boolean
        get() = host?.isContextualSurface() == true
    private var supportsUpload: Boolean = false
    private var nativeInputStateJob: Job? = null
    private var attachmentStateJob: Job? = null
    private var attachmentRequestJob: Job? = null
    private var mergedMenuJob: Job? = null
    private var isMergedMenu: Boolean = false
    private var visibleTools: Set<Tool> = emptySet()
    private var lastNativeInputState: NativeInputState? = null
    private var hasAttachmentsOrError: Boolean = false
    private var popupWindow: PopupWindow? = null
    private var thumbnailsLayout: LinearLayout? = null
    private var imageAttachmentsContainer: ImageAttachmentsContainerView? = null
    private var fileAttachmentsContainer: FileAttachmentsContainerView? = null
    private var pageContextContainer: PageContextAttachmentView? = null
    private var tabAttachmentsContainer: LinearLayout? = null
    private var textSelectionsContainer: TextSelectionAttachmentsContainerView? = null
    private var limitErrorView: TextView? = null
    private var footerError: String? = null
    private var footerErrorLifetime = NativeInputError.Lifetime.PERSISTENT
    private var footerErrorTabId: String? = null
    private var pastedTextsContainer: LinearLayout? = null
    private var renderedPastedTexts: List<PastedText>? = null
    private var inputField: EditText? = null
    private var inputWidget: NativeInputModeWidget? = null
    private var typedLengthWatcher: TextWatcher? = null
    private var textActionMode: ActionMode? = null
    private val textActionModeTracker = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            textActionMode = mode
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false
        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean = false
        override fun onDestroyActionMode(mode: ActionMode) {
            if (textActionMode === mode) textActionMode = null
        }
    }
    private val pasteFilter = InputFilter { source, start, end, dest, dstart, dend ->
        if (dest is Editable && acceptsPastedText() && viewModel?.onTextInserted(source.subSequence(start, end)) == true) {
            post { textActionMode?.finish() }
            ""
        } else {
            null
        }
    }
    private val pasteContentListener = OnReceiveContentListener { _, payload ->
        if (!acceptsPastedText() || !supportsUpload) return@OnReceiveContentListener payload
        val split = payload.partition { it.uri?.scheme == ContentResolver.SCHEME_CONTENT }
        val clip = split.first?.clip ?: return@OnReceiveContentListener payload
        val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        if (viewModel?.onContentPasted(uris) != true) return@OnReceiveContentListener payload
        post { textActionMode?.finish() }
        split.second
    }

    private val isDuckAiInput: Boolean
        get() = isEditMode || isContextual || lastNativeInputState?.toggleSelection == NativeInputState.ToggleSelection.DUCK_AI
    private val attachButton: ImageView = buildAttachButton()

    init {
        addView(attachButton)
        setOnClickListener { showPopupMenu() }
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()
        val owner = findViewTreeViewModelStoreOwner() ?: return
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        val vm = ViewModelProvider(owner, viewModelFactory)[AttachmentViewModel::class.java]
        viewModel = vm
        val container = rootView?.findViewById<FrameLayout>(R.id.attachmentsContainer) ?: return
        setupContainerViews(container, vm)
        bindInputField(vm)
        attachmentRequestJob?.cancel()
        attachmentRequestJob = newChatHintCommands.commandsFor { host?.tabId() }
            .onEach { command ->
                if (!isEditMode && !isContextual) openAttachment(command)
            }.launchIn(scope)
        attachmentStateJob?.cancel()
        attachmentStateJob = scope.launch {
            combine(vm.attachmentState, vm.errorFooterEnabled) { state, footerErrors -> state to footerErrors }
                .collect { (state, footerErrors) -> applyState(state, footerErrors, container) }
        }
        val editTabId = host?.takeIf { it.isEditSurface() }?.tabId()
        val nativeInputState = editTabId?.let { nativeInputStateProvider.stateForTab(it) } ?: nativeInputStateProvider.state
        nativeInputStateJob = nativeInputState
            .onEach { state ->
                lastNativeInputState = state
                updateButtonVisibility()
                updateContainerVisibility(container)
                // The tab id arrives with configure, which can come after the first attachment state.
                if (host?.tabId() != footerErrorTabId) reportFooterError()
            }
            .launchIn(scope)
        mergedMenuJob?.cancel()
        mergedMenuJob = combine(vm.isMergedMenu, vm.visibleTools) { merged, tools -> merged to tools }
            .onEach { (merged, tools) ->
                isMergedMenu = merged
                visibleTools = tools
                renderAttachButton(merged)
                updateButtonVisibility()
            }
            .launchIn(scope)
    }

    private fun bindInputField(vm: AttachmentViewModel) {
        val widget = generateSequence(parent) { it.parent }.filterIsInstance<NativeInputModeWidget>().firstOrNull() ?: return
        val field = widget.inputField
        inputWidget = widget
        inputField = field
        if (pasteFilter !in field.filters) field.filters += pasteFilter
        ViewCompat.setOnReceiveContentListener(field, arrayOf("image/*"), pasteContentListener)
        field.customInsertionActionModeCallback = textActionModeTracker
        field.customSelectionActionModeCallback = textActionModeTracker
        vm.setTypedLength(field.length())
        typedLengthWatcher?.let { field.removeTextChangedListener(it) }
        typedLengthWatcher = field.doAfterTextChanged { vm.setTypedLength(it?.length ?: 0) }
    }

    private fun acceptsPastedText(): Boolean =
        !isEditMode && isDuckAiInput && lastNativeInputState?.isChatStreaming != true && inputWidget?.isInputBlocked != true

    private fun updateButtonVisibility() {
        val show = shouldShowAttachButton(
            supportsUpload = supportsUpload,
            isContextual = isContextual,
            isEditMode = isEditMode,
            pluginControlsVisible = lastNativeInputState?.shouldShowPluginControls(isEditing = isEditMode) == true,
            hasMergedTools = isMergedMenu && visibleTools.isNotEmpty(),
            offersTabPicker = viewModel?.offersTabPicker() == true,
        )
        isVisible = show
        (parent as? View)?.isVisible = show
    }

    private fun buildAttachButton(): ImageView {
        val iconSize = context.resources.getDimensionPixelSize(R.dimen.nativeInputButtonSize)
        return ImageView(context).apply {
            layoutParams = LayoutParams(iconSize, iconSize)
            setBackgroundResource(com.duckduckgo.mobile.android.R.drawable.selectable_item_rounded_corner_background)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            scaleType = ImageView.ScaleType.CENTER
            setImageResource(R.drawable.ic_attach_16)
        }
    }

    private fun renderAttachButton(merged: Boolean) {
        attachButton.setImageResource(if (merged) R.drawable.ic_add_circle_24 else R.drawable.ic_attach_16)
        contentDescription = if (merged) context.getString(R.string.duckChatAddButtonContentDescription) else null
    }

    private fun setupContainerViews(container: FrameLayout, vm: AttachmentViewModel) {
        if (thumbnailsLayout != null) return
        // The widget creates a new attachment view each time it is attached, and the old view's row would otherwise stay
        // in the container underneath the new one.
        container.removeAllViews()

        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT,
            )
        }
        container.addView(layout)
        thumbnailsLayout = layout

        addScrollableAttachmentsRow(layout, vm)
        limitErrorView = buildLimitErrorView(layout)
    }

    private fun addScrollableAttachmentsRow(parent: LinearLayout, vm: AttachmentViewModel) {
        val scroll = HorizontalScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            isHorizontalScrollBarEnabled = false
        }
        parent.addView(scroll)

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        scroll.addView(row)

        val pageContext = PageContextAttachmentView(context)
        row.addView(pageContext)
        pageContextContainer = pageContext

        val tabs = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }
        row.addView(tabs)
        tabAttachmentsContainer = tabs

        val selections = TextSelectionAttachmentsContainerView(context).also {
            it.onAttachmentRemoved = { id -> vm.removeTextSelection(id) }
        }
        row.addView(selections)
        textSelectionsContainer = selections

        val imagesContainer = ImageAttachmentsContainerView(context).also {
            it.onAttachmentRemoved = { id -> vm.removeImageAttachment(id, isEditMode) }
            it.onPendingRemoved = { vm.removePendingImage() }
        }
        row.addView(imagesContainer)
        imageAttachmentsContainer = imagesContainer

        val filesContainer = FileAttachmentsContainerView(context).also {
            it.onAttachmentRemoved = { attachment -> vm.removeFileAttachment(attachment.id, isEditMode) }
        }
        row.addView(filesContainer)
        fileAttachmentsContainer = filesContainer

        val pastes = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(pastes)
        pastedTextsContainer = pastes
    }

    private fun buildLimitErrorView(parent: LinearLayout): TextView {
        return TextView(context).apply {
            setPadding(12.toPx(), 4.toPx(), 12.toPx(), 4.toPx())
            setTextColor(context.getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorDestructive))
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            visibility = GONE
        }.also { parent.addView(it) }
    }

    private fun applyState(
        state: AttachmentViewModel.AttachmentState,
        footerErrors: Boolean,
        container: FrameLayout,
    ) {
        val imagesView = imageAttachmentsContainer ?: return
        syncImages(imagesView, state)
        syncFiles(state, footerErrors)
        syncPageContext(state)
        syncTabAttachments(state)
        syncTextSelections(state)
        syncPastedTexts(state)
        val errorMessage = state.promptLengthError ?: effectiveLimitError(
            imageLimitError = state.imageLimitError
                ?: state.fileLimitError
                ?: state.fileSizeError
                ?: state.filePageCountError
                ?: state.fileTotalSizeError
                ?: state.textSelectionLimitError,
            isEditMode = isEditMode,
        )
        val inCardError = errorMessage.takeUnless { footerErrors }
        hasAttachmentsOrError = state.hasAttachments || inCardError != null
        updateContainerVisibility(container)
        updateLimitError(inCardError)
        footerError = errorMessage.takeIf { footerErrors }
        // A rejected selection leaves Send enabled, so it must not hide the Required rows like a persistent error does.
        footerErrorLifetime = if (errorMessage != null && errorMessage == state.textSelectionLimitError) {
            NativeInputError.Lifetime.TEMPORARY
        } else {
            NativeInputError.Lifetime.PERSISTENT
        }
        reportFooterError()
        notifyStateChanged(state)
    }

    private fun updateContainerVisibility(container: FrameLayout) {
        container.isVisible = hasAttachmentsOrError && isDuckAiInput && lastNativeInputState?.isChatStreaming != true
    }

    private fun syncImages(imagesView: ImageAttachmentsContainerView, state: AttachmentViewModel.AttachmentState) {
        val stateIds = state.images.map { it.id }.toSet()
        val containerIds = imagesView.getAttachmentIds().toSet()
        (containerIds - stateIds).forEach { id -> imagesView.removeAttachmentById(id) }
        (stateIds - containerIds).forEach { id ->
            state.images.find { it.id == id }?.let { imagesView.addAttachment(it) }
        }
        imagesView.showPending(state.pendingImage)
    }

    private fun reportFooterError() {
        footerErrorTabId = host?.tabId()
        val scope = footerErrorTabId?.let { NativeInputErrorScope(it, contextual = isContextual) }
        viewModel?.reportLimitError(scope, footerError, footerErrorLifetime)
    }

    private fun syncFiles(
        state: AttachmentViewModel.AttachmentState,
        footerErrors: Boolean,
    ) {
        val filesView = fileAttachmentsContainer ?: return
        val stateFileIds = state.files.map { it.id }.toSet()
        val containerFileIds = filesView.getAttachments().map { it.id }.toSet()
        (containerFileIds - stateFileIds).forEach { id ->
            filesView.getAttachments().find { it.id == id }?.let { filesView.removeAttachment(it) }
        }
        (stateFileIds - containerFileIds).forEach { id ->
            state.files.find { it.id == id }?.let { filesView.addAttachment(it) }
        }
        val oversized = if (isEditMode) emptySet() else state.oversizedFileIds
        val atFault = if (footerErrors && !isEditMode) oversized + state.tooManyPagesFileIds else oversized
        filesView.updateFilesAtFault(atFaultFileIds = atFault, oversizedFileIds = oversized)
    }

    private fun syncTextSelections(state: AttachmentViewModel.AttachmentState) {
        val view = textSelectionsContainer ?: return
        if (view.current() != state.textSelections) {
            val isNewAttachment = state.textSelections.size > view.current().size
            view.render(state.textSelections)
            if (isNewAttachment) showLastTextSelection()
        }
    }

    private fun syncPastedTexts(state: AttachmentViewModel.AttachmentState) {
        val container = pastedTextsContainer ?: return
        if (state.pastedTexts == renderedPastedTexts) return
        renderedPastedTexts = state.pastedTexts
        container.removeAllViews()
        state.pastedTexts.forEach { paste -> container.addView(buildPastedTextChip(container, paste)) }
    }

    private fun buildPastedTextChip(parent: LinearLayout, paste: PastedText): View =
        LayoutInflater.from(context).inflate(R.layout.view_file_attachment_item, parent, false).apply {
            findViewById<ImageView>(R.id.fileIcon).setImageResource(R.drawable.clipboard_color_24)
            findViewById<DaxTextView>(R.id.fileName).apply {
                ellipsize = TextUtils.TruncateAt.END
                text = context.getString(R.string.duckAiPastedTextChipTitle, paste.title)
            }
            findViewById<View>(R.id.fileRemove).apply {
                contentDescription = context.getString(R.string.duckAiPastedTextRemoveContentDescription)
                setOnClickListener { viewModel?.removePastedText(paste.id) }
            }
            setOnClickListener { showPastedText(paste) }
        }

    private fun showPastedText(paste: PastedText) {
        val vm = viewModel ?: return
        val onSave: ((String) -> Unit)? = if (isEditMode) null else { content -> vm.updatePastedText(paste.id, content) }
        showPastedTextSheet(context, paste, vm.attachmentState.value.promptLength, onSave)
        vm.onPastedTextSheetOpened()
    }

    private fun showLastTextSelection() {
        val container = textSelectionsContainer ?: return
        container.post {
            val chip = container.getChildAt(container.childCount - 1) ?: return@post
            chip.requestRectangleOnScreen(Rect(0, 0, chip.width, chip.height), true)
        }
    }

    private fun syncPageContext(state: AttachmentViewModel.AttachmentState) {
        val view = pageContextContainer ?: return
        val next = state.pageContext
        if (next == null) {
            view.hide()
        } else if (view.current() != next) {
            view.show(next) {
                viewModel?.removePageContext()
                host?.pageContextRemoved()
            }
            view.faviconView()?.let { faviconView ->
                viewModel?.viewModelScope?.launch {
                    faviconManager.loadToViewFromLocalWithRetry(tabId = next.tabId, url = next.url, view = faviconView)
                }
            }
        }
    }

    private fun syncTabAttachments(state: AttachmentViewModel.AttachmentState) {
        val container = tabAttachmentsContainer ?: return
        val chips = container.children.filterIsInstance<PageContextAttachmentView>().toList()
        val stateIds = state.tabAttachments.map { it.tabId }.toSet()
        val containerIds = chips.mapNotNull { it.current()?.tabId }.toSet()
        chips.filter { it.current()?.tabId !in stateIds }.forEach { container.removeView(it) }
        state.tabAttachments.filter { it.tabId !in containerIds }.forEach { tab ->
            val chip = PageContextAttachmentView(context)
            container.addView(chip)
            chip.show(PageContextAttachment(title = tab.title, url = tab.url, tabId = tab.tabId)) {
                viewModel?.removeTabAttachment(tab.tabId)
            }
            chip.faviconView()?.let { faviconView ->
                viewModel?.viewModelScope?.launch {
                    faviconManager.loadToViewFromLocalWithRetry(tabId = tab.tabId, url = tab.url, view = faviconView)
                }
            }
        }
    }

    private fun updateLimitError(errorMessage: String?) {
        limitErrorView?.text = errorMessage
        limitErrorView?.visibility = if (errorMessage != null) VISIBLE else GONE
    }

    private fun notifyStateChanged(state: AttachmentViewModel.AttachmentState) {
        supportsUpload = state.supportsUpload
        updateButtonVisibility()
        host?.attachmentChanged(
            hasStandaloneAttachments = state.hasStandaloneAttachments,
            hasUploadAttachments = state.images.isNotEmpty() || state.files.isNotEmpty(),
            // Blocks sending, like an exceeded limit, until the image is in.
            limitExceeded = state.isImageLoading || state.promptLength?.isOverLimit == true || !isEditMode && state.blocksSending,
            supportsUpload = state.supportsUpload,
        )
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        nativeInputStateJob?.cancel()
        nativeInputStateJob = null
        attachmentStateJob?.cancel()
        attachmentStateJob = null
        attachmentRequestJob?.cancel()
        attachmentRequestJob = null
        mergedMenuJob?.cancel()
        mergedMenuJob = null
        lastNativeInputState = null
        footerError = null
        footerErrorTabId = null
        viewModel?.reportLimitError(null, null)
        inputField?.let { field ->
            field.filters = field.filters.filterNot { it === pasteFilter }.toTypedArray()
            field.customInsertionActionModeCallback = null
            field.customSelectionActionModeCallback = null
            typedLengthWatcher?.let { field.removeTextChangedListener(it) }
        }
        inputField = null
        inputWidget = null
        typedLengthWatcher = null
        dismissPopup()
    }

    private fun openAttachment(request: NewChatHintCommand) {
        when (request) {
            is NewChatHintCommand.OpenDocuments -> {
                host?.showAttachmentChooser(true)
                host?.requestFilePicker(buildFilePickerCallback(AttachmentEntryPoint.NEW_CHAT_HINT), request.mimeTypes)
            }
            is NewChatHintCommand.OpenPhoto -> {
                host?.showAttachmentChooser(true)
                host?.requestFilePicker(buildImagePickerCallback(AttachmentViewModel.ImageSource.PHOTO_LIBRARY), listOf("image/*"))
            }
            is NewChatHintCommand.PickModel -> host?.pickNewChatModel(request.modelId)
            is NewChatHintCommand.CreateImage -> Unit
        }
    }

    private fun showPopupMenu() {
        val state = viewModel?.attachmentState?.value
        val supportedFileTypes = state?.supportedFileTypes.orEmpty()
        val supportsImages = state?.supportsImageUpload == true
        val showAskAboutPage = isContextual && viewModel?.getPageContext() == null
        val showAddTabs = viewModel?.offersTabPicker() == true
        val visibleToolItems = if (isMergedMenu) toolMenuItems.filter { it.tool in visibleTools } else emptyList()
        val hasAttachRows = supportsImages || supportedFileTypes.isNotEmpty() || showAskAboutPage || showAddTabs

        if (!hasAttachRows && visibleToolItems.isEmpty()) return

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val popup = PopupWindow(
            ScrollView(context).apply {
                addView(container)
                setBackgroundResource(com.duckduckgo.mobile.android.R.drawable.popup_menu_bg)
                applyMenuRadiusClipping()
                isVerticalScrollBarEnabled = false
            },
            resources.getDimensionPixelSize(R.dimen.nativeInputMenuWidth),
            LayoutParams.WRAP_CONTENT,
            false,
        ).apply {
            elevation = resources.getDimension(R.dimen.modelPickerMenuElevation)
            isOutsideTouchable = true
            setOnDismissListener { popupWindow = null }
        }

        if (supportsImages) {
            addMenuItem(
                container = container,
                iconRes = com.duckduckgo.mobile.android.R.drawable.ic_camera_24,
                titleRes = R.string.attachmentTakePhoto,
            ) {
                viewModel?.onAttachMenuItemSelected(AttachMenuItem.CAMERA)
                popup.dismiss()
                host?.showAttachmentChooser(true)
                host?.requestCameraCapture(buildImagePickerCallback(AttachmentViewModel.ImageSource.CAMERA))
            }

            addMenuItem(
                container = container,
                iconRes = com.duckduckgo.mobile.android.R.drawable.ic_image_24,
                titleRes = if (isMergedMenu) R.string.attachmentAddImages else R.string.attachmentAttachPhoto,
            ) {
                viewModel?.onAttachMenuItemSelected(AttachMenuItem.PHOTO_LIBRARY)
                popup.dismiss()
                host?.showAttachmentChooser(true)
                host?.requestFilePicker(buildImagePickerCallback(AttachmentViewModel.ImageSource.PHOTO_LIBRARY), listOf("image/*"))
            }
        }

        if (supportedFileTypes.isNotEmpty()) {
            addMenuItem(
                container = container,
                iconRes = R.drawable.ic_folder_24,
                titleRes = if (isMergedMenu) R.string.attachmentAddFiles else R.string.attachmentAttachFile,
            ) {
                viewModel?.onAttachMenuItemSelected(AttachMenuItem.FILE_PICKER)
                popup.dismiss()
                host?.showAttachmentChooser(true)
                host?.requestFilePicker(buildFilePickerCallback(AttachmentEntryPoint.ATTACHMENT_MENU), supportedFileTypes)
            }
        }

        if (showAskAboutPage) {
            addMenuItem(
                container = container,
                iconRes = R.drawable.ic_page_content_attach_24,
                titleRes = R.string.duckChatContextualAskAboutPage,
            ) {
                viewModel?.onAttachMenuItemSelected(AttachMenuItem.PAGE)
                popup.dismiss()
                host?.askAboutPage()
            }
        }

        if (showAddTabs) {
            addMenuItem(
                container = container,
                iconRes = com.duckduckgo.mobile.android.R.drawable.ic_tabs_24,
                titleRes = R.string.duckAiAttachAddTabs,
            ) {
                viewModel?.onAttachMenuItemSelected(AttachMenuItem.TAB_PICKER)
                popup.dismiss()
                openTabPicker()
            }
        }

        if (visibleToolItems.isNotEmpty()) {
            if (hasAttachRows) {
                container.addView(LayoutInflater.from(context).inflate(R.layout.view_options_menu_divider, container, false))
            }
            visibleToolItems.forEach { item ->
                addMenuItem(container = container, iconRes = item.iconRes, titleRes = item.titleRes) {
                    popup.dismiss()
                    if (viewModel?.onToolPickedFromMergedMenu(item.tool) == true) host?.toolSelected(item.tool.rawValue)
                }
            }
        }

        popupWindow = popup
        showAtPosition(popup)
        viewModel?.onAttachMenuShown()
    }

    private fun openTabPicker() {
        val vm = viewModel ?: return
        vm.viewModelScope.launch {
            val content = vm.tabPickerContent() ?: return@launch
            if (!isAttachedToWindow) return@launch
            showTabPickerSheet(
                context = context,
                content = content,
                faviconManager = faviconManager,
                onConfirm = { selectedTabIds -> vm.onTabPickerConfirmed(content.candidates, selectedTabIds) },
                onCancel = vm::onTabPickerCanceled,
            )
            vm.onTabPickerShown()
        }
    }

    private fun addMenuItem(container: LinearLayout, iconRes: Int, titleRes: Int, onClick: () -> Unit) {
        val row = LayoutInflater.from(context).inflate(R.layout.view_options_menu_item, container, false)
        row.minimumHeight = resources.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.popupMenuItemHeight)
        row.findViewById<ImageView>(R.id.optionsMenuItemIcon).setImageResource(iconRes)
        row.findViewById<DaxTextView>(R.id.optionsMenuItemTitle).setText(titleRes)
        row.findViewById<DaxTextView>(R.id.optionsMenuItemSubtitle).visibility = GONE
        row.findViewById<ImageView>(R.id.optionsMenuItemTrailingIcon).visibility = GONE
        row.setOnClickListener { onClick() }
        container.addView(row)
    }

    private fun showAtPosition(popup: PopupWindow) {
        val button = getChildAt(0) ?: this
        val loc = IntArray(2).also { button.getLocationOnScreen(it) }
        val y = resources.displayMetrics.heightPixels - loc[1] + resources.getDimensionPixelSize(com.duckduckgo.mobile.android.R.dimen.keyline_1)
        popup.showAtLocation(rootView, Gravity.BOTTOM or Gravity.START, loc[0], y)
    }

    private fun dismissPopup() {
        popupWindow?.let {
            it.setOnDismissListener(null)
            if (it.isShowing) it.dismiss()
        }
        popupWindow = null
    }

    private fun buildImagePickerCallback(source: AttachmentViewModel.ImageSource): ValueCallback<Array<Uri>> = ValueCallback { uris ->
        val list = uris?.toList()
        if (!list.isNullOrEmpty()) viewModel?.onImagesPicked(list, source)
        restoreInputFocus()
    }

    private fun buildFilePickerCallback(entryPoint: AttachmentEntryPoint): ValueCallback<Array<Uri>> = ValueCallback { uris ->
        val list = uris?.toList()
        if (!list.isNullOrEmpty()) viewModel?.onFilesPicked(list, entryPoint)
        restoreInputFocus()
    }

    private fun restoreInputFocus() {
        val restore = {
            if (resources.configuration.keyboard == Configuration.KEYBOARD_NOKEYS) host?.focusInput() else host?.requestInputFocus()
        }
        if (hasWindowFocus()) {
            restore()
            return
        }
        // Picker results arrive before the window regains focus, and the IME ignores show requests from a view
        // it is not serving yet. Posting from the focus callback lets the IME attach to the window first.
        viewTreeObserver.addOnWindowFocusChangeListener(
            object : ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (!hasFocus) return
                    viewTreeObserver.removeOnWindowFocusChangeListener(this)
                    post { restore() }
                }
            },
        )
    }
}

internal fun shouldShowAttachButton(
    supportsUpload: Boolean,
    isContextual: Boolean,
    isEditMode: Boolean,
    pluginControlsVisible: Boolean,
    hasMergedTools: Boolean = false,
    offersTabPicker: Boolean = false,
): Boolean = !isEditMode && (supportsUpload || isContextual || hasMergedTools || offersTabPicker) && pluginControlsVisible

/**
 * Adopted attachments are counted against the conversation limits, so an edit of a message already at
 * the limit would show an error the user cannot act on. Editing only ever removes, so drop the errors.
 */
internal fun effectiveLimitError(
    imageLimitError: String?,
    isEditMode: Boolean,
): String? = if (isEditMode) null else imageLimitError
