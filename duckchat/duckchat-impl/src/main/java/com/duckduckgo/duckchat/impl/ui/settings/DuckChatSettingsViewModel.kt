/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.duckchat.impl.ui.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.duckchat.api.DuckChatNativeSettingsNoParams
import com.duckduckgo.duckchat.api.DuckChatSettingsNoParams
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.clienttools.AiChatBrowserToolsFeature
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.metric.nativeinput.discovery.InputScreenDiscoveryFunnel
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelParameters
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.fireCountAndDaily
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings
import com.duckduckgo.duckchat.impl.store.DefaultTogglePosition
import com.duckduckgo.duckchat.impl.subscriptiononboarding.experiment.SubscriptionOnboardingExperimentMetrics
import com.duckduckgo.duckchat.impl.ui.settings.DuckChatSettingsViewModel.Command.OpenLink
import com.duckduckgo.duckchat.impl.ui.settings.DuckChatSettingsViewModel.Command.OpenLinkInNewTab
import com.duckduckgo.duckchat.impl.ui.settings.DuckChatSettingsViewModel.Command.OpenShortcutSettings
import com.duckduckgo.duckchat.impl.ui.settings.DuckChatSettingsViewModel.Command.ShowSearchAssistDialog
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.settings.api.HideAiGeneratedImages
import com.duckduckgo.settings.api.SearchAssistVisibility
import com.duckduckgo.settings.api.SerpSettingsDataProvider
import com.duckduckgo.settings.api.SettingsPageFeature
import com.duckduckgo.settings.api.observeSetting
import com.duckduckgo.settings.api.setSetting
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DuckChatSettingsViewModel @AssistedInject constructor(
    @Assisted duckChatActivityParams: GlobalActivityStarter.ActivityParams,
    private val duckChat: DuckChatInternal,
    private val pixel: Pixel,
    private val inputScreenDiscoveryFunnel: InputScreenDiscoveryFunnel,
    private val settingsPageFeature: SettingsPageFeature,
    private val duckChatPixels: DuckChatPixels,
    private val dispatcherProvider: DispatcherProvider,
    private val duckChatFeature: DuckChatFeature,
    private val serpSettingsDataProvider: SerpSettingsDataProvider,
    private val subscriptionOnboardingExperimentMetrics: SubscriptionOnboardingExperimentMetrics,
    private val browserToolsFeature: AiChatBrowserToolsFeature,
    private val duckChatFeatureRepository: DuckChatFeatureRepository,
    private val responseNotificationsUserSettings: ResponseReadyNotificationsUserSettings,
) : ViewModel() {
    private val commandChannel = Channel<Command>(capacity = 1, onBufferOverflow = DROP_OLDEST)
    val commands = commandChannel.receiveAsFlow()

    data class ViewState(
        val isDuckChatUserEnabled: Boolean = false,
        val isInputScreenEnabled: Boolean = false,
        val shouldShowShortcuts: Boolean = false,
        val shouldShowBrowserAccess: Boolean = false,
        val shouldShowInputScreenToggle: Boolean = false,
        val isSearchSectionVisible: Boolean = true,
        val isAutomaticContextVisible: Boolean = false,
        val isAutomaticContextEnabled: Boolean = false,
        val isDefaultTogglePositionVisible: Boolean = false,
        val defaultTogglePosition: DefaultTogglePosition = DefaultTogglePosition.SEARCH,
        val isNativeControlsEnabled: Boolean = false,
        val searchAssistVisibility: SearchAssistVisibility = DEFAULT_SEARCH_ASSIST_VISIBILITY,
        val hideAiGeneratedImages: HideAiGeneratedImages = HideAiGeneratedImages.OFF,
        val isUseWithoutAiActionEnabled: Boolean = true,
        val isDuckAiWebSettingsVisible: Boolean = false,
        val responseNotificationsRow: ResponseNotificationsRow = ResponseNotificationsRow.HIDDEN,
        val isResponseNotificationsEnabled: Boolean = false,
    )

    enum class ResponseNotificationsRow {
        HIDDEN,
        TOGGLE,

        /** Chat History is off, so the setting can't be turned on. Tapping the row opens the Duck.ai settings where history lives. */
        REQUIRES_HISTORY,
    }

    private data class ResponseNotificationsState(
        val isAvailable: Boolean,
        val isHistoryEnabled: Boolean,
        val isEnabled: Boolean,
    )

    private data class FeatureState(
        val isDuckChatUserEnabled: Boolean,
        val isCosmeticInputScreenEnabled: Boolean?,
        val isInputScreenEnabled: Boolean,
        val isAutomaticContextEnabled: Boolean,
        val responseNotifications: ResponseNotificationsState,
    )

    private data class FeatureVisibility(
        val isNativeControlsEnabled: Boolean,
        val isBrowserToolsEnabled: Boolean,
    )

    private val featureState =
        combine(
            duckChat.observeEnableDuckChatUserSetting(),
            duckChat.observeCosmeticInputScreenUserSettingEnabled(),
            duckChat.observeInputScreenUserSettingEnabled(),
            duckChat.observeAutomaticContextAttachmentUserSettingEnabled(),
            observeResponseNotifications(),
        ) { isDuckChatUserEnabled, cosmeticInputScreenEnabled, isInputScreenEnabled, isAutomaticPageContextEnabled, responseNotifications ->
            FeatureState(
                isDuckChatUserEnabled = isDuckChatUserEnabled,
                isCosmeticInputScreenEnabled = cosmeticInputScreenEnabled,
                isInputScreenEnabled = isInputScreenEnabled,
                isAutomaticContextEnabled = isAutomaticPageContextEnabled,
                responseNotifications = responseNotifications,
            )
        }

    private fun observeResponseNotifications() =
        // Duck.ai being turned on or off is part of the setting's availability, so it re-reads it.
        combine(
            duckChat.observeEnableDuckChatUserSetting(),
            duckChatFeatureRepository.observeAIChatHistoryEnabled(),
            responseNotificationsUserSettings.enabled,
        ) { _, isHistoryEnabled, isEnabled ->
            ResponseNotificationsState(
                isAvailable = responseNotificationsUserSettings.isAvailable(),
                isHistoryEnabled = isHistoryEnabled,
                isEnabled = isEnabled,
            )
        }.flowOn(dispatcherProvider.io())

    private val featureVisibility =
        flow {
            emit(
                FeatureVisibility(
                    isNativeControlsEnabled = duckChatFeature.aiFeaturesNativeControls().isEnabled(),
                    isBrowserToolsEnabled = browserToolsFeature.self().isEnabled(),
                ),
            )
        }.flowOn(dispatcherProvider.io())

    val viewState =
        combine(
            featureState,
            featureVisibility,
            duckChat.observeDefaultTogglePosition(),
            serpSettingsDataProvider.observeSetting(DEFAULT_SEARCH_ASSIST_VISIBILITY),
            serpSettingsDataProvider.observeSetting(HideAiGeneratedImages.OFF),
        ) { featureState, featureVisibility, defaultTogglePosition, searchAssistVisibility, hideAiGeneratedImages ->
            val isDuckChatUserEnabled = featureState.isDuckChatUserEnabled
            val isInputScreenEnabled = featureState.isCosmeticInputScreenEnabled ?: featureState.isInputScreenEnabled
            // The "Use DuckDuckGo Without AI" action turns everything off at once; once Duck.ai is off,
            // Search Assist is Never and AI-generated images are hidden, there's nothing left to do.
            val isAlreadyWithoutAi = !isDuckChatUserEnabled &&
                searchAssistVisibility == SearchAssistVisibility.NEVER &&
                hideAiGeneratedImages == HideAiGeneratedImages.ON
            ViewState(
                isDuckChatUserEnabled = isDuckChatUserEnabled,
                isInputScreenEnabled = isInputScreenEnabled,
                shouldShowShortcuts = isDuckChatUserEnabled,
                shouldShowBrowserAccess = isDuckChatUserEnabled && featureVisibility.isBrowserToolsEnabled,
                shouldShowInputScreenToggle = isDuckChatUserEnabled && duckChat.isInputScreenFeatureAvailable(),
                isSearchSectionVisible = isSearchSectionVisible(duckChatActivityParams, featureVisibility.isNativeControlsEnabled),
                isAutomaticContextEnabled = featureState.isAutomaticContextEnabled,
                isAutomaticContextVisible = isDuckChatUserEnabled && duckChatFeature.automaticContextAttachment().isEnabled(),
                isDefaultTogglePositionVisible = isDuckChatUserEnabled && isInputScreenEnabled &&
                    duckChat.isInputScreenFeatureAvailable(),
                defaultTogglePosition = defaultTogglePosition,
                isNativeControlsEnabled = featureVisibility.isNativeControlsEnabled,
                searchAssistVisibility = searchAssistVisibility,
                hideAiGeneratedImages = hideAiGeneratedImages,
                isUseWithoutAiActionEnabled = !isAlreadyWithoutAi,
                isDuckAiWebSettingsVisible = isDuckChatUserEnabled,
                responseNotificationsRow = featureState.responseNotifications.toRow(isDuckChatUserEnabled),
                isResponseNotificationsEnabled = featureState.responseNotifications.run { isHistoryEnabled && isEnabled },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ViewState())

    sealed class Command {
        data class OpenLink(
            val link: String,
            @StringRes val titleRes: Int,
        ) : Command()

        data class OpenLinkInNewTab(
            val link: String,
        ) : Command()

        data object OpenShortcutSettings : Command()

        data object OpenBrowserAccessSettings : Command()

        data object LaunchFeedback : Command()

        data class ShowDefaultTogglePositionDialog(
            val currentPosition: DefaultTogglePosition,
        ) : Command()

        data class ShowSearchAssistDialog(
            val currentVisibility: SearchAssistVisibility,
        ) : Command()

        data class ShowHideAiGeneratedImagesDialog(
            val current: HideAiGeneratedImages,
        ) : Command()

        data class OpenDuckAiWebSettings(val url: String) : Command()

        /** The switch shows what the setting reports, which may differ from what the user tapped. */
        data class ShowResponseNotificationsEnabled(val enabled: Boolean) : Command()
    }

    private fun ResponseNotificationsState.toRow(isDuckChatUserEnabled: Boolean): ResponseNotificationsRow = when {
        !isDuckChatUserEnabled || !isAvailable -> ResponseNotificationsRow.HIDDEN
        isHistoryEnabled -> ResponseNotificationsRow.TOGGLE
        else -> ResponseNotificationsRow.REQUIRES_HISTORY
    }

    // The app's notification permission may have changed in system settings while this screen was in the background.
    fun onResume() {
        viewModelScope.launch { responseNotificationsUserSettings.isEnabled() }
    }

    fun onResponseNotificationsToggled(checked: Boolean) {
        viewModelScope.launch {
            val enabled = responseNotificationsUserSettings.setEnabled(checked)
            commandChannel.send(Command.ShowResponseNotificationsEnabled(enabled))
        }
    }

    fun onDuckChatUserEnabledToggled(checked: Boolean) {
        viewModelScope.launch {
            if (checked) {
                pixel.fire(DuckChatPixelName.DUCK_CHAT_USER_ENABLED)
            } else {
                pixel.fire(DuckChatPixelName.DUCK_CHAT_USER_DISABLED)
            }
            duckChat.setEnableDuckChatUserSetting(checked)
        }
    }

    fun onUseWithoutAiClicked() {
        // Turn off Duck.ai, silence Search Assist, and hide AI-generated images in one tap.
        // The item disables itself reactively once isDuckChatUserEnabled flips to false.
        pixel.fireCountAndDaily(
            countPixel = DuckChatPixelName.AI_FEATURES_DISABLED_COUNT,
            dailyPixel = DuckChatPixelName.AI_FEATURES_DISABLED_DAILY,
        )
        viewModelScope.launch { subscriptionOnboardingExperimentMetrics.fireAiFeaturesDisabled() }
        // Only disable Duck.ai if it's currently on, so we don't fire a spurious aichat_disabled when
        // the action is reachable purely because Search Assist or Hide AI Images is still non-no-AI.
        if (viewState.value.isDuckChatUserEnabled) {
            onDuckChatUserEnabledToggled(checked = false)
        }
        onSearchAssistVisibilitySelected(SearchAssistVisibility.NEVER)
        onHideAiGeneratedImagesSelected(HideAiGeneratedImages.ON)
    }

    fun onAutomaticContextAttachmentToggled(checked: Boolean) {
        viewModelScope.launch {
            duckChat.setAutomaticPageContextUserSetting(checked)
        }
        duckChatPixels.reportContextualSettingAutomaticPageContentToggled(checked)
    }

    fun onShowDuckChatInMenuToggled(checked: Boolean) {
        viewModelScope.launch {
            if (checked) {
                pixel.fire(DuckChatPixelName.DUCK_CHAT_MENU_SETTING_ON)
            } else {
                pixel.fire(DuckChatPixelName.DUCK_CHAT_MENU_SETTING_OFF)
            }
            duckChat.setShowInBrowserMenuUserSetting(checked)
        }
    }

    fun duckChatLearnMoreClicked() {
        viewModelScope.launch {
            commandChannel.send(OpenLink(DUCK_CHAT_LEARN_MORE_LINK, R.string.duck_chat_title))
        }
    }

    fun duckChatSearchAISettingsClicked() {
        viewModelScope.launch {
            val (nativeControlsEnabled, embeddedSettingsEnabled) = withContext(dispatcherProvider.io()) {
                Pair(
                    duckChatFeature.aiFeaturesNativeControls().isEnabled(),
                    settingsPageFeature.embeddedSettingsWebView().isEnabled(),
                )
            }

            if (nativeControlsEnabled) {
                commandChannel.send(ShowSearchAssistDialog(viewState.value.searchAssistVisibility))
            } else if (embeddedSettingsEnabled) {
                commandChannel.send(
                    OpenLink(
                        link = DUCK_CHAT_SEARCH_AI_SETTINGS_LINK_EMBEDDED,
                        titleRes = R.string.duckAiSerpSettingsTitle,
                    ),
                )
            } else {
                commandChannel.send(OpenLinkInNewTab(DUCK_CHAT_SEARCH_AI_SETTINGS_LINK))
            }
            pixel.fire(DuckChatPixelName.DUCK_CHAT_SEARCH_ASSIST_SETTINGS_BUTTON_CLICKED)
        }
    }

    fun onDuckAiHideAiGeneratedImagesClicked() {
        viewModelScope.launch {
            if (duckChatFeature.aiFeaturesNativeControls().isEnabled()) {
                commandChannel.send(Command.ShowHideAiGeneratedImagesDialog(viewState.value.hideAiGeneratedImages))
            } else {
                commandChannel.send(
                    OpenLink(
                        link = DUCK_CHAT_HIDE_GENERATED_IMAGES_LINK_EMBEDDED,
                        titleRes = R.string.duckAiSerpSettingsTitle,
                    ),
                )
                // Only fires when we open the SERP settings webview; the native dialog is a different surface.
                pixel.fire(DuckChatPixelName.SERP_SETTINGS_OPEN_HIDE_AI_GENERATED_IMAGES)
            }
        }
    }

    fun onHideAiGeneratedImagesLearnMoreClicked() {
        viewModelScope.launch {
            commandChannel.send(
                OpenLink(
                    link = DUCK_CHAT_HIDE_GENERATED_IMAGES_LEARN_MORE_LINK,
                    titleRes = R.string.duckAiDialogHideAiGeneratedImagesTitle,
                ),
            )
        }
    }

    fun onHideAiGeneratedImagesSelected(option: HideAiGeneratedImages) {
        // Only report a value change; re-selecting the current option is a no-op for telemetry.
        if (option != viewState.value.hideAiGeneratedImages) {
            val (countPixel, dailyPixel) = when (option) {
                HideAiGeneratedImages.ON ->
                    DuckChatPixelName.AI_FEATURES_HIDE_IMAGES_ON_COUNT to DuckChatPixelName.AI_FEATURES_HIDE_IMAGES_ON_DAILY
                HideAiGeneratedImages.OFF ->
                    DuckChatPixelName.AI_FEATURES_HIDE_IMAGES_OFF_COUNT to DuckChatPixelName.AI_FEATURES_HIDE_IMAGES_OFF_DAILY
            }
            pixel.fireCountAndDaily(countPixel = countPixel, dailyPixel = dailyPixel)
        }
        viewModelScope.launch {
            // The SERP blob is the single source of truth, so the web reflects this on its next getNativeSettings.
            serpSettingsDataProvider.setSetting(option)
        }
    }

    fun onBrowserAccessClicked() {
        viewModelScope.launch {
            commandChannel.send(Command.OpenBrowserAccessSettings)
        }
    }

    fun onDuckAiShortcutsClicked() {
        viewModelScope.launch {
            commandChannel.send(OpenShortcutSettings)
        }
    }

    fun onDuckAiWebSettingsClicked() {
        viewModelScope.launch {
            commandChannel.send(Command.OpenDuckAiWebSettings(duckChat.getDuckChatSettingsUrl()))
        }
    }

    fun onDuckAiInputScreenWithoutAiSelected() {
        viewModelScope.launch {
            pixel.fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_ADDRESS_BAR_SETTING_OFF)
            inputScreenDiscoveryFunnel.onInputScreenDisabled()
            duckChat.setInputScreenUserSetting(enabled = false)
        }
    }

    fun onDuckAiInputScreenWithAiSelected() {
        viewModelScope.launch {
            pixel.fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_ADDRESS_BAR_SETTING_ON)
            inputScreenDiscoveryFunnel.onInputScreenEnabled()
            duckChat.setInputScreenUserSetting(enabled = true)
        }
    }

    fun onDefaultTogglePositionClicked() {
        viewModelScope.launch {
            commandChannel.send(
                Command.ShowDefaultTogglePositionDialog(
                    currentPosition = viewState.value.defaultTogglePosition,
                ),
            )
        }
    }

    fun onDefaultTogglePositionSelected(position: DefaultTogglePosition) {
        viewModelScope.launch {
            duckChat.setDefaultTogglePosition(position)
        }
        pixel.fireCountAndDaily(
            countPixel = DuckChatPixelName.DUCK_CHAT_SETTINGS_DEFAULT_TOGGLE_POSITION_CHANGED_COUNT,
            dailyPixel = DuckChatPixelName.DUCK_CHAT_SETTINGS_DEFAULT_TOGGLE_POSITION_CHANGED_DAILY,
            parameters = mapOf(DuckChatPixelParameters.DEFAULT_TOGGLE_POSITION_VALUE to position.pixelValue),
        )
    }

    fun onSearchAssistVisibilitySelected(visibility: SearchAssistVisibility) {
        // Only report a value change; re-selecting the current option is a no-op for telemetry.
        if (visibility != viewState.value.searchAssistVisibility) {
            val (countPixel, dailyPixel) = searchAssistPixelPair(visibility)
            pixel.fireCountAndDaily(countPixel = countPixel, dailyPixel = dailyPixel)
        }
        viewModelScope.launch {
            // The SERP blob is the single source of truth, so the web reflects this on its next getNativeSettings.
            serpSettingsDataProvider.setSetting(visibility)
        }
    }

    private fun searchAssistPixelPair(visibility: SearchAssistVisibility): Pair<DuckChatPixelName, DuckChatPixelName> =
        when (visibility) {
            SearchAssistVisibility.NEVER ->
                DuckChatPixelName.AI_FEATURES_SEARCH_ASSIST_NEVER_COUNT to DuckChatPixelName.AI_FEATURES_SEARCH_ASSIST_NEVER_DAILY
            SearchAssistVisibility.ON_DEMAND ->
                DuckChatPixelName.AI_FEATURES_SEARCH_ASSIST_ON_DEMAND_COUNT to DuckChatPixelName.AI_FEATURES_SEARCH_ASSIST_ON_DEMAND_DAILY
            SearchAssistVisibility.SOMETIMES ->
                DuckChatPixelName.AI_FEATURES_SEARCH_ASSIST_SOMETIMES_COUNT to DuckChatPixelName.AI_FEATURES_SEARCH_ASSIST_SOMETIMES_DAILY
            SearchAssistVisibility.OFTEN ->
                DuckChatPixelName.AI_FEATURES_SEARCH_ASSIST_OFTEN_COUNT to DuckChatPixelName.AI_FEATURES_SEARCH_ASSIST_OFTEN_DAILY
        }

    fun duckAiInputScreenShareFeedbackClicked() {
        viewModelScope.launch {
            commandChannel.send(Command.LaunchFeedback)
        }
    }

    private fun isSearchSectionVisible(
        duckChatActivityParams: GlobalActivityStarter.ActivityParams,
        isNativeControlsEnabled: Boolean,
    ): Boolean {
        // With native controls the search section is always shown, regardless of how settings were launched.
        if (isNativeControlsEnabled) return true
        return when (duckChatActivityParams) {
            is DuckChatSettingsNoParams -> true
            is DuckChatNativeSettingsNoParams -> false
            else -> throw IllegalArgumentException("Unknown params type: $duckChatActivityParams")
        }
    }

    @AssistedFactory
    interface DuckChatSettingsViewModelFactory {
        fun create(duckChatActivityParams: GlobalActivityStarter.ActivityParams): DuckChatSettingsViewModel
    }

    companion object {
        // Shown when no Search Assist value has been synced from the SERP yet.
        private val DEFAULT_SEARCH_ASSIST_VISIBILITY = SearchAssistVisibility.SOMETIMES
        const val DUCK_CHAT_LEARN_MORE_LINK = "https://duckduckgo.com/duckduckgo-help-pages/aichat/"
        const val DUCK_CHAT_SEARCH_AI_SETTINGS_LINK = "https://duckduckgo.com/settings?ko=-1#aifeatures"
        const val DUCK_CHAT_SEARCH_AI_SETTINGS_LINK_EMBEDDED =
            "https://duckduckgo.com/settings?ko=-1&embedded=1&highlight=kbe&hideduckai=1#aifeatures"
        const val DUCK_CHAT_HIDE_GENERATED_IMAGES_LINK_EMBEDDED =
            "https://duckduckgo.com/settings?ko=-1&embedded=1&highlight=kbj&hideduckai=1#aifeatures"
        const val DUCK_CHAT_HIDE_GENERATED_IMAGES_LEARN_MORE_LINK =
            "https://duckduckgo.com/duckduckgo-help-pages/results/how-to-filter-out-ai-images-in-duckduckgo-search-results"
    }
}
