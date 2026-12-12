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

import app.cash.turbine.test
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError.Lifetime.PERSISTENT
import com.duckduckgo.duckchat.impl.nativeinput.footer.error.NativeInputError.Lifetime.TEMPORARY
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RealNativeInputErrorStoreTest {

    private val fileTooLarge = NativeInputError(key = "file_size", message = "File too large", lifetime = PERSISTENT)
    private val pageCount = NativeInputError(key = "page_count", message = "Too many pages", lifetime = PERSISTENT)
    private val cantReadPage = NativeInputError(key = "page_context", message = "Can't read page", lifetime = TEMPORARY)

    @Test
    fun whenNoErrorWasShownThenNothingShows() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)

        testee.shown(TAB).test {
            assertNull(awaitItem())
        }
    }

    @Test
    fun whenTwoErrorsAreShownThenTheNewestShows() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)

        testee.show(TAB, fileTooLarge)
        testee.show(TAB, pageCount)

        testee.shown(TAB).test {
            assertEquals(pageCount, awaitItem())
        }
    }

    @Test
    fun whenTheNewestErrorClearsThenTheOneItReplacedReturns() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)
        testee.show(TAB, fileTooLarge)
        testee.show(TAB, pageCount)

        testee.shown(TAB).test {
            assertEquals(pageCount, awaitItem())

            testee.clear(TAB, pageCount.key)

            assertEquals(fileTooLarge, awaitItem())
        }
    }

    @Test
    fun whenAnOlderErrorIsShownAgainThenItBecomesTheNewest() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)
        testee.show(TAB, fileTooLarge)
        testee.show(TAB, pageCount)

        testee.show(TAB, fileTooLarge.copy(message = "File too large, updated"))

        testee.shown(TAB).test {
            assertEquals("File too large, updated", awaitItem()?.message)

            testee.clear(TAB, fileTooLarge.key)

            assertEquals(pageCount, awaitItem())
        }
    }

    @Test
    fun whenATemporaryErrorExpiresThenThePersistentErrorItReplacedReturns() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)
        testee.show(TAB, fileTooLarge)
        testee.show(TAB, cantReadPage)

        testee.shown(TAB).test {
            assertEquals(cantReadPage, awaitItem())

            advancePast(TEMPORARY_ERROR_DURATION.inWholeMilliseconds)

            assertEquals(fileTooLarge, awaitItem())
        }
    }

    @Test
    fun whenATemporaryErrorExpiresThenNothingShows() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)
        testee.show(TAB, cantReadPage)

        testee.shown(TAB).test {
            assertEquals(cantReadPage, awaitItem())

            advanceTimeBy(TEMPORARY_ERROR_DURATION.inWholeMilliseconds - 1)
            expectNoEvents()

            advancePast(1)

            assertNull(awaitItem())
        }
    }

    @Test
    fun whenATemporaryErrorIsShownAgainThenItsTimerRestarts() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)
        testee.show(TAB, cantReadPage)
        advanceTimeBy(TEMPORARY_ERROR_DURATION.inWholeMilliseconds - 1)

        testee.show(TAB, cantReadPage)
        advancePast(1)

        testee.shown(TAB).test {
            assertEquals(cantReadPage, awaitItem())

            advancePast(TEMPORARY_ERROR_DURATION.inWholeMilliseconds)

            assertNull(awaitItem())
        }
    }

    @Test
    fun whenAPersistentErrorIsShownThenItDoesNotExpire() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)
        testee.show(TAB, fileTooLarge)

        advancePast(TEMPORARY_ERROR_DURATION.inWholeMilliseconds * 10)

        testee.shown(TAB).test {
            assertEquals(fileTooLarge, awaitItem())
        }
    }

    @Test
    fun whenAnErrorIsShownForOneTabThenOtherTabsShowNothing() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)

        testee.show(TAB, fileTooLarge)

        testee.shown(OTHER_TAB).test {
            assertNull(awaitItem())
        }
    }

    @Test
    fun whenAnErrorIsShownInTheContextualSheetThenTheTabsAddressBarShowsNothing() = runTest {
        val testee = RealNativeInputErrorStore(backgroundScope)

        testee.show(CONTEXTUAL_TAB, fileTooLarge)

        testee.shown(TAB).test {
            assertNull(awaitItem())
        }
    }

    private fun TestScope.advancePast(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private companion object {
        val TAB = NativeInputErrorScope(tabId = "tab", contextual = false)
        val OTHER_TAB = NativeInputErrorScope(tabId = "other", contextual = false)
        val CONTEXTUAL_TAB = TAB.copy(contextual = true)
    }
}
