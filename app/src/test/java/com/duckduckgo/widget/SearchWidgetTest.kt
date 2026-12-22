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
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Bundle
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_BOX_WIDGET_ADDED
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_BOX_WIDGET_DELETED
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_WIDGET_ADDED
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.feature.toggles.api.Toggle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config

@Config(sdk = [30])
@RunWith(AndroidJUnit4::class)
class SearchWidgetTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val toggle: Toggle = mock()
    private val feature: SearchBoxWidgetFeature = mock { on { self() } doReturn toggle }
    private val appWidgetManager: AppWidgetManager = mock()
    private val configurator: SearchWidgetConfigurator = mock()
    private val pixel: Pixel = mock()
    private val sharedPreferencesProvider: SharedPreferencesProvider = mock {
        on { getSharedPreferences(any(), any(), any()) } doReturn InMemorySharedPreferences()
    }
    private val testee = SearchWidget()

    @Before
    fun setUp() {
        testee.searchWidgetConfigurator = configurator
        testee.searchBoxWidgetRenderer = RealSearchBoxWidgetRenderer(
            configurator,
            feature,
            coroutineTestRule.testDispatcherProvider,
            pixel,
            sharedPreferencesProvider,
        )
        testee.searchWidgetLifecycleDelegate = SearchWidgetLifecycleDelegate(
            mock(),
            pixel,
            mock(),
            sharedPreferencesProvider,
            coroutineTestRule.testScope,
        )
        testee.appCoroutineScope = coroutineTestRule.testScope
    }

    @Test
    fun whenSearchBoxHostAndFlagOnThenRendersSearchBoxDesign() {
        val views = render(hostCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX, flagEnabled = true)

        assertEquals(R.layout.search_box_widget_centered, views.layoutId)
        assertTrue(views.hasActionOn(R.id.searchButton))
    }

    @Test
    fun whenHomeScreenHostAndFlagOnThenRendersClassicDesign() {
        val views = render(hostCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, flagEnabled = true)

        assertEquals(R.layout.search_widget_dark, views.layoutId)
    }

    @Test
    fun whenSearchBoxHostAndFlagOffThenRendersClassicDesign() {
        val views = render(hostCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX, flagEnabled = false)

        assertEquals(R.layout.search_widget_dark, views.layoutId)
    }

    @Test
    fun whenLightVariantInSearchBoxHostAndFlagOnThenRendersSearchBoxDesign() {
        val views = render(
            hostCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX,
            flagEnabled = true,
            widget = SearchWidgetLight().apply { copyDependenciesFrom(testee) },
        )

        assertEquals(R.layout.search_box_widget_centered, views.layoutId)
    }

    @Test
    fun whenLightVariantOnHomeScreenAndFlagOnThenRendersClassicLightDesign() {
        val views = render(
            hostCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
            flagEnabled = true,
            widget = SearchWidgetLight().apply { copyDependenciesFrom(testee) },
        )

        assertEquals(R.layout.search_widget_light, views.layoutId)
    }

    @Test
    fun whenHostCategoryIsMissingAndFlagOnThenRendersClassicDesign() {
        whenever(toggle.isEnabled()).thenReturn(true)
        whenever(appWidgetManager.getAppWidgetOptions(APP_WIDGET_ID)).thenReturn(Bundle())

        testee.onUpdate(context, appWidgetManager, intArrayOf(APP_WIDGET_ID))

        val views = argumentCaptor<RemoteViews>()
        verify(appWidgetManager).updateAppWidget(eq(APP_WIDGET_ID), views.capture())
        assertEquals(R.layout.search_widget_dark, views.firstValue.layoutId)
    }

    @Test
    fun whenHostOptionsChangeToSearchBoxThenWidgetIsRendered() {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX, flagEnabled = true)

        testee.onAppWidgetOptionsChanged(context, appWidgetManager, APP_WIDGET_ID, Bundle())

        val views = argumentCaptor<RemoteViews>()
        verify(appWidgetManager).updateAppWidget(eq(APP_WIDGET_ID), views.capture())
        assertEquals(R.layout.search_box_widget_centered, views.firstValue.layoutId)
    }

    @Test
    fun whenDockedWidgetDeletedThenDeletedPixelFiresOnce() {
        render(hostCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX, flagEnabled = true)

        testee.onDeleted(context, intArrayOf(APP_WIDGET_ID))

        verify(pixel).fire(SEARCH_BOX_WIDGET_ADDED)
        verify(pixel).fire(SEARCH_BOX_WIDGET_DELETED)
    }

    @Test
    fun whenHomeScreenWidgetDeletedThenNoSearchBoxPixelFires() {
        render(hostCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, flagEnabled = true)

        testee.onDeleted(context, intArrayOf(APP_WIDGET_ID))

        verify(pixel, never()).fire(SEARCH_BOX_WIDGET_ADDED)
        verify(pixel, never()).fire(SEARCH_BOX_WIDGET_DELETED)
    }

    @Test
    fun whenEnabledAndUpdatedInOneBroadcastThenAddedPixelFiresOnce() {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, flagEnabled = false)

        testee.onEnabled(context)
        testee.onUpdate(context, appWidgetManager, intArrayOf(APP_WIDGET_ID))

        verify(pixel).fire(SEARCH_WIDGET_ADDED)
    }

    @Test
    fun whenUpdatedBeforeAnyStateIsSavedThenLaterEnableFiresNoAddedPixel() {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, flagEnabled = false)

        testee.onUpdate(context, appWidgetManager, intArrayOf(APP_WIDGET_ID))
        testee.onEnabled(context)

        verify(pixel, never()).fire(SEARCH_WIDGET_ADDED)
    }

    private fun render(
        hostCategory: Int,
        flagEnabled: Boolean,
        widget: SearchWidget = testee,
    ): RemoteViews {
        givenHost(hostCategory, flagEnabled)

        widget.onUpdate(context, appWidgetManager, intArrayOf(APP_WIDGET_ID))

        val views = argumentCaptor<RemoteViews>()
        verify(appWidgetManager).updateAppWidget(eq(APP_WIDGET_ID), views.capture())
        return views.firstValue
    }

    private fun givenHost(
        hostCategory: Int,
        flagEnabled: Boolean,
    ) {
        whenever(toggle.isEnabled()).thenReturn(flagEnabled)
        val options = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, hostCategory) }
        whenever(appWidgetManager.getAppWidgetOptions(APP_WIDGET_ID)).thenReturn(options)
    }

    private fun SearchWidget.copyDependenciesFrom(other: SearchWidget) {
        searchWidgetConfigurator = other.searchWidgetConfigurator
        searchBoxWidgetRenderer = other.searchBoxWidgetRenderer
        searchWidgetLifecycleDelegate = other.searchWidgetLifecycleDelegate
        appCoroutineScope = other.appCoroutineScope
    }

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
