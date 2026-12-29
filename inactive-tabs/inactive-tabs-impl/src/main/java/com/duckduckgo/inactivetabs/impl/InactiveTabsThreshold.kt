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

package com.duckduckgo.inactivetabs.impl

import java.time.LocalDateTime

/** How long a tab can go unused before it becomes inactive. */
enum class InactiveTabsThreshold(val days: Int?) {
    NEVER(null),
    SEVEN_DAYS(7),
    FOURTEEN_DAYS(14),
    TWENTY_ONE_DAYS(21),
    ;

    /** Tabs last used before the returned time are inactive at [now]. Null when no tab can be inactive. */
    fun cutoff(now: LocalDateTime): LocalDateTime? = days?.let { now.minusDays(it.toLong()) }

    companion object {
        val DEFAULT = TWENTY_ONE_DAYS
    }
}
