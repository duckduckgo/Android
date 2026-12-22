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

package com.duckduckgo.dataclearing.api.settings

import com.duckduckgo.dataclearing.api.plugin.ClearableData
import kotlinx.coroutines.flow.Flow

/**
 * Reads the user's automatic data clearing settings.
 */
interface DataClearingSettings {
    /**
     * What automatic data clearing clears when it next runs, as the [ClearableData] it passes to plugins.
     * The set is empty when automatic clearing is off.
     */
    fun automaticallyCleared(): Flow<Set<ClearableData>>
}
