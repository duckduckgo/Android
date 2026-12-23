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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceViewModel.Command
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

data object ComposeReferenceScreenParams : ActivityParams {
    private fun readResolve(): Any = ComposeReferenceScreenParams
}

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(ComposeReferenceScreenParams::class)
class ComposeReferenceActivity : DuckDuckGoActivity() {

    private val viewModel: ComposeReferenceViewModel by bindViewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()

        setContent {
            DuckDuckGoTheme(isDarkTheme = isDarkThemeEnabled()) {
                val viewState by viewModel.viewState.collectAsStateWithLifecycle()
                ComposeReferenceScreen(
                    viewState = viewState,
                    onBackClicked = { onBackPressedDispatcher.onBackPressed() },
                    onBackWithUnsavedName = viewModel::onBackWithUnsavedName,
                    onSaveClicked = viewModel::onSaveClicked,
                    onDetailsClicked = viewModel::onDetailsClicked,
                    onDiscardConfirmed = viewModel::onDiscardConfirmed,
                    onDiscardDismissed = viewModel::onDiscardDismissed,
                    onUserMessageShown = viewModel::onUserMessageShown,
                )
            }
        }

        observeCommands()
    }

    private fun observeCommands() {
        viewModel.commands
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { command -> processCommand(command = command) }
            .launchIn(lifecycleScope)
    }

    private fun processCommand(command: Command) {
        when (command) {
            Command.Close -> finish()
            Command.ShowDetailsSheet -> showDetailsSheet()
        }
    }

    private fun showDetailsSheet() {
        val sheetIsAlreadyShown = supportFragmentManager.findFragmentByTag(ComposeReferenceSheetFragment.TAG) != null
        if (sheetIsAlreadyShown) return
        ComposeReferenceSheetFragment().show(supportFragmentManager, ComposeReferenceSheetFragment.TAG)
    }
}
