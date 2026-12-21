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

package com.duckduckgo.app.browser.applinks

import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue

@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "appLinks",
)
interface AppLinkFeature {

    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun self(): Toggle

    /**
     * When enabled, the user gesture of a main-frame form POST is carried through its redirects, so an app link
     * reached by the response is treated as user-initiated.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun gesturedPostNavigation(): Toggle

    /**
     * When enabled, the app that opened a regular (non Custom Tab) tab through a VIEW intent is a trusted caller,
     * so a user-initiated link back to it launches it directly.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun plainTabTrustedCaller(): Toggle

    /**
     * When enabled, a navigation to the current page's own host loads in the tab instead of launching an app that
     * already handles the current page, so a page reloading itself is not handed back to the app it came from.
     */
    @Toggle.DefaultValue(DefaultFeatureValue.TRUE)
    fun sameHostStaysInBrowser(): Toggle
}
