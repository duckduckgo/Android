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

package com.duckduckgo.app.dev.settings.compose

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams

data object ComposeReferenceLazyListScreenParams : ActivityParams {
    private fun readResolve(): Any = ComposeReferenceLazyListScreenParams
}

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(ComposeReferenceLazyListScreenParams::class)
class ComposeReferenceLazyListActivity : DuckDuckGoActivity() {

    private val viewModel: ComposeReferenceLazyListViewModel by bindViewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()

        setContent {
            DuckDuckGoTheme(isDarkTheme = isDarkThemeEnabled()) {
                val viewState by viewModel.viewState.collectAsStateWithLifecycle()
                ComposeReferenceLazyListScreen(
                    viewState = viewState,
                    onBackClicked = { onBackPressedDispatcher.onBackPressed() },
                )
            }
        }
    }
}
