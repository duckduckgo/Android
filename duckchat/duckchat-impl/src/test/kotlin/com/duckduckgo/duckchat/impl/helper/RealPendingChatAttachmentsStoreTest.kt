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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class RealPendingChatAttachmentsStoreTest {

    private val testee = RealPendingChatAttachmentsStore()

    private val image = PendingChatAttachment.Image(File("image"))

    @Test
    fun whenAttachmentPutThenItsTokenTakesIt() {
        val token = testee.put(image)

        assertEquals(image, testee.take(token))
    }

    @Test
    fun whenAttachmentTakenThenTakingAgainReturnsNull() {
        val token = testee.put(image)
        testee.take(token)

        assertNull(testee.take(token))
    }

    @Test
    fun whenTokenUnknownThenTakeReturnsNullAndLeavesTheAttachment() {
        val token = testee.put(image)

        assertNull(testee.take("forged"))
        assertEquals(image, testee.take(token))
    }

    @Test
    fun whenNothingPutThenTakeReturnsNull() {
        assertNull(testee.take("forged"))
    }

    @Test
    fun whenAnotherAttachmentPutThenOnlyTheNewTokenTakesOne() {
        val other = PendingChatAttachment.Image(File("other"))
        val first = testee.put(image)
        val second = testee.put(other)

        assertNotEquals(first, second)
        assertNull(testee.take(first))
        assertEquals(other, testee.take(second))
    }
}
