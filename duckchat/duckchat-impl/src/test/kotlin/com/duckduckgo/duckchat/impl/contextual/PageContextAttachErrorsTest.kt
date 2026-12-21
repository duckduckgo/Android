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

package com.duckduckgo.duckchat.impl.contextual

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.duckchat.api.DuckAiPdfMetadata
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.pixel.PageContextErrorShown
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.robolectric.RuntimeEnvironment

@RunWith(AndroidJUnit4::class)
class PageContextAttachErrorsTest {

    private val duckChatPixels: DuckChatPixels = mock()
    private val errorStore = FakeNativeInputErrorStore()
    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java).apply {
        nativeInputErrorFooter().setRawStoredState(Toggle.State(enable = true))
    }
    private val attachErrors = PageContextAttachErrors(
        RuntimeEnvironment.getApplication(),
        errorStore,
        duckChatPixels,
        duckChatFeature,
    )
    private val unreadable = "This page can't be read. Try adding it again."

    @Test
    fun whenLoadedPageNeverArrivesThenErrorAndPixelAfterTimeout() = runTest {
        launch { attachErrors.awaitRequestedPage("tab-1", flowOf(false)) }

        advanceTimeBy(4_999)
        assertNull(errorStore.shownMessage("tab-1"))
        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
        advanceTimeBy(2)

        assertEquals(unreadable, errorStore.shownMessage("tab-1"))
        verify(duckChatPixels, times(1)).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
    }

    @Test
    fun whenPageStillLoadingThenPixelAtTimeoutButErrorOnlyAfterPageStaysLoaded() = runTest {
        val loading = MutableStateFlow(true)
        launch { attachErrors.awaitRequestedPage("tab-1", loading) }

        advanceTimeBy(8_000)
        verify(duckChatPixels, times(1)).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
        assertNull(errorStore.shownMessage("tab-1"))

        loading.value = false
        advanceTimeBy(4_999)
        assertNull(errorStore.shownMessage("tab-1"))
        advanceTimeBy(2)

        assertEquals(unreadable, errorStore.shownMessage("tab-1"))
        verify(duckChatPixels, times(1)).reportContextualPageContextErrorShown(any())
    }

    @Test
    fun whenPageStartsLoadingAgainThenErrorWaitRestarts() = runTest {
        val loading = MutableStateFlow(false)
        launch { attachErrors.awaitRequestedPage("tab-1", loading) }

        advanceTimeBy(3_000)
        loading.value = true
        runCurrent()
        loading.value = false
        advanceTimeBy(4_000)
        assertNull(errorStore.shownMessage("tab-1"))
        advanceTimeBy(1_001)

        assertEquals(unreadable, errorStore.shownMessage("tab-1"))
    }

    @Test
    fun whenPageAttachedAfterTimeoutThenLateAttachedPixelFiresOnce() = runTest {
        val wait = launch { attachErrors.awaitRequestedPage("tab-1", MutableStateFlow(true)) }
        advanceTimeBy(5_001)

        wait.cancel()
        attachErrors.onPageAttached("tab-1")
        attachErrors.onPageAttached("tab-1")

        verify(duckChatPixels, times(1)).reportContextualPageContextLateAttached()
        assertNull(errorStore.shownMessage("tab-1"))
    }

    @Test
    fun whenPageAttachedBeforeTimeoutThenNoLateAttachedPixel() = runTest {
        val wait = launch { attachErrors.awaitRequestedPage("tab-1", flowOf(false)) }
        advanceTimeBy(4_000)

        wait.cancel()
        attachErrors.onPageAttached("tab-1")
        advanceTimeBy(10_000)

        verify(duckChatPixels, never()).reportContextualPageContextLateAttached()
        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
    }

    @Test
    fun whenRetryAfterTimeoutSucceedsWithinTimeoutThenNoLateAttachedPixel() = runTest {
        val first = launch { attachErrors.awaitRequestedPage("tab-1", flowOf(false)) }
        advanceTimeBy(5_001)
        first.cancel()

        val retry = launch { attachErrors.awaitRequestedPage("tab-1", flowOf(false)) }
        advanceTimeBy(1_000)
        retry.cancel()
        attachErrors.onPageAttached("tab-1")

        verify(duckChatPixels, never()).reportContextualPageContextLateAttached()
    }

    @Test
    fun whenRequestAbandonedAfterTimeoutThenLaterAttachIsNotLate() = runTest {
        val wait = launch { attachErrors.awaitRequestedPage("tab-1", flowOf(false)) }
        advanceTimeBy(5_001)

        wait.cancel()
        attachErrors.onRequestAbandoned("tab-1")
        attachErrors.onPageAttached("tab-1")

        verify(duckChatPixels, never()).reportContextualPageContextLateAttached()
    }

    @Test
    fun whenErrorFooterDisabledThenNoPixels() = runTest {
        duckChatFeature.nativeInputErrorFooter().setRawStoredState(Toggle.State(enable = false))
        val wait = launch { attachErrors.awaitRequestedPage("tab-1", flowOf(false)) }
        advanceTimeBy(5_001)

        wait.cancel()
        attachErrors.onPageAttached("tab-1")

        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
        verify(duckChatPixels, never()).reportContextualPageContextLateAttached()
    }

    @Test
    fun whenNoTabThenNothingShown() = runTest {
        launch { attachErrors.awaitRequestedPage("", flowOf(false)) }
        advanceTimeBy(10_000)

        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
        assertNull(errorStore.shownMessage(""))
    }

    @Test
    fun whenPageCantBeAttachedThenCantReadPageErrorPixelFires() {
        attachErrors.showFor("tab-1", availability = null)

        assertEquals(unreadable, errorStore.shownMessage("tab-1"))
        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_ERROR)
    }

    @Test
    fun whenPdfTooLargeThenPdfTooLargePixelFires() {
        attachErrors.showFor("tab-1", DuckAiPdfMetadata.Availability.TOO_LARGE)

        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.PDF_TOO_LARGE)
    }

    @Test
    fun whenErrorShownTwiceThenPixelFiresTwice() {
        attachErrors.showFor("tab-1", availability = null)
        attachErrors.showFor("tab-1", availability = null)

        verify(duckChatPixels, times(2)).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_ERROR)
    }
}
