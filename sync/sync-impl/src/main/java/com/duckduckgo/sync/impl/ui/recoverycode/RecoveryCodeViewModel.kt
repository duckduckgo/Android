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

package com.duckduckgo.sync.impl.ui.recoverycode

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.clipboard.ClipboardInteractor
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.sync.impl.AccountErrorCodes.ALREADY_SIGNED_IN
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.RecoveryCodePDF
import com.duckduckgo.sync.impl.Result.Error
import com.duckduckgo.sync.impl.Result.Success
import com.duckduckgo.sync.impl.SyncAccountRepository
import com.duckduckgo.sync.impl.SyncAccountRepository.AuthCode
import com.duckduckgo.sync.impl.autorestore.SyncAutoRestoreManager
import com.duckduckgo.sync.impl.pixels.SyncAccountOperation
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupFailureReason
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class RecoveryCodeViewModel @Inject constructor(
    private val syncAccountRepository: SyncAccountRepository,
    private val syncAutoRestoreManager: SyncAutoRestoreManager,
    private val recoveryCodePDF: RecoveryCodePDF,
    private val clipboard: ClipboardInteractor,
    private val syncPixels: SyncPixels,
    private val syncSetupWideEvent: SyncSetupWideEvent,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _viewState = MutableStateFlow(ViewState())
    val viewState = _viewState.asStateFlow()

    private val _commands = Channel<Command>(Channel.BUFFERED)
    val commands = _commands.receiveAsFlow()

    init {
        initializeRecoveryCode()
        initializeAutoRestoreAvailability()
    }

    // Deliberately a suspend function instead of launching in the ViewModel scope and holding onto a Context.
    // A ViewModel outlives the Activity across configuration changes, so retaining an Activity Context would
    // leak the destroyed Activity. Suspending lets the caller run this from a lifecycle-scoped coroutine that
    // is canceled on Activity destruction, and passing the Context in at call time ensures it is never held
    // beyond the call.
    suspend fun generateRecoveryCodeSheet(context: Context) {
        val code = viewState.first { it.recoveryCode != null }.recoveryCode ?: return
        try {
            val file = withContext(dispatchers.io()) { recoveryCodePDF.generateAndStoreRecoveryCodePDF(context, code) }
            _commands.send(Command.ShareRecoveryCodeFile(file))
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            syncPixels.fireSyncAccountErrorPixel(
                result = Error(reason = e.message.orEmpty()),
                type = SyncAccountOperation.CREATE_PDF,
            )
            _commands.send(Command.ShowError(R.string.sync_simplified_error_dialog_recovery_pdf_body))
        }
    }

    fun persistRecoveryPayload() {
        appCoroutineScope.launch(dispatchers.io()) {
            val state = viewState.value
            val recoveryCode = state.recoveryCode ?: return@launch
            if (!state.isAutoRestoreAvailable) return@launch
            if (state.isAutoRestoreEnabled) {
                val deviceId = syncAccountRepository.getAccountInfo().deviceId
                syncAutoRestoreManager.saveAutoRestoreData(recoveryCode, deviceId)
            } else {
                syncPixels.fireAutoRestoreSetupToggleOptedOut()
                syncAutoRestoreManager.clearAutoRestoreData()
            }
        }
    }

    fun changeRestoreOnReinstall(enabled: Boolean) {
        _viewState.update { it.copy(isAutoRestoreEnabled = enabled) }
    }

    fun showMessage(@StringRes message: Int) {
        viewModelScope.launch {
            _commands.send(Command.ShowMessage(message))
        }
    }

    fun onCopyCodeClicked() {
        viewModelScope.launch {
            val code = viewState.first { it.recoveryCode != null }.recoveryCode ?: return@launch
            val isNotificationShown = clipboard.copyToClipboard(code, isSensitive = true)
            if (!isNotificationShown) {
                showMessage(R.string.sync_simplified_recovery_code_copied_message)
            }
        }
    }

    fun onDownloadCodeClicked() {
        viewModelScope.launch {
            _commands.send(Command.CheckStoragePermission)
        }
    }

    fun onDoneClicked() {
        viewModelScope.launch {
            _commands.send(Command.Close)
        }
    }

    fun onErrorDialogDismissed() {
        viewModelScope.launch {
            _commands.send(Command.Close)
        }
    }

    private fun initializeRecoveryCode() {
        suspend fun getAndShowRecoveryCode() {
            when (val result = syncAccountRepository.getRecoveryCode()) {
                is Success<AuthCode> -> {
                    syncSetupWideEvent.onRecoveryCodeShown()
                    syncSetupWideEvent.onUnifiedRecoveryCodeShown()
                    _viewState.update { it.copy(recoveryCode = result.data.rawCode) }
                }

                is Error -> {
                    syncSetupWideEvent.onRecoveryCodeGenerationFailed()
                    syncSetupWideEvent.onUnifiedRecoveryCodeFailed(SetupFailureReason.RECOVERY_CODE_GENERATION_FAILED)
                    _commands.send(Command.ShowError(R.string.sync_simplified_error_dialog_recovery_code_body, result.reason))
                }
            }
        }

        viewModelScope.launch(dispatchers.io()) {
            if (syncAccountRepository.isSignedIn()) {
                getAndShowRecoveryCode()
            } else {
                when (val result = syncAccountRepository.createAccount()) {
                    is Success<*> -> {
                        getAndShowRecoveryCode()
                    }

                    is Error -> {
                        if (result.code == ALREADY_SIGNED_IN.code) {
                            syncSetupWideEvent.onUnifiedAlreadySignedIn()
                        } else {
                            syncSetupWideEvent.onUnifiedAccountCreationFailed()
                        }
                        _commands.send(Command.ShowError(R.string.sync_simplified_error_dialog_create_account_body))
                    }
                }
            }
        }
    }

    private fun initializeAutoRestoreAvailability() {
        viewModelScope.launch {
            val isAutoRestoreAvailable = syncAutoRestoreManager.isAutoRestoreAvailable()
            if (isAutoRestoreAvailable) {
                syncPixels.fireAutoRestoreSetupToggleShown()
            }
            _viewState.update { it.copy(isAutoRestoreAvailable = isAutoRestoreAvailable) }
        }
    }

    data class ViewState(
        val recoveryCode: String? = null,
        val isAutoRestoreEnabled: Boolean = true,
        val isAutoRestoreAvailable: Boolean = false,
    )

    sealed interface Command {
        data class ShareRecoveryCodeFile(
            val pdfFile: File,
        ) : Command

        data object CheckStoragePermission : Command

        data class ShowMessage(
            @StringRes val message: Int,
        ) : Command

        data class ShowError(
            @StringRes val message: Int,
            val reason: String? = "",
        ) : Command

        data object Close : Command
    }
}
