/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.app.generalsettings

import android.os.Bundle
import android.view.View
import android.view.View.OnClickListener
import android.widget.CompoundButton
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivityGeneralSettingsBinding
import com.duckduckgo.app.browser.webview.SCAM_PROTECTION_LEARN_MORE_URL
import com.duckduckgo.app.generalsettings.GeneralSettingsViewModel.Command
import com.duckduckgo.app.generalsettings.GeneralSettingsViewModel.Command.LaunchInactiveTabsSettings
import com.duckduckgo.app.generalsettings.GeneralSettingsViewModel.Command.LaunchShowOnAppLaunchScreen
import com.duckduckgo.app.generalsettings.GeneralSettingsViewModel.Command.OpenMaliciousLearnMore
import com.duckduckgo.app.generalsettings.showonapplaunch.ShowOnAppLaunchScreenNoParams
import com.duckduckgo.app.generalsettings.showonapplaunch.model.ShowOnAppLaunchOption
import com.duckduckgo.app.generalsettings.showonapplaunch.model.ShowOnAppLaunchOption.LastOpenedTab
import com.duckduckgo.app.generalsettings.showonapplaunch.model.ShowOnAppLaunchOption.NewTabPage
import com.duckduckgo.app.generalsettings.showonapplaunch.model.ShowOnAppLaunchOption.SpecificPage
import com.duckduckgo.browser.api.ui.BrowserScreens.WebViewActivityWithParams
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.spans.DuckDuckGoClickableSpan
import com.duckduckgo.common.ui.view.addClickableSpan
import com.duckduckgo.common.ui.view.fadeTransitionConfig
import com.duckduckgo.common.ui.view.setEnabledOpacity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.inactivetabs.api.InactiveTabsSettingsScreen
import com.duckduckgo.inactivetabs.api.InactiveTabsState
import com.duckduckgo.navigation.api.GlobalActivityStarter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(GeneralSettingsScreenNoParams::class, screenName = "settingsGeneral")
class GeneralSettingsActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val viewModel: GeneralSettingsViewModel by bindViewModel()
    private val binding: ActivityGeneralSettingsBinding by viewBinding()

    private val autocompleteToggleListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        viewModel.onAutocompleteSettingChanged(isChecked)
    }

    private val autocompleteRecentlyVisitedSitesToggleListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        viewModel.onAutocompleteRecentlyVisitedSitesSettingChanged(isChecked)
    }

    private val maliciousSiteProtectionToggleListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        viewModel.onMaliciousSiteProtectionSettingChanged(isChecked)
    }

    private val chatSuggestionsToggleListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        viewModel.onChatSuggestionsSettingChanged(isChecked)
    }

    private val voiceSearchChangeListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        viewModel.onVoiceSearchChanged(isChecked)
    }

    private val incognitoKeyboardToggleListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        viewModel.onIncognitoKeyboardSettingChanged(isChecked)
    }

    private val showOnAppLaunchClickListener = OnClickListener {
        viewModel.onShowOnAppLaunchButtonClick()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()

        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)

        configureEdgeToEdgeInsets()

        binding.maliciousLearnMore.addClickableSpan(
            textSequence = getText(R.string.maliciousSiteSettingLearnMore),
            spans = listOf(
                "learn_more_link" to object : DuckDuckGoClickableSpan() {
                    override fun onClick(widget: View) {
                        viewModel.maliciousSiteLearnMoreClicked()
                    }
                },
            ),
        )

        configureUiEventHandlers()
        observeViewModel()
    }

    private fun configureUiEventHandlers() {
        binding.showOnAppLaunchButton.setOnClickListener(showOnAppLaunchClickListener)
        binding.moveToInactiveTabsButton.setOnClickListener { viewModel.onMoveToInactiveTabsClicked() }
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.contentScrollView, drawBehindGestureNav = true)
    }

    private fun observeViewModel() {
        viewModel.viewState
            .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
            .onEach { viewState ->
                viewState?.let {
                    binding.autocompleteToggle.quietlySetIsChecked(
                        newCheckedState = it.autoCompleteSuggestionsEnabled,
                        changeListener = autocompleteToggleListener,
                    )
                    if (it.storeHistoryEnabled) {
                        binding.autocompleteRecentlyVisitedSitesToggle.isVisible = true
                        binding.recentlyVisitedSitesDescription.isVisible = true
                        binding.autocompleteRecentlyVisitedSitesToggle.quietlySetIsChecked(
                            newCheckedState = it.autoCompleteRecentlyVisitedSitesSuggestionsUserEnabled,
                            changeListener = autocompleteRecentlyVisitedSitesToggleListener,
                        )
                        binding.autocompleteRecentlyVisitedSitesToggle.isEnabled = it.autoCompleteSuggestionsEnabled
                        binding.recentlyVisitedSitesDescription.setEnabledOpacity(it.autoCompleteSuggestionsEnabled)
                    } else {
                        binding.autocompleteRecentlyVisitedSitesToggle.isVisible = false
                        binding.recentlyVisitedSitesDescription.isVisible = false
                    }
                    binding.chatSuggestionsToggle.isVisible = it.showChatSuggestionsToggle
                    if (it.showChatSuggestionsToggle) {
                        binding.chatSuggestionsToggle.quietlySetIsChecked(
                            newCheckedState = it.chatSuggestionsEnabled,
                            changeListener = chatSuggestionsToggleListener,
                        )
                        binding.searchSuggestionsDescription.setText(R.string.privateSearchAutocompleteHintWithChatSuggestions)
                    } else {
                        binding.searchSuggestionsDescription.setText(R.string.privateSearchAutocompleteHint)
                    }

                    if (it.maliciousSiteProtectionFeatureAvailable) {
                        binding.maliciousDisabledMessage.isVisible = !it.maliciousSiteProtectionEnabled
                        binding.maliciousToggle.quietlySetIsChecked(
                            newCheckedState = it.maliciousSiteProtectionEnabled,
                            changeListener = maliciousSiteProtectionToggleListener,
                        )
                    } else {
                        binding.maliciousDisabledMessage.isVisible = false
                    }
                    binding.maliciousLearnMore.isVisible = it.maliciousSiteProtectionFeatureAvailable
                    binding.maliciousSiteDivider.isVisible = it.maliciousSiteProtectionFeatureAvailable
                    binding.maliciousSiteHeading.isVisible = it.maliciousSiteProtectionFeatureAvailable
                    binding.maliciousToggle.isVisible = it.maliciousSiteProtectionFeatureAvailable

                    if (it.showVoiceSearch) {
                        binding.voiceSearchToggle.isVisible = true
                        binding.voiceSearchDescription.isVisible = true
                        binding.voiceSearchToggle.quietlySetIsChecked(viewState.voiceSearchEnabled, voiceSearchChangeListener)
                    }

                    binding.incognitoKeyboardSection.isVisible = it.showIncognitoKeyboardSetting
                    binding.incognitoKeyboardToggle.quietlySetIsChecked(
                        newCheckedState = it.incognitoKeyboardEnabled,
                        changeListener = incognitoKeyboardToggleListener,
                    )

                    setInactiveTabsState(it.inactiveTabsState)

                    binding.showOnAppLaunchButton.isVisible = it.isShowOnAppLaunchOptionVisible
                    setShowOnAppLaunchOptionSecondaryText(viewState.showOnAppLaunchSelectedOption)
                    if (it.showNTPAfterIdleReturn) {
                        binding.showOnAppLaunchButton.setPrimaryText(resources.getText(R.string.afterInactivityOptionTitle))
                    } else {
                        binding.showOnAppLaunchButton.setPrimaryText(resources.getText(R.string.showOnAppLaunchOptionTitle))
                    }
                }
            }.launchIn(lifecycleScope)

        viewModel.commands
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)
    }

    private fun setShowOnAppLaunchOptionSecondaryText(showOnAppLaunchOption: ShowOnAppLaunchOption) {
        val optionString = when (showOnAppLaunchOption) {
            is LastOpenedTab -> getString(R.string.showOnAppLaunchOptionLastUsedTab)
            is NewTabPage -> getString(R.string.showOnAppLaunchOptionOpenNewTab)
            is SpecificPage -> showOnAppLaunchOption.url
        }
        binding.showOnAppLaunchButton.setSecondaryText(optionString)
    }

    private fun setInactiveTabsState(state: InactiveTabsState) {
        val moveAfter = when (state) {
            InactiveTabsState.Unavailable -> null
            InactiveTabsState.NeverMove -> getString(R.string.moveToInactiveTabsNever)
            is InactiveTabsState.MoveAfter -> resources.getQuantityString(R.plurals.moveToInactiveTabsAfterDays, state.days, state.days)
        }
        binding.inactiveTabsSection.isVisible = moveAfter != null
        moveAfter?.let(binding.moveToInactiveTabsButton::setSecondaryText)
    }

    private fun processCommand(command: Command) {
        when (command) {
            LaunchShowOnAppLaunchScreen -> {
                globalActivityStarter.start(this, ShowOnAppLaunchScreenNoParams, fadeTransitionConfig())
            }
            LaunchInactiveTabsSettings -> {
                globalActivityStarter.start(
                    this,
                    InactiveTabsSettingsScreen(InactiveTabsSettingsScreen.Source.GENERAL_SETTINGS),
                    fadeTransitionConfig(),
                )
            }
            OpenMaliciousLearnMore -> {
                globalActivityStarter.start(
                    this,
                    WebViewActivityWithParams(
                        url = SCAM_PROTECTION_LEARN_MORE_URL,
                        screenTitle = getString(R.string.maliciousSiteLearnMoreTitle),
                    ),
                )
            }
        }
    }
}
