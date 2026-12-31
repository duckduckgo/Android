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

import android.os.Bundle
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.dialog.DaxAlertDialog
import com.duckduckgo.common.ui.view.dialog.RadioListAlertDialogBuilder
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.inactivetabs.api.InactiveTabsSettingsScreen
import com.duckduckgo.inactivetabs.impl.InactiveTabsCloseThreshold
import com.duckduckgo.inactivetabs.impl.InactiveTabsThreshold
import com.duckduckgo.inactivetabs.impl.R
import com.duckduckgo.inactivetabs.impl.databinding.ActivityInactiveTabsSettingsBinding
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsSettingsViewModel.Command
import com.duckduckgo.inactivetabs.impl.ui.InactiveTabsSettingsViewModel.ViewState
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(InactiveTabsSettingsScreen::class)
class InactiveTabsSettingsActivity : DuckDuckGoActivity() {

    @Inject lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val viewModel: InactiveTabsSettingsViewModel by bindViewModel()

    private val binding: ActivityInactiveTabsSettingsBinding by viewBinding()

    private var closeDialog: DaxAlertDialog? = null

    private val thresholdItems by lazy {
        mapOf(
            InactiveTabsThreshold.NEVER to binding.moveNeverItem,
            InactiveTabsThreshold.SEVEN_DAYS to binding.moveAfterSevenDaysItem,
            InactiveTabsThreshold.FOURTEEN_DAYS to binding.moveAfterFourteenDaysItem,
            InactiveTabsThreshold.TWENTY_ONE_DAYS to binding.moveAfterTwentyOneDaysItem,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)
        configureInsets()

        thresholdItems.forEach { (threshold, item) ->
            item.setPrimaryText(thresholdLabel(threshold.days))
            item.setClickListener { viewModel.onThresholdSelected(threshold) }
        }
        binding.closeInactiveTabsItem.setClickListener { viewModel.onCloseSettingClicked() }

        observeViewModel()
    }

    override fun onDestroy() {
        dismissCloseDialog()
        super.onDestroy()
    }

    private fun configureInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.contentScrollView, drawBehindGestureNav = true)
    }

    private fun observeViewModel() {
        // All radio buttons share one view id, so when the activity is recreated Android restores the same checked state to every one.
        // That happens after onStart, so rendering waits for RESUMED to correct it.
        viewModel.viewState
            .filterNotNull()
            .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
            .onEach(::render)
            .launchIn(lifecycleScope)

        viewModel.commands
            .flowWithLifecycle(lifecycle)
            .onEach(::processCommand)
            .launchIn(lifecycleScope)
    }

    private fun render(state: ViewState) {
        thresholdItems.forEach { (threshold, item) -> item.setChecked(threshold == state.threshold) }
        binding.closeInactiveTabsItem.isVisible = state.isCloseSettingVisible
        binding.closeInactiveTabsDescription.isVisible = state.isCloseSettingVisible
        binding.closeInactiveTabsItem.setSecondaryText(thresholdLabel(state.closeThreshold.days))
        when {
            state.closeDialogSelection == null -> dismissCloseDialog()
            closeDialog == null -> showCloseDialog(state.closeDialogSelection)
        }
    }

    private fun processCommand(command: Command) {
        when (command) {
            Command.Close -> finish()
            Command.ShowSaveFailed -> {
                // The tapped radio button is already checked, so go back to what is stored.
                viewModel.viewState.value?.let(::render)
                Snackbar.make(binding.root, R.string.inactiveTabsSettingsSaveFailed, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    // The options with a number of days are plurals, which the other setOptions overloads can't take.
    @Suppress("DEPRECATION")
    private fun showCloseDialog(selected: InactiveTabsCloseThreshold) {
        val options = InactiveTabsCloseThreshold.entries
        closeDialog = RadioListAlertDialogBuilder(this)
            .setTitle(R.string.inactiveTabsSettingsCloseTitle)
            .setOptions(options.map { thresholdLabel(it.days) }, selectedItem = options.indexOf(selected) + 1)
            .setPositiveButton(CommonR.string.dialogSave)
            .setNegativeButton(CommonR.string.cancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onRadioItemSelected(selectedItem: Int) = viewModel.onCloseDialogOptionSelected(options[selectedItem - 1])

                    override fun onPositiveButtonClicked(selectedItem: Int) = viewModel.onCloseThresholdSaved(options[selectedItem - 1])

                    override fun onNegativeButtonClicked() = viewModel.onCloseDialogCancelled()
                },
            )
            .build()
            .also { it.show() }
    }

    private fun dismissCloseDialog() {
        closeDialog?.dismiss()
        closeDialog = null
    }

    private fun thresholdLabel(days: Int?): String =
        if (days == null) {
            getString(R.string.inactiveTabsSettingsNever)
        } else {
            resources.getQuantityString(R.plurals.inactiveTabsSettingsAfterDays, days, days)
        }
}
