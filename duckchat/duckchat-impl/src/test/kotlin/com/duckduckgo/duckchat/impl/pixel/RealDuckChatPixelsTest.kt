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
import com.duckduckgo.app.tabs.model.DuckAiTabSessionRepository
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.api.wideevents.BrowserInteractionsPlugin
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatHistorySource
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.ToggleSelection
import com.duckduckgo.duckchat.impl.ReportMetric
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_ACCEPT_TERMS_AND_CONDITIONS
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_CREATE_NEW_CHAT
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_OPEN_HISTORY
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_SELECT_FIRST_HISTORY_ITEM
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_SUBMIT_FIRST_PROMPT
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_SUBMIT_PROMPT
import com.duckduckgo.duckchat.impl.ReportMetric.USER_DID_TAP_KEYBOARD_RETURN_KEY
import com.duckduckgo.duckchat.impl.helper.DuckChatTermsOfServiceHandler
import com.duckduckgo.duckchat.impl.helper.TermsAcceptanceResult
import com.duckduckgo.duckchat.impl.metric.DuckAiMetricCollector
import com.duckduckgo.duckchat.impl.models.ModelSource
import com.duckduckgo.duckchat.impl.nativeinput.NewChatHint
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_ALL_CHATS_SELECTED_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_ALL_CHATS_SELECTED_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_NEW_CHAT_SELECTED_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_NEW_CHAT_SELECTED_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_SHOWN_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_SHOWN_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_SKIPPED_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_SKIPPED_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_AUTO_ATTACHED_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_AUTO_ATTACHED_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_COLLECTION_EMPTY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_ERROR_SHOWN
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_MANUALLY_ATTACHED_FRONTEND_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_MANUALLY_ATTACHED_FRONTEND_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_MANUALLY_ATTACHED_NATIVE_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_MANUALLY_ATTACHED_NATIVE_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_REMOVED_FRONTEND_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_REMOVED_FRONTEND_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_REMOVED_NATIVE_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_REMOVED_NATIVE_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITHOUT_CONTEXT_NATIVE_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITHOUT_CONTEXT_NATIVE_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITH_CONTEXT_NATIVE_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITH_CONTEXT_NATIVE_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_QUICK_ACTION_ASK_ABOUT_PAGE_SHOWN_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_QUICK_ACTION_ASK_ABOUT_PAGE_SHOWN_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_QUICK_ACTION_SUMMARISE_SELECTED_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_QUICK_ACTION_SUMMARISE_SELECTED_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SETTING_AUTOMATIC_PAGE_CONTENT_DISABLED_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SETTING_AUTOMATIC_PAGE_CONTENT_DISABLED_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SETTING_AUTOMATIC_PAGE_CONTENT_ENABLED_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SETTING_AUTOMATIC_PAGE_CONTENT_ENABLED_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_ENTRY_POINT_COUNT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_ENTRY_POINT_DAILY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_KEYBOARD_RETURN_PRESSED
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_OPEN
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_OPEN_HISTORY
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_OPEN_MOST_RECENT_HISTORY_CHAT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_SEND_PROMPT_ONGOING_CHAT
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_START_NEW_CONVERSATION
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.DUCK_CHAT_START_NEW_CONVERSATION_BUTTON_CLICKED
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_DUCK_AI_OPEN
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_DUCK_AI_OPEN_DAILY
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import com.duckduckgo.duckchat.impl.responding.RespondingServiceStartFailure
import com.duckduckgo.duckchat.impl.responseready.optincard.ResponseReadyOptInCardDecider.RefusalReason
import com.duckduckgo.feature.toggles.api.ConversionWindow
import com.duckduckgo.feature.toggles.api.FakeMetricsPixelExtension
import com.duckduckgo.feature.toggles.api.MetricType
import com.duckduckgo.feature.toggles.api.MetricsPixel
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class RealDuckChatPixelsTest {

    @get:Rule
    var coroutineRule = CoroutineTestRule()

    private val mockPixel: Pixel = mock()
    private val mockDuckChatFeatureRepository: DuckChatFeatureRepository = mock()

    private val statisticsUpdater: StatisticsUpdater = mock()
    private val duckAiMetricCollector: DuckAiMetricCollector = mock()
    private val mockTermsOfServiceHandler: DuckChatTermsOfServiceHandler = mock()
    private val mockDuckAiTabSessionRepository: DuckAiTabSessionRepository = mock()
    private val mockAppBuildConfig: AppBuildConfig = mock()
    private val mockBrowserInteractionsPlugin: BrowserInteractionsPlugin = mock()
    private val mockBrowserInteractionsPlugins: PluginPoint<BrowserInteractionsPlugin> = mock()
    private val mockDuckAiNewChatMetricPixelsPlugin: DuckAiNewChatMetricPixelsPlugin = mock()
    private val mockSwipeUpNewChatUsage: SwipeUpNewChatUsage = mock()
    private val fakeMetricsPixelExtension = FakeMetricsPixelExtension()

    private val newChatMetric = MetricsPixel(
        metric = "duck_ai_new_chat",
        value = "1",
        conversionWindow = listOf(ConversionWindow(lowerWindow = 0, upperWindow = 0)),
        toggle = mock<Toggle>(),
        type = MetricType.COUNT_WHEN_IN_WINDOW,
    )

    private lateinit var testee: RealDuckChatPixels

    @Before
    fun setup() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(1)
        whenever(mockDuckChatFeatureRepository.checkAndMarkFirstPromptSubmission()).thenReturn(false)
        whenever(mockAppBuildConfig.isNewInstall()).thenReturn(false)
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(mockBrowserInteractionsPlugin))
        whenever(mockDuckAiNewChatMetricPixelsPlugin.getMetrics()).thenReturn(listOf(newChatMetric))
        fakeMetricsPixelExtension.register()

        testee = RealDuckChatPixels(
            pixel = mockPixel,
            duckChatFeatureRepository = mockDuckChatFeatureRepository,
            appCoroutineScope = coroutineRule.testScope,
            dispatcherProvider = coroutineRule.testDispatcherProvider,
            statisticsUpdater = statisticsUpdater,
            duckAiMetricCollector = duckAiMetricCollector,
            termsOfServiceHandler = mockTermsOfServiceHandler,
            duckAiTabSessionRepository = mockDuckAiTabSessionRepository,
            appBuildConfig = mockAppBuildConfig,
            browserInteractionsPlugins = mockBrowserInteractionsPlugins,
            duckAiNewChatMetricPixelsPlugin = mockDuckAiNewChatMetricPixelsPlugin,
            duckAiSessionCallback = mock(),
            swipeUpNewChatUsage = mockSwipeUpNewChatUsage,
        )
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_SUBMIT_PROMPT then fires correct pixel with session params`() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(5)

        testee.sendReportMetricPixel(USER_DID_SUBMIT_PROMPT, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_SEND_PROMPT_ONGOING_CHAT,
            parameters = mapOf(
                DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "5",
                Pixel.PixelParameter.BROWSER_MODE to "regular",
            ),
        )
        verify(statisticsUpdater).refreshDuckAiRetentionAtb(mapOf("modelTier" to null))
        verify(duckAiMetricCollector).onMessageSent()
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_SUBMIT_PROMPT as first prompt on new install then params include it`() = runTest {
        whenever(mockAppBuildConfig.isNewInstall()).thenReturn(true)
        whenever(mockDuckChatFeatureRepository.checkAndMarkFirstPromptSubmission()).thenReturn(true)
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(5)

        testee.sendReportMetricPixel(USER_DID_SUBMIT_PROMPT, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_SEND_PROMPT_ONGOING_CHAT,
            parameters = mapOf(
                DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "5",
                Pixel.PixelParameter.BROWSER_MODE to "regular",
                DuckChatPixelParameters.FIRST_PROMPT_NEW_INSTALL to "true",
            ),
        )
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_SUBMIT_FIRST_PROMPT then fires correct pixel with session params`() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(10)

        testee.sendReportMetricPixel(USER_DID_SUBMIT_FIRST_PROMPT, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_START_NEW_CONVERSATION,
            parameters = mapOf(
                DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "10",
                Pixel.PixelParameter.BROWSER_MODE to "regular",
            ),
        )
        verify(statisticsUpdater).refreshDuckAiRetentionAtb(mapOf("modelTier" to null))
        verify(duckAiMetricCollector).onMessageSent()
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_SUBMIT_FIRST_PROMPT as first prompt on new install then params include it`() = runTest {
        whenever(mockAppBuildConfig.isNewInstall()).thenReturn(true)
        whenever(mockDuckChatFeatureRepository.checkAndMarkFirstPromptSubmission()).thenReturn(true)
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(10)

        testee.sendReportMetricPixel(USER_DID_SUBMIT_FIRST_PROMPT, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_START_NEW_CONVERSATION,
            parameters = mapOf(
                DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "10",
                Pixel.PixelParameter.BROWSER_MODE to "regular",
                DuckChatPixelParameters.FIRST_PROMPT_NEW_INSTALL to "true",
            ),
        )
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_SUBMIT_PROMPT in fire mode then params report fire browser mode`() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(5)

        testee.sendReportMetricPixel(USER_DID_SUBMIT_PROMPT, BrowserMode.FIRE)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_SEND_PROMPT_ONGOING_CHAT,
            parameters = mapOf(
                DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "5",
                Pixel.PixelParameter.BROWSER_MODE to "fire",
            ),
        )
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_SUBMIT_FIRST_PROMPT in fire mode then params report fire browser mode`() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(10)

        testee.sendReportMetricPixel(USER_DID_SUBMIT_FIRST_PROMPT, BrowserMode.FIRE)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_START_NEW_CONVERSATION,
            parameters = mapOf(
                DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "10",
                Pixel.PixelParameter.BROWSER_MODE to "fire",
            ),
        )
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_OPEN_HISTORY in fire mode then params have no browser mode`() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(15)

        testee.sendReportMetricPixel(USER_DID_OPEN_HISTORY, BrowserMode.FIRE)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_OPEN_HISTORY,
            parameters = mapOf(DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "15"),
        )
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_OPEN_HISTORY then fires correct pixel with session params`() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(15)

        testee.sendReportMetricPixel(USER_DID_OPEN_HISTORY, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_OPEN_HISTORY,
            parameters = mapOf(DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "15"),
        )
        verifyNoInteractions(statisticsUpdater)
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_SELECT_FIRST_HISTORY_ITEM then fires correct pixel with session params`() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(20)

        testee.sendReportMetricPixel(USER_DID_SELECT_FIRST_HISTORY_ITEM, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_OPEN_MOST_RECENT_HISTORY_CHAT,
            parameters = mapOf(DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "20"),
        )
        verifyNoInteractions(statisticsUpdater)
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_CREATE_NEW_CHAT then fires correct pixel with session params`() = runTest {
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(25)

        testee.sendReportMetricPixel(USER_DID_CREATE_NEW_CHAT, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DUCK_CHAT_START_NEW_CONVERSATION_BUTTON_CLICKED,
            parameters = mapOf(DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to "25"),
        )
        verifyNoInteractions(statisticsUpdater)
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_SUBMIT_FIRST_PROMPT then sends new chat experiment metrics`() = runTest {
        testee.sendReportMetricPixel(USER_DID_SUBMIT_FIRST_PROMPT, BrowserMode.REGULAR)

        advanceUntilIdle()

        assertEquals(listOf(newChatMetric), fakeMetricsPixelExtension.sentMetrics)
    }

    @Test
    fun `when sendReportMetricPixel with another metric then sends no new chat experiment metrics`() = runTest {
        testee.sendReportMetricPixel(USER_DID_SUBMIT_PROMPT, BrowserMode.REGULAR)

        advanceUntilIdle()

        assertEquals(emptyList<MetricsPixel>(), fakeMetricsPixelExtension.sentMetrics)
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_TAP_KEYBOARD_RETURN_KEY then fires correct pixel with empty params`() = runTest {
        testee.sendReportMetricPixel(USER_DID_TAP_KEYBOARD_RETURN_KEY, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_KEYBOARD_RETURN_PRESSED, parameters = emptyMap())
        verifyNoInteractions(statisticsUpdater)
    }

    @Test
    fun `when reportOpen called then all pixels are sent`() = runTest {
        val sessionDelta = 10L
        whenever(mockDuckChatFeatureRepository.sessionDeltaInMinutes()).thenReturn(sessionDelta)

        testee.reportOpen()

        coroutineRule.testScope.advanceUntilIdle()

        verify(mockDuckChatFeatureRepository).registerOpened()

        val params = mapOf(DuckChatPixelParameters.DELTA_TIMESTAMP_PARAMETERS to sessionDelta.toString())
        verify(mockPixel).fire(DUCK_CHAT_OPEN, parameters = params)
        verify(mockPixel).fire(PRODUCT_TELEMETRY_SURFACE_DUCK_AI_OPEN)
        verify(mockPixel).fire(PRODUCT_TELEMETRY_SURFACE_DUCK_AI_OPEN_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPageContextManuallyAttachedNative then fires count and daily`() = runTest {
        testee.reportContextualPageContextManuallyAttachedNative()

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_MANUALLY_ATTACHED_NATIVE_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_MANUALLY_ATTACHED_NATIVE_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPageContextManuallyAttachedFrontend then fires count and daily`() = runTest {
        testee.reportContextualPageContextManuallyAttachedFrontend()

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_MANUALLY_ATTACHED_FRONTEND_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_MANUALLY_ATTACHED_FRONTEND_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPageContextRemovedNative then fires count and daily`() = runTest {
        testee.reportContextualPageContextRemovedNative()

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_REMOVED_NATIVE_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_REMOVED_NATIVE_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPageContextRemovedFrontend then fires count and daily`() = runTest {
        testee.reportContextualPageContextRemovedFrontend()

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_REMOVED_FRONTEND_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_REMOVED_FRONTEND_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPageContextAutoAttached then fires count and daily`() = runTest {
        testee.reportContextualPageContextAutoAttached()

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_AUTO_ATTACHED_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_AUTO_ATTACHED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPromptSubmittedWithContextNative then fires count and daily with page type and source`() = runTest {
        testee.reportContextualPromptSubmittedWithContextNative()

        advanceUntilIdle()

        // The contextual sheet is always entered by using it, so page_type and source are constants —
        // no tab lookup involved.
        val expectedParams = mapOf("page_type" to "contextual", "source" to "contextual_chat")
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITH_CONTEXT_NATIVE_COUNT, parameters = expectedParams)
        verify(mockPixel).fire(
            DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITH_CONTEXT_NATIVE_DAILY,
            parameters = expectedParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun `when reportContextualPromptSubmittedWithoutContextNative then fires count and daily with page type and source`() = runTest {
        testee.reportContextualPromptSubmittedWithoutContextNative()

        advanceUntilIdle()

        val expectedParams = mapOf("page_type" to "contextual", "source" to "contextual_chat")
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITHOUT_CONTEXT_NATIVE_COUNT, parameters = expectedParams)
        verify(mockPixel).fire(
            DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITHOUT_CONTEXT_NATIVE_DAILY,
            parameters = expectedParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun `when reportContextualPromptSubmittedWithContextNative then notifies BrowserInteractionsPlugin with contextual_chat source`() = runTest {
        testee.reportContextualPromptSubmittedWithContextNative()

        advanceUntilIdle()

        verify(mockBrowserInteractionsPlugin).onAiPromptSubmitted(source = "contextual_chat")
    }

    @Test
    fun `when reportContextualPromptSubmittedWithoutContextNative then notifies BrowserInteractionsPlugin with contextual_chat source`() = runTest {
        testee.reportContextualPromptSubmittedWithoutContextNative()

        advanceUntilIdle()

        verify(mockBrowserInteractionsPlugin).onAiPromptSubmitted(source = "contextual_chat")
    }

    @Test
    fun `when reportContextualPromptSubmittedWithContextNative then never includes first_prompt_new_install`() = runTest {
        testee.reportContextualPromptSubmittedWithContextNative()

        advanceUntilIdle()

        val expectedParams = mapOf("page_type" to "contextual", "source" to "contextual_chat")
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITH_CONTEXT_NATIVE_COUNT, parameters = expectedParams)
        verify(mockPixel).fire(
            DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITH_CONTEXT_NATIVE_DAILY,
            parameters = expectedParams,
            type = Pixel.PixelType.Daily(),
        )
        verifyNoInteractions(mockAppBuildConfig)
    }

    @Test
    fun `when reportContextualPromptSubmittedWithoutContextNative then never includes first_prompt_new_install`() = runTest {
        testee.reportContextualPromptSubmittedWithoutContextNative()

        advanceUntilIdle()

        val expectedParams = mapOf("page_type" to "contextual", "source" to "contextual_chat")
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITHOUT_CONTEXT_NATIVE_COUNT, parameters = expectedParams)
        verify(mockPixel).fire(
            DUCK_CHAT_CONTEXTUAL_PROMPT_SUBMITTED_WITHOUT_CONTEXT_NATIVE_DAILY,
            parameters = expectedParams,
            type = Pixel.PixelType.Daily(),
        )
        verifyNoInteractions(mockAppBuildConfig)
    }

    @Test
    fun `when reportContextualPageContextCollectionEmpty then fires count and daily`() = runTest {
        testee.reportContextualPageContextCollectionEmpty()
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_COLLECTION_EMPTY)
    }

    @Test
    fun `when reportContextualPageContextErrorShown for a timeout then fires error and outcome`() = runTest {
        testee.reportContextualPageContextErrorShown(PageContextErrorShown.CANT_READ_PAGE_TIMEOUT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_ERROR_SHOWN, mapOf("error" to "cantReadPage", "outcome" to "timeout"))
    }

    @Test
    fun `when reportContextualPageContextErrorShown for a too large pdf then fires error without outcome`() = runTest {
        testee.reportContextualPageContextErrorShown(PageContextErrorShown.PDF_TOO_LARGE)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_ERROR_SHOWN, mapOf("error" to "pdfTooLarge"))
    }

    @Test
    fun `when reportContextualSettingAutomaticPageContentToggled enabled then fires count and daily`() = runTest {
        testee.reportContextualSettingAutomaticPageContentToggled(true)

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_SETTING_AUTOMATIC_PAGE_CONTENT_ENABLED_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_SETTING_AUTOMATIC_PAGE_CONTENT_ENABLED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualSettingAutomaticPageContentToggled disabled then fires count and daily`() = runTest {
        testee.reportContextualSettingAutomaticPageContentToggled(false)

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_SETTING_AUTOMATIC_PAGE_CONTENT_DISABLED_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_SETTING_AUTOMATIC_PAGE_CONTENT_DISABLED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualAddressBarMenuShown then fires count and daily with page type`() = runTest {
        testee.reportContextualAddressBarMenuShown(DuckChatPixelPageType.NTP)

        advanceUntilIdle()

        val params = mapOf("page_type" to "ntp")
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_SHOWN_COUNT, params)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_SHOWN_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualAddressBarMenuSkipped then fires count and daily with page type`() = runTest {
        testee.reportContextualAddressBarMenuSkipped(DuckChatPixelPageType.WEBSITE)

        advanceUntilIdle()

        val params = mapOf("page_type" to "website")
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_SKIPPED_COUNT, params)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_SKIPPED_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualAddressBarMenuNewChatSelected then fires count and daily with page type`() = runTest {
        testee.reportContextualAddressBarMenuNewChatSelected(DuckChatPixelPageType.SERP)

        advanceUntilIdle()

        val params = mapOf("page_type" to "serp")
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_NEW_CHAT_SELECTED_COUNT, params)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_NEW_CHAT_SELECTED_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualAddressBarMenuAllChatsSelected then fires count and daily with page type`() = runTest {
        testee.reportContextualAddressBarMenuAllChatsSelected(DuckChatPixelPageType.WEBSITE)

        advanceUntilIdle()

        val params = mapOf("page_type" to "website")
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_ALL_CHATS_SELECTED_COUNT, params)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_ADDRESS_BAR_MENU_ALL_CHATS_SELECTED_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportChatHistoryScreenShown then fires count and daily with source`() = runTest {
        testee.reportChatHistoryScreenShown(DuckChatHistorySource.CONTEXTUAL_CHAT)

        advanceUntilIdle()

        val params = mapOf(DuckChatPixelParameters.ENTRY_SOURCE to "contextual_chat")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_HISTORY_SCREEN_SHOWN_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_HISTORY_SCREEN_SHOWN_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportChatHistoryScreenShown from widget then fires count and daily with widget source`() = runTest {
        testee.reportChatHistoryScreenShown(DuckChatHistorySource.WIDGET)

        advanceUntilIdle()

        val params = mapOf(DuckChatPixelParameters.ENTRY_SOURCE to "widget")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_HISTORY_SCREEN_SHOWN_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_HISTORY_SCREEN_SHOWN_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportChatHistoryScreenShownFromDeeplink then fires count and daily with deeplink source`() = runTest {
        testee.reportChatHistoryScreenShownFromDeeplink()

        advanceUntilIdle()

        val params = mapOf(DuckChatPixelParameters.ENTRY_SOURCE to "deeplink")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_HISTORY_SCREEN_SHOWN_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_HISTORY_SCREEN_SHOWN_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualSummarizePromptSelected then fires count and daily`() = runTest {
        testee.reportContextualSummarizePromptSelected()

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_QUICK_ACTION_SUMMARISE_SELECTED_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_QUICK_ACTION_SUMMARISE_SELECTED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualAskAboutPageShown then fires count and daily`() = runTest {
        testee.reportContextualAskAboutPageShown()

        advanceUntilIdle()

        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_QUICK_ACTION_ASK_ABOUT_PAGE_SHOWN_COUNT)
        verify(mockPixel).fire(DUCK_CHAT_CONTEXTUAL_QUICK_ACTION_ASK_ABOUT_PAGE_SHOWN_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualAskAboutPageSuggestionSelected then fires selected pixel with the reserved id`() = runTest {
        testee.reportContextualAskAboutPageSuggestionSelected("article")

        advanceUntilIdle()

        val params = mapOf("suggestionId" to "ask-about-page", "pageType" to "article")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTION_SELECTED_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTION_SELECTED_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualSuggestionSelected then fires count and daily with suggestion id and page type`() = runTest {
        testee.reportContextualSuggestionSelected("summarize-video", "video")

        advanceUntilIdle()

        val params = mapOf("suggestionId" to "summarize-video", "pageType" to "video")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTION_SELECTED_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTION_SELECTED_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualSuggestionsViewed then fires count and daily with smartness and page type`() = runTest {
        testee.reportContextualSuggestionsViewed(isSmart = true, pageType = "recipe")

        advanceUntilIdle()

        val params = mapOf("isSmart" to "true", "pageType" to "recipe")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTIONS_VIEWED_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTIONS_VIEWED_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualSuggestionsContextCollectionTimedOut then fires count and daily`() = runTest {
        testee.reportContextualSuggestionsContextCollectionTimedOut()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTIONS_TIMED_OUT_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTIONS_TIMED_OUT_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when sendDuckChatEntryPixel then fires count and daily with bounded entry context`() = runTest {
        testee.sendDuckChatEntryPixel(
            entryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            opensNewTab = false,
            hasPrompt = true,
            duckAiEnabled = true,
            inputScreenEnabled = true,
        )

        advanceUntilIdle()

        val params = mapOf(
            "source" to "address_bar_prompt",
            "voice" to "false",
            "duck_ai_enabled" to "true",
            "input_screen_enabled" to "true",
            "opens_new_tab" to "false",
            "has_prompt" to "true",
        )
        verify(mockPixel).fire(DUCK_CHAT_ENTRY_POINT_COUNT, params)
        verify(mockPixel).fire(DUCK_CHAT_ENTRY_POINT_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `voice entry preserves the initiating source on count and daily pixels`() = runTest {
        testee.sendDuckChatEntryPixel(
            entryPoint = DuckChatEntryPoint.CONTEXTUAL_CHAT,
            opensNewTab = true,
            hasPrompt = false,
            duckAiEnabled = true,
            inputScreenEnabled = true,
            voice = true,
        )
        advanceUntilIdle()

        val params = mapOf(
            "source" to "contextual_chat",
            "voice" to "true",
            "duck_ai_enabled" to "true",
            "input_screen_enabled" to "true",
            "opens_new_tab" to "true",
            "has_prompt" to "false",
        )
        verify(mockPixel).fire(DUCK_CHAT_ENTRY_POINT_COUNT, params)
        verify(mockPixel).fire(DUCK_CHAT_ENTRY_POINT_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when swipe up new chat entry then records the swipe and adds was_used_before`() = runTest {
        whenever(mockSwipeUpNewChatUsage.recordSwipe()).thenReturn(true)

        testee.sendDuckChatEntryPixel(
            entryPoint = DuckChatEntryPoint.SWIPE_UP_NEW_CHAT,
            opensNewTab = true,
            hasPrompt = false,
            duckAiEnabled = true,
            inputScreenEnabled = true,
        )
        advanceUntilIdle()

        val params = mapOf(
            "source" to "swipe_up_new_chat",
            "voice" to "false",
            "duck_ai_enabled" to "true",
            "input_screen_enabled" to "true",
            "opens_new_tab" to "true",
            "has_prompt" to "false",
            "was_used_before" to "1",
        )
        verify(mockPixel).fire(DUCK_CHAT_ENTRY_POINT_COUNT, params)
        verify(mockPixel).fire(DUCK_CHAT_ENTRY_POINT_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when swipe up new chat usage cannot be read then was_used_before is omitted`() = runTest {
        whenever(mockSwipeUpNewChatUsage.recordSwipe()).thenReturn(null)

        testee.sendDuckChatEntryPixel(
            DuckChatEntryPoint.SWIPE_UP_NEW_CHAT,
            opensNewTab = true,
            hasPrompt = false,
            duckAiEnabled = true,
            inputScreenEnabled = true,
        )
        advanceUntilIdle()

        val parameters = argumentCaptor<Map<String, String>>()
        verify(mockPixel).fire(eq(DUCK_CHAT_ENTRY_POINT_COUNT), parameters.capture(), eq(emptyMap()), eq(Pixel.PixelType.Count))
        assertFalse(parameters.firstValue.containsKey("was_used_before"))
    }

    @Test
    fun `when other entry then swipe usage is not recorded`() = runTest {
        testee.sendDuckChatEntryPixel(
            DuckChatEntryPoint.DUCK_AI_NEW_CHAT,
            opensNewTab = true,
            hasPrompt = false,
            duckAiEnabled = true,
            inputScreenEnabled = true,
        )
        advanceUntilIdle()

        verifyNoInteractions(mockSwipeUpNewChatUsage)
    }

    @Test
    fun `every DuckChatEntryPoint maps to its lower snake case wire value`() = runTest {
        DuckChatEntryPoint.entries.forEach { entryPoint ->
            clearInvocations(mockPixel)

            testee.sendDuckChatEntryPixel(entryPoint, opensNewTab = true, hasPrompt = false, duckAiEnabled = true, inputScreenEnabled = true)
            advanceUntilIdle()

            val parameters = argumentCaptor<Map<String, String>>()
            verify(mockPixel).fire(
                eq(DUCK_CHAT_ENTRY_POINT_COUNT),
                parameters.capture(),
                eq(emptyMap()),
                eq(Pixel.PixelType.Count),
            )
            assertEquals(entryPoint.name.lowercase(), parameters.firstValue["source"])
        }
    }

    @Test
    fun `when reportContextualSuggestionsCatalogLoadFailed then fires count and daily`() = runTest {
        testee.reportContextualSuggestionsCatalogLoadFailed()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTIONS_CATALOG_LOAD_FAILED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_SUGGESTIONS_CATALOG_LOAD_FAILED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportChatSyncActive then fires daily pixel`() {
        testee.reportChatSyncActive()

        verify(mockPixel).fire(DuckChatPixelName.SYNC_AI_CHAT_ACTIVE, emptyMap(), emptyMap(), type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPageContextInvalidEmpty then fires count and daily`() = runTest {
        testee.reportContextualPageContextInvalidEmpty()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_INVALID_EMPTY_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_INVALID_EMPTY_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPageContextInvalidNoTitle then fires count and daily`() = runTest {
        testee.reportContextualPageContextInvalidNoTitle()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_INVALID_NO_TITLE_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_INVALID_NO_TITLE_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when reportContextualPageContextInvalidNoContent then fires count and daily`() = runTest {
        testee.reportContextualPageContextInvalidNoContent()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_INVALID_NO_CONTENT_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_CONTEXTUAL_PAGE_CONTEXT_INVALID_NO_CONTENT_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_ACCEPT_TERMS_AND_CONDITIONS and duplicate with sync on then fires both pixels`() = runTest {
        whenever(mockTermsOfServiceHandler.userAcceptedTerms()).thenReturn(TermsAcceptanceResult(isDuplicate = true, isSyncEnabled = true))

        testee.sendReportMetricPixel(USER_DID_ACCEPT_TERMS_AND_CONDITIONS, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockTermsOfServiceHandler).userAcceptedTerms()
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TERMS_ACCEPTED_DUPLICATE_SYNC_ON)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_USER_ACCEPTED_TERMS_AND_CONDITIONS, parameters = emptyMap())
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_ACCEPT_TERMS_AND_CONDITIONS and duplicate with sync off then fires both pixels`() = runTest {
        whenever(mockTermsOfServiceHandler.userAcceptedTerms()).thenReturn(TermsAcceptanceResult(isDuplicate = true, isSyncEnabled = false))

        testee.sendReportMetricPixel(USER_DID_ACCEPT_TERMS_AND_CONDITIONS, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockTermsOfServiceHandler).userAcceptedTerms()
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TERMS_ACCEPTED_DUPLICATE_SYNC_OFF)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_USER_ACCEPTED_TERMS_AND_CONDITIONS, parameters = emptyMap())
    }

    @Test
    fun `when sendReportMetricPixel with USER_DID_ACCEPT_TERMS_AND_CONDITIONS and not duplicate then fires only base pixel`() = runTest {
        whenever(mockTermsOfServiceHandler.userAcceptedTerms()).thenReturn(TermsAcceptanceResult(isDuplicate = false, isSyncEnabled = false))

        testee.sendReportMetricPixel(USER_DID_ACCEPT_TERMS_AND_CONDITIONS, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockTermsOfServiceHandler).userAcceptedTerms()
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_USER_ACCEPTED_TERMS_AND_CONDITIONS, parameters = emptyMap())
    }

    @Test
    fun whenFireOmnibarShownWithToggleVisibleThenParamsReflectIt() = runTest {
        testee.fireOmnibarShown(toggleVisible = true)

        advanceUntilIdle()

        val params = mapOf(DuckChatPixelParameters.TOGGLE_VISIBLE to "true")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_SHOWN_COUNT, parameters = params)
        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_SHOWN_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenFireOmnibarShownWithNoToggleThenParamsReflectIt() = runTest {
        testee.fireOmnibarShown(toggleVisible = false)

        advanceUntilIdle()

        val params = mapOf(DuckChatPixelParameters.TOGGLE_VISIBLE to "false")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_SHOWN_COUNT, parameters = params)
        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_SHOWN_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenFireRecentChatDeleteButtonTappedThenCountAndDailyFired() = runTest {
        testee.fireRecentChatDeleteButtonTapped()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_DELETE_BUTTON_TAPPED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_DELETE_BUTTON_TAPPED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenFireRecentChatDeleteConfirmedThenCountAndDailyFired() = runTest {
        testee.fireRecentChatDeleteConfirmed()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_DELETE_CONFIRMED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_DELETE_CONFIRMED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenFireRecentChatDeleteCancelledThenCountAndDailyFired() = runTest {
        testee.fireRecentChatDeleteCancelled()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_DELETE_CANCELLED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RECENT_CHAT_DELETE_CANCELLED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenFireSentPromptInChatThenCountAndDailyFiredWithSurfaceAndBrowserMode() = runTest {
        testee.fireSentPromptInChat(DuckChatPixelSurface.CONTEXTUAL_CHAT, BrowserMode.REGULAR)

        advanceUntilIdle()

        val params = mapOf(
            DuckChatPixelParameters.SURFACE to "contextual_chat",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
        )
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_SENT_PROMPT_IN_CHAT_COUNT, parameters = params)
        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_SENT_PROMPT_IN_CHAT_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenFireSentPromptInChatInFireModeThenParamsReportFireBrowserMode() = runTest {
        testee.fireSentPromptInChat(DuckChatPixelSurface.DUCK_AI, BrowserMode.FIRE)

        advanceUntilIdle()

        val params = mapOf(
            DuckChatPixelParameters.SURFACE to "duck_ai",
            Pixel.PixelParameter.BROWSER_MODE to "fire",
        )
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_SENT_PROMPT_IN_CHAT_COUNT, parameters = params)
        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_SENT_PROMPT_IN_CHAT_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenFireOmnibarQuerySubmittedThenCountCarriesLengthBucketAndDailyHasNoParams() = runTest {
        testee.fireOmnibarQuerySubmitted("hi", defaultMode = null) // 2 chars -> "short"

        advanceUntilIdle()

        verify(mockPixel).fire(
            pixel = DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_QUERY_SUBMITTED,
            parameters = mapOf(
                DuckChatPixelParameters.TEXT_LENGTH_BUCKET to "short",
                DuckChatPixelParameters.TOGGLE_VISIBLE to "false",
            ),
        )
        verify(mockPixel).fire(
            pixel = DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_QUERY_SUBMITTED_DAILY,
            parameters = emptyMap(),
            encodedParameters = emptyMap(),
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenQuerySubmittedWithNoToggleOfferedThenDefaultModeIsOmittedAndToggleVisibleIsFalse() = runTest {
        testee.fireOmnibarQuerySubmitted("hi", defaultMode = null)

        advanceUntilIdle()

        verify(mockPixel).fire(
            pixel = DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_QUERY_SUBMITTED,
            parameters = mapOf(
                DuckChatPixelParameters.TEXT_LENGTH_BUCKET to "short",
                DuckChatPixelParameters.TOGGLE_VISIBLE to "false",
            ),
        )
    }

    @Test
    fun whenQuerySubmittedAfterSearchDefaultThenDefaultModeIsSearch() = runTest {
        testee.fireOmnibarQuerySubmitted("hi", defaultMode = ToggleSelection.SEARCH)

        advanceUntilIdle()

        verify(mockPixel).fire(
            pixel = DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_QUERY_SUBMITTED,
            parameters = mapOf(
                DuckChatPixelParameters.TEXT_LENGTH_BUCKET to "short",
                DuckChatPixelParameters.TOGGLE_VISIBLE to "true",
                DuckChatPixelParameters.DEFAULT_MODE to "search",
            ),
        )
    }

    @Test
    fun whenQuerySubmittedAfterDuckAiDefaultThenDefaultModeIsDuckAi() = runTest {
        // Search submitted while the toggle opened on Duck.ai: the user switched away from the default.
        testee.fireOmnibarQuerySubmitted("hi", defaultMode = ToggleSelection.DUCK_AI)

        advanceUntilIdle()

        verify(mockPixel).fire(
            pixel = DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_QUERY_SUBMITTED,
            parameters = mapOf(
                DuckChatPixelParameters.TEXT_LENGTH_BUCKET to "short",
                DuckChatPixelParameters.TOGGLE_VISIBLE to "true",
                DuckChatPixelParameters.DEFAULT_MODE to "duck_ai",
            ),
        )
    }

    @Test
    fun whenFireOmnibarModeSwitchedToSearchThenDirectionAndHadTextParamsFired() = runTest {
        testee.fireOmnibarModeSwitched(directionToSearch = true, hadText = true)

        advanceUntilIdle()

        verify(mockPixel).fire(
            pixel = DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_MODE_SWITCHED,
            parameters = mapOf("direction" to "to_search", "had_text" to "true"),
        )
    }

    @Test
    fun whenFireOmnibarBackButtonPressedInSearchModeThenModeParamFired() = runTest {
        testee.fireOmnibarBackButtonPressed(isSearchMode = true)

        advanceUntilIdle()

        verify(mockPixel).fire(
            pixel = DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_OMNIBAR_BACK_BUTTON_PRESSED,
            parameters = mapOf(DuckChatPixelParameters.INPUT_SCREEN_MODE to "search"),
        )
    }

    @Test
    fun `when sendReportMetricPixel with website impression event then fires funnel impression pixel with android origin`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_VIEW_FREE_LIMIT_MESSAGE, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_IMPRESSION,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__freelimit"),
        )
    }

    @Test
    fun `when sendReportMetricPixel with website click event then fires funnel click pixel with android origin`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_CLICK_FREE_LIMIT_SUBSCRIBE_LINK, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_CLICK,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__freelimit"),
        )
    }

    @Test
    fun `when open subscribe modal with source then fires subscribe-modal impression with source origin`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_OPEN_SUBSCRIBE_MODAL, BrowserMode.REGULAR, source = "disclaimerbanner")

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_SUBSCRIBE_MODAL_IMPRESSION,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__disclaimerbanner"),
        )
    }

    @Test
    fun `when subscribe click on subscribe modal with source then fires subscribe-modal subscribe click`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_CLICK_SUBSCRIBE_ON_SUBSCRIBE_MODAL, BrowserMode.REGULAR, source = "freelimit")

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_SUBSCRIBE_MODAL_SUBSCRIBE_CLICK,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__freelimit"),
        )
    }

    @Test
    fun `when activate click on subscribe modal with source then fires subscribe-modal activate click`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_CLICK_ACTIVATE_ON_SUBSCRIBE_MODAL, BrowserMode.REGULAR, source = "aisidebar")

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_SUBSCRIBE_MODAL_ACTIVATE_CLICK,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__aisidebar"),
        )
    }

    @Test
    fun `when open upgrade modal with source then fires upgrade-to-pro-modal impression with source origin`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_OPEN_UPGRADE_TO_PRO_MODAL, BrowserMode.REGULAR, source = "pluslimit")

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_UPGRADE_TO_PRO_MODAL_IMPRESSION,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__pluslimit"),
        )
    }

    @Test
    fun `when upgrade click on upgrade modal with source then fires upgrade-to-pro-modal upgrade click`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_CLICK_UPGRADE_ON_UPGRADE_TO_PRO_MODAL, BrowserMode.REGULAR, source = "disclaimerbanner")

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_UPGRADE_TO_PRO_MODAL_UPGRADE_CLICK,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__disclaimerbanner"),
        )
    }

    @Test
    fun `when modal event with unrecognised source then origin falls back to unknown`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_OPEN_SUBSCRIBE_MODAL, BrowserMode.REGULAR, source = "somethingnotinthelist")

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_SUBSCRIBE_MODAL_IMPRESSION,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__unknown"),
        )
    }

    @Test
    fun `when modal event with no source then origin falls back to unknown`() = runTest {
        testee.sendReportMetricPixel(ReportMetric.USER_DID_OPEN_SUBSCRIBE_MODAL, BrowserMode.REGULAR)

        advanceUntilIdle()

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_SUBSCRIPTION_FUNNEL_SUBSCRIBE_MODAL_IMPRESSION,
            parameters = mapOf(DuckChatPixelParameters.ORIGIN to "funnel_duckai_android__unknown"),
        )
    }

    @Test
    fun whenFireInputOutcomeThenFiresCountAndDailyWithParams() = runTest {
        testee.fireInputOutcome(DuckChatPixelSurface.DUCK_AI, InputOutcome.PROMPT_SUBMITTED, InputSubmitMethod.ENTER, true)

        advanceUntilIdle()

        val params = mapOf(
            DuckChatPixelParameters.SURFACE to "duck_ai",
            DuckChatPixelParameters.OUTCOME to "prompt_submitted",
            DuckChatPixelParameters.TOS_DISCLAIMER_SHOWN to "true",
            DuckChatPixelParameters.SUBMIT_METHOD to "enter",
        )
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_INPUT_OUTCOME_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_INPUT_OUTCOME_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenFireInputOutcomeWithoutMethodThenOmitsSubmitMethod() = runTest {
        testee.fireInputOutcome(DuckChatPixelSurface.ADDRESS_BAR, InputOutcome.ABANDONED, null, false)

        advanceUntilIdle()

        val params = mapOf(
            DuckChatPixelParameters.SURFACE to "address_bar",
            DuckChatPixelParameters.OUTCOME to "abandoned",
            DuckChatPixelParameters.TOS_DISCLAIMER_SHOWN to "false",
        )
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_INPUT_OUTCOME_COUNT, params)
    }

    @Test
    fun whenFireNewChatShownThenCountAndDailyFiredWithTheFlag() = runTest {
        testee.fireNewChatShown(hasNewChatHints = false)

        advanceUntilIdle()

        val params = mapOf(DuckChatPixelParameters.NEW_CHAT_HINTS_ENABLED to "false")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_SHOWN_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_SHOWN_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenFireNewChatFirstPromptSentWithoutATapThenHintTappedIsNone() = runTest {
        testee.fireNewChatFirstPromptSent(
            hasNewChatHints = true,
            hintsShown = false,
            hintTapped = null,
            hasImageAttachment = true,
            hasFileAttachment = false,
            selectedTool = "web_search",
            modelSource = null,
        )

        advanceUntilIdle()

        val params = mapOf(
            DuckChatPixelParameters.NEW_CHAT_HINTS_ENABLED to "true",
            DuckChatPixelParameters.HINTS_SHOWN to "false",
            DuckChatPixelParameters.HINT_TAPPED to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "true",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.SELECTED_TOOL to "web_search",
        )
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_FIRST_PROMPT_SENT_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_FIRST_PROMPT_SENT_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenFireNewChatFirstPromptSentWithAModelSourceThenParamsIncludeItsPixelValue() = runTest {
        testee.fireNewChatFirstPromptSent(
            hasNewChatHints = true,
            hintsShown = false,
            hintTapped = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            selectedTool = "none",
            modelSource = ModelSource.ONBOARDING,
        )

        advanceUntilIdle()

        val params = mapOf(
            DuckChatPixelParameters.NEW_CHAT_HINTS_ENABLED to "true",
            DuckChatPixelParameters.HINTS_SHOWN to "false",
            DuckChatPixelParameters.HINT_TAPPED to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.MODEL_SOURCE to "onboarding",
        )
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_FIRST_PROMPT_SENT_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_FIRST_PROMPT_SENT_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenFireNewChatFirstPromptSentAfterATapThenHintTappedIsTheHint() = runTest {
        testee.fireNewChatFirstPromptSent(
            hasNewChatHints = true,
            hintsShown = true,
            hintTapped = NewChatHint.IMAGE_GENERATION,
            hasImageAttachment = false,
            hasFileAttachment = false,
            selectedTool = "image_generation",
            modelSource = null,
        )

        advanceUntilIdle()

        val params = mapOf(
            DuckChatPixelParameters.NEW_CHAT_HINTS_ENABLED to "true",
            DuckChatPixelParameters.HINTS_SHOWN to "true",
            DuckChatPixelParameters.HINT_TAPPED to "image_generation",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.SELECTED_TOOL to "image_generation",
        )
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_FIRST_PROMPT_SENT_COUNT, params)
    }

    @Test
    fun whenFireNewChatHintsShownThenCountAndDailyFiredWithEachHintsSlotAndZeroForHidden() = runTest {
        testee.fireNewChatHintsShown(listOf(NewChatHint.IMAGE_GENERATION, NewChatHint.DOCUMENTS))

        advanceUntilIdle()

        val params = mapOf(
            DuckChatPixelParameters.DOCUMENTS_HINT_POSITION to "2",
            DuckChatPixelParameters.PHOTO_HINT_POSITION to "0",
            DuckChatPixelParameters.IMAGE_GENERATION_HINT_POSITION to "1",
        )
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_HINTS_SHOWN_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_HINTS_SHOWN_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun whenFireNewChatHintsCapReachedThenUniquePixelFired() = runTest {
        testee.fireNewChatHintsCapReached()

        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_HINTS_CAP_REACHED, type = Pixel.PixelType.Unique())
    }

    @Test
    fun whenFireNewChatHintTappedThenCountAndDailyFiredWithHintAndPosition() = runTest {
        testee.fireNewChatHintTapped(NewChatHint.PHOTO, position = 1)

        advanceUntilIdle()

        val params = mapOf(DuckChatPixelParameters.HINT to "photo", DuckChatPixelParameters.HINT_POSITION to "1")
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_HINT_TAPPED_COUNT, params)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_NEW_CHAT_HINT_TAPPED_DAILY, params, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when responding service started then pixel with restricted sent`() {
        testee.reportRespondingServiceStarted(restricted = false)

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONDING_SERVICE_STARTED, mapOf("restricted" to "false"))
    }

    @Test
    fun `when responding service start failed then pixel with reason sent`() {
        testee.reportRespondingServiceStartFailed(RespondingServiceStartFailure.FOREGROUND_NOT_ALLOWED)

        verify(mockPixel).fire(
            DuckChatPixelName.DUCK_CHAT_RESPONDING_SERVICE_START_FAILED,
            mapOf("reason" to "foreground_not_allowed"),
        )
    }

    @Test
    fun `when responding service interrupted then pixel with restricted sent`() {
        testee.reportRespondingServiceInterrupted(restricted = true)

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONDING_SERVICE_INTERRUPTED, mapOf("restricted" to "true"))
    }

    @Test
    fun `when responding service timed out then pixel sent`() {
        testee.reportRespondingServiceTimedOut()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONDING_SERVICE_TIMED_OUT)
    }

    @Test
    fun `when response ready wait timed out then pixel sent`() {
        testee.reportResponseReadyWaitTimedOut()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONSE_READY_WAIT_TIMED_OUT)
    }

    @Test
    fun `when the response ready opt-in card is shown then count and daily pixels fire`() = runTest {
        testee.reportResponseReadyOptInCardShown()
        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONSE_READY_OPT_IN_CARD_SHOWN_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONSE_READY_OPT_IN_CARD_SHOWN_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when the response ready opt-in card is allowed then count and daily pixels fire`() = runTest {
        testee.reportResponseReadyOptInCardAllowed()
        advanceUntilIdle()

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONSE_READY_OPT_IN_CARD_ALLOWED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONSE_READY_OPT_IN_CARD_ALLOWED_DAILY, type = Pixel.PixelType.Daily())
    }

    @Test
    fun `when the response ready opt-in card is dismissed then count and daily pixels fire with the reason`() = runTest {
        testee.reportResponseReadyOptInCardDismissed(RefusalReason.DONT_ALLOW)
        testee.reportResponseReadyOptInCardDismissed(RefusalReason.ALLOW_DENIED)
        advanceUntilIdle()

        listOf("dont_allow", "allow_denied").forEach { reason ->
            val params = mapOf("reason" to reason)
            verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_RESPONSE_READY_OPT_IN_CARD_DISMISSED_COUNT, parameters = params)
            verify(
                mockPixel,
            ).fire(DuckChatPixelName.DUCK_CHAT_RESPONSE_READY_OPT_IN_CARD_DISMISSED_DAILY, parameters = params, type = Pixel.PixelType.Daily())
        }
    }
}
