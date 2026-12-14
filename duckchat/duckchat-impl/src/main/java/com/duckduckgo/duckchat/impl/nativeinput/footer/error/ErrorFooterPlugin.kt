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

package com.duckduckgo.duckchat.impl.nativeinput.footer.error

import android.content.Context
import com.duckduckgo.codegen.annotations.ContributesActivePlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.nativeinput.footer.FooterType
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooter
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterContext
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterHost
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterPlugin
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

@ContributesActivePlugin(
    scope = AppScope::class,
    boundType = NativeInputFooterPlugin::class,
    featureName = "pluginErrorNativeInputFooter",
    parentFeatureName = "pluginPointNativeInputFooter",
)
class ErrorFooterPlugin @Inject constructor(
    private val duckChatFeature: DuckChatFeature,
    private val store: NativeInputErrorStore,
) : NativeInputFooterPlugin {

    // Below every Required footer, so a temporary error stacks under them.
    override val priority: Int = 80

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun createFooter(
        context: Context,
        hostContext: StateFlow<NativeInputFooterContext>,
        host: NativeInputFooterHost,
    ): NativeInputFooter {
        val footerView = ErrorFooterView(context)

        val error = hostContext.map { it.errorScope() }
            .distinctUntilChanged()
            .flatMapLatest { scope -> if (scope == null) flowOf(null) else store.shown(scope) }

        val state = combine(
            duckChatFeature.nativeInputErrorFooter().enabled(),
            hostContext.map { it.isDuckAiSelected && !it.isEditing }.distinctUntilChanged(),
            error,
        ) { enabled, showsFooters, shown -> shown.takeIf { enabled && showsFooters } }
            .distinctUntilChanged()
            .onEach { shown -> shown?.let { footerView.render(it.message) } }
            .map { shown ->
                NativeInputFooterState(
                    visible = shown != null,
                    type = when (shown?.lifetime) {
                        NativeInputError.Lifetime.TEMPORARY -> FooterType.TEMPORARY_ERROR
                        else -> FooterType.PERSISTENT_ERROR
                    },
                )
            }
            .distinctUntilChanged()

        return object : NativeInputFooter {
            override val view: ErrorFooterView = footerView
            override val state: Flow<NativeInputFooterState> = state
        }
    }

    private fun NativeInputFooterContext.errorScope(): NativeInputErrorScope? =
        tabId?.let { NativeInputErrorScope(it, contextual = inputContext == NativeInputState.InputContext.DUCK_AI_CONTEXTUAL) }
}
