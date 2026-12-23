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

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.widget.api.HomeScreenWidgetLifecycle
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class SearchBoxWidgetTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val homeScreenWidgetLifecycle: HomeScreenWidgetLifecycle = mock()
    private val pixel: Pixel = mock()
    private val testee = SearchBoxWidget()

    @Before
    fun setUp() {
        testee.searchWidgetLifecycleDelegate = SearchWidgetLifecycleDelegate(
            homeScreenWidgetLifecycle,
            pixel,
            mock(),
            mock(),
            coroutineTestRule.testScope,
        )
        testee.appCoroutineScope = coroutineTestRule.testScope
    }

    @Test
    fun whenFirstWidgetAddedThenReportsLifecycleWithoutPixel() {
        testee.onEnabled(context)

        verify(homeScreenWidgetLifecycle).onWidgetEnabled()
        verifyNoInteractions(pixel)
    }

    @Test
    fun whenLastWidgetRemovedThenReportsLifecycleWithoutPixel() {
        testee.onDisabled(context)

        verify(homeScreenWidgetLifecycle).onWidgetDisabled()
        verifyNoInteractions(pixel)
    }

    @Test
    fun whenWidgetsDeletedThenRendererIsToldWhichIds() {
        val renderer: SearchBoxWidgetRenderer = mock()
        testee.searchBoxWidgetRenderer = renderer

        testee.onDeleted(context, intArrayOf(APP_WIDGET_ID, 9))

        runBlocking { verify(renderer).onWidgetsDeleted(intArrayOf(APP_WIDGET_ID, 9)) }
    }

    @Config(sdk = [30])
    @Test
    fun whenWidgetUpdatedThenRendersWithoutCheckingEligibility() {
        val appWidgetManager: AppWidgetManager = mock()
        val views = RemoteViews(context.packageName, R.layout.search_box_widget_centered)
        testee.searchBoxWidgetRenderer = mock { onBlocking { render(context, APP_WIDGET_ID) } doReturn views }

        testee.onUpdate(context, appWidgetManager, intArrayOf(APP_WIDGET_ID))

        verify(appWidgetManager).updateAppWidget(APP_WIDGET_ID, views)
    }

    private companion object {
        const val APP_WIDGET_ID = 7
    }
}
