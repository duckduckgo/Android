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

package com.duckduckgo.onboarding.api

import com.duckduckgo.feature.toggles.api.Toggle

/**
 * Contribute this plugin to send the base onboarding metrics for [toggle] while the user is enrolled in the experiment.
 *
 * The experiment must also paste `app/src/main/java/com/duckduckgo/app/onboarding/onboarding_metrics.json5`
 * into its `metrics` block in `PixelDefinitions/pixels/native_experiments.json5`.
 */
interface OnboardingExperimentTogglePlugin {
    /** The experiment's toggle. Its cohort and enrollment date tag every base metric pixel. */
    fun toggle(): Toggle
}
