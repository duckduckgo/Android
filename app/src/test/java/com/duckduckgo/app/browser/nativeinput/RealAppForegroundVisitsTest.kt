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

package com.duckduckgo.app.browser.nativeinput

import org.junit.Assert.assertEquals
import org.junit.Test

class RealAppForegroundVisitsTest {

    private val testee = RealAppForegroundVisits()

    @Test
    fun whenOpenedAgainThenVisitIncrements() {
        testee.onOpen(isFreshLaunch = true)
        val firstVisit = testee.current.value
        testee.onOpen(isFreshLaunch = false)

        assertEquals(firstVisit + 1, testee.current.value)
    }
}
