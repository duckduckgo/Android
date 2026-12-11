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

package com.duckduckgo.sync.impl.ui.pairing.read

import android.content.Context
import android.content.Intent
import android.graphics.Outline
import android.os.Bundle
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.LinearLayout
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.databinding.ActivityReadSyncCodeBinding
import com.duckduckgo.sync.impl.ui.SyncEntryPoint
import com.duckduckgo.sync.impl.ui.pairing.SyncPairingResult
import com.duckduckgo.sync.impl.ui.pairing.process.ProcessSyncCodeContract
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel.Command
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel.Command.ShowMessage
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel.Command.StartSyncProcess
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel.Page
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraFragment
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeContract
import com.duckduckgo.sync.impl.ui.pairing.show.DisplayQrCodeFragment
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
class ReadSyncCodeActivity : DuckDuckGoActivity(), DisplayQrCodeFragment.Host {
    private val binding by viewBinding<ActivityReadSyncCodeBinding>()

    private val launchSource
        get() = requireNotNull(intent.getStringExtra(LAUNCH_SOURCE_EXTRA_KEY)) {
            "Missing intent extra: '$LAUNCH_SOURCE_EXTRA_KEY'"
        }

    private val syncEntryPoint
        get() = requireNotNull(IntentCompat.getSerializableExtra(intent, ORIGINAL_FLOW_EXTRA_KEY, SyncEntryPoint::class.java)) {
            "Missing intent extra: '$ORIGINAL_FLOW_EXTRA_KEY'"
        }

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var vmFactory: ReadSyncCodeViewModel.Factory

    private val viewModel by viewModels<ReadSyncCodeViewModel> {
        ReadSyncCodeViewModel.Factory.Provider(vmFactory, syncEntryPoint, launchSource)
    }

    private val showQrCodeLauncher = registerForActivityResult(
        DisplayQrCodeContract(),
    ) { output ->
        when (output) {
            is DisplayQrCodeContract.Output.SyncCompleted -> finishWithResult(output.result)
            is DisplayQrCodeContract.Output.Dismissed -> Unit
        }
    }

    private val processSyncCodeLauncher = registerForActivityResult(
        ProcessSyncCodeContract(),
    ) { output ->
        when (output) {
            is ProcessSyncCodeContract.Output.SyncCompleted -> finishWithResult(output.result)
            is ProcessSyncCodeContract.Output.Dismissed -> Unit
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        configureEdgeToEdgeInsets()

        configureToolbar()
        configureContentAdapter()
        configureContentCorners()
        configureBackHandling()

        observeViewModel()
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResumed()
    }

    override val isQrCodePageActive: Flow<Boolean>
        get() = viewModel.isQrCodePageActive

    override fun onPairingResult(result: SyncPairingResult) {
        setResult(SyncPairingResult.RESULT_SYNC_COMPLETED, SyncPairingResult.resultIntent(result))
    }

    override fun onCloseRequested() {
        finish()
    }

    private fun observeViewModel() {
        viewModel
            .commands
            .flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)
    }

    private fun processCommand(command: Command) {
        when (command) {
            is StartSyncProcess -> {
                processSyncCodeLauncher.launch(
                    ProcessSyncCodeContract.Input(
                        codeSource = command.codeSource,
                        launchSource = launchSource,
                    ),
                )
            }

            is ShowMessage -> {
                Snackbar.make(binding.root, command.message, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun finishWithResult(result: SyncPairingResult) {
        setResult(SyncPairingResult.RESULT_SYNC_COMPLETED, SyncPairingResult.resultIntent(result))
        finish()
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.toolbar)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.contentPager, drawBehindGestureNav = false)
    }

    private fun configureBackHandling() {
        onBackPressedDispatcher.addCallback(this) {
            viewModel.onUserCanceled()
            finish()
        }
    }

    private fun configureToolbar() {
        binding.closeButton.setOnClickListener {
            viewModel.onUserCanceled()
            finish()
        }
        binding.showQrCodeButton.isVisible = viewModel.showsQrCodeButton
        binding.showQrCodeButton.setOnClickListener {
            showQrCodeLauncher.launch(
                DisplayQrCodeContract.Input(
                    syncEntryPoint = syncEntryPoint,
                    launchSource = launchSource,
                ),
            )
        }
    }

    private fun configureContentAdapter() {
        val pages = viewModel.pages
        binding.contentPager.isUserInputEnabled = false
        binding.contentPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int = pages.size

            override fun createFragment(position: Int): Fragment {
                return when (pages[position]) {
                    Page.SCANNER -> ReadSyncCodeCameraFragment.instance(syncEntryPoint, launchSource)
                    Page.MANUAL_ENTRY -> ReadSyncCodeManualFragment.instance(syncEntryPoint, launchSource)
                    Page.QR_CODE -> DisplayQrCodeFragment.instance(syncEntryPoint, launchSource, isTabPage = true)
                }
            }
        }
        // Selecting the pager's own page is a sync, as after a restore, and is never refused.
        binding.tabContainer.canSelectTab = { tab -> tab.position == binding.contentPager.currentItem || viewModel.canChangePage() }
        val hasThreeTabs = Page.QR_CODE in pages
        if (hasThreeTabs) stretchTabsToFullWidth()
        val mediator = TabLayoutMediator(binding.tabContainer, binding.contentPager) { tab, position ->
            tab.text = getString(
                when (pages[position]) {
                    Page.SCANNER -> when {
                        hasThreeTabs -> R.string.sync_simplified_scanner_camera_tab_label_v2
                        else -> R.string.sync_simplified_scanner_camera_tab_label
                    }
                    Page.MANUAL_ENTRY -> when {
                        hasThreeTabs -> R.string.sync_simplified_scanner_manual_entry_tab_label_v2
                        else -> R.string.sync_simplified_scanner_manual_entry_tab_label
                    }
                    Page.QR_CODE -> R.string.sync_simplified_qr_code_screen_title_v2
                },
            )
        }
        mediator.attach()

        binding.contentPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    viewModel.onPageSelected(pages[position])
                }
            },
        )
    }

    private fun stretchTabsToFullWidth() {
        val margin = resources.getDimensionPixelSize(CommonR.dimen.keyline_4)
        binding.tabContainer.updateLayoutParams<LinearLayout.LayoutParams> {
            width = LinearLayout.LayoutParams.MATCH_PARENT
            marginStart = margin
            marginEnd = margin
        }
        binding.tabContainer.tabGravity = TabLayout.GRAVITY_FILL
    }

    private fun configureContentCorners() {
        val radius = 28f.toPx()
        binding.contentPager.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(
                view: View,
                outline: Outline,
            ) {
                // Extend the rect past the bottom so only the top corners are rounded
                outline.setRoundRect(0, 0, view.width, view.height + radius.toInt(), radius)
            }
        }
        binding.contentPager.clipToOutline = true
    }

    companion object {
        private const val LAUNCH_SOURCE_EXTRA_KEY = "launch_source"
        private const val ORIGINAL_FLOW_EXTRA_KEY = "original_flow"

        fun intent(
            context: Context,
            syncEntryPoint: SyncEntryPoint,
            launchSource: String,
        ): Intent {
            return Intent(context, ReadSyncCodeActivity::class.java).apply {
                putExtra(ORIGINAL_FLOW_EXTRA_KEY, syncEntryPoint)
                putExtra(LAUNCH_SOURCE_EXTRA_KEY, launchSource)
            }
        }
    }
}
