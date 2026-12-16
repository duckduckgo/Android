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

package androidx.work.impl.background.systemjob

import android.app.job.JobInfo
import android.content.Context
import androidx.work.Clock
import androidx.work.impl.model.WorkSpec

/**
 * Builds the JobInfo WorkManager itself would hand to JobScheduler, so tests track WorkManager's real job shape.
 * Lives in WorkManager's package to reach the internal SystemJobInfoConverter, so an upgrade that moves it fails at compile time.
 */
object WorkManagerJobInfos {

    fun create(context: Context, workSpecId: String, jobId: Int, generation: Int = 0): JobInfo =
        SystemJobInfoConverter(context, Clock { System.currentTimeMillis() }, false)
            .convert(WorkSpec(workSpecId, workerClassName = "worker.Class", generation = generation), jobId)
}
