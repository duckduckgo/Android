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

package com.duckduckgo.duckchat.impl.nativeinput.footer.error

import android.content.Context
import android.view.ContextThemeWrapper
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InputContext
import com.duckduckgo.duckchat.impl.R
import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.duckchat.impl.nativeinput.footer.FakeNativeInputFooterHost
import com.duckduckgo.duckchat.impl.nativeinput.footer.FooterType
import com.duckduckgo.duckchat.impl.nativeinput.footer.NativeInputFooterContext
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError.Lifetime.PERSISTENT
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError.Lifetime.TEMPORARY
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ErrorFooterPluginTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = ContextThemeWrapper(
        ApplicationProvider.getApplicationContext(),
        com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Light,
    )
    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java, ioDispatcher = coroutineRule.testDispatcher)
    private val store = RealNativeInputErrorStore(coroutineRule.testScope)
    private val hostContext = MutableStateFlow(footerContext())
    private val testee = ErrorFooterPlugin(feature, store)

    private val fileTooLarge = NativeInputError(key = "file_size", message = "File too large", lifetime = PERSISTENT)

    @Before
    fun setUp() {
        feature.nativeInputErrorFooter().setRawStoredState(Toggle.State(enable = true))
    }

    @Test
    fun whenTheTabHasAPersistentErrorThenAPersistentErrorRowShowsItsMessage() = runTest {
        store.show(SCOPE, fileTooLarge)
        val footer = testee.createFooter(context, hostContext, FakeNativeInputFooterHost())

        footer.state.test {
            val state = awaitItem()

            assertTrue(state.visible)
            assertEquals(FooterType.PERSISTENT_ERROR, state.type)
            assertFalse(state.blocksComposer)
            assertEquals("File too large", footer.view.findViewById<TextView>(R.id.errorFooterMessage).text.toString())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTheTabHasATemporaryErrorThenATemporaryErrorRowShows() = runTest {
        store.show(SCOPE, NativeInputError(key = "page", message = "Can't read page", lifetime = TEMPORARY))

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertEquals(FooterType.TEMPORARY_ERROR, awaitItem().type)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTheErrorClearsThenTheRowHides() = runTest {
        store.show(SCOPE, fileTooLarge)

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertTrue(awaitItem().visible)

            store.clear(SCOPE, fileTooLarge.key)

            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTheFlagIsOffThenNoRowShows() = runTest {
        feature.nativeInputErrorFooter().setRawStoredState(Toggle.State(enable = false))
        store.show(SCOPE, fileTooLarge)

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSearchIsSelectedThenNoRowShows() = runTest {
        hostContext.value = footerContext(isDuckAiSelected = false)
        store.show(SCOPE, fileTooLarge)

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenEditingAPromptThenNoRowShows() = runTest {
        hostContext.value = footerContext(isEditing = true)
        store.show(SCOPE, fileTooLarge)

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTheErrorBelongsToTheContextualSheetThenTheAddressBarShowsNoRow() = runTest {
        store.show(SCOPE.copy(contextual = true), fileTooLarge)

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertFalse(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTheContextualSheetHasAnErrorThenItsRowShows() = runTest {
        hostContext.value = footerContext(inputContext = InputContext.DUCK_AI_CONTEXTUAL)
        store.show(SCOPE.copy(contextual = true), fileTooLarge)

        testee.createFooter(context, hostContext, FakeNativeInputFooterHost()).state.test {
            assertTrue(awaitItem().visible)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun footerContext(
        isDuckAiSelected: Boolean = true,
        inputContext: InputContext = InputContext.DUCK_AI,
        isEditing: Boolean = false,
    ) = NativeInputFooterContext(
        isDuckAiSelected = isDuckAiSelected,
        isEditing = isEditing,
        browserMode = BrowserMode.REGULAR,
        isInputFocused = true,
        inputContext = inputContext,
        tabId = SCOPE.tabId,
    )

    private companion object {
        val SCOPE = NativeInputErrorScope(tabId = "tab", contextual = false)
    }
}
