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
package com.duckduckgo.duckchat.impl.responseready.optincard

import android.content.Context
import android.view.View
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Creates the card above the Duck.ai input that offers response-ready notifications. The card decides its own visibility, and its
 * slot's; the host only places it.
 */
interface ResponseReadyOptInCardRenderer {
    /**
     * Returns null while the card's kill switch is off, so the host adds nothing.
     * [context] should be the native input card's context so themed colours (e.g. Fire Tabs) apply.
     */
    suspend fun create(context: Context, tabId: String): View?
}

@ContributesBinding(AppScope::class)
class ResponseReadyOptInCardRendererImpl @Inject constructor(
    private val feature: DuckChatFeature,
    private val dispatchers: DispatcherProvider,
) : ResponseReadyOptInCardRenderer {
    override suspend fun create(context: Context, tabId: String): View? {
        val enabled = withContext(dispatchers.io()) { feature.responseReadyOptInCard().isEnabled() }
        return if (enabled) ResponseReadyOptInCardView(context).apply { this.tabId = tabId } else null
    }
}
