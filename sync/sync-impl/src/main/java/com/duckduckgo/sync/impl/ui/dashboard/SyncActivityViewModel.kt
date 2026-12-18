/*
 * Copyright (c) 2023 DuckDuckGo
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

package com.duckduckgo.sync.impl.ui.dashboard

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.clipboard.ClipboardInteractor
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.VerifyText
import com.duckduckgo.settings.api.SettingsPageFeature
import com.duckduckgo.sync.api.SyncAutoRestore
import com.duckduckgo.sync.api.SyncState.OFF
import com.duckduckgo.sync.api.SyncStateMonitor
import com.duckduckgo.sync.api.engine.SyncEngine
import com.duckduckgo.sync.api.engine.SyncEngine.SyncTrigger.FEATURE_READ
import com.duckduckgo.sync.impl.ConnectedDevice
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.RecoveryCodePDF
import com.duckduckgo.sync.impl.Result.Error
import com.duckduckgo.sync.impl.Result.Success
import com.duckduckgo.sync.impl.SyncAccountRepository
import com.duckduckgo.sync.impl.SyncAuthCode
import com.duckduckgo.sync.impl.SyncFeatureToggle
import com.duckduckgo.sync.impl.auditlog.AuditLogCheckStateStore
import com.duckduckgo.sync.impl.auditlog.LoginAuditLogFeature
import com.duckduckgo.sync.impl.auditlog.NewLoginNotificationPermission
import com.duckduckgo.sync.impl.auditlog.NewLoginNotificationPermission.Step
import com.duckduckgo.sync.impl.auditlog.NewLoginNotificationSetting
import com.duckduckgo.sync.impl.auditlog.NewLoginNotifier
import com.duckduckgo.sync.impl.auth.SyncAuthRequest
import com.duckduckgo.sync.impl.auth.SyncAuthenticator
import com.duckduckgo.sync.impl.auth.SyncAuthenticators
import com.duckduckgo.sync.impl.autorestore.SyncAutoRestoreManager
import com.duckduckgo.sync.impl.onFailure
import com.duckduckgo.sync.impl.onSuccess
import com.duckduckgo.sync.impl.pixels.SyncAccountOperation
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationSource
import com.duckduckgo.sync.impl.pixels.SyncPixels.ConnectMethod
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupFailureReason
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupMode
import com.duckduckgo.sync.impl.pixels.SyncPixels.TurnOffOption
import com.duckduckgo.sync.impl.promotion.SyncGetOnOtherPlatformsLaunchSource
import com.duckduckgo.sync.impl.promotion.SyncGetOnOtherPlatformsLaunchSource.SOURCE_PROMOTION_BOOKMARK_ADDED_DIALOG
import com.duckduckgo.sync.impl.promotion.SyncGetOnOtherPlatformsLaunchSource.SOURCE_SYNC_DISABLED
import com.duckduckgo.sync.impl.promotion.SyncGetOnOtherPlatformsLaunchSource.SOURCE_SYNC_ENABLED
import com.duckduckgo.sync.impl.ui.SyncEntryPoint
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskDeleteServerData
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskEditDevice
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskTurnOffSync
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.AskTurnOffThisDevice
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.CheckIfUserHasStoragePermission
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.IntroCreateAccount
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.LaunchSyncGetOnOtherPlatforms
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.RecoveryCodePDFSuccess
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.ShowDeviceUnsupported
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.ShowError
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.ShowMessage
import com.duckduckgo.sync.impl.ui.dashboard.SyncActivityViewModel.Command.ShowPreviousSessionReady
import com.duckduckgo.sync.impl.ui.dashboard.SyncDeviceListItem.LoadingItem
import com.duckduckgo.sync.impl.ui.dashboard.SyncDeviceListItem.SyncedDevice
import com.duckduckgo.sync.impl.ui.qrcode.SyncBarcodeUrl
import com.duckduckgo.sync.impl.ui.toAutoRestorePixelSource
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import logcat.logcat
import java.io.File

class SyncActivityViewModel @AssistedInject constructor(
    @Assisted private val screenLaunchSource: String,
    syncAuthenticators: SyncAuthenticators,
    private val recoveryCodePDF: RecoveryCodePDF,
    private val clipboard: ClipboardInteractor,
    private val syncAccountRepository: SyncAccountRepository,
    private val syncStateMonitor: SyncStateMonitor,
    private val syncEngine: SyncEngine,
    private val dispatchers: DispatcherProvider,
    private val syncFeatureToggle: SyncFeatureToggle,
    private val settingsPageFeature: SettingsPageFeature,
    private val syncPixels: SyncPixels,
    private val syncAutoRestoreManager: SyncAutoRestoreManager,
    private val syncAutoRestore: SyncAutoRestore,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val syncSetupWideEvent: SyncSetupWideEvent,
    private val loginAuditLogFeature: LoginAuditLogFeature,
    private val auditLogStateStore: AuditLogCheckStateStore,
    private val newLoginNotifier: NewLoginNotifier,
    private val newLoginNotificationPermission: NewLoginNotificationPermission,
    private val newLoginNotificationSetting: NewLoginNotificationSetting,
) : ViewModel() {

    private val syncStateObserverJob = ConflatedJob()
    private val backgroundRefreshJob = ConflatedJob()
    private val fetchDevicesJob = ConflatedJob()
    private val newDeviceBannerJob = ConflatedJob()
    private val newLoginNotificationsJob = ConflatedJob()

    // @Volatile because loadAutoRestoreState() writes these on the IO dispatcher while
    // onScreenExit() reads them from a different coroutine launched on the IO dispatcher.
    @Volatile private var autoRestoreAvailable = false

    // null until the first load from preference; used by onScreenExit() to detect changes.
    @Volatile private var initialAutoRestoreEnabled: Boolean? = null

    private val command = Channel<Command>(1, DROP_OLDEST)
    private val viewState = MutableStateFlow(ViewState())

    // We hide the settings while a deep link starts a Sync flow, so they don't flash before the flow's screen covers them.
    // It lives outside viewState because signedOutState() would reset it.
    private val isContentHidden = MutableStateFlow(false)

    private val newDeviceBanner = MutableStateFlow<NewDeviceBanner?>(null)

    private val newLoginNotifications = MutableStateFlow<NewLoginNotificationsLoad>(NewLoginNotificationsLoad.Loading)

    val syncAuthenticator: SyncAuthenticator = syncAuthenticators.newAuthenticator(viewModelScope)

    fun onScreenOpened() {
        syncPixels.fireSyncSettingsShown(screenLaunchSource)
    }

    fun commands(): Flow<Command> = command.receiveAsFlow().onStart {
        checkIfDeviceSupported()
    }

    fun viewState(): Flow<ViewState> =
        viewState.onStart {
            observeState()
        }.combine(isContentHidden) { state, isContentHidden ->
            state.copy(isContentHidden = isContentHidden)
        }.combine(newDeviceBanner) { state, banner ->
            state.copy(newDeviceBanner = banner)
        }.combine(newLoginNotifications) { state, load ->
            val notifications = (load as? NewLoginNotificationsLoad.Loaded)?.state
            state.copy(
                newLoginNotifications = notifications,
                showNotifyMe = state.showAccount && load is NewLoginNotificationsLoad.Loaded && notifications == null,
            )
        }.flowOn(dispatchers.io())

    private fun observeState() {
        // Reset so the next updateSignedInState() call re-reads from DataStore. This is necessary because
        // the setup flow writes the auto-restore preference AFTER account creation, but the
        // syncStateMonitor can fire the signed-in event (and cache initialAutoRestoreEnabled=false)
        // while SetupAccountActivity is still on top and the user hasn't confirmed their preference yet.
        initialAutoRestoreEnabled = null
        syncStateObserverJob += syncStateMonitor.syncState()
            .onEach { syncState ->
                if (syncState == OFF) {
                    viewState.update { signedOutState() }
                } else {
                    updateSignedInState()
                }
                refreshNewLoginNotifications()
            }.onStart {
                refreshNewLoginNotifications()
                initViewStateThisDeviceState()
                fetchRemoteDevices()
                syncEngine.triggerSync(FEATURE_READ)
                schedulePeriodicRefresh()
            }.flowOn(dispatchers.io())
            .launchIn(viewModelScope)
        observeNewDeviceBanner()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeNewDeviceBanner() {
        // Sign-out clears the pending logins without the store's flow emitting, so start again on each sign-in and sign-out.
        newDeviceBannerJob += syncStateMonitor.syncState()
            .map { it != OFF }
            .distinctUntilChanged()
            .flatMapLatest { newDeviceBannerUpdates() }
            .onEach { newDeviceBanner.value = it }
            .flowOn(dispatchers.io())
            .launchIn(viewModelScope)
    }

    private suspend fun newDeviceBannerUpdates(): Flow<NewDeviceBanner?> {
        val canShow = syncAccountRepository.isSignedIn() && loginAuditLogFeature.isNotificationEnabled()
        if (!canShow) return flowOf(null)
        return auditLogStateStore.pendingLogins().map { NewDeviceBanner.from(it) }
    }

    private fun refreshNewLoginNotifications() {
        newLoginNotificationsJob += viewModelScope.launch(dispatchers.io()) {
            newLoginNotifications.value = NewLoginNotificationsLoad.Loaded(loadNewLoginNotifications())
        }
    }

    private suspend fun loadNewLoginNotifications(): NewLoginNotificationsViewState? {
        if (!syncAccountRepository.isSignedIn() || !loginAuditLogFeature.isNotificationEnabled()) return null
        val enabled = newLoginNotificationSetting.isEnabled()
        val canPost = newLoginNotificationPermission.canPost()
        return NewLoginNotificationsViewState(
            switchOn = enabled && canPost,
            showCard = enabled && !canPost && !newLoginNotificationSetting.isCardDismissed(),
        )
    }

    private fun schedulePeriodicRefresh() {
        backgroundRefreshJob += viewModelScope.launch(dispatchers.io()) {
            while (isActive) {
                delay(SETTINGS_REFRESH_RATE_MS)
                if (syncAccountRepository.isSignedIn()) {
                    fetchRemoteDevices(showLoadingState = false)
                }
            }
        }
    }

    private suspend fun checkIfDeviceSupported() {
        val isSupported = withContext(dispatchers.io()) {
            syncAccountRepository.isSyncSupported()
        }
        if (!isSupported) {
            command.send(ShowDeviceUnsupported)
        }
    }

    private suspend fun updateSignedInState() {
        val autoRestoreState = if (initialAutoRestoreEnabled == null) loadAutoRestoreState() else null
        val showAccount = syncAccountRepository.isSignedIn()
        val thisDevice = syncAccountRepository.getThisConnectedDevice()
        val showDeviceActivity = loginAuditLogFeature.isAuditLogEnabled()
        val signedOutState = signedOutState()

        viewState.update { current ->
            val syncedDevices = current.syncedDevices.ifEmpty {
                thisDevice?.let { listOf(SyncedDevice(it)) } ?: return@update signedOutState
            }
            signedOutState.copy(
                showAccount = showAccount,
                syncedDevices = syncedDevices,
                showAutoRestoreToggle = autoRestoreState?.showToggle ?: autoRestoreAvailable,
                autoRestoreEnabled = autoRestoreState?.enabled ?: current.autoRestoreEnabled,
                isThisDeviceSyncing = current.isThisDeviceSyncing,
                showDeviceActivity = showDeviceActivity,
            )
        }
    }

    private suspend fun initViewStateThisDeviceState() {
        withContext(dispatchers.io()) {
            if (!syncAccountRepository.isSignedIn()) {
                viewState.update { signedOutState() }
            } else {
                updateSignedInState()
            }
        }
    }

    private suspend fun loadAutoRestoreState(): AutoRestoreState {
        autoRestoreAvailable = syncAutoRestoreManager.isAutoRestoreAvailable()
        if (!autoRestoreAvailable) {
            return AutoRestoreState(showToggle = false, enabled = false)
        }

        val enabled = syncAutoRestoreManager.isRestoreOnReinstallEnabled().also { initialAutoRestoreEnabled = it }
        syncPixels.fireAutoRestoreSettingsPageShown()
        return AutoRestoreState(showToggle = true, enabled = enabled)
    }

    private data class AutoRestoreState(val showToggle: Boolean, val enabled: Boolean)

    data class ViewState(
        val showAccount: Boolean = false,
        val syncedDevices: List<SyncDeviceListItem> = emptyList(),
        val disabledSetupFlows: List<SetupFlows> = emptyList(),
        val aiChatSyncEnabled: Boolean = false,
        val newDesktopBrowserSettingEnabled: Boolean = false,
        val showAutoRestoreToggle: Boolean = false,
        val autoRestoreEnabled: Boolean = false,
        val isThisDeviceSyncing: Boolean = false,
        val isContentHidden: Boolean = false,
        val showDeviceActivity: Boolean = false,
        val newDeviceBanner: NewDeviceBanner? = null,
        val newLoginNotifications: NewLoginNotificationsViewState? = null,
        val showNotifyMe: Boolean = false,
    )

    private sealed interface NewLoginNotificationsLoad {
        data object Loading : NewLoginNotificationsLoad
        data class Loaded(val state: NewLoginNotificationsViewState?) : NewLoginNotificationsLoad
    }

    data class NewLoginNotificationsViewState(
        val switchOn: Boolean,
        val showCard: Boolean,
    )

    sealed class SetupFlows {
        data object SignInFlow : SetupFlows()
        data object CreateAccountFlow : SetupFlows()
    }

    sealed class Command {
        data class SyncWithAnotherDevice(val launchSource: String) : Command()
        data class AddAnotherDevice(val launchSource: String) : Command()
        data class DeepLinkIntoSetup(
            val barcodeSyncUrl: SyncBarcodeUrl,
            val isSignedIn: Boolean,
            val launchSource: String,
        ) : Command()

        data class AskSetupSyncDeepLink(val syncBarcodeUrl: SyncBarcodeUrl, val launchSource: String) : Command()
        data class IntroCreateAccount(val launchSource: String) : Command()
        data class IntroRecoverSyncData(val launchSource: String) : Command()
        data class AskTurnOffSync(
            val thisDevice: ConnectedDevice,
            val allDevices: List<ConnectedDevice>,
        ) : Command()
        data class AskTurnOffThisDevice(val device: ConnectedDevice) : Command()
        data object AskSyncWithDesktop : Command()
        data object AskDeleteServerData : Command()
        data object CheckIfUserHasStoragePermission : Command()
        data class RecoveryCodePDFSuccess(val recoveryCodePDFFile: File) : Command()
        data class AskEditDevice(val device: ConnectedDevice) : Command()
        data class ShowError(
            @StringRes val message: Int,
            val reason: String = "",
        ) : Command()

        data class ShowMessage(
            @StringRes val message: Int,
        ) : Command()

        data object ShowDeviceUnsupported : Command()
        data class LaunchSyncGetOnOtherPlatforms(val source: SyncGetOnOtherPlatformsLaunchSource) : Command()
        data class LaunchLearnMore(val url: String) : Command()
        data object LaunchDeviceActivity : Command()
        data object RequestNotificationPermission : Command()
        data object AskOpenNotificationSettings : Command()
        data class OpenNotificationSettings(val intent: Intent) : Command()
        data class ShowPreviousSessionReady(val syncEntryPoint: SyncEntryPoint, val launchSource: String) : Command()
        data class LaunchOriginalFlow(
            val syncEntryPoint: SyncEntryPoint,
            val isAuthRequired: Boolean,
            val launchSource: String,
        ) : Command()
    }

    fun onSyncWithAnotherDevice() {
        startSyncWithAnotherDevice(screenLaunchSource)
    }

    private fun startSyncWithAnotherDevice(launchSource: String) {
        syncSetupWideEvent.onFlowStarted(launchSource, SetupMode.MULTI_DEVICE)
        syncSetupWideEvent.onUnifiedFlowStarted(launchSource, SetupMode.MULTI_DEVICE)
        viewModelScope.launch(dispatchers.io()) {
            if (syncAutoRestore.canRestore()) {
                command.send(ShowPreviousSessionReady(SyncEntryPoint.ADD_DEVICE, launchSource))
            } else {
                withAuthentication(AuthenticationSource.SETTINGS_NOT_SYNCED, pairing = true) {
                    command.send(Command.SyncWithAnotherDevice(launchSource))
                }
            }
        }
    }

    fun onAddAnotherDevice() {
        startAddAnotherDevice(screenLaunchSource)
    }

    private fun startAddAnotherDevice(launchSource: String) {
        syncSetupWideEvent.onFlowStarted(launchSource, SetupMode.MULTI_DEVICE)
        syncSetupWideEvent.onUnifiedFlowStarted(launchSource, SetupMode.MULTI_DEVICE)
        viewModelScope.launch {
            withAuthentication(AuthenticationSource.SETTINGS_SYNCED, pairing = true) {
                command.send(Command.AddAnotherDevice(launchSource))
            }
        }
    }

    fun onSyncThisDevice() {
        syncPixels.fireBackupThisDeviceTapped()
        startSyncThisDevice(screenLaunchSource)
    }

    private fun startSyncThisDevice(launchSource: String) {
        viewState.update { it.setThisDeviceSyncInProgress() }
        viewModelScope.launch(dispatchers.io()) {
            syncSetupWideEvent.onFlowStarted(launchSource, SetupMode.SINGLE_DEVICE)
            syncSetupWideEvent.onUnifiedFlowStarted(launchSource, SetupMode.SINGLE_DEVICE)
            if (syncAutoRestore.canRestore()) {
                command.send(ShowPreviousSessionReady(SyncEntryPoint.SYNC_NEW_ACCOUNT, launchSource))
            } else {
                command.send(IntroCreateAccount(launchSource))
            }
        }
    }

    fun onRecoverYourSyncedData() {
        val launchSource = screenLaunchSource
        syncSetupWideEvent.onFlowStarted(launchSource, SetupMode.RECOVERY)
        syncSetupWideEvent.onUnifiedFlowStarted(launchSource, SetupMode.RECOVERY)
        syncPixels.fireRecoverSyncDataTapped()
        viewModelScope.launch(dispatchers.io()) {
            if (syncAutoRestore.canRestore()) {
                command.send(ShowPreviousSessionReady(SyncEntryPoint.RECOVER_SYNCED_DATA, launchSource))
            } else {
                syncPixels.fireAutoRestoreSettingsManualRecoveryShown()
                command.send(Command.IntroRecoverSyncData(launchSource))
            }
        }
    }

    fun onContinueSetupAfterSkipRestore(syncEntryPoint: SyncEntryPoint, launchSource: String) {
        viewModelScope.launch(dispatchers.io()) {
            val source = syncEntryPoint.toAutoRestorePixelSource()
            when (val result = syncAutoRestoreManager.clearAutoRestoreData()) {
                is Success -> {
                    syncPixels.fireAutoRestorePreservedAccountCleared(source)
                    // We only get here after the previous session screen authenticated the user, so we don't ask again.
                    command.send(Command.LaunchOriginalFlow(syncEntryPoint, isAuthRequired = false, launchSource))
                }
                is Error -> {
                    viewState.update { it.setThisDeviceSyncIdle() }
                    syncPixels.fireAutoRestorePreservedAccountClearFailed(
                        source = source,
                        errorCode = result.code.toString(),
                        errorMessage = result.reason,
                    )
                    syncSetupWideEvent.onUnifiedSessionRestoreFailed(SetupFailureReason.LOCAL_STORAGE_FAILED)
                    command.send(ShowError(R.string.sync_general_error, result.reason))
                }
            }
        }
    }

    private fun fetchRemoteDevices(showLoadingState: Boolean = true) {
        fetchDevicesJob += viewModelScope.launch(dispatchers.io()) {
            if (showLoadingState) {
                viewState.update { it.showDeviceListItemLoading() }
            }

            val result = syncAccountRepository.getConnectedDevices()
            ensureActive() // don't apply a result that was superseded while in flight
            viewState.update { current ->
                if (result is Success) {
                    current.hideDeviceListItemLoading().setDevices(result.data.map { SyncedDevice(it) })
                } else {
                    current.hideDeviceListItemLoading()
                }
            }
        }
    }

    fun onTurnOffSyncConfirmed(connectedDevice: ConnectedDevice) {
        viewModelScope.launch(dispatchers.io()) {
            syncPixels.fireUserConfirmedToTurnOffSync()

            viewState.update { it.hideAccount().setThisDeviceSyncIdle() }
            when (val result = syncAccountRepository.logout(connectedDevice.deviceId)) {
                is Error -> {
                    viewState.update { it.showAccount() }
                    command.send(ShowError(R.string.sync_turn_off_error, result.reason))
                }

                is Success -> {
                    viewState.update { signedOutState() }
                }
            }
        }
    }

    fun onTurnOffSyncCancelled() {
        showAccountDetailsIfNeeded()
    }

    fun onPairingDismissed() {
        syncSetupWideEvent.onUnifiedUserClosed()
    }

    fun onConnectionCancelled() {
        onPairingDismissed()
        syncSetupWideEvent.onFlowCancelled()
        showAccountDetailsIfNeeded()
    }

    fun onDeleteAccountClicked() {
        viewModelScope.launch {
            withAuthentication(AuthenticationSource.SETTINGS_SYNCED) {
                askTurnOffSync()
            }
        }
    }

    private suspend fun askTurnOffSync() {
        val allDevices = viewState.value.syncedDevices.filterIsInstance<SyncedDevice>().map { it.device }
        val thisDevice = allDevices.firstOrNull { it.thisDevice } ?: return
        syncPixels.fireTurnOffSheetShown()
        command.send(AskTurnOffSync(thisDevice = thisDevice, allDevices = allDevices))
    }

    fun onTurnOffThisDeviceClicked(device: ConnectedDevice) {
        syncPixels.fireTurnOffOptionSelected(TurnOffOption.THIS_DEVICE)
        viewModelScope.launch {
            command.send(AskTurnOffThisDevice(device))
        }
    }

    fun onTurnOffAndDeleteServerDataClicked() {
        syncPixels.fireTurnOffOptionSelected(TurnOffOption.ALL_DEVICES_AND_SERVER_DATA)
        viewModelScope.launch {
            command.send(AskDeleteServerData)
        }
    }

    fun onDeleteServerDataConfirmationShown() {
        syncPixels.fireDeleteServerDataConfirmationShown()
    }

    fun onDeleteServerDataConfirmed() {
        syncPixels.fireDeleteServerDataConfirmationConfirmed()
        viewModelScope.launch {
            runAuthenticated(pairing = false, action = ::onDeleteAccountConfirmed) {
                syncAuthenticator.requireAuthentication(AuthenticationSource.SETTINGS_SYNCED)
            }
        }
    }

    fun onDeleteServerDataCancelled() {
        syncPixels.fireDeleteServerDataConfirmationDismissed()
        onDeleteAccountCancelled()
    }

    private fun onDeleteAccountConfirmed() {
        viewModelScope.launch(dispatchers.io()) {
            viewState.update { it.hideAccount() }
            when (val result = syncAccountRepository.deleteAccount()) {
                is Error -> {
                    viewState.update { it.showAccount() }
                    command.send(ShowError(R.string.sync_turn_off_error, result.reason))
                }

                is Success -> {
                    viewState.update { signedOutState() }
                }
            }
        }
    }

    private fun onDeleteAccountCancelled() {
        showAccountDetailsIfNeeded()
    }

    fun onSaveRecoveryCodeClicked() {
        viewModelScope.launch {
            withAuthentication(AuthenticationSource.SETTINGS_SYNCED) {
                command.send(CheckIfUserHasStoragePermission)
            }
        }
    }

    fun onCopyRecoveryCodeClicked() {
        viewModelScope.launch(dispatchers.io()) {
            withAuthentication(AuthenticationSource.SETTINGS_SYNCED) {
                when (val result = syncAccountRepository.getRecoveryCode()) {
                    is Success -> {
                        val isNotificationShown = clipboard.copyToClipboard(result.data.rawCode, isSensitive = true)
                        if (!isNotificationShown) {
                            command.send(ShowMessage(R.string.sync_code_copied_message))
                        }
                    }

                    is Error -> {
                        command.send(ShowError(R.string.sync_general_error, result.reason))
                    }
                }
            }
        }
    }

    fun onAutoRestoreToggleChanged(enabled: Boolean) {
        logcat { "Sync-Recovery: restore on reinstall toggle changed to $enabled (pending until screen stopped)" }
        viewState.update { it.copy(autoRestoreEnabled = enabled) }
    }

    fun onScreenExit() {
        isContentHidden.value = false
        val current = viewState.value
        val initial = initialAutoRestoreEnabled
        if (!autoRestoreAvailable || initial == null) {
            logcat { "Sync-Recovery: screen exit — auto-restore not available, nothing to write" }
            return
        }
        if (current.autoRestoreEnabled == initial) {
            logcat { "Sync-Recovery: screen exit — restore on reinstall unchanged (${current.autoRestoreEnabled}), nothing to write" }
            return
        }
        logcat { "Sync-Recovery: screen exit — committing restore on reinstall: $initial -> ${current.autoRestoreEnabled}" }

        // appCoroutineScope as we don't want this cancelled even if the activity / view model lifecycle ends
        appCoroutineScope.launch(dispatchers.io()) {
            if (current.autoRestoreEnabled) {
                syncPixels.fireAutoRestoreSettingsPageToggleEnabled()
                syncAccountRepository.getRecoveryCode()
                    .onSuccess { authCode ->
                        val deviceId = syncAccountRepository.getThisConnectedDevice()?.deviceId
                        syncAutoRestoreManager.saveAutoRestoreData(authCode.rawCode, deviceId)
                        initialAutoRestoreEnabled = true
                    }
                    .onFailure { error ->
                        logcat(LogPriority.ERROR) { "Sync-Recovery: failed to get recovery code, preference not written - ${error.reason}" }
                    }
            } else {
                syncPixels.fireAutoRestoreSettingsPageToggleDisabled()
                logcat { "Sync-Recovery: clearing recovery payload from Block Store" }
                syncAutoRestoreManager.clearAutoRestoreData()
                initialAutoRestoreEnabled = false
            }
        }
    }

    fun generateRecoveryCode(viewContext: Context) {
        viewModelScope.launch(dispatchers.io()) {
            syncAccountRepository.getRecoveryCode().onSuccess { authCode ->
                kotlin.runCatching {
                    recoveryCodePDF.generateAndStoreRecoveryCodePDF(viewContext, authCode.rawCode)
                }.onSuccess { generateRecoveryCodePDF ->
                    command.send(RecoveryCodePDFSuccess(generateRecoveryCodePDF))
                }.onFailure {
                    syncPixels.fireSyncAccountErrorPixel(Error(reason = it.message.toString()), type = SyncAccountOperation.CREATE_PDF)
                    command.send(ShowError(R.string.sync_recovery_pdf_error))
                }
            }.onFailure {
                command.send(ShowError(R.string.sync_recovery_pdf_error))
            }
        }
    }

    fun onEditDeviceClicked(device: ConnectedDevice) {
        viewModelScope.launch {
            withAuthentication(AuthenticationSource.SETTINGS_SYNCED) {
                command.send(AskEditDevice(device))
            }
        }
    }

    fun onRemoveDeviceConfirmed(device: ConnectedDevice) {
        viewModelScope.launch(dispatchers.io()) {
            viewState.update { it.showDeviceListItemLoading(device) }
            when (val result = syncAccountRepository.logout(device.deviceId)) {
                is Error -> {
                    viewState.update { it.hideDeviceListItemLoading(device) }
                    command.send(ShowError(R.string.sync_remove_device_error, result.reason))
                }

                is Success -> {
                    // Remove the device optimistically instead of refetching: a fetch that read the
                    // server before the logout could otherwise land afterwards and re-insert the
                    // device until the next periodic refresh corrects it.
                    fetchDevicesJob.cancel()
                    viewState.update { current ->
                        current.setDevices(
                            current.syncedDevices.filterNot { it is SyncedDevice && it.device.deviceId == device.deviceId },
                        )
                    }
                }
            }
        }
    }

    fun onDeviceEdited(editedConnectedDevice: ConnectedDevice) {
        viewModelScope.launch(dispatchers.io()) {
            viewState.update { it.showDeviceListItemLoading(editedConnectedDevice) }
            when (val result = syncAccountRepository.renameDevice(editedConnectedDevice)) {
                is Error -> {
                    viewState.update { it.hideDeviceListItemLoading(editedConnectedDevice) }
                    command.send(ShowError(R.string.sync_edit_device_error, result.reason))
                }

                is Success -> fetchRemoteDevices()
            }
        }
    }

    fun onDeviceConnected() {
        viewState.update { it.setThisDeviceSyncIdle() }
        fetchRemoteDevices()
    }

    fun onDevicesUpdated() {
        fetchRemoteDevices(showLoadingState = false)
    }

    fun onGetOnOtherPlatformsClickedWhenSyncDisabled() {
        viewModelScope.launch(dispatchers.main()) {
            command.send(LaunchSyncGetOnOtherPlatforms(source = SOURCE_SYNC_DISABLED))
        }
    }

    fun onGetOnOtherPlatformsClickedWhenSyncEnabled() {
        viewModelScope.launch(dispatchers.main()) {
            command.send(LaunchSyncGetOnOtherPlatforms(source = SOURCE_SYNC_ENABLED))
        }
    }

    fun onSyncWithDesktopSelected() {
        onAddAnotherDevice()
    }

    fun onNoDesktopAppSelected() {
        viewModelScope.launch(dispatchers.main()) {
            command.send(LaunchSyncGetOnOtherPlatforms(source = SOURCE_PROMOTION_BOOKMARK_ADDED_DIALOG))
        }
    }

    fun onDeviceActivityClicked() {
        viewModelScope.launch {
            command.send(Command.LaunchDeviceActivity)
        }
    }

    fun onNewDeviceBannerReviewClicked() {
        onDeviceActivityClicked()
    }

    fun onNewDeviceBannerCloseClicked() {
        val shown = newDeviceBanner.value?.entryIds ?: return
        viewModelScope.launch(dispatchers.io()) {
            // Only the logins on screen: one found while the user tapped Close must still show.
            auditLogStateStore.update { state -> state.copy(pendingLogins = state.pendingLogins.filterNot { it.entryId in shown }) }
            newLoginNotifier.cancel()
        }
    }

    fun onNewLoginNotificationsToggled(enabled: Boolean, shouldShowRationale: Boolean) {
        viewModelScope.launch(dispatchers.io()) {
            newLoginNotificationSetting.setEnabled(enabled)
            if (enabled) {
                when (newLoginNotificationPermission.nextStep(shouldShowRationale)) {
                    Step.NONE -> Unit
                    Step.REQUEST_PERMISSION -> command.send(Command.RequestNotificationPermission)
                    Step.OPEN_SETTINGS -> command.send(Command.AskOpenNotificationSettings)
                }
            }
            refreshNewLoginNotifications()
        }
    }

    fun onOpenNotificationSettingsConfirmed() {
        viewModelScope.launch(dispatchers.io()) {
            command.send(Command.OpenNotificationSettings(newLoginNotificationPermission.settingsIntent()))
        }
    }

    fun onEnableNotificationsClicked(shouldShowRationale: Boolean) {
        viewModelScope.launch(dispatchers.io()) {
            when (newLoginNotificationPermission.nextStep(shouldShowRationale)) {
                Step.NONE -> refreshNewLoginNotifications()
                Step.REQUEST_PERMISSION -> command.send(Command.RequestNotificationPermission)
                Step.OPEN_SETTINGS -> command.send(Command.OpenNotificationSettings(newLoginNotificationPermission.settingsIntent()))
            }
        }
    }

    fun onEnableNotificationsCardCloseClicked() {
        viewModelScope.launch(dispatchers.io()) {
            newLoginNotificationSetting.dismissCard()
            refreshNewLoginNotifications()
        }
    }

    fun onNotificationPermissionResult() {
        refreshNewLoginNotifications()
    }

    fun onLearnMoreClicked() {
        viewModelScope.launch {
            command.send(Command.LaunchLearnMore(LEARN_MORE_URL))
        }
    }

    fun onSyncThisDeviceCanceled() {
        viewState.update { it.setThisDeviceSyncIdle() }
    }

    private fun showAccountDetailsIfNeeded() {
        viewModelScope.launch(dispatchers.io()) {
            if (syncAccountRepository.isSignedIn()) {
                viewState.update { it.showAccount() }
            } else {
                viewState.update { signedOutState() }
            }
        }
    }

    private fun disabledSetupFlows(): List<SetupFlows> {
        if (!syncFeatureToggle.allowSetupFlows()) return listOf(SetupFlows.SignInFlow, SetupFlows.CreateAccountFlow)
        if (!syncFeatureToggle.allowCreateAccount()) return listOf(SetupFlows.CreateAccountFlow)
        return emptyList()
    }

    private suspend fun signedOutState(): ViewState = ViewState(
        disabledSetupFlows = disabledSetupFlows(),
        aiChatSyncEnabled = syncFeatureToggle.allowAiChatSync(),
        newDesktopBrowserSettingEnabled = settingsPageFeature.newDesktopBrowserSettingEnabled().isEnabled(),
    )

    private suspend fun withAuthentication(
        source: AuthenticationSource,
        pairing: Boolean = false,
        action: suspend () -> Unit,
    ) = runAuthenticated(pairing, action) { syncAuthenticator.authenticate(source) }

    /** A deep link can come from a web page, so its prompt is the user's consent and never reuses an earlier verification. */
    private suspend fun withDeepLinkAuthentication(action: suspend () -> Unit) =
        runAuthenticated(pairing = true, action) {
            syncAuthenticator.requireAuthentication(AuthenticationSource.DEEP_LINK, DEEP_LINK_AUTH_REQUEST)
        }

    private suspend fun runAuthenticated(
        pairing: Boolean,
        action: suspend () -> Unit,
        authenticate: suspend () -> Response,
    ) {
        // We show the settings because the prompt would otherwise appear over a blank screen.
        isContentHidden.value = false
        val response = authenticate()
        if (pairing && response !is Response.Allowed) syncSetupWideEvent.onUnifiedUserClosed()

        when (response) {
            is Response.Allowed -> action()
            is Response.Canceled, Response.NotEnrolled -> Unit
            is Response.Failed -> {
                logcat(LogPriority.WARN) { "Sync: device authentication failed: ${response.reason.value} ${response.message}" }
                command.send(ShowError(R.string.sync_simplified_error_dialog_generic_body, "${response.message}\n${response.reason.value}"))
            }
        }
    }

    private fun ViewState.setDevices(devices: List<SyncDeviceListItem>) = copy(syncedDevices = devices)
    private fun ViewState.hideDeviceListItemLoading() = copy(syncedDevices = syncedDevices.filterNot { it is LoadingItem })
    private fun ViewState.hideDeviceListItemLoading(updatedDevice: ConnectedDevice): ViewState {
        return copy(
            syncedDevices = syncedDevices.map {
                if (it is SyncedDevice && it.device.deviceId == updatedDevice.deviceId) {
                    it.copy(loading = false)
                } else {
                    it
                }
            },
        )
    }
    private fun ViewState.showDeviceListItemLoading() = copy(syncedDevices = syncedDevices + LoadingItem)
    private fun ViewState.showDeviceListItemLoading(updatingDevice: ConnectedDevice): ViewState {
        return copy(
            syncedDevices = syncedDevices.map {
                if (it is SyncedDevice && it.device.deviceId == updatingDevice.deviceId) {
                    it.copy(loading = true)
                } else {
                    it
                }
            },
        )
    }

    private fun ViewState.showAccount() = copy(showAccount = true)
    private fun ViewState.hideAccount() = copy(showAccount = false)
    private fun ViewState.setThisDeviceSyncInProgress() = copy(isThisDeviceSyncing = true)
    private fun ViewState.setThisDeviceSyncIdle() = copy(isThisDeviceSyncing = false)

    fun processSetupDeepLink(setupUrl: String) {
        logcat { "Sync-setup: got setup deep link $setupUrl" }
        viewModelScope.launch(dispatchers.io()) {
            val parsed = SyncBarcodeUrl.parseUrl(setupUrl)
            if (parsed == null) {
                logcat { "Sync-setup: failed to parse setup URL $setupUrl" }
                return@launch
            }
            syncSetupWideEvent.onFlowStarted(screenLaunchSource, SetupMode.MULTI_DEVICE)
            syncSetupWideEvent.onUnifiedFlowStarted(screenLaunchSource, SetupMode.MULTI_DEVICE)
            syncSetupWideEvent.onUnifiedCodeInputStarted(ConnectMethod.LINK)
            when (parsed.protocolVersion) {
                SyncBarcodeUrl.ProtocolVersion.V1 -> {
                    // V1 URL-based sync setup only accepts exchange codes
                    if (syncAccountRepository.parseSyncAuthCode(setupUrl) !is SyncAuthCode.Exchange) {
                        syncSetupWideEvent.onUnifiedCodeRejected()
                        logcat { "Sync-setup: v1 deep-link URL does not carry an exchange code; ignoring silently" }
                        return@launch
                    }
                    syncSetupWideEvent.onUnifiedConfirmationScreenShown()
                    command.send(Command.AskSetupSyncDeepLink(parsed, screenLaunchSource))
                }
                SyncBarcodeUrl.ProtocolVersion.V2 -> {
                    // V2 exchanges have their own user confirmation built into the protocol
                    // (the Joiner/Host confirmation surfaced by the runner)
                    logcat { "Sync-setup: v2 deep link; bypassing legacy confirmation dialog" }
                    withDeepLinkAuthentication {
                        command.send(Command.DeepLinkIntoSetup(parsed, syncAccountRepository.isSignedIn(), screenLaunchSource))
                    }
                }
            }
        }
    }

    /**
     * Starts the Sync flow and returns whether the settings start hidden. Only creating an account opens without the settings
     * behind it; adding a device and joining an account open over them. The real decision waits for the account read below,
     * so we go by the cached sign-in state and hide when it isn't known yet. We return the value so the caller can apply it
     * on the first frame, before the view state arrives.
     */
    fun processSourceDeepLink(joinExistingAccount: Boolean, offerDesktopApp: Boolean): Boolean {
        val hidesContent = !joinExistingAccount && syncAccountRepository.cachedIsSignedIn() != true
        isContentHidden.value = hidesContent
        viewModelScope.launch(dispatchers.io()) {
            val isSignedIn = syncAccountRepository.isSignedIn()
            val setupFlow = if (joinExistingAccount) SetupFlows.SignInFlow else SetupFlows.CreateAccountFlow
            when {
                isSignedIn && offerDesktopApp -> {
                    // We show the settings because the sheet would otherwise appear over a blank screen.
                    isContentHidden.value = false
                    command.send(Command.AskSyncWithDesktop)
                }
                isSignedIn -> startAddAnotherDevice(screenLaunchSource)
                setupFlow in disabledSetupFlows() -> isContentHidden.value = false
                joinExistingAccount -> startSyncWithAnotherDevice(screenLaunchSource)
                else -> startSyncThisDevice(screenLaunchSource)
            }
        }
        return hidesContent
    }

    fun onUserDeclinedDeepLinkIntoSync() {
        syncSetupWideEvent.onUnifiedConfirmationDeclined()
    }

    fun onUserAgreedToDeepLinkIntoSync(barcodeSyncUrl: SyncBarcodeUrl, launchSource: String) {
        syncSetupWideEvent.onUnifiedConfirmationAccepted()
        viewModelScope.launch(dispatchers.io()) {
            withDeepLinkAuthentication {
                command.send(Command.DeepLinkIntoSetup(barcodeSyncUrl, syncAccountRepository.isSignedIn(), launchSource))
            }
        }
    }

    companion object {
        private const val SETTINGS_REFRESH_RATE_MS = 5_000L
        private val DEEP_LINK_AUTH_REQUEST = SyncAuthRequest.copy(
            verifyText = VerifyText(
                title = R.string.sync_simplified_deep_link_auth_prompt_title,
                message = R.string.sync_simplified_deep_link_auth_prompt_message,
            ),
        )
        private const val LEARN_MORE_URL =
            "https://duckduckgo.com/duckduckgo-help-pages/sync-and-backup/recovery-codes-and-troubleshooting#data-expiration"
    }

    @AssistedFactory
    interface Factory {
        fun create(screenLaunchSource: String): SyncActivityViewModel

        class Provider(
            private val assistedFactory: Factory,
            private val screenLaunchSource: String,
        ) : ViewModelProvider.Factory {

            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return assistedFactory.create(screenLaunchSource) as T
            }
        }
    }
}
