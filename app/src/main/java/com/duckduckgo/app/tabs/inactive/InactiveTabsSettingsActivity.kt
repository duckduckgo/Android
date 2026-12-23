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

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivityInactiveTabsSettingsBinding
import com.duckduckgo.app.tabs.inactive.InactiveTabsSettingsViewModel.Command
import com.duckduckgo.app.tabs.inactive.InactiveTabsSettingsViewModel.ViewState
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.dialog.RadioListAlertDialogBuilder
import com.duckduckgo.common.ui.view.dialog.RadioListOption
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.getActivityParams
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(InactiveTabsSettingsScreen::class)
class InactiveTabsSettingsActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val viewModel: InactiveTabsSettingsViewModel by bindViewModel()
    private val binding: ActivityInactiveTabsSettingsBinding by viewBinding()

    private val moveOptions by lazy {
        mapOf(
            MoveThreshold.NEVER to binding.moveNeverOption,
            MoveThreshold.DAYS_7 to binding.moveAfter7DaysOption,
            MoveThreshold.DAYS_14 to binding.moveAfter14DaysOption,
            MoveThreshold.DAYS_21 to binding.moveAfter21DaysOption,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()

        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)

        configureEdgeToEdgeInsets()
        configureUiEventHandlers()
        observeViewModel()

        if (savedInstanceState == null) {
            intent.getActivityParams(InactiveTabsSettingsScreen::class.java)?.let { viewModel.onScreenOpened(it.source) }
        }
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.contentScrollView, drawBehindGestureNav = true)
    }

    private fun configureUiEventHandlers() {
        moveOptions.forEach { (threshold, option) ->
            option.setClickListener { viewModel.onMoveThresholdSelected(threshold) }
        }
        binding.closeInactiveTabsButton.setOnClickListener { viewModel.onCloseThresholdClicked() }
    }

    private fun observeViewModel() {
        viewModel.viewState
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { render(it) }
            .launchIn(lifecycleScope)

        viewModel.commands
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { command ->
                when (command) {
                    is Command.ShowCloseThresholdDialog -> showCloseThresholdDialog(command.selected)
                }
            }
            .launchIn(lifecycleScope)
    }

    private fun render(viewState: ViewState) {
        moveOptions.forEach { (threshold, option) -> option.setChecked(threshold == viewState.moveThreshold) }

        binding.closeInactiveTabsSection.isVisible = viewState.closeThreshold != null
        viewState.closeThreshold?.let { binding.closeInactiveTabsButton.setSecondaryText(getString(it.labelRes)) }
    }

    private fun showCloseThresholdDialog(selected: CloseThreshold) {
        RadioListAlertDialogBuilder(this)
            .setTitle(R.string.inactiveTabsSettingsCloseTitle)
            .setOptions(CloseThreshold.entries.map { RadioListOption(it.labelRes, isSelected = it == selected) })
            .setPositiveButton(com.duckduckgo.mobile.android.R.string.dialogSave)
            .setNegativeButton(R.string.cancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        viewModel.onCloseThresholdSaved(CloseThreshold.entries[selectedItem - 1])
                    }
                },
            )
            .show()
    }
}

@get:StringRes
val MoveThreshold.labelRes: Int
    get() = when (this) {
        MoveThreshold.NEVER -> R.string.settingsAppLinksNever
        MoveThreshold.DAYS_7 -> R.string.inactiveTabsSettingsAfter7Days
        MoveThreshold.DAYS_14 -> R.string.inactiveTabsSettingsAfter14Days
        MoveThreshold.DAYS_21 -> R.string.inactiveTabsSettingsAfter21Days
    }

@get:StringRes
val CloseThreshold.labelRes: Int
    get() = when (this) {
        CloseThreshold.NEVER -> R.string.settingsAppLinksNever
        CloseThreshold.DAYS_50 -> R.string.inactiveTabsSettingsAfter50Days
        CloseThreshold.DAYS_90 -> R.string.inactiveTabsSettingsAfter90Days
    }
