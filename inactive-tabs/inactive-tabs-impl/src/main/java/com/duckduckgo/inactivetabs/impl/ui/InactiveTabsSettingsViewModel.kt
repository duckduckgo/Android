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
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.inactivetabs.impl.InactiveTabsCloseThreshold
import com.duckduckgo.inactivetabs.impl.InactiveTabsFeature
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import com.duckduckgo.inactivetabs.impl.store.InactiveTabsSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class InactiveTabsSettingsViewModel @Inject constructor(
    private val settingsStore: InactiveTabsSettingsStore,
    private val feature: InactiveTabsFeature,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : ViewModel() {

    data class ViewState(
        val threshold: InactiveTabsThreshold,
        val closeThreshold: InactiveTabsCloseThreshold,
        /** The option selected in the close dialog, which is open while this is not null. */
        val closeDialogSelection: InactiveTabsCloseThreshold? = null,
    ) {
        val isCloseSettingVisible: Boolean = threshold != InactiveTabsThreshold.NEVER
    }

    sealed interface Command {
        data object Close : Command
        data object ShowSaveFailed : Command
    }

    private val closeDialogSelection = MutableStateFlow<InactiveTabsCloseThreshold?>(null)

    /** Null until the settings are loaded. */
    val viewState: StateFlow<ViewState?> = combine(
        settingsStore.threshold,
        settingsStore.closeThreshold,
        closeDialogSelection,
        ::ViewState,
    ).stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = null)

    private val _commands = Channel<Command>(Channel.BUFFERED)
    val commands: Flow<Command> = merge(
        _commands.receiveAsFlow(),
        feature.self().enabled().filterNot { it }.map { Command.Close },
    )

    private var openCloseDialog: Job? = null

    init {
        // Never also resets the close setting, so a selection made before it no longer counts.
        settingsStore.threshold
            .filter { it == InactiveTabsThreshold.NEVER }
            .onEach { closeDialogSelection.value = null }
            .launchIn(viewModelScope)
    }

    fun onThresholdSelected(threshold: InactiveTabsThreshold) {
        openCloseDialog?.cancel()
        closeDialogSelection.value = null
        save { settingsStore.setThreshold(threshold) }
    }

    fun onCloseSettingClicked() {
        openCloseDialog?.cancel()
        openCloseDialog = viewModelScope.launch {
            // A choice that is still being stored can change what the dialog starts with, or hide the setting.
            settingsStore.hasPendingWrites.firstOrNull { !it }
            if (settingsStore.threshold.firstOrNull() == InactiveTabsThreshold.NEVER) return@launch
            closeDialogSelection.value = settingsStore.closeThreshold.firstOrNull()
        }
    }

    fun onCloseDialogOptionSelected(closeThreshold: InactiveTabsCloseThreshold) {
        closeDialogSelection.value = closeThreshold
    }

    fun onCloseDialogCancelled() {
        closeDialogSelection.value = null
    }

    fun onCloseThresholdSaved(closeThreshold: InactiveTabsCloseThreshold) {
        closeDialogSelection.value = null
        save { settingsStore.setCloseThreshold(closeThreshold) }
    }

    /** Leaving the screen must not cancel a write. Undispatched, so that writes are queued in the order the user made them. */
    private fun save(write: suspend () -> Unit) {
        if (!feature.self().isEnabled()) return
        appCoroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                write()
            } catch (e: IOException) {
                _commands.trySend(Command.ShowSaveFailed)
            }
        }
    }
}
