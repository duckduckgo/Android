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

package com.duckduckgo.duckchat.impl.nativeinput.footer.imagefailure

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.nativeinput.footer.FakeNativeInputFooterHost
import com.duckduckgo.duckchat.impl.nativeinput.footer.FooterType
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImageAttachmentFailedFooterPluginTest {

    private val context: Context = ContextThemeWrapper(
        ApplicationProvider.getApplicationContext(),
        com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Light,
    )
    private val hostContext = MutableStateFlow(duckAiContext())
    private val failures = ImageAttachmentFailures()
    private val testee = ImageAttachmentFailedFooterPlugin(failures)

    @Test
    fun whenTheTabsImageFailedThenFooterVisible() = runTest {
        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertFalse(awaitItem().visible)

            failures.report(TAB)
            val state = awaitItem()
            assertTrue(state.visible)
            assertEquals(FooterType.TEMPORARY_ERROR, state.type)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenAnotherTabsImageFailedThenFooterHidden() = runTest {
        failures.report("other")

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSearchSelectedOrEditingThenFooterHidden() = runTest {
        failures.report(TAB)

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertTrue(awaitItem().visible)

            hostContext.value = duckAiContext(isDuckAiSelected = false)
            assertFalse(awaitItem().visible)

            hostContext.value = duckAiContext(isEditing = true)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDismissedThenFooterHiddenAndTheFailureCleared() = runTest {
        failures.report(TAB)
        val footer = testee.createFooter(context, hostContext, FakeNativeInputFooterHost())

        footer.state.test {
            assertTrue(awaitItem().visible)

            footer.view.findViewById<View>(R.id.imageAttachmentFailedFooterDismiss).performClick()
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(failures.tabIds.value.isEmpty())
    }

    @Test
    fun whenPromptSubmittedThenFooterHiddenAndTheFailureCleared() = runTest {
        failures.report(TAB)

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertTrue(awaitItem().visible)

            hostContext.value = duckAiContext(promptSubmissions = 1)
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(failures.tabIds.value.isEmpty())
    }

    private fun duckAiContext(
        isDuckAiSelected: Boolean = true,
        isEditing: Boolean = false,
        promptSubmissions: Int = 0,
    ) = NativeInputFooterContext(
        isDuckAiSelected = isDuckAiSelected,
        isEditing = isEditing,
        browserMode = BrowserMode.REGULAR,
        isInputFocused = true,
        inputContext = NativeInputState.InputContext.DUCK_AI,
        promptSubmissions = promptSubmissions,
        tabId = TAB,
    )

    private companion object {
        const val TAB = "tab"
    }
}
