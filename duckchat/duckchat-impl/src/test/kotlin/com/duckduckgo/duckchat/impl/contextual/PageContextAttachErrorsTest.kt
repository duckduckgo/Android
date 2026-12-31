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
    private val duckChatFeature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java).apply {
        nativeInputErrorFooter().setRawStoredState(Toggle.State(enable = true))
    }
    private val attachErrors = PageContextAttachErrors(
        RuntimeEnvironment.getApplication(),
        FakeNativeInputErrorStore(),
        duckChatPixels,
        duckChatFeature,
    )

    @Test
    fun whenTimedOutThenCantReadPageTimeoutPixelFiresOnce() {
        attachErrors.showTimedOut("tab-1")

        verify(duckChatPixels, times(1)).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
    }

    @Test
    fun whenTimedOutAfterAPageWithNoContentThenEmptyContentPixelFires() {
        attachErrors.showTimedOut("tab-1", unreadablePage = """{"title":"Example","content":""}""")

        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_EMPTY_CONTENT)
    }

    @Test
    fun whenTimedOutAfterAPageThatIsNotJsonThenDeserializeFailedPixelFires() {
        attachErrors.showTimedOut("tab-1", unreadablePage = "not json")

        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_DESERIALIZE_FAILED)
    }

    @Test
    fun whenTimedOutAfterAPageWithContentButNoTitleThenTimeoutPixelFires() {
        attachErrors.showTimedOut("tab-1", unreadablePage = """{"content":"some page content"}""")

        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
    }

    @Test
    fun whenPdfHasNoDocumentThenDocumentUnavailablePixelFires() {
        attachErrors.showFor("tab-1", availability = null)

        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_DOCUMENT_UNAVAILABLE)
    }

    @Test
    fun whenPdfUnreadableThenDocumentUnavailablePixelFires() {
        attachErrors.showFor("tab-1", DuckAiPdfMetadata.Availability.UNAVAILABLE)

        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_DOCUMENT_UNAVAILABLE)
    }

    @Test
    fun whenPdfStaleThenDocumentUnavailablePixelFires() {
        attachErrors.showFor("tab-1", DuckAiPdfMetadata.Availability.STALE)

        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_DOCUMENT_UNAVAILABLE)
    }

    @Test
    fun whenPdfTooLargeThenFileTooLargePixelFires() {
        attachErrors.showFor("tab-1", DuckAiPdfMetadata.Availability.TOO_LARGE)

        verify(duckChatPixels).reportContextualPageContextErrorShown(PageContextErrorShown.FILE_TOO_LARGE)
    }

    @Test
    fun whenErrorShownTwiceThenPixelFiresTwice() {
        attachErrors.showTimedOut("tab-1")
        attachErrors.showTimedOut("tab-1")

        verify(duckChatPixels, times(2)).reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
    }

    @Test
    fun whenErrorClearedThenNoPixel() {
        attachErrors.clear("tab-1")

        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
    }

    @Test
    fun whenNoTabThenNoPixel() {
        attachErrors.showTimedOut("")

        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
    }

    @Test
    fun whenErrorFooterDisabledThenNoPixel() {
        duckChatFeature.nativeInputErrorFooter().setRawStoredState(Toggle.State(enable = false))

        attachErrors.showTimedOut("tab-1")

        verify(duckChatPixels, never()).reportContextualPageContextErrorShown(any())
    }
}
