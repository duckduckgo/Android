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

import android.appwidget.AppWidgetProvider
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_AND_FAVORITES_WIDGET_ADDED
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_ONLY_WIDGET_ADDED
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_WIDGET_ADDED
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_WIDGET_DELETED
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.widget.ui.WidgetCapabilities
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.widget.SearchWidgetType.SEARCH
import com.duckduckgo.widget.SearchWidgetType.SEARCH_AND_FAVORITES
import com.duckduckgo.widget.SearchWidgetType.SEARCH_ONLY
import com.duckduckgo.widget.api.HomeScreenWidgetLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class SearchWidgetLifecycleDelegateTest {

    private val homeScreenWidgetLifecycle: HomeScreenWidgetLifecycle = mock()
    private val pixel: Pixel = mock()
    private val widgetCapabilities: WidgetCapabilities = mock()
    private val sharedPreferencesProvider: SharedPreferencesProvider = mock {
        on { getSharedPreferences(any(), any(), any()) } doReturn InMemorySharedPreferences()
    }
    private val testee = SearchWidgetLifecycleDelegate(
        homeScreenWidgetLifecycle,
        pixel,
        widgetCapabilities,
        sharedPreferencesProvider,
        CoroutineScope(UnconfinedTestDispatcher()),
    )

    @Test
    fun whenFirstWidgetOfTypeEnabledThenReportsLifecycleAndFiresAddedPixel() {
        testee.handleOnWidgetEnabled(SEARCH)

        verify(homeScreenWidgetLifecycle).onWidgetEnabled()
        verify(pixel).fire(SEARCH_WIDGET_ADDED)
    }

    @Test
    fun whenWidgetEnabledThenStateIsSavedInlineAndLifecycleIsReportedInBackground() = runTest(StandardTestDispatcher()) {
        val testee = SearchWidgetLifecycleDelegate(homeScreenWidgetLifecycle, pixel, widgetCapabilities, sharedPreferencesProvider, this)

        testee.handleOnWidgetEnabled(SEARCH)

        verify(pixel).fire(SEARCH_WIDGET_ADDED)
        verifyNoInteractions(homeScreenWidgetLifecycle)

        advanceUntilIdle()

        verify(homeScreenWidgetLifecycle).onWidgetEnabled()
    }

    @Test
    fun whenWidgetEnabledAgainAfterRebootThenAddedPixelNotFiredAgain() {
        testee.handleOnWidgetEnabled(SEARCH)
        testee.handleOnWidgetEnabled(SEARCH)

        verify(pixel, times(1)).fire(SEARCH_WIDGET_ADDED)
    }

    @Test
    fun whenWidgetEnabledAgainThenLifecycleIsStillReported() {
        testee.handleOnWidgetEnabled(SEARCH)
        testee.handleOnWidgetEnabled(SEARCH)

        verify(homeScreenWidgetLifecycle, times(2)).onWidgetEnabled()
    }

    @Test
    fun whenWidgetsOfDifferentTypesEnabledThenEachFiresItsAddedPixel() {
        testee.handleOnWidgetEnabled(SEARCH)
        testee.handleOnWidgetEnabled(SEARCH_AND_FAVORITES)
        testee.handleOnWidgetEnabled(SEARCH_ONLY)

        verify(pixel).fire(SEARCH_WIDGET_ADDED)
        verify(pixel).fire(SEARCH_AND_FAVORITES_WIDGET_ADDED)
        verify(pixel).fire(SEARCH_ONLY_WIDGET_ADDED)
    }

    @Test
    fun whenWidgetPredatesSavedStateThenUpdateAndRebootFireNothing() {
        testee.handleOnWidgetUpdated(SEARCH)
        testee.handleOnWidgetEnabled(SEARCH)

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenLastWidgetOfTypeDisabledThenReportsLifecycleAndFiresDeletedPixel() {
        testee.handleOnWidgetEnabled(SEARCH)

        testee.handleOnWidgetDisabled(SEARCH, DARK)

        verify(homeScreenWidgetLifecycle).onWidgetDisabled()
        verify(pixel).fire(SEARCH_WIDGET_DELETED)
    }

    @Test
    fun whenWidgetPredatesSavedStateThenRemovingItFiresDeletedPixel() {
        testee.handleOnWidgetDisabled(SEARCH, DARK)

        verify(pixel).fire(SEARCH_WIDGET_DELETED)
    }

    @Test
    fun whenLightAndDarkWidgetsPlacedThenOnlyRemovingBothFiresDeletedPixel() {
        testee.handleOnWidgetEnabled(SEARCH)
        testee.handleOnWidgetEnabled(SEARCH)
        givenPlaced(LIGHT)
        testee.handleOnWidgetDisabled(SEARCH, DARK)
        verify(pixel, times(0)).fire(SEARCH_WIDGET_DELETED)

        givenPlaced()
        testee.handleOnWidgetDisabled(SEARCH, LIGHT)

        verify(pixel, times(1)).fire(SEARCH_WIDGET_ADDED)
        verify(pixel, times(1)).fire(SEARCH_WIDGET_DELETED)
    }

    @Test
    fun whenLastWidgetReplacedAndDisabledArrivesFirstThenDeletedAndAddedPixelsFireOnce() {
        testee.handleOnWidgetEnabled(SEARCH)
        clearInvocations(pixel)
        givenPlaced(DARK)

        testee.handleOnWidgetDisabled(SEARCH, DARK)
        testee.handleOnWidgetEnabled(SEARCH)

        verify(pixel, times(1)).fire(SEARCH_WIDGET_DELETED)
        verify(pixel, times(1)).fire(SEARCH_WIDGET_ADDED)
    }

    @Test
    fun whenLastWidgetReplacedAndEnabledArrivesFirstThenDeletedAndAddedPixelsFireOnce() {
        testee.handleOnWidgetEnabled(SEARCH)
        clearInvocations(pixel)
        givenPlaced(DARK)

        testee.handleOnWidgetEnabled(SEARCH)
        testee.handleOnWidgetDisabled(SEARCH, DARK)

        verify(pixel, times(1)).fire(SEARCH_WIDGET_DELETED)
        verify(pixel, times(1)).fire(SEARCH_WIDGET_ADDED)
    }

    @Test
    fun whenLastWidgetWasReplacedThenRebootFiresNothing() {
        testee.handleOnWidgetEnabled(SEARCH)
        givenPlaced(DARK)
        testee.handleOnWidgetEnabled(SEARCH)
        testee.handleOnWidgetDisabled(SEARCH, DARK)
        clearInvocations(pixel)

        testee.handleOnWidgetEnabled(SEARCH)

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenLightAndDarkWidgetsRemovedTogetherThenDeletedPixelFiresOnce() {
        testee.handleOnWidgetEnabled(SEARCH)

        testee.handleOnWidgetDisabled(SEARCH, DARK)
        testee.handleOnWidgetDisabled(SEARCH, LIGHT)

        verify(pixel, times(1)).fire(SEARCH_WIDGET_DELETED)
    }

    @Test
    fun whenWidgetAddedAgainAfterRemovalThenAddedPixelFiresAgain() {
        testee.handleOnWidgetEnabled(SEARCH)
        testee.handleOnWidgetDisabled(SEARCH, DARK)
        testee.handleOnWidgetEnabled(SEARCH)

        verify(pixel, times(2)).fire(SEARCH_WIDGET_ADDED)
    }

    @Test
    fun whenLateUpdateArrivesAfterRemovalThenNextAddStillFiresAddedPixel() {
        testee.handleOnWidgetEnabled(SEARCH)
        testee.handleOnWidgetDisabled(SEARCH, DARK)
        testee.handleOnWidgetUpdated(SEARCH)
        testee.handleOnWidgetEnabled(SEARCH)

        verify(pixel, times(2)).fire(SEARCH_WIDGET_ADDED)
    }

    private fun givenPlaced(vararg placed: Class<out AppWidgetProvider>) {
        whenever(widgetCapabilities.hasInstalledWidgets(any())).thenAnswer { call ->
            call.getArgument<List<Class<out AppWidgetProvider>>>(0).any { it in placed }
        }
    }

    private companion object {
        val DARK = SearchWidget::class.java
        val LIGHT = SearchWidgetLight::class.java
    }
}
