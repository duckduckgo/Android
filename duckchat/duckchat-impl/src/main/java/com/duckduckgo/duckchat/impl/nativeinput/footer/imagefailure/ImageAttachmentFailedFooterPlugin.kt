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

package com.duckduckgo.duckchat.impl.nativeinput.footer.imagefailure

import android.content.Context
import com.duckduckgo.codegen.annotations.ContributesActivePlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.nativeinput.footer.FooterType
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooter
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterContext
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterHost
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterPlugin
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

@ContributesActivePlugin(
    scope = AppScope::class,
    boundType = NativeInputFooterPlugin::class,
    featureName = "pluginImageAttachmentFailedNativeInputFooter",
    parentFeatureName = "pluginPointNativeInputFooter",
)
class ImageAttachmentFailedFooterPlugin @Inject constructor(
    private val failures: ImageAttachmentFailures,
) : NativeInputFooterPlugin {

    override val priority: Int = 40

    override fun createFooter(
        context: Context,
        hostContext: StateFlow<NativeInputFooterContext>,
        host: NativeInputFooterHost,
    ): NativeInputFooter {
        val footerView = ImageAttachmentFailedFooterView(context)
        var promptSubmissions = hostContext.value.promptSubmissions

        footerView.render { hostContext.value.tabId?.let(failures::clear) }

        val state = combine(hostContext, failures.tabIds) { footerContext, failedTabIds ->
            val tabId = footerContext.tabId
            if (footerContext.promptSubmissions != promptSubmissions) {
                promptSubmissions = footerContext.promptSubmissions
                tabId?.let(failures::clear)
                return@combine NativeInputFooterState(visible = false, type = FooterType.TEMPORARY_ERROR)
            }
            NativeInputFooterState(
                visible = tabId in failedTabIds && footerContext.isDuckAiSelected && !footerContext.isEditing,
                type = FooterType.TEMPORARY_ERROR,
            )
        }.distinctUntilChanged()

        return object : NativeInputFooter {
            override val view: ImageAttachmentFailedFooterView = footerView
            override val state: Flow<NativeInputFooterState> = state
        }
    }
}
