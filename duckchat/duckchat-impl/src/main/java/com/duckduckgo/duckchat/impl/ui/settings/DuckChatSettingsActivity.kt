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

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.text.Annotation
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.browser.api.ui.BrowserScreens.WebViewActivityWithParams
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.spans.DuckDuckGoClickableSpan
import com.duckduckgo.common.ui.store.AppTheme
import com.duckduckgo.common.ui.view.addClickableSpan
import com.duckduckgo.common.ui.view.dialog.RadioListAlertDialogBuilder
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.api.DuckChatNativeSettingsNoParams
import com.duckduckgo.duckchat.api.DuckChatSettingsNoParams
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.clienttools.settings.BrowserAccessSettingsActivity
import com.duckduckgo.duckchat.impl.databinding.ActivityDuckChatSettingsBinding
import com.duckduckgo.duckchat.impl.databinding.IncludeDuckAiInputScreenSettingsBinding
import com.duckduckgo.duckchat.impl.metric.nativeinput.discovery.InputScreenDiscoveryFunnel
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_SETTINGS_DISPLAYED
import com.duckduckgo.duckchat.impl.store.DefaultTogglePosition
import com.duckduckgo.duckchat.impl.store.getDefaultTogglePositionForIndex
import com.duckduckgo.duckchat.impl.ui.settings.DuckChatSettingsViewModel.DuckChatSettingsViewModelFactory
import com.duckduckgo.duckchat.impl.ui.settings.DuckChatSettingsViewModel.ViewState
import com.duckduckgo.feedback.api.FeedbackScreenNoParams
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.getActivityParams
import com.duckduckgo.settings.api.HideAiGeneratedImages
import com.duckduckgo.settings.api.SearchAssistVisibility
import com.duckduckgo.settings.api.SettingsPageFeature
import com.duckduckgo.settings.api.SettingsWebViewScreenWithParams
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationsUserSettings.State as ResponseNotificationsState
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(DuckChatSettingsNoParams::class, screenName = "duckai.settings")
@ContributeToActivityStarter(DuckChatNativeSettingsNoParams::class, screenName = "duckai.settings")
class DuckChatSettingsActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var duckChatSettingsViewModelFactory: DuckChatSettingsViewModelFactory

    private val binding: ActivityDuckChatSettingsBinding by viewBinding()

    private val inputScreenSettingsBinding: IncludeDuckAiInputScreenSettingsBinding
        get() = binding.inputScreenSettings

    // Guards the one-time relocation of the input screen settings block to the end of the layout.
    private var inputScreenSettingsMovedToEnd = false

    private val viewModel by lazy {
        val activityParams = intent.getActivityParams(GlobalActivityStarter.ActivityParams::class.java)!!
        duckChatSettingsViewModel(activityParams)
    }

    private val userEnabledDuckChatToggleListener =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            viewModel.onDuckChatUserEnabledToggled(isChecked)
            updateWidgets()
        }

    private val userEnabledAutomaticPageContextToggleListener =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            viewModel.onAutomaticContextAttachmentToggled(isChecked)
            updateWidgets()
        }

    private val responseNotificationsToggleListener =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            viewModel.onResponseNotificationsToggled(isChecked)
        }

    private val onDeviceAiToggleListener =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            viewModel.onOnDeviceAiToggled(isChecked)
        }

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var browserNav: BrowserNav

    @Inject
    lateinit var pixel: Pixel

    @Inject
    lateinit var appTheme: AppTheme

    @Inject
    lateinit var settingsPageFeature: SettingsPageFeature

    @Inject
    lateinit var inputScreenDiscoveryFunnel: InputScreenDiscoveryFunnel

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()

        setContentView(binding.root)

        setupToolbar(binding.includeToolbar.toolbar)

        configureEdgeToEdgeInsets()

        observeViewModel()
        configureResponseNotificationsRequiresHistoryRow()

        pixel.fire(DUCK_CHAT_SETTINGS_DISPLAYED)
        inputScreenDiscoveryFunnel.onDuckAiSettingsSeen()
    }

    // This is a separate row because a list item's click listener can't be removed once set, and the toggle row must stay a plain
    // switch row. The link styling is visual only. The list item's text doesn't handle taps, so the whole row opens the Duck.ai chats settings.
    private fun configureResponseNotificationsRequiresHistoryRow() {
        with(inputScreenSettingsBinding.duckAiResponseNotificationsRequiresHistory) {
            setSwitchEnabled(false)
            quietlySetIsChecked(false, null)
            setSecondaryText(linkStyled(getText(R.string.duckAiResponseNotificationsSettingRequiresHistoryDescription)))
            setClickListener { viewModel.onResponseNotificationsRequiresHistoryClicked() }
        }
    }

    private fun linkStyled(text: CharSequence): CharSequence {
        val spanned = text as? Spanned ?: return text
        val styled = SpannableString(spanned)
        spanned.getSpans(0, spanned.length, Annotation::class.java).forEach { annotation ->
            val start = spanned.getSpanStart(annotation)
            val end = spanned.getSpanEnd(annotation)
            styled.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            styled.setSpan(ForegroundColorSpan(getColorFromAttr(CommonR.attr.daxColorAccentBlue)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return styled
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.contentScrollView, drawBehindGestureNav = true)
    }

    private fun observeViewModel() {
        viewModel.viewState
            .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
            .onEach { renderViewState(it) }
            .launchIn(lifecycleScope)

        viewModel.commands
            .flowWithLifecycle(lifecycle, Lifecycle.State.CREATED)
            .onEach { processCommand(it) }
            .launchIn(lifecycleScope)
    }

    private fun renderViewState(viewState: ViewState) {
        if (viewState.isNativeControlsEnabled) {
            moveInputScreenSettingsToEnd()
        }

        binding.duckAINoAiItem.isVisible = viewState.isNativeControlsEnabled
        // The item represents "turn everything off". Once Duck.ai is off, Search Assist is Never and
        // AI-generated images are hidden, there is nothing left to do, so it's greyed out, non-tappable,
        // and explains why. Re-enabling any of the three makes it actionable again.
        binding.duckAINoAiItem.isEnabled = viewState.isUseWithoutAiActionEnabled
        binding.duckAINoAiItem.setSecondaryText(
            if (viewState.isUseWithoutAiActionEnabled) {
                getString(R.string.duckAiUseWithoutAiDescription)
            } else {
                getString(R.string.duckAiUseWithoutAiDisabledDescription)
            },
        )
        binding.duckAINoAiItem.setOnClickListener {
            viewModel.onUseWithoutAiClicked()
        }

        // The Duck.ai section header and its top divider are only shown when the block lives at the end of the
        // layout (native controls enabled) and Duck.ai is enabled by the user.
        val showDuckAiSectionHeader = viewState.isNativeControlsEnabled && viewState.isDuckChatUserEnabled
        inputScreenSettingsBinding.duckAiSectionTopDivider.isVisible = showDuckAiSectionHeader
        inputScreenSettingsBinding.duckAiSectionHeader.isVisible = showDuckAiSectionHeader

        binding.userEnabledDuckChatToggle.quietlySetIsChecked(viewState.isDuckChatUserEnabled, userEnabledDuckChatToggleListener)

        inputScreenSettingsBinding.duckAIAutomaticContext.isVisible = viewState.isAutomaticContextVisible
        inputScreenSettingsBinding.duckAIAutomaticContext.quietlySetIsChecked(
            viewState.isAutomaticContextEnabled,
            userEnabledAutomaticPageContextToggleListener,
        )

        inputScreenSettingsBinding.duckAiResponseNotifications.isVisible =
            viewState.responseNotifications == ResponseNotificationsState.OFF || viewState.responseNotifications == ResponseNotificationsState.ON
        inputScreenSettingsBinding.duckAiResponseNotifications.quietlySetIsChecked(
            viewState.responseNotifications == ResponseNotificationsState.ON,
            responseNotificationsToggleListener,
        )
        inputScreenSettingsBinding.duckAiResponseNotificationsRequiresHistory.isVisible =
            viewState.responseNotifications == ResponseNotificationsState.NEEDS_CHAT_HISTORY
        inputScreenSettingsBinding.duckAiOnDeviceAiDivider.isVisible = viewState.isOnDeviceAiVisible
        inputScreenSettingsBinding.duckAiOnDeviceAiSectionHeader.isVisible = viewState.isOnDeviceAiVisible
        inputScreenSettingsBinding.duckAiOnDeviceAiToggle.isVisible = viewState.isOnDeviceAiVisible
        inputScreenSettingsBinding.duckAiOnDeviceAiToggle.quietlySetIsChecked(viewState.isOnDeviceAiEnabled, onDeviceAiToggleListener)

        // align content with the main Duck.ai toggle's text
        val offset =
            resources.getDimensionPixelSize(CommonR.dimen.listItemImageContainerSize) +
                resources.getDimensionPixelSize(CommonR.dimen.keyline_4)
        val orientation = resources.configuration.orientation
        inputScreenSettingsBinding.duckAiInputScreenToggleContainer.updatePadding(
            left =
            if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                0
            } else {
                offset
            },
        )
        inputScreenSettingsBinding.duckAiInputScreenDescription.updatePadding(left = offset)
        inputScreenSettingsBinding.duckAiShortcuts.updatePadding(left = offset)
        inputScreenSettingsBinding.duckAiBrowserAccess.updatePadding(left = offset)
        inputScreenSettingsBinding.duckAiWebSettings.updatePadding(left = offset)
        inputScreenSettingsBinding.duckAIAutomaticContext.updatePadding(left = offset)
        inputScreenSettingsBinding.duckAiResponseNotifications.updatePadding(left = offset)
        inputScreenSettingsBinding.duckAiResponseNotificationsRequiresHistory.updatePadding(left = offset)

        binding.duckChatSettingsText.addClickableSpan(
            textSequence = getText(R.string.duck_chat_settings_activity_description),
            spans =
            listOf(
                "learn_more_link" to
                    object : DuckDuckGoClickableSpan() {
                        override fun onClick(widget: View) {
                            viewModel.duckChatLearnMoreClicked()
                        }
                    },
            ),
        )

        inputScreenSettingsBinding.duckAiInputScreenToggleContainer.isVisible = viewState.shouldShowInputScreenToggle
        inputScreenSettingsBinding.duckAiInputScreenToggleWithAiText.text = getString(
            if (viewState.isNativeControlsEnabled) {
                R.string.input_screen_user_pref_toggle_between_search_and_ai
            } else {
                R.string.input_screen_user_pref_with_ai
            },
        )
        configureInputScreenToggle(
            withoutAi = InputScreenToggleButton.WithoutAi(isActive = !viewState.isInputScreenEnabled, appTheme.isLightModeEnabled()),
            withAi = InputScreenToggleButton.WithAi(isActive = viewState.isInputScreenEnabled, appTheme.isLightModeEnabled()),
        )

        inputScreenSettingsBinding.duckAiDefaultTogglePosition.isVisible = viewState.isDefaultTogglePositionVisible
        inputScreenSettingsBinding.duckAiDefaultTogglePosition.setSecondaryText(
            when (viewState.defaultTogglePosition) {
                DefaultTogglePosition.SEARCH -> getString(R.string.duckAiDefaultTogglePositionSearch)
                DefaultTogglePosition.DUCK_AI -> getString(R.string.duckAiDefaultTogglePositionDuckAi)
                DefaultTogglePosition.LAST_USED -> getString(R.string.duckAiDefaultTogglePositionLastUsed)
            },
        )
        inputScreenSettingsBinding.duckAiDefaultTogglePosition.setOnClickListener {
            viewModel.onDefaultTogglePositionClicked()
        }
        inputScreenSettingsBinding.duckAiDefaultTogglePosition.updatePadding(left = offset)

        // The input screen description is hidden entirely once native controls are enabled.
        inputScreenSettingsBinding.duckAiInputScreenDescription.isVisible =
            viewState.shouldShowInputScreenToggle && !viewState.isNativeControlsEnabled
        inputScreenSettingsBinding.duckAiInputScreenDescription.addClickableSpan(
            textSequence = getText(R.string.input_screen_user_pref_description),
            spans =
            listOf(
                "share_feedback" to
                    object : DuckDuckGoClickableSpan() {
                        override fun onClick(widget: View) {
                            viewModel.duckAiInputScreenShareFeedbackClicked()
                        }
                    },
            ),
        )

        inputScreenSettingsBinding.duckAiShortcuts.isVisible = viewState.shouldShowShortcuts
        inputScreenSettingsBinding.duckAiShortcuts.setOnClickListener {
            viewModel.onDuckAiShortcutsClicked()
        }

        inputScreenSettingsBinding.duckAiBrowserAccess.isVisible = viewState.shouldShowBrowserAccess
        inputScreenSettingsBinding.duckAiBrowserAccess.setOnClickListener {
            viewModel.onBrowserAccessClicked()
        }

        binding.duckAiWebSettingsItem.isVisible = viewState.isDuckAiWebSettingsVisible && !viewState.isNativeControlsEnabled
        binding.duckAiWebSettingsItem.updatePadding(left = offset)
        binding.duckAiWebSettingsItem.setOnClickListener { viewModel.onDuckAiWebSettingsClicked() }
        inputScreenSettingsBinding.duckAiWebSettings.isVisible = viewState.isDuckAiWebSettingsVisible && viewState.isNativeControlsEnabled
        inputScreenSettingsBinding.duckAiWebSettings.setOnClickListener { viewModel.onDuckAiWebSettingsClicked() }

        renderSearchSettingsSection(viewState)

        inputScreenSettingsBinding.duckAiInputScreenWithoutAiContainer.setOnClickListener {
            viewModel.onDuckAiInputScreenWithoutAiSelected()
        }
        inputScreenSettingsBinding.duckAiInputScreenWithAiContainer.setOnClickListener {
            viewModel.onDuckAiInputScreenWithAiSelected()
        }
    }

    private fun moveInputScreenSettingsToEnd() {
        if (inputScreenSettingsMovedToEnd) return
        val container = inputScreenSettingsBinding.root
        val parent = container.parent as? ViewGroup ?: return
        parent.removeView(container)
        parent.addView(container)
        // Keep the "Use DuckDuckGo Without AI" item as the very last item after the input screen
        // settings block has been moved to the end.
        val noAiItem = binding.duckAINoAiItem
        (noAiItem.parent as? ViewGroup)?.let { noAiParent ->
            noAiParent.removeView(noAiItem)
            noAiParent.addView(noAiItem)
        }
        inputScreenSettingsMovedToEnd = true
    }

    private fun renderSearchSettingsSection(viewState: ViewState) {
        with(binding) {
            if (viewState.isSearchSectionVisible) {
                with(showDuckChatSearchSettingsLink) {
                    isVisible = true
                    setPrimaryText(
                        if (viewState.isNativeControlsEnabled) {
                            getString(R.string.duckAiSearchAssistSettingsTitle)
                        } else {
                            getString(R.string.duck_chat_assist_settings_title)
                        },
                    )
                    setSecondaryText(
                        if (viewState.isNativeControlsEnabled) {
                            getString(viewState.searchAssistVisibility.toDisplayNameRes())
                        } else {
                            getString(R.string.duck_chat_assist_settings_description)
                        },
                    )
                    setOnClickListener {
                        viewModel.duckChatSearchAISettingsClicked()
                    }
                }

                searchSettingsSectionHeader.isVisible = true

                with(duckAiHideAiGeneratedImagesLink) {
                    isVisible = true
                    // When native controls are on the row reflects the current On/Off state and opens the
                    // native dialog; otherwise it keeps its static description and opens the SERP webview.
                    if (viewState.isNativeControlsEnabled) {
                        setSecondaryText(getString(viewState.hideAiGeneratedImages.toDisplayNameRes()))
                    }
                    setOnClickListener {
                        viewModel.onDuckAiHideAiGeneratedImagesClicked()
                    }
                }
            } else {
                inputScreenSettingsBinding.divider2.isGone = true
                searchSettingsSectionHeader.isGone = true
                showDuckChatSearchSettingsLink.isGone = true
                duckAiHideAiGeneratedImagesLink.isGone = true
            }

            // When native controls are enabled the block (with its own Duck.ai header) moves to the end,
            // so the search-settings section header is redundant and should be hidden.
            if (viewState.isNativeControlsEnabled) {
                searchSettingsSectionHeader.isGone = true
            }
        }
    }

    private fun processCommand(command: DuckChatSettingsViewModel.Command) {
        when (command) {
            is DuckChatSettingsViewModel.Command.OpenLink -> {
                if (settingsPageFeature.embeddedSettingsWebView().isEnabled()) {
                    globalActivityStarter.start(
                        this,
                        SettingsWebViewScreenWithParams(
                            url = command.link,
                            screenTitle = getString(command.titleRes),
                        ),
                    )
                } else {
                    globalActivityStarter.start(
                        this,
                        WebViewActivityWithParams(
                            url = command.link,
                            screenTitle = getString(R.string.duck_chat_title),
                        ),
                    )
                }
            }
            is DuckChatSettingsViewModel.Command.OpenLinkInNewTab -> {
                startActivity(browserNav.openInNewTab(this@DuckChatSettingsActivity, command.link))
            }

            is DuckChatSettingsViewModel.Command.OpenShortcutSettings -> {
                val intent = Intent(this, DuckAiShortcutSettingsActivity::class.java)
                startActivity(intent)
            }

            is DuckChatSettingsViewModel.Command.OpenBrowserAccessSettings -> {
                startActivity(Intent(this, BrowserAccessSettingsActivity::class.java))
            }

            is DuckChatSettingsViewModel.Command.LaunchFeedback -> {
                globalActivityStarter.start(this, FeedbackScreenNoParams)
            }

            is DuckChatSettingsViewModel.Command.ShowDefaultTogglePositionDialog -> {
                showDefaultTogglePositionDialog(command.currentPosition)
            }

            is DuckChatSettingsViewModel.Command.ShowSearchAssistDialog -> {
                showSearchAssistVisibilityDialog(command.currentVisibility)
            }

            is DuckChatSettingsViewModel.Command.ShowHideAiGeneratedImagesDialog -> {
                showHideAiGeneratedImagesDialog(command.current)
            }

            is DuckChatSettingsViewModel.Command.OpenDuckAiWebSettings -> {
                startActivity(browserNav.openInNewTab(this@DuckChatSettingsActivity, command.url))
            }

            is DuckChatSettingsViewModel.Command.ShowResponseNotificationsEnabled -> {
                inputScreenSettingsBinding.duckAiResponseNotifications.quietlySetIsChecked(command.enabled, responseNotificationsToggleListener)
            }
        }
    }

    private fun showDefaultTogglePositionDialog(currentPosition: DefaultTogglePosition) {
        RadioListAlertDialogBuilder(this)
            .setTitle(R.string.duckAiDefaultTogglePositionTitle)
            .setOptions(
                listOf(
                    R.string.duckAiDefaultTogglePositionSearch,
                    R.string.duckAiDefaultTogglePositionDuckAi,
                    R.string.duckAiDefaultTogglePositionLastUsed,
                ),
                currentPosition.getOptionIndex(),
            )
            .setPositiveButton(CommonR.string.dialogSave)
            .setNegativeButton(CommonR.string.cancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        viewModel.onDefaultTogglePositionSelected(selectedItem.getDefaultTogglePositionForIndex())
                    }
                },
            ).show()
    }

    // The order Search Assist options are presented in the dialog. Change this freely — pre-selection and
    // the chosen result are both derived from this list, so they stay in sync. It is independent of the
    // SERP `kbe` encoding, which only governs how the web value is read.
    private val searchAssistVisibilityOptions: List<SearchAssistVisibility> = listOf(
        SearchAssistVisibility.NEVER,
        SearchAssistVisibility.ON_DEMAND,
        SearchAssistVisibility.SOMETIMES,
        SearchAssistVisibility.OFTEN,
    )

    @StringRes
    private fun SearchAssistVisibility.toDisplayNameRes(): Int =
        when (this) {
            SearchAssistVisibility.NEVER -> R.string.duckAiSearchAssistVisibilityNever
            SearchAssistVisibility.ON_DEMAND -> R.string.duckAiSearchAssistVisibilityOnDemand
            SearchAssistVisibility.SOMETIMES -> R.string.duckAiSearchAssistVisibilitySometimes
            SearchAssistVisibility.OFTEN -> R.string.duckAiSearchAssistVisibilityOften
        }

    private fun showSearchAssistVisibilityDialog(currentVisibility: SearchAssistVisibility) {
        // `options` is the single source of truth for the dialog's order. RadioListAlertDialogBuilder
        // assigns radio ids as (listIndex + 1); deriving both the pre-selected id and the chosen result
        // from this same list keeps them correct no matter how the options are ordered.
        val options = searchAssistVisibilityOptions
        RadioListAlertDialogBuilder(this)
            .setTitle(R.string.duckAiSearchAssistVisibilityTitle)
            .setMessage(R.string.duckAiSearchAssistVisibilitySubtitle)
            .setOptions(
                options.map { it.toDisplayNameRes() },
                options.indexOf(currentVisibility).takeIf { index -> index >= 0 }?.plus(1),
            )
            .setPositiveButton(CommonR.string.dialogSave)
            .setNegativeButton(CommonR.string.cancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        options.getOrNull(selectedItem - 1)?.let {
                            viewModel.onSearchAssistVisibilitySelected(it)
                        }
                    }
                },
            ).show()
    }

    // The order Hide AI-Generated Images options are presented in the dialog. Pre-selection and the chosen
    // result are both derived from this list, so they stay in sync independently of the SERP `kbj` encoding.
    private val hideAiGeneratedImagesOptions: List<HideAiGeneratedImages> = listOf(
        HideAiGeneratedImages.ON,
        HideAiGeneratedImages.OFF,
    )

    @StringRes
    private fun HideAiGeneratedImages.toDisplayNameRes(): Int =
        when (this) {
            HideAiGeneratedImages.ON -> CommonR.string.on
            HideAiGeneratedImages.OFF -> CommonR.string.off
        }

    private fun showHideAiGeneratedImagesDialog(current: HideAiGeneratedImages) {
        val options = hideAiGeneratedImagesOptions
        RadioListAlertDialogBuilder(this)
            .setTitle(R.string.duckAiDialogHideAiGeneratedImagesTitle)
            .setClickableMessage(
                getText(R.string.duckAiDialogHideAiGeneratedImagesDescription),
                "learn_more",
            ) {
                viewModel.onHideAiGeneratedImagesLearnMoreClicked()
            }
            .setOptions(
                options.map { it.toDisplayNameRes() },
                options.indexOf(current).takeIf { index -> index >= 0 }?.plus(1),
            )
            .setPositiveButton(CommonR.string.dialogSave)
            .setNegativeButton(CommonR.string.cancel)
            .addEventListener(
                object : RadioListAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked(selectedItem: Int) {
                        options.getOrNull(selectedItem - 1)?.let {
                            viewModel.onHideAiGeneratedImagesSelected(it)
                        }
                    }
                },
            ).show()
    }

    private fun configureInputScreenToggle(
        withoutAi: InputScreenToggleButton,
        withAi: InputScreenToggleButton,
    ) = with(inputScreenSettingsBinding) {
        val context = this@DuckChatSettingsActivity
        duckAiInputScreenToggleWithoutAiImage.setImageDrawable(ContextCompat.getDrawable(context, withoutAi.imageRes))
        duckAiInputScreenToggleWithoutAiCheck.setImageDrawable(ContextCompat.getDrawable(context, withoutAi.checkRes))

        duckAiInputScreenToggleWithAiImage.setImageDrawable(ContextCompat.getDrawable(context, withAi.imageRes))
        duckAiInputScreenToggleWithAiCheck.setImageDrawable(ContextCompat.getDrawable(context, withAi.checkRes))
    }

    private sealed class InputScreenToggleButton(
        isActive: Boolean,
    ) {
        abstract val imageRes: Int

        val checkRes: Int =
            if (isActive) {
                CommonR.drawable.ic_check_accent_24
            } else {
                CommonR.drawable.ic_shape_circle_disabled_24
            }

        class WithoutAi(
            isActive: Boolean,
            isLightMode: Boolean,
        ) : InputScreenToggleButton(isActive) {
            override val imageRes: Int =
                when {
                    isActive && isLightMode -> R.drawable.searchbox_withoutai_active
                    isActive && !isLightMode -> R.drawable.searchbox_withoutai_active_dark
                    !isActive && isLightMode -> R.drawable.searchbox_withoutai_inactive
                    else -> R.drawable.searchbox_withoutai_inactive_dark
                }
        }

        class WithAi(
            isActive: Boolean,
            isLightMode: Boolean,
        ) : InputScreenToggleButton(isActive) {
            override val imageRes: Int =
                when {
                    isActive && isLightMode -> R.drawable.searchbox_withai_active
                    isActive && !isLightMode -> R.drawable.searchbox_withai_active_dark
                    !isActive && isLightMode -> R.drawable.searchbox_withai_inactive
                    else -> R.drawable.searchbox_withai_inactive_dark
                }
        }
    }

    private fun updateWidgets() {
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
        sendBroadcast(intent)
    }

    private fun duckChatSettingsViewModel(activityParams: GlobalActivityStarter.ActivityParams): DuckChatSettingsViewModel = ViewModelProvider.create(
        store = viewModelStore,
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>) = duckChatSettingsViewModelFactory.create(activityParams) as T
        },
        extras = this.defaultViewModelCreationExtras,
    )[DuckChatSettingsViewModel::class.java]
}
