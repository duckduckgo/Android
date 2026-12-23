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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class ComposeReferenceViewModel @Inject constructor(
    private val repository: ComposeReferenceRepository,
    private val feature: ComposeReferenceFeature,
    private val pixel: Pixel,
    private val dispatcherProvider: DispatcherProvider,
) : ViewModel() {

    data class ViewState(
        val isLoading: Boolean = true,
        val showSavedNames: Boolean = false,
        val savedNames: List<String> = emptyList(),
        val showNameError: Boolean = false,
        val showDiscardDialog: Boolean = false,
        val userMessage: UserMessage? = null,
    )

    sealed interface UserMessage {
        data class NameSaved(val name: String) : UserMessage
    }

    sealed interface Command {
        data object Close : Command
        data object ShowDetailsSheet : Command
    }

    private val _viewState = MutableStateFlow(ViewState())
    val viewState: StateFlow<ViewState> = _viewState.asStateFlow()

    private val _commands = Channel<Command>(Channel.BUFFERED)
    val commands: Flow<Command> = _commands.receiveAsFlow()

    init {
        viewModelScope.launch(dispatcherProvider.io()) {
            val showSavedNames = feature.savedNames().isEnabled()
            val savedNames = repository.savedNames()
            _viewState.update { it.copy(isLoading = false, showSavedNames = showSavedNames, savedNames = savedNames) }
        }
    }

    fun onSaveClicked(name: String) {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            _viewState.update { it.copy(showNameError = true) }
            return
        }
        pixel.fire(pixel = ComposeReferencePixelName.NAME_SAVED)
        viewModelScope.launch(dispatcherProvider.io()) {
            repository.saveName(name = trimmedName)
            val savedNames = repository.savedNames()
            _viewState.update {
                it.copy(
                    showNameError = false,
                    savedNames = savedNames,
                    userMessage = UserMessage.NameSaved(name = trimmedName),
                )
            }
        }
    }

    fun onUserMessageShown() {
        _viewState.update { it.copy(userMessage = null) }
    }

    fun onBackWithUnsavedName() {
        _viewState.update { it.copy(showDiscardDialog = true) }
    }

    fun onDiscardDismissed() {
        _viewState.update { it.copy(showDiscardDialog = false) }
    }

    fun onDiscardConfirmed() {
        _viewState.update { it.copy(showDiscardDialog = false) }
        viewModelScope.launch { _commands.send(Command.Close) }
    }

    fun onDetailsClicked() {
        viewModelScope.launch { _commands.send(Command.ShowDetailsSheet) }
    }
}
