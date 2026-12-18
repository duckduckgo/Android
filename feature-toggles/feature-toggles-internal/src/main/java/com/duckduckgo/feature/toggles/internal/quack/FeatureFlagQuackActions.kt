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

import android.annotation.SuppressLint
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.quack.QuackAction
import com.duckduckgo.quack.QuackAction.Args
import com.duckduckgo.quack.QuackAction.Outcome
import com.duckduckgo.quack.QuackAction.Output
import com.duckduckgo.quack.QuackAction.Param
import com.duckduckgo.quack.hints
import com.duckduckgo.quack.required
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import javax.inject.Inject

@ContributesIntoSet(AppScope::class, binding = binding<QuackAction>())
class ToggleFeatureFlagQuackAction @Inject constructor(
    flags: FeatureFlags,
) : FeatureFlagQuackAction(flags) {
    override val id = "ff.toggle"
    override val description = "Toggle a feature flag"

    override fun targetState(toggle: Toggle) = !toggle.isEnabled()
}

@ContributesIntoSet(AppScope::class, binding = binding<QuackAction>())
class EnableFeatureFlagQuackAction @Inject constructor(
    flags: FeatureFlags,
) : FeatureFlagQuackAction(flags) {
    override val id = "ff.enable"
    override val description = "Enable a feature flag"

    override fun targetState(toggle: Toggle) = true
}

@ContributesIntoSet(AppScope::class, binding = binding<QuackAction>())
class DisableFeatureFlagQuackAction @Inject constructor(
    flags: FeatureFlags,
) : FeatureFlagQuackAction(flags) {
    override val id = "ff.disable"
    override val description = "Disable a feature flag"

    override fun targetState(toggle: Toggle) = false
}

abstract class FeatureFlagQuackAction(
    private val flags: FeatureFlags,
) : QuackAction {
    private val flagName by lazy {
        Param.string("name", "Feature flag name")
            .required()
            .hints(flags.names)
    }

    final override val params: List<Param<*>> by lazy { listOf(flagName) }

    abstract fun targetState(toggle: Toggle): Boolean

    @SuppressLint("DenyListedApi")
    final override suspend fun run(args: Args, output: Output): Outcome {
        val name = args[flagName].trim()
        val toggle = flags.find(name) ?: return Outcome.Error("No feature flag named $name")

        val targetState = targetState(toggle)
        val storedState = toggle.getRawStoredState() ?: State()
        toggle.setRawStoredState(storedState.copy(remoteEnableState = targetState))

        val isEnabled = toggle.isEnabled()
        val label = if (isEnabled) "enabled" else "disabled"
        return if (isEnabled == targetState) {
            Outcome.Ok("$name is $label")
        } else {
            Outcome.Error("Failed to change $name, it stays $label")
        }
    }
}
