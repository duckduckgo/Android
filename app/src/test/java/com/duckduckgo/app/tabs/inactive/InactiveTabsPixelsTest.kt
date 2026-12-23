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

package com.duckduckgo.app.tabs.inactive

import org.junit.Assert.assertEquals
import org.junit.Test

class InactiveTabsPixelsTest {

    @Test
    fun whenAffectedTabsBucketedThenEachRangeEdgeFallsInItsBucket() {
        val expected = mapOf(
            1 to "1", 2 to "2_5", 5 to "2_5", 6 to "6_10", 10 to "6_10", 11 to "11_20", 20 to "11_20",
            21 to "21_50", 50 to "21_50", 51 to "51_plus", 5000 to "51_plus",
        )

        assertEquals(expected, expected.mapValues { (count, _) -> affectedTabsBucket(count) })
    }

    @Test
    fun whenOpenTabsBucketedThenEachRangeEdgeFallsInItsBucket() {
        val expected = mapOf(
            0 to "0", 1 to "1_5", 5 to "1_5", 6 to "6_10", 10 to "6_10", 11 to "11_20", 20 to "11_20", 21 to "21_plus", 5000 to "21_plus",
        )

        assertEquals(expected, expected.mapValues { (count, _) -> openTabsBucket(count) })
    }
}
