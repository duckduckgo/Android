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

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.defaultbrowsing.DefaultBrowserDetector
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.global.DefaultRoleBrowserDialog
import com.duckduckgo.app.global.install.AppInstallStore
import com.duckduckgo.app.onboarding.CustomAiOnboardingStore
import com.duckduckgo.app.onboarding.OnboardingExperimentMetrics
import com.duckduckgo.app.onboarding.orchestrator.DeviceMigrationPlanProvider.Companion.MIGRATION_PLAN_ID
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingActivityDialog
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingActivityStep
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingEvent
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingPlanProvider.Companion.ROOT_PLAN_ID
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingResult
import com.duckduckgo.app.onboarding.orchestrator.PasswordImportOutcome
import com.duckduckgo.app.onboarding.orchestrator.PasswordImportResult
import com.duckduckgo.app.onboarding.orchestrator.PendingOnboardingStarter
import com.duckduckgo.app.onboarding.orchestrator.stepIndicatorProgress
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.widget.ui.WidgetCapabilities
import com.duckduckgo.autofill.api.ImportPasswords
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsResult
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsStatus
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.onboarding.api.LinearOnboardingHost
import com.duckduckgo.onboarding.api.LinearOnboardingOrchestrator
import com.duckduckgo.onboarding.api.LinearOnboardingState
import com.duckduckgo.onboarding.api.LinearOnboardingStepId
import com.duckduckgo.onboarding.api.OnboardingSingleChoiceDataPlugin.Option
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@SuppressLint("StaticFieldLeak")
@ContributesViewModel(FragmentScope::class)
class WelcomePageViewModel @Inject constructor(
    private val orchestrator: LinearOnboardingOrchestrator,
    private val pendingOnboardingStarter: PendingOnboardingStarter,
    private val dialogConfigResolver: DialogConfigResolver,
    private val shownPixels: OnboardingDialogShownPixels,
    private val dispatchers: DispatcherProvider,
    private val defaultBrowserDetector: DefaultBrowserDetector,
    private val widgetCapabilities: WidgetCapabilities,
    private val defaultRoleBrowserDialog: DefaultRoleBrowserDialog,
    private val context: Context,
    private val pixel: Pixel,
    private val appInstallStore: AppInstallStore,
    private val customAiOnboardingStore: CustomAiOnboardingStore,
    private val importPasswords: ImportPasswords,
    private val onboardingExperimentMetrics: OnboardingExperimentMetrics,
) : ViewModel() {

    data class ViewState(
        val screen: Screen? = null,
        val showPasswordImportError: Boolean = false,
    )

    sealed interface Screen {

        sealed interface Intro : Screen {
            val withDuckAi: Boolean

            data class Play(override val withDuckAi: Boolean) : Intro

            /**
             * A view already started the intro.
             * Ignore this state if the view played the intro, snap to end state if the view hasn't (for example, when recreated).
             */
            data class Restore(override val withDuckAi: Boolean) : Intro
        }

        data class Dialog(
            val stepId: LinearOnboardingStepId,
            val config: DialogConfig,
            val animateEntry: Boolean,
        ) : Screen

        /**
         * The flow is on a step this view draws nothing for and there is no earlier screen to keep showing, which
         * only happens on a fresh view model, for example after a mid-flow re-entry.
         */
        data object None : Screen
    }

    sealed interface Command {
        data object RequestNotificationPermissions : Command
        data class ShowDefaultBrowserDialog(val intent: Intent) : Command
        data object LaunchAddWidgetPrompt : Command
        data object Finish : Command
        data class FinishAndSubmitSearchQuery(val query: String) : Command
        data class FinishAndSubmitChatPrompt(
            val prompt: String,
            val model: Option?,
        ) : Command
        data object OnboardingSkipped : Command
        data object HandOffToBrowserActivity : Command
        data class ShowQuickSetupDefaultBrowserDialog(val intent: Intent) : Command
        data object OpenDefaultBrowserSystemSettings : Command
        data object ShowRemoveWidgetBottomSheet : Command
        data class ShowQuickSetupAddressBarPositionBottomSheet(
            val initialSelection: OmnibarType,
            val showSplitOption: Boolean,
        ) : Command
        data class ShowQuickSetupSearchOptionsBottomSheet(val initialWithAi: Boolean) : Command
        data object LaunchPasswordImport : Command
        data class ShowMigrationDefaultBrowserDialog(val intent: Intent) : Command
        data object OpenMigrationDefaultBrowserSettings : Command

        /** Leaves onboarding for the browser without completing the new-user onboarding pages. */
        data object FinishToBrowser : Command
    }

    private val _viewState = MutableStateFlow(ViewState())
    val viewState = _viewState.asStateFlow()

    private val _commands = Channel<Command>(1, DROP_OLDEST)
    val commands: Flow<Command> = _commands.receiveAsFlow()

    /** Live state for stateful screens; survives rotation with this view model, exposed for the fragment's binders. */
    val contentValues = ContentValueStore()

    /** Last step id a [DialogConfig] was published for; drives the [ViewState.animateEntry] policy. */
    private var lastPresentedStepId: LinearOnboardingStepId? = null

    private var notificationPermissionFlowStarted = false

    private var addWidgetPromptFlowStarted = false

    private var quickSetupDefaultBrowserDialogShown = false

    private var passwordImportJob: Job? = null

    private val savedPasswordsResult = MutableStateFlow<PasswordImportResult.Terminal?>(null)

    private var importOutcomeJob: Job? = null

    private var migrationDefaultBrowserPromptOpen = false

    init {
        start()
    }

    fun onEvent(event: NewUserOnboardingEvent) {
        if (event == NewUserOnboardingEvent.MigrationSetDefaultBrowserRequested) requestMigrationDefaultBrowser()
        emit(event)
    }

    fun onContentInteraction(interaction: ContentInteraction) {
        when (interaction) {
            is ContentInteraction.SubmitInputPreview -> emit(
                NewUserOnboardingEvent.InputDemoQuerySubmitted(
                    query = interaction.query,
                    isChat = interaction.isChat,
                    fromSuggestion = interaction.fromSuggestion,
                ),
            )

            ContentInteraction.QuickSetupEditAddressBarPosition -> {
                val screen = currentQuickSetup() ?: return
                viewModelScope.launch {
                    _commands.send(
                        Command.ShowQuickSetupAddressBarPositionBottomSheet(
                            initialSelection = screen.state.value.addressBarPosition,
                            showSplitOption = screen.content.showSplitOption,
                        ),
                    )
                }
            }

            ContentInteraction.QuickSetupEditSearchOptions -> {
                val screen = currentQuickSetup() ?: return
                viewModelScope.launch {
                    _commands.send(Command.ShowQuickSetupSearchOptionsBottomSheet(initialWithAi = screen.state.value.withAi))
                }
            }

            // The switch has already flipped itself, so the store has to record that before any side effect: a
            // later corrective write of the old value (declined system dialog, resume resync) would otherwise be
            // deduped as a no-change and never reach the binder.
            is ContentInteraction.QuickSetupSetDefaultBrowser -> {
                currentQuickSetup()?.state?.update { it.copy(defaultBrowserChecked = interaction.checked) }
                if (interaction.checked) requestDefaultBrowser() else openDefaultBrowserSettings()
            }

            is ContentInteraction.QuickSetupAddWidget -> {
                currentQuickSetup()?.state?.update { it.copy(widgetChecked = interaction.checked) }
                viewModelScope.launch {
                    _commands.send(if (interaction.checked) Command.LaunchAddWidgetPrompt else Command.ShowRemoveWidgetBottomSheet)
                }
            }

            is ContentInteraction.SelectSingleChoiceOption -> emit(NewUserOnboardingEvent.SingleChoiceConfirmed(interaction.option))
        }
    }

    fun onBeforeContentBound(
        stepId: LinearOnboardingStepId,
        content: ContentConfig,
    ) {
        if (content is ContentConfig.ImportComplete) {
            resolveImportOutcome(contentValues.contentState(stepId, content))
        }
    }

    fun onDialogRendered(stepId: LinearOnboardingStepId) {
        _viewState.update { state ->
            val screen = state.screen
            // The dialog for this step has been rendered.
            // Disable entry animation for potential re-draws (like config change/rotation).
            if (screen is Screen.Dialog && screen.stepId == stepId) {
                state.copy(screen = screen.copy(animateEntry = false))
            } else {
                state
            }
        }
    }

    fun onIntroAnimationStarted() {
        _viewState.update { state ->
            val screen = state.screen
            if (screen is Screen.Intro.Play) {
                state.copy(screen = Screen.Intro.Restore(withDuckAi = screen.withDuckAi))
            } else {
                state
            }
        }
    }

    fun onIntroAnimationFinished() = emit(NewUserOnboardingEvent.IntroAnimationFinished)

    fun onResume() {
        syncQuickSetupSwitches()
        checkAddWidgetPromptResult()
    }

    fun notificationPermissionFlowFinished(granted: Boolean?) {
        if (granted == true && !isMigrationRun()) {
            pixel.fire(AppPixelName.NOTIFICATIONS_ENABLED, mapOf(PixelParameter.FROM_ONBOARDING to true.toString()))
        }
        emit(NewUserOnboardingEvent.NotificationPermissionFinished(granted = granted))
    }

    /**
     * Fires as the runtime permission dialog is about to be requested. That dialog is the screen for this step,
     * so this doubles as its shown signal.
     */
    fun notificationRuntimePermissionRequested() {
        if (!isMigrationRun()) pixel.fire(AppPixelName.NOTIFICATION_RUNTIME_PERMISSION_SHOWN)
        emit(NewUserOnboardingEvent.Presented)
    }

    fun onDefaultBrowserSet() {
        recordDefaultBrowserDialogResult(isSet = true)
        emit(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = true))
    }

    fun onDefaultBrowserNotSet() {
        recordDefaultBrowserDialogResult(isSet = false)
        emit(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
    }

    /**
     * The system prompt opened for the migration default-browser step has closed, however it ended: set, cancelled,
     * another browser chosen, dismissed, back from the system settings, or never launched at all. The step waits
     * for this, so every outcome has to report here or the user is left on it.
     */
    fun onMigrationDefaultBrowserPromptFinished() {
        migrationDefaultBrowserPromptOpen = false
        viewModelScope.launch {
            val isDefault = withContext(dispatchers.io()) { defaultBrowserDetector.isDefaultBrowser() }
            orchestrator.onEvent(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = isDefault))
        }
    }

    fun onAddressBarBottomSheetResult(type: OmnibarType) {
        currentQuickSetup()?.state?.update { it.copy(addressBarPosition = type) }
    }

    fun onSearchOptionsBottomSheetResult(withAi: Boolean) {
        currentQuickSetup()?.state?.update { it.copy(withAi = withAi) }
    }

    /** Quick setup's own default-browser prompt: it never advances the step, which only moves on confirmation. */
    fun onQuickSetupDefaultBrowserSet() {
        recordDefaultBrowserDialogResult(isSet = true, fireTelemetry = false)
        viewModelScope.launch { onboardingExperimentMetrics.fireDefaultBrowserSetMetric() }
    }

    fun onQuickSetupDefaultBrowserNotSet() {
        recordDefaultBrowserDialogResult(isSet = false, fireTelemetry = false)
        currentQuickSetup()?.state?.update { it.copy(defaultBrowserChecked = false) }
    }

    /**
     * Re-reads the OS state behind quick setup's two switches. Also called by the fragment when the system
     * settings intent cannot be launched, since no activity starts and no later [onResume] follows.
     */
    fun syncQuickSetupSwitches() {
        val screen = currentQuickSetup() ?: return
        viewModelScope.launch {
            val (isDefault, hasWidget) = withContext(dispatchers.io()) {
                defaultBrowserDetector.isDefaultBrowser() to widgetCapabilities.hasInstalledWidgets
            }
            screen.state.update { it.copy(defaultBrowserChecked = isDefault, widgetChecked = hasWidget) }
        }
    }

    fun checkAddWidgetPromptResult() {
        if (addWidgetPromptFlowStarted) {
            viewModelScope.launch {
                val hasWidget = withContext(dispatchers.io()) { widgetCapabilities.hasInstalledWidgets }
                addWidgetPromptFlowStarted = false
                orchestrator.onEvent(NewUserOnboardingEvent.AddWidgetFinished(widgetAdded = hasWidget))
            }
        }
    }

    fun onPasswordImportRetry() {
        dismissPasswordImportError()
        emit(NewUserOnboardingEvent.PasswordImportErrorRetryRequested)
    }

    fun onPasswordImportErrorCancelled() {
        dismissPasswordImportError()
        emit(NewUserOnboardingEvent.PasswordImportErrorCancelled)
    }

    /** The alert was cancelled without choosing: the import card underneath still offers both actions. */
    fun onPasswordImportErrorDismissed() = dismissPasswordImportError()

    fun onPasswordImportResult(result: ImportPasswordsResult) {
        when (result) {
            ImportPasswordsResult.Success -> onPasswordsReceived()
            ImportPasswordsResult.UserCancelled -> cancelPasswordImport()
            ImportPasswordsResult.Error.Transient -> showImportErrorDialog()
            ImportPasswordsResult.Error.Permanent, ImportPasswordsResult.Unavailable -> emit(
                NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.PERMANENT_ERROR),
            )
        }
    }

    private fun launchPasswordImport() {
        viewModelScope.launch { _commands.send(Command.LaunchPasswordImport) }
    }

    /** Moves to the import outcome card, which shows its loading state until [resolveImportOutcome] has the counts. */
    private fun onPasswordsReceived() {
        passwordImportJob?.cancel()
        savedPasswordsResult.value = null
        passwordImportJob = viewModelScope.launch {
            val saved = importPasswords.importStatus().filterIsInstance<ImportPasswordsStatus.Finished>().firstOrNull()
            savedPasswordsResult.value = saved?.let { PasswordImportResult.Terminal.Imported(imported = it.imported, skipped = it.skipped) }
                ?: PasswordImportResult.Terminal.Failed
        }
        emit(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.SUCCESS))
    }

    private fun resolveImportOutcome(state: MutableStateFlow<ImportCompleteContentState>) {
        if (state.value !is ImportCompleteContentState.Parsing) return
        if (importOutcomeJob?.isActive == true) return
        importOutcomeJob = viewModelScope.launch {
            val result = withTimeoutOrNull(IMPORT_STATUS_TIMEOUT) { savedPasswordsResult.filterNotNull().firstOrNull() }
                ?: PasswordImportResult.Terminal.Failed
            state.value = when (result) {
                is PasswordImportResult.Terminal.Imported -> ImportCompleteContentState.Finished(result.imported, result.skipped)
                PasswordImportResult.Terminal.Failed -> ImportCompleteContentState.Failed
            }
            emit(NewUserOnboardingEvent.PasswordImportParsed(result))
        }
    }

    private fun showImportErrorDialog() {
        _viewState.update { it.copy(showPasswordImportError = true) }
        emit(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.TRANSIENT_ERROR))
    }

    private fun dismissPasswordImportError() {
        _viewState.update { it.copy(showPasswordImportError = false) }
    }

    private fun cancelPasswordImport() {
        emit(NewUserOnboardingEvent.PasswordImportFinished(PasswordImportOutcome.CANCELLED))
    }

    private fun requestDefaultBrowser() {
        viewModelScope.launch {
            if (!quickSetupDefaultBrowserDialogShown) {
                val intent = defaultRoleBrowserDialog.createIntent(context)
                if (intent != null) {
                    quickSetupDefaultBrowserDialogShown = true
                    _commands.send(Command.ShowQuickSetupDefaultBrowserDialog(intent))
                    return@launch
                }
            }
            _commands.send(Command.OpenDefaultBrowserSystemSettings)
        }
    }

    // Records nothing against the role dialog or onboarding telemetry: this user may have been onboarded years ago.
    private fun requestMigrationDefaultBrowser() {
        if (migrationDefaultBrowserPromptOpen) return
        migrationDefaultBrowserPromptOpen = true
        viewModelScope.launch {
            val intent = defaultRoleBrowserDialog.createIntent(context)
            _commands.send(
                if (intent != null) Command.ShowMigrationDefaultBrowserDialog(intent) else Command.OpenMigrationDefaultBrowserSettings,
            )
        }
    }

    private fun isMigrationRun(): Boolean =
        (orchestrator.state.value as? LinearOnboardingState.Started)?.rootPlanId == MIGRATION_PLAN_ID

    private fun openDefaultBrowserSettings() {
        viewModelScope.launch { _commands.send(Command.OpenDefaultBrowserSystemSettings) }
    }

    private fun currentQuickSetup(): QuickSetupScreen? {
        val dialog = _viewState.value.screen as? Screen.Dialog ?: return null
        val content = dialog.config.content as? ContentConfig.QuickSetup ?: return null
        return QuickSetupScreen(content, contentValues.contentState(dialog.stepId, content))
    }

    private class QuickSetupScreen(
        val content: ContentConfig.QuickSetup,
        val state: MutableStateFlow<QuickSetupContentState>,
    )

    private fun recordDefaultBrowserDialogResult(
        isSet: Boolean,
        fireTelemetry: Boolean = true,
    ) {
        defaultRoleBrowserDialog.dialogShown()
        appInstallStore.defaultBrowser = isSet
        if (fireTelemetry) {
            val pixelName = if (isSet) AppPixelName.DEFAULT_BROWSER_SET else AppPixelName.DEFAULT_BROWSER_NOT_SET
            pixel.fire(pixelName, mapOf(PixelParameter.DEFAULT_BROWSER_SET_FROM_ONBOARDING to true.toString()))
        }
    }

    private fun start() {
        viewModelScope.launch {
            // OnboardingActivity restored after process death skips LaunchViewModel, so ask again what is owed:
            // starting the new-user plan unconditionally would onboard an established user from scratch.
            if (orchestrator.state.value is LinearOnboardingState.NotStarted && pendingOnboardingStarter.startPending() == null) {
                _commands.send(Command.FinishToBrowser)
                return@launch
            }
            observeOrchestratorState()
        }
    }

    private fun observeOrchestratorState() {
        orchestrator.state
            .filterIsInstance<LinearOnboardingState.Started>()
            .filter { it.rootPlanId in RENDERED_PLAN_IDS }
            .onEach { state ->
                when (state) {
                    is LinearOnboardingState.InProgress -> {
                        val step = state.currentStep
                        when (step.host) {
                            LinearOnboardingHost.OnboardingActivity -> {
                                // stay
                            }
                            LinearOnboardingHost.BrowserActivity -> {
                                _commands.send(Command.HandOffToBrowserActivity)
                                return@onEach
                            }
                            else -> {
                                // This view model only drives the new-user and device migration plans; any other
                                // host is not its screen.
                                return@onEach
                            }
                        }
                        if (step is NewUserOnboardingActivityStep) {
                            applyStep(step, state)
                        }
                    }
                    is LinearOnboardingState.Completed -> {
                        if (state.rootPlanId == MIGRATION_PLAN_ID) {
                            continueAfterMigration()
                            return@onEach
                        }
                        when (val result = state.result as? NewUserOnboardingResult) {
                            is NewUserOnboardingResult.LaunchChat -> _commands.send(
                                Command.FinishAndSubmitChatPrompt(prompt = result.prompt, model = result.model),
                            )
                            is NewUserOnboardingResult.LaunchSearch -> _commands.send(Command.FinishAndSubmitSearchQuery(query = result.query))
                            null -> _commands.send(Command.Finish)
                        }
                    }
                    is LinearOnboardingState.Skipped -> {
                        if (state.rootPlanId == MIGRATION_PLAN_ID) continueAfterMigration() else _commands.send(Command.OnboardingSkipped)
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Runs from the state observer rather than the plan's own callback, which cannot start another plan. A new user
     * still owes the new-user plan, whose states this observer then renders; anyone else goes straight to the browser.
     */
    private suspend fun continueAfterMigration() {
        if (pendingOnboardingStarter.startPending() == null) {
            _commands.send(Command.FinishToBrowser)
        }
    }

    private suspend fun applyStep(
        step: NewUserOnboardingActivityStep,
        state: LinearOnboardingState.InProgress,
    ) {
        val dialog = step.resolveDialog()

        if (dialog is NewUserOnboardingActivityDialog.IntroAnimation) {
            _viewState.update {
                it.copy(
                    screen = if (it.screen is Screen.Intro.Restore) {
                        Screen.Intro.Restore(withDuckAi = dialog.withDuckAi)
                    } else {
                        Screen.Intro.Play(withDuckAi = dialog.withDuckAi)
                    },
                )
            }
            return
        }

        val config = dialogConfigResolver.resolve(dialog, customAiOnboardingStore.isEnabled())
        if (config != null) {
            if (state.rootPlanId != MIGRATION_PLAN_ID) {
                shownPixels.fireFor(dialog)
            } else if (dialog == NewUserOnboardingActivityDialog.MigrationAllSet) {
                pixel.enqueueFire(AppPixelName.DEVICE_MIGRATION_ALL_SET_PROMPT_SHOWN, type = Unique())
            }
            _viewState.update {
                it.copy(
                    screen = Screen.Dialog(
                        stepId = step.id,
                        config = config.copy(stepIndicator = state.stepIndicatorProgress()),
                        animateEntry = step.id != lastPresentedStepId,
                    ),
                )
            }
            lastPresentedStepId = step.id
            emit(NewUserOnboardingEvent.Presented)
        } else {
            // If there's no new dialog to draw (e.g. we're displaying a system prompt), keep the current one.
            // None only when there was never anything to keep.
            _viewState.update { state -> if (state.screen == null) state.copy(screen = Screen.None) else state }
            handleCommandOnlyDialog(dialog)
        }
    }

    /**
     * Handler for dialogs that have no card, only a side effect.
     */
    private suspend fun handleCommandOnlyDialog(dialog: NewUserOnboardingActivityDialog) {
        when (dialog) {
            NewUserOnboardingActivityDialog.NotificationPermission -> {
                if (!notificationPermissionFlowStarted) {
                    notificationPermissionFlowStarted = true
                    viewModelScope.launch {
                        delay(2.seconds)
                        _commands.send(Command.RequestNotificationPermissions)
                    }
                }
            }

            NewUserOnboardingActivityDialog.DefaultBrowserPrompt -> {
                val intent = defaultRoleBrowserDialog.createIntent(context)
                if (intent != null) {
                    _commands.send(Command.ShowDefaultBrowserDialog(intent))
                } else {
                    pixel.fire(AppPixelName.DEFAULT_BROWSER_DIALOG_NOT_SHOWN)
                    emit(NewUserOnboardingEvent.DefaultBrowserPromptFinished(isDefaultBrowser = false))
                }
            }

            NewUserOnboardingActivityDialog.AddWidget -> {
                addWidgetPromptFlowStarted = true
                _commands.send(Command.LaunchAddWidgetPrompt)
            }

            NewUserOnboardingActivityDialog.ImportPasswordsLaunch -> launchPasswordImport()

            NewUserOnboardingActivityDialog.SyncRestore,
            NewUserOnboardingActivityDialog.InitialReinstallUser,
            NewUserOnboardingActivityDialog.Initial,
            is NewUserOnboardingActivityDialog.IntroAnimation,
            NewUserOnboardingActivityDialog.ComparisonChart,
            NewUserOnboardingActivityDialog.AiComparisonChart,
            is NewUserOnboardingActivityDialog.SegmentedComparisonChart,
            NewUserOnboardingActivityDialog.DownloadReason,
            is NewUserOnboardingActivityDialog.WidgetPrompt,
            NewUserOnboardingActivityDialog.ImportPasswords,
            is NewUserOnboardingActivityDialog.ImportComplete,
            is NewUserOnboardingActivityDialog.AddressBarPosition,
            NewUserOnboardingActivityDialog.InputScreen,
            is NewUserOnboardingActivityDialog.InputScreenPreview,
            is NewUserOnboardingActivityDialog.QuickSetup,
            is NewUserOnboardingActivityDialog.PreferenceSelector,
            is NewUserOnboardingActivityDialog.SingleChoice,
            is NewUserOnboardingActivityDialog.TogglePosition,
            is NewUserOnboardingActivityDialog.DuckAiState,
            NewUserOnboardingActivityDialog.MigrationDefaultBrowser,
            NewUserOnboardingActivityDialog.MigrationAllSet,
            -> Unit
        }
    }

    private fun emit(event: NewUserOnboardingEvent) {
        viewModelScope.launch { orchestrator.onEvent(event) }
    }

    private companion object {
        val IMPORT_STATUS_TIMEOUT = 20.seconds
        val RENDERED_PLAN_IDS = setOf(ROOT_PLAN_ID, MIGRATION_PLAN_ID)
    }
}
