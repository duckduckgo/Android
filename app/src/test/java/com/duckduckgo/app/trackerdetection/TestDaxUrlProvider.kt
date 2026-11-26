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

package com.duckduckgo.app.trackerdetection

import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.url.DaxUrlProvider
import com.duckduckgo.url.impl.RealDaxUrlProvider
import com.duckduckgo.url.impl.UnifiedUrlModelFeature

/** The production provider (Robolectric supplies `android.net.Uri`), so tests match on-device normalization. */
fun testDaxUrlProvider(useUnifiedUrl: Boolean = false): DaxUrlProvider {
    val feature = FakeFeatureToggleFactory.create(UnifiedUrlModelFeature::class.java)
    feature.self().setRawStoredState(Toggle.State(enable = useUnifiedUrl))
    feature.useUnifiedUrl().setRawStoredState(Toggle.State(enable = useUnifiedUrl))
    return RealDaxUrlProvider(lazy { feature })
}
