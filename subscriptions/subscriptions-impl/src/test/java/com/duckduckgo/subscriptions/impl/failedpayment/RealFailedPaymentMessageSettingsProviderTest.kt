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

package com.duckduckgo.subscriptions.impl.failedpayment

import android.annotation.SuppressLint
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageSettingsResult.Failure
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageSettingsResult.Success
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.hours

@SuppressLint("DenyListedApi")
class RealFailedPaymentMessageSettingsProviderTest {

    private val subscriptionsFeature: SubscriptionsFeature = FakeFeatureToggleFactory.create(SubscriptionsFeature::class.java)

    private val testee = RealFailedPaymentMessageSettingsProvider(
        subscriptionsFeature = subscriptionsFeature,
        moshi = Moshi.Builder().build(),
    )

    @Test
    fun whenNoSettingsThenNoSettings() {
        subscriptionsFeature.failedPaymentMessage().setRawStoredState(State(remoteEnableState = true))

        assertEquals(Failure.NoSettings, testee.getSettings())
    }

    @Test
    fun whenSettingsEmptyThenUnreadableSettings() {
        givenSettings("")

        assertEquals(Failure.UnreadableSettings, testee.getSettings())
    }

    @Test
    fun whenSettingsNotJsonThenUnreadableSettings() {
        givenSettings("not json")

        assertEquals(Failure.UnreadableSettings, testee.getSettings())
    }

    @Test
    fun whenSettingsCarryAgreedScheduleThenFourRangesAndAccountHoldIncluded() {
        givenSettings(AGREED_SETTINGS)

        val expected = FailedPaymentMessageSettings(
            includeAccountHold = true,
            gracePeriodDays = 3,
            schedule = listOf(
                FailedPaymentMessageScheduleRange(
                    days = 1..3,
                    minInterval = 24.hours,
                ),
                FailedPaymentMessageScheduleRange(
                    days = 4..16,
                    minInterval = 72.hours,
                ),
                FailedPaymentMessageScheduleRange(
                    days = 17..30,
                    minInterval = 96.hours,
                ),
                FailedPaymentMessageScheduleRange(
                    days = 31..60,
                    minInterval = 120.hours,
                ),
            ),
        )
        assertEquals(Success(expected), testee.getSettings())
    }

    @Test
    fun whenIncludeAccountHoldFalseThenAccountHoldExcluded() {
        givenSettings("""{"includeAccountHold":false,"gracePeriodDays":3,"schedule":[$ONE_RANGE]}""")

        assertFalse(successSettings().includeAccountHold)
    }

    @Test
    fun whenIncludeAccountHoldMissingThenAccountHoldIncluded() {
        givenSettings("""{"gracePeriodDays":3,"schedule":[$ONE_RANGE]}""")

        assertTrue(successSettings().includeAccountHold)
    }

    @Test
    fun whenIncludeAccountHoldWrongTypeThenAccountHoldIncluded() {
        givenSettings("""{"includeAccountHold":"no","gracePeriodDays":3,"schedule":[$ONE_RANGE]}""")

        assertTrue(successSettings().includeAccountHold)
    }

    @Test
    fun whenScheduleMissingThenNoSchedule() {
        givenSettings("""{"includeAccountHold":true}""")

        assertEquals(Failure.NoSchedule, testee.getSettings())
    }

    @Test
    fun whenScheduleEmptyThenInvalidSchedule() {
        givenSettings("""{"schedule":[]}""")

        assertEquals(Failure.InvalidSchedule, testee.getSettings())
    }

    @Test
    fun whenFromDayIsZeroThenInvalidSchedule() {
        givenSettings("""{"schedule":[{"fromDay":0,"toDay":3,"minIntervalHours":24}]}""")

        assertEquals(Failure.InvalidSchedule, testee.getSettings())
    }

    @Test
    fun whenToDayBeforeFromDayThenInvalidSchedule() {
        givenSettings("""{"schedule":[{"fromDay":4,"toDay":3,"minIntervalHours":24}]}""")

        assertEquals(Failure.InvalidSchedule, testee.getSettings())
    }

    @Test
    fun whenMinIntervalHoursIsZeroThenInvalidSchedule() {
        givenSettings("""{"schedule":[{"fromDay":1,"toDay":3,"minIntervalHours":0}]}""")

        assertEquals(Failure.InvalidSchedule, testee.getSettings())
    }

    @Test
    fun whenRangesOverlapThenInvalidSchedule() {
        givenSettings(
            """{"schedule":[{"fromDay":1,"toDay":4,"minIntervalHours":24},{"fromDay":4,"toDay":16,"minIntervalHours":72}]}""",
        )

        assertEquals(Failure.InvalidSchedule, testee.getSettings())
    }

    @Test
    fun whenRangesOverlapOutOfOrderThenInvalidSchedule() {
        givenSettings(
            """{"schedule":[{"fromDay":10,"toDay":20,"minIntervalHours":72},{"fromDay":1,"toDay":10,"minIntervalHours":24}]}""",
        )

        assertEquals(Failure.InvalidSchedule, testee.getSettings())
    }

    @Test
    fun whenRangesTouchThenValid() {
        givenSettings(
            """{"gracePeriodDays":3,"schedule":[{"fromDay":1,"toDay":3,"minIntervalHours":24},{"fromDay":4,"toDay":16,"minIntervalHours":72}]}""",
        )

        assertEquals(2, successSettings().schedule.size)
    }

    @Test
    fun whenEntryMissesAFieldThenInvalidSchedule() {
        givenSettings("""{"schedule":[{"fromDay":1,"minIntervalHours":24}]}""")

        assertEquals(Failure.InvalidSchedule, testee.getSettings())
    }

    @Test
    fun whenScheduleHasNullEntryThenInvalidSchedule() {
        givenSettings("""{"schedule":[$ONE_RANGE,null]}""")

        assertEquals(Failure.InvalidSchedule, testee.getSettings())
    }

    @Test
    fun whenDayIsNotWholeNumberThenUnreadableSettings() {
        givenSettings("""{"schedule":[{"fromDay":1.5,"toDay":3,"minIntervalHours":24}]}""")

        assertEquals(Failure.UnreadableSettings, testee.getSettings())
    }

    @Test
    fun whenUnknownFieldsThenIgnored() {
        givenSettings("""{"newField":{"a":1},"gracePeriodDays":3,"schedule":[{"fromDay":1,"toDay":3,"minIntervalHours":24,"newEntryField":"x"}]}""")

        assertEquals(24.hours, successSettings().minIntervalForDay(1))
    }

    @Test
    fun whenGracePeriodDaysMissingThenNoGracePeriodDays() {
        givenSettings("""{"schedule":[$ONE_RANGE]}""")

        assertEquals(Failure.NoGracePeriodDays, testee.getSettings())
    }

    @Test
    fun whenGracePeriodDaysNegativeThenInvalidGracePeriodDays() {
        givenSettings("""{"gracePeriodDays":-1,"schedule":[$ONE_RANGE]}""")

        assertEquals(Failure.InvalidGracePeriodDays, testee.getSettings())
    }

    @Test
    fun whenGracePeriodDaysZeroThenValid() {
        givenSettings("""{"gracePeriodDays":0,"schedule":[$ONE_RANGE]}""")

        assertEquals(0, successSettings().gracePeriodDays)
    }

    @Test
    fun whenSettingsChangeThenNewSettingsReturned() {
        givenSettings(AGREED_SETTINGS)
        testee.getSettings()

        givenSettings("not json")

        assertEquals(Failure.UnreadableSettings, testee.getSettings())
    }

    @Test
    fun whenDayInsideRangesThenRangeIntervalReturned() {
        givenSettings(AGREED_SETTINGS)
        val settings = successSettings()

        assertEquals(24.hours, settings.minIntervalForDay(1))
        assertEquals(24.hours, settings.minIntervalForDay(3))
        assertEquals(72.hours, settings.minIntervalForDay(4))
        assertEquals(120.hours, settings.minIntervalForDay(60))
    }

    @Test
    fun whenDayOutsideEveryRangeThenNoInterval() {
        givenSettings(AGREED_SETTINGS)
        val settings = successSettings()

        assertNull(settings.minIntervalForDay(0))
        assertNull(settings.minIntervalForDay(61))
    }

    private fun givenSettings(settings: String) {
        subscriptionsFeature.failedPaymentMessage().setRawStoredState(
            State(
                remoteEnableState = true,
                settings = settings,
            ),
        )
    }

    private fun successSettings(): FailedPaymentMessageSettings {
        val result = testee.getSettings()
        assertTrue("Expected Success but was $result", result is Success)
        return (result as Success).settings
    }

    private companion object {
        const val ONE_RANGE = """{"fromDay":1,"toDay":3,"minIntervalHours":24}"""

        val AGREED_SETTINGS = """
            {
              "includeAccountHold": true,
              "gracePeriodDays": 3,
              "schedule": [
                { "fromDay": 1, "toDay": 3, "minIntervalHours": 24 },
                { "fromDay": 4, "toDay": 16, "minIntervalHours": 72 },
                { "fromDay": 17, "toDay": 30, "minIntervalHours": 96 },
                { "fromDay": 31, "toDay": 60, "minIntervalHours": 120 }
              ]
            }
        """.trimIndent()
    }
}
