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

package com.duckduckgo.duckchat.impl.nativeinput

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.view.View
import android.webkit.ValueCallback
import com.duckduckgo.codegen.annotations.ContributesActivePluginPoint
import com.duckduckgo.common.utils.plugins.ActivePlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InputContext
import com.duckduckgo.duckchat.impl.models.ReasoningMode

/**
 * Communication surface from a plugin back to the host widget. Plugins use it to act on the host
 * (e.g. [submit]) without coupling to the widget class directly. State that depends on the active
 * tab is observed via `NativeInputStateProvider.state` rather than reached for through the host.
 */
interface NativeInputHost {
    /** Submit the current input as a chat message; opens a new chat session if the input is empty. */
    fun submit()

    /** `true` when the input carries nothing submittable, i.e. [submit] would start an empty chat. */
    fun isInputEmpty(): Boolean

    /** The tab the widget is currently configured for, or null before it has been configured. */
    fun tabId(): String?

    /** Stop the active chat stream. Delegates to the host's [NativeInputWidget.onStopTapped] callback. */
    fun stop()

    fun showAttachmentChooser(showing: Boolean)
    fun showModelPicker(showing: Boolean)
    fun showReasoningPicker(showing: Boolean)

    /** Focus the input field and show the keyboard; without an [activity] the widget's own window is used. */
    fun focusInput(activity: Activity? = null)

    /** Focus the input field, expanding the bottom row so a plugin popup (e.g. the model picker) can anchor to it. */
    fun requestInputFocus()

    /** Clear the input field text (clear-text control). */
    fun clearInput()

    /**
     * Calls [listener] with the input text and its selection: once now, then after each text change, tap inside the field
     * and focus change. Both selection values are -1 while the field has no focus. The host keeps one listener; null clears it.
     */
    fun setInputChangedListener(listener: ((text: String, selectionStart: Int, selectionEnd: Int) -> Unit)?)

    /** Remove the input text from [start] up to, not including, [end] and leave the caret at [start]. Focus and the keyboard stay as they are. */
    fun removeInputText(start: Int, end: Int)

    /** Whether the list of open tabs for an `@` mention is showing. While it is, the input's own suggestions stay hidden. */
    fun setTabSuggestionsShowing(showing: Boolean)

    /** The send button was tapped. */
    fun onSubmitClicked()

    /** The in-field voice search microphone was tapped. */
    fun onVoiceSearchClicked()

    /** The voice chat button was tapped. */
    fun onVoiceChatClicked()

    fun attachmentChanged(hasStandaloneAttachments: Boolean, hasUploadAttachments: Boolean, limitExceeded: Boolean, supportsUpload: Boolean)

    /**
     * Plugins call this whenever the user's tool selection changes. The widget routes this into
     * `NativeInputStatePublisher.update` for the active tab; observers read [NativeInputState.selectedTool]
     * via [NativeInputStateProvider].
     */
    fun toolSelected(tool: String?)
    fun customizeResponsesClicked()

    /** The model menu opened. The host suppresses input teardown while it is up. */
    fun modelMenuShown()

    /**
     * The model menu closed. [hasPendingRecoverySelection] is false when the user dismissed it without
     * picking, which ends the FE model-change window.
     */
    fun modelMenuDismissed(hasPendingRecoverySelection: Boolean)

    /** The user picked a model during the FE model-change recovery flow. */
    fun changeModelSubmitted(modelId: String)

    /** The user picked [modelId] for the next new chat in this tab. */
    fun pickNewChatModel(modelId: String)

    /** The user picked [mode] for the next new chat in this tab. */
    fun pickNewChatReasoningMode(mode: ReasoningMode)

    /** Ask the host to run the camera capture flow; the activity owns the result plumbing. */
    fun requestCameraCapture(callback: ValueCallback<Array<Uri>>)

    /** Ask the host to run the file picker for [mimeTypes]. */
    fun requestFilePicker(callback: ValueCallback<Array<Uri>>, mimeTypes: List<String>)

    /** The user chose to ask about the current page, offered only on the contextual surface. */
    fun askAboutPage()

    /** The user removed the page-context attachment. */
    fun pageContextRemoved()

    /** True when the host is the fullscreen edit-message surface, which offers a reduced control set. */
    fun isEditSurface(): Boolean

    /**
     * True when the host is the contextual Duck.ai sheet. Asked of the host rather than read from
     * `inputContext`, because the sheet shares its per-tab state slot with the omnibar widget and that
     * slot can briefly carry BROWSER state.
     */
    fun isContextualSurface(): Boolean
}

interface NativeInputPlugin : ActivePlugin {

    val containerId: Int

    /** The input contexts this plugin renders in. Defaults to all; narrow it to skip a plugin on a surface (e.g. start-chat is not shown in the contextual sheet). */
    val supportedContexts: Set<InputContext>
        get() = InputContext.entries.toSet()

    fun createView(context: Context, host: NativeInputHost): View
}

@ContributesActivePluginPoint(
    scope = AppScope::class,
    boundType = NativeInputPlugin::class,
    featureName = "pluginPointNativeInput",
)
private interface NativeInputPluginPointTrigger
