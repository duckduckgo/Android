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

package com.duckduckgo.sync.impl.ui.pairing.process

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.sync.impl.AccountErrorCodes.ALREADY_SIGNED_IN
import com.duckduckgo.sync.impl.DispatchOutcome
import com.duckduckgo.sync.impl.ExchangeResult.AccountSwitchingRequired
import com.duckduckgo.sync.impl.ExchangeResult.LoggedIn
import com.duckduckgo.sync.impl.ExchangeResult.Pending
import com.duckduckgo.sync.impl.Result.Error
import com.duckduckgo.sync.impl.RouteDecision
import com.duckduckgo.sync.impl.SyncAccountRepository
import com.duckduckgo.sync.impl.SyncAuthCode.Exchange
import com.duckduckgo.sync.impl.SyncAuthCode.Recovery
import com.duckduckgo.sync.impl.SyncAuthCode.Unknown
import com.duckduckgo.sync.impl.SyncCodeDispatcher
import com.duckduckgo.sync.impl.SyncCodeType
import com.duckduckgo.sync.impl.autorestore.SyncAutoRestoreManager
import com.duckduckgo.sync.impl.exchange.ExchangeProtocolVersion
import com.duckduckgo.sync.impl.onFailure
import com.duckduckgo.sync.impl.onSuccess
import com.duckduckgo.sync.impl.pixels.SwitchedAccountDetector
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.CodeVersion
import com.duckduckgo.sync.impl.pixels.SyncPixels.ConnectMethod
import com.duckduckgo.sync.impl.pixels.SyncPixels.PeerKind
import com.duckduckgo.sync.impl.pixels.SyncPixels.ScreenType
import com.duckduckgo.sync.impl.pixels.SyncPixels.ScreenType.SYNC_CONNECT
import com.duckduckgo.sync.impl.pixels.SyncPixels.ScreenType.SYNC_EXCHANGE
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupCancellationReason
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupFailureReason
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupMode
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupPath
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupRole
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupStep
import com.duckduckgo.sync.impl.pixels.fireSetupCancelledIfDenied
import com.duckduckgo.sync.impl.pixels.fireSetupFailed
import com.duckduckgo.sync.impl.pixels.toSetupFailureReason
import com.duckduckgo.sync.impl.ui.SyncEntryPoint
import com.duckduckgo.sync.impl.ui.devices.ParcelableDevice
import com.duckduckgo.sync.impl.ui.pairing.ExchangeV1PairingErrorContent
import com.duckduckgo.sync.impl.ui.pairing.ExchangeV2PairingErrorContent
import com.duckduckgo.sync.impl.ui.pairing.SyncPairingResult
import com.duckduckgo.sync.impl.ui.pairing.exchangeV2AlreadyPairedError
import com.duckduckgo.sync.impl.ui.pairing.exchangeV2UpgradeRequiredError
import com.duckduckgo.sync.impl.ui.pairing.toExchangeV1PairingError
import com.duckduckgo.sync.impl.ui.pairing.toExchangeV2PairingError
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import com.duckduckgo.sync.impl.wideevents.onPairingOutcome
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

class ProcessSyncCodeViewModel @AssistedInject constructor(
    @Assisted private val codeSource: SyncCodeSource,
    @Assisted private val launchSource: String,
    private val accountRepository: SyncAccountRepository,
    private val codeDispatcher: SyncCodeDispatcher,
    private val syncPixels: SyncPixels,
    private val syncAutoRestoreManager: SyncAutoRestoreManager,
    private val switchedAccountDetector: SwitchedAccountDetector,
    private val dispatchers: DispatcherProvider,
    private val setupEvent: SyncSetupWideEvent,
) : ViewModel() {
    private val _commands = Channel<Command>(Channel.BUFFERED)
    internal val commands = _commands.receiveAsFlow()

    private val _viewState = MutableStateFlow(ViewState())
    internal val viewState = _viewState.asStateFlow()

    private val syncCode: String get() = codeSource.code

    private val screenType: ScreenType
        get() = when {
            codeSource is SyncCodeSource.DeepLink -> SYNC_EXCHANGE
            codeSource.entryPoint == SyncEntryPoint.SYNC_NEW_ACCOUNT -> SYNC_CONNECT
            else -> SYNC_EXCHANGE
        }

    private val animationCompletionSignal = CompletableDeferred<Unit>()

    init {
        if (codeSource is SyncCodeSource.DeepLink) {
            syncPixels.fireSetupDeepLinkFlowStarted()
        }

        val method = when (codeSource) {
            is SyncCodeSource.Scanned -> ConnectMethod.SCAN_CODE
            is SyncCodeSource.Pasted -> ConnectMethod.PASTE_CODE
            is SyncCodeSource.DeepLink -> ConnectMethod.LINK
            is SyncCodeSource.Restored -> null
        }
        setupEvent.onPairingSessionReset()
        if (method != null) setupEvent.onUpdate { it.copy(connectMethod = method) }
        viewModelScope.launch(dispatchers.io()) {
            switchedAccountDetector.onPairingStarted()
            val decision = codeDispatcher.route(syncCode)
            fireCodeParsedPixel(decision)
            when (decision) {
                is RouteDecision.Legacy -> handleV1CodeDecision(decision)
                is RouteDecision.V2InProgress -> handleV2CodeDecision(decision)
            }
        }
    }

    fun onUserCanceled() {
        when (codeSource) {
            is SyncCodeSource.DeepLink -> {
                setupEvent.onCancelled(SetupCancellationReason.USER_CLOSED)
                syncPixels.fireSetupDeepLinkFlowAbandoned()
            }

            // Cancelling here returns to the scanner (ReadSyncCodeActivity), which owns the single
            // terminal "setup abandoned" pixel; firing it here too would double-count the abandon.
            // Restored has no scanner behind it and reports no abandonment.
            is SyncCodeSource.Scanned,
            is SyncCodeSource.Pasted,
            is SyncCodeSource.Restored,
            -> Unit
        }
    }

    fun onAcknowledgmentConfirmed() {
        dismissDialogAndRunAnimation()
    }

    fun onHostConfirmed() {
        handleRoleConfirmation()
        codeDispatcher.confirmHost()
    }

    fun onHostDenied() {
        _viewState.update { it.copy(dialog = null) }
        codeDispatcher.denyHost()
    }

    fun onJoinerConfirmed() {
        handleRoleConfirmation()
        codeDispatcher.confirmJoiner()
    }

    fun onJoinerDenied() {
        _viewState.update { it.copy(dialog = null) }
        codeDispatcher.denyJoiner()
    }

    fun onAnimationComplete() {
        animationCompletionSignal.complete(Unit)
    }

    fun onErrorDialogDismissed() {
        viewModelScope.launch {
            _commands.send(Command.SetPairingResult(SyncPairingResult.Failure))
            _commands.send(Command.Close)
        }
    }

    fun onUserAcceptedSwitchingAccount(encodedStringCode: String) {
        setupEvent.onStep(SetupStep.SYNC_CONFIRMATION)
        setupEvent.onStep(SetupStep.PREPARING_SYNC)
        _viewState.update { it.copy(dialog = null) }
        viewModelScope.launch(dispatchers.io()) {
            syncPixels.fireUserAcceptedSwitchingAccount()
            accountRepository.logoutAndJoinNewAccount(encodedStringCode)
                .onSuccess {
                    syncPixels.fireUserSwitchedAccount()
                    sendSuccess()
                }
                .onFailure { failure ->
                    showV1Error(failure)
                }
        }
    }

    fun onUserCancelledSwitchingAccount() {
        setupEvent.onCancelled(SetupCancellationReason.ACCOUNT_SWITCH_DECLINED)
        _viewState.update { it.copy(dialog = null) }
        viewModelScope.launch {
            syncPixels.fireUserCancelledSwitchingAccount()
            _commands.send(Command.SetPairingResult(SyncPairingResult.Failure))
            _commands.send(Command.Close)
        }
    }

    private suspend fun handleV1CodeDecision(decision: RouteDecision.Legacy) {
        _commands.send(Command.RunAcknowledgmentAnimation)
        val authCode = decision.authCode
        when (authCode) {
            is Unknown -> setupEvent.onCancelled(SetupCancellationReason.CODE_REJECTED)
            is Recovery -> {
                setupEvent.onUpdate { it.copy(setupMode = SetupMode.RECOVERY) }
                setupEvent.onStep(SetupStep.PREPARING_SYNC)
            }
            else -> {
                setupEvent.onUpdate { it.copy(setupMode = SetupMode.MULTI_DEVICE, flowVersion = ExchangeProtocolVersion.V1_0) }
                setupEvent.onStep(SetupStep.PREPARING_SYNC)
            }
        }
        withContext(dispatchers.io()) {
            val existingDeviceId = if (codeSource is SyncCodeSource.Restored) {
                syncAutoRestoreManager.retrieveRecoveryPayload()?.deviceId
            } else {
                null
            }
            accountRepository.processCode(authCode, existingDeviceId)
                .onSuccess {
                    when (authCode) {
                        is Exchange -> {
                            pollForV1RecoveryKey()
                        }

                        else -> {
                            switchedAccountDetector.onPaired()
                            sendSuccess()
                        }
                    }
                }
                .onFailure { failure ->
                    emitV1Error(failure)
                }
        }
    }

    private suspend fun pollForV1RecoveryKey() {
        var isPolling = true
        while (isPolling) {
            delay(POLLING_INTERVAL_EXCHANGE_FLOW)
            withContext(dispatchers.io()) { accountRepository.pollForRecoveryCodeAndLogin() }
                .onSuccess { result ->
                    when (result) {
                        is AccountSwitchingRequired -> {
                            setupEvent.onStep(SetupStep.CONFIRMATION_SCREEN)
                            syncPixels.fireAskUserToSwitchAccount()
                            _viewState.update { it.copy(dialog = DialogType.SwitchAccount(result.recoveryCode)) }
                            isPolling = false
                        }

                        is LoggedIn -> {
                            switchedAccountDetector.onPaired()
                            sendSuccess()
                            isPolling = false
                        }

                        is Pending -> Unit
                    }
                }
                .onFailure { failure ->
                    emitV1Error(failure)
                    isPolling = false
                }
        }
    }

    private suspend fun emitV1Error(failure: Error) {
        if (codeSource is SyncCodeSource.Restored) {
            fireAutoRestoreFailurePixels(failure.code.toString(), failure.reason)
        }
        if (failure.code == ALREADY_SIGNED_IN.code) {
            setupEvent.onStep(SetupStep.CONFIRMATION_SCREEN)
            syncPixels.fireAskUserToSwitchAccount()
            _viewState.update { it.copy(dialog = DialogType.SwitchAccount(syncCode)) }
        } else {
            showV1Error(failure)
        }
    }

    private suspend fun showV1Error(failure: Error) {
        setupEvent.onFailed(failure.code.toSetupFailureReason())
        _commands.send(Command.ShowV1Error(failure.toExchangeV1PairingError()))
    }

    private suspend fun handleV2CodeDecision(decision: RouteDecision.V2InProgress) {
        if (decision.codeType == SyncCodeType.RECOVERY) {
            setupEvent.onUpdate { it.copy(setupMode = SetupMode.RECOVERY) }
        } else {
            setupEvent.onUpdate { it.copy(setupMode = SetupMode.MULTI_DEVICE) }
        }
        decision.outcomes.collect(::processV2Outcome)
    }

    private suspend fun processV2Outcome(outcome: DispatchOutcome) {
        setupEvent.onPairingOutcome(outcome)
        syncPixels.fireSetupFailed(screenType, launchSource, outcome)
        syncPixels.fireSetupCancelledIfDenied(screenType, launchSource, outcome)

        when (outcome) {
            // This screen only processes a code that was already scanned or entered, so it never displays one of its own.
            is DispatchOutcome.LinkingCodeReady -> Unit

            is DispatchOutcome.HostConfirmationRequested -> {
                _viewState.update {
                    it.copy(
                        protocolVersion = outcome.protocolVersion,
                        dialog = DialogType.HostConfirmation(outcome.peerName, outcome.peerKind),
                    )
                }
            }

            is DispatchOutcome.JoinerConfirmationRequested -> {
                _viewState.update {
                    it.copy(
                        protocolVersion = outcome.protocolVersion,
                        dialog = DialogType.JoinerConfirmation(outcome.peerName, outcome.peerKind),
                    )
                }
            }

            is DispatchOutcome.LoggedIn -> {
                val stateBeforeLogin = viewState.value
                _viewState.update { it.copy(isLoggedIn = true, isWaitingForOtherDevice = false, dialog = null) }
                // The animation normally starts on role confirmation (v2.1+) or on confirming the
                // acknowledgment dialog (v2.0); if the login lands while that dialog is still open, or
                // while we were waiting for the other device (where confirming skips the animation), it
                // has to be started here or the wait below would never finish. A duplicate command is
                // harmless: the Activity plays the animation at most once.
                val startAnimation = outcome.path == SetupPath.RECOVERY ||
                    stateBeforeLogin.isWaitingForOtherDevice ||
                    stateBeforeLogin.dialog == DialogType.PairingAcknowledgment
                if (startAnimation) {
                    _commands.send(Command.RunAcknowledgmentAnimation)
                }
                switchedAccountDetector.onPaired()
                sendSuccess(outcome.path, outcome.myRole, outcome.peerKind)
            }

            is DispatchOutcome.AlreadyConnected -> {
                _viewState.update { it.copy(dialog = null) }
                _commands.send(Command.ShowV2Error(exchangeV2AlreadyPairedError))
            }

            is DispatchOutcome.JoinOutcomeUnknown -> {
                _viewState.update { it.copy(isWaitingForOtherDevice = true, dialog = null) }
            }

            is DispatchOutcome.UpgradeRequired -> {
                if (codeSource is SyncCodeSource.Restored) {
                    fireAutoRestoreFailurePixels(outcome.codeMajor.toString(), SetupFailureReason.NEEDS_UPGRADE.value)
                }
                _viewState.update { it.copy(dialog = null) }
                _commands.send(Command.ShowV2Error(exchangeV2UpgradeRequiredError))
            }

            is DispatchOutcome.Failed -> {
                if (codeSource is SyncCodeSource.Restored) {
                    fireAutoRestoreFailurePixels(outcome.code.toString(), outcome.reason)
                }
                _viewState.update { it.copy(dialog = null) }
                _commands.send(Command.ShowV2Error(outcome.code.toExchangeV2PairingError()))
            }
        }
    }

    private suspend fun pairingResult(): SyncPairingResult = withContext(dispatchers.io()) {
        accountRepository
            .getThisConnectedDevice()
            ?.let(ParcelableDevice::fromConnectedDevice)
            ?.let { device -> SyncPairingResult.Success(device, codeSource.entryPoint) }
            ?: SyncPairingResult.Failure
    }

    private suspend fun sendSuccess(
        path: SetupPath? = null,
        myRole: SetupRole? = null,
        peerKind: PeerKind? = null,
    ) {
        if (codeSource.entryPoint == SyncEntryPoint.ADD_DEVICE) setupEvent.onSucceeded()
        animationCompletionSignal.await()
        fireLoginSuccessPixels(path, myRole, peerKind)
        val result = pairingResult()
        // Pairing succeeded despite missing device details; finish before the caller can report cancellation.
        if (result == SyncPairingResult.Failure && codeSource.entryPoint != SyncEntryPoint.ADD_DEVICE) setupEvent.onSucceeded()
        _commands.send(Command.SetPairingResult(result))
        _commands.send(Command.Close)
    }

    private fun handleRoleConfirmation() {
        val protocol = _viewState.value.protocolVersion
        if (protocol == null || protocol < ExchangeProtocolVersion.V2_1) {
            _viewState.update { it.copy(dialog = DialogType.PairingAcknowledgment) }
        } else {
            dismissDialogAndRunAnimation()
        }
    }

    private fun dismissDialogAndRunAnimation() {
        _viewState.update { it.copy(dialog = null) }
        if (viewState.value.isWaitingForOtherDevice) return
        viewModelScope.launch {
            _commands.send(Command.RunAcknowledgmentAnimation)
        }
    }

    private fun fireCodeParsedPixel(decision: RouteDecision) {
        when (codeSource) {
            is SyncCodeSource.Scanned -> when (decision) {
                is RouteDecision.V2InProgress -> {
                    syncPixels.fireBarcodeScannerParseSuccess(screenType, CodeVersion.V2, decision.codeType)
                }

                is RouteDecision.Legacy -> {
                    if (decision.authCode !is Unknown) {
                        syncPixels.fireBarcodeScannerParseSuccess(screenType, CodeVersion.V1)
                    } else {
                        syncPixels.fireBarcodeScannerParseError(screenType, SetupFailureReason.UNRECOGNIZED_CODE)
                    }
                }
            }

            is SyncCodeSource.Pasted -> when (decision) {
                is RouteDecision.V2InProgress -> {
                    syncPixels.fireSyncSetupCodePastedParseSuccess(screenType, CodeVersion.V2, decision.codeType)
                }

                is RouteDecision.Legacy -> {
                    if (decision.authCode !is Unknown) {
                        syncPixels.fireSyncSetupCodePastedParseSuccess(screenType, CodeVersion.V1)
                    } else {
                        syncPixels.fireSyncSetupCodePastedParseFailure(screenType, SetupFailureReason.UNRECOGNIZED_CODE)
                    }
                }
            }

            else -> Unit
        }
    }

    private fun fireLoginSuccessPixels(
        path: SetupPath?,
        myRole: SetupRole?,
        peerKind: PeerKind?,
    ) {
        when (codeSource) {
            is SyncCodeSource.DeepLink -> {
                syncPixels.fireSetupDeepLinkFlowSuccess()
            }

            is SyncCodeSource.Restored -> {
                syncPixels.fireAutoRestoreSuccess(SyncPixelParameters.AUTO_RESTORE_SOURCE_SETTINGS)
            }

            else -> {
                syncPixels.fireSyncSetupFinishedSuccessfully(screenType, launchSource, path, myRole, peerKind)
            }
        }
        syncPixels.fireLoginPixel()
    }

    private fun fireAutoRestoreFailurePixels(
        errorCode: String,
        errorMessage: String,
    ) {
        syncPixels.fireAutoRestoreFailure(
            source = SyncPixelParameters.AUTO_RESTORE_SOURCE_SETTINGS,
            errorCode = errorCode,
            errorMessage = errorMessage,
        )
    }

    internal data class ViewState(
        val isLoggedIn: Boolean = false,
        val isWaitingForOtherDevice: Boolean = false,
        val protocolVersion: ExchangeProtocolVersion.V2? = null,
        val dialog: DialogType? = null,
    )

    internal sealed interface DialogType {
        data class HostConfirmation(
            val peerName: String?,
            val peerKind: PeerKind? = null,
        ) : DialogType

        data class JoinerConfirmation(
            val peerName: String?,
            val peerKind: PeerKind? = null,
        ) : DialogType

        data class SwitchAccount(
            val encodedStringCode: String,
        ) : DialogType

        data object PairingAcknowledgment : DialogType
    }

    internal sealed interface Command {
        data object RunAcknowledgmentAnimation : Command

        data class ShowV1Error(
            val content: ExchangeV1PairingErrorContent,
        ) : Command

        data class ShowV2Error(
            val content: ExchangeV2PairingErrorContent,
        ) : Command

        data class SetPairingResult(
            val result: SyncPairingResult,
        ) : Command

        data object Close : Command
    }

    @AssistedFactory
    interface Factory {
        fun create(
            codeSource: SyncCodeSource,
            launchSource: String,
        ): ProcessSyncCodeViewModel

        class Provider(
            private val assistedFactory: Factory,
            private val codeSource: SyncCodeSource,
            private val launchSource: String,
        ) : ViewModelProvider.Factory {

            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return assistedFactory.create(codeSource, launchSource) as T
            }
        }
    }

    companion object {
        private val POLLING_INTERVAL_EXCHANGE_FLOW = 2.seconds
    }
}
