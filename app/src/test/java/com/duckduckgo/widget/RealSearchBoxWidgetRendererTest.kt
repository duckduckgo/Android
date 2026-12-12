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
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config

@Config(sdk = [30])
@RunWith(AndroidJUnit4::class)
class RealSearchBoxWidgetRendererTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val toggle: Toggle = mock()
    private val feature: SearchBoxWidgetFeature = mock { on { self() } doReturn toggle }
    private val appWidgetManager: AppWidgetManager = mock()
    private val pixel: Pixel = mock()
    private val sharedPreferencesProvider: SharedPreferencesProvider = mock {
        on { getSharedPreferences(any(), any(), any()) } doReturn InMemorySharedPreferences()
    }
    private val testee = RealSearchBoxWidgetRenderer(mock(), feature, coroutineTestRule.testDispatcherProvider, pixel, sharedPreferencesProvider)

    @Before
    fun setUp() {
        whenever(toggle.isEnabled()).thenReturn(true)
    }

    @Test
    fun whenSearchBoxHostAndFlagOnThenViewsAreRendered() = runTest {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX, flagEnabled = true)

        val views = testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID)

        assertEquals(R.layout.search_box_widget_centered, views?.layoutId)
    }

    @Test
    fun whenHomeScreenHostThenNothingIsRendered() = runTest {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, flagEnabled = true)

        assertNull(testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID))
    }

    @Test
    fun whenKeyguardHostThenNothingIsRendered() = runTest {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD, flagEnabled = true)

        assertNull(testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID))
    }

    @Test
    fun whenHostCategoryIsMissingThenNothingIsRendered() = runTest {
        whenever(toggle.isEnabled()).thenReturn(true)
        whenever(appWidgetManager.getAppWidgetOptions(APP_WIDGET_ID)).thenReturn(Bundle())

        assertNull(testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID))
    }

    @Test
    fun whenSearchBoxHostAndFlagOffThenNothingIsRendered() = runTest {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX, flagEnabled = false)

        assertNull(testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID))
    }

    @Test
    fun whenRenderedThenFlagIsNotChecked() = runTest {
        whenever(toggle.isEnabled()).thenReturn(false)

        assertNotNull(testee.render(context, APP_WIDGET_ID))
    }

    @Test
    fun whenRenderedForNewIdThenAddedPixelFiresOnce() = runTest {
        testee.render(context, APP_WIDGET_ID)
        testee.render(context, APP_WIDGET_ID)

        verify(pixel, times(1)).fire(SEARCH_BOX_WIDGET_ADDED)
    }

    @Test
    fun whenFlagIsOffThenRenderDoesNotTrackOrFireAddedPixel() = runTest {
        whenever(toggle.isEnabled()).thenReturn(false)
        testee.render(context, APP_WIDGET_ID)

        whenever(toggle.isEnabled()).thenReturn(true)
        testee.onWidgetsDeleted(intArrayOf(APP_WIDGET_ID))

        verify(pixel, never()).fire(SEARCH_BOX_WIDGET_ADDED)
        verify(pixel, never()).fire(SEARCH_BOX_WIDGET_DELETED)
    }

    @Test
    fun whenRenderedForTwoIdsThenAddedPixelFiresForEach() = runTest {
        testee.render(context, APP_WIDGET_ID)
        testee.render(context, OTHER_WIDGET_ID)

        verify(pixel, times(2)).fire(SEARCH_BOX_WIDGET_ADDED)
    }

    @Test
    fun whenEligibleDockedWidgetRedrawnThenAddedPixelFiresOnce() = runTest {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX, flagEnabled = true)

        testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID)
        testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID)

        verify(pixel, times(1)).fire(SEARCH_BOX_WIDGET_ADDED)
    }

    @Test
    fun whenNotEligibleThenNoPixelFires() = runTest {
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, flagEnabled = true)
        testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID)
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD, flagEnabled = true)
        testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID)
        whenever(appWidgetManager.getAppWidgetOptions(APP_WIDGET_ID)).thenReturn(Bundle())
        testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID)
        givenHost(AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX, flagEnabled = false)
        testee.renderIfEligible(context, appWidgetManager, APP_WIDGET_ID)

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenTrackedWidgetDeletedThenDeletedPixelFiresAndIdIsForgotten() = runTest {
        testee.render(context, APP_WIDGET_ID)

        testee.onWidgetsDeleted(intArrayOf(APP_WIDGET_ID))
        testee.onWidgetsDeleted(intArrayOf(APP_WIDGET_ID))

        verify(pixel, times(1)).fire(SEARCH_BOX_WIDGET_DELETED)
    }

    @Test
    fun whenDeletedWidgetIsRenderedAgainThenAddedPixelFiresAgain() = runTest {
        testee.render(context, APP_WIDGET_ID)
        testee.onWidgetsDeleted(intArrayOf(APP_WIDGET_ID))

        testee.render(context, APP_WIDGET_ID)

        verify(pixel, times(2)).fire(SEARCH_BOX_WIDGET_ADDED)
    }

    @Test
    fun whenUntrackedWidgetDeletedThenNoPixelFires() = runTest {
        testee.onWidgetsDeleted(intArrayOf(APP_WIDGET_ID))

        verify(pixel, never()).fire(SEARCH_BOX_WIDGET_DELETED)
    }

    @Test
    fun whenOnlySomeDeletedIdsAreTrackedThenOnlyTheyFire() = runTest {
        testee.render(context, APP_WIDGET_ID)

        testee.onWidgetsDeleted(intArrayOf(APP_WIDGET_ID, OTHER_WIDGET_ID))

        verify(pixel, times(1)).fire(SEARCH_BOX_WIDGET_DELETED)
    }

    @Test
    fun whenBelowApi31ThenPillHasFixedHeight() = runTest {
        assertEquals(R.layout.search_box_widget_centered, testee.render(context, APP_WIDGET_ID).layoutId)
    }

    @Test
    fun whenRenderedThenSearchIconHasClickIntent() = runTest {
        assertTrue(testee.render(context, APP_WIDGET_ID).hasActionOn(R.id.searchButton))
    }

    @Test
    fun whenSlotIsBelowPillHeightThenPillFillsIt() {
        assertEquals(R.layout.search_box_widget_compact, variantAt(width = 390f, height = 40f))
        assertEquals(R.layout.search_box_widget_compact, variantAt(width = 153f, height = 51f))
    }

    @Test
    fun whenSlotFitsPillThenPillHasFixedHeight() {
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

    // Mirrors the platform: of the entries that fit the host area, the largest one is used.
    private fun variantAt(
        width: Float,
        height: Float,
    ): Int = RealSearchBoxWidgetRenderer.SIZE_VARIANTS
        .filterKeys { it.width <= width && it.height <= height }
        .maxByOrNull { it.key.width * it.key.height }!!
        .value

    private fun givenHost(
        hostCategory: Int,
        flagEnabled: Boolean,
    ) {
        whenever(toggle.isEnabled()).thenReturn(flagEnabled)
        val options = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, hostCategory) }
        whenever(appWidgetManager.getAppWidgetOptions(APP_WIDGET_ID)).thenReturn(options)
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
        const val OTHER_WIDGET_ID = 8
    }
}
