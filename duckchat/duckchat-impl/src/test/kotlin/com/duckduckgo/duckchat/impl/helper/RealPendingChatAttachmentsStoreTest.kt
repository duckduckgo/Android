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

package com.duckduckgo.duckchat.impl.helper

import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.duckchat.impl.models.AIChatModel
import com.duckduckgo.duckchat.impl.ui.nativeinput.attachment.ImageAttachment
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RealPendingChatAttachmentsStoreTest {

    private val testee = RealPendingChatAttachmentsStore()

    private val download = CompletableDeferred<ImageAttachment?>()
    private val model = CompletableDeferred<AIChatModel?>()
    private val image = PendingChatAttachment.Image(download, model, BrowserMode.REGULAR)

    @Test
    fun whenAttachmentPutThenItsTokenTakesIt() {
        val token = testee.put(image)

        assertEquals(image, testee.take(token, BrowserMode.REGULAR))
        assertFalse(download.isCancelled || model.isCancelled)
    }

    @Test
    fun whenAttachmentTakenThenTakingAgainReturnsNull() {
        val token = testee.put(image)
        testee.take(token, BrowserMode.REGULAR)

        assertNull(testee.take(token, BrowserMode.REGULAR))
    }

    @Test
    fun whenTokenUnknownThenTakeReturnsNullAndLeavesTheAttachment() {
        val token = testee.put(image)

        assertNull(testee.take("forged", BrowserMode.REGULAR))
        assertEquals(image, testee.take(token, BrowserMode.REGULAR))
    }

    @Test
    fun whenNothingPutThenTakeReturnsNull() {
        assertNull(testee.take("forged", BrowserMode.REGULAR))
    }

    @Test
    fun whenTakenFromAnotherModeThenNullAndTheAttachmentIsDroppedAndItsDownloadCancelled() {
        val token = testee.put(image)

        assertNull(testee.take(token, BrowserMode.FIRE))
        assertNull(testee.take(token, BrowserMode.REGULAR))
        assertTrue(download.isCancelled && model.isCancelled)
    }

    @Test
    fun whenAnotherAttachmentPutThenOnlyTheNewTokenTakesOneAndTheReplacedDownloadIsCancelled() {
        val other = PendingChatAttachment.Image(CompletableDeferred(), CompletableDeferred(), BrowserMode.REGULAR)
        val first = testee.put(image)
        val second = testee.put(other)

        assertNotEquals(first, second)
        assertNull(testee.take(first, BrowserMode.REGULAR))
        assertEquals(other, testee.take(second, BrowserMode.REGULAR))
        assertTrue(download.isCancelled && model.isCancelled)
    }

    @Test
    fun whenItsModeIsClearedThenTheAttachmentIsDroppedAndItsDownloadCancelled() {
        val token = testee.put(PendingChatAttachment.Image(download, model, BrowserMode.FIRE))

        testee.clear(setOf(BrowserMode.FIRE))

        assertNull(testee.take(token, BrowserMode.FIRE))
        assertTrue(download.isCancelled && model.isCancelled)
    }

    @Test
    fun whenItsModeIsClearedAfterTheChatTookItThenTheDownloadIsStillCancelled() {
        val token = testee.put(PendingChatAttachment.Image(download, model, BrowserMode.FIRE))
        testee.take(token, BrowserMode.FIRE)

        testee.clear(setOf(BrowserMode.FIRE))

        assertTrue(download.isCancelled)
    }

    @Test
    fun whenAnotherModeIsClearedThenATakenDownloadKeepsRunning() {
        val token = testee.put(image)
        testee.take(token, BrowserMode.REGULAR)

        testee.clear(setOf(BrowserMode.FIRE))

        assertFalse(download.isCancelled)
    }

    @Test
    fun whenAnotherModeIsClearedThenTheAttachmentStays() {
        val token = testee.put(image)

        testee.clear(setOf(BrowserMode.FIRE))

        assertEquals(image, testee.take(token, BrowserMode.REGULAR))
        assertFalse(download.isCancelled || model.isCancelled)
    }
}
