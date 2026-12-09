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

package com.duckduckgo.adblocking.impl.pixels

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.adblocking.impl.AdBlockingPixelNames.AD_BLOCKING_STATE_DAILY
import com.duckduckgo.adblocking.impl.domain.AdBlockingState
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipFeature
import com.duckduckgo.adblocking.impl.segmentskip.SegmentSkipUserPreferences
import com.duckduckgo.adblocking.impl.segmentskip.availableFlow
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Reports the client-side ad blocking state once per day, on app foreground.
 * The [Pixel.PixelType.Daily] dedup guarantees at most one report per UTC day.
 */
@ContributesIntoSet(scope = AppScope::class, binding = binding<MainProcessLifecycleObserver>())
@SingleIn(AppScope::class)
class AdBlockingStateReporter @Inject constructor(
    private val statusChecker: AdBlockingStatusChecker,
    private val pixel: Pixel,
    private val preferences: SegmentSkipUserPreferences,
    private val segmentSkipFeature: SegmentSkipFeature,
    @AppCoroutineScope private val appScope: CoroutineScope,
) : MainProcessLifecycleObserver {

    override fun onResume(owner: LifecycleOwner) {
        appScope.launch {
            val parameters = combine(
                statusChecker.observeCanInject(),
                statusChecker.observeState(),
                segmentSkipFeature.availableFlow(),
                preferences.modeFlow(),
                preferences.consentFlow(),
            ) { isActive, userState, available, mode, consent ->
                buildMap {
                    // Omitted while unavailable so dashboards can tell "not available" from "available but off", matching Windows and Apple.
                    if (available) put(PARAM_SEGMENT_SKIP_STATUS, mode.pixelValue)
                    put(PARAM_IS_ENABLED, isActive.toString())
                    put(PARAM_USER_OPTED_IN, (userState is AdBlockingState.Enabled.WithPixelConsent).toString())
                    put(PARAM_SEGMENT_SKIP_ANALYTICS_ENABLED, (available && consent).toString())
                }
            }.firstOrNull() ?: return@launch
            pixel.fire(AD_BLOCKING_STATE_DAILY, parameters = parameters, type = Pixel.PixelType.Daily())
        }
    }

    private companion object {
        private const val PARAM_IS_ENABLED = "is_enabled"
        private const val PARAM_USER_OPTED_IN = "user_opted_in"
        private const val PARAM_SEGMENT_SKIP_STATUS = "segment_skip_status"
        private const val PARAM_SEGMENT_SKIP_ANALYTICS_ENABLED = "segment_skip_analytics_enabled"
    }
}
