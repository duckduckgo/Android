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

package com.duckduckgo.duckchat.impl.wideevents

import com.duckduckgo.app.statistics.wideevents.WideEventClient
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DuckAiEntryWideEventDefinitionTest {

    private val bucketValues = setOf(CLOCK_MOVED_BACKWARDS, BELOW_SMALLEST_BUCKET) +
        WideEventClient.DEFAULT_INTERVAL_BUCKETS.map { it.inWholeMilliseconds.toString() }

    @Test
    fun `pixel definition allows every bucket value the interval keys can send`() {
        val parameters = readJson("pixels/definitions/wide_duckai_entry.json5")
            .obj("wide_duckai_entry")
            .list("parameters")
            .filterIsInstance<Map<*, *>>()

        INTERVAL_KEYS.forEach { key ->
            val parameter = parameters.single { it["key"] == "feature.data.ext.$key" }
            assertEquals(key, bucketValues, parameter.list("enum").toSet())
        }
    }

    @Test
    fun `wide event definition allows every bucket value the interval keys can send`() {
        val ext = readJson("wide_events/definitions/duckai_entry.json5")
            .obj("android-duckai-entry")
            .obj("feature")
            .obj("data")
            .obj("ext")

        INTERVAL_KEYS.forEach { key ->
            assertEquals(key, bucketValues, ext.obj(key).list("enum").toSet())
        }
    }

    private fun readJson(path: String): Map<*, *> {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "PixelDefinitions").isDirectory }
        val json = File(root, "PixelDefinitions/$path").readText()
        return checkNotNull(Moshi.Builder().build().adapter(Map::class.java).fromJson(json))
    }

    private fun Map<*, *>.obj(key: String): Map<*, *> = this[key] as Map<*, *>

    private fun Map<*, *>.list(key: String): List<*> = this[key] as List<*>

    private companion object {
        const val CLOCK_MOVED_BACKWARDS = "-1"
        const val BELOW_SMALLEST_BUCKET = "0"
        val INTERVAL_KEYS = listOf("time_in_duckai_ms_bucketed", "time_to_first_prompt_ms_bucketed")
    }
}
