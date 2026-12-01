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

package com.duckduckgo.adblocking.impl.segmentskip

import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "segmentSkip",
)
interface SegmentSkipFeature {
    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun self(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.INTERNAL)
    fun mvpEnabled(): Toggle

    @Toggle.DefaultValue(DefaultFeatureValue.FALSE)
    fun softLaunchEnabled(): Toggle
}

// Soft-launch users opt in from settings, so they need the dataset and lookups just like MVP users.
internal fun SegmentSkipFeature.isAvailable(): Boolean = mvpEnabled().isEnabled() || softLaunchEnabled().isEnabled()

internal fun SegmentSkipFeature.availableFlow(): Flow<Boolean> =
    combine(mvpEnabled().enabled(), softLaunchEnabled().enabled()) { mvp, softLaunch -> mvp || softLaunch }.distinctUntilChanged()
