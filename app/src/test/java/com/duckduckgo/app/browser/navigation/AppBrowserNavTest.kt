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

package com.duckduckgo.app.browser.navigation

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.browser.BrowserActivity
import com.duckduckgo.app.browser.mode.DuckAiWidget
import com.duckduckgo.app.browser.mode.InAppNavigation
import com.duckduckgo.app.browser.mode.SelectedTextSearch
import com.duckduckgo.app.pixels.toPixelLaunchSourceValue
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.DuckChatLaunchOrigin
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class AppBrowserNavTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val regularTabs: TabRepository = mock()
    private val fireTabs: TabRepository = mock()
    private val tabRepositories: BrowserModeDataProvider<TabRepository> = mock {
        on { forMode(BrowserMode.REGULAR) } doReturn regularTabs
        on { forMode(BrowserMode.FIRE) } doReturn fireTabs
    }
    private val testee = AppBrowserNav(tabRepositories)

    @Test
    fun whenOpenExistingTabForATabInAModeThenIntentCarriesTabUrlAndMode() = runTest {
        whenever(fireTabs.getTab("tab-123")).thenReturn(TabEntity(tabId = "tab-123", url = "https://example.com"))

        val intent = testee.openExistingTab(context, "tab-123")

        assertEquals("tab-123", intent.getStringExtra(BrowserActivity.OPEN_EXISTING_TAB_ID_EXTRA))
        assertEquals("https://example.com", intent.getStringExtra(BrowserActivity.OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA))
        assertEquals(BrowserMode.FIRE.name, intent.getStringExtra(BrowserActivity.LAUNCH_TARGET_MODE))
    }

    @Test
    fun whenOpenExistingTabForATabWithNoUrlThenIntentCarriesModeButNoFallbackUrl() = runTest {
        whenever(fireTabs.getTab("tab-123")).thenReturn(TabEntity(tabId = "tab-123", url = null))

        val intent = testee.openExistingTab(context, "tab-123")

        assertEquals("tab-123", intent.getStringExtra(BrowserActivity.OPEN_EXISTING_TAB_ID_EXTRA))
        assertNull(intent.getStringExtra(BrowserActivity.OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA))
        assertEquals(BrowserMode.FIRE.name, intent.getStringExtra(BrowserActivity.LAUNCH_TARGET_MODE))
    }

    @Test
    fun whenOpenExistingTabForATabWithABlankUrlThenIntentCarriesNoFallbackUrl() = runTest {
        whenever(regularTabs.getTab("tab-123")).thenReturn(TabEntity(tabId = "tab-123", url = ""))

        val intent = testee.openExistingTab(context, "tab-123")

        assertNull(intent.getStringExtra(BrowserActivity.OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA))
    }

    @Test
    fun whenOpenExistingTabForAMissingTabThenIntentOnlyBringsTheBrowserForward() = runTest {
        val intent = testee.openExistingTab(context, "tab-123")

        assertNull(intent.getStringExtra(BrowserActivity.OPEN_EXISTING_TAB_ID_EXTRA))
        assertNull(intent.getStringExtra(BrowserActivity.OPEN_EXISTING_TAB_FALLBACK_URL_EXTRA))
        assertNull(intent.getStringExtra(BrowserActivity.LAUNCH_TARGET_MODE))
        assertNull(intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun whenOpenInNewTabWithSourceTabIdThenIntentCarriesSourceTab() {
        val intent = testee.openInNewTab(context, "https://example.com", sourceTabId = "tab-123")

        assertEquals("tab-123", intent.getStringExtra(BrowserActivity.SOURCE_TAB_ID_EXTRA))
    }

    @Test
    fun whenOpenInNewTabWithoutSourceTabIdThenIntentHasNoSourceTab() {
        val intent = testee.openInNewTab(context, "https://example.com")

        assertNull(intent.getStringExtra(BrowserActivity.SOURCE_TAB_ID_EXTRA))
    }

    @Test
    fun whenOpenInNewTabWithModeThenIntentCarriesTargetMode() {
        val intent = testee.openInNewTab(context, "https://example.com", mode = BrowserMode.FIRE)

        assertEquals(BrowserMode.FIRE.name, intent.getStringExtra(BrowserActivity.LAUNCH_TARGET_MODE))
    }

    @Test
    fun whenOpenInNewTabWithoutModeThenIntentHasNoTargetMode() {
        val intent = testee.openInNewTab(context, "https://example.com")

        assertNull(intent.getStringExtra(BrowserActivity.LAUNCH_TARGET_MODE))
    }

    @Test
    fun whenOpenDuckChatWithSharedFilesThenAllUrisInClipDataWithReadGrant() {
        val first = Uri.parse("content://test/1")
        val second = Uri.parse("content://test/2")

        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.SharedFiles(listOf(first, second)))

        val clipData = intent.clipData!!
        assertEquals(listOf(first, second), (0 until clipData.itemCount).map { clipData.getItemAt(it).uri })
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test
    fun whenOpenDuckChatWithSharedFilesThenLaunchSourceIsSelectedTextSearch() {
        val intent = testee.openDuckChat(
            context,
            duckChatUrl = DUCK_AI_URL,
            launch = DuckChatLaunch.SharedFiles(listOf(Uri.parse("content://test/1"))),
        )

        assertEquals(SelectedTextSearch.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
    }

    @Test
    fun whenOpenDuckChatWithImageGenerationThenIntentForcesImageGeneration() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.ImageGeneration())

        assertTrue(intent.getBooleanExtra("OPEN_DUCK_CHAT_EXTRA", false))
        assertEquals(DUCK_AI_URL, intent.getStringExtra("DUCK_CHAT_URL"))
        assertTrue(intent.getBooleanExtra("DUCK_CHAT_FORCE_IMAGE_GENERATION", false))
        assertEquals("IMAGE_GENERATION", intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
    }

    @Test
    fun whenOpenDuckChatWithOverrideModelThenIntentCarriesIt() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.Open(overrideModelId = "plus1"))

        assertEquals("plus1", intent.getStringExtra("DUCK_CHAT_OVERRIDE_MODEL_ID"))
        assertNull(intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
    }

    @Test
    fun whenOpenDuckChatWithCameraCaptureThenIntentCarriesCameraCaptureAndDoesNotForceImageGeneration() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.CameraCapture())

        assertEquals("CAMERA_CAPTURE", intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
        assertFalse(intent.getBooleanExtra("DUCK_CHAT_FORCE_IMAGE_GENERATION", false))
        assertFalse(intent.getBooleanExtra("DUCK_CHAT_CONTEXTUAL_EXTRA", false))
    }

    @Test
    fun whenOpenDuckChatWithVoiceFromWidgetThenIntentIsVoiceLaunchWithoutUrl() {
        val intent = testee.openDuckChat(context, launch = DuckChatLaunch.Voice(DuckChatLaunchOrigin.HOME_SCREEN_WIDGET))

        assertTrue(intent.getBooleanExtra("OPEN_DUCK_CHAT_EXTRA", false))
        assertTrue(intent.getBooleanExtra("DUCK_CHAT_VOICE", false))
        assertNull(intent.getStringExtra("DUCK_CHAT_URL"))
        assertNull(intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
        assertTrue(intent.getBooleanExtra(BrowserActivity.LAUNCH_REQUIRES_REGULAR_MODE, false))
        assertEquals(DuckAiWidget.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
        assertEquals("WIDGET_DUCK_AI", intent.getStringExtra(DUCK_CHAT_ENTRY_POINT_EXTRA))
    }

    @Test
    fun whenOpenDuckChatWithOpenThenIntentIsNotVoice() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.Open())

        assertFalse(intent.getBooleanExtra("DUCK_CHAT_VOICE", false))
    }

    @Test
    fun whenOpenDuckChatWithOpenThenIntentIsPlainDuckChatLaunch() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.Open())

        assertTrue(intent.getBooleanExtra("OPEN_DUCK_CHAT_EXTRA", false))
        assertNull(intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
        assertFalse(intent.getBooleanExtra("DUCK_CHAT_FORCE_IMAGE_GENERATION", false))
        assertFalse(intent.getBooleanExtra("DUCK_CHAT_CONTEXTUAL_EXTRA", false))
        assertNull(intent.getStringExtra("DUCK_CHAT_TEXT_SELECTION_EXTRA"))
        assertFalse(intent.getBooleanExtra(BrowserActivity.OPEN_DUCK_CHAT_HISTORY, false))
    }

    @Test
    fun whenOpenDuckChatWithoutUrlThenIntentHasNoUrl() {
        val intent = testee.openDuckChat(context)

        assertTrue(intent.getBooleanExtra("OPEN_DUCK_CHAT_EXTRA", false))
        assertNull(intent.getStringExtra("DUCK_CHAT_URL"))
    }

    @Test
    fun whenOpenDuckChatFromHomeScreenWidgetThenIntentRequiresRegularModeAndReportsWidgetEntryPoint() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.Open(DuckChatLaunchOrigin.HOME_SCREEN_WIDGET))

        assertTrue(intent.getBooleanExtra(BrowserActivity.LAUNCH_REQUIRES_REGULAR_MODE, false))
        assertEquals(DuckAiWidget.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
        assertEquals("WIDGET_DUCK_AI", intent.getStringExtra(DUCK_CHAT_ENTRY_POINT_EXTRA))
        assertNull(intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
    }

    @Test
    fun whenOpenDuckChatFromHomeScreenWidgetWithCameraCaptureThenIntentCarriesBoth() {
        val intent = testee.openDuckChat(
            context,
            duckChatUrl = DUCK_AI_URL,
            launch = DuckChatLaunch.CameraCapture(DuckChatLaunchOrigin.HOME_SCREEN_WIDGET),
        )

        assertTrue(intent.getBooleanExtra(BrowserActivity.LAUNCH_REQUIRES_REGULAR_MODE, false))
        assertEquals("CAMERA_CAPTURE", intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
        assertEquals("WIDGET_DUCK_AI", intent.getStringExtra(DUCK_CHAT_ENTRY_POINT_EXTRA))
    }

    @Test
    fun whenOpenDuckChatFromHomeScreenWidgetWithImageGenerationThenIntentCarriesBoth() {
        val intent = testee.openDuckChat(
            context,
            duckChatUrl = DUCK_AI_URL,
            launch = DuckChatLaunch.ImageGeneration(DuckChatLaunchOrigin.HOME_SCREEN_WIDGET),
        )

        assertTrue(intent.getBooleanExtra(BrowserActivity.LAUNCH_REQUIRES_REGULAR_MODE, false))
        assertTrue(intent.getBooleanExtra("DUCK_CHAT_FORCE_IMAGE_GENERATION", false))
        assertEquals("IMAGE_GENERATION", intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
        assertEquals("WIDGET_DUCK_AI", intent.getStringExtra(DUCK_CHAT_ENTRY_POINT_EXTRA))
    }

    @Test
    fun whenOpenDuckChatFromInAppThenIntentDoesNotRequireRegularModeAndReportsNoEntryPoint() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.Open(DuckChatLaunchOrigin.IN_APP))

        assertFalse(intent.getBooleanExtra(BrowserActivity.LAUNCH_REQUIRES_REGULAR_MODE, true))
        assertEquals(InAppNavigation.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
        assertNull(intent.getStringExtra(DUCK_CHAT_ENTRY_POINT_EXTRA))
    }

    @Test
    fun whenOpenDuckChatWithChatHistoryFromHomeScreenWidgetThenIntentOpensHistoryInRegularModeWithoutDuckChat() {
        val intent = testee.openDuckChat(context, launch = DuckChatLaunch.ChatHistory(DuckChatLaunchOrigin.HOME_SCREEN_WIDGET))

        assertTrue(intent.getBooleanExtra(BrowserActivity.OPEN_DUCK_CHAT_HISTORY, false))
        assertFalse(intent.getBooleanExtra("OPEN_DUCK_CHAT_EXTRA", false))
        assertFalse(intent.getBooleanExtra("DUCK_CHAT_CONTEXTUAL_EXTRA", false))
        assertFalse(intent.getBooleanExtra("DUCK_CHAT_FORCE_IMAGE_GENERATION", false))
        assertNull(intent.getStringExtra(NATIVE_INPUT_LAUNCH_ACTION_EXTRA))
        assertTrue(intent.getBooleanExtra(BrowserActivity.LAUNCH_REQUIRES_REGULAR_MODE, false))
        assertEquals(DuckAiWidget.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
    }

    @Test
    fun whenOpenDuckChatWithChatHistoryFromInAppThenIntentDoesNotRequireRegularMode() {
        val intent = testee.openDuckChat(context, launch = DuckChatLaunch.ChatHistory(DuckChatLaunchOrigin.IN_APP))

        assertTrue(intent.getBooleanExtra(BrowserActivity.OPEN_DUCK_CHAT_HISTORY, false))
        assertFalse(intent.getBooleanExtra(BrowserActivity.LAUNCH_REQUIRES_REGULAR_MODE, true))
    }

    @Test
    fun whenOpenDuckChatWithContextualChatThenIntentCarriesContextualFlagAndSelection() {
        val intent = testee.openDuckChat(
            context,
            duckChatUrl = DUCK_AI_URL,
            launch = DuckChatLaunch.ContextualChat("selected"),
        )

        assertTrue(intent.getBooleanExtra("DUCK_CHAT_CONTEXTUAL_EXTRA", false))
        assertEquals("selected", intent.getStringExtra("DUCK_CHAT_TEXT_SELECTION_EXTRA"))
        assertFalse(intent.getBooleanExtra("DUCK_CHAT_FORCE_IMAGE_GENERATION", false))
        assertEquals(InAppNavigation.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
    }

    @Test
    fun whenOpenDuckChatWithContextualChatWithoutSelectionThenIntentHasNoSelection() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.ContextualChat(null))

        assertTrue(intent.getBooleanExtra("DUCK_CHAT_CONTEXTUAL_EXTRA", false))
        assertNull(intent.getStringExtra("DUCK_CHAT_TEXT_SELECTION_EXTRA"))
        assertEquals(InAppNavigation.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
    }

    @Test
    fun whenOpenDuckChatWithTextSelectionThenIntentIsNotContextualAndCarriesSelectionFromSelectedTextSource() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.TextSelection("selected"))

        assertFalse(intent.getBooleanExtra("DUCK_CHAT_CONTEXTUAL_EXTRA", false))
        assertEquals("selected", intent.getStringExtra("DUCK_CHAT_TEXT_SELECTION_EXTRA"))
        assertEquals(SelectedTextSearch.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
    }

    @Test
    fun whenOpenDuckChatWithAttachmentsThenIntentCarriesTheTokenAndNoOverrideModel() {
        val intent = testee.openDuckChat(context, launch = DuckChatLaunch.Attachments("token"))

        assertTrue(intent.getBooleanExtra("OPEN_DUCK_CHAT_EXTRA", false))
        assertEquals("token", intent.getStringExtra("DUCK_CHAT_ATTACHMENTS_TOKEN"))
        assertNull(intent.getStringExtra("DUCK_CHAT_OVERRIDE_MODEL_ID"))
    }

    @Test
    fun whenOpenDuckChatWithAttachmentsThenLaunchIsInAppAndKeepsTheCurrentBrowserMode() {
        val intent = testee.openDuckChat(context, launch = DuckChatLaunch.Attachments("token"))

        assertFalse(intent.getBooleanExtra(BrowserActivity.LAUNCH_REQUIRES_REGULAR_MODE, true))
        assertEquals(InAppNavigation.toPixelLaunchSourceValue(), intent.getStringExtra(BrowserActivity.LAUNCH_SOURCE_PIXEL_VALUE))
        assertNull(intent.getStringExtra(DUCK_CHAT_ENTRY_POINT_EXTRA))
    }

    @Test
    fun whenOpenDuckChatWithoutAttachmentsThenIntentHasNoToken() {
        val intent = testee.openDuckChat(context, duckChatUrl = DUCK_AI_URL, launch = DuckChatLaunch.Open())

        assertNull(intent.getStringExtra("DUCK_CHAT_ATTACHMENTS_TOKEN"))
    }

    private companion object {
        const val DUCK_AI_URL = "https://duck.ai/"
        const val NATIVE_INPUT_LAUNCH_ACTION_EXTRA = "NATIVE_INPUT_LAUNCH_ACTION_EXTRA"
        const val DUCK_CHAT_ENTRY_POINT_EXTRA = "DUCK_CHAT_ENTRY_POINT_EXTRA"
    }
}
