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

package com.duckduckgo.feature.toggles.internal.quack

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.FeatureTogglesInventory
import com.duckduckgo.feature.toggles.api.Toggle
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@SingleIn(AppScope::class)
class FeatureFlags @Inject constructor(
    private val inventories: Lazy<Set<FeatureTogglesInventory>>,
) {
    private val toggles: Map<String, Toggle> by lazy {
        runBlocking { inventories.value.flatMap { it.getAll() } }.associateBy { it.flagName() }
    }

    val names: List<String> by lazy { toggles.keys.sorted() }

    fun find(name: String): Toggle? = toggles[name]

    private fun Toggle.flagName(): String {
        val featureName = featureName()
        return featureName.parentName?.let { "$it.${featureName.name}" } ?: featureName.name
    }
}
