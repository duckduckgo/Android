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

package com.duckduckgo.app.browser

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebViewListenerRegistrationTest {

    private val testee = WebViewListenerRegistration()
    private val loads = mutableListOf<String>()

    @Test
    fun whenRegistrationPendingThenLoadRunsOnlyAfterAllJobsComplete() = runTest(UnconfinedTestDispatcher()) {
        val first = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        testee.track(first, second)

        testee.whenRegistered(this) { loads += "a" }
        assertTrue(loads.isEmpty())

        first.complete(Unit)
        assertTrue(loads.isEmpty())

        second.complete(Unit)
        assertEquals(listOf("a"), loads)
    }

    @Test
    fun whenRegistrationAlreadyCompleteThenLoadRunsImmediately() = runTest {
        testee.track(CompletableDeferred(Unit), CompletableDeferred(Unit))

        testee.whenRegistered(this) { loads += "a" }

        assertEquals(listOf("a"), loads)
    }

    @Test
    fun whenNoJobsTrackedThenLoadRunsImmediately() = runTest {
        testee.whenRegistered(this) { loads += "a" }

        assertEquals(listOf("a"), loads)
    }

    @Test
    fun whenSeveralLoadsRequestedDuringRegistrationThenTheyRunInRequestOrder() = runTest(UnconfinedTestDispatcher()) {
        val job = CompletableDeferred<Unit>()
        testee.track(job)

        testee.whenRegistered(this) { loads += "a" }
        testee.whenRegistered(this) { loads += "b" }
        testee.whenRegistered(this) { loads += "c" }
        job.complete(Unit)

        assertEquals(listOf("a", "b", "c"), loads)
    }

    @Test
    fun whenAwaitingRegistrationThenItSuspendsUntilAllJobsComplete() = runTest(UnconfinedTestDispatcher()) {
        val first = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        testee.track(first, second)
        var resumed = false

        launch {
            testee.awaitRegistered()
            resumed = true
        }
        first.complete(Unit)
        assertTrue(!resumed)

        second.complete(Unit)
        assertTrue(resumed)
    }

    @Test
    fun whenRegistrationAlreadyCompleteThenAwaitReturnsWithoutSuspending() = runTest {
        testee.track(CompletableDeferred(Unit))

        testee.awaitRegistered()
    }

    @Test
    fun whenRegistrationJobCancelledThenLoadsAreNotBlocked() = runTest(UnconfinedTestDispatcher()) {
        val cancelled = CompletableDeferred<Unit>()
        testee.track(cancelled)
        testee.whenRegistered(this) { loads += "a" }

        cancelled.cancel()

        assertEquals(listOf("a"), loads)
    }

    @Test
    fun whenRegistrationJobCancelledThenAwaitReturns() = runTest(UnconfinedTestDispatcher()) {
        val cancelled = CompletableDeferred<Unit>()
        testee.track(cancelled)
        cancelled.cancel()

        testee.awaitRegistered()
    }
}
