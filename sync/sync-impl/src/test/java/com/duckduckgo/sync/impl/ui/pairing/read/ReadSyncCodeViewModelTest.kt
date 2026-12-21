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

package com.duckduckgo.sync.impl.ui.pairing.read

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.sync.impl.Clipboard
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.SyncCodeDispatcher
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.CancellationReason
import com.duckduckgo.sync.impl.pixels.SyncPixels.ScreenType.SYNC_CONNECT
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupFailureReason
import com.duckduckgo.sync.impl.ui.SyncEntryPoint
import com.duckduckgo.sync.impl.ui.pairing.process.SyncCodeSource
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel.Command.ShowMessage
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel.Command.StartSyncProcess
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel.Page
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ReadSyncCodeViewModelTest {
    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val clipboard = mock<Clipboard>()
    private val syncPixels = mock<SyncPixels>()
    private val codeDispatcher = mock<SyncCodeDispatcher>()
    private val setupEvent = mock<SyncSetupWideEvent>()

    private val testee = createTestee()

    private fun createTestee(
        entryPoint: SyncEntryPoint = SyncEntryPoint.SYNC_NEW_ACCOUNT,
        isQrCodeTabEnabled: Boolean = false,
    ) = ReadSyncCodeViewModel(
        setupEvent = setupEvent,
        entryPoint = entryPoint,
        launchSource = "promotion_passwords",
        clipboard = clipboard,
        syncPixels = syncPixels,
        codeDispatcher = codeDispatcher,
        qrCodeTabFeature = object : QrCodeTabFeature {
            override val isEnabled = isQrCodeTabEnabled
        },
    )

    @Test
    fun `when a sync code is pasted then the sync process starts with the pasted url as a pasted source`() = runTest {
        whenever(clipboard.pasteFromClipboard()).thenReturn("sync-code")

        testee.commands.test {
            testee.pasteSyncCode()

            val command = awaitItem()
            assertIs<StartSyncProcess>(command)
            assertEquals("sync-code", command.codeSource.code)
            assertEquals(SyncCodeSource.Pasted("sync-code", SyncEntryPoint.SYNC_NEW_ACCOUNT), command.codeSource)

            cancel()
        }
    }

    @Test
    fun `when a sync code is scanned then the sync process starts with the scanned url as a scanned source`() = runTest {
        testee.commands.test {
            testee.processScannedCode("sync-code")

            val command = awaitItem()
            assertIs<StartSyncProcess>(command)
            assertEquals("sync-code", command.codeSource.code)
            assertEquals(SyncCodeSource.Scanned("sync-code", SyncEntryPoint.SYNC_NEW_ACCOUNT), command.codeSource)

            cancel()
        }
    }

    @Test
    fun `when a blank code is pasted then an invalid pasted code message is shown instead of starting the sync process`() = runTest {
        whenever(clipboard.pasteFromClipboard()).thenReturn("")

        testee.commands.test {
            testee.pasteSyncCode()

            val command = awaitItem()
            assertIs<ShowMessage>(command)
            assertEquals(R.string.sync_simplified_scanner_manual_entry_invalid_code_message, command.message)

            expectNoEvents()
            cancel()
        }
        verify(syncPixels).fireSyncSetupCodePastedParseFailure(SYNC_CONNECT, SetupFailureReason.UNRECOGNIZED_CODE)
    }

    @Test
    fun `when the scanner page is selected then the scan code screen shown pixel is fired`() = runTest {
        testee.onPageSelected(Page.SCANNER)

        verify(syncPixels).fireScanCodeScreenShown(SYNC_CONNECT)
    }

    @Test
    fun `when the manual entry page is selected then the manual code screen shown pixel is fired`() = runTest {
        testee.onPageSelected(Page.MANUAL_ENTRY)

        verify(syncPixels).fireSyncSetupManualCodeScreenShown(SYNC_CONNECT)
    }

    @Test
    fun `when the qr code tab is enabled then pairing shows scan, enter code and qr code pages without the corner button`() {
        val testee = createTestee(entryPoint = SyncEntryPoint.ADD_DEVICE, isQrCodeTabEnabled = true)

        assertEquals(listOf(Page.SCANNER, Page.MANUAL_ENTRY, Page.QR_CODE), testee.pages)
        assertFalse(testee.showsQrCodeButton)
    }

    @Test
    fun `when the qr code tab is enabled then recovery shows only scan and enter code pages without the corner button`() {
        val testee = createTestee(entryPoint = SyncEntryPoint.RECOVER_SYNCED_DATA, isQrCodeTabEnabled = true)

        assertEquals(listOf(Page.SCANNER, Page.MANUAL_ENTRY), testee.pages)
        assertFalse(testee.showsQrCodeButton)
    }

    @Test
    fun `when the qr code tab is disabled then pairing shows scan and enter code pages with the corner button`() {
        val testee = createTestee(entryPoint = SyncEntryPoint.SYNC_NEW_ACCOUNT, isQrCodeTabEnabled = false)

        assertEquals(listOf(Page.SCANNER, Page.MANUAL_ENTRY), testee.pages)
        assertTrue(testee.showsQrCodeButton)
    }

    @Test
    fun `when the qr code tab is disabled then recovery shows no corner button`() {
        val testee = createTestee(entryPoint = SyncEntryPoint.RECOVER_SYNCED_DATA, isQrCodeTabEnabled = false)

        assertEquals(listOf(Page.SCANNER, Page.MANUAL_ENTRY), testee.pages)
        assertFalse(testee.showsQrCodeButton)
    }

    @Test
    fun `the qr code page is active only while it is the selected page`() = runTest {
        val testee = createTestee(isQrCodeTabEnabled = true)

        testee.isQrCodePageActive.test {
            assertFalse(awaitItem())
            testee.onPageSelected(Page.SCANNER)
            expectNoEvents()
            testee.onPageSelected(Page.QR_CODE)
            assertTrue(awaitItem())
            testee.onPageSelected(Page.MANUAL_ENTRY)
            assertFalse(awaitItem())
            testee.onPageSelected(Page.QR_CODE)
            assertTrue(awaitItem())
            cancel()
        }
    }

    @Test
    fun `selecting scan or enter code records the code entry step and selecting qr code does not`() = runTest {
        val testee = createTestee(isQrCodeTabEnabled = true)

        testee.onPageSelected(Page.QR_CODE)
        verify(setupEvent, never()).onUnifiedCodeEntryShown()

        testee.onPageSelected(Page.SCANNER)
        verify(setupEvent, times(1)).onUnifiedCodeEntryShown()

        testee.onPageSelected(Page.QR_CODE)
        testee.onPageSelected(Page.MANUAL_ENTRY)
        verify(setupEvent, times(2)).onUnifiedCodeEntryShown()
    }

    @Test
    fun `resuming records the code entry step unless the qr code page is selected`() = runTest {
        val testee = createTestee(isQrCodeTabEnabled = true)

        testee.onResumed()
        verify(setupEvent, times(1)).onUnifiedCodeEntryShown()

        testee.onPageSelected(Page.QR_CODE)
        testee.onResumed()
        verify(setupEvent, times(1)).onUnifiedCodeEntryShown()
    }

    @Test
    fun `selecting the qr code page fires no scan or manual entry pixel`() = runTest {
        val testee = createTestee(isQrCodeTabEnabled = true)

        testee.onPageSelected(Page.QR_CODE)

        verifyNoInteractions(syncPixels)
    }

    @Test
    fun `pages cannot change while an exchange is underway and can again once it is not`() {
        whenever(codeDispatcher.isV2ExchangeUnderway()).thenReturn(true)
        assertFalse(testee.canChangePage())

        whenever(codeDispatcher.isV2ExchangeUnderway()).thenReturn(false)
        assertTrue(testee.canChangePage())
    }

    @Test
    fun `when the user leaves before scanning and no exchange is underway then a scanning cancelled pixel is fired`() = runTest {
        whenever(codeDispatcher.isV2ExchangeUnderway()).thenReturn(false)

        testee.onUserCanceled()

        verify(syncPixels).fireSyncSetupAbandoned(SYNC_CONNECT, "promotion_passwords", CancellationReason.SCANNING_CANCELLED)
    }

    @Test
    fun `when the user leaves while an exchange is underway then a cancelled before finished pixel is fired`() = runTest {
        whenever(codeDispatcher.isV2ExchangeUnderway()).thenReturn(true)

        testee.onUserCanceled()

        verify(syncPixels).fireSyncSetupAbandoned(SYNC_CONNECT, "promotion_passwords", CancellationReason.CANCELLED_BEFORE_FINISHED)
    }
}

@OptIn(ExperimentalContracts::class)
private inline fun <reified T> assertIs(value: Any?) {
    contract {
        returns() implies (value is T)
    }
    assertTrue("Expected ${T::class.simpleName} but was ${value?.let { it::class.simpleName }}", value is T)
}
