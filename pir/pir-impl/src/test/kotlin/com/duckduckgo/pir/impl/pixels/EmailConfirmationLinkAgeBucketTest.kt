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

package com.duckduckgo.pir.impl.pixels

import com.duckduckgo.pir.impl.pixels.EmailConfirmationLinkAgeBucket.Companion.fromLinkAge
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

class EmailConfirmationLinkAgeBucketTest {
    @Test
    fun whenLinkAgeIsUnderTenMinutesThenBucketIsUnder10m() {
        assertEquals("under_10m", bucketOf(Duration.ZERO))
        assertEquals("under_10m", bucketOf(10.minutes - 1.milliseconds))
    }

    @Test
    fun whenLinkAgeIsNegativeThenBucketIsUnder10m() {
        assertEquals("under_10m", bucketOf((-5).minutes))
    }

    @Test
    fun whenLinkAgeIsFromTenMinutesToAnHourThenBucketIs10mTo1h() {
        assertEquals("10m_to_1h", bucketOf(10.minutes))
        assertEquals("10m_to_1h", bucketOf(1.hours - 1.milliseconds))
    }

    @Test
    fun whenLinkAgeIsFromAnHourToEightHoursThenBucketIs1hTo8h() {
        assertEquals("1h_to_8h", bucketOf(1.hours))
        assertEquals("1h_to_8h", bucketOf(8.hours - 1.milliseconds))
    }

    @Test
    fun whenLinkAgeIsEightHoursOrMoreThenBucketIsOver8h() {
        assertEquals("over_8h", bucketOf(8.hours))
        assertEquals("over_8h", bucketOf(30.hours))
    }

    private fun bucketOf(linkAge: Duration): String = fromLinkAge(linkAge).pixelValue
}
