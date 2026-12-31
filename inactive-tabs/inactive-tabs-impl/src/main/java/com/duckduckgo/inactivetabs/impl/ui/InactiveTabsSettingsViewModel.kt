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

package com.duckduckgo.inactivetabs.impl.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.inactivetabs.impl.InactiveTabsCloseThreshold
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsSettingsStore
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class InactiveTabsSettingsViewModel @Inject constructor(
    private val settingsStore: InactiveTabsSettingsStore,
) : ViewModel() {

    data class ViewState(
        val threshold: InactiveTabsThreshold,
        val closeThreshold: InactiveTabsCloseThreshold,
    ) {
        val isCloseSettingVisible: Boolean = threshold != InactiveTabsThreshold.NEVER
    }

    sealed interface Command {
        data class ShowCloseThresholdDialog(val selected: InactiveTabsCloseThreshold) : Command
    }

    /** Null until the settings are loaded. */
    val viewState: StateFlow<ViewState?> = combine(settingsStore.threshold, settingsStore.closeThreshold, ::ViewState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = null)

    private val _commands = Channel<Command>(Channel.BUFFERED)
    val commands: Flow<Command> = _commands.receiveAsFlow()

    fun onThresholdSelected(threshold: InactiveTabsThreshold) {
        viewModelScope.launch { settingsStore.setThreshold(threshold) }
    }

    fun onCloseSettingClicked() {
        val selected = viewState.value?.closeThreshold ?: return
        viewModelScope.launch { _commands.send(Command.ShowCloseThresholdDialog(selected)) }
    }

    fun onCloseThresholdSaved(closeThreshold: InactiveTabsCloseThreshold) {
        viewModelScope.launch { settingsStore.setCloseThreshold(closeThreshold) }
    }
}
