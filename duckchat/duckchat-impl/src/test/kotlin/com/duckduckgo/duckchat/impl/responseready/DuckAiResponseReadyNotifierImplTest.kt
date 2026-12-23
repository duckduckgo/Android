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

package com.duckduckgo.duckchat.impl.responseready

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import com.duckduckgo.duckchat.impl.responseready.DuckAiResponseReadyNotifierImpl.Companion.CHANNEL_ID
import com.duckduckgo.duckchat.impl.responseready.DuckAiResponseReadyNotifierImpl.Companion.NOTIFICATION_ID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DuckAiResponseReadyNotifierImplTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val notificationManager = context.getSystemService(NotificationManager::class.java)
    private val pixels: DuckChatPixels = mock()

    private val testee = DuckAiResponseReadyNotifierImpl(context, lazy { pixels })

    @Before
    fun setup() {
        shadowOf(context).grantPermissions(POST_NOTIFICATIONS)
    }

    @Test
    fun `when notified then a title-only notification is posted on the high importance channel`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)

        val posted = notificationManager.activeNotifications.single()
        assertEquals(NOTIFICATION_ID, posted.id)
        val notification = posted.notification
        assertEquals("Duck.ai responded", notification.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertNull(notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertEquals(CHANNEL_ID, notification.channelId)
        val channel = notificationManager.getNotificationChannel(CHANNEL_ID)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertEquals("Duck.ai responses", channel.name)
    }

    @Test
    fun `when notified then the tap opens the tap activity through an immutable intent carrying the ids`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)

        val contentIntent = notificationManager.activeNotifications.single().notification.contentIntent
        assertNotNull(contentIntent)
        assertTrue(contentIntent.isImmutable)
        val tap = shadowOf(contentIntent).savedIntent
        assertEquals(ComponentName(context, ResponseReadyTapActivity::class.java), tap.component)
        assertEquals(TAB_ID, tap.getStringExtra("TAB_ID_EXTRA"))
        assertEquals(CHAT_A, tap.getStringExtra("CHAT_ID_EXTRA"))
        assertEquals("REGULAR", tap.getStringExtra("BROWSER_MODE_EXTRA"))
    }

    @Test
    fun `when two chats are ready then their taps have distinct data that reveals no id`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)
        testee.notifyReady(TAB_ID, CHAT_B, BrowserMode.REGULAR)

        val data = notificationManager.activeNotifications.map { shadowOf(it.notification.contentIntent).savedIntent.dataString!! }
        assertEquals(2, data.toSet().size)
        data.forEach { uri ->
            assertFalse(uri.contains(CHAT_A))
            assertFalse(uri.contains(CHAT_B))
            assertFalse(uri.contains(TAB_ID))
        }
    }

    @Test
    fun `when a newer response in the same chat comes from another tab then the tap opens that tab`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)
        testee.notifyReady("other-tab", CHAT_A, BrowserMode.REGULAR)

        val tap = shadowOf(notificationManager.activeNotifications.single().notification.contentIntent).savedIntent
        assertEquals("other-tab", tap.getStringExtra("TAB_ID_EXTRA"))
    }

    @Test
    fun `when notified then the tag is the SHA-256 of the chat id and reveals no id`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)

        val tag = notificationManager.activeNotifications.single().tag
        assertEquals(CHAT_A_SHA256, tag)
        assertFalse(tag.contains(CHAT_A))
        assertFalse(tag.contains(TAB_ID))
    }

    @Test
    fun `when notified then the posted pixel fires`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)

        verify(pixels).reportResponseReadyNotificationPosted()
    }

    @Test
    fun `when a second response in the same chat is ready then it replaces the notification`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)
        testee.notifyReady("other-tab", CHAT_A, BrowserMode.REGULAR)

        assertEquals(1, notificationManager.activeNotifications.size)
        verify(pixels, times(2)).reportResponseReadyNotificationPosted()
    }

    @Test
    fun `when two chats are ready then each has its own notification`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)
        testee.notifyReady(TAB_ID, CHAT_B, BrowserMode.REGULAR)

        assertEquals(2, notificationManager.activeNotifications.size)
    }

    @Test
    fun `when notifications are disabled then nothing is posted and no pixel fires`() = runTest {
        shadowOf(notificationManager).setNotificationsEnabled(false)

        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)

        assertNothingPosted()
    }

    @Test
    fun `when the permission is missing then nothing is posted and no pixel fires`() = runTest {
        shadowOf(context).denyPermissions(POST_NOTIFICATIONS)

        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)

        assertNothingPosted()
    }

    @Test
    fun `when the channel is blocked then nothing is posted and no pixel fires`() = runTest {
        notificationManager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Duck.ai responses", NotificationManager.IMPORTANCE_NONE))

        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)

        assertNothingPosted()
        assertEquals(NotificationManager.IMPORTANCE_NONE, notificationManager.getNotificationChannel(CHANNEL_ID).importance)
    }

    @Test
    fun `when cancelled then only that chat's notification is removed`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)
        testee.notifyReady(TAB_ID, CHAT_B, BrowserMode.REGULAR)

        testee.cancel(CHAT_A)

        assertEquals(listOf(DuckAiResponseReadyNotifierImpl.tagFor(CHAT_B)), notificationManager.activeNotifications.map { it.tag })
    }

    @Test
    fun `when a chat without a notification is cancelled then nothing changes`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)

        testee.cancel(CHAT_B)

        assertEquals(1, notificationManager.activeNotifications.size)
    }

    @Test
    fun `when all are cancelled then only response ready notifications are removed`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)
        testee.notifyReady(TAB_ID, CHAT_B, BrowserMode.REGULAR)
        val other = Notification.Builder(context, CHANNEL_ID).setSmallIcon(android.R.drawable.ic_dialog_info).build()
        notificationManager.notify(DuckAiResponseReadyNotifierImpl.tagFor(CHAT_A), NOTIFICATION_ID + 1, other)
        notificationManager.notify(9200, other)

        testee.cancelAll(browserMode = null)

        assertEquals(setOf(NOTIFICATION_ID + 1, 9200), notificationManager.activeNotifications.map { it.id }.toSet())
    }

    @Test
    fun `when one mode's notifications are cancelled then other modes' notifications stay`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)
        testee.notifyReady(TAB_ID, CHAT_B, BrowserMode.FIRE)

        testee.cancelAll(BrowserMode.REGULAR)

        assertEquals(listOf(DuckAiResponseReadyNotifierImpl.tagFor(CHAT_B)), notificationManager.activeNotifications.map { it.tag })
    }

    @Test
    fun `when all modes are cancelled then every mode's notifications are removed`() = runTest {
        testee.notifyReady(TAB_ID, CHAT_A, BrowserMode.REGULAR)
        testee.notifyReady(TAB_ID, CHAT_B, BrowserMode.FIRE)

        testee.cancelAll(browserMode = null)

        assertTrue(notificationManager.activeNotifications.isEmpty())
    }

    private fun assertNothingPosted() {
        assertTrue(notificationManager.activeNotifications.isEmpty())
        verify(pixels, never()).reportResponseReadyNotificationPosted()
    }

    private companion object {
        const val TAB_ID = "tab-1"
        const val CHAT_A = "4b5c7a5e-2f39-4a3d-9a1f-1f2e3d4c5b6a"
        const val CHAT_B = "9e8d7c6b-5a49-4382-8170-6f5e4d3c2b1a"
        const val CHAT_A_SHA256 = "a6f33f34504c2bb24086a0d25dbf7824cffedb0ef6ddfa09e372b4ede79909a8"
    }
}
