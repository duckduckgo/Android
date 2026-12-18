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

package com.duckduckgo.autofill.impl.ui.credential.management

import kotlin.time.Duration

/**
 * A screen that keeps itself from asking the user to authenticate while they are away on a trip started from a sheet
 * shown on top of it, and when they come back. The suppression lasts until the user is back, or at most [maxDuration],
 * and survives the screen being recreated.
 */
internal interface SuppressesAuthDuringTrips {
    suspend fun withSuppressedAuth(maxDuration: Duration, block: suspend () -> Unit)
}
