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
package com.duckduckgo.duckchat.impl.responseready.optincard

import android.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class ResponseReadyOptInCardRendererImplTest {
    @get:Rule val coroutineRule = CoroutineTestRule()

    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val testee = ResponseReadyOptInCardRendererImpl(feature, coroutineRule.testDispatcherProvider)
    private val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), CommonR.style.Theme_DuckDuckGo_Light)

    @Test
    fun `when the kill switch is off then no card is created`() = runTest {
        feature.responseReadyOptInCard().setRawStoredState(Toggle.State(enable = false))

        assertNull(testee.create(context, "tab"))
    }

    @Test
    fun `when the kill switch is on then a hidden card is created for the tab`() = runTest {
        feature.responseReadyOptInCard().setRawStoredState(Toggle.State(enable = true))

        val view = testee.create(context, "tab") as ResponseReadyOptInCardView

        assertEquals("tab", view.tabId)
        assertEquals(android.view.View.GONE, view.visibility)
    }
}
