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

package com.duckduckgo.duckchat.impl.helper

import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import org.json.JSONArray
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

data class PendingNativeImage(
    val base64Data: String,
    val format: String,
)

data class PendingNativeFile(
    val base64Data: String,
    val fileName: String,
    val mimeType: String,
)

data class PendingNativePrompt(
    val prompt: String,
    val modelId: String?,
    val reasoningEffort: String?,
    val selectedTool: String? = null,
    val images: List<PendingNativeImage> = emptyList(),
    val files: List<PendingNativeFile> = emptyList(),
    val pastedTexts: List<String> = emptyList(),
    /** False when the user could not have seen the terms (e.g. the search-only address bar), so sending must not accept them. */
    val carriesTermsConsent: Boolean = true,
    /** The pages of the tabs attached to the prompt, read when it was submitted. */
    val pageContext: JSONArray? = null,
)

interface PendingNativePromptStore {
    fun store(
        prompt: String,
        modelId: String?,
        reasoningEffort: String?,
        selectedTool: String? = null,
        images: List<PendingNativeImage> = emptyList(),
        files: List<PendingNativeFile> = emptyList(),
        pastedTexts: List<String> = emptyList(),
        carriesTermsConsent: Boolean = true,
        pageContext: JSONArray? = null,
    )
    fun consume(): PendingNativePrompt?
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealPendingNativePromptStore @Inject constructor() : PendingNativePromptStore {

    private val pending = AtomicReference<PendingNativePrompt?>(null)

    override fun store(
        prompt: String,
        modelId: String?,
        reasoningEffort: String?,
        selectedTool: String?,
        images: List<PendingNativeImage>,
        files: List<PendingNativeFile>,
        pastedTexts: List<String>,
        carriesTermsConsent: Boolean,
        pageContext: JSONArray?,
    ) {
        pending.set(PendingNativePrompt(prompt, modelId, reasoningEffort, selectedTool, images, files, pastedTexts, carriesTermsConsent, pageContext))
    }

    override fun consume(): PendingNativePrompt? {
        return pending.getAndSet(null)
    }
}
