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

package com.duckduckgo.app.anr

import com.duckduckgo.anrs.api.CrashLogger
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.util.TimeZone

class ExceptionModelsTest {

    private val originalTimeZone = TimeZone.getDefault()

    @Before
    fun setUp() {
        // UTC+14, so a local-time timestamp can't pass for a UTC one
        TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalTimeZone)
    }

    @Test
    fun whenCrashEntityCreatedThenTimestampIsCurrentUtcInstant() {
        val before = Instant.now().minusSeconds(1)

        val entity = CrashLogger.Crash(shortName = "test", t = RuntimeException("boom"))
            .asCrashEntity(appVersion = "1.0", processName = "main", webView = "webview", customTab = false)

        assertIsUtcInstantSince(entity.timestamp, before)
    }

    @Test
    fun whenAnrEntityCreatedThenTimestampIsCurrentUtcInstant() {
        val before = Instant.now().minusSeconds(1)

        val entity = RuntimeException("anr").asAnrData(webView = "webview", customTab = false, appVersion = "1.0").asAnrEntity()

        assertIsUtcInstantSince(entity.timestamp, before)
    }

    private fun assertIsUtcInstantSince(timestamp: String, before: Instant) {
        assertTrue("expected yyyy-MM-ddTHH:mm:ssZ, was $timestamp", Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z""").matches(timestamp))
        val parsed = Instant.parse(timestamp)
        assertTrue("$timestamp is not between $before and now", !parsed.isBefore(before) && Duration.between(parsed, Instant.now()).seconds < 5)
    }
}
