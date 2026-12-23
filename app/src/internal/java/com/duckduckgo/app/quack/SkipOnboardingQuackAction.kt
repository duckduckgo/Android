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

package com.duckduckgo.app.quack

import com.duckduckgo.app.onboarding.ui.OnboardingSkipper
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.quack.QuackAction
import com.duckduckgo.quack.QuackAction.Args
import com.duckduckgo.quack.QuackAction.Outcome
import com.duckduckgo.quack.QuackAction.Output
import com.duckduckgo.quack.QuackAction.Param
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import javax.inject.Inject

@ContributesIntoSet(AppScope::class, binding = binding<QuackAction>())
class SkipOnboardingQuackAction @Inject constructor(
    private val onboardingSkipper: OnboardingSkipper,
) : QuackAction {
    override val id = "onboarding.skip"
    override val description = "Mark onboarding as completed"
    override val params = emptyList<Param<*>>()

    override suspend fun run(args: Args, output: Output): Outcome {
        onboardingSkipper.markOnboardingAsCompleted()
        return Outcome.Ok("Onboarding is skipped")
    }
}
