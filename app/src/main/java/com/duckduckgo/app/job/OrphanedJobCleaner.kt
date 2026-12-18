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

package com.duckduckgo.app.job

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.ProcessName
import com.duckduckgo.app.pixels.AppPixelName.WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT
import com.duckduckgo.app.pixels.AppPixelName.WORK_MANAGER_JOB_LIMIT_EXCEEDED_DAILY
import com.duckduckgo.app.pixels.AppPixelName.WORK_MANAGER_ORPHANED_JOBS_BY_WORKER
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.LogPriority.WARN
import logcat.logcat
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

// The scheduling callback runs inside WorkManager's transaction. Querying work there would block its own executor.
@SingleIn(AppScope::class)
class OrphanedJobCleaner @Inject constructor(
    private val context: Context,
    private val pixel: Lazy<Pixel>,
    @ProcessName private val processName: String,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
) {

    private val started = AtomicBoolean(false)

    fun onJobLimitExceeded() {
        if (!started.compareAndSet(false, true)) return
        appCoroutineScope.launch(dispatcherProvider.io()) {
            val result = try {
                cancelOrphans()
            } catch (e: Exception) {
                logcat(WARN) { "Unable to scan WorkManager jobs: ${e.javaClass.simpleName}" }
                Result(Scan.PENDING_JOBS_UNAVAILABLE, emptyMap())
            }
            logcat(WARN) {
                "JobScheduler limit exceeded, cancellation requests=${result.cancellations.toBucket()}, scan=${result.scan}"
            }
            try {
                report(result)
            } catch (e: Exception) {
                logcat(WARN) { "Unable to report orphaned jobs: ${e.javaClass.simpleName}" }
            }
            reportByWorker(result)
        }
    }

    private fun cancelOrphans(): Result {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        val jobs = workManagerJobs(scheduler)
        val workManager = WorkManager.getInstance(context)
        val cancellations = mutableMapOf<Group, Int>()
        var scan = Scan.OK
        for ((workSpecId, generations) in jobs.groupBy { it.workSpecId }) {
            val info = try {
                workManager.getWorkInfoById(workSpecId).get()
            } catch (_: Exception) {
                scan = Scan.PARTIAL
                continue
            }
            for (job in generations) {
                val reason = job.obsoleteReason(info) ?: continue
                try {
                    // Android may have reassigned the numeric ID while WorkManager was reading its database.
                    if (job.scheduler.getPendingJob(job.id)?.asWorkJob(job.scheduler) != job) continue
                    val group = Group(info?.let { JobWorker.fromTags(it.tags) } ?: JobWorker.UNKNOWN, reason)
                    job.scheduler.cancel(job.id)
                    cancellations[group] = (cancellations[group] ?: 0) + 1
                } catch (_: Exception) {
                    scan = Scan.PARTIAL
                }
            }
        }
        return Result(scan, cancellations)
    }

    private fun workManagerJobs(scheduler: JobScheduler): List<WorkJob> {
        val jobsByScheduler: List<Pair<JobScheduler, List<JobInfo>>> = if (Build.VERSION.SDK_INT >= 34) {
            scheduler.pendingJobsInAllNamespaces.map { (namespace, jobs) ->
                (if (namespace.isNullOrEmpty()) scheduler else scheduler.forNamespace(namespace)) to jobs
            }
        } else {
            listOf(scheduler to scheduler.allPendingJobs)
        }
        return jobsByScheduler.flatMap { (jobScheduler, jobs) ->
            jobs.mapNotNull { it.asWorkJob(jobScheduler) }
        }
    }

    private fun JobInfo.asWorkJob(scheduler: JobScheduler): WorkJob? {
        if (service != ComponentName(context.packageName, WORK_MANAGER_JOB_SERVICE)) return null
        val rawId = extras.getString(EXTRA_WORK_SPEC_ID) ?: return null
        val workSpecId = runCatching { UUID.fromString(rawId) }.getOrNull() ?: return null
        if (workSpecId.toString() != rawId) return null
        val generation = extras.getInt(EXTRA_WORK_SPEC_GENERATION, -1)
        if (generation < 0) return null
        return WorkJob(scheduler, id, workSpecId, generation)
    }

    private fun report(result: Result) {
        val params = mapOf(
            PARAM_ORPHANS to result.cancellations.toBucket(),
            PARAM_SCAN to result.scan.pixelValue,
            PARAM_PROCESS_NAME to processName.toPixelValue(),
        )
        pixel.value.fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT, params)
        pixel.value.fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_DAILY, params, type = Daily())
    }

    private fun reportByWorker(result: Result) {
        val processValue = processName.toPixelValue()
        for ((group, count) in result.cancellationsByGroup) {
            try {
                pixel.value.fire(
                    WORK_MANAGER_ORPHANED_JOBS_BY_WORKER,
                    mapOf(
                        PARAM_WORKER to group.worker.pixelValue,
                        PARAM_REASON to group.reason.pixelValue,
                        PARAM_JOBS_IN_GROUP to count.toGroupBucket(),
                        PARAM_PROCESS_NAME to processValue,
                    ),
                )
            } catch (e: Exception) {
                logcat(WARN) { "Unable to report orphaned jobs by worker: ${e.javaClass.simpleName}" }
            }
        }
    }

    private fun String.toPixelValue(): String = when (this) {
        "main", ":vpn", ":pir", ":autofill", ":fire", "ERROR" -> this
        else -> "UNKNOWN"
    }

    private fun Int.toGroupBucket(): String = when {
        this == 1 -> "1"
        this <= 5 -> "2_to_5"
        this <= 20 -> "6_to_20"
        else -> "over_20"
    }

    private fun Int.toBucket(): String = when {
        this == 0 -> "none"
        this <= 50 -> "1_to_50"
        this <= 80 -> "51_to_80"
        else -> "over_80"
    }

    private data class WorkJob(
        val scheduler: JobScheduler,
        val id: Int,
        val workSpecId: UUID,
        val generation: Int,
    ) {
        fun obsoleteReason(info: WorkInfo?): Reason? = when {
            info == null -> Reason.MISSING_WORK
            info.state.isFinished -> Reason.FINISHED_WORK
            // An update can advance WorkInfo.generation while an older generation is still running.
            info.state == WorkInfo.State.ENQUEUED && generation < info.generation -> Reason.SUPERSEDED_GENERATION
            else -> null
        }
    }

    private enum class Reason(val pixelValue: String) {
        SUPERSEDED_GENERATION("superseded_generation"),
        FINISHED_WORK("finished_work"),
        MISSING_WORK("missing_work"),
    }

    private data class Group(val worker: JobWorker, val reason: Reason)

    private enum class Scan(val pixelValue: String) {
        OK("ok"),
        PARTIAL("partial"),
        PENDING_JOBS_UNAVAILABLE("pending_jobs_unavailable"),
    }

    private data class Result(val scan: Scan, val cancellationsByGroup: Map<Group, Int>) {
        val cancellations: Int = cancellationsByGroup.values.sum()
    }

    private companion object {
        const val WORK_MANAGER_JOB_SERVICE = "androidx.work.impl.background.systemjob.SystemJobService"
        const val EXTRA_WORK_SPEC_ID = "EXTRA_WORK_SPEC_ID"
        const val EXTRA_WORK_SPEC_GENERATION = "EXTRA_WORK_SPEC_GENERATION"
        const val PARAM_ORPHANS = "orphaned_jobs"
        const val PARAM_JOBS_IN_GROUP = "jobs_in_group"
        const val PARAM_WORKER = "worker"
        const val PARAM_REASON = "reason"
        const val PARAM_SCAN = "scan"
        const val PARAM_PROCESS_NAME = "process_name"
    }
}
