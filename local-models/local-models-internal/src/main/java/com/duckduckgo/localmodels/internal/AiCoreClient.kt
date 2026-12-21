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

package com.duckduckgo.localmodels.internal

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.localmodels.impl.LocalModelPrompt
import com.duckduckgo.localmodels.impl.LocalModelPrompts
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.ModelReleaseStage
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generationConfig
import com.google.mlkit.genai.prompt.modelConfig
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

interface AiCoreClient {
    suspend fun status(): Int

    fun download(): Flow<DownloadStatus>

    suspend fun modelName(): String

    suspend fun tokenLimit(): Int

    suspend fun countTokens(prompt: LocalModelPrompt, userMessage: String): Int

    fun generate(prompt: LocalModelPrompt, userMessage: String): Flow<AiCoreOutput>
}

data class AiCoreOutput(
    val text: String,
    val finishReason: Int?,
    val promptTokens: Int?,
    val outputTokens: Int?,
)

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class MlKitAiCoreClient @Inject constructor() : AiCoreClient {

    private val model by lazy {
        Generation.getClient(
            generationConfig {
                modelConfig = modelConfig {
                    releaseStage = ModelReleaseStage.STABLE
                    preference = ModelPreference.FAST
                }
            },
        )
    }

    override suspend fun status(): Int = model.checkStatus()

    override fun download(): Flow<DownloadStatus> = model.download()

    override suspend fun modelName(): String = model.getBaseModelName()

    override suspend fun tokenLimit(): Int = model.getTokenLimit()

    override suspend fun countTokens(prompt: LocalModelPrompt, userMessage: String): Int =
        model.countTokens(request(prompt, userMessage)).totalTokens

    override fun generate(prompt: LocalModelPrompt, userMessage: String): Flow<AiCoreOutput> =
        model.generateContentStream(request(prompt, userMessage)).map { response ->
            val candidate = response.candidates.firstOrNull()
            AiCoreOutput(
                text = candidate?.text.orEmpty(),
                finishReason = candidate?.finishReason,
                promptTokens = response.usageMetadata?.promptTokenCount,
                outputTokens = response.usageMetadata?.candidatesTokenCount,
            )
        }

    private fun request(prompt: LocalModelPrompt, userMessage: String): GenerateContentRequest =
        generateContentRequest(TextPart(userMessage)) {
            systemInstruction = prompt.systemInstruction?.let(::SystemInstruction)
            temperature = LocalModelPrompts.TEMPERATURE
            seed = LocalModelPrompts.SEED
            maxOutputTokens = prompt.maxOutputTokens
        }
}
