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
import androidx.work.WorkManager
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.ProcessName
import com.duckduckgo.app.pixels.AppPixelName.WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT
import com.duckduckgo.app.pixels.AppPixelName.WORK_MANAGER_JOB_LIMIT_EXCEEDED_DAILY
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

/**
 * Frees JobScheduler slots held by WorkManager jobs whose work no longer exists, so that WorkManager can schedule
 * the work it does track instead of failing with "job limit exceeded". Work that is still tracked is rescheduled by
 * WorkManager itself on the next start, because its reconciliation notices the jobs that are missing. Within the
 * current process, delayed, constrained or periodic work that failed to schedule stays unscheduled until then.
 *
 * Runs at most once per process, however many work specs fail to schedule. Any failure leaves the jobs untouched.
 */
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
                Result(Scan.PENDING_JOBS_UNAVAILABLE, orphans = 0)
            }
            logcat(WARN) { "JobScheduler limit exceeded, ${result.orphans} orphaned WorkManager jobs, scan=${result.scan}" }
            try {
                report(result)
            } catch (e: Exception) {
                logcat(WARN) { "Unable to report orphaned jobs: ${e.javaClass.simpleName}" }
            }
        }
    }

    private fun cancelOrphans(): Result {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        val jobs = workManagerJobs(scheduler)
        val workManager = WorkManager.getInstance(context)
        val orphans = jobs.filter { !it.isTracked(workManager) }
        orphans.forEach { job ->
            try {
                job.scheduler.cancel(job.id)
            } catch (e: Exception) {
                logcat(WARN) { "Unable to cancel orphaned job: ${e.javaClass.simpleName}" }
            }
        }
        return Result(Scan.OK, orphans.size)
    }

    private fun workManagerJobs(scheduler: JobScheduler): List<WorkJob> {
        val jobsByScheduler: List<Pair<JobScheduler, List<JobInfo>>> = if (Build.VERSION.SDK_INT >= 34) {
            scheduler.pendingJobsInAllNamespaces.map { (namespace, jobs) ->
                (if (namespace.isNullOrEmpty()) scheduler else scheduler.forNamespace(namespace)) to jobs
            }
        } else {
            listOf(scheduler to scheduler.allPendingJobs)
        }
        val service = ComponentName(context.packageName, WORK_MANAGER_JOB_SERVICE)
        return jobsByScheduler.flatMap { (jobScheduler, jobs) ->
            jobs.filter { it.service == service }.map { WorkJob(jobScheduler, it.id, it.extras.getString(EXTRA_WORK_SPEC_ID)) }
        }
    }

    private fun WorkJob.isTracked(workManager: WorkManager): Boolean {
        val id = workSpecId?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return false
        return try {
            val info = workManager.getWorkInfoById(id).get()
            info != null && !info.state.isFinished
        } catch (e: Exception) {
            logcat(WARN) { "Unable to read work state, keeping its job: ${e.javaClass.simpleName}" }
            true
        }
    }

    private fun report(result: Result) {
        val params = mapOf(
            PARAM_ORPHANS to result.orphans.toBucket(),
            PARAM_SCAN to result.scan.pixelValue,
            PARAM_PROCESS_NAME to processName,
        )
        pixel.value.fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_COUNT, params)
        pixel.value.fire(WORK_MANAGER_JOB_LIMIT_EXCEEDED_DAILY, params, type = Daily())
    }

    private fun Int.toBucket(): String = when {
        this == 0 -> "none"
        this <= 50 -> "1_to_50"
        this <= 80 -> "51_to_80"
        else -> "over_80"
    }

    private class WorkJob(val scheduler: JobScheduler, val id: Int, val workSpecId: String?)

    private enum class Scan(val pixelValue: String) { OK("ok"), PENDING_JOBS_UNAVAILABLE("pending_jobs_unavailable") }

    private data class Result(val scan: Scan, val orphans: Int)

    private companion object {
        const val WORK_MANAGER_JOB_SERVICE = "androidx.work.impl.background.systemjob.SystemJobService"
        const val EXTRA_WORK_SPEC_ID = "EXTRA_WORK_SPEC_ID"
        const val PARAM_ORPHANS = "orphaned_jobs"
        const val PARAM_SCAN = "scan"
        const val PARAM_PROCESS_NAME = "process_name"
    }
}
