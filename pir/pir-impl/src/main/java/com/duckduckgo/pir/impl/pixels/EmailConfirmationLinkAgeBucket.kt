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

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * How long a confirmation link waited on the backend before this client fetched it. The bounds separate a pickup by
 * an email-expiry follow-up (minutes), a pickup within a one-hour expiry, and a pickup by the 8-hour periodic worker
 * or later.
 */
enum class EmailConfirmationLinkAgeBucket(val pixelValue: String) {
    UNDER_10M("under_10m"),
    FROM_10M_TO_1H("10m_to_1h"),
    FROM_1H_TO_8H("1h_to_8h"),
    OVER_8H("over_8h"),
    ;

    companion object {
        // A negative age comes from clock skew between the backend's received-at time and this device.
        fun fromLinkAge(linkAge: Duration): EmailConfirmationLinkAgeBucket = when {
            linkAge < 10.minutes -> UNDER_10M
            linkAge < 1.hours -> FROM_10M_TO_1H
            linkAge < 8.hours -> FROM_1H_TO_8H
            else -> OVER_8H
        }
    }
}
