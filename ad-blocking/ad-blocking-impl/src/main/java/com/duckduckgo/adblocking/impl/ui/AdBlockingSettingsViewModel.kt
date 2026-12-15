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

package com.duckduckgo.adblocking.impl.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.adblocking.api.duckplayer.PrivatePlayerMode
import com.duckduckgo.adblocking.api.duckplayer.PrivatePlayerMode.AlwaysAsk
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_DISABLED_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_DISABLED_DAILY
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_ENABLED_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_ENABLED_DAILY
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SETTINGS_OPENED_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_SETTINGS_OPENED_DAILY
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.SEGMENT_SKIP_SETTINGS_CLICKED_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.SEGMENT_SKIP_SETTINGS_CLICKED_DAILY
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.SEGMENT_SKIP_SETTINGS_UPDATED_COUNT
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.SEGMENT_SKIP_SETTINGS_UPDATED_DAILY
import com.duckduckgo.adblocking.impl.AdBlockingSettingsRepository
import com.duckduckgo.adblocking.impl.domain.AdBlockingState
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.adblocking.impl.duckplayer.DuckPlayerSettingsPlacement
import com.duckduckgo.adblocking.impl.duckplayer.DuckPlayerSettingsPlacementProvider
import com.duckduckgo.adblocking.impl.remoteconfig.AdBlockingExtensionFeature
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkip
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipFeature
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipMode
import com.duckduckgo.adblocking.impl.store.AdBlockingSessionStore
import com.duckduckgo.adblocking.impl.ui.AdBlockingSettingsViewModel.Command.OpenDuckPlayerSettings
import com.duckduckgo.adblocking.impl.ui.AdBlockingSettingsViewModel.Command.OpenLearnMore
import com.duckduckgo.adblocking.impl.ui.AdBlockingSettingsViewModel.Command.ShowSegmentSkipModeDialog
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.di.scopes.ActivityScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted.Companion.WhileSubscribed
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class AdBlockingSettingsViewModel @Inject constructor(
    statusChecker: AdBlockingStatusChecker,
    feature: AdBlockingExtensionFeature,
    private val repository: AdBlockingSettingsRepository,
    private val sessionStore: AdBlockingSessionStore,
    private val pixel: Pixel,
    duckPlayer: DuckPlayer,
    duckPlayerSettingsPlacementProvider: DuckPlayerSettingsPlacementProvider,
    segmentSkipFeature: SegmentSkipFeature,
    private val segmentSkip: SegmentSkip,
) : ViewModel() {

    init {
        pixel.fire(AD_BLOCKING_SETTINGS_OPENED_DAILY, type = Pixel.PixelType.Daily())
        pixel.fire(AD_BLOCKING_SETTINGS_OPENED_COUNT)
    }

    data class ViewState(
        val isEnabled: Boolean = false,
        val disabledUntilRelaunch: Boolean = false,
        val showConsentDescription: Boolean? = null,
        val duckPlayerMode: PrivatePlayerMode = AlwaysAsk,
        val isContingencyMode: Boolean = false,
        val duckPlayerSection: DuckPlayerSection = DuckPlayerSection.None,
        val segmentSkipMode: SegmentSkipMode? = null,
        val showSegmentSkipConsent: Boolean = false,
    )

    sealed interface DuckPlayerSection {
        data object Entry : DuckPlayerSection
        data object Link : DuckPlayerSection
        data object None : DuckPlayerSection
    }

    sealed class Command {
        data class OpenLearnMore(val url: String) : Command()
        data object OpenDuckPlayerSettings : Command()
        data class ShowSegmentSkipModeDialog(val mode: SegmentSkipMode) : Command()
    }

    private val segmentSkipModeFlow: Flow<Pair<SegmentSkipMode?, Boolean>> = combine(
        segmentSkipFeature.mvpEnabled().enabled(),
        segmentSkipFeature.softLaunchEnabled().enabled(),
        segmentSkip.modeFlow(),
        segmentSkip.consentFlow(),
    ) { mvpEnabled, softLaunchEnabled, mode, consent ->
        val showConsent = consent || (!mvpEnabled && softLaunchEnabled && mode == SegmentSkipMode.OFF)
        mode.takeIf { mvpEnabled || softLaunchEnabled } to showConsent
    }

    val viewState: StateFlow<ViewState> = combine(
        statusChecker.observeState(),
        duckPlayer.observeUserPreferences(),
        feature.enableContingencyMode().enabled(),
        duckPlayerSettingsPlacementProvider.placementFlow(),
        segmentSkipModeFlow,
    ) { state, duckPlayerPreferences, contingencyModeOn, duckPlayerSettingsPlacement, segmentSkipMode ->
        ViewState(
            isEnabled = state is AdBlockingState.Enabled,
            disabledUntilRelaunch = state is AdBlockingState.Disabled.UntilRelaunch,
            showConsentDescription = state !is AdBlockingState.Enabled.Default &&
                state !is AdBlockingState.Enabled.WithoutPixelConsent,
            isContingencyMode = contingencyModeOn,
            duckPlayerMode = duckPlayerPreferences.privatePlayerMode,
            duckPlayerSection = when (duckPlayerSettingsPlacement) {
                DuckPlayerSettingsPlacement.InAdBlocking -> DuckPlayerSection.Entry
                DuckPlayerSettingsPlacement.Standalone -> DuckPlayerSection.Link
                DuckPlayerSettingsPlacement.Hidden -> DuckPlayerSection.None
            },
            segmentSkipMode = segmentSkipMode.first,
            showSegmentSkipConsent = segmentSkipMode.second,
        )
    }
        .stateIn(
            viewModelScope,
            started = WhileSubscribed(),
            initialValue = ViewState(),
        )

    private val commandChannel =
        Channel<Command>(capacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val commands: Flow<Command> = commandChannel.receiveAsFlow()

    fun onBlockAdsToggled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                repository.enable(withPixelConsent = true)
                pixel.fire(AD_BLOCKING_ENABLED_DAILY, type = Pixel.PixelType.Daily())
                pixel.fire(AD_BLOCKING_ENABLED_COUNT)
            } else {
                repository.disable()
                pixel.fire(AD_BLOCKING_DISABLED_DAILY, type = Pixel.PixelType.Daily())
                pixel.fire(AD_BLOCKING_DISABLED_COUNT)
            }
            sessionStore.clear()
        }
    }

    fun onLearnMoreClicked() {
        viewModelScope.launch {
            commandChannel.send(OpenLearnMore(LEARN_MORE_URL))
        }
    }

    fun onInterferenceLearnMoreClicked() {
        viewModelScope.launch {
            commandChannel.send(OpenLearnMore(INTERFERENCE_LEARN_MORE_URL))
        }
    }

    fun onSegmentSkipLearnMoreClicked() {
        viewModelScope.launch {
            commandChannel.send(OpenLearnMore(SEGMENT_SKIP_LEARN_MORE_URL))
        }
    }

    fun onDuckPlayerClicked() {
        viewModelScope.launch {
            commandChannel.send(OpenDuckPlayerSettings)
        }
    }

    fun onSegmentSkipModeClicked() {
        pixel.fire(SEGMENT_SKIP_SETTINGS_CLICKED_DAILY, type = Pixel.PixelType.Daily())
        pixel.fire(SEGMENT_SKIP_SETTINGS_CLICKED_COUNT)
        viewModelScope.launch {
            val mode = segmentSkip.modeFlow().firstOrNull() ?: return@launch
            commandChannel.send(ShowSegmentSkipModeDialog(mode))
        }
    }

    fun onSegmentSkipModeDialogSaved(selectedMode: SegmentSkipMode, userConsent: Boolean) {
        onSegmentSkipModeSelected(selectedMode, userConsent)
    }

    fun onSegmentSkipModeSelected(mode: SegmentSkipMode, userConsent: Boolean = false) {
        viewModelScope.launch {
            val changed = try {
                segmentSkip.setMode(mode, userConsent)
            } catch (e: IOException) {
                return@launch
            }
            if (changed) {
                val parameters = mapOf("segment_skip_status" to mode.pixelValue)
                pixel.fire(SEGMENT_SKIP_SETTINGS_UPDATED_DAILY, parameters = parameters, type = Pixel.PixelType.Daily())
                pixel.fire(SEGMENT_SKIP_SETTINGS_UPDATED_COUNT, parameters = parameters)
            }
        }
    }

    private companion object {
        const val LEARN_MORE_URL = "https://duckduckgo.com/duckduckgo-help-pages/ad-blocking"
        const val INTERFERENCE_LEARN_MORE_URL = "https://duckduckgo.com/duckduckgo-help-pages/privacy/detecting-ad-blocking-interference-anonymously"
        const val SEGMENT_SKIP_LEARN_MORE_URL = "$INTERFERENCE_LEARN_MORE_URL#sponsored-content"
    }
}
