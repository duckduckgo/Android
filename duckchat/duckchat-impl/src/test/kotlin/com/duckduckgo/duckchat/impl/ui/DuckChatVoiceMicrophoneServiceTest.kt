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

package com.duckduckgo.duckchat.impl.ui

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.R
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyBlocking
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class DuckChatVoiceMicrophoneServiceTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher())

    private val browserNav: BrowserNav = mock {
        onBlocking { openExistingTab(any(), eq(TAB)) } doReturn Intent(Intent.ACTION_VIEW)
    }

    // built without onCreate, which would run AndroidInjection
    private val service = Robolectric.buildService(DuckChatVoiceMicrophoneService::class.java).get()

    @Before
    fun setUp() {
        service.appBuildConfig = mock { on { sdkInt } doReturn 34 }
        service.browserNav = browserNav
        service.duckChatPixels = mock()
        service.dispatcherProvider = coroutineRule.testDispatcherProvider
        service.appCoroutineScope = coroutineRule.testScope
    }

    @Test
    fun `when started for a tab then the notification gains open chat once its intent is built`() {
        service.onStartCommand(startIntent(), 0, 1)

        assertEquals(listOf(endSession), shadowOf(service).lastForegroundNotification.actionTitles())

        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        verifyBlocking(browserNav) { openExistingTab(any(), eq(TAB)) }
        assertEquals(listOf(openChat, endSession), postedNotification()?.actionTitles())
    }

    @Test
    fun `when destroyed before the open chat intent is built then the notification is not posted again`() {
        service.onStartCommand(startIntent(), 0, 1)

        service.onDestroy()
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        assertNull(postedNotification())
    }

    @Test
    fun `when destroyed after the open chat update was posted then the notification is removed`() {
        service.onStartCommand(startIntent(), 0, 1)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        service.onDestroy()

        assertNull(postedNotification())
    }

    @Test
    fun `when started without a tab then no open chat update is posted`() {
        service.onStartCommand(Intent(), 0, 1)
        coroutineRule.testScope.testScheduler.advanceUntilIdle()

        assertEquals(emptyList<String>(), postedNotification()?.actionTitles())
    }

    private fun startIntent() = Intent().putExtra("EXTRA_TAB_ID", TAB)

    private fun postedNotification(): Notification? =
        shadowOf(service.getSystemService(NotificationManager::class.java)).getNotification(NOTIFICATION_ID)

    private fun Notification.actionTitles(): List<String> = actions.orEmpty().map { it.title.toString() }

    private val openChat get() = service.getString(R.string.duckAiVoiceNotificationActionOpenChat)
    private val endSession get() = service.getString(R.string.duckAiVoiceNotificationActionEndSession)

    private companion object {
        const val TAB = "tab"
        const val NOTIFICATION_ID = 9100
    }
}
