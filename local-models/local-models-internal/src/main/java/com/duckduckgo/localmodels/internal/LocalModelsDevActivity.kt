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

package com.duckduckgo.localmodels.internal

import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.dialog.RadioListAlertDialogBuilder
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelRunEvent
import com.duckduckgo.localmodels.api.LocalModelState
import com.duckduckgo.localmodels.api.LocalModelTask
import com.duckduckgo.localmodels.api.LocalModels
import com.duckduckgo.localmodels.impl.LocalModelEngineOverride
import com.duckduckgo.localmodels.internal.databinding.ActivityLocalModelsDevBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@InjectWith(ActivityScope::class)
class LocalModelsDevActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var localModels: LocalModels

    @Inject
    lateinit var devSettings: LocalModelsDevSettings

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val binding: ActivityLocalModelsDevBinding by viewBinding()
    private val runJob = ConflatedJob()

    private val minRamGbOptions = listOf(
        MinRamGbOption(minRamGb = null, labelId = R.string.localModelsDevMinRamGbAuto),
        MinRamGbOption(minRamGb = 4, labelId = R.string.localModelsDevMinRamGb4),
        MinRamGbOption(minRamGb = 6, labelId = R.string.localModelsDevMinRamGb6),
        MinRamGbOption(minRamGb = 8, labelId = R.string.localModelsDevMinRamGb8),
        MinRamGbOption(minRamGb = 12, labelId = R.string.localModelsDevMinRamGb12),
    )

    private val engineOptions = listOf(
        EngineOption(engineId = null, labelId = R.string.localModelsDevEngineAuto),
        EngineOption(engineId = AiCoreEngine.ID, labelId = R.string.localModelsDevEngineAiCore),
        EngineOption(engineId = LiteRtEngine.ID, labelId = R.string.localModelsDevEngineLiteRt),
        EngineOption(engineId = LocalModelEngineOverride.NONE_ID, labelId = R.string.localModelsDevEngineNone),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.appBar)
        edgeToEdgeHandler.applyScrollableNavigationBarInsets(binding.contentLayout)
        setupToolbar(binding.toolbar)
        title = getString(R.string.localModelsDevTitle)

        binding.engineOverride.setOnClickListener { showEngineOverrideDialog() }
        binding.minRamGbOverride.setOnClickListener { showMinRamGbOverrideDialog() }
        binding.forceLiteRtEligible.quietlySetIsChecked(devSettings.forceLiteRtEligible().value) { _, isChecked ->
            devSettings.setForceLiteRtEligible(isChecked)
        }
        binding.download.setOnClickListener { localModels.setUp() }
        binding.runTestSummary.setOnClickListener { runTestSummary() }

        localModels.refresh()
        combine(devSettings.forcedEngineId(), localModels.state) { forcedId, state -> forcedId to state }
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { (forcedId, state) -> render(forcedId, state) }
            .launchIn(lifecycleScope)
        devSettings.minRamGbOverride()
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { minRamGb -> binding.minRamGbOverride.setSecondaryText(getString(minRamGbOptionFor(minRamGb).labelId)) }
            .launchIn(lifecycleScope)
    }

    private fun render(forcedId: String?, state: LocalModelState) {
        binding.engineOverride.setSecondaryText(getString(optionFor(forcedId).labelId))
        binding.state.setSecondaryText(state.toString())
        binding.download.isEnabled = state is LocalModelState.NotSetUp
        binding.runTestSummary.isEnabled = state is LocalModelState.Ready
    }

    private fun showEngineOverrideDialog() {
        val selected = engineOptions.indexOf(optionFor(devSettings.forcedEngineId().value)) + 1
        RadioListAlertDialogBuilder(this)
            .setTitle(R.string.localModelsDevEngineOverride)
            .setOptions(engineOptions.map { it.labelId }, selected)
            .setPositiveButton(R.string.localModelsDevSave)
            .setNegativeButton(R.string.localModelsDevCancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        devSettings.setForcedEngineId(engineOptions[selectedItem - 1].engineId)
                    }
                },
            )
            .show()
    }

    private fun showMinRamGbOverrideDialog() {
        val selected = minRamGbOptions.indexOf(minRamGbOptionFor(devSettings.minRamGbOverride().value)) + 1
        RadioListAlertDialogBuilder(this)
            .setTitle(R.string.localModelsDevMinRamGb)
            .setOptions(minRamGbOptions.map { it.labelId }, selected)
            .setPositiveButton(R.string.localModelsDevSave)
            .setNegativeButton(R.string.localModelsDevCancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        devSettings.setMinRamGbOverride(minRamGbOptions[selectedItem - 1].minRamGb)
                    }
                },
            )
            .show()
    }

    private fun minRamGbOptionFor(minRamGb: Int?): MinRamGbOption =
        minRamGbOptions.firstOrNull { it.minRamGb == minRamGb } ?: minRamGbOptions.first()

    private fun optionFor(engineId: String?): EngineOption = engineOptions.firstOrNull { it.engineId == engineId } ?: engineOptions.first()

    private fun runTestSummary() {
        val request = LocalModelRequest(
            task = LocalModelTask.SUMMARIZE,
            action = "summarize-page",
            instruction = "Summarize this page.",
            content = TEST_PAGE,
        )
        binding.output.text = ""
        runJob += lifecycleScope.launch {
            localModels.run(request).collect { event ->
                when (event) {
                    is LocalModelRunEvent.Chunk -> binding.output.append(event.text)
                    is LocalModelRunEvent.Completed -> binding.output.append(
                        "\n\n" + getString(R.string.localModelsDevCompleted, event.cutOff.toString(), event.metrics.toString()),
                    )
                    is LocalModelRunEvent.Failed -> binding.output.append("\n\n" + getString(R.string.localModelsDevFailed, event.error.code))
                }
            }
        }
    }

    private data class EngineOption(
        val engineId: String?,
        val labelId: Int,
    )

    private data class MinRamGbOption(
        val minRamGb: Int?,
        val labelId: Int,
    )

    private companion object {
        const val TEST_PAGE =
            "The town of Larkfield opened its new public library on Saturday after three years of construction. The building, " +
                "designed by the local firm Haverly and Moss, replaces a 1960s branch that had outgrown its space and suffered " +
                "repeated roof leaks. The new library covers 2,400 square metres over two floors and cost 11.8 million pounds, " +
                "of which 7 million came from a national grant and the rest from the town council and private donors.\n\n" +
                "Head librarian Priya Natarajan said the main goal was to give residents more room to study and meet. The ground " +
                "floor holds the children's section, a cafe run by a local social enterprise, and a makerspace with two 3D " +
                "printers, a laser cutter and sewing machines that members can book for free. The upper floor has 120 study " +
                "seats, six bookable meeting rooms and a local history archive that brings together records previously kept " +
                "in three different buildings.\n\n" +
                "The library is open from 8am to 8pm on weekdays and from 10am to 5pm at weekends, two hours longer each day " +
                "than the old branch. Membership remains free for residents, and the library will lend laptops and Wi-Fi hotspots " +
                "for up to two weeks. A home delivery service for readers who cannot travel will start in March.\n\n" +
                "Not everyone welcomed the project. Some residents objected to the loss of 40 parking spaces on the site, and a " +
                "petition signed by about 600 people asked the council to keep the old branch open as a community centre. The " +
                "council said it is still considering offers for the old building and will decide by the end of June.\n\n" +
                "About 3,000 people visited on the opening day, and 450 new members signed up, according to the library."
    }
}
