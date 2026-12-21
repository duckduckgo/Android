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

package com.duckduckgo.app.onboarding.ui.page.welcome

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.ViewGroupCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ContentOnboardingWelcomePageBinding
import com.duckduckgo.app.browser.defaultbrowsing.DefaultBrowserSystemSettings
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.onboarding.ui.OnboardingActivity
import com.duckduckgo.app.onboarding.ui.page.OnboardingBackgroundAnimator
import com.duckduckgo.app.onboarding.ui.page.OnboardingPageFragment
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.BackgroundControllerImpl
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.CardAnchorControllerImpl
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.CardAnchorResolver
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.CardArrowControllerImpl
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.CardStageImpl
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.ContentControllerImpl
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.DialogRenderEngine
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.EmbellishmentControllerImpl
import com.duckduckgo.app.onboarding.ui.page.welcome.engine.StepIndicatorControllerImpl
import com.duckduckgo.app.onboardingquicksetup.ui.QuickSetupAddressBarPositionBottomSheet
import com.duckduckgo.app.onboardingquicksetup.ui.QuickSetupSearchOptionsBottomSheet
import com.duckduckgo.app.onboardingquicksetup.ui.RemoveWidgetInstructionsBottomSheet
import com.duckduckgo.app.widget.AddWidgetLauncher
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.autofill.api.AutofillImportLaunchSource.Onboarding
import com.duckduckgo.autofill.api.ImportPasswords
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsParams
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsRequest
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.ui.store.AppTheme
import com.duckduckgo.common.ui.view.dialog.DaxAlertDialog
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.FragmentViewModelFactory
import com.duckduckgo.common.utils.device.DeviceInfo
import com.duckduckgo.common.utils.device.isTablet
import com.duckduckgo.di.scopes.FragmentScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(FragmentScope::class)
class WelcomePageFragment : OnboardingPageFragment(R.layout.content_onboarding_welcome_page) {

    @Inject
    lateinit var viewModelFactory: FragmentViewModelFactory

    @Inject
    lateinit var appBuildConfig: AppBuildConfig

    @Inject
    lateinit var deviceInfo: DeviceInfo

    @Inject
    lateinit var appTheme: AppTheme

    @Inject
    lateinit var appBrandDesignUpdateToggles: AppBrandDesignUpdateToggles

    @Inject
    lateinit var addWidgetLauncher: AddWidgetLauncher

    @Inject
    lateinit var importPasswords: ImportPasswords

    private val binding: ContentOnboardingWelcomePageBinding by viewBinding()
    private val viewModel by lazy {
        ViewModelProvider(this, viewModelFactory)[WelcomePageViewModel::class.java]
    }

    private var engine: DialogRenderEngine? = null
    private var intro: OnboardingIntroChoreographer? = null
    private var passwordImportErrorDialog: DaxAlertDialog? = null

    /** Fed to the embellishment controller's fit corrector; kept in sync by the window-insets listener below. */
    private var cardBottomInsetPx = 0

    private val requestNotificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.notificationPermissionFlowFinished(granted)
    }

    private val defaultBrowserRoleManagerDialog = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onDefaultBrowserSet()
        } else {
            viewModel.onDefaultBrowserNotSet()
        }
    }

    private val quickSetupDefaultBrowserRoleManagerDialog = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onQuickSetupDefaultBrowserSet()
        } else {
            viewModel.onQuickSetupDefaultBrowserNotSet()
        }
    }

    // Shared by the role dialog and the system settings fallback: either way the step moves on once the user is
    // back, whatever they chose there.
    private val migrationDefaultBrowserPrompt = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.onMigrationDefaultBrowserPromptFinished()
    }

    private lateinit var passwordImport: ActivityResultLauncher<ImportPasswordsRequest>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().enableEdgeToEdge()
        passwordImport = registerForActivityResult(importPasswords.importContract()) { result ->
            viewModel.onPasswordImportResult(result)
        }
    }

    override fun onGetLayoutInflater(savedInstanceState: Bundle?): LayoutInflater {
        val inflater = super.onGetLayoutInflater(savedInstanceState)
        val themeRes = if (appTheme.isLightModeEnabled()) {
            CommonR.style.Theme_DuckDuckGo_Light_Onboarding
        } else {
            CommonR.style.Theme_DuckDuckGo_Dark_Onboarding
        }
        return inflater.cloneInContext(ContextThemeWrapper(inflater.context, themeRes))
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ViewGroupCompat.installCompatInsetsDispatch(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.daxDialogCta.root) { v, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            v.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = insets.top
            }
            // Under adjustResize, systemBars().bottom already includes the keyboard height while the IME shows,
            // which would leave the card measuring against a gap that is about to disappear. Unless the focus is
            // inside the card: reserving the keyboard's height is then what keeps the card's content scrollable.
            val cardOwnsTheKeyboard = v.findFocus() != null
            if (!windowInsets.isVisible(WindowInsetsCompat.Type.ime()) || cardOwnsTheKeyboard) {
                cardBottomInsetPx = insets.bottom + DIALOG_BOTTOM_INSET_GAP_DP.toPx()
            }
            windowInsets
        }

        val cardAnchor = CardAnchorControllerImpl(binding, CardAnchorResolver(deviceInfo.isTablet()))

        intro = OnboardingIntroChoreographer(binding)

        engine = DialogRenderEngine(
            content = ContentControllerImpl(
                binding = binding.daxDialogCta,
                contentValues = viewModel.contentValues,
                onBeforeContentBound = viewModel::onBeforeContentBound,
                isLightMode = { appTheme.isLightModeEnabled() },
                isAddressBarRebrandEnabled = { appBrandDesignUpdateToggles.addressBar().isEnabled() },
            ),
            cardStage = CardStageImpl(binding),
            background = BackgroundControllerImpl(
                OnboardingBackgroundAnimator(
                    backgroundPrimary = binding.backgroundPrimary,
                    backgroundSecondary = binding.backgroundSecondary,
                ),
            ),
            embellishments = EmbellishmentControllerImpl(
                binding = binding,
                // A decoration that stops fitting leaves the card anchored to a hidden view, so re-run the same
                // anchor rule the render applies, which drops the arrow's depth along with it.
                onDecorationHidden = { cardAnchor.apply(null) },
                cardBottomInsetPx = { cardBottomInsetPx },
            ),
            cardAnchor = cardAnchor,
            cardArrow = CardArrowControllerImpl(binding.daxDialogCta.cardView),
            stepIndicator = StepIndicatorControllerImpl(binding.daxDialogCta.stepIndicator),
            emit = viewModel::onEvent,
            execute = viewModel::onContentInteraction,
            // While an entrance runs the card container swallows its children's touches, so a tap anywhere on the
            // card lands on the tap-to-skip listener below instead of a picker consuming it.
            onAnimatingChanged = { animating -> binding.daxDialogCta.cardContainer.interceptChildTouches = animating },
        )

        binding.root.setOnClickListener { engine?.skipRunningAnimations() }
        binding.daxDialogCta.cardContainer.setOnClickListener { engine?.skipRunningAnimations() }

        viewModel.viewState
            .flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .onEach { state ->
                when (val screen = state.screen) {
                    is WelcomePageViewModel.Screen.Intro -> showIntro(screen)
                    is WelcomePageViewModel.Screen.Dialog -> renderDialog(screen)
                    WelcomePageViewModel.Screen.None -> intro?.dismissUnplayed()
                    null -> Unit
                }
                renderPasswordImportError(state.showPasswordImportError)
            }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        viewModel.commands
            .flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .onEach { command -> handleCommand(command) }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        registerQuickSetupBottomSheetResultListeners()
    }

    private fun registerQuickSetupBottomSheetResultListeners() {
        childFragmentManager.setFragmentResultListener(
            QuickSetupAddressBarPositionBottomSheet.REQUEST_KEY,
            viewLifecycleOwner,
        ) { _, bundle ->
            val selectedName = bundle.getString(QuickSetupAddressBarPositionBottomSheet.RESULT_KEY_SELECTED_POSITION)
                ?: return@setFragmentResultListener
            viewModel.onAddressBarBottomSheetResult(OmnibarType.valueOf(selectedName))
        }
        childFragmentManager.setFragmentResultListener(
            QuickSetupSearchOptionsBottomSheet.REQUEST_KEY,
            viewLifecycleOwner,
        ) { _, bundle ->
            viewModel.onSearchOptionsBottomSheetResult(withAi = bundle.getBoolean(QuickSetupSearchOptionsBottomSheet.RESULT_KEY_WITH_AI))
        }
        childFragmentManager.setFragmentResultListener(
            RemoveWidgetInstructionsBottomSheet.REQUEST_KEY,
            viewLifecycleOwner,
        ) { _, _ ->
            viewModel.syncQuickSetupSwitches()
        }
    }

    private fun showIntro(screen: WelcomePageViewModel.Screen.Intro) {
        when (screen) {
            is WelcomePageViewModel.Screen.Intro.Play -> {
                viewModel.onIntroAnimationStarted()
                intro?.play(withDuckAi = screen.withDuckAi) { viewModel.onIntroAnimationFinished() }
            }
            is WelcomePageViewModel.Screen.Intro.Restore -> {
                if (intro?.restore(withDuckAi = screen.withDuckAi) == true) viewModel.onIntroAnimationFinished()
            }
        }
    }

    private fun renderDialog(screen: WelcomePageViewModel.Screen.Dialog) {
        val engine = engine ?: return

        // A retained view model emits before a recreated view has been laid out, and the decoration fit
        // check measures the root's height, so measuring at 0 would hide the decoration for good.
        if (!binding.root.isLaidOut) {
            binding.root.doOnLayout {
                // isLaidOut is only set after the layout listeners have run, it still reads false from in here,
                // so we need to dispatch to a separate function
                (viewModel.viewState.value.screen as? WelcomePageViewModel.Screen.Dialog)?.let { render(engine, it) }
            }
            return
        }

        render(engine, screen)
    }

    private fun render(
        engine: DialogRenderEngine,
        screen: WelcomePageViewModel.Screen.Dialog,
    ) {
        // Not gated on animateEntry: a render that does not animate must still take the background over
        // from the choreographer, or the intro visuals stay behind the dialog.
        intro?.clearForDialog()
        engine.render(
            screen.stepId,
            screen.config,
            animate = screen.animateEntry,
        )
        viewModel.onDialogRendered(screen.stepId)
    }

    private fun handleCommand(command: WelcomePageViewModel.Command) {
        when (command) {
            WelcomePageViewModel.Command.RequestNotificationPermissions -> requestNotificationsPermissions()
            is WelcomePageViewModel.Command.ShowDefaultBrowserDialog ->
                defaultBrowserRoleManagerDialog.launch(command.intent)
            WelcomePageViewModel.Command.LaunchAddWidgetPrompt ->
                addWidgetLauncher.launchAddWidget(requireContext())
            WelcomePageViewModel.Command.Finish -> onContinuePressed()
            is WelcomePageViewModel.Command.FinishAndSubmitSearchQuery ->
                (activity as? OnboardingActivity)?.finishAndSubmitSearchQuery(command.query)
            is WelcomePageViewModel.Command.FinishAndSubmitChatPrompt ->
                (activity as? OnboardingActivity)?.finishAndSubmitChatPrompt(command.prompt, command.model)
            WelcomePageViewModel.Command.OnboardingSkipped -> onSkipPressed()
            WelcomePageViewModel.Command.HandOffToBrowserActivity ->
                (activity as? OnboardingActivity)?.handOffToBrowserActivity()
            is WelcomePageViewModel.Command.ShowQuickSetupDefaultBrowserDialog ->
                quickSetupDefaultBrowserRoleManagerDialog.launch(command.intent)
            WelcomePageViewModel.Command.OpenDefaultBrowserSystemSettings -> openDefaultBrowserSystemSettings()
            WelcomePageViewModel.Command.ShowRemoveWidgetBottomSheet ->
                RemoveWidgetInstructionsBottomSheet().show(childFragmentManager, RemoveWidgetInstructionsBottomSheet.TAG)
            is WelcomePageViewModel.Command.ShowQuickSetupAddressBarPositionBottomSheet ->
                QuickSetupAddressBarPositionBottomSheet
                    .newInstance(initialSelection = command.initialSelection, showSplitOption = command.showSplitOption)
                    .show(childFragmentManager, QuickSetupAddressBarPositionBottomSheet.TAG)
            is WelcomePageViewModel.Command.ShowQuickSetupSearchOptionsBottomSheet ->
                QuickSetupSearchOptionsBottomSheet
                    .newInstance(initialWithAi = command.initialWithAi)
                    .show(childFragmentManager, QuickSetupSearchOptionsBottomSheet.TAG)
            WelcomePageViewModel.Command.LaunchPasswordImport -> launchPasswordImport()
            is WelcomePageViewModel.Command.ShowMigrationDefaultBrowserDialog -> launchMigrationDefaultBrowserPrompt(command.intent)
            WelcomePageViewModel.Command.OpenMigrationDefaultBrowserSettings ->
                launchMigrationDefaultBrowserPrompt(DefaultBrowserSystemSettings.intent())
            WelcomePageViewModel.Command.FinishToBrowser -> (activity as? OnboardingActivity)?.handOffToBrowserActivity()
        }
    }

    private fun launchPasswordImport() {
        viewLifecycleOwner.lifecycleScope.launch {
            importPasswords.launchImport(ImportPasswordsParams(Onboarding), passwordImport)
        }
    }

    private fun renderPasswordImportError(visible: Boolean) {
        if (!visible) {
            passwordImportErrorDialog?.dismiss()
            passwordImportErrorDialog = null
            return
        }
        if (passwordImportErrorDialog?.isShowing() == true) return
        passwordImportErrorDialog = TextAlertDialogBuilder(requireContext())
            .setTitle(R.string.preOnboardingImportErrorTitle)
            .setMessage(R.string.preOnboardingImportErrorBody)
            .setPositiveButton(R.string.preOnboardingImportErrorRetry)
            .setNegativeButton(CommonR.string.cancel)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onPasswordImportRetry()
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onPasswordImportErrorCancelled()
                    }

                    override fun onDialogCancelled() {
                        viewModel.onPasswordImportErrorDismissed()
                    }
                },
            )
            .also { it.show() }
    }

    private fun openDefaultBrowserSystemSettings() {
        try {
            startActivity(DefaultBrowserSystemSettings.intent())
        } catch (e: ActivityNotFoundException) {
            val errorMessage = getString(R.string.cannotLaunchDefaultAppSettings)
            logcat(WARN) { "$errorMessage: ${e.asLog()}" }
            Toast.makeText(requireContext(), errorMessage, Toast.LENGTH_SHORT).show()
            // No activity launches, so the resume-driven resync never arrives for this attempt.
            viewModel.syncQuickSetupSwitches()
        }
    }

    private fun launchMigrationDefaultBrowserPrompt(intent: Intent) {
        try {
            migrationDefaultBrowserPrompt.launch(intent)
        } catch (e: ActivityNotFoundException) {
            onMigrationDefaultBrowserPromptNotLaunched(e)
        } catch (e: SecurityException) {
            onMigrationDefaultBrowserPromptNotLaunched(e)
        }
    }

    private fun onMigrationDefaultBrowserPromptNotLaunched(e: Exception) {
        logcat(WARN) { "Cannot open the default browser prompt: ${e.asLog()}" }
        // Nothing launched, so no result will arrive to move the step on.
        viewModel.onMigrationDefaultBrowserPromptFinished()
    }

    @SuppressLint("InlinedApi")
    private fun requestNotificationsPermissions() {
        if (appBuildConfig.sdkInt >= 33) {
            viewModel.notificationRuntimePermissionRequested()
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.notificationPermissionFlowFinished(granted = null)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // Detach the window before it goes; the view model keeps the flag so the next view puts the alert back.
        passwordImportErrorDialog?.dismiss()
        passwordImportErrorDialog = null
        engine?.release()
        engine = null
        intro?.release()
        intro = null
    }

    private companion object {
        const val DIALOG_BOTTOM_INSET_GAP_DP = 16
    }
}
