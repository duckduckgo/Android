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

import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.LifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.utils.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.duckduckgo.app.onboarding.store.AppStage
import com.duckduckgo.app.onboarding.store.UserStageStore
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutExperimentManager
import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class YouTubeShortcutNotificationSchedulerTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val mockUserStageStore: UserStageStore = mock()
    private val mockExperimentManager: YouTubeShortcutExperimentManager = mock()
    private val mockNotificationManager: NotificationManagerCompat = mock()
    private val mockLifecycleOwner: LifecycleOwner = mock()
    private val userAppStageFlow = MutableStateFlow(AppStage.NEW)

    private lateinit var workManager: WorkManager
    private lateinit var testee: YouTubeShortcutNotificationScheduler

    @Before
    fun before() = runTest {
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        workManager = WorkManager.getInstance(context)

        whenever(mockUserStageStore.userAppStageFlow()).thenReturn(userAppStageFlow)
        whenever(mockUserStageStore.getUserAppStage()).thenAnswer { userAppStageFlow.value }
        whenever(mockExperimentManager.isTreatment()).thenReturn(true)
        whenever(mockNotificationManager.areNotificationsEnabled()).thenReturn(true)

        testee = YouTubeShortcutNotificationScheduler(
            appCoroutineScope = coroutineRule.testScope,
            userStageStore = mockUserStageStore,
            experimentManager = mockExperimentManager,
            workManager = workManager,
            notificationManager = mockNotificationManager,
            dispatcherProvider = coroutineRule.testDispatcherProvider,
        )
    }

    @Test
    fun whenLinearOnboardingFinishesThenNotificationIsScheduledForOneDayLater() = runTest {
        testee.onCreate(mockLifecycleOwner)

        userAppStageFlow.value = AppStage.DAX_ONBOARDING

        val scheduled = scheduledWork()
        assertEquals(1, scheduled.size)
        assertEquals(TimeUnit.DAYS.toMillis(1), scheduled.single().initialDelayMillis)
    }

    @Test
    fun whenStillInLinearOnboardingThenNotificationIsNotScheduled() = runTest {
        testee.onCreate(mockLifecycleOwner)

        assertTrue(scheduledWork().isEmpty())
    }

    @Test
    fun whenAppStartsAfterLinearOnboardingThenNotificationIsNotScheduled() = runTest {
        userAppStageFlow.value = AppStage.DAX_ONBOARDING

        testee.onCreate(mockLifecycleOwner)

        assertTrue(scheduledWork().isEmpty())
    }

    @Test
    fun whenNotInTreatmentThenNotificationIsNotScheduled() = runTest {
        whenever(mockExperimentManager.isTreatment()).thenReturn(false)
        testee.onCreate(mockLifecycleOwner)

        userAppStageFlow.value = AppStage.DAX_ONBOARDING

        assertTrue(scheduledWork().isEmpty())
    }

    @Test
    fun whenNotificationsDisabledThenNotificationIsNotScheduled() = runTest {
        whenever(mockNotificationManager.areNotificationsEnabled()).thenReturn(false)
        testee.onCreate(mockLifecycleOwner)

        userAppStageFlow.value = AppStage.DAX_ONBOARDING

        assertTrue(scheduledWork().isEmpty())
    }

    private fun scheduledWork(): List<WorkInfo> =
        workManager
            .getWorkInfosForUniqueWork(YouTubeShortcutNotificationScheduler.WORK_NAME)
            .get()
            .filter { it.state == WorkInfo.State.ENQUEUED }
}
