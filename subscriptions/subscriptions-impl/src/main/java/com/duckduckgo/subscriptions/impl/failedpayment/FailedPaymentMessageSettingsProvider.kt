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

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageSettingsResult.Failure
import com.duckduckgo.subscriptions.impl.failedpayment.FailedPaymentMessageSettingsResult.Success
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours

interface FailedPaymentMessageSettingsProvider {
    fun getSettings(): FailedPaymentMessageSettingsResult
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealFailedPaymentMessageSettingsProvider @Inject constructor(
    private val subscriptionsFeature: SubscriptionsFeature,
    moshi: Moshi,
) : FailedPaymentMessageSettingsProvider {

    private val jsonAdapter: JsonAdapter<SettingsJson> by lazy {
        moshi.newBuilder().add(KotlinJsonAdapterFactory()).build().adapter(SettingsJson::class.java)
    }

    @Volatile
    private var cache: CachedResult? = null

    override fun getSettings(): FailedPaymentMessageSettingsResult {
        val rawSettings = subscriptionsFeature.failedPaymentMessage().getSettings() ?: return Failure.NoSettings

        val cached = cache
        if (cached != null && cached.rawSettings == rawSettings) return cached.result

        val result = parse(rawSettings)
        cache = CachedResult(
            rawSettings = rawSettings,
            result = result,
        )
        return result
    }

    private fun parse(rawSettings: String): FailedPaymentMessageSettingsResult {
        val parsedSettings = runCatching { jsonAdapter.fromJson(rawSettings) }
        val settingsJson = parsedSettings.getOrNull() ?: return Failure.UnreadableSettings
        val scheduleJson = settingsJson.schedule ?: return Failure.NoSchedule
        val schedule = toSchedule(scheduleJson) ?: return Failure.InvalidSchedule
        val gracePeriodDays = settingsJson.gracePeriodDays ?: return Failure.NoGracePeriodDays
        if (gracePeriodDays < MIN_GRACE_PERIOD_DAYS) return Failure.InvalidGracePeriodDays

        val settings = FailedPaymentMessageSettings(
            includeAccountHold = includeAccountHold(settingsJson),
            gracePeriodDays = gracePeriodDays,
            schedule = schedule,
        )
        return Success(settings)
    }

    private fun includeAccountHold(settingsJson: SettingsJson): Boolean {
        val includeAccountHold = settingsJson.includeAccountHold as? Boolean
        return includeAccountHold ?: DEFAULT_INCLUDE_ACCOUNT_HOLD
    }

    private fun toSchedule(entries: List<ScheduleEntryJson?>): List<FailedPaymentMessageScheduleRange>? {
        if (entries.isEmpty()) return null

        val ranges = entries.mapNotNull { entry -> entry?.toRange() }
        val everyEntryIsValid = ranges.size == entries.size
        if (!everyEntryIsValid) return null
        if (hasOverlap(ranges)) return null

        return ranges
    }

    private fun ScheduleEntryJson.toRange(): FailedPaymentMessageScheduleRange? {
        val fromDay = fromDay ?: return null
        val toDay = toDay ?: return null
        val minIntervalHours = minIntervalHours ?: return null
        if (!isValidRange(fromDay = fromDay, toDay = toDay, minIntervalHours = minIntervalHours)) return null

        return FailedPaymentMessageScheduleRange(
            days = fromDay..toDay,
            minInterval = minIntervalHours.hours,
        )
    }

    private fun isValidRange(fromDay: Int, toDay: Int, minIntervalHours: Int): Boolean {
        val startsOnOrAfterTheFirstDay = fromDay >= FIRST_DAY
        val endsOnOrAfterItsStart = toDay >= fromDay
        val waitsAtLeastOneHour = minIntervalHours >= MIN_INTERVAL_HOURS
        return startsOnOrAfterTheFirstDay && endsOnOrAfterItsStart && waitsAtLeastOneHour
    }

    private fun hasOverlap(ranges: List<FailedPaymentMessageScheduleRange>): Boolean {
        val rangesByFirstDay = ranges.sortedBy { range -> range.days.first }
        return rangesByFirstDay.zipWithNext().any { (earlier, later) -> later.days.first <= earlier.days.last }
    }

    private class CachedResult(
        val rawSettings: String,
        val result: FailedPaymentMessageSettingsResult,
    )

    private class SettingsJson(
        val includeAccountHold: Any?,
        val gracePeriodDays: Int?,
        val schedule: List<ScheduleEntryJson?>?,
    )

    private class ScheduleEntryJson(
        val fromDay: Int?,
        val toDay: Int?,
        val minIntervalHours: Int?,
    )

    private companion object {
        const val DEFAULT_INCLUDE_ACCOUNT_HOLD = true
        const val MIN_GRACE_PERIOD_DAYS = 0
        const val FIRST_DAY = 1
        const val MIN_INTERVAL_HOURS = 1
    }
}
