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

package com.duckduckgo.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.accessibility.AccessibilityScreens
import com.duckduckgo.app.browser.R
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.voice.api.VoiceSearchAvailability
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class SearchWidgetConfiguratorTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val voiceSearchAvailability: VoiceSearchAvailability = mock()
    private val duckChat: DuckChat = mock()
    private val addressBarToggle: Toggle = mock()
    private val appBrandDesignUpdateToggles: AppBrandDesignUpdateToggles = mock {
        on { addressBar() } doReturn addressBarToggle
    }
    private val remoteViews: RemoteViews = mock()
    private val settingsIntent = Intent("test.OPEN_ACCESSIBILITY")
    private val globalActivityStarter: GlobalActivityStarter = mock {
        on { startIntent(any(), any<AccessibilityScreens.HighlightedItem>()) } doReturn settingsIntent
    }

    private val testee = SearchWidgetConfigurator(
        voiceSearchAvailability,
        duckChat,
        coroutineTestRule.testDispatcherProvider,
        appBrandDesignUpdateToggles,
        globalActivityStarter,
    )

    @Test
    fun whenSearchBoxAndDuckAiEnabledAndOpenedBeforeThenDuckAiShown() = runTest {
        givenDuckAi(enabled = true, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.duckAi, View.VISIBLE)
    }

    @Test
    fun whenSearchBoxAndDuckAiNeverOpenedThenDuckAiHidden() = runTest {
        givenDuckAi(enabled = true, openedBefore = false)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.duckAi, View.GONE)
    }

    @Test
    fun whenSearchBoxAndDuckAiDisabledThenDuckAiHidden() = runTest {
        givenDuckAi(enabled = false, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.duckAi, View.GONE)
    }

    @Test
    fun whenSearchOnlyThenDuckAiHiddenEvenIfEnabled() = runTest {
        givenDuckAi(enabled = true, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_ONLY, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.duckAi, View.GONE)
    }

    @Test
    fun whenSearchOrSearchAndFavoritesThenDuckAiShownIfEnabled() = runTest {
        givenDuckAi(enabled = true, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH, WidgetTheme.DARK)
        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_AND_FAVORITES, WidgetTheme.DARK)

        verify(remoteViews, times(2)).setViewVisibility(R.id.duckAi, View.VISIBLE)
    }

    @Test
    fun whenSearchBoxAndVoiceSearchUnavailableThenVoiceSearchHiddenAndNotClickable() = runTest {
        whenever(voiceSearchAvailability.isVoiceSearchAvailable).thenReturn(false)
        givenDuckAi(enabled = true, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.voiceSearch, View.GONE)
        verify(remoteViews, never()).setOnClickPendingIntent(eq(R.id.voiceSearch), anyOrNull())
    }

    @Test
    fun whenSearchBoxAndVoiceSearchAvailableThenVoiceSearchShownAndClickable() = runTest {
        whenever(voiceSearchAvailability.isVoiceSearchAvailable).thenReturn(true)
        givenDuckAi(enabled = false, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.voiceSearch, View.VISIBLE)
        verify(remoteViews).setViewVisibility(R.id.duckAi, View.GONE)
        verify(remoteViews).setViewVisibility(R.id.separator, View.GONE)
        verify(remoteViews).setOnClickPendingIntent(eq(R.id.voiceSearch), any())
    }

    @Test
    fun whenSearchBoxAndVoiceSearchAndDuckAiEnabledThenBothAndSeparatorShown() = runTest {
        whenever(voiceSearchAvailability.isVoiceSearchAvailable).thenReturn(true)
        givenDuckAi(enabled = true, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.duckAi, View.VISIBLE)
        verify(remoteViews).setViewVisibility(R.id.separator, View.VISIBLE)
        verify(remoteViews).setViewVisibility(R.id.voiceSearch, View.VISIBLE)
    }

    @Test
    fun whenSearchWidgetAndVoiceSearchUnavailableThenVoiceSearchHidden() = runTest {
        whenever(voiceSearchAvailability.isVoiceSearchAvailable).thenReturn(false)
        givenDuckAi(enabled = false, openedBefore = false)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.voiceSearch, View.GONE)
        verify(remoteViews, never()).setOnClickPendingIntent(eq(R.id.voiceSearch), anyOrNull())
    }

    @Test
    fun whenSearchBoxThenBackgroundIsLeftToLayoutResources() = runTest {
        givenDuckAi(enabled = true, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews, never()).setInt(any(), eq("setBackgroundResource"), any())
    }

    @Test
    fun whenExistingVariantsThenBackgroundSetOnTheirContainer() = runTest {
        givenDuckAi(enabled = true, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH, WidgetTheme.DARK)
        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_ONLY, WidgetTheme.SYSTEM_DEFAULT)
        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_AND_FAVORITES, WidgetTheme.LIGHT)

        verify(remoteViews).setInt(R.id.widgetContainer, "setBackgroundResource", R.drawable.search_widget_background_dark)
        verify(remoteViews).setInt(R.id.widgetContainer, "setBackgroundResource", R.drawable.search_widget_background_daynight)
        verify(remoteViews).setInt(R.id.widgetSearchBarContainer, "setBackgroundResource", R.drawable.search_widget_background_light)
    }

    @Test
    fun whenVoiceSearchAvailableThenEachVariantUsesItsOwnVoiceRequestCode() = runTest {
        whenever(voiceSearchAvailability.isVoiceSearchAvailable).thenReturn(true)
        givenDuckAi(enabled = false, openedBefore = false)

        val requestCodes = SearchWidgetVariant.values().associateWith { variant ->
            val views: RemoteViews = mock()
            testee.populateRemoteViews(context, views, variant, WidgetTheme.SYSTEM_DEFAULT)
            val captor = argumentCaptor<PendingIntent>()
            verify(views).setOnClickPendingIntent(eq(R.id.voiceSearch), captor.capture())
            shadowOf(captor.firstValue).requestCode
        }

        assertEquals(
            mapOf(
                SearchWidgetVariant.SEARCH to 1531,
                SearchWidgetVariant.SEARCH_ONLY to 1551,
                SearchWidgetVariant.SEARCH_AND_FAVORITES to 1541,
                SearchWidgetVariant.SEARCH_BOX to 1571,
            ),
            requestCodes,
        )
    }

    @Test
    fun whenSearchBoxAndVoiceSearchSupportedButNotEnabledThenMicShownAndOpensAccessibilityVoiceSetting() = runTest {
        givenVoiceSearch(available = false, supported = true)
        givenDuckAi(enabled = false, openedBefore = false)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.voiceSearch, View.VISIBLE)
        verify(remoteViews).setViewVisibility(R.id.search, View.GONE)
        verify(globalActivityStarter).startIntent(context, AccessibilityScreens.HighlightedItem("voiceSearch"))
        val captor = argumentCaptor<PendingIntent>()
        verify(remoteViews).setOnClickPendingIntent(eq(R.id.voiceSearch), captor.capture())
        assertSame(settingsIntent, shadowOf(captor.firstValue).savedIntent)
        assertEquals(1581, shadowOf(captor.firstValue).requestCode)
    }

    @Test
    fun whenSearchBoxAndVoiceSearchSupportedButNotEnabledAndDuckAiEnabledThenSeparatorShown() = runTest {
        givenVoiceSearch(available = false, supported = true)
        givenDuckAi(enabled = true, openedBefore = true)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.voiceSearch, View.VISIBLE)
        verify(remoteViews).setViewVisibility(R.id.separator, View.VISIBLE)
    }

    @Test
    fun whenSearchBoxAndVoiceSearchUnsupportedThenMicHidden() = runTest {
        givenVoiceSearch(available = false, supported = false)
        givenDuckAi(enabled = false, openedBefore = false)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.voiceSearch, View.GONE)
        verify(remoteViews).setViewVisibility(R.id.search, View.VISIBLE)
        verify(remoteViews, never()).setOnClickPendingIntent(eq(R.id.voiceSearch), anyOrNull())
    }

    @Test
    fun whenSearchBoxAndVoiceSearchAvailableThenMicStartsVoiceSearchAndNeverOpensSettings() = runTest {
        givenVoiceSearch(available = true, supported = true)
        givenDuckAi(enabled = false, openedBefore = false)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        val captor = argumentCaptor<PendingIntent>()
        verify(remoteViews).setOnClickPendingIntent(eq(R.id.voiceSearch), captor.capture())
        assertEquals(1571, shadowOf(captor.firstValue).requestCode)
        verify(globalActivityStarter, never()).startIntent(any(), any<AccessibilityScreens.HighlightedItem>())
    }

    @Test
    fun whenOtherVariantsAndVoiceSearchSupportedButNotEnabledThenMicHidden() = runTest {
        givenVoiceSearch(available = false, supported = true)
        givenDuckAi(enabled = false, openedBefore = false)

        listOf(SearchWidgetVariant.SEARCH, SearchWidgetVariant.SEARCH_ONLY, SearchWidgetVariant.SEARCH_AND_FAVORITES).forEach { variant ->
            val views: RemoteViews = mock()
            testee.populateRemoteViews(context, views, variant, WidgetTheme.SYSTEM_DEFAULT)

            verify(views).setViewVisibility(R.id.voiceSearch, View.GONE)
            verify(views, never()).setOnClickPendingIntent(eq(R.id.voiceSearch), anyOrNull())
        }
    }

    @Test
    fun whenSearchBoxAndSettingsIntentUnavailableThenMicHidden() = runTest {
        givenVoiceSearch(available = false, supported = true)
        givenDuckAi(enabled = false, openedBefore = false)
        whenever(globalActivityStarter.startIntent(any(), any<AccessibilityScreens.HighlightedItem>())).thenReturn(null)

        testee.populateRemoteViews(context, remoteViews, SearchWidgetVariant.SEARCH_BOX, WidgetTheme.SYSTEM_DEFAULT)

        verify(remoteViews).setViewVisibility(R.id.voiceSearch, View.GONE)
        verify(remoteViews).setViewVisibility(R.id.search, View.VISIBLE)
        verify(remoteViews, never()).setOnClickPendingIntent(eq(R.id.voiceSearch), anyOrNull())
    }

    private fun givenVoiceSearch(
        available: Boolean,
        supported: Boolean,
    ) {
        whenever(voiceSearchAvailability.isVoiceSearchAvailable).thenReturn(available)
        whenever(voiceSearchAvailability.isVoiceSearchSupported).thenReturn(supported)
    }

    private suspend fun givenDuckAi(
        enabled: Boolean,
        openedBefore: Boolean,
    ) {
        whenever(duckChat.isEnabled()).thenReturn(enabled)
        whenever(duckChat.wasOpenedBefore()).thenReturn(openedBefore)
    }
}
