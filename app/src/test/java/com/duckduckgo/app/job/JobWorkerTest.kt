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

import androidx.work.ListenableWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class JobWorkerTest {

    private val known = JobWorker.entries.filter { it.className != null }

    @Test
    fun whenWorkerIsListedThenItsClassStillExistsAndIsAWorker() {
        known.forEach { worker ->
            val clazz = Class.forName(worker.className!!)
            assertTrue("${worker.className} is not a worker", ListenableWorker::class.java.isAssignableFrom(clazz))
        }
    }

    @Test
    fun whenWorkersAreListedThenClassNamesAndPixelValuesAreUnique() {
        assertEquals(known.size, known.map { it.className }.toSet().size)
        assertEquals(JobWorker.entries.size, JobWorker.entries.map { it.pixelValue }.toSet().size)
    }

    @Test
    fun whenDefinitionDeclaresWorkerEnumThenItMatchesThePixelValues() {
        val definition = File("../PixelDefinitions/pixels/definitions/work_manager.json5").readText()
        val pixel = definition.substring(definition.indexOf("\"m_work_manager_orphaned_jobs_by_worker\""))
        val parameter = pixel.substring(pixel.indexOf("\"key\": \"worker\"")).let { it.substring(0, it.indexOf("\"key\":", startIndex = 1)) }
        val enum = parameter.substringAfter("\"enum\": [").substringBefore("]")
        val declared = Regex("\"([^\"]+)\"").findAll(enum).map { it.groupValues[1] }.toSet()

        assertEquals(JobWorker.entries.map { it.pixelValue }.toSet(), declared)
    }

    @Test
    fun whenTagsContainAKnownWorkerClassThenItsValueIsReturned() {
        val tags = setOf("some-tag", "com.duckduckgo.sync.impl.triggers.SyncBackgroundWorker")

        assertEquals(JobWorker.SYNC_BACKGROUND, JobWorker.fromTags(tags))
    }

    @Test
    fun whenTagsHaveNoKnownWorkerClassThenOtherIsReturned() {
        assertEquals(JobWorker.OTHER, JobWorker.fromTags(setOf("com.example.Unlisted", "tag")))
        assertEquals(JobWorker.OTHER, JobWorker.fromTags(emptySet()))
    }
}
