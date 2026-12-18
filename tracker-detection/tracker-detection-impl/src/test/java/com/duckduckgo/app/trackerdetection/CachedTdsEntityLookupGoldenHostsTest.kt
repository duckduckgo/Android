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

package com.duckduckgo.app.trackerdetection

import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.trackerdetection.db.TdsDomainEntityDao
import com.duckduckgo.app.trackerdetection.db.TdsEntityDao
import com.duckduckgo.app.trackerdetection.db.TrackerDetectionDatabase
import com.duckduckgo.app.trackerdetection.model.TdsDomainEntity
import com.duckduckgo.app.trackerdetection.model.TdsEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.concurrent.Callable

@RunWith(AndroidJUnit4::class)
class CachedTdsEntityLookupGoldenHostsTest {

    private val entities = listOf(
        TdsEntity(name = "Acme", displayName = "Acme", prevalence = 0.5),
        TdsEntity(name = "Beta", displayName = "Beta", prevalence = 0.1),
    )

    private val domainEntities = listOf(
        TdsDomainEntity(domain = "tracker.com", entityName = "Acme"),
        TdsDomainEntity(domain = "deep.beta.com", entityName = "Beta"),
    )

    private val entityDao: TdsEntityDao = mock<TdsEntityDao>().also { dao ->
        whenever(dao.getAll()).thenReturn(entities)
    }

    private val domainEntityDao: TdsDomainEntityDao = mock<TdsDomainEntityDao>().also { dao ->
        whenever(dao.getAll()).thenReturn(domainEntities)
    }

    private val database: TrackerDetectionDatabase = mock<TrackerDetectionDatabase>().also { db ->
        whenever(db.tdsEntityDao()).thenReturn(entityDao)
        whenever(db.tdsDomainEntityDao()).thenReturn(domainEntityDao)
        whenever(db.runInTransaction(any<Callable<Any?>>())).thenAnswer { it.getArgument<Callable<Any?>>(0).call() }
    }

    private val testee = CachedTdsEntityLookup(database).also { it.refresh() }

    // Recorded from the earlier DB-walking lookup. Never regenerate these from this class's own output.
    private val expectedEntityByUrl = mapOf(
        "http://tracker.com" to "Acme",
        "http://www.tracker.com" to "Acme",
        "http://api.tracker.com" to "Acme",
        "http://a.b.c.tracker.com" to "Acme",
        "http://deep.beta.com" to "Beta",
        "http://x.deep.beta.com" to "Beta",
        "http://unknown.com" to null,
        "http://nested.unknown.com" to null,
        "http://localhost" to null,
    )

    private val expectedEntityByName = mapOf(
        "Acme" to "Acme",
        "Beta" to "Beta",
        "Unknown" to null,
    )

    @Test
    fun whenEntityForStringUrlThenMatchesRecordedEntity() {
        for ((url, expected) in expectedEntityByUrl) {
            assertEquals("string lookup for $url", expected, testee.entityForUrl(url)?.name)
        }
    }

    @Test
    fun whenEntityForUriThenMatchesRecordedEntity() {
        for ((url, expected) in expectedEntityByUrl) {
            assertEquals("uri lookup for $url", expected, testee.entityForUrl(url.toUri())?.name)
        }
    }

    @Test
    fun whenEntityForNameThenMatchesRecordedEntity() {
        for ((name, expected) in expectedEntityByName) {
            assertEquals("name lookup for $name", expected, testee.entityForName(name)?.name)
        }
    }
}
