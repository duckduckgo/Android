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

package com.duckduckgo.daxprompts.impl.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build.VERSION.SDK_INT
import android.os.Bundle
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.addBottomShadow
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.common.utils.extensions.preventWidows
import com.duckduckgo.daxprompts.api.DaxPromptBrowserComparisonParams
import com.duckduckgo.daxprompts.api.LaunchSource
import com.duckduckgo.daxprompts.impl.R
import com.duckduckgo.daxprompts.impl.databinding.ActivityDaxPromptBrowserComparisonBinding
import com.duckduckgo.daxprompts.impl.databinding.ActivityDaxPromptBrowserComparisonBrandDesignBinding
import com.duckduckgo.daxprompts.impl.ui.DaxPromptBrowserComparisonViewModel.Command
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.getActivityParams
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import logcat.LogPriority.WARN
import logcat.logcat
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(DaxPromptBrowserComparisonParams::class)
class DaxPromptBrowserComparisonActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var daxPromptBrowserComparisonViewModelFactory: DaxPromptBrowserComparisonViewModel.Factory

    private val viewModel: DaxPromptBrowserComparisonViewModel by lazy {
        val launchSource = intent.getActivityParams(DaxPromptBrowserComparisonParams::class.java)?.launchSource
            ?: LaunchSource.REACTIVATE_USERS
        getDaxPromptBrowserComparisonViewModel(launchSource)
    }

    private val binding: ActivityDaxPromptBrowserComparisonBinding by viewBinding()

    private var lockedInPortraitMode: Boolean = false

    private val startBrowserComparisonChartActivityForResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
            if (result.resultCode == Activity.RESULT_OK) {
                logcat { "Received RESULT_OK from BrowserComparisonChart" }
                viewModel.onDefaultBrowserSet()
            } else {
                logcat { "Received non-OK result from BrowserComparisonChart" }
                viewModel.onDefaultBrowserNotSet()
            }
        }

    private val startSystemDefaultAppsSettingsForResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            logcat { "Returned from system default apps settings" }
            viewModel.onSystemDefaultAppsSettingsReturned()
        }

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()

        if (viewModel.isBrandDesign) {
            setupBrandDesign()
            return
        }

        setContentView(binding.root)
        // Full-bleed background on the root, no separate toolbar, everything else constrained to
        // "parent" - a single root padding call clears the close button (top), the comparison card's
        // buttons (bottom) and the guideline-percentage content (sides, landscape) all at once.
        edgeToEdgeHandler.applySystemBarInsets(binding.daxPromptBrowserComparisonContainer)

        if (SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, R.anim.slide_to_bottom)
        }

        setupListeners()
        setupObservers()
        setupOnBackNavigation()
        setupOrientationMode()

        viewModel.onPromptShown()
    }

    override fun onResume() {
        super.onResume()
        markAsShown()
    }

    @SuppressLint("SourceLockedOrientationActivity")
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (lockedInPortraitMode && newConfig.orientation != Configuration.ORIENTATION_PORTRAIT) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        }
    }

    override fun finish() {
        super.finish()
        if (SDK_INT < 34) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, R.anim.slide_to_bottom)
        }
    }

    private fun setupBrandDesign() {
        // Picks the card theme and horizon from the in-app theme, not the system night mode. Onboarding's card
        // theme does the same, but its horizon is still a -night resource.
        val isDarkTheme = isDarkThemeEnabled()
        val themeRes = if (isDarkTheme) CommonR.style.Theme_DuckDuckGo_Dark_Onboarding else CommonR.style.Theme_DuckDuckGo_Light_Onboarding
        val inflater = layoutInflater.cloneInContext(ContextThemeWrapper(this, themeRes))
        val brandBinding = ActivityDaxPromptBrowserComparisonBrandDesignBinding.inflate(inflater)
        brandBinding.daxPromptBrowserComparisonBackground.setImageResource(
            if (isDarkTheme) R.drawable.dax_prompt_browser_comparison_horizon_dark else R.drawable.dax_prompt_browser_comparison_horizon_light,
        )
        brandBinding.daxPromptBrowserComparisonTitle.text = getString(R.string.dax_prompt_browser_comparison_message_title).preventWidows()
        brandBinding.daxPromptBrowserComparisonChart.browserComparisonChartChromeCard.addBottomShadow()
        brandBinding.daxPromptBrowserComparisonChart.browserComparisonChartDdgCard.addBottomShadow()
        // addBottomShadow() turns off clipToPadding on every ancestor. Turn it back on so scrolled content doesn't draw under the system bars.
        brandBinding.daxPromptBrowserComparisonScrollView.clipToPadding = true
        edgeToEdgeHandler.applyStatusBarAndHorizontalInsets(brandBinding.daxPromptBrowserComparisonScrollView, installScrim = false)
        setContentView(brandBinding.root)

        if (SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, R.anim.slide_to_bottom)
        }

        brandBinding.daxPromptBrowserComparisonCloseButton.setOnClickListener {
            viewModel.onCloseButtonClicked()
        }
        brandBinding.daxPromptBrowserComparisonPrimaryButton.setOnClickListener {
            viewModel.onPrimaryButtonClicked()
        }
        brandBinding.daxPromptBrowserComparisonSecondaryButton.setOnClickListener {
            viewModel.onGhostButtonClicked()
        }
        setupObservers()
        setupOnBackNavigation()
        setupOrientationMode()

        viewModel.onPromptShown()
    }

    private fun setupListeners() {
        binding.daxPromptBrowserComparisonCloseButton.setOnClickListener {
            viewModel.onCloseButtonClicked()
        }
        binding.daxPromptBrowserComparisonPrimaryButton.setOnClickListener {
            viewModel.onPrimaryButtonClicked()
        }

        binding.daxPromptBrowserComparisonGhostButton.setOnClickListener {
            viewModel.onGhostButtonClicked()
        }
    }

    private fun setupObservers() {
        viewModel.commands()
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)
    }

    private fun processCommand(command: Command) {
        when (command) {
            is Command.CloseScreen -> {
                if (command.defaultBrowserSet == null) {
                    setResult(RESULT_OK)
                } else {
                    val resultIntent = Intent().apply {
                        putExtra(DAX_PROMPT_BROWSER_COMPARISON_SET_DEFAULT_EXTRA, command.defaultBrowserSet)
                    }
                    setResult(RESULT_OK, resultIntent)
                }
                finish()
            }

            is Command.BrowserComparisonChart -> {
                startBrowserComparisonChartActivityForResult.launch(command.intent)
            }

            is Command.LaunchSystemDefaultAppsSettings -> {
                launchSystemDefaultAppSettings()
            }
        }
    }

    private fun launchSystemDefaultAppSettings() {
        try {
            startSystemDefaultAppsSettingsForResult.launch(systemDefaultAppsSettingsIntent())
        } catch (e: ActivityNotFoundException) {
            val errorMessage = getString(R.string.cannotLaunchDefaultAppSettings)
            logcat(WARN) { errorMessage }
            Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show()
        }
    }

    private fun markAsShown() {
        viewModel.markBrowserComparisonPromptAsShown()
    }

    private fun setupOnBackNavigation() { // Added method
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    viewModel.onBackNavigation()
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            },
        )
    }

    @SuppressLint("SourceLockedOrientationActivity")
    private fun setupOrientationMode() {
        lockedInPortraitMode = resources.getBoolean(R.bool.lockedInPortraitMode)
        if (lockedInPortraitMode) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
        }
    }

    private fun getDaxPromptBrowserComparisonViewModel(launchSource: LaunchSource): DaxPromptBrowserComparisonViewModel = ViewModelProvider(
        owner = this,
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                daxPromptBrowserComparisonViewModelFactory.create(launchSource) as T
        },
    )[DaxPromptBrowserComparisonViewModel::class.java]

    private fun systemDefaultAppsSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
            putExtra(SETTINGS_SELECT_OPTION_KEY, DEFAULT_BROWSER_APP_OPTION)
            putExtra(SETTINGS_SHOW_FRAGMENT_ARGS, bundleOf(SETTINGS_SELECT_OPTION_KEY to DEFAULT_BROWSER_APP_OPTION))
        }

    companion object {
        const val DAX_PROMPT_BROWSER_COMPARISON_SET_DEFAULT_EXTRA = "DAX_PROMPT_BROWSER_COMPARISON_SET_DEFAULT_EXTRA"

        private const val SETTINGS_SELECT_OPTION_KEY = ":settings:fragment_args_key"
        private const val SETTINGS_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"
        private const val DEFAULT_BROWSER_APP_OPTION = "default_browser"
    }
}
