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

package com.duckduckgo.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.ui.store.AppTheme
import com.duckduckgo.widget.SearchBoxWidget
import com.duckduckgo.widget.SearchBoxWidgetAvailability
import com.duckduckgo.widget.SearchWidget
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class AppWidgetManagerAddWidgetLauncherTest {

    private val appWidgetManager: AppWidgetManager = mock()
    private val appTheme: AppTheme = mock()
    private val searchBoxWidgetAvailability: SearchBoxWidgetAvailability = mock()
    private val labelResources: Resources = mock {
        on { getString(any()) } doReturn "label"
    }
    private val context: Context = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
        override fun getResources(): Resources = labelResources

        override fun getSystemService(name: String): Any? = if (name == Context.APPWIDGET_SERVICE) appWidgetManager else super.getSystemService(name)
    }
    private val testee = AppWidgetManagerAddWidgetLauncher(appTheme, searchBoxWidgetAvailability)

    @Test
    fun whenSearchBoxRequestedAndReceiverEnabledThenPinsSearchBoxWidget() {
        whenever(searchBoxWidgetAvailability.isReceiverEnabled()).thenReturn(true)

        testee.launchAddWidget(context, WidgetType.SEARCH_BOX)

        assertEquals(SearchBoxWidget::class.java.name, pinnedProvider().className)
    }

    @Test
    fun whenSearchBoxRequestedAndReceiverDisabledThenPinsSearchWidgetInstead() {
        whenever(searchBoxWidgetAvailability.isReceiverEnabled()).thenReturn(false)
        whenever(appTheme.isLightModeEnabled()).thenReturn(false)

        testee.launchAddWidget(context, WidgetType.SEARCH_BOX)

        assertEquals(SearchWidget::class.java.name, pinnedProvider().className)
    }

    private fun pinnedProvider(): ComponentName {
        val captor = argumentCaptor<ComponentName>()
        verify(appWidgetManager).requestPinAppWidget(captor.capture(), isNull(), any())
        return captor.firstValue
    }
}
