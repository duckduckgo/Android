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
package com.duckduckgo.localmodels.impl

data class LocalModelsSettings(
    /** False while the feature that owns local models is off. */
    val enabled: Boolean,
    /** Engine ids allowed to run, or null to allow every engine; empty while the feature is off. */
    val runtimes: Set<String>?,
    val minRamGb: Int,
    /** Remote model overrides by engine id; only well-formed entries are kept. */
    val models: Map<String, LocalModelSpec>,
)

data class LocalModelSpec(
    val id: String,
    val name: String,
    val bytes: Long,
    val url: String,
    val sha256: String,
)
