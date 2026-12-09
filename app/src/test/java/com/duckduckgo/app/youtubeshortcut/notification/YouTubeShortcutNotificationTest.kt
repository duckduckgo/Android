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

package com.duckduckgo.app.youtubeshortcut.notification

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.duckduckgo.app.notification.db.NotificationDao
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutExperimentManager
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutPrompt
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class YouTubeShortcutNotificationTest {

    private val notificationDao: NotificationDao = mock()
    private val experimentManager: YouTubeShortcutExperimentManager = mock()
    private val youTubeShortcutPrompt: YouTubeShortcutPrompt = mock()

    private val testee = YouTubeShortcutNotification(
        context = InstrumentationRegistry.getInstrumentation().targetContext,
        notificationDao = notificationDao,
        experimentManager = experimentManager,
        youTubeShortcutPrompt = youTubeShortcutPrompt,
    )

    @Test
    fun `when treatment user has not seen the prompt nor the notification then can show`() = runTest {
        givenState(notificationSent = false, isTreatment = true, promptShown = false)

        assertTrue(testee.canShow())
    }

    @Test
    fun `when user is not in treatment then cannot show`() = runTest {
        givenState(notificationSent = false, isTreatment = false, promptShown = false)

        assertFalse(testee.canShow())
    }

    @Test
    fun `when prompt was already shown then cannot show`() = runTest {
        givenState(notificationSent = false, isTreatment = true, promptShown = true)

        assertFalse(testee.canShow())
    }

    @Test
    fun `when notification was already sent then cannot show`() = runTest {
        givenState(notificationSent = true, isTreatment = true, promptShown = false)

        assertFalse(testee.canShow())
    }

    private suspend fun givenState(notificationSent: Boolean, isTreatment: Boolean, promptShown: Boolean) {
        whenever(notificationDao.exists(any())).thenReturn(notificationSent)
        whenever(experimentManager.isTreatment()).thenReturn(isTreatment)
        whenever(youTubeShortcutPrompt.hasPromptBeenShown()).thenReturn(promptShown)
    }
}
