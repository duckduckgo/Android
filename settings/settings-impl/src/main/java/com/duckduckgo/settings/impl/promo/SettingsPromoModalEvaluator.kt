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

package com.duckduckgo.settings.impl.promo

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.promptscoordinator.api.ModalEvaluator
import com.duckduckgo.promptscoordinator.api.ModalEvaluator.EvaluationResult
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import javax.inject.Inject

/**
 * The only way a Settings promo starts, so a start counts against the prompts coordinator's gap like any other modal.
 * A promo that is already live returns [EvaluationResult.Skipped], since nothing new reached the user.
 */
@ContributesIntoSet(AppScope::class, binding = binding<ModalEvaluator>())
class SettingsPromoModalEvaluator @Inject constructor(
    private val engine: SettingsPromoEngine,
) : ModalEvaluator {

    override val priority: Int = 1000
    override val evaluatorId: String = "settings_promo"

    override suspend fun evaluate(): EvaluationResult =
        if (engine.tryStart()) EvaluationResult.ModalShown else EvaluationResult.Skipped
}
