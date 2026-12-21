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
package com.duckduckgo.adblocking.impl.segmentskip

import android.annotation.SuppressLint
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.LifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DefaultDispatcherProvider
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

@SuppressLint("DenyListedApi", "RestrictedApi")
@RunWith(AndroidJUnit4::class)
class SegmentSkipDatasetSchedulerTest {
    @get:Rule val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dispatchers = DefaultDispatcherProvider()
    private val appScope = CoroutineScope(SupervisorJob() + dispatchers.io())
    private val owner: LifecycleOwner = mock()
    private val feature = FakeFeatureToggleFactory.create(SegmentSkipFeature::class.java)
    private val service = RevisionService()
    private val binary = SegmentSkipBinaryStore(context, dispatchers)

    @Volatile private var now = System.currentTimeMillis()
    private val clock = object : CurrentTimeProvider {
        override fun currentTimeMillis() = now
        override fun elapsedRealtime() = error("Unexpected elapsed time check")
        override fun localDateTimeNow(): LocalDateTime = error("Unexpected local time check")
    }

    private lateinit var workManager: WorkManager
    private lateinit var freshness: SegmentSkipDatasetFreshness
    private lateinit var preferences: RealSegmentSkipUserPreferences
    private lateinit var scheduler: SegmentSkipDatasetScheduler

    @Before fun setup() = runBlocking {
        File(context.filesDir, "sponsor-prefixes.bin").delete()
        feature.mvpEnabled().setRawStoredState(Toggle.State(remoteEnableState = false))
        feature.softLaunchEnabled().setRawStoredState(Toggle.State(remoteEnableState = true))
        val configuration = Configuration.Builder()
            .setClock { now }
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? {
                    if (workerClassName != SegmentSkipDatasetWorker::class.java.name) return null
                    return SegmentSkipDatasetWorker(appContext, workerParameters).apply {
                        scheduler = this@SegmentSkipDatasetSchedulerTest.scheduler
                        dispatchers = this@SegmentSkipDatasetSchedulerTest.dispatchers
                    }
                }
            })
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
        workManager = WorkManager.getInstance(context)
        val dataStore = PreferenceDataStoreFactory.create(scope = appScope) { File(folder.root, "schedule.preferences_pb") }
        freshness = SegmentSkipDatasetFreshness(dataStore, clock)
        preferences = RealSegmentSkipUserPreferences(dataStore, appScope, feature)
        scheduler = newScheduler()
    }

    @After fun cleanup() = runBlocking {
        appScope.coroutineContext[Job]?.cancelAndJoin()
        WorkManagerTestInitHelper.closeWorkDatabase()
        File(context.filesDir, "sponsor-prefixes.bin").delete()
        Unit
    }

    @Test fun repeatedCatchUpKeepsTheSameRegularAndEarlyRequests() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.foreground()
        val regular = awaitRegular(now)
        val early = activeEarlyWork().single()

        newScheduler().foreground()

        val unchanged = awaitRegular(now)
        assertEquals(regular.id, unchanged.id)
        assertEquals(regular.generation, unchanged.generation)
        assertEquals(early.id, activeEarlyWork().single().id)
    }

    @Test fun changedDatasetGenerationUpdatesWorkEvenWhenTheDeadlineMatches() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.foreground()
        val regular = awaitRegular(now)
        preferences.setMode(SegmentSkipMode.OFF)
        preferences.setMode(SegmentSkipMode.ALWAYS_SKIP)

        scheduler.foreground()

        val updated = awaitRegular(now)
        assertEquals(regular.id, updated.id)
        assertEquals(regular.generation + 1, updated.generation)
    }

    @Test fun failedHourlyUpdateDoesNotSkipTheDueCheck() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.foreground()
        val regular = awaitRegular(now)
        val flakyWorkManager = spy(workManager)
        doThrow(IllegalStateException("scheduler unavailable")).doCallRealMethod()
            .whenever(flakyWorkManager).enqueueUniquePeriodicWork(any(), any(), any())
        scheduler = newScheduler(flakyWorkManager)

        assertEquals(Result.success(), worker(freshness.read().generation, id = regular.id).doWork())

        assertEquals(1, service.requests)
        assertEquals(now, freshness.read().lastSuccess)
        assertEquals(regular.id, awaitRegular(now + HOUR).id)
    }

    @Test fun failedStartupLookupDoesNotLoopOrBlockPendingCatchUp() = runBlocking {
        setStoredModeAndSuccess(null)
        val state = freshness.read()
        freshness.update(state.generation) { it.copy(requestedAt = now) }
        val unavailable = spy(workManager)
        doAnswer { flow<List<WorkInfo>> { throw IOException("lookup unavailable") } }
            .whenever(unavailable).getWorkInfosForUniqueWorkFlow(REGULAR)
        newScheduler(unavailable).onCreate(owner)

        withTimeout(5_000) {
            workManager.getWorkInfosByTagFlow(EARLY).first { items -> items.any { !it.state.isFinished } }
        }
        verify(unavailable).getWorkInfosForUniqueWorkFlow(REGULAR)
        assertEquals(1, activeEarlyWork().size)
    }

    @Test fun failedStartupLookupStillRestoresMissingHourlyWorkWithFreshData() = runBlocking {
        setStoredModeAndSuccess(now)
        val unavailable = spy(workManager)
        doAnswer { flow<List<WorkInfo>> { throw IOException("lookup unavailable") } }
            .whenever(unavailable).getWorkInfosForUniqueWorkFlow(REGULAR)

        newScheduler(unavailable).onCreate(owner)

        assertEquals(WorkInfo.State.ENQUEUED, awaitRegular(now + HOUR).state)
    }

    @Test fun clampedNextScheduleTimeDoesNotTriggerAnotherUpdate() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.foreground()
        val regular = awaitRegular(now)
        val clamped = spy(workManager)
        val shifted = mock<WorkInfo>()
        whenever(shifted.state).thenReturn(WorkInfo.State.ENQUEUED)
        whenever(shifted.tags).thenReturn(regular.tags)
        whenever(shifted.nextScheduleTimeMillis).thenReturn(now + MINUTE)
        doAnswer { flowOf(listOf(shifted)) }.whenever(clamped).getWorkInfosForUniqueWorkFlow(REGULAR)

        newScheduler(clamped).foreground()

        verify(clamped, never()).enqueueUniquePeriodicWork(any(), any(), any())
        Unit
    }

    @Test fun failedScheduleAfterDownloadRetriesWithoutDownloadingTwice() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.foreground()
        val regular = awaitRegular(now)
        scheduler = schedulerWithFailedPeriodicUpdates()
        val generation = freshness.read().generation

        assertEquals(Result.retry(), worker(generation, id = regular.id).doWork())
        scheduler = newScheduler()
        assertEquals(Result.success(), worker(generation, id = regular.id).doWork())

        assertEquals(1, service.requests)
        assertEquals(regular.id, awaitRegular(now + HOUR).id)
    }

    @Test fun retryOfCompletedCatchUpRestoresMissingHourlyWork() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.foreground()
        val early = activeEarlyWork().single()
        workManager.cancelUniqueWork(REGULAR).await()
        scheduler = schedulerWithFailedPeriodicUpdates()
        val state = freshness.read()

        assertEquals(Result.retry(), worker(state.generation, state.earlyAt, early.id).doWork())
        scheduler = newScheduler()
        assertEquals(Result.success(), worker(state.generation, state.earlyAt, early.id).doWork())

        assertEquals(1, service.requests)
        assertEquals(WorkInfo.State.ENQUEUED, awaitRegular(now + HOUR).state)
    }

    @Test fun startupMigratesLegacyJobsAndRetainsLastSuccess() = runBlocking {
        val periodic = PeriodicWorkRequestBuilder<SegmentSkipDatasetWorker>(1, TimeUnit.HOURS)
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        workManager.enqueueUniquePeriodicWork("sponsor_dataset", ExistingPeriodicWorkPolicy.KEEP, periodic).await()
        for (name in listOf("sponsor_dataset_enable", "sponsor_dataset_catch_up")) {
            workManager.enqueueUniqueWork(
                name,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SegmentSkipDatasetWorker>().setInitialDelay(1, TimeUnit.HOURS).build(),
            ).await()
        }
        val last = now - MINUTE
        setStoredModeAndSuccess(last)
        scheduler.onCreate(owner)
        val regular = awaitRegular(last + HOUR)
        assertEquals(last, freshness.read().lastSuccess)
        assertEquals(NetworkType.CONNECTED, regular.constraints.requiredNetworkType)
        for (name in listOf("sponsor_dataset", "sponsor_dataset_enable", "sponsor_dataset_catch_up")) {
            assertEquals(WorkInfo.State.CANCELLED, workManager.getWorkInfosForUniqueWork(name).get().single().state)
        }
        assertEquals(Result.success(), worker().doWork())
        assertEquals(0, service.requests)
    }

    @Test fun staleForegroundUsesAttemptStartAndNoChangeRefreshesSuccess() = runBlocking {
        val last = now - HOUR
        setStoredModeAndSuccess(last)
        binary.apply(0, full(1, listOf(1)).inputStream())
        service.latest = 1
        scheduler.onCreate(owner)
        val regular = awaitRegular(now)
        scheduler.foreground()
        assertTrue(activeEarlyWork().isEmpty())

        now++
        val started = now
        scheduler.foreground()
        val early = activeEarlyWork().single()
        assertEquals(NetworkType.CONNECTED, early.constraints.requiredNetworkType)
        service.onRevision = {
            awaitRegular(started + HOUR)
            now += 10 * MINUTE
        }
        val generation = freshness.read().generation
        assertEquals(Result.success(), worker(generation, started, early.id).doWork())
        assertEquals(1, service.requests)
        assertEquals(now, freshness.read().lastSuccess)
        assertEquals(regular.id, awaitRegular(started + HOUR).id)

        scheduler.foreground()
        assertTrue(activeEarlyWork().all { it.id == early.id })
    }

    @Test fun retriesKeepTheHourlyOverrideAndYieldToTheRegularDeadline() = runBlocking {
        setStoredModeAndSuccess(null)
        binary.apply(0, full(1, listOf(1)).inputStream())
        service.onRevision = { throw IOException("offline") }
        scheduler.onCreate(owner)
        val started = now
        val initial = awaitRegular(started)
        val generation = freshness.read().generation
        worker(generation, id = initial.id).doWork()
        val regularAt = started + HOUR
        assertEquals(initial.id, awaitRegular(regularAt).id)
        for (failure in 1..5) {
            val state = freshness.read()
            val retry = requireNotNull(state.retryAt)
            val base = MINUTE shl (failure - 1)
            assertTrue(retry - now in base..(base + base / 4))
            assertEquals(retry, activeEarlyWork().single().nextScheduleTimeMillis)
            now = retry
            val early = activeEarlyWork().single()
            worker(generation, retry, early.id).doWork()
            workManager.cancelWorkById(early.id).await()
            assertEquals(regularAt, freshness.read().regularAt)
            assertEquals(1L, binary.revision())
        }
        assertNull(freshness.read().retryAt)
        assertTrue(activeEarlyWork().size <= 1)

        now = regularAt
        worker(generation, id = initial.id).doWork()
        val nextRegularAt = regularAt + HOUR
        assertEquals(initial.id, awaitRegular(nextRegularAt).id)
        val scheduledRetries = activeEarlyWork()
        assertEquals("Expected one retry after the hourly failure", 1, scheduledRetries.size)
        val nextRetry = scheduledRetries.single()
        assertTrue(nextRetry.nextScheduleTimeMillis - now in MINUTE..(MINUTE + MINUTE / 4))

        service.onRevision = {}
        now = nextRetry.nextScheduleTimeMillis
        worker(generation, now, nextRetry.id).doWork()
        workManager.cancelWorkById(nextRetry.id).await()
        assertEquals(now, freshness.read().lastSuccess)
        assertEquals(0, freshness.read().failures)
        assertEquals(initial.id, awaitRegular(nextRegularAt).id)
        assertTrue(activeEarlyWork().isEmpty())
    }

    @Test fun failedForegroundCatchUpRestartsRetryBackoff() = runBlocking {
        setStoredModeAndSuccess(null)
        service.onRevision = { throw IOException("offline") }
        scheduler.onCreate(owner)
        val started = now
        val regular = awaitRegular(started)
        val generation = freshness.read().generation
        worker(generation, id = regular.id).doWork()
        val pendingRetry = activeEarlyWork().single()

        now += MINUTE / 2
        scheduler.foreground()
        val catchUp = activeEarlyWork().single()
        assertNotEquals(pendingRetry.id, catchUp.id)
        assertEquals(now, catchUp.nextScheduleTimeMillis)
        assertEquals(regular.id, awaitRegular(started + HOUR).id)

        worker(generation, now, catchUp.id).doWork()
        workManager.cancelWorkById(catchUp.id).await()

        assertEquals(2, service.requests)
        val delay = activeEarlyWork().single().nextScheduleTimeMillis - now
        assertTrue("Expected a 60–75 second retry after catch-up, got ${delay}ms", delay in MINUTE..(MINUTE + MINUTE / 4))
        assertEquals(regular.id, awaitRegular(now + HOUR).id)
    }

    @Test fun retryAtExactlyTheRegularDeadlineIsNotEnqueued() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.onCreate(owner)
        val start = now
        val regular = awaitRegular(start)
        val firstDelay = SegmentSkipRetryDelay(Random(7)).millis(1)
        service.onRevision = {
            now = start + HOUR - firstDelay
            throw IOException("offline")
        }

        worker(freshness.read().generation, id = regular.id).doWork()

        assertEquals(start + HOUR, freshness.read().regularAt)
        assertTrue(activeEarlyWork().isEmpty())
    }

    @Test fun lateRetryAndRegularWorkerMakeOneRequest() = runBlocking {
        setStoredModeAndSuccess(null)
        service.onRevision = { throw IOException("offline") }
        scheduler.onCreate(owner)
        val regular = awaitRegular(now)
        val generation = freshness.read().generation
        worker(generation, id = regular.id).doWork()
        val failed = freshness.read()
        val retry = requireNotNull(failed.retryAt)
        val early = activeEarlyWork().single()
        now = requireNotNull(failed.regularAt) + 1
        val started = now
        val requestStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        service.onRevision = {
            requestStarted.complete(Unit)
            release.await()
        }
        val lateRetry = async { worker(generation, retry, early.id).doWork() }
        withTimeout(5_000) { requestStarted.await() }
        val lateRegular = async { worker(generation, id = regular.id).doWork() }
        scheduler.foreground()
        release.complete(Unit)
        withTimeout(5_000) {
            lateRetry.await()
            lateRegular.await()
        }
        assertEquals(2, service.requests)
        assertEquals(started + HOUR, freshness.read().regularAt)
        assertNull(freshness.read().retryAt)
    }

    @Test fun realWorkManagerKeepsTheRegularOverrideAfterAWorkerFinishes() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.onCreate(owner)
        val start = now
        val regular = awaitRegular(start)
        service.onRevision = { now += 10 * MINUTE }
        val testDriver = requireNotNull(WorkManagerTestInitHelper.getTestDriver(context))
        testDriver.setAllConstraintsMet(regular.id)
        testDriver.setPeriodDelayMet(regular.id)
        withTimeout(5_000) {
            workManager.getWorkInfosForUniqueWorkFlow(REGULAR).first { items ->
                items.singleOrNull()?.let { it.state == WorkInfo.State.ENQUEUED && it.nextScheduleTimeMillis == start + HOUR } == true
            }
        }
        assertEquals(regular.generation + 1, awaitRegular(start + HOUR).generation)
        assertEquals(1, service.requests)
        assertEquals(start + 10 * MINUTE, freshness.read().lastSuccess)
    }

    @Test fun startupDuringHourlyDownloadLetsTheWorkerSetItsOwnDeadline() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.foreground()
        val regular = awaitRegular(now)
        val early = activeEarlyWork().single()
        val start = now
        service.onRevision = {
            scheduler.onCreate(owner)
            // Startup removes the pending catch-up after checking the hourly schedule.
            withTimeout(5_000) {
                workManager.getWorkInfoByIdFlow(early.id).first { it?.state == WorkInfo.State.CANCELLED }
            }
            now += 10 * MINUTE
        }

        val driver = requireNotNull(WorkManagerTestInitHelper.getTestDriver(context))
        driver.setAllConstraintsMet(regular.id)
        driver.setPeriodDelayMet(regular.id)

        val next = awaitRegular(start + HOUR)
        assertEquals(1, service.requests)
        assertEquals(start + 10 * MINUTE, freshness.read().lastSuccess)
        assertEquals(regular.generation + 1, next.generation)
    }

    @Test fun startupRecreatesRegularAndRetryWorkFromPersistedDeadlines() = runBlocking {
        setStoredModeAndSuccess(now - MINUTE)
        val before = freshness.read()
        val regularAt = now + 30 * MINUTE
        val retryAt = now + MINUTE
        freshness.update(before.generation) { it.copy(regularAt = regularAt, retryAt = retryAt, failures = 1) }
        newScheduler().onCreate(owner)
        awaitRegular(regularAt)
        withTimeout(5_000) {
            val work = workManager.getWorkInfosByTagFlow(EARLY).first { items -> items.any { !it.state.isFinished } }
            assertEquals(retryAt, work.single().nextScheduleTimeMillis)
        }
        assertEquals(0, service.requests)
    }

    @Test fun enablingAfterStartupSchedulesRegularWork() = runBlocking {
        val previous = PeriodicWorkRequestBuilder<SegmentSkipDatasetWorker>(1, TimeUnit.HOURS)
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        workManager.enqueueUniquePeriodicWork(REGULAR, ExistingPeriodicWorkPolicy.KEEP, previous).await()
        scheduler.onCreate(owner)
        withTimeout(5_000) {
            workManager.getWorkInfoByIdFlow(previous.id).first { it?.state == WorkInfo.State.CANCELLED }
        }

        preferences.setMode(SegmentSkipMode.ALWAYS_ASK)

        assertNotEquals(previous.id, awaitRegular(now).id)
    }

    @Test fun disablingCancelsRetryAndRapidReenableRejectsPreviousOwner() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.onCreate(owner)
        val first = awaitRegular(now)
        val generation = freshness.read().generation
        val revisionStarted = CompletableDeferred<Unit>()
        val abandoned = CompletableDeferred<Unit>()
        service.onRevision = {
            revisionStarted.complete(Unit)
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                abandoned.complete(Unit)
            }
        }
        val old = async { worker(generation, id = first.id).doWork() }
        withTimeout(5_000) { revisionStarted.await() }
        preferences.setMode(SegmentSkipMode.OFF)
        preferences.setMode(SegmentSkipMode.ALWAYS_SKIP)
        withTimeout(5_000) {
            abandoned.await()
            old.join()
        }
        val reenabled = freshness.read().generation
        assertTrue(reenabled > generation)
        assertEquals(Result.success(), worker(generation).doWork())
        service.onRevision = { throw IOException("offline") }
        val regular = awaitRegular(now)
        worker(reenabled, id = regular.id).doWork()
        assertEquals(2, service.requests)
        assertNotNull(freshness.read().retryAt)
        assertTrue(activeEarlyWork().isNotEmpty())

        preferences.setMode(SegmentSkipMode.OFF)
        withTimeout(5_000) {
            workManager.getWorkInfosByTagFlow(EARLY).first { items -> items.none { !it.state.isFinished } }
            workManager.getWorkInfosForUniqueWorkFlow(REGULAR).first { items -> items.none { !it.state.isFinished } }
        }
        assertNull(freshness.read().retryAt)
        assertNull(freshness.read().regularAt)
    }

    @Test fun rapidOffOnDuringDownloadCannotPublishPreviousSnapshot() = runBlocking {
        setStoredModeAndSuccess(null)
        scheduler.onCreate(owner)
        val regular = awaitRegular(now)
        val oldGeneration = freshness.read().generation
        service.latest = 1
        val call = mock<Call<ResponseBody>>()
        val downloadStarted = CompletableDeferred<Callback<ResponseBody>>()
        val cancelled = CompletableDeferred<Unit>()
        doAnswer {
            downloadStarted.complete(it.getArgument(0))
            null
        }.whenever(call).enqueue(any())
        doAnswer {
            cancelled.complete(Unit)
            null
        }.whenever(call).cancel()
        service.download = { call }
        val oldCheck = async { worker(oldGeneration, id = regular.id).doWork() }
        val callback = withTimeout(5_000) { downloadStarted.await() }

        preferences.setMode(SegmentSkipMode.OFF)
        preferences.setMode(SegmentSkipMode.ALWAYS_SKIP)
        withTimeout(5_000) {
            cancelled.await()
            oldCheck.join()
        }
        callback.onResponse(call, Response.success(full(1, listOf(1)).toResponseBody()))

        verify(call, atLeastOnce()).cancel()
        assertEquals(listOf(0L), service.binaryRequests)
        assertFalse(File(context.filesDir, "sponsor-prefixes.bin").exists())
        assertNull(freshness.read().lastSuccess)
        assertNull(freshness.read().retryAt)
    }

    @Test fun retryDelayCapsAtFiveHours() {
        val delay = SegmentSkipRetryDelay(Random(9))
        assertTrue(delay.millis(1) in MINUTE..(MINUTE + MINUTE / 4))
        assertEquals(5 * HOUR, delay.millis(20))
    }

    private fun schedulerWithFailedPeriodicUpdates(): SegmentSkipDatasetScheduler {
        val unavailable = spy(workManager)
        doThrow(IllegalStateException("scheduler unavailable"))
            .whenever(unavailable).enqueueUniquePeriodicWork(any(), any(), any())
        return newScheduler(unavailable)
    }

    private fun newScheduler(workManager: WorkManager = this.workManager) = SegmentSkipDatasetScheduler(
        workManager, feature, preferences, freshness, binary,
        SegmentSkipDatasetSync(service, binary, mock(), mock()), SegmentSkipRetryDelay(Random(7)), appScope, dispatchers,
    )

    private suspend fun setStoredModeAndSuccess(last: Long?) {
        preferences.setMode(SegmentSkipMode.ALWAYS_SKIP)
        val state = freshness.read()
        freshness.update(state.generation) { it.copy(lastSuccess = last, requestedAt = null) }
    }

    private suspend fun awaitRegular(at: Long): WorkInfo {
        var observed = emptyList<WorkInfo>()
        val regular = withTimeoutOrNull(5_000) {
            workManager.getWorkInfosForUniqueWorkFlow(REGULAR).first { items ->
                observed = items
                items.any { !it.state.isFinished && it.nextScheduleTimeMillis == at }
            }.single { !it.state.isFinished }
        }
        return regular ?: throw AssertionError(
            "Expected regular work at $at. Persisted schedule: ${freshness.read()}. " +
                "Observed regular work (state, timestamp): ${observed.map { it.state to it.nextScheduleTimeMillis }}",
        )
    }

    private suspend fun activeEarlyWork() = workManager.getWorkInfosByTagFlow(EARLY).first().filter { !it.state.isFinished }

    private fun worker(generation: Long? = null, early: Long? = null, id: UUID = UUID.randomUUID()) =
        TestListenableWorkerBuilder<SegmentSkipDatasetWorker>(context)
            .setId(id)
            .setInputData(
                workDataOf(WORK_GENERATION to (generation ?: -1L), WORK_EARLY_AT to (early ?: -1L)),
            )
            .build()
            .also {
                it.scheduler = scheduler
                it.dispatchers = dispatchers
            }

    private class RevisionService : SegmentSkipDatasetService {
        var requests = 0
        var latest = 0L
        var onRevision: suspend () -> Unit = {}
        var download: () -> Call<ResponseBody> = { error("Unexpected dataset download") }
        val binaryRequests = mutableListOf<Long>()

        override suspend fun revision(): SegmentSkipRevisionResponse {
            requests++
            onRevision()
            return SegmentSkipRevisionResponse(latest)
        }

        override fun binaryHashPrefixes(revision: Long): Call<ResponseBody> {
            binaryRequests += revision
            return download()
        }
    }

    private companion object {
        const val REGULAR = "sponsor_dataset_regular"
        const val EARLY = "sponsor_dataset_early"
        const val HOUR = 3_600_000L
        const val MINUTE = 60_000L
    }
}
