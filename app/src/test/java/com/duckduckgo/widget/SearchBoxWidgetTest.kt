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
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_BOX_WIDGET_ADDED
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_BOX_WIDGET_DELETED
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.widget.api.HomeScreenWidgetLifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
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
        testee.searchWidgetLifecycleDelegate = SearchWidgetLifecycleDelegate(homeScreenWidgetLifecycle, pixel)
        testee.appCoroutineScope = coroutineTestRule.testScope
    }

    @Test
    fun whenFirstWidgetAddedThenReportsLifecycleAndFiresAddedPixel() {
        testee.onEnabled(context)

        verify(homeScreenWidgetLifecycle).onWidgetEnabled()
        verify(pixel).fire(SEARCH_BOX_WIDGET_ADDED)
    }

    @Test
    fun whenLastWidgetRemovedThenReportsLifecycleAndFiresDeletedPixel() {
        testee.onDisabled(context)

        verify(homeScreenWidgetLifecycle).onWidgetDisabled()
        verify(pixel).fire(SEARCH_BOX_WIDGET_DELETED)
    }

    @Test
    fun whenSlotIsShortThenPillFillsIt() {
        assertEquals(R.layout.search_box_widget, variantAt(width = 390f, height = 63f))
        assertEquals(R.layout.search_box_widget, variantAt(width = 153f, height = 63f))
    }

    @Test
    fun whenCellIsTallThenPillIsCentred() {
        assertEquals(R.layout.search_box_widget_centered, variantAt(width = 322f, height = 108f))
        assertEquals(R.layout.search_box_widget_centered, variantAt(width = 153f, height = 108f))
    }

    @Test
    fun whenWidthVariesThenLayoutDependsOnHeightOnly() {
        assertEquals(variantAt(width = 110f, height = 63f), variantAt(width = 406f, height = 63f))
        assertEquals(variantAt(width = 110f, height = 108f), variantAt(width = 406f, height = 108f))
    }

    @Config(sdk = [30])
    @Test
    fun whenBelowApi31ThenPillHasFixedHeight() {
        val appWidgetManager: AppWidgetManager = mock()
        testee.searchWidgetConfigurator = mock()

        testee.onUpdate(context, appWidgetManager, intArrayOf(APP_WIDGET_ID))

        val views = argumentCaptor<RemoteViews>()
        verify(appWidgetManager).updateAppWidget(eq(APP_WIDGET_ID), views.capture())
        assertEquals(R.layout.search_box_widget_centered, views.firstValue.layoutId)
    }

    @Config(sdk = [30])
    @Test
    fun whenWidgetUpdatedThenSearchIconHasClickIntent() {
        val appWidgetManager: AppWidgetManager = mock()
        testee.searchWidgetConfigurator = mock()

        testee.onUpdate(context, appWidgetManager, intArrayOf(APP_WIDGET_ID))

        val views = argumentCaptor<RemoteViews>()
        verify(appWidgetManager).updateAppWidget(eq(APP_WIDGET_ID), views.capture())
        assertTrue(views.firstValue.hasActionOn(R.id.searchButton))
    }

    // Mirrors the platform: of the entries that fit the host area, the largest one is used.
    private fun variantAt(
        width: Float,
        height: Float,
    ): Int = SearchBoxWidget.SIZE_VARIANTS
        .filterKeys { it.width <= width && it.height <= height }
        .maxByOrNull { it.key.width * it.key.height }!!
        .value

    // RemoteViews exposes no public way to read back the click wiring, and resources are not inflatable in this module's unit tests.
    private fun RemoteViews.hasActionOn(viewId: Int): Boolean {
        val actions = RemoteViews::class.java.getDeclaredField("mActions").apply { isAccessible = true }.get(this) as? List<*>
        return actions.orEmpty().filterNotNull().any { action ->
            val field = generateSequence<Class<*>>(action.javaClass) { it.superclass }
                .flatMap { it.declaredFields.asSequence() }
                .firstOrNull { it.name == "viewId" }
            field?.apply { isAccessible = true }?.getInt(action) == viewId
        }
    }

    private companion object {
        const val APP_WIDGET_ID = 7
    }
}
