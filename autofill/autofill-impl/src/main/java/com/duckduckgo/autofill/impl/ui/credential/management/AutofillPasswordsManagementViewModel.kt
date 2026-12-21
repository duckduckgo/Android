/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.autofill.impl.ui.credential.management

import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.autofill.api.AutofillFeature
import com.duckduckgo.autofill.api.AutofillImportLaunchSource
import com.duckduckgo.autofill.api.AutofillImportLaunchSource.PasswordManagementPromo
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource
import com.duckduckgo.autofill.api.domain.app.LoginCredentials
import com.duckduckgo.autofill.api.email.EmailManager
import com.duckduckgo.autofill.impl.asString
import com.duckduckgo.autofill.impl.deviceauth.AutofillAuthenticators
import com.duckduckgo.autofill.impl.deviceauth.DELETE_ALL_PASSWORDS_REQUEST
import com.duckduckgo.autofill.impl.deviceauth.PASSWORDS_ACCESS_REQUEST
import com.duckduckgo.autofill.impl.importing.capability.PasswordImportAvailability
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_DELETE_LOGIN
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_ENABLE_AUTOFILL_TOGGLE_MANUALLY_DISABLED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_ENABLE_AUTOFILL_TOGGLE_MANUALLY_ENABLED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_IMPORT_GOOGLE_PASSWORDS_EMPTY_STATE_CTA_BUTTON_SHOWN
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_MANAGEMENT_SCREEN_OPENED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_MANUALLY_SAVE_CREDENTIAL
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_CONFIRMED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_DISMISSED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_DISPLAYED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_OVERFLOW_MENU
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SITE_BREAKAGE_REPORT_AVAILABLE
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_CONFIRMED
import com.duckduckgo.autofill.impl.pixel.AutofillPixelNames.AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_DISMISSED
import com.duckduckgo.autofill.impl.reporting.AutofillBreakageReportCanShowRules
import com.duckduckgo.autofill.impl.reporting.AutofillBreakageReportSender
import com.duckduckgo.autofill.impl.reporting.AutofillSiteBreakageReportingDataStore
import com.duckduckgo.autofill.impl.store.AutofillEffect.LaunchImportPasswords
import com.duckduckgo.autofill.impl.store.AutofillEffectDispatcher
import com.duckduckgo.autofill.impl.store.InternalAutofillStore
import com.duckduckgo.autofill.impl.store.NeverSavedSiteRepository
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ExitCredentialMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ExitDisabledMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ExitListMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ExitLockedMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.FinishWithoutAuthentication
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.InitialiseViewAfterUnlock
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.OfferUserUndoDeletion
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.OfferUserUndoMassDeletion
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowCredentialMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowDeviceUnsupportedMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowDisabledMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowListMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowLockedMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowUserPasswordCopied
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.Command.ShowUserUsernameCopied
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialMode.Disabled
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialMode.EditingExisting
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialMode.EditingNewEntry
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialMode.ListMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialMode.Locked
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialMode.Viewing
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialModeCommand.ShowEditCredentialMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.CredentialModeCommand.ShowManualCredentialMode
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.DuckAddressStatus.Activated
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.DuckAddressStatus.Deactivated
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.DuckAddressStatus.FailedToObtainStatus
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.DuckAddressStatus.FetchingActivationStatus
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.DuckAddressStatus.NotADuckAddress
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.DuckAddressStatus.NotManageable
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.DuckAddressStatus.SettingActivationStatus
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand.LaunchDeleteAllPasswordsConfirmation
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand.LaunchImportGooglePasswords
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand.LaunchReportAutofillBreakageConfirmation
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand.LaunchResetNeverSaveListConfirmation
import com.duckduckgo.autofill.impl.ui.credential.management.AutofillPasswordsManagementViewModel.ListModeCommand.ReevalutePromotions
import com.duckduckgo.autofill.impl.ui.credential.management.neversaved.NeverSavedSitesViewState
import com.duckduckgo.autofill.impl.ui.credential.management.searching.CredentialListFilter
import com.duckduckgo.autofill.impl.ui.credential.management.viewing.duckaddress.DuckAddressIdentifier
import com.duckduckgo.autofill.impl.ui.credential.repository.DuckAddressStatusRepository
import com.duckduckgo.autofill.impl.ui.credential.repository.DuckAddressStatusRepository.ActivationStatusResult
import com.duckduckgo.autofill.impl.urlmatcher.AutofillUrlMatcher
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.extensions.toBinaryString
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Suppression
import com.duckduckgo.deviceauth.api.DeviceSecurity
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.sync.api.engine.SyncEngine
import com.duckduckgo.sync.api.engine.SyncEngine.SyncTrigger.FEATURE_READ
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.INFO
import logcat.LogPriority.VERBOSE
import logcat.logcat
import java.util.UUID
import javax.inject.Inject
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal val MAX_AUTH_SUPPRESSION = 3.minutes

@ContributesViewModel(ActivityScope::class)
class AutofillPasswordsManagementViewModel @Inject constructor(
    private val autofillStore: InternalAutofillStore,
    private val clipboardInteractor: AutofillClipboardInteractor,
    private val deviceSecurity: DeviceSecurity,
    autofillAuthenticators: AutofillAuthenticators,
    private val pixel: Pixel,
    private val dispatchers: DispatcherProvider,
    private val credentialListFilter: CredentialListFilter,
    private val faviconManager: FaviconManager,
    private val webUrlIdentifier: WebUrlIdentifier,
    private val duckAddressStatusRepository: DuckAddressStatusRepository,
    private val emailManager: EmailManager,
    private val duckAddressIdentifier: DuckAddressIdentifier,
    private val syncEngine: SyncEngine,
    private val neverSavedSiteRepository: NeverSavedSiteRepository,
    private val urlMatcher: AutofillUrlMatcher,
    private val autofillBreakageReportSender: AutofillBreakageReportSender,
    private val autofillBreakageReportDataStore: AutofillSiteBreakageReportingDataStore,
    private val autofillBreakageReportCanShowRules: AutofillBreakageReportCanShowRules,
    private val autofillFeature: AutofillFeature,
    private val passwordImportAvailability: PasswordImportAvailability,
    private val autofillEffectDispatcher: AutofillEffectDispatcher,
) : ViewModel() {

    private val _viewState = MutableStateFlow(ViewState())
    val viewState: StateFlow<ViewState> = _viewState

    private val _neverSavedSitesViewState = MutableStateFlow(NeverSavedSitesViewState())
    val neverSavedSitesViewState: StateFlow<NeverSavedSitesViewState> = _neverSavedSitesViewState

    private val _commands = MutableStateFlow<List<Command>>(emptyList())
    val commands: StateFlow<List<Command>> = _commands

    private val _commandsCredentialView = MutableStateFlow<List<CredentialModeCommand>>(emptyList())
    val commandsCredentialView: StateFlow<List<CredentialModeCommand>> = _commandsCredentialView

    private val _commandsListView = MutableStateFlow<List<ListModeCommand>>(emptyList())
    val commandsListView: StateFlow<List<ListModeCommand>> = _commandsListView

    // after unlocking, we want to initialise the view once (next unlock, the view stack will already exist)
    private var initialStateAlreadyPresented: Boolean = false

    private var searchQueryFilter = MutableStateFlow("")

    // after unlocking, we want to know which mode to return to
    private var credentialModeBeforeLocking: CredentialMode? = null

    private var combineJob: Job? = null

    val passwordsAuthenticator: DeviceAuthenticator = autofillAuthenticators.newPasswordsAuthenticator(viewModelScope)

    private var unlockJob: Job? = null

    private var isUnlocked = false

    private var importSuppression: Suppression? = null

    private var promotionSuppression: Suppression? = null

    private var promotionReturned = false

    private var importFinished = false

    // we only want to send this once for this 'session' of being in the management screen
    private var importGooglePasswordButtonShownPixelSent = false

    fun onCopyUsername(username: String?) {
        username?.let { clipboardInteractor.copyToClipboard(it, isSensitive = false) }
        pixel.fire(AutofillPixelNames.AUTOFILL_COPY_USERNAME)
        addCommand(ShowUserUsernameCopied())
    }

    fun onCopyPassword(password: String?) {
        password?.let { clipboardInteractor.copyToClipboard(it, isSensitive = true) }
        pixel.fire(AutofillPixelNames.AUTOFILL_COPY_PASSWORD)
        addCommand(ShowUserPasswordCopied())
    }

    fun onInitialiseListMode() {
        onShowListMode()
    }

    fun onReturnToListModeFromCredentialMode() {
        onShowListMode()
    }

    private fun onShowListMode() {
        viewModelScope.launch(dispatchers.io()) {
            val showAutofillEnabledToggle = autofillFeature.settingsScreen().isEnabled().not()
            _viewState.update {
                it.copy(
                    credentialMode = ListMode,
                    showAutofillEnabledToggle = showAutofillEnabledToggle,
                )
            }

            addCommand(ShowListMode)
        }
    }

    fun onViewCredentials(
        credentials: LoginCredentials,
    ) {
        val showLinkButton = credentials.shouldShowLinkButton()
        _viewState.update {
            it.copy(credentialMode = Viewing(credentialsViewed = credentials, showLinkButton = showLinkButton))
        }
        addCommand(ShowCredentialMode)

        updateDuckAddressStatus(credentials.username)
    }

    fun onCreateNewCredentials() {
        addCommand(ShowCredentialMode)
        _viewState.update { it.copy(credentialMode = EditingNewEntry()) }
        addCommand(ShowManualCredentialMode)
    }

    fun onEditCurrentCredentials() {
        val credentials = getCurrentCredentials() ?: return
        _viewState.update {
            it.copy(
                credentialMode = EditingExisting(
                    credentialsViewed = credentials,
                    startedCredentialModeWithEdit = false,
                ),
            )
        }
        addCommand(ShowEditCredentialMode(credentials))
    }

    // if edit is opened but not from view mode, it means that we should show the credentials view, and we need to set hasPopulatedFields to false
    // to force credential view to prefill the fields.
    fun onEditCredentials(credentials: LoginCredentials) {
        addCommand(ShowCredentialMode)

        _viewState.update {
            it.copy(
                credentialMode = EditingExisting(
                    credentialsViewed = credentials,
                    startedCredentialModeWithEdit = true,
                    hasPopulatedFields = false,
                ),
            )
        }

        addCommand(ShowEditCredentialMode(credentials))
    }

    private fun getCurrentCredentials(): LoginCredentials? {
        return when (val viewMode = _viewState.value.credentialMode) {
            is Viewing -> viewMode.credentialsViewed
            is EditingExisting -> viewMode.credentialsViewed
            else -> null
        }
    }

    fun onCredentialEditModePopulated() {
        _viewState.update { state ->
            val credentialMode = state.credentialMode
            if (credentialMode is EditingExisting) {
                state.copy(credentialMode = credentialMode.copy(hasPopulatedFields = true))
            } else {
                state
            }
        }
    }

    fun onCancelEditMode() {
        viewState.value.let { value ->
            value.credentialMode.let {
                // if credential mode started with edit, it means that we need to exit credential mode right away instead of going
                // back to view mode.
                if (it is EditingExisting && !it.startedCredentialModeWithEdit) {
                    onViewCredentials(it.credentialsViewed)
                } else {
                    onExitCredentialMode()
                }
            }
        }
    }

    fun onCancelManualCreation() {
        onExitCredentialMode()
    }

    fun onExitCredentialMode() {
        addCommand(ExitCredentialMode)
    }

    fun allowSaveInEditMode(saveable: Boolean) {
        _viewState.update { state ->
            when (val credentialMode = state.credentialMode) {
                is EditingExisting -> state.copy(credentialMode = credentialMode.copy(saveable = saveable))
                is EditingNewEntry -> state.copy(credentialMode = credentialMode.copy(saveable = saveable))
                else -> state
            }
        }
    }

    fun onViewStarted() {
        viewModelScope.launch(dispatchers.io()) {
            syncEngine.triggerSync(FEATURE_READ)
        }
    }

    private suspend fun showPromotionIfEligible() {
        withContext(dispatchers.io()) {
            val userIsSearching = _viewState.value.credentialSearchQuery.isNotEmpty()

            val canShowPromo = when {
                userIsSearching -> false
                else -> true
            }

            _viewState.update { it.copy(canShowPromo = canShowPromo) }
            addCommand(ReevalutePromotions)
        }
    }

    suspend fun launchDeviceAuth() {
        try {
            checkDeviceAuth()
        } finally {
            // An unlock in progress ends the suppression once its check is done; otherwise this was the check.
            if (unlockJob?.isActive != true) endPromotionSuppression()
        }
    }

    private suspend fun checkDeviceAuth() {
        if (isUnlocked) return

        if (!autofillStore.autofillAvailable()) {
            logcat(VERBOSE) { "Can't access secure storage so can't offer autofill functionality" }
            deviceUnsupported()
            return
        }

        if (deviceSecurity.isAuthenticationRequired() && !deviceSecurity.isScreenLockSet()) {
            logcat(VERBOSE) { "Can't show device auth as there is no valid device authentication" }
            disabled()
            return
        }

        val credentialCount = autofillStore.getCredentialCount().firstOrNull()?.getOrThrow()
        val shouldAskAuth = credentialCount == null || credentialCount == 0
        if (shouldAskAuth) {
            logcat(VERBOSE) { "No credentials; can skip showing device auth" }
            unlock()
        } else {
            authenticateToUnlock()
        }
    }

    private fun authenticateToUnlock() {
        if (unlockJob?.isActive == true) return
        lock()
        unlockJob = viewModelScope.launch {
            val response = try {
                passwordsAuthenticator.authenticate(PASSWORDS_ACCESS_REQUEST)
            } finally {
                endPromotionSuppression()
            }
            if (response is Response.Allowed) {
                unlock()
            } else {
                logcat(VERBOSE) { "Device auth did not allow access: $response" }
                addCommand(FinishWithoutAuthentication)
            }
        }
    }

    /**
     * Runs [block], in which the user is taken from this screen to another one. The check when they come back is
     * suppressed, unless the device locks, a prompt ends without a verification, or [maxDuration] passes in the meantime.
     */
    suspend fun withSuppressedAuth(maxDuration: Duration, block: suspend () -> Unit, isChangingConfigurations: () -> Boolean) {
        endPromotionSuppression()
        promotionSuppression = passwordsAuthenticator.suppressAuthentication(maxDuration)
        try {
            block()
        } catch (e: Throwable) {
            // A configuration change recreates the screen but keeps this ViewModel, so the recreated screen's check ends it.
            if (!isChangingConfigurations()) endPromotionSuppression()
            throw e
        }
        // The check when the user is back ends it; if the screen never stopped, there is no such check.
        promotionReturned = promotionSuppression != null
    }

    private fun endPromotionSuppression() {
        promotionSuppression?.end()
        promotionSuppression = null
        promotionReturned = false
    }

    fun onImportStarted() {
        importSuppression?.end()
        importSuppression = passwordsAuthenticator.suppressAuthentication(MAX_AUTH_SUPPRESSION)
        importFinished = false
    }

    fun onImportFinished() {
        importFinished = importSuppression != null
    }

    fun onScreenPaused() {
        if (promotionReturned) endPromotionSuppression()
        if (!importFinished) return
        importSuppression?.end()
        importSuppression = null
        importFinished = false
    }

    fun lock() {
        logcat(VERBOSE) { "Locking autofill settings" }
        isUnlocked = false
        trackCurrentModeBeforeLocking()
        addCommand(ShowLockedMode)
        _viewState.update { it.copy(credentialMode = Locked) }
    }

    fun unlock() {
        logcat(VERBOSE) { "Unlocking autofill settings" }
        isUnlocked = true
        addCommand(ExitDisabledMode)
        addCommand(ExitLockedMode)

        if (!initialStateAlreadyPresented) {
            initialStateAlreadyPresented = true
            addCommand(InitialiseViewAfterUnlock)
        }

        credentialModeBeforeLocking?.let { mode ->
            logcat(VERBOSE) { "Will return view state to ${mode.javaClass.name}" }
            _viewState.update { it.copy(credentialMode = mode) }
        }
    }

    private fun trackCurrentModeBeforeLocking() {
        _viewState.value.credentialMode.let { currentMode ->
            if (currentMode !is Locked && currentMode !is Disabled) {
                credentialModeBeforeLocking = currentMode
            }
        }
    }

    fun disabled() {
        // Remove backstack modes if they are present
        addCommand(ExitListMode)
        addCommand(ExitCredentialMode)
        addCommand(ExitLockedMode)
        addCommand(ShowDisabledMode)
        _viewState.update { it.copy(credentialMode = Disabled) }
    }

    private fun deviceUnsupported() {
        // Remove backstack modes if they are present
        addCommand(ExitListMode)
        addCommand(ExitCredentialMode)
        addCommand(ExitLockedMode)
        addCommand(ShowDeviceUnsupportedMode)
    }

    private fun addCommand(command: Command) {
        logcat(VERBOSE) { "Adding command ${command::class.simpleName}" }
        commands.value.let { commands ->
            val updatedList = commands + command
            _commands.value = updatedList
        }
    }

    private fun addCommand(command: CredentialModeCommand) {
        commandsCredentialView.value.let { commands ->
            val updatedList = commands + command
            _commandsCredentialView.value = updatedList
        }
    }

    private fun addCommand(command: ListModeCommand) {
        commandsListView.value.let { commands ->
            val updatedList = commands + command
            _commandsListView.value = updatedList
        }
    }

    fun commandProcessed(command: Command) {
        commands.value.let { currentCommands ->
            val updatedList = currentCommands.filterNot { it.id == command.id }
            _commands.value = updatedList
        }
    }

    fun commandProcessed(command: CredentialModeCommand) {
        commandsCredentialView.value.let { currentCommands ->
            val updatedList = currentCommands.filterNot { it.id == command.id }
            _commandsCredentialView.value = updatedList
        }
    }

    fun commandProcessed(command: ListModeCommand) {
        commandsListView.value.let { currentCommands ->
            val updatedList = currentCommands.filterNot { it.id == command.id }
            _commandsListView.value = updatedList
        }
    }

    fun onViewCreated() {
        if (combineJob != null) return
        combineJob = viewModelScope.launch(dispatchers.io()) {
            val autofillEnabled = autofillStore.autofillEnabled
            val prioritizeDomainMatchesOnSearch = autofillFeature.prioritizeDomainMatchesOnSearch().isEnabled()
            _viewState.update {
                it.copy(
                    autofillEnabled = autofillEnabled,
                    prioritizeDomainMatchesOnSearch = prioritizeDomainMatchesOnSearch,
                )
            }

            val allCredentials = autofillStore.getAllCredentials().distinctUntilChanged()
            val combined = allCredentials.combine(searchQueryFilter) { credentials, filter ->
                credentialListFilter.filter(credentials, filter)
            }
            combined.collect { credentials ->
                val allowBreakageReporting = isBreakageReportingAllowed()
                _viewState.update {
                    it.copy(
                        logins = credentials,
                        reportBreakageState = it.reportBreakageState.copy(allowBreakageReporting = allowBreakageReporting),
                    )
                }
                showPromotionIfEligible()
            }
        }

        viewModelScope.launch(dispatchers.io()) {
            autofillEffectDispatcher.effects.collect { effect ->
                when {
                    effect is LaunchImportPasswords -> addCommand(LaunchImportGooglePasswords(PasswordManagementPromo))
                }
            }
        }

        viewModelScope.launch(dispatchers.io()) {
            neverSavedSiteRepository.neverSaveListCount().collect { count ->
                _neverSavedSitesViewState.value = NeverSavedSitesViewState(showOptionToReset = count > 0)
            }
        }

        viewModelScope.launch(dispatchers.io()) {
            val gpmImport = autofillFeature.self().isEnabled() && autofillFeature.canImportFromGooglePasswordManager().isEnabled()
            val canImportPasswords = passwordImportAvailability.canImport()
            val canImport = gpmImport && canImportPasswords
            logcat(VERBOSE) { "Can import from Google Password Manager: $canImport" }
            val showAutofillEnabledToggle = autofillFeature.settingsScreen().isEnabled().not()
            _viewState.update {
                it.copy(
                    canImportFromGooglePasswords = canImport,
                    showAutofillEnabledToggle = showAutofillEnabledToggle,
                )
            }
        }
    }

    private suspend fun isBreakageReportingAllowed(): Boolean {
        val url = _viewState.value.reportBreakageState.currentUrl ?: return false
        return autofillBreakageReportCanShowRules.canShowForSite(url)
    }

    fun onDeleteCurrentCredentials() {
        getCurrentCredentials()?.let {
            onDeleteCredentials(it)
        }
    }

    fun onDeleteCredentials(loginCredentials: LoginCredentials) {
        pixel.fire(AUTOFILL_DELETE_LOGIN)

        val credentialsId = loginCredentials.id ?: return

        viewModelScope.launch(dispatchers.io()) {
            loginCredentials.domain?.let {
                faviconManager.deletePersistedFavicon(it)
            }
            val existingCredentials = autofillStore.deleteCredentials(credentialsId)
            addCommand(OfferUserUndoDeletion(existingCredentials))

            logcat(INFO) { "Deleted $existingCredentials" }
        }
    }

    fun saveOrUpdateCredentials(credentials: LoginCredentials) {
        viewModelScope.launch(dispatchers.io()) {
            val credentialMode = _viewState.value.credentialMode

            if (credentialMode is EditingExisting) {
                updateExistingCredential(credentialMode, credentials)
            } else if (credentialMode is EditingNewEntry) {
                saveNewCredential(credentials)
            }

            updateDuckAddressStatus(credentials.username)
        }
    }

    fun reinsertCredentials(credentials: LoginCredentials) {
        viewModelScope.launch(dispatchers.io()) {
            autofillStore.reinsertCredentials(credentials)
        }
    }

    fun reinsertCredentials(credentials: List<LoginCredentials>) {
        viewModelScope.launch(dispatchers.io()) {
            autofillStore.reinsertCredentials(credentials)
        }
    }

    private fun LoginCredentials.shouldShowLinkButton(): Boolean {
        return webUrlIdentifier.isLikelyAUrl(domain)
    }

    private suspend fun updateExistingCredential(
        credentialMode: EditingExisting,
        updatedCredentials: LoginCredentials,
    ) {
        val existingCredentials = credentialMode.credentialsViewed
        autofillStore.updateCredentials(updatedCredentials.copy(id = existingCredentials.id))?.let { updated ->
            val showLinkButton = updated.shouldShowLinkButton()
            _viewState.update {
                it.copy(credentialMode = Viewing(credentialsViewed = updated, showLinkButton = showLinkButton))
            }
        }

        pixel.fire(AutofillPixelNames.AUTOFILL_MANUALLY_UPDATE_CREDENTIAL)
    }

    private suspend fun saveNewCredential(updatedCredentials: LoginCredentials) {
        autofillStore.saveCredentials(
            rawUrl = updatedCredentials.domain ?: "",
            credentials = updatedCredentials,
        )?.let { savedCredentials ->
            val showLinkButton = savedCredentials.shouldShowLinkButton()
            _viewState.update {
                it.copy(credentialMode = Viewing(credentialsViewed = savedCredentials, showLinkButton = showLinkButton))
            }
        }

        pixel.fire(AUTOFILL_MANUALLY_SAVE_CREDENTIAL)
    }

    fun onEnableAutofill() {
        autofillStore.autofillEnabled = true
        _viewState.update { it.copy(autofillEnabled = true) }

        pixel.fire(AUTOFILL_ENABLE_AUTOFILL_TOGGLE_MANUALLY_ENABLED)
    }

    fun onDisableAutofill(autofillScreenLaunchSource: AutofillScreenLaunchSource?) {
        autofillStore.autofillEnabled = false
        _viewState.update { it.copy(autofillEnabled = false) }

        pixel.fire(AUTOFILL_ENABLE_AUTOFILL_TOGGLE_MANUALLY_DISABLED, mapOf("source" to autofillScreenLaunchSource?.asString().orEmpty()))
    }

    fun onSearchQueryChanged(searchText: String) {
        logcat(VERBOSE) { "Search query changed: $searchText" }
        searchQueryFilter.value = searchText
        val showAutofillEnabledToggle = searchText.isEmpty() && autofillFeature.settingsScreen().isEnabled().not()
        _viewState.update { it.copy(credentialSearchQuery = searchText, showAutofillEnabledToggle = showAutofillEnabledToggle) }
    }

    @OptIn(ExperimentalContracts::class)
    private fun isPrivateDuckAddress(
        username: String?,
        mainDuckAddress: String?,
    ): Boolean {
        contract {
            returns(true) implies (username != null)
            returns(true) implies (mainDuckAddress != null)
        }

        if (username == null) return false

        return duckAddressIdentifier.isPrivateDuckAddress(username, mainDuckAddress)
    }

    private fun updateDuckAddressStatus(username: String?) {
        logcat { "Determining duck address status for $username" }

        viewModelScope.launch(dispatchers.io()) {
            val mainAddress = emailManager.getEmailAddress()
            if (!isPrivateDuckAddress(username, mainAddress)) {
                logcat { "Not a private duck address: $username" }
            } else {
                if (viewState.value.credentialMode is Viewing) {
                    logcat { "Fetching duck address status from the network for $username" }
                    retrieveStatusFromNetwork(username)
                }
            }
        }
    }

    private fun retrieveStatusFromNetwork(duckAddress: String) {
        setDuckAddressStatus(duckAddress, FetchingActivationStatus(duckAddress))

        viewModelScope.launch(dispatchers.io()) {
            when (duckAddressStatusRepository.getActivationStatus(duckAddress)) {
                ActivationStatusResult.Activated -> {
                    setDuckAddressStatus(duckAddress, Activated(duckAddress))
                }

                ActivationStatusResult.Deactivated -> {
                    setDuckAddressStatus(duckAddress, Deactivated(duckAddress))
                }

                ActivationStatusResult.NotSignedIn -> {
                    logcat { "Not signed into email protection; can't manage $duckAddress" }
                    setDuckAddressStatus(duckAddress, DuckAddressStatus.NotSignedIn)
                }

                ActivationStatusResult.Unmanageable -> {
                    logcat(VERBOSE) { "Can't manage $duckAddress from this account" }
                    setDuckAddressStatus(duckAddress, NotManageable)
                }

                ActivationStatusResult.GeneralError -> {
                    logcat(VERBOSE) { "General error when querying status for $duckAddress" }
                    setDuckAddressStatus(duckAddress, FailedToObtainStatus)
                }
            }
        }
    }

    fun activationStatusChanged(
        checked: Boolean,
        duckAddress: String,
    ) {
        if (viewState.value.credentialMode is Viewing) {
            setDuckAddressStatus(duckAddress, SettingActivationStatus(checked))

            viewModelScope.launch {
                val success = duckAddressStatusRepository.setActivationStatus(duckAddress, checked)
                if (success) {
                    if (checked) {
                        setDuckAddressStatus(duckAddress, Activated(duckAddress))
                    } else {
                        setDuckAddressStatus(duckAddress, Deactivated(duckAddress))
                    }
                } else {
                    setDuckAddressStatus(duckAddress, FailedToObtainStatus)
                }
            }
        }
    }

    private fun setDuckAddressStatus(
        duckAddress: String,
        status: DuckAddressStatus,
    ) {
        _viewState.update { state ->
            val credentialMode = state.credentialMode
            // The status arrives after a network call, so we drop it if the user has since left viewing this address, e.g. by starting
            // an edit or returning to the list. Writing it would put the screen back into view mode.
            if (credentialMode is Viewing && credentialMode.credentialsViewed.username == duckAddress) {
                state.copy(credentialMode = credentialMode.copy(duckAddressStatus = status))
            } else {
                state
            }
        }
    }

    /**
     * There are multiple ways to launch this screen, so we include a source parameter to differentiate between them.
     */
    fun sendLaunchPixel(launchSource: AutofillScreenLaunchSource) {
        viewModelScope.launch {
            logcat(VERBOSE) { "Opened autofill management screen from from $launchSource" }

            val source = launchSource.asString()
            val hasCredentialsSaved = (autofillStore.getCredentialCount().firstOrNull()?.getOrThrow() ?: 0) > 0
            pixel.fire(AUTOFILL_MANAGEMENT_SCREEN_OPENED, mapOf("source" to source, "has_credentials_saved" to hasCredentialsSaved.toBinaryString()))
            pixel.fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED)
            pixel.fire(AutofillPixelNames.PRODUCT_TELEMETRY_SURFACE_PASSWORDS_OPENED_DAILY, type = Pixel.PixelType.Daily())
        }
    }

    fun onUserConfirmationToClearNeverSavedSites() {
        viewModelScope.launch(dispatchers.io()) {
            neverSavedSiteRepository.clearNeverSaveList()
            pixel.fire(AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_CONFIRMED)
        }
    }

    fun onUserCancelledFromClearNeverSavedSitesPrompt() {
        pixel.fire(AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_DISMISSED)
    }

    fun onResetNeverSavedSitesInitialSelection() {
        pixel.fire(AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_OVERFLOW_MENU)
        addCommand(LaunchResetNeverSaveListConfirmation)
        pixel.fire(AUTOFILL_NEVER_SAVE_FOR_THIS_SITE_CONFIRMATION_PROMPT_DISPLAYED)
    }

    fun onDeleteAllPasswordsInitialSelection() {
        val numberToDelete = viewState.value.logins.orEmpty().size
        if (numberToDelete > 0) {
            addCommand(LaunchDeleteAllPasswordsConfirmation(numberToDelete))
        }
    }

    fun onDeleteAllPasswordsConfirmed() {
        viewModelScope.launch {
            val response = passwordsAuthenticator.requireAuthentication(DELETE_ALL_PASSWORDS_REQUEST)
            if (response is Response.Allowed) {
                deleteAllPasswords()
            }
        }
    }

    private fun deleteAllPasswords() {
        viewModelScope.launch(dispatchers.io()) {
            val removedCredentials = autofillStore.deleteAllCredentials()
            logcat(INFO) { "Removed ${removedCredentials.size} credentials" }

            if (removedCredentials.isNotEmpty()) {
                addCommand(OfferUserUndoMassDeletion(removedCredentials))
            }

            pixel.fire(AutofillPixelNames.AUTOFILL_DELETE_ALL_LOGINS)
        }
    }

    fun onImportPasswordsFromGooglePasswordManager(importSource: AutofillImportLaunchSource) {
        viewModelScope.launch(dispatchers.io()) {
            addCommand(LaunchImportGooglePasswords(importSource))
        }
    }

    fun onReportBreakageClicked() {
        val currentUrl = _viewState.value.reportBreakageState.currentUrl
        val eTldPlusOne = urlMatcher.extractUrlPartsForAutofill(currentUrl).eTldPlus1
        if (eTldPlusOne != null) {
            pixel.fire(AutofillPixelNames.AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_DISPLAYED)
            addCommand(LaunchReportAutofillBreakageConfirmation(eTldPlusOne))
        }
    }

    fun updateCurrentSite(
        currentUrl: String?,
        privacyProtectionEnabled: Boolean?,
    ) {
        _viewState.update {
            it.copy(
                reportBreakageState = it.reportBreakageState.copy(
                    currentUrl = currentUrl,
                    privacyProtectionEnabled = privacyProtectionEnabled,
                ),
            )
        }
    }

    fun onReportBreakageShown() {
        if (!_viewState.value.reportBreakageState.onReportBreakageShown) {
            _viewState.update { it.copy(reportBreakageState = it.reportBreakageState.copy(onReportBreakageShown = true)) }

            pixel.fire(AUTOFILL_SITE_BREAKAGE_REPORT_AVAILABLE)
        }
    }

    fun userConfirmedSendBreakageReport() {
        val currentUrl = _viewState.value.reportBreakageState.currentUrl
        val privacyProtectionEnabled = _viewState.value.reportBreakageState.privacyProtectionEnabled

        currentUrl?.let {
            autofillBreakageReportSender.sendBreakageReport(it, privacyProtectionEnabled)
        }

        viewModelScope.launch(dispatchers.io()) {
            urlMatcher.extractUrlPartsForAutofill(currentUrl).eTldPlus1?.let {
                autofillBreakageReportDataStore.recordFeedbackSent(it)
            }
        }

        _viewState.update { it.copy(reportBreakageState = it.reportBreakageState.copy(allowBreakageReporting = false)) }

        addCommand(ListModeCommand.ShowUserReportSentMessage)

        pixel.fire(AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_CONFIRMED)
    }

    fun userCancelledSendBreakageReport() {
        pixel.fire(AUTOFILL_SITE_BREAKAGE_REPORT_CONFIRMATION_DISMISSED)
    }

    fun userReturnedFromSyncSettings() {
        viewModelScope.launch(dispatchers.io()) {
            showPromotionIfEligible()
        }
    }

    fun onPromoDismissed() {
        viewModelScope.launch(dispatchers.io()) {
            showPromotionIfEligible()
        }
    }

    fun recordImportGooglePasswordButtonShown() {
        if (!importGooglePasswordButtonShownPixelSent) {
            importGooglePasswordButtonShownPixelSent = true
            val params = mapOf("source" to AutofillImportLaunchSource.PasswordManagementEmptyState.value)
            pixel.fire(AUTOFILL_IMPORT_GOOGLE_PASSWORDS_EMPTY_STATE_CTA_BUTTON_SHOWN, params)
        }
    }

    data class ViewState(
        val autofillEnabled: Boolean = true,
        val showAutofillEnabledToggle: Boolean = true,
        val logins: List<LoginCredentials>? = null,
        val credentialMode: CredentialMode? = null,
        val credentialSearchQuery: String = "",
        val reportBreakageState: ReportBreakageState = ReportBreakageState(),
        val canShowPromo: Boolean = false,
        val canImportFromGooglePasswords: Boolean = false,
        val prioritizeDomainMatchesOnSearch: Boolean = false,
    )

    data class ReportBreakageState(
        val currentUrl: String? = null,
        val allowBreakageReporting: Boolean = false,
        val privacyProtectionEnabled: Boolean? = null,
        val onReportBreakageShown: Boolean = false,
    )

    /**
     * Supported credentials modes, each of which might have a different UI and different subtypes.
     *
     * ListMode: Shows the list of all credentials. The default mode, shown when the user is not viewing or editing a credential
     * Viewing: viewing a single credential
     * Editing: there are two subtypes of editing:
     *     EditingNewEntry is used when the user is creating a new credential.
     *     EditingExisting is used when the user is editing an existing credential.
     */
    sealed class CredentialMode {
        data object ListMode : CredentialMode()

        data class Viewing(
            val credentialsViewed: LoginCredentials,
            val showLinkButton: Boolean,
            val duckAddressStatus: DuckAddressStatus = NotADuckAddress,
        ) : CredentialMode()

        abstract class Editing(
            open val saveable: Boolean = false,
        ) : CredentialMode()

        data class EditingExisting(
            val credentialsViewed: LoginCredentials,
            val hasPopulatedFields: Boolean = true,
            override val saveable: Boolean = true,
            val startedCredentialModeWithEdit: Boolean,
        ) : Editing(saveable)

        data class EditingNewEntry(
            override val saveable: Boolean = true,
        ) : Editing(saveable)

        data object Disabled : CredentialMode()
        data object Locked : CredentialMode()
    }

    sealed class Command(val id: String = UUID.randomUUID().toString()) {
        class ShowUserUsernameCopied : Command()
        class ShowUserPasswordCopied : Command()

        class OfferUserUndoDeletion(val credentials: LoginCredentials?) : Command()
        class OfferUserUndoMassDeletion(val credentials: List<LoginCredentials>) : Command()

        data object ShowListMode : Command()
        data object ShowCredentialMode : Command()
        data object ShowDisabledMode : Command()
        data object ShowDeviceUnsupportedMode : Command()
        data object ShowLockedMode : Command()
        data object FinishWithoutAuthentication : Command()
        data object ExitCredentialMode : Command()
        data object ExitListMode : Command()
        data object ExitLockedMode : Command()
        data object InitialiseViewAfterUnlock : Command()
        data object ExitDisabledMode : Command()
    }

    sealed class CredentialModeCommand(val id: String = UUID.randomUUID().toString()) {
        data class ShowEditCredentialMode(val credentials: LoginCredentials) : CredentialModeCommand()
        data object ShowManualCredentialMode : CredentialModeCommand()
    }

    sealed class ListModeCommand(val id: String = UUID.randomUUID().toString()) {
        data object LaunchResetNeverSaveListConfirmation : ListModeCommand()
        data class LaunchDeleteAllPasswordsConfirmation(val numberToDelete: Int) : ListModeCommand()
        data class LaunchImportGooglePasswords(val importSource: AutofillImportLaunchSource) : ListModeCommand()
        data class LaunchReportAutofillBreakageConfirmation(val eTldPlusOne: String) : ListModeCommand()
        data object ShowUserReportSentMessage : ListModeCommand()
        data object ReevalutePromotions : ListModeCommand()
    }

    sealed class DuckAddressStatus {
        data object NotADuckAddress : DuckAddressStatus()
        data class FetchingActivationStatus(val address: String) : DuckAddressStatus()
        data class SettingActivationStatus(val activating: Boolean) : DuckAddressStatus()
        data class Activated(val address: String) : DuckAddressStatus()
        data class Deactivated(val address: String) : DuckAddressStatus()
        data object NotManageable : DuckAddressStatus()
        data object FailedToObtainStatus : DuckAddressStatus()
        data object NotSignedIn : DuckAddressStatus()
    }
}

interface WebUrlIdentifier {
    fun isLikelyAUrl(domain: String?): Boolean
}

@ContributesBinding(ActivityScope::class)
class RegexBasedUrlIdentifier @Inject constructor() : WebUrlIdentifier {

    override fun isLikelyAUrl(domain: String?): Boolean {
        if (domain.isNullOrBlank()) {
            return false
        }

        return Patterns.WEB_URL.matcher(domain).matches()
    }
}
