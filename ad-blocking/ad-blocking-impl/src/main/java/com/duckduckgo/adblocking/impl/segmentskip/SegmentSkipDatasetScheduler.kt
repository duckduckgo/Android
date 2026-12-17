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

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.lifecycle.LifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.duckduckgo.adblocking.impl.di.AdBlockingPreferences
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.codegen.annotations.ContributesWorker
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.random.Random

@ContributesWorker(AppScope::class)
class SegmentSkipDatasetWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    @Inject lateinit var scheduler: SegmentSkipDatasetScheduler

    @Inject lateinit var dispatchers: DispatcherProvider

    override suspend fun doWork(): Result = withContext(dispatchers.io()) {
        val generation = inputData.getLong(WORK_GENERATION, -1)
        if (generation < 0) return@withContext Result.success()
        val earlyAt = inputData.getLong(WORK_EARLY_AT, -1).takeIf { it >= 0 }
        try {
            scheduler.runCheck(id, generation, earlyAt)
            Result.success()
        } catch (_: IOException) {
            // A failed state write must leave WorkManager able to reconcile on a later wake-up.
            Result.retry()
        }
    }
}

@ContributesIntoSet(scope = AppScope::class, binding = binding<MainProcessLifecycleObserver>())
@SingleIn(AppScope::class)
class SegmentSkipDatasetScheduler @Inject constructor(
    private val workManager: WorkManager,
    private val feature: SegmentSkipFeature,
    private val preferences: SegmentSkipUserPreferences,
    private val freshness: SegmentSkipDatasetFreshness,
    private val binary: SegmentSkipBinaryStore,
    private val sync: SegmentSkipDatasetSync,
    private val retryDelay: SegmentSkipRetryDelay,
    @AppCoroutineScope private val scope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : MainProcessLifecycleObserver {
    private val gate = Mutex()

    @Volatile private var active: ActiveCheck? = null

    override fun onCreate(owner: LifecycleOwner) {
        scope.launch(dispatchers.io()) {
            var previous: Boolean? = null
            combine(preferences.modeFlow(), feature.availableFlow(), freshness.generations) { mode, available, generation ->
                (available && mode != SegmentSkipMode.OFF) to generation
            }.distinctUntilChanged().collect { (enabled, generation) ->
                while (true) {
                    try {
                        reconcile(enabled, generation, previous == false)
                        previous = enabled
                        break
                    } catch (_: IOException) {
                        delay(1_000)
                    }
                }
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        if (active != null) return
        scope.launch(dispatchers.io()) { foreground() }
    }

    internal suspend fun foreground() {
        try {
            requestCatchUp()
        } catch (_: IOException) {
            // The regular worker can still recover when the preferences store becomes readable.
        }
    }

    private suspend fun reconcile(enabled: Boolean, generation: Long, newlyAvailable: Boolean) = gate.withLock {
        val state = freshness.read()
        if (state.generation != generation || enabled != isEnabled()) return@withLock
        if (active?.generation != generation || !enabled) active?.job?.cancel()
        LEGACY_WORK.forEach { workManager.cancelUniqueWork(it).await() }
        if (enabled) {
            val current = freshness.update(generation) {
                val seeded = seed(it)
                if (newlyAvailable && it.regularAt == null && it.requestedAt == null) {
                    seeded.copy(requestedAt = freshness.now())
                } else {
                    seeded
                }
            }
            if (current != null) schedule(current)
        } else {
            if (state.regularAt != null) freshness.update(generation) { it.resetForMode(enabled = false) }
            workManager.cancelUniqueWork(REGULAR_WORK).await()
            workManager.cancelAllWorkByTag(EARLY_WORK).await()
        }
    }

    private suspend fun requestCatchUp() = gate.withLock {
        if (!isEnabled() || active != null) return@withLock
        val state = freshness.read()
        if (!freshness.isStale(state, binary)) return@withLock
        val current = freshness.update(state.generation) {
            seed(it).copy(requestedAt = it.requestedAt ?: freshness.now())
        }
        if (current != null) schedule(current)
    }

    internal suspend fun runCheck(id: UUID, generation: Long, earlyAt: Long?) {
        val job = requireNotNull(currentCoroutineContext()[Job])
        var regularScheduled = false
        try {
            while (true) {
                val previous = gate.withLock {
                    if (!isEnabled()) return
                    val state = freshness.read()
                    if (state.generation != generation) return
                    if (earlyAt != null && state.earlyAt != earlyAt) {
                        // A catch-up can finish its download but still need to retry scheduling.
                        if (state.regularAt != null && active == null) schedule(state, id)
                        return
                    }
                    active?.let { return@withLock it.job }
                    val started = freshness.now()
                    val regular = state.regularAt?.let { it <= started } ?: true
                    val requested = state.requestedAt?.let { it <= started } ?: false
                    val retry = earlyAt != null && earlyAt <= started
                    if (!regular && !requested && !retry) {
                        schedule(state, id, rearmEarly = earlyAt != null)
                        return
                    }
                    val claimed = freshness.update(generation) {
                        if (regular || requested) {
                            it.copy(regularAt = freshness.now() + HOUR, requestedAt = null, retryAt = null, failures = 0)
                        } else {
                            it
                        }
                    } ?: return
                    active = ActiveCheck(id, generation, job)
                    if (regular || requested) regularScheduled = scheduleRegular(claimed, id, deadlineChanged = true)
                    null
                }
                if (previous == null) break
                previous.join()
            }

            val successful = try {
                verifyOwner(generation)
                sync.sync(
                    verifyOwner = { verifyOwner(generation) },
                    publishIfOwned = { publish -> freshness.publishIfEnabled(generation, feature, publish) },
                )
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            gate.withLock {
                if (!isEnabled()) return@withLock
                val state = freshness.update(generation) {
                    val now = freshness.now()
                    if (successful) {
                        it.copy(lastSuccess = now, retryAt = null, failures = 0)
                    } else {
                        val failures = (it.failures + 1).coerceAtMost(MAX_FAILURES)
                        val retryAt = now + retryDelay.millis(failures)
                        it.copy(retryAt = retryAt.takeIf { due -> due < requireNotNull(it.regularAt) }, failures = failures)
                    }
                }
                if (state != null) schedule(state, id, regularScheduled = regularScheduled)
            }
        } finally {
            withContext(NonCancellable) {
                gate.withLock {
                    if (active?.job == job) active = null
                }
            }
        }
    }

    private suspend fun verifyOwner(generation: Long) {
        if (!owns(generation)) throw CancellationException()
    }

    private suspend fun owns(generation: Long) = isEnabled() && freshness.read().generation == generation

    private suspend fun isEnabled(): Boolean {
        if (!feature.isAvailable()) return false
        val mode = preferences.modeFlow().firstOrNull() ?: return false
        return mode != SegmentSkipMode.OFF
    }

    private fun seed(state: DatasetSchedule): DatasetSchedule {
        if (state.regularAt != null) return state
        val now = freshness.now()
        val last = state.lastSuccess?.takeIf { it in 1..now }
        val regularAt = if (state.requestedAt != null || last == null) now else last + HOUR
        return state.copy(regularAt = regularAt)
    }

    private suspend fun schedule(
        state: DatasetSchedule,
        workerId: UUID? = null,
        rearmEarly: Boolean = false,
        regularScheduled: Boolean = false,
    ) {
        if (!owns(state.generation)) return
        val regularReady = regularScheduled || scheduleRegular(state, workerId)
        scheduleEarly(state, workerId ?: active?.id, rearmEarly, cancelStale = regularReady)
        // Only a worker can ask WorkManager to retry. Startup would poll every second.
        if (!regularReady && workerId != null) throw IOException("Could not schedule the regular dataset check")
    }

    private suspend fun scheduleEarly(state: DatasetSchedule, runningId: UUID?, rearmEarly: Boolean, cancelStale: Boolean) {
        val early = state.earlyAt
        val name = early?.let { "$EARLY_WORK-${state.generation}-$it" }
        val work = workManager.getWorkInfosByTagFlow(EARLY_WORK).firstOrNull()
            ?: throw IOException("WorkManager did not return the dataset work list")
        // Pending early work is the recovery path until the hourly request is confirmed.
        if (cancelStale) {
            work.filter { !it.state.isFinished && it.id != runningId && name !in it.tags }
                .forEach { workManager.cancelWorkById(it.id).await() }
        }
        if (early == null || name == null) return
        val alreadyScheduled = work.any { !it.state.isFinished && name in it.tags && !(rearmEarly && it.id == runningId) }
        if (!alreadyScheduled && owns(state.generation)) {
            val request = OneTimeWorkRequestBuilder<SegmentSkipDatasetWorker>()
                .setInputData(workDataOf(WORK_GENERATION to state.generation, WORK_EARLY_AT to early))
                .setInitialDelay((early - freshness.now()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .setConstraints(NETWORK_CONSTRAINTS)
                .addTag(EARLY_WORK)
                .addTag(name)
                .build()
            val uniqueName = if (rearmEarly) "$name-after-$runningId" else name
            workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request).await()
        }
    }

    private suspend fun hasRegularWork(state: DatasetSchedule, workerId: UUID?): Boolean {
        val work = workManager.getWorkInfosForUniqueWorkFlow(REGULAR_WORK).firstOrNull()
            ?: throw IOException("WorkManager did not return the regular dataset work")
        return work.any {
            if (state.regularTag !in it.tags) return@any false
            when (it.state) {
                WorkInfo.State.ENQUEUED -> true
                // Startup can race the worker that owns the next override. The worker itself must still rearm it.
                WorkInfo.State.RUNNING -> workerId == null
                else -> false
            }
        }
    }

    private suspend fun hasRegularWorkOrFalse(state: DatasetSchedule, workerId: UUID?): Boolean = try {
        hasRegularWork(state, workerId)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend fun scheduleRegular(state: DatasetSchedule, workerId: UUID?, deadlineChanged: Boolean = false): Boolean {
        val deadline = requireNotNull(state.regularAt)
        return try {
            // A failed lookup must not skip the UPDATE that would restore a missing hourly request.
            if (!deadlineChanged && hasRegularWorkOrFalse(state, workerId)) return true
            val request = PeriodicWorkRequestBuilder<SegmentSkipDatasetWorker>(1, TimeUnit.HOURS)
                .setInputData(workDataOf(WORK_GENERATION to state.generation))
                .setConstraints(NETWORK_CONSTRAINTS)
                .setNextScheduleTimeOverride(deadline)
                .addTag(state.regularTag)
                .build()
            workManager.enqueueUniquePeriodicWork(REGULAR_WORK, ExistingPeriodicWorkPolicy.UPDATE, request).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A due check can still run and retry scheduling after the download.
            false
        }
    }

    private val DatasetSchedule.regularTag: String get() = "$REGULAR_WORK-$generation-$regularAt"

    private data class ActiveCheck(val id: UUID, val generation: Long, val job: Job)

    private companion object {
        const val REGULAR_WORK = "sponsor_dataset_regular"
        const val EARLY_WORK = "sponsor_dataset_early"
        val LEGACY_WORK = listOf("sponsor_dataset", "sponsor_dataset_enable", "sponsor_dataset_catch_up")
        val NETWORK_CONSTRAINTS = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }
}

internal data class DatasetSchedule(
    val generation: Long = 0,
    val regularAt: Long? = null,
    val lastSuccess: Long? = null,
    val requestedAt: Long? = null,
    val retryAt: Long? = null,
    val failures: Int = 0,
) {
    val earlyAt: Long? get() = requestedAt ?: retryAt

    fun resetForMode(enabled: Boolean) = DatasetSchedule(
        generation = generation + 1,
        lastSuccess = lastSuccess,
        requestedAt = 0L.takeIf { enabled },
    )
}

@SingleIn(AppScope::class)
class SegmentSkipDatasetFreshness @Inject constructor(
    @AdBlockingPreferences private val dataStore: DataStore<Preferences>,
    private val clock: CurrentTimeProvider,
) {
    internal val generations = dataStore.data.map { it[GENERATION] ?: 0L }.distinctUntilChanged()

    internal fun now() = clock.currentTimeMillis()

    internal suspend fun read(): DatasetSchedule {
        val prefs = dataStore.data.firstOrNull() ?: throw IOException("Dataset schedule preferences are unavailable")
        return prefs.datasetSchedule()
    }

    internal suspend fun isStale(state: DatasetSchedule, binary: SegmentSkipBinaryStore): Boolean {
        val now = now()
        val last = state.lastSuccess ?: return true
        if (last !in 1..now || now - last > HOUR) return true
        return try {
            binary.revision() == 0L
        } catch (_: IOException) {
            true
        }
    }

    internal suspend fun update(generation: Long, change: (DatasetSchedule) -> DatasetSchedule): DatasetSchedule? {
        var changed = false
        val updated = dataStore.edit { prefs ->
            val current = prefs.datasetSchedule()
            if (current.generation == generation) {
                prefs.writeDatasetSchedule(change(current))
                changed = true
            }
        }
        return updated.datasetSchedule().takeIf { changed }
    }

    internal suspend fun publishIfEnabled(generation: Long, feature: SegmentSkipFeature, publish: () -> Unit) {
        // A mode change and snapshot publication must be ordered even when the mode flow conflates OFF and ON.
        dataStore.edit {
            val mvpEnabled = feature.mvpEnabled().isEnabled()
            val available = mvpEnabled || feature.softLaunchEnabled().isEnabled()
            if ((it[GENERATION] ?: 0L) != generation || !available || it.segmentSkipMode(mvpEnabled) == SegmentSkipMode.OFF) {
                throw CancellationException()
            }
            publish()
        }
    }
}

class SegmentSkipRetryDelay internal constructor(private val jitter: Random) {
    @Inject constructor() : this(Random.Default)

    internal fun millis(failures: Int): Long {
        val base = (TimeUnit.MINUTES.toMillis(1) shl (failures - 1).coerceIn(0, MAX_FAILURES - 1)).coerceAtMost(MAX_RETRY)
        return jitter.nextLong(base, minOf(MAX_RETRY, base + base / 4) + 1)
    }
}

internal fun MutablePreferences.resetSegmentSkipSchedule(enabled: Boolean) = writeDatasetSchedule(datasetSchedule().resetForMode(enabled))

private fun Preferences.datasetSchedule() = DatasetSchedule(
    generation = this[GENERATION] ?: 0,
    regularAt = this[REGULAR_AT],
    lastSuccess = this[LAST_CHECK],
    requestedAt = this[REQUESTED_AT],
    retryAt = this[RETRY_AT],
    failures = this[FAILURES] ?: 0,
)

private fun MutablePreferences.writeDatasetSchedule(state: DatasetSchedule) {
    this[GENERATION] = state.generation
    this[FAILURES] = state.failures
    setOrRemove(REGULAR_AT, state.regularAt)
    setOrRemove(LAST_CHECK, state.lastSuccess)
    setOrRemove(REQUESTED_AT, state.requestedAt)
    setOrRemove(RETRY_AT, state.retryAt)
}

private fun MutablePreferences.setOrRemove(key: Preferences.Key<Long>, value: Long?) {
    if (value == null) remove(key) else this[key] = value
}

private val HOUR = TimeUnit.HOURS.toMillis(1)
private val MAX_RETRY = TimeUnit.HOURS.toMillis(5)
private const val MAX_FAILURES = 10
private val LAST_CHECK = longPreferencesKey("sponsor_dataset_last_check")
private val GENERATION = longPreferencesKey("sponsor_dataset_schedule_generation")
private val REGULAR_AT = longPreferencesKey("sponsor_dataset_regular_at")
private val REQUESTED_AT = longPreferencesKey("sponsor_dataset_requested_at")
private val RETRY_AT = longPreferencesKey("sponsor_dataset_retry_at")
private val FAILURES = intPreferencesKey("sponsor_dataset_failures")
internal const val WORK_GENERATION = "schedule_generation"
internal const val WORK_EARLY_AT = "early_at"
