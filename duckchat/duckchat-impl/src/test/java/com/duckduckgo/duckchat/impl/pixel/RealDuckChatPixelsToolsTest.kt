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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.statistics.api.StatisticsUpdater
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.DuckAiTabSessionRepository
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.api.wideevents.BrowserInteractionsPlugin
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.duckchat.api.DuckAiSessionCallback
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.ToggleSelection
import com.duckduckgo.duckchat.impl.helper.DuckChatTermsOfServiceHandler
import com.duckduckgo.duckchat.impl.metric.DuckAiMetricCollector
import com.duckduckgo.duckchat.impl.models.ModelSource
import com.duckduckgo.duckchat.impl.repository.DuckChatFeatureRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class RealDuckChatPixelsToolsTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val pixel: Pixel = mock()
    private val duckChatFeatureRepository: DuckChatFeatureRepository = mock()
    private val statisticsUpdater: StatisticsUpdater = mock()
    private val duckAiMetricCollector: DuckAiMetricCollector = mock()
    private val termsOfServiceHandler: DuckChatTermsOfServiceHandler = mock()
    private val duckAiTabSessionRepository: DuckAiTabSessionRepository = mock()
    private val appBuildConfig: AppBuildConfig = mock()
    private val browserInteractionsPlugin: BrowserInteractionsPlugin = mock()
    private val browserInteractionsPlugins: PluginPoint<BrowserInteractionsPlugin> = mock()
    private val duckAiSessionCallback: DuckAiSessionCallback = mock()

    private val testee = RealDuckChatPixels(
        pixel = pixel,
        duckChatFeatureRepository = duckChatFeatureRepository,
        appCoroutineScope = coroutineTestRule.testScope,
        dispatcherProvider = coroutineTestRule.testDispatcherProvider,
        statisticsUpdater = statisticsUpdater,
        duckAiMetricCollector = duckAiMetricCollector,
        termsOfServiceHandler = termsOfServiceHandler,
        duckAiTabSessionRepository = duckAiTabSessionRepository,
        appBuildConfig = appBuildConfig,
        browserInteractionsPlugins = browserInteractionsPlugins,
        duckAiNewChatMetricPixelsPlugin = mock(),
        duckAiSessionCallback = duckAiSessionCallback,
        swipeUpNewChatUsage = mock(),
    )

    private val surfaceParams = mapOf(DuckChatPixelParameters.SURFACE to "contextual_chat")

    init {
        runBlocking { whenever(duckChatFeatureRepository.checkAndMarkFirstPromptSubmission()).thenReturn(false) }
        whenever(appBuildConfig.isNewInstall()).thenReturn(false)
        whenever(browserInteractionsPlugins.getPlugins()).thenReturn(listOf(browserInteractionsPlugin))
    }

    @Test
    fun whenImageGenerationSelectedThenFiresCountAndDaily() = runTest {
        testee.fireImageGenerationSelected(DuckChatPixelSurface.CONTEXTUAL_CHAT)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_GENERATION_SELECTED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_GENERATION_SELECTED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenImageGenerationDeselectedThenFiresCountAndDaily() = runTest {
        testee.fireImageGenerationDeselected(DuckChatPixelSurface.CONTEXTUAL_CHAT)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_GENERATION_DESELECTED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_GENERATION_DESELECTED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenImageGenerationSubmittedThenFiresCountAndDaily() = runTest {
        testee.fireImageGenerationSubmitted(DuckChatPixelSurface.CONTEXTUAL_CHAT)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_GENERATION_SUBMITTED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_IMAGE_GENERATION_SUBMITTED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenWebSearchSelectedThenFiresCountAndDaily() = runTest {
        testee.fireWebSearchSelected(DuckChatPixelSurface.CONTEXTUAL_CHAT)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_WEB_SEARCH_SELECTED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_WEB_SEARCH_SELECTED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenWebSearchDeselectedThenFiresCountAndDaily() = runTest {
        testee.fireWebSearchDeselected(DuckChatPixelSurface.CONTEXTUAL_CHAT)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_WEB_SEARCH_DESELECTED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_WEB_SEARCH_DESELECTED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenWebSearchSubmittedThenFiresCountAndDaily() = runTest {
        testee.fireWebSearchSubmitted(DuckChatPixelSurface.CONTEXTUAL_CHAT)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_WEB_SEARCH_SUBMITTED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_WEB_SEARCH_SUBMITTED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenCustomizeResponsesSelectedThenFiresCountAndDaily() = runTest {
        testee.fireCustomizeResponsesSelected(DuckChatPixelSurface.CONTEXTUAL_CHAT)

        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_CUSTOMIZE_RESPONSES_SELECTED_COUNT, parameters = surfaceParams)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_CUSTOMIZE_RESPONSES_SELECTED_DAILY,
            parameters = surfaceParams,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedThenFiresWithFullState() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "image_generation",
            modelId = "gpt-5",
            reasoningEffort = "fast",
            hasImageAttachment = true,
            hasFileAttachment = false,
            hasPastedText = true,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = null,
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "image_generation",
            DuckChatPixelParameters.MODEL_ID to "gpt-5",
            DuckChatPixelParameters.REASONING_EFFORT to "fast",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "true",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "true",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "contextual_chat",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "contextual",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
            DuckChatPixelParameters.ENTRY_SOURCE to "contextual_chat",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedInFireModeThenParamsReportFireBrowserMode() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = "gpt-5",
            reasoningEffort = "fast",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = null,
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.FIRE,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.MODEL_ID to "gpt-5",
            DuckChatPixelParameters.REASONING_EFFORT to "fast",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "contextual_chat",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "contextual",
            Pixel.PixelParameter.BROWSER_MODE to "fire",
            DuckChatPixelParameters.ENTRY_SOURCE to "contextual_chat",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedWithAModelSourceThenParamsIncludeItsPixelValue() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = "gpt-6-luna",
            reasoningEffort = "none",
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = null,
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = ModelSource.USER_DEFAULT_UNAVAILABLE,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.MODEL_ID to "gpt-6-luna",
            DuckChatPixelParameters.REASONING_EFFORT to "none",
            DuckChatPixelParameters.MODEL_SOURCE to "user_default_unavailable",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "contextual_chat",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "contextual",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
            DuckChatPixelParameters.ENTRY_SOURCE to "contextual_chat",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedAsFirstPromptOnNewInstallThenParamsIncludeFirstPromptNewInstall() = runTest {
        whenever(appBuildConfig.isNewInstall()).thenReturn(true)
        whenever(duckChatFeatureRepository.checkAndMarkFirstPromptSubmission()).thenReturn(true)

        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = null,
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "contextual_chat",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "contextual",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
            DuckChatPixelParameters.ENTRY_SOURCE to "contextual_chat",
            DuckChatPixelParameters.FIRST_PROMPT_NEW_INSTALL to "true",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedAsFirstPromptOnExistingInstallThenParamsOmitFirstPromptNewInstall() = runTest {
        whenever(appBuildConfig.isNewInstall()).thenReturn(false)
        whenever(duckChatFeatureRepository.checkAndMarkFirstPromptSubmission()).thenReturn(true)

        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = null,
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "contextual_chat",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "contextual",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
            DuckChatPixelParameters.ENTRY_SOURCE to "contextual_chat",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedFromDuckAiChatWithStoredEntryThenSourceIsTheStoredValue() = runTest {
        whenever(duckAiTabSessionRepository.getEntryPointSource("tab1")).thenReturn("chat_history_open_chat")

        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.DUCK_AI,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.DUCK_AI,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "duck_ai",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "duck_ai",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
            DuckChatPixelParameters.ENTRY_SOURCE to "chat_history_open_chat",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedFromDuckAiChatWithNothingStoredThenSourceIsOmitted() = runTest {
        whenever(duckAiTabSessionRepository.getEntryPointSource("tab1")).thenReturn(null)

        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.DUCK_AI,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.DUCK_AI,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "duck_ai",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "duck_ai",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedWithNullModelAndReasoningThenOmitsThoseParams() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = null,
            tabId = null,
            pageType = DuckChatPixelPageType.NTP,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "address_bar",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "ntp",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedFromAddressBarThenPageTypeValueIsForwardedAsIs() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.WEBSITE,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT,
            parameters = promptSubmittedAddressBarParams(pageType = "website"),
        )
    }

    @Test
    fun whenPromptSubmittedThenNotifiesBrowserInteractionsPluginWithTheResolvedSource() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.WEBSITE,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        verify(browserInteractionsPlugin).onAiPromptSubmitted(source = "address_bar_prompt")
    }

    @Test
    fun whenPromptSubmittedFromDuckAiSurfaceThenSessionWideEventNotified() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.DUCK_AI,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.DUCK_AI,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        verify(duckAiSessionCallback).onPromptSubmitted("tab1")
    }

    @Test
    fun whenPromptSubmittedFromAddressBarThenSessionWideEventNotNotified() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.WEBSITE,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        verify(duckAiSessionCallback, never()).onPromptSubmitted(any())
    }

    @Test
    fun whenPromptSubmittedFromContextualChatThenSessionWideEventNotNotified() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        verify(duckAiSessionCallback, never()).onPromptSubmitted(any())
    }

    @Test
    fun whenPromptSubmittedFromAddressBarWithEntryPointThenSourceIsThatEntryPoint() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.NTP,
            addressBarEntryPoint = DuckChatEntryPoint.SYSTEM_SEARCH,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT,
            parameters = promptSubmittedAddressBarParams(pageType = "ntp", source = "system_search"),
        )
    }

    @Test
    fun whenPromptSubmittedFromAddressBarWithNoEntryPointThenSourceIsOmitted() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = null,
            tabId = "tab1",
            pageType = DuckChatPixelPageType.NTP,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT,
            parameters = promptSubmittedAddressBarParams(pageType = "ntp", source = null),
        )
    }

    private fun promptSubmittedAddressBarParams(pageType: String, source: String? = "address_bar_prompt") = buildMap {
        put(DuckChatPixelParameters.SELECTED_TOOL, "none")
        put(DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT, "false")
        put(DuckChatPixelParameters.HAS_FILE_ATTACHMENT, "false")
        put(DuckChatPixelParameters.HAS_PASTED_TEXT, "false")
        put(DuckChatPixelParameters.HAS_TEXT, "true")
        put(DuckChatPixelParameters.SURFACE, "address_bar")
        put(DuckChatPixelParameters.PROMPT_PAGE_TYPE, pageType)
        put(Pixel.PixelParameter.BROWSER_MODE, "regular")
        source?.let { put(DuckChatPixelParameters.ENTRY_SOURCE, it) }
    }

    @Test
    fun whenPromptSubmittedFromAddressBarThenDefaultModeIsIncluded() = runTest {
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.ADDRESS_BAR,
            defaultMode = ToggleSelection.DUCK_AI,
            tabId = null,
            pageType = DuckChatPixelPageType.NTP,
            addressBarEntryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "address_bar",
            DuckChatPixelParameters.DEFAULT_MODE to "duck_ai",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "ntp",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
            DuckChatPixelParameters.ENTRY_SOURCE to "address_bar_prompt",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenPromptSubmittedFromNonAddressBarSurfaceThenDefaultModeIsOmittedEvenIfProvided() = runTest {
        // The Search/Duck.ai toggle only ever shows in the address-bar surface, so default_mode
        // must not leak in from surfaces where no toggle was on screen.
        testee.firePromptSubmitted(
            selectedTool = "none",
            modelId = null,
            reasoningEffort = null,
            hasImageAttachment = false,
            hasFileAttachment = false,
            hasPastedText = false,
            hasText = true,
            surface = DuckChatPixelSurface.CONTEXTUAL_CHAT,
            defaultMode = ToggleSelection.DUCK_AI,
            tabId = null,
            pageType = DuckChatPixelPageType.CONTEXTUAL,
            addressBarEntryPoint = null,
            modelSource = null,
            browserMode = BrowserMode.REGULAR,
        )

        val params = mapOf(
            DuckChatPixelParameters.SELECTED_TOOL to "none",
            DuckChatPixelParameters.HAS_IMAGE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_FILE_ATTACHMENT to "false",
            DuckChatPixelParameters.HAS_PASTED_TEXT to "false",
            DuckChatPixelParameters.HAS_TEXT to "true",
            DuckChatPixelParameters.SURFACE to "contextual_chat",
            DuckChatPixelParameters.PROMPT_PAGE_TYPE to "contextual",
            Pixel.PixelParameter.BROWSER_MODE to "regular",
            DuckChatPixelParameters.ENTRY_SOURCE to "contextual_chat",
        )
        verify(pixel).fire(DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_COUNT, parameters = params)
        verify(pixel).fire(
            DuckChatPixelName.DUCK_CHAT_UNIFIED_INPUT_PROMPT_SUBMITTED_DAILY,
            parameters = params,
            type = Pixel.PixelType.Daily(),
        )
    }

    @Test
    fun whenDuckAiChatHistorySuggestionClickedThenFiresSingleCountPixel() = runTest {
        testee.fireDuckAiChatHistorySuggestionClicked()

        verify(pixel).fire(DuckChatPixelName.AUTOCOMPLETE_DUCKAI_CLICK_CHAT_HISTORY)
    }

    @Test
    fun whenDuckAiSearchDuckDuckGoSuggestionClickedThenFiresSingleCountPixel() = runTest {
        testee.fireDuckAiSearchDuckDuckGoSuggestionClicked()

        verify(pixel).fire(DuckChatPixelName.AUTOCOMPLETE_DUCKAI_CLICK_SEARCH_DUCKDUCKGO)
    }
}
