/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.duckchat.impl.messaging

import com.duckduckgo.common.utils.AppUrl
import com.duckduckgo.contentscopescripts.api.ContentScopeJsMessageHandlersPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.api.DuckAiHostProvider
import com.duckduckgo.js.messaging.api.JsMessage
import com.duckduckgo.js.messaging.api.JsMessageCallback
import com.duckduckgo.js.messaging.api.JsMessageHandler
import com.duckduckgo.js.messaging.api.JsMessaging
import dev.zacsweers.metro.ContributesIntoSet
import javax.inject.Inject

@ContributesIntoSet(AppScope::class)
class DuckChatContentScopeJsMessageHandler @Inject constructor(
    private val duckAiHostProvider: DuckAiHostProvider,
) : ContentScopeJsMessageHandlersPlugin {
    override fun getJsMessageHandler(): JsMessageHandler =
        object : JsMessageHandler {
            override fun process(
                jsMessage: JsMessage,
                jsMessaging: JsMessaging,
                jsMessageCallback: JsMessageCallback?,
            ) {
                jsMessageCallback?.process(featureName, jsMessage.method, jsMessage.id ?: "", jsMessage.params)
            }

            override val allowedDomains: List<String> =
                listOf(
                    AppUrl.Url.HOST,
                    duckAiHostProvider.getHost(),
                )

            override val featureName: String = "aiChat"
            override val methods: List<String> =
                listOf(
                    "getAIChatNativeHandoffData",
                    "getAIChatNativeConfigValues",
                    "openAIChat",
                    "closeAIChat",
                    "openAIChatSettings",
                    "responseState",
                    "hideChatInput",
                    "showChatInput",
                    "reportMetric",
                    "openKeyboard",
                    "getAIChatPageContext",
                    "togglePageContextTelemetry",
                    "submitAIChatPageContext",
                    "userDidAcceptTermsAndConditions",
                    "getAIChatNativePrompt",
                    "voiceSessionStarted",
                    "voiceSessionEnded",
                    "responseReceived",
                    "showModelPicker",
                    "disableChatInput",
                    "enableChatInput",
                    "editPrompt",
                    "cancelEdit",
                    "getAIChats",
                    "aiChatPromoVisibility",
                    "executeClientTool",
                    "openChatActionHandled",
                    "startAIChatLocalRun",
                    "cancelAIChatLocalRun",
                    "requestAIChatLocalModelAccess",
                )
        }
}
