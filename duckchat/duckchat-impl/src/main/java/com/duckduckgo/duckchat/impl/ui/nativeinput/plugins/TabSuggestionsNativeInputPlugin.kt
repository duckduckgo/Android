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

package com.duckduckgo.duckchat.impl.ui.nativeinput.plugins

import android.content.Context
import android.view.View
import com.duckduckgo.codegen.annotations.ContributesActivePlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InputContext
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputHost
import com.duckduckgo.duckchat.impl.nativeinput.NativeInputPlugin
import com.duckduckgo.duckchat.impl.ui.nativeinput.views.TabSuggestionsView
import javax.inject.Inject

@ContributesActivePlugin(
    scope = AppScope::class,
    boundType = NativeInputPlugin::class,
    featureName = "pluginTabSuggestionsNativeInput",
    parentFeatureName = "pluginPointNativeInput",
)
class TabSuggestionsNativeInputPlugin @Inject constructor() : NativeInputPlugin {

    override val containerId: Int = R.id.tabSuggestionsContainer

    // The contextual sheet shows no tab chips, so it has nothing to add a picked tab to.
    override val supportedContexts: Set<InputContext> = setOf(InputContext.BROWSER, InputContext.DUCK_AI)

    override fun createView(context: Context, host: NativeInputHost): View = TabSuggestionsView(context).apply {
        this.host = host
    }
}
