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
import app.cash.turbine.test
import com.duckduckgo.app.clipboard.ClipboardInteractor
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.sync.impl.AccountErrorCodes
import com.duckduckgo.sync.impl.AccountInfo
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.RecoveryCodePDF
import com.duckduckgo.sync.impl.Result
import com.duckduckgo.sync.impl.SyncAccountRepository
import com.duckduckgo.sync.impl.SyncAccountRepository.AuthCode
import com.duckduckgo.sync.impl.autorestore.SyncAutoRestoreManager
import com.duckduckgo.sync.impl.pixels.SyncAccountOperation
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupFailureReason
import com.duckduckgo.sync.impl.ui.recoverycode.RecoveryCodeViewModel.Command.CheckStoragePermission
import com.duckduckgo.sync.impl.ui.recoverycode.RecoveryCodeViewModel.Command.Close
import com.duckduckgo.sync.impl.ui.recoverycode.RecoveryCodeViewModel.Command.ShareRecoveryCodeFile
import com.duckduckgo.sync.impl.ui.recoverycode.RecoveryCodeViewModel.Command.ShowError
import com.duckduckgo.sync.impl.ui.recoverycode.RecoveryCodeViewModel.Command.ShowMessage
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.File
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

class RecoveryCodeViewModelTest {
    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val authCode = AuthCode(qrCode = "qr-code", rawCode = "raw-code")

    private val syncAccountRepository = mock<SyncAccountRepository>()

    private val syncAutoRestoreManager = mock<SyncAutoRestoreManager> {
        onBlocking { isAutoRestoreAvailable() } doReturn false
    }
    private val recoveryCodePDF = mock<RecoveryCodePDF>()
    private val clipboard = mock<ClipboardInteractor>()
    private val syncPixels = mock<SyncPixels>()
    private val syncSetupWideEvent = mock<SyncSetupWideEvent>()
    private val context = mock<Context>()

    // Lazy becasue it creates the account on init. CoroutineTestRule must replace the main dispatcher,
    // and mocks must be configured before creation.
    private val testee by lazy {
        RecoveryCodeViewModel(
            syncAccountRepository = syncAccountRepository,
            syncAutoRestoreManager = syncAutoRestoreManager,
            recoveryCodePDF = recoveryCodePDF,
            clipboard = clipboard,
            syncPixels = syncPixels,
            syncSetupWideEvent = syncSetupWideEvent,
            appCoroutineScope = coroutineTestRule.testScope,
            dispatchers = coroutineTestRule.testDispatcherProvider,
        )
    }

    @Test
    fun `when signed in then the recovery code is shown in the view state`() = runTest {
        givenRecoveryCodeAvailable()

        testee.viewState.test {
            assertEquals("raw-code", awaitItem().recoveryCode)

            cancel()
        }
    }

    @Test
    fun `when the recovery code is shown then the wide event records it`() = runTest {
        givenRecoveryCodeAvailable()

        testee.viewState.test {
            verify(syncSetupWideEvent).onRecoveryCodeShown()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when the recovery code is shown then the unified event succeeds on the recovery code step`() = runTest {
        givenRecoveryCodeAvailable()

        testee.viewState.test {
            verify(syncSetupWideEvent).onUnifiedRecoveryCodeShown()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when fetching the recovery code fails then an error is shown`() = runTest {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(true)
        whenever(syncAccountRepository.getRecoveryCode()).thenReturn(Result.Error(reason = "boom"))

        testee.commands.test {
            val command = awaitItem()
            assertIs<ShowError>(command)
            assertEquals(R.string.sync_simplified_error_dialog_recovery_code_body, command.message)
            assertEquals("boom", command.reason)

            cancel()
        }
    }

    @Test
    fun `when fetching the recovery code fails then the wide event records the failure`() = runTest {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(true)
        whenever(syncAccountRepository.getRecoveryCode()).thenReturn(Result.Error(reason = "boom"))

        testee.viewState.test {
            verify(syncSetupWideEvent).onRecoveryCodeGenerationFailed()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when fetching the recovery code fails then the unified event fails with recovery code generation failed`() = runTest {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(true)
        whenever(syncAccountRepository.getRecoveryCode()).thenReturn(Result.Error(reason = "boom"))

        testee.viewState.test {
            verify(syncSetupWideEvent).onUnifiedRecoveryCodeFailed(SetupFailureReason.RECOVERY_CODE_GENERATION_FAILED)
            verify(syncSetupWideEvent, never()).onUnifiedRecoveryCodeShown()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when the device is already signed in then the unified event fails with already signed in`() = runTest {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(false)
        whenever(syncAccountRepository.createAccount()).thenReturn(Result.Error(code = AccountErrorCodes.ALREADY_SIGNED_IN.code))

        testee.viewState.test {
            verify(syncSetupWideEvent).onUnifiedAlreadySignedIn()
            verify(syncSetupWideEvent, never()).onUnifiedAccountCreationFailed()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when creating the account fails then the unified event fails with account creation failed`() = runTest {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(false)
        whenever(syncAccountRepository.createAccount()).thenReturn(Result.Error(reason = "boom"))

        testee.viewState.test {
            verify(syncSetupWideEvent).onUnifiedAccountCreationFailed()

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when not signed in then an account is created and the recovery code is shown`() = runTest {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(false)
        whenever(syncAccountRepository.createAccount()).thenReturn(Result.Success(true))
        whenever(syncAccountRepository.getRecoveryCode()).thenReturn(Result.Success(authCode))

        testee.viewState.test {
            assertEquals("raw-code", awaitItem().recoveryCode)

            cancel()
        }

        verify(syncAccountRepository).createAccount()
    }

    @Test
    fun `when creating the account fails then an error is shown`() = runTest {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(false)
        whenever(syncAccountRepository.createAccount()).thenReturn(Result.Error(reason = "boom"))

        testee.commands.test {
            val command = awaitItem()
            assertIs<ShowError>(command)
            assertEquals(R.string.sync_simplified_error_dialog_create_account_body, command.message)

            cancel()
        }
    }

    @Test
    fun `when auto restore is available then the view state reflects it`() = runTest {
        givenRecoveryCodeAvailable()
        whenever(syncAutoRestoreManager.isAutoRestoreAvailable()).thenReturn(true)

        testee.viewState.test {
            assertTrue(awaitItem().isAutoRestoreAvailable)

            cancel()
        }
    }

    @Test
    fun `when auto restore is not available then the view state reflects it`() = runTest {
        givenRecoveryCodeAvailable()
        whenever(syncAutoRestoreManager.isAutoRestoreAvailable()).thenReturn(false)

        testee.viewState.test {
            assertFalse(awaitItem().isAutoRestoreAvailable)

            cancel()
        }
    }

    @Test
    fun `when the recovery code sheet is generated then the pdf is created from the recovery code`() = runTest {
        givenRecoveryCodeAvailable()
        whenever(recoveryCodePDF.generateAndStoreRecoveryCodePDF(any(), any())).thenReturn(File("recovery-code.pdf"))

        testee.generateRecoveryCodeSheet(context)

        verify(recoveryCodePDF).generateAndStoreRecoveryCodePDF(context, "raw-code")
    }

    @Test
    fun `when the recovery code sheet is generated then the pdf file is shared`() = runTest {
        givenRecoveryCodeAvailable()
        val pdfFile = File("recovery-code.pdf")
        whenever(recoveryCodePDF.generateAndStoreRecoveryCodePDF(any(), any())).thenReturn(pdfFile)

        testee.commands.test {
            testee.generateRecoveryCodeSheet(context)

            val command = awaitItem()
            assertIs<ShareRecoveryCodeFile>(command)
            assertEquals(pdfFile, command.pdfFile)

            cancel()
        }
    }

    @Test
    fun `when generating the recovery code pdf fails then an error is shown`() = runTest {
        givenRecoveryCodeAvailable()
        whenever(recoveryCodePDF.generateAndStoreRecoveryCodePDF(any(), any())).thenThrow(RuntimeException("boom"))

        testee.commands.test {
            testee.generateRecoveryCodeSheet(context)

            val command = awaitItem()
            assertIs<ShowError>(command)
            assertEquals(R.string.sync_simplified_error_dialog_recovery_pdf_body, command.message)

            cancel()
        }
    }

    @Test
    fun `when generating the recovery code pdf fails then an error pixel is fired`() = runTest {
        givenRecoveryCodeAvailable()
        whenever(recoveryCodePDF.generateAndStoreRecoveryCodePDF(any(), any())).thenThrow(RuntimeException("boom"))

        testee.generateRecoveryCodeSheet(context)

        verify(syncPixels).fireSyncAccountErrorPixel(any(), eq(SyncAccountOperation.CREATE_PDF))
    }

    @Test
    fun `when restore on reinstall is changed then the view state reflects it`() = runTest {
        givenRecoveryCodeAvailable()

        testee.changeRestoreOnReinstall(false)
        assertFalse(testee.viewState.value.isAutoRestoreEnabled)

        testee.changeRestoreOnReinstall(true)
        assertTrue(testee.viewState.value.isAutoRestoreEnabled)
    }

    @Test
    fun `when a message is requested then the show message command is sent`() = runTest {
        givenRecoveryCodeAvailable()

        testee.commands.test {
            testee.showMessage(R.string.sync_simplified_recovery_code_copied_message)

            val command = awaitItem()
            assertIs<ShowMessage>(command)
            assertEquals(R.string.sync_simplified_recovery_code_copied_message, command.message)

            cancel()
        }
    }

    @Test
    fun `when the user copies the code then it is copied to the clipboard`() = runTest {
        givenRecoveryCodeAvailable()

        testee.onCopyCodeClicked()

        verify(clipboard).copyToClipboard("raw-code", isSensitive = true)
    }

    @Test
    fun `when the user copies the code and the system shows no notification then a confirmation message is shown`() = runTest {
        givenRecoveryCodeAvailable()
        whenever(clipboard.copyToClipboard(any(), any())).thenReturn(false)

        testee.commands.test {
            testee.onCopyCodeClicked()

            val command = awaitItem()
            assertIs<ShowMessage>(command)
            assertEquals(R.string.sync_simplified_recovery_code_copied_message, command.message)

            cancel()
        }
    }

    @Test
    fun `when the user copies the code and the system shows a notification then no confirmation message is shown`() = runTest {
        givenRecoveryCodeAvailable()
        whenever(clipboard.copyToClipboard(any(), any())).thenReturn(true)

        testee.commands.test {
            testee.onCopyCodeClicked()

            expectNoEvents()

            cancel()
        }
    }

    @Test
    fun `when the user downloads the code then the storage permission check is requested`() = runTest {
        givenRecoveryCodeAvailable()

        testee.commands.test {
            testee.onDownloadCodeClicked()
            assertIs<CheckStoragePermission>(awaitItem())

            cancel()
        }
    }

    @Test
    fun `when the user clicks done then the screen closes`() = runTest {
        givenRecoveryCodeAvailable()

        testee.commands.test {
            testee.onDoneClicked()
            assertIs<Close>(awaitItem())

            cancel()
        }
    }

    @Test
    fun `when the error dialog is dismissed then the screen closes`() = runTest {
        givenRecoveryCodeAvailable()

        testee.commands.test {
            testee.onErrorDialogDismissed()
            assertIs<Close>(awaitItem())

            cancel()
        }
    }

    @Test
    fun `when the payload is persisted with auto restore disabled then the opted out pixel is fired`() = runTest {
        givenRecoveryCodeAvailable()
        givenAutoRestoreAvailable()

        testee.changeRestoreOnReinstall(false)
        testee.persistRecoveryPayload()

        verify(syncPixels).fireAutoRestoreSetupToggleOptedOut()
    }

    @Test
    fun `when the payload is persisted with auto restore enabled then the opted out pixel is not fired`() = runTest {
        givenRecoveryCodeAvailable()
        givenAutoRestoreAvailable()

        testee.persistRecoveryPayload()

        verify(syncPixels, never()).fireAutoRestoreSetupToggleOptedOut()
    }

    @Test
    fun `when the payload is persisted but auto restore is not available then the opted out pixel is not fired`() = runTest {
        givenRecoveryCodeAvailable()

        testee.changeRestoreOnReinstall(false)
        testee.persistRecoveryPayload()

        verify(syncPixels, never()).fireAutoRestoreSetupToggleOptedOut()
    }

    @Test
    fun `when the payload is persisted with auto restore enabled then the recovery data is saved`() = runTest {
        givenRecoveryCodeAvailable()
        givenAutoRestoreAvailable()

        testee.persistRecoveryPayload()

        verify(syncAutoRestoreManager).saveAutoRestoreData("raw-code", "device-id")
    }

    @Test
    fun `when the payload is persisted with auto restore disabled then the recovery data is cleared`() = runTest {
        givenRecoveryCodeAvailable()
        givenAutoRestoreAvailable()

        testee.changeRestoreOnReinstall(false)
        testee.persistRecoveryPayload()

        verify(syncAutoRestoreManager).clearAutoRestoreData()
        verify(syncAutoRestoreManager, never()).saveAutoRestoreData(any(), any())
    }

    @Test
    fun `when the payload is persisted but auto restore is not available then nothing is written`() = runTest {
        givenRecoveryCodeAvailable()

        testee.persistRecoveryPayload()

        verify(syncAutoRestoreManager, never()).saveAutoRestoreData(any(), any())
        verify(syncAutoRestoreManager, never()).clearAutoRestoreData()
    }

    @Test
    fun `when the payload is persisted without a recovery code then nothing is saved`() = runTest {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(true)
        whenever(syncAccountRepository.getRecoveryCode()).thenReturn(Result.Error(reason = "boom"))
        givenAutoRestoreAvailable()

        testee.persistRecoveryPayload()

        verify(syncAutoRestoreManager, never()).saveAutoRestoreData(any(), any())
    }

    private fun givenRecoveryCodeAvailable() {
        whenever(syncAccountRepository.isSignedIn()).thenReturn(true)
        whenever(syncAccountRepository.getRecoveryCode()).thenReturn(Result.Success(authCode))
    }

    private suspend fun givenAutoRestoreAvailable() {
        whenever(syncAutoRestoreManager.isAutoRestoreAvailable()).thenReturn(true)
        whenever(syncAccountRepository.getAccountInfo()).thenReturn(AccountInfo(deviceId = "device-id"))
    }
}

@OptIn(ExperimentalContracts::class)
private inline fun <reified T> assertIs(value: Any?) {
    contract {
        returns() implies (value is T)
    }
    assertTrue("Expected ${T::class.simpleName} but was ${value?.let { it::class.simpleName }}", value is T)
}
