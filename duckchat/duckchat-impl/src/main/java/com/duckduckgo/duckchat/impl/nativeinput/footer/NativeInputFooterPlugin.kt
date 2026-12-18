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

package com.duckduckgo.duckchat.impl.nativeinput.footer

import android.content.Context
import android.view.View
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributesActivePluginPoint
import com.duckduckgo.common.utils.plugins.ActivePlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class NativeInputFooterContext(
    val isDuckAiSelected: Boolean,
    val isEditing: Boolean,
    val browserMode: BrowserMode,
    val isInputFocused: Boolean,
    val inputContext: NativeInputState.InputContext,
    /** Grows by one per Duck.ai prompt the widget submits, so footers can attribute a prompt to the message that was up. */
    val promptSubmissions: Int = 0,
    val hasUploadAttachments: Boolean = false,
    /** The tab the input is showing; null until the widget is configured. */
    val tabId: String? = null,
)

/** The Duck.ai messaging framework's message types, which decide when footers replace each other. */
enum class FooterType {
    /** Must be seen before a prompt is sent. */
    REQUIRED,

    /** Something staged can't be sent. Replaces every other footer unless a Required one blocks the composer. */
    PERSISTENT_ERROR,

    /** Something the user just tried didn't work. Shows under the Required footers and replaces the rest. */
    TEMPORARY_ERROR,

    /** About an ongoing condition. */
    INFORMATIONAL,
    ;

    val isError: Boolean get() = this == PERSISTENT_ERROR || this == TEMPORARY_ERROR
}

data class NativeInputFooterState(
    val visible: Boolean,
    val blocksComposer: Boolean = false,
    val type: FooterType = FooterType.INFORMATIONAL,
)

interface NativeInputFooter {
    val view: View
    val state: Flow<NativeInputFooterState>

    /** Called by the host when [view] actually enters or leaves the screen. */
    fun onDisplayed(displayed: Boolean) {}
}

/** What the user has staged in the input right now; footers use it to offer only compatible models. */
data class NativeInputFooterDraft(
    val hasImages: Boolean,
    val fileMimeTypes: List<String>,
    val selectedTool: String?,
)

/** Actions a footer can ask from the native input. Implemented by the native input widget. */
interface NativeInputFooterHost {
    fun draft(): NativeInputFooterDraft

    /** Selects [modelId] for the next prompt and, when a chat is active, tells the page to switch too. */
    fun selectModel(modelId: String)

    /** Tells the active Duck.ai page the user opted into the weekly allowance. No-op without a page. */
    fun startUsingWeeklyLimit()

    /** Opens the default model setting: in the Duck.ai tab's page, or in a new Duck.ai tab from the contextual sheet. */
    fun openDefaultModelSettings()

    fun openSubscriptionPurchase(origin: String)
}

/** Groups of footers of which at most one shows at a time. */
enum class FooterCategory {
    /** The usage limit, high usage and attachment privacy notices. */
    USAGE_NOTICE,
}

interface NativeInputFooterPlugin : ActivePlugin {
    val priority: Int

    /**
     * Footers in the same category are mutually exclusive: only the visible one with the highest priority shows.
     * Null, the default, means no category: the footer never excludes another and stacks with the rest.
     */
    val category: FooterCategory?
        get() = null

    fun createFooter(
        context: Context,
        hostContext: StateFlow<NativeInputFooterContext>,
        host: NativeInputFooterHost,
    ): NativeInputFooter
}

@ContributesActivePluginPoint(
    scope = AppScope::class,
    boundType = NativeInputFooterPlugin::class,
    featureName = "pluginPointNativeInputFooter",
)
private interface NativeInputFooterPluginPointTrigger
