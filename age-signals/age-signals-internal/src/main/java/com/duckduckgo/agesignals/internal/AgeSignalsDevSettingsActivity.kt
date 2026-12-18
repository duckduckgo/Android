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

package com.duckduckgo.agesignals.internal

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.agesignals.impl.AgeSignalsChecker
import com.duckduckgo.agesignals.impl.AgeSignalsFlow
import com.duckduckgo.agesignals.impl.AgeSignalsStore
import com.duckduckgo.agesignals.internal.databinding.ActivityAgeSignalsDevSettingsBinding
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.dialog.RadioListAlertDialogBuilder
import com.duckduckgo.common.ui.view.dialog.RadioListOption
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(AgeSignalsDevSettingsScreen::class)
class AgeSignalsDevSettingsActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var checker: AgeSignalsChecker

    @Inject
    lateinit var store: AgeSignalsStore

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val binding: ActivityAgeSignalsDevSettingsBinding by viewBinding()

    private var scenario = AgeSignalsScenario.REAL_PLAY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyScrollableNavigationBarInsets(binding.contentScrollView)
        setupToolbar(binding.includeToolbar.toolbar)

        savedInstanceState?.getString(KEY_SCENARIO)?.let { name ->
            scenario = AgeSignalsScenario.entries.firstOrNull { it.name == name } ?: AgeSignalsScenario.REAL_PLAY
        }
        binding.scenario.setSecondaryText(getString(scenario.title))
        binding.simulatedResult.setSecondaryText(getString(R.string.ageSignalsDevNotRun))

        binding.scenario.setClickListener { showScenarioPicker() }
        binding.runNow.setOnClickListener { lifecycleScope.launch { runNow() } }
        binding.clearStored.setOnClickListener {
            lifecycleScope.launch {
                store.clear()
                render()
            }
        }
        lifecycleScope.launch { render() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SCENARIO, scenario.name)
    }

    private suspend fun runNow() {
        binding.runNow.isEnabled = false
        val fake = scenario.fake
        if (fake == null) {
            checker.check { this }
            render()
        } else {
            val outcome = AgeSignalsFlow.run(fake.toFakeManager()) { this }
            binding.simulatedResult.setSecondaryText("$outcome")
        }
        binding.runNow.isEnabled = true
    }

    private suspend fun render() {
        val never = getString(R.string.ageSignalsDevNever)
        binding.lastOutcome.setSecondaryText(store.lastOutcome()?.let { "${it.outcome} at ${formatTime(it.outcomeAt)}" } ?: never)
        binding.lastFailure.setSecondaryText(
            store.lastFailure()?.let { "${it.step} / ${it.error} at ${formatTime(it.failureAt)}" } ?: never,
        )
        binding.lastPrompt.setSecondaryText(store.lastPromptShownAt()?.let { formatTime(it) } ?: never)
    }

    private fun showScenarioPicker() {
        RadioListAlertDialogBuilder(this)
            .setTitle(R.string.ageSignalsDevScenario)
            .setOptions(AgeSignalsScenario.entries.map { RadioListOption(it.title, isSelected = it == scenario) })
            .setPositiveButton(R.string.ageSignalsDevSelect)
            .setNegativeButton(R.string.ageSignalsDevCancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        scenario = AgeSignalsScenario.entries[selectedItem - 1]
                        binding.scenario.setSecondaryText(getString(scenario.title))
                    }
                },
            )
            .show()
    }

    private fun formatTime(millis: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(Date(millis))

    private companion object {
        const val KEY_SCENARIO = "scenario"
    }
}

data object AgeSignalsDevSettingsScreen : GlobalActivityStarter.ActivityParams {
    private fun readResolve(): Any = AgeSignalsDevSettingsScreen
}
