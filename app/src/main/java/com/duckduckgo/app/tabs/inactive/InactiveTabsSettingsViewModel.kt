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

package com.duckduckgo.app.tabs.inactive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.di.scopes.ActivityScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class InactiveTabsSettingsViewModel @Inject constructor(
    private val settingsStore: InactiveTabsSettingsStore,
    private val pixel: Pixel,
) : ViewModel() {

    /** @param closeThreshold null when tabs never become inactive, so there is nothing to close */
    data class ViewState(
        val moveThreshold: MoveThreshold,
        val closeThreshold: CloseThreshold?,
    )

    sealed interface Command {
        data class ShowCloseThresholdDialog(val selected: CloseThreshold) : Command
    }

    val viewState: Flow<ViewState> = combine(settingsStore.moveThreshold, settingsStore.closeThreshold) { move, close ->
        ViewState(
            moveThreshold = move,
            closeThreshold = close.takeUnless { move == MoveThreshold.NEVER },
        )
    }

    private val _commands = Channel<Command>(Channel.BUFFERED)
    val commands: Flow<Command> = _commands.receiveAsFlow()

    fun onScreenOpened(source: InactiveTabsSettingsSource) {
        pixel.fireInactiveTabs(InactiveTabsPixelName.SETTINGS_OPENED, mapOf(InactiveTabsPixelParameter.SOURCE to source.pixelValue))
    }

    fun onMoveThresholdSelected(threshold: MoveThreshold) {
        viewModelScope.launch {
            if (settingsStore.moveThreshold.firstOrNull() == threshold) return@launch
            settingsStore.setMoveThreshold(threshold)
            pixel.fireInactiveTabs(InactiveTabsPixelName.MOVE_SETTING_CHANGED, mapOf(InactiveTabsPixelParameter.VALUE to threshold.pixelValue))
        }
    }

    fun onCloseThresholdClicked() {
        viewModelScope.launch {
            settingsStore.closeThreshold.firstOrNull()?.let { _commands.send(Command.ShowCloseThresholdDialog(it)) }
        }
    }

    fun onCloseThresholdSaved(threshold: CloseThreshold) {
        viewModelScope.launch {
            if (settingsStore.closeThreshold.firstOrNull() == threshold) return@launch
            settingsStore.setCloseThreshold(threshold)
            pixel.fireInactiveTabs(InactiveTabsPixelName.CLOSE_SETTING_CHANGED, mapOf(InactiveTabsPixelParameter.VALUE to threshold.pixelValue))
        }
    }
}
