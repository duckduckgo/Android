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

package com.duckduckgo.duckchat.impl.ui.nativeinput.tabattachment

import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabAttachmentRepositoryTest {

    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java).apply {
        chatTabAttachments().setRawStoredState(Toggle.State(enable = true))
    }

    private val testee = RealTabAttachmentRepository(feature)

    @Test
    fun whenTabAddedThenItIsStoredAgainstThatInput() {
        assertTrue(testee.add(INPUT, tab("a")))

        assertEquals(listOf(tab("a")), testee.attachments(INPUT).value)
    }

    @Test
    fun whenTabsAddedToDifferentInputsThenTheyAreKeptApart() {
        testee.add(INPUT, tab("a"))
        testee.add("other-input", tab("b"))

        assertEquals(listOf("a"), attachedTo(INPUT))
        assertEquals(listOf("b"), attachedTo("other-input"))
    }

    @Test
    fun whenSameTabAddedTwiceThenItIsRefusedAndStoredOnce() {
        testee.add(INPUT, tab("a"))

        assertFalse(testee.add(INPUT, tab("a")))

        assertEquals(listOf("a"), attachedTo(INPUT))
    }

    @Test
    fun whenLimitReachedThenFurtherTabsAreRefused() {
        assertTrue(testee.add(INPUT, tab("a")))
        assertTrue(testee.add(INPUT, tab("b")))
        assertTrue(testee.add(INPUT, tab("c")))

        assertFalse(testee.add(INPUT, tab("d")))

        assertEquals(listOf("a", "b", "c"), attachedTo(INPUT))
    }

    @Test
    fun whenTabAttachmentsDisabledThenNothingIsAttached() {
        feature.chatTabAttachments().setRawStoredState(Toggle.State(enable = false))

        assertFalse(testee.add(INPUT, tab("a")))

        assertTrue(testee.attachments(INPUT).value.isEmpty())
    }

    @Test
    fun whenTabRemovedThenTheOthersStay() {
        testee.add(INPUT, tab("a"))
        testee.add(INPUT, tab("b"))

        testee.remove(INPUT, "a")

        assertEquals(listOf("b"), attachedTo(INPUT))
    }

    @Test
    fun whenTabRemovedAtTheLimitThenAnotherCanBeAdded() {
        listOf("a", "b", "c").forEach { testee.add(INPUT, tab(it)) }

        testee.remove(INPUT, "b")

        assertTrue(testee.add(INPUT, tab("d")))
    }

    @Test
    fun whenConsumedThenAttachmentsAreReturnedAndCleared() {
        testee.add(INPUT, tab("a"))
        testee.add(INPUT, tab("b"))

        assertEquals(listOf(tab("a"), tab("b")), testee.consume(INPUT))

        assertTrue(testee.attachments(INPUT).value.isEmpty())
        assertTrue(testee.consume(INPUT).isEmpty())
    }

    @Test
    fun whenInputTabClearedThenItsAttachmentsAreDropped() {
        val attachments = testee.attachments(INPUT)
        testee.add(INPUT, tab("a"))

        testee.clear(INPUT)

        assertTrue(attachments.value.isEmpty())
        assertTrue(testee.attachments(INPUT).value.isEmpty())
    }

    @Test
    fun whenAttachedTabClearedThenItIsDroppedFromEveryInput() {
        testee.add(INPUT, tab("closed"))
        testee.add(INPUT, tab("a"))
        testee.add("other-input", tab("closed"))

        testee.clear("closed")

        assertEquals(listOf("a"), attachedTo(INPUT))
        assertTrue(testee.attachments("other-input").value.isEmpty())
    }

    @Test
    fun whenAllClearedThenEveryInputIsEmpty() {
        val attachments = testee.attachments(INPUT)
        testee.add(INPUT, tab("a"))
        testee.add("other-input", tab("b"))

        testee.clearAll()

        assertTrue(attachments.value.isEmpty())
        assertTrue(testee.attachments(INPUT).value.isEmpty())
        assertTrue(testee.attachments("other-input").value.isEmpty())
    }

    @Test
    fun whenNoLimitIsConfiguredThenLimitIsThree() {
        assertEquals(3, testee.limit())
    }

    @Test
    fun whenLimitIsConfiguredThenItIsUsed() {
        givenSettings("""{"maxTabs":5}""")

        assertEquals(5, testee.limit())
        listOf("a", "b", "c", "d", "e").forEach { assertTrue(testee.add(INPUT, tab(it))) }
        assertFalse(testee.add(INPUT, tab("f")))
    }

    @Test
    fun whenConfiguredLimitIsNotUsableThenLimitIsThree() {
        listOf("""{"maxTabs":0}""", """{"maxTabs":-2}""", """{"maxTabs":"many"}""", """{"other":1}""", "not-json").forEach { settings ->
            givenSettings(settings)

            assertEquals(settings, 3, testee.limit())
        }
    }

    private fun givenSettings(settings: String) {
        feature.chatTabAttachments().setRawStoredState(Toggle.State(enable = true, settings = settings))
    }

    private fun attachedTo(inputTabId: String): List<String> = testee.attachments(inputTabId).value.map { it.tabId }

    private fun tab(tabId: String) = TabAttachment(tabId = tabId, title = "Title $tabId", url = "https://example.com/$tabId")

    private companion object {
        const val INPUT = "input-tab"
    }
}
