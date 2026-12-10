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

package com.duckduckgo.adblocking.impl.remoteconfig

import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle

@ContributesRemoteFeature(
    scope = AppScope::class,
    featureName = "adBlockingExtension",
)
interface AdBlockingExtensionFeature {
    /**
     * Kill-switch. When false, the feature is completely inaccessible.
     */
    @Toggle.DefaultValue(Toggle.DefaultFeatureValue.TRUE)
    fun self(): Toggle

    /**
     * When enabled, the feature settings will still be accessible, but no scripts
     * will be injected, and a contingency message will be shown
     */
    @Toggle.DefaultValue(Toggle.DefaultFeatureValue.FALSE)
    fun enableContingencyMode(): Toggle

    /**
     * Ad blocking on the sites in this sub-feature's `domains` setting. Unlike YouTube, these
     * sites follow the Protections toggle.
     */
    @Toggle.DefaultValue(Toggle.DefaultFeatureValue.FALSE)
    fun videoSites(): Toggle

    /**
     * Runs the `allUsers` content scripts of `extension-manifest.json` for every user, whatever
     * their ad blocking setting and the site's Protections.
     */
    @Toggle.DefaultValue(Toggle.DefaultFeatureValue.FALSE)
    fun allUsersScripts(): Toggle
}
