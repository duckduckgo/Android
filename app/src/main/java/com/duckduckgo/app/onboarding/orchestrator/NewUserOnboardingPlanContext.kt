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

package com.duckduckgo.app.onboarding.orchestrator

import com.duckduckgo.onboarding.api.LinearOnboardingResult
import com.duckduckgo.onboarding.api.OnboardingSingleChoiceDataPlugin.Option
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Per-run cross-step state. A fresh instance is created inside
 * [NewUserOnboardingPlanProvider.buildRootPlan]. Holds only cross-step facts — editable
 * selections live in the VM.
 */
class NewUserOnboardingPlanContext {
    /** Raw [com.duckduckgo.appbuildconfig.api.AppBuildConfig.isAppReinstall] result, set by the first-dialog memo. */
    @Volatile
    var isReinstall: Boolean = false

    /**
     * Confirmed input-mode choice, written by the [NewUserOnboardingStepIds.INPUT_SCREEN] step,
     * read by the [NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW] step to decide whether it offers the search/Duck.ai toggle.
     */
    @Volatile
    var inputModeWasAi: Boolean = false

    /**
     * Outcome surfaced on [LinearOnboardingResult]-carrying [com.duckduckgo.onboarding.api.LinearOnboardingState.Completed].
     */
    @Volatile
    var completionResult: LinearOnboardingResult? = null

    /**
     * Set true by the [NewUserOnboardingStepIds.PASSWORD_IMPORT] step when the user taps "Skip", read by the
     * [NewUserOnboardingStepIds.PASSWORD_IMPORT_LAUNCH] precondition to skip launching the passwords import flow
     * and by [NewUserOnboardingStepIds.PASSWORD_IMPORT_COMPLETE] to skip reporting an outcome there is none of.
     */
    @Volatile
    var skipPasswordsImport: Boolean = false

    /**
     * What this run has recorded about the import, written by the
     * [NewUserOnboardingStepIds.PASSWORD_IMPORT_LAUNCH] and [NewUserOnboardingStepIds.PASSWORD_IMPORT_COMPLETE]
     * steps.
     */
    @Volatile
    var passwordImportResult: PasswordImportResult? = null

    /**
     * Chat prompt captured by the custom-AI [NewUserOnboardingStepIds.INPUT_SCREEN_PREVIEW] step,
     * read by the [NewUserOnboardingStepIds.DUCK_AI_DEMO] step.
     */
    @Volatile
    var pendingDuckAiPrompt: String? = null

    /**
     * Duck.ai model picked by the [NewUserOnboardingStepIds.MODEL_PROVIDER] step. Kept for this run only and
     * handed to the chat the run finishes on, so it starts that one chat without becoming the user's default model/provider.
     */
    @Volatile
    var duckAiModel: Option? = null

    /**
     * Set true by the [NewUserOnboardingStepIds.WIDGET_PROMPT] step when the user taps "Skip",
     * read by the [NewUserOnboardingStepIds.ADD_WIDGET] precondition to skip launching the system prompt.
     */
    @Volatile
    var skipAddWidget: Boolean = false

    private val finalizers = CopyOnWriteArrayList<suspend () -> Unit>()

    /**
     * Registers teardown to run once the whole run ends, completed or skipped.
     */
    fun onFinish(block: suspend () -> Unit) {
        finalizers += block
    }

    suspend fun runFinalizers() {
        finalizers.forEach { it() }
    }
}
