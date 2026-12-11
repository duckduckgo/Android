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

import com.duckduckgo.pir.impl.common.PirJob.RunType
import com.duckduckgo.pir.impl.common.PirJob.RunType.EMAIL_CONFIRMATION
import com.duckduckgo.pir.impl.common.PirJob.RunType.MANUAL
import com.duckduckgo.pir.impl.common.PirJob.RunType.OPTOUT
import com.duckduckgo.pir.impl.common.PirJob.RunType.SCHEDULED

enum class PirWebViewProfile(val profileName: String) {
    SCAN("pir_scan"),
    OPT_OUT("pir_opt_out"),
    EMAIL_CONFIRMATION("pir_email_confirmation"),
}

val RunType.webViewProfile: PirWebViewProfile
    get() = when (this) {
        MANUAL, SCHEDULED -> PirWebViewProfile.SCAN
        OPTOUT -> PirWebViewProfile.OPT_OUT
        EMAIL_CONFIRMATION -> PirWebViewProfile.EMAIL_CONFIRMATION
    }
