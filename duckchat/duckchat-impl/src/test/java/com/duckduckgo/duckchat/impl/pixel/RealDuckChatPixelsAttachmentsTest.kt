/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.duckchat.impl.pixel

import com.duckduckgo.app.statistics.api.StatisticsUpdater
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.helper.DuckChatTermsOfServiceHandler
import com.duckduckgo.duckchat.impl.metric.DuckAiMetricCollector
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class RealDuckChatPixelsAttachmentsTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val pixel: Pixel = mock()
    private val duckChatFeatureRepository: DuckChatFeatureRepository = mock()
    private val statisticsUpdater: StatisticsUpdater = mock()
    private val duckAiMetricCollector: DuckAiMetricCollector = mock()
    private val termsOfServiceHandler: DuckChatTermsOfServiceHandler = mock()

    private val testee = RealDuckChatPixels(
        pixel = pixel,
        duckChatFeatureRepository = duckChatFeatureRepository,
        appCoroutineScope = coroutineTestRule.testScope,
        dispatcherProvider = coroutineTestRule.testDispatcherProvider,
        statisticsUpdater = statisticsUpdater,
        duckAiMetricCollector = duckAiMetricCollector,
        termsOfServiceHandler = termsOfServiceHandler,
        duckAiTabSessionRepository = mock(),
        appBuildConfig = mock(),
        browserInteractionsPlugins = mock(),
        duckAiNewChatMetricPixelsPlugin = mock(),
        duckAiSessionCallback = mock(),
        swipeUpNewChatUsage = mock(),
    )

    @Test
    fun whenAttachMenuShownThenCountAndDailyWithSurface() = runTest {
        testee.fireAttachMenuShown(DuckChatPixelSurface.CONTEXTUAL_CHAT)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "contextual_chat")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_ATTACH_MENU_SHOWN_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_ATTACH_MENU_SHOWN_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenAttachMenuItemSelectedThenItemParamUsesPixelValue() = runTest {
        val expected = mapOf(
            AttachMenuItem.CAMERA to "camera",
            AttachMenuItem.PHOTO_LIBRARY to "photo_library",
            AttachMenuItem.FILE_PICKER to "file_picker",
            AttachMenuItem.PAGE to "page",
            AttachMenuItem.TAB_PICKER to "tab_picker",
        )
        assertEquals(AttachMenuItem.entries.toSet(), expected.keys)

        expected.forEach { (item, value) ->
            testee.fireAttachMenuItemSelected(item, DuckChatPixelSurface.ADDRESS_BAR)

            val params = mapOf(
                DuckChatPixelParameters.ATTACH_MENU_ITEM to value,
                DuckChatPixelParameters.SURFACE to "address_bar",
            )
            verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_ATTACH_MENU_ITEM_SELECTED_COUNT, parameters = params)
            verify(pixel).fire(
                DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_ATTACH_MENU_ITEM_SELECTED_DAILY,
                parameters = params,
                type = Pixel.PixelType.Daily(),
            )
        }
    }

    @Test
    fun whenImageAttachedFromCameraThenSourceParam() = runTest {
        testee.fireImageAttached(source = "camera", surface = DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(
            DuckChatPixelParameters.ATTACHMENT_SOURCE to "camera",
            DuckChatPixelParameters.SURFACE to "duck_ai",
        )
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_ATTACHED_COUNT,
            parameters = params,
        )
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_ATTACHED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenImageRemovedThenCountAndDaily() = runTest {
        testee.fireImageRemoved(DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_REMOVED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_REMOVED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenImageValidationFailedThenReasonParam() = runTest {
        testee.fireImageValidationFailed(reason = "count_exceeded", surface = DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(
            DuckChatPixelParameters.FILE_VALIDATION_REASON to "count_exceeded",
            DuckChatPixelParameters.SURFACE to "duck_ai",
        )
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_VALIDATION_FAILED_COUNT,
            parameters = params,
        )
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_VALIDATION_FAILED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenFileAttachedThenCountAndDaily() = runTest {
        testee.fireFileAttached(DuckChatPixelSurface.DUCK_AI, AttachmentEntryPoint.NEW_CHAT_HINT)

        val params = mapOf("surface" to "duck_ai", "entry_point" to "new_chat_hint")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_FILE_ATTACHED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_FILE_ATTACHED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPastedTextAttachedThenCountAndDaily() = runTest {
        testee.firePastedTextAttached(DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PASTED_TEXT_ATTACHED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PASTED_TEXT_ATTACHED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPastedTextRemovedThenCountAndDaily() = runTest {
        testee.firePastedTextRemoved(DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PASTED_TEXT_REMOVED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PASTED_TEXT_REMOVED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPastedTextEditedThenCountAndDaily() = runTest {
        testee.firePastedTextEdited(DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PASTED_TEXT_EDITED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PASTED_TEXT_EDITED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPastedTextSheetOpenedThenCountAndDaily() = runTest {
        testee.firePastedTextSheetOpened(DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PASTED_TEXT_SHEET_OPENED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PASTED_TEXT_SHEET_OPENED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenFileRemovedThenCountAndDaily() = runTest {
        testee.fireFileRemoved(DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_FILE_REMOVED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_FILE_REMOVED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenTabAttachedThenSourceParam() = runTest {
        testee.fireTabAttached(TabAttachmentSource.TAB_PICKER, DuckChatPixelSurface.ADDRESS_BAR)

        val params = mapOf("source" to "tab_picker", "surface" to "address_bar")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_ATTACHED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_ATTACHED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenTabPickerShownThenSourceParam() = runTest {
        testee.fireTabPickerShown(TabPickerSource.TAB_PICKER, DuckChatPixelSurface.ADDRESS_BAR)

        val params = mapOf("source" to "tab_picker", "surface" to "address_bar")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_PICKER_SHOWN_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_PICKER_SHOWN_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenTabPickerCanceledThenSourceParam() = runTest {
        testee.fireTabPickerCanceled(TabPickerSource.TAB_PICKER, DuckChatPixelSurface.DUCK_AI)

        val params = mapOf("source" to "tab_picker", "surface" to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_PICKER_CANCELED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_PICKER_CANCELED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenTabAttachedFromAMentionThenSourceParam() = runTest {
        testee.fireTabAttached(TabAttachmentSource.MENTION, DuckChatPixelSurface.DUCK_AI)

        val params = mapOf("source" to "mention", "surface" to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_ATTACHED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_ATTACHED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenTabRemovedThenCountAndDaily() = runTest {
        testee.fireTabRemoved(DuckChatPixelSurface.DUCK_AI)

        val params = mapOf("surface" to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_REMOVED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_REMOVED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenTabsSentThenCountIsBucketed() = runTest {
        mapOf(1 to "one", 2 to "some", 3 to "some", 4 to "many", 9 to "many").forEach { (count, bucket) ->
            clearInvocations(pixel)

            testee.fireTabsSent(count, DuckChatPixelSurface.DUCK_AI)

            val params = mapOf("payload_tab_count" to bucket, "surface" to "duck_ai")
            verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TABS_SENT_COUNT, parameters = params)
            verify(pixel).fire(
                DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TABS_SENT_DAILY,
                parameters = params,
                type = Pixel.PixelType.Daily(),
            )
        }
    }

    @Test
    fun whenNoTabWasSentThenNothingFires() = runTest {
        testee.fireTabsSent(0, DuckChatPixelSurface.DUCK_AI)

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenTabSubmissionIncompleteThenOutcomeParam() = runTest {
        mapOf(TabSubmissionOutcome.PARTIAL to "partial", TabSubmissionOutcome.ALL to "all").forEach { (outcome, value) ->
            testee.fireTabsSubmissionIncomplete(outcome, DuckChatPixelSurface.DUCK_AI)

            val params = mapOf("outcome" to value, "surface" to "duck_ai")
            verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TABS_SUBMISSION_INCOMPLETE_COUNT, parameters = params)
            verify(pixel).fire(
                DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TABS_SUBMISSION_INCOMPLETE_DAILY,
                parameters = params,
                type = Pixel.PixelType.Daily(),
            )
        }
    }

    @Test
    fun whenTabSuggestionsShownThenCountAndDaily() = runTest {
        testee.fireTabSuggestionsShown(DuckChatPixelSurface.ADDRESS_BAR)

        val params = mapOf("surface" to "address_bar")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_SUGGESTIONS_SHOWN_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_SUGGESTIONS_SHOWN_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenTabSuggestionsCancelledThenCountAndDaily() = runTest {
        testee.fireTabSuggestionsCancelled(DuckChatPixelSurface.DUCK_AI)

        val params = mapOf("surface" to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_SUGGESTIONS_CANCELLED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_TAB_SUGGESTIONS_CANCELLED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenFileValidationFailedThenReasonParam() = runTest {
        testee.fireFileValidationFailed(
            reason = "size_exceeded",
            surface = DuckChatPixelSurface.DUCK_AI,
            entryPoint = AttachmentEntryPoint.SHARE,
        )

        val params = mapOf(
            "reason" to "size_exceeded",
            "surface" to "duck_ai",
            "entry_point" to "share",
        )
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_FILE_VALIDATION_FAILED_COUNT,
            parameters = params,
        )
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_FILE_VALIDATION_FAILED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenVoiceTappedThenCountAndDaily() = runTest {
        testee.fireVoiceTapped(DuckChatPixelSurface.DUCK_AI)

        val surfaceParams = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_VOICE_TAPPED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_VOICE_TAPPED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenVoiceSearchTappedThenCountAndDaily() = runTest {
        testee.fireVoiceSearchTapped(DuckChatPixelSurface.DUCK_AI)

        val surfaceParams = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_VOICE_SEARCH_TAPPED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_VOICE_SEARCH_TAPPED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenStopTappedThenSingleCount() = runTest {
        testee.fireStopGenerationTapped(DuckChatPixelSurface.DUCK_AI)

        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_STOP_GENERATION_TAPPED,
            parameters = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai"),
        )
    }

    @Test
    fun whenAttachmentPrivacyShownWithImagesThenImagePixelsSent() = runTest {
        testee.fireAttachmentPrivacyShown(hasImages = true, surface = DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_ATTACHMENT_PRIVACY_IMAGE_SHOWN_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_ATTACHMENT_PRIVACY_IMAGE_SHOWN_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenAttachmentPrivacyShownWithoutImagesThenFilePixelsSent() = runTest {
        testee.fireAttachmentPrivacyShown(hasImages = false, surface = DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_ATTACHMENT_PRIVACY_FILE_SHOWN_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_ATTACHMENT_PRIVACY_FILE_SHOWN_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenAttachmentPrivacyLearnMoreTappedWithImagesThenImagePixelsSent() = runTest {
        testee.fireAttachmentPrivacyLearnMoreTapped(hasImages = true, surface = DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_ATTACHMENT_PRIVACY_IMAGE_LEARN_MORE_TAPPED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_ATTACHMENT_PRIVACY_IMAGE_LEARN_MORE_TAPPED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenAttachmentPrivacyLearnMoreTappedWithoutImagesThenFilePixelsSent() = runTest {
        testee.fireAttachmentPrivacyLearnMoreTapped(hasImages = false, surface = DuckChatPixelSurface.DUCK_AI)

        val params = mapOf(DuckChatPixelParameters.SURFACE to "duck_ai")
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_ATTACHMENT_PRIVACY_FILE_LEARN_MORE_TAPPED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_ATTACHMENT_PRIVACY_FILE_LEARN_MORE_TAPPED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }
}
