/*
 * Copyright (c) 2021 DuckDuckGo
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

package com.duckduckgo.app.dev.settings

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.CompoundButton.OnCheckedChangeListener
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.BrowserActivity
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.R.layout
import com.duckduckgo.app.browser.databinding.ActivityDevSettingsBinding
import com.duckduckgo.app.browser.mode.InAppNavigation
import com.duckduckgo.app.browser.placebar.BrowserStructureVariant
import com.duckduckgo.app.browser.placebar.BrowserStructureVariants
import com.duckduckgo.app.browser.webview.WebContentDebuggingFeature
import com.duckduckgo.app.dev.settings.DevSettingsViewModel.Command
import com.duckduckgo.app.dev.settings.DevSettingsViewModel.Command.ChangePrivacyConfigUrl
import com.duckduckgo.app.dev.settings.DevSettingsViewModel.Command.CustomTabs
import com.duckduckgo.app.dev.settings.DevSettingsViewModel.Command.NewTabTransitions
import com.duckduckgo.app.dev.settings.DevSettingsViewModel.Command.Notifications
import com.duckduckgo.app.dev.settings.DevSettingsViewModel.Command.OpenUASelector
import com.duckduckgo.app.dev.settings.DevSettingsViewModel.Command.Tabs
import com.duckduckgo.app.dev.settings.customtabs.CustomTabsInternalSettingsActivity
import com.duckduckgo.app.dev.settings.db.UAOverride
import com.duckduckgo.app.dev.settings.notifications.NotificationsActivity
import com.duckduckgo.app.dev.settings.tabs.DevTabsActivity
import com.duckduckgo.app.dev.settings.tabs.NewTabTransitionDevSettingsActivity
import com.duckduckgo.app.fire.FireActivity
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.menu.PopupMenu
import com.duckduckgo.common.ui.view.dialog.RadioListAlertDialogBuilder
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.privacy.config.internal.PrivacyConfigInternalSettingsActivity
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

@InjectWith(ActivityScope::class)
class DevSettingsActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var webContentDebuggingFeature: WebContentDebuggingFeature

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var browserStructureVariants: BrowserStructureVariants

    private val binding: ActivityDevSettingsBinding by viewBinding()

    private val viewModel: DevSettingsViewModel by bindViewModel()

    private val startupTraceToggleListener = OnCheckedChangeListener { _, isChecked ->
        viewModel.onStartupTraceToggled(isChecked)
    }

    private val overrideUAListener = OnCheckedChangeListener { _, isChecked ->
        viewModel.onOverrideUAToggled(isChecked)
    }

    private val surveySandboxListener = OnCheckedChangeListener { _, isChecked ->
        viewModel.onSandboxSurveyToggled(isChecked)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        configureEdgeToEdgeInsets()
        setupToolbar(binding.includeToolbar.toolbar)

        configureUiEventHandlers()
        observeViewModel()
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyScrollableNavigationBarInsets(binding.contentScrollView)
    }

    override fun onStart() {
        super.onStart()
        viewModel.start()
    }

    private fun configureUiEventHandlers() {
        binding.enableWebContentDebugging.quietlySetIsChecked(webContentDebuggingFeature.webContentDebugging().isEnabled()) { _, isChecked ->
            webContentDebuggingFeature.webContentDebugging().setRawStoredState(Toggle.State(enable = isChecked))
        }
        binding.overrideUserAgentSelector.setOnClickListener { viewModel.onUserAgentSelectorClicked() }
        binding.overridePrivacyRemoteConfigUrl.setOnClickListener { viewModel.onRemotePrivacyUrlClicked() }
        binding.resetTds.setOnClickListener { viewModel.onResetTdsClicked() }
        binding.customTabs.setOnClickListener { viewModel.customTabsClicked() }
        binding.notifications.setOnClickListener { viewModel.notificationsClicked() }
        binding.tabs.setOnClickListener { viewModel.tabsClicked() }
        binding.newTabTransitions.setOnClickListener { viewModel.newTabTransitionsClicked() }
        binding.browserStructureVariant.setSecondaryText(browserStructureVariants.current.label)
        binding.browserStructureVariant.setOnClickListener { showBrowserStructurePicker() }
    }

    private fun observeViewModel() {
        viewModel.viewState()
            .flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
            .onEach { viewState ->
                viewState.let {
                    binding.enableAppStartupTrace.quietlySetIsChecked(it.startupTraceEnabled, startupTraceToggleListener)
                    binding.overrideUserAgentToggle.quietlySetIsChecked(it.overrideUA, overrideUAListener)
                    binding.overrideUserAgentSelector.isEnabled = it.overrideUA
                    binding.overrideUserAgentSelector.setSecondaryText(it.userAgent)
                    binding.useSandboxSurvey.quietlySetIsChecked(it.useSandboxSurvey, surveySandboxListener)
                }
            }.launchIn(lifecycleScope)

        viewModel.commands()
            .flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)
    }

    private fun processCommand(it: Command) {
        when (it) {
            is OpenUASelector -> showUASelector()
            is ChangePrivacyConfigUrl -> showChangePrivacyUrl()
            is CustomTabs -> showCustomTabs()
            Notifications -> showNotifications()
            Tabs -> showTabs()
            NewTabTransitions -> showNewTabTransitions()
            is Command.Toast -> showToast(it.message)
        }
    }

    private fun goToUrl(url: String) {
        startActivity(BrowserActivity.intent(this, launchSource = InAppNavigation, queryExtra = url))
        finish()
    }

    private fun showUASelector() {
        val popup = PopupMenu(layoutInflater, layout.popup_window_user_agent_override)
        val view = popup.contentView
        popup.apply {
            onMenuItemClicked(view.findViewById(R.id.firefox)) { viewModel.onUserAgentSelected(UAOverride.FIREFOX) }
            onMenuItemClicked(view.findViewById(R.id.defaultUA)) { viewModel.onUserAgentSelected(UAOverride.DEFAULT) }
            onMenuItemClicked(view.findViewById(R.id.webView)) { viewModel.onUserAgentSelected(UAOverride.WEBVIEW) }
        }
        popup.show(binding.root, binding.overrideUserAgentSelector)
    }

    private fun showChangePrivacyUrl() {
        val options = ActivityOptions.makeSceneTransitionAnimation(this).toBundle()
        startActivity(PrivacyConfigInternalSettingsActivity.intent(this), options)
    }

    private fun showCustomTabs() {
        val options = ActivityOptions.makeSceneTransitionAnimation(this).toBundle()
        startActivity(CustomTabsInternalSettingsActivity.intent(this), options)
    }

    private fun showNotifications() {
        startActivity(NotificationsActivity.intent(this))
    }

    private fun showTabs() {
        startActivity(DevTabsActivity.intent(this))
    }

    private fun showNewTabTransitions() {
        startActivity(NewTabTransitionDevSettingsActivity.intent(this))
    }

    @Suppress("DEPRECATION")
    private fun showBrowserStructurePicker() {
        val variants = BrowserStructureVariant.entries
        RadioListAlertDialogBuilder(this)
            .setTitle(getString(R.string.devSettingsScreenBrowserStructure))
            .setOptions(variants.map { it.label }, variants.indexOf(browserStructureVariants.current) + 1)
            .setPositiveButton(com.duckduckgo.mobile.android.R.string.dialogSave)
            .setNegativeButton(R.string.cancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        val picked = variants[selectedItem - 1]
                        browserStructureVariants.current = picked
                        binding.browserStructureVariant.setSecondaryText(picked.label)
                        FireActivity.triggerRestart(applicationContext, notifyDataCleared = false)
                    }
                },
            )
            .show()
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        fun intent(context: Context): Intent {
            return Intent(context, DevSettingsActivity::class.java)
        }
    }
}
