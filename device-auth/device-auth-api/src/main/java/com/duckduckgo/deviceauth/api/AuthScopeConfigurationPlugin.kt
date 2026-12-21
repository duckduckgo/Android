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

package com.duckduckgo.deviceauth.api

/**
 * Registers the [AuthScope.Configuration] of one [AuthScope]. Contribute one plugin for each scope that may reuse
 * verifications. A scope without a plugin prompts every time it authenticates.
 *
 * Registering the same scope twice is an error. [DeviceSecurity] throws [IllegalArgumentException] when it
 * is created.
 */
interface AuthScopeConfigurationPlugin {
    /** The configuration of the scope this plugin registers. */
    val configuration: AuthScope.Configuration
}
