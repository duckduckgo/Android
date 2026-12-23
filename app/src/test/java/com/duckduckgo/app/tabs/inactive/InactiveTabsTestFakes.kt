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

import com.duckduckgo.common.utils.CurrentTimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDateTime
import java.time.ZoneOffset

val NOW: LocalDateTime = LocalDateTime.of(2026, 6, 30, 12, 0, 0)

class FakeInactiveTabsSettingsStore : InactiveTabsSettingsStore {
    override val moveThreshold = MutableStateFlow(MoveThreshold.DAYS_21)
    override val closeThreshold = MutableStateFlow(CloseThreshold.NEVER)
    override val firstTimeTipShown = MutableStateFlow(false)
    override val autoCloseCardDismissed = MutableStateFlow(false)
    override val autoCloseReminderShown = MutableStateFlow(false)

    override suspend fun setMoveThreshold(threshold: MoveThreshold) {
        moveThreshold.value = threshold
        if (threshold == MoveThreshold.NEVER) closeThreshold.value = CloseThreshold.NEVER
    }

    override suspend fun setCloseThreshold(threshold: CloseThreshold) {
        closeThreshold.value = threshold
    }

    override suspend fun setFirstTimeTipShown() {
        firstTimeTipShown.value = true
    }

    override suspend fun setAutoCloseCardDismissed() {
        autoCloseCardDismissed.value = true
    }

    override suspend fun setAutoCloseReminderShown() {
        autoCloseReminderShown.value = true
    }
}

class FakeInactiveTabsPolicy(initialRule: InactiveTabsRule) : InactiveTabsPolicy {
    val currentRule = MutableStateFlow(initialRule)
    override val rule: Flow<InactiveTabsRule> = currentRule

    override suspend fun inactiveCutoff(): LocalDateTime? = currentRule.value.cutoff

    override fun refresh() = Unit
}

class FakeCurrentTimeProvider(var now: LocalDateTime = NOW) : CurrentTimeProvider {
    override fun elapsedRealtime(): Long = 0
    override fun currentTimeMillis(): Long = now.toInstant(ZoneOffset.UTC).toEpochMilli()
    override fun localDateTimeNow(): LocalDateTime = now
}
