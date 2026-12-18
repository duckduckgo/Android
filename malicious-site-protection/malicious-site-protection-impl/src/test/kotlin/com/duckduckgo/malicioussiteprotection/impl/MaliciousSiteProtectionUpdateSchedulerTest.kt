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

package com.duckduckgo.malicioussiteprotection.impl

import android.content.Context
import androidx.lifecycle.LifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.malicioussiteprotection.impl.MaliciousSiteProtectionRCFeature.UpdateSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.AdditionalAnswers.delegatesTo
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MaliciousSiteProtectionUpdateSchedulerTest {
    @get:Rule
    val rule = CoroutineTestRule()

    private val settings = UpdateSettings(true, 720, 20)
    private val inputs = mutableMapOf<UUID, List<String>>()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val owner: LifecycleOwner = mock()
    private val feature: MaliciousSiteProtectionRCFeature = mock()
    private val workManager get() = WorkManager.getInstance(context)

    @Before
    fun setup() {
        val configuration = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(SynchronousExecutor())
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): Worker {
                    inputs[workerParameters.id] = workerParameters.inputData.getStringArray("type").orEmpty().toList()
                    return object : Worker(appContext, workerParameters) {
                        override fun doWork() = Result.success()
                    }
                }
            })
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
        whenever(feature.readUpdateSettings()).thenReturn(settings)
    }

    private fun scheduler() = MaliciousSiteProtectionUpdateScheduler(workManager, feature, rule.testScope, rule.testDispatcherProvider)

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    @Test
    fun unchangedConfigAndRestartPreserveAllSchedules() {
        val scheduler = scheduler()
        scheduler.onCreate(owner)
        val before = names.map(::active)
        scheduler.onPrivacyConfigDownloaded()
        scheduler().onCreate(owner)
        assertEquals(before.map { it.id }, names.map { active(it).id })
        assertEquals(before.map { it.generation }, names.map { active(it).generation })
    }

    @Test
    fun firstLaunchSchedulesBothFeedGroupsAtTheirConfiguredIntervals() {
        scheduler().onCreate(owner)

        for (name in names) {
            val info = active(name)
            val interval = if (name == FILTERS || name == SCAM_FILTERS) 720L else 20L
            val feeds = if (name == FILTERS || name == PREFIXES) listOf("PHISHING", "MALWARE") else listOf("SCAM")
            assertEquals(TimeUnit.MINUTES.toMillis(interval), info.periodicityInfo?.repeatIntervalMillis)
            assertEquals(feeds, inputs[info.id])
        }
    }

    @Test
    fun frequencyChangeUpdatesOnlyAffectedSchedulesAndHonorsWorkManagerMinimum() {
        val scheduler = scheduler()
        scheduler.onCreate(owner)
        val before = names.map(::active)
        whenever(feature.readUpdateSettings()).thenReturn(settings.copy(hashPrefixIntervalMinutes = 10))
        scheduler.onPrivacyConfigDownloaded()
        whenever(feature.readUpdateSettings()).thenReturn(settings.copy(hashPrefixIntervalMinutes = 5))
        scheduler.onPrivacyConfigDownloaded()

        assertEquals(before.map { it.id }, names.map { active(it).id })
        assertEquals(listOf(0, 0, 1, 1), names.map { active(it).generation })
        assertEquals(TimeUnit.MINUTES.toMillis(15), active(PREFIXES).periodicityInfo?.repeatIntervalMillis)
    }

    @Test
    fun disablingScamCancelsOnlyScamAndReenablingRecreatesIt() {
        val scheduler = scheduler()
        scheduler.onCreate(owner)
        val before = names.map(::active)
        whenever(feature.readUpdateSettings()).thenReturn(settings.copy(scamProtection = false))
        scheduler.onPrivacyConfigDownloaded()

        assertEquals(WorkInfo.State.CANCELLED, workManager.getWorkInfoById(before[1].id).get()?.state)
        assertEquals(WorkInfo.State.CANCELLED, workManager.getWorkInfoById(before[3].id).get()?.state)
        whenever(feature.readUpdateSettings()).thenReturn(settings)
        scheduler.onPrivacyConfigDownloaded()

        assertEquals(before[0].id, active(FILTERS).id)
        assertEquals(before[2].id, active(PREFIXES).id)
        assertNotEquals(before[1].id, active(SCAM_FILTERS).id)
        assertNotEquals(before[3].id, active(SCAM_PREFIXES).id)
    }

    @Test
    fun disabledUpdatesCancelAllAndReenablingRestoresAll() {
        val scheduler = scheduler()
        scheduler.onCreate(owner)
        val before = names.map(::active)
        whenever(feature.readUpdateSettings()).thenReturn(null)
        scheduler.onPrivacyConfigDownloaded()
        assertTrue(before.all { workManager.getWorkInfoById(it.id).get()?.state == WorkInfo.State.CANCELLED })

        whenever(feature.readUpdateSettings()).thenReturn(settings)
        scheduler.onPrivacyConfigDownloaded()
        assertTrue(names.all { active(it).state == WorkInfo.State.ENQUEUED })
    }

    @Test
    fun finishedRequestDoesNotPreventRescheduling() {
        val finished = OneTimeWorkRequestBuilder<MaliciousSiteProtectionFiltersUpdateWorker>().build()
        workManager.enqueueUniqueWork(FILTERS, ExistingWorkPolicy.KEEP, finished).result.get()
        assertEquals(WorkInfo.State.SUCCEEDED, workManager.getWorkInfoById(finished.id).get()?.state)

        scheduler().onCreate(owner)

        assertNotEquals(finished.id, active(FILTERS).id)
    }

    @Test
    fun legacyScheduleWithoutFeedInputIsUpdatedOnce() {
        val legacy = PeriodicWorkRequestBuilder<MaliciousSiteProtectionFiltersUpdateWorker>(720, TimeUnit.MINUTES).addTag(FILTERS).build()
        workManager.enqueueUniquePeriodicWork(FILTERS, ExistingPeriodicWorkPolicy.KEEP, legacy).result.get()

        val scheduler = scheduler()
        scheduler.onCreate(owner)
        scheduler.onPrivacyConfigDownloaded()

        assertEquals(legacy.id, active(FILTERS).id)
        assertEquals(1, active(FILTERS).generation)
        WorkManagerTestInitHelper.getTestDriver(context)!!.setPeriodDelayMet(legacy.id)
        assertEquals(listOf("PHISHING", "MALWARE"), inputs[legacy.id])
    }

    @Test
    fun downloadDuringStartupAppliesLatestSettingsAfterFirstQueryCompletes() {
        val gate = CompletableDeferred<Unit>()
        val delayed = mock<WorkManager>(defaultAnswer = delegatesTo(workManager))
        val firstQuery = flow<List<WorkInfo>> {
            gate.await()
            emit(emptyList())
        }
        doReturn(firstQuery, workManager.getWorkInfosForUniqueWorkFlow(FILTERS)).whenever(delayed).getWorkInfosForUniqueWorkFlow(FILTERS)
        val scheduler = MaliciousSiteProtectionUpdateScheduler(delayed, feature, rule.testScope, rule.testDispatcherProvider)

        scheduler.onCreate(owner)
        whenever(feature.readUpdateSettings()).thenReturn(settings.copy(scamProtection = false))
        scheduler.onPrivacyConfigDownloaded()
        gate.complete(Unit)

        assertTrue(workManager.getWorkInfosForUniqueWork(SCAM_FILTERS).get().none { !it.state.isFinished })
        assertTrue(workManager.getWorkInfosForUniqueWork(SCAM_PREFIXES).get().none { !it.state.isFinished })
        assertEquals(0, active(FILTERS).generation)
        assertEquals(0, active(PREFIXES).generation)
    }

    private fun active(name: String): WorkInfo = workManager.getWorkInfosForUniqueWork(name).get().single { !it.state.isFinished }

    private companion object {
        const val FILTERS = "MALICIOUS_SITE_PROTECTION_FILTERS_UPDATE_WORKER_TAG"
        const val SCAM_FILTERS = "MALICIOUS_SITE_PROTECTION_FILTERS_UPDATE_WORKER_SCAM_TAG"
        const val PREFIXES = "MALICIOUS_SITE_PROTECTION_HASH_PREFIXES_UPDATE_WORKER_TAG"
        const val SCAM_PREFIXES = "MALICIOUS_SITE_PROTECTION_HASH_PREFIXES_UPDATE_WORKER_SCAM_TAG"
        val names = listOf(FILTERS, SCAM_FILTERS, PREFIXES, SCAM_PREFIXES)
    }
}
