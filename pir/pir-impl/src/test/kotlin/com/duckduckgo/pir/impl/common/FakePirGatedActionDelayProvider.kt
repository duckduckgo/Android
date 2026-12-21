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

package com.duckduckgo.pir.impl.common

class FakePirGatedActionDelayProvider(
    var delayMs: Long = PirJobConstants.DEFAULT_GATED_ACTION_PUSH_DELAY_MS,
    var optOutFillFormDelayMs: Long = PirJobConstants.OPT_OUT_FILL_FORM_PUSH_DELAY_MS,
) : PirGatedActionDelayProvider {
    override suspend fun getGatedActionDelayMs(): Long = delayMs

    override suspend fun getOptOutFillFormDelayMs(): Long = optOutFillFormDelayMs
}
