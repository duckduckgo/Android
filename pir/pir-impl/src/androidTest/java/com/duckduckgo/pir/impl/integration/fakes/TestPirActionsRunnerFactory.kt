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

package com.duckduckgo.pir.impl.integration.fakes

import android.content.Context
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.pir.impl.common.EmailDataResolver
import com.duckduckgo.pir.impl.common.PirBrokerUserAgentResolver
import com.duckduckgo.pir.impl.common.PirJob.RunType
import com.duckduckgo.pir.impl.common.PirWebViewUserAgent
import com.duckduckgo.pir.impl.common.RealPirActionsRunner
import com.duckduckgo.pir.impl.common.actions.RealPirActionsRunnerStateEngineFactory
import com.duckduckgo.pir.impl.models.Broker
import com.duckduckgo.pir.impl.scripts.RealBrokerActionProcessor
import com.duckduckgo.pir.impl.vpnbypass.PirVpnBypass
import kotlinx.coroutines.CoroutineScope

/**
 * Factory to create RealPirActionsRunner instances with test dependencies.
 */
class TestPirActionsRunnerFactory(
    private val dispatcherProvider: DispatcherProvider,
    private val pirDetachedWebViewProvider: FakePirDetachedWebViewProvider,
    private val brokerActionProcessor: RealBrokerActionProcessor,
    private val nativeBrokerActionHandler: FakeNativeBrokerActionHandler,
    private val emailDataResolver: EmailDataResolver,
    private val engineFactory: RealPirActionsRunnerStateEngineFactory,
    private val coroutineScope: CoroutineScope,
) : RealPirActionsRunner.Factory {
    override fun create(
        context: Context,
        pirScriptToLoad: String,
        runType: RunType,
    ): RealPirActionsRunner {
        return RealPirActionsRunner(
            dispatcherProvider = dispatcherProvider,
            pirDetachedWebViewProvider = pirDetachedWebViewProvider,
            brokerUserAgentResolver = object : PirBrokerUserAgentResolver {
                override suspend fun resolve(broker: Broker) = PirWebViewUserAgent(broker.userAgent ?: TEST_USER_AGENT)
            },
            brokerActionProcessor = brokerActionProcessor,
            nativeBrokerActionHandler = nativeBrokerActionHandler,
            emailDataResolver = emailDataResolver,
            engineFactory = engineFactory,
            pirVpnBypass = object : PirVpnBypass {
                override suspend fun prepareForStep() = Unit
            },
            coroutineScope = coroutineScope,
            runType = runType,
            context = context,
            pirScriptToLoad = pirScriptToLoad,
        )
    }
}

private const val TEST_USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"
