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
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class SearchBoxWidgetAvailabilityTest {

    @get:Rule
    val coroutineTestRule = CoroutineTestRule()

    private val packageManager: PackageManager = mock()
    private val appWidgetManager: AppWidgetManager = mock()
    private val lifecycleDelegate: SearchWidgetLifecycleDelegate = mock()
    private val context: Context = mock {
        on { packageManager } doReturn packageManager
        on { getSystemService(AppWidgetManager::class.java) } doReturn appWidgetManager
        on { packageName } doReturn "com.duckduckgo.mobile.android"
    }
    private val widgetUpdater: WidgetUpdater = mock()
    private val renderer: SearchBoxWidgetRenderer = mock()
    private val toggle: Toggle = mock()
    private val feature: SearchBoxWidgetFeature = mock {
        on { self() } doReturn toggle
    }
    private val receiver = ComponentName("com.duckduckgo.mobile.android", SearchBoxWidget::class.java.name)

    private lateinit var testee: SearchBoxWidgetAvailability

    @Before
    fun setUp() {
        testee = SearchBoxWidgetAvailability(
            context,
            feature,
            coroutineTestRule.testDispatcherProvider,
            lifecycleDelegate,
            widgetUpdater,
            renderer,
            coroutineTestRule.testScope,
        )
    }

    @Test
    fun whenFlagOnAndReceiverDisabledThenEnablesReceiverWithoutKillingApp() = runTest {
        givenFlag(true)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

        testee.sync()

        verify(packageManager).setComponentEnabledSetting(
            receiver,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    @Test
    fun whenFlagOffAndReceiverEnabledThenDisablesReceiverWithoutKillingApp() = runTest {
        givenFlag(false)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)

        testee.sync()

        verify(packageManager).setComponentEnabledSetting(
            receiver,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    @Test
    fun whenFlagOffAndWidgetsPlacedThenPlacedWidgetsReportedDeleted() = runTest {
        givenFlag(false)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        whenever(appWidgetManager.getAppWidgetIds(receiver)).thenReturn(intArrayOf(7))

        testee.sync()

        verify(lifecycleDelegate).handleOnWidgetDisabled()
        verify(renderer).onWidgetsDeleted(intArrayOf(7))
    }

    @Test
    fun whenFlagOffAndNoWidgetsPlacedThenNoDeletedLifecycleReported() = runTest {
        givenFlag(false)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        whenever(appWidgetManager.getAppWidgetIds(receiver)).thenReturn(intArrayOf())

        testee.sync()

        verify(lifecycleDelegate, never()).handleOnWidgetDisabled()
    }

    @Test
    fun whenFlagOnThenNoDeletedLifecycleReported() = runTest {
        givenFlag(true)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

        testee.sync()

        verify(lifecycleDelegate, never()).handleOnWidgetDisabled()
    }

    @Test
    fun whenFlagOnAndReceiverAlreadyEnabledThenNothingChanges() = runTest {
        givenFlag(true)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)

        testee.sync()

        verify(packageManager, never()).setComponentEnabledSetting(any(), any(), any())
    }

    @Test
    fun whenFlagOffAndReceiverStillOnManifestDefaultThenNothingChanges() = runTest {
        givenFlag(false)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

        testee.sync()

        verify(packageManager, never()).setComponentEnabledSetting(any(), any(), any())
    }

    @Test
    fun whenFlagOffAndReceiverExplicitlyDisabledThenNothingChanges() = runTest {
        givenFlag(false)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_DISABLED)

        testee.sync()

        verify(packageManager, never()).setComponentEnabledSetting(eq(receiver), any(), any())
    }

    @Test
    fun whenPrivacyConfigDownloadedThenReceiverFollowsFlag() {
        givenFlag(true)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

        testee.onPrivacyConfigDownloaded()

        verify(packageManager).setComponentEnabledSetting(
            receiver,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    @Test
    fun whenFlagTurnsOnThenClassicWidgetsAreUpdated() = runTest {
        givenFlag(true)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

        testee.sync()

        verify(widgetUpdater).updateWidgets(context)
    }

    @Test
    fun whenFlagTurnsOffThenClassicWidgetsAreUpdated() = runTest {
        givenFlag(false)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)

        testee.sync()

        verify(widgetUpdater).updateWidgets(context)
    }

    @Test
    fun whenFlagIsUnchangedThenWidgetsAreNotUpdated() = runTest {
        givenFlag(true)
        givenReceiverState(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)

        testee.sync()

        verify(widgetUpdater, never()).updateWidgets(any())
    }

    private fun givenFlag(enabled: Boolean) {
        whenever(toggle.isEnabled()).thenReturn(enabled)
    }

    private fun givenReceiverState(state: Int) {
        whenever(packageManager.getComponentEnabledSetting(receiver)).thenReturn(state)
    }
}
