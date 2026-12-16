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

package com.duckduckgo.duckchat.impl.responseready

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class ResponseNotificationsStateChangedPluginTest {

    private val state = MutableStateFlow(ResponseReadyNotificationsUserSettings.State.OFF)
    private val userSettings: ResponseReadyNotificationsUserSettings = mock {
        on { state } doReturn this@ResponseNotificationsStateChangedPluginTest.state
    }
    private val testee = ResponseNotificationsStateChangedPlugin(userSettings)

    @Test
    fun `when the setting is on then the event says so`() {
        state.value = ResponseReadyNotificationsUserSettings.State.ON

        val event = testee.getSubscriptionEventData()

        assertEquals("aiChat", event.featureName)
        assertEquals("responseNotificationsStateChanged", event.subscriptionName)
        assertEquals("""{"enabled":true}""", event.params.toString())
    }

    @Test
    fun `when the setting is off then the event says so`() {
        assertEquals("""{"enabled":false}""", testee.getSubscriptionEventData().params.toString())
    }
}
