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

package com.duckduckgo.deviceauth.impl

import androidx.fragment.app.FragmentActivity
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.Response.Allowed
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock
import kotlin.time.TestTimeSource

class ShowPromptsInTest {
    @Test
    fun `later call replaces the earlier one so prompts show only in the last UI`() = runTest {
        val shownIn = mutableMapOf<FragmentActivity, MutableList<Prompt>>()
        val binder = PromptBinder { activity, prompts, _ ->
            backgroundScope.launch { prompts.filterNotNull().collect { shownIn.getOrPut(activity) { mutableListOf() } += it } }
        }
        val authenticator = newDeviceSecurity(TestTimeSource(), promptBinder = binder).newAuthenticator(passwordsScope, backgroundScope)
        val first = mock<FragmentActivity>()
        val second = mock<FragmentActivity>()

        authenticator.showPromptsIn(first)
        runCurrent()
        authenticator.showPromptsIn(second)
        val attempt = async { authenticator.authenticate(request) }
        val prompt = authenticator.verifyPrompt()
        runCurrent()

        assertEquals(mapOf(second to listOf(prompt)), shownIn)
        prompt.onVerified()
        assertEquals(Allowed.UserVerified, attempt.await())
    }
}
