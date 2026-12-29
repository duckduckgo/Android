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

package com.duckduckgo.duckchat.impl.ui.nativeinput.attachment

import com.duckduckgo.duckchat.impl.models.AIChatAttachmentUsage
import com.duckduckgo.duckchat.impl.nativeinput.ChatStateStore
import org.junit.Assert.assertEquals
import org.junit.Test

class RealLimitsHandlerTest {

    private val testee = RealLimitsHandler()
    private val used = AIChatAttachmentUsage(imagesUsed = 3, filesUsed = 1, fileSizeBytesUsed = 10L)

    @Test
    fun whenUsageSetForOneChatThenOtherChatsStartEmpty() {
        testee.setUsage("tab-1", used)

        assertEquals(used, testee.usageFor("tab-1").value)
        assertEquals(AIChatAttachmentUsage(), testee.usageFor("tab-2").value)
        assertEquals(AIChatAttachmentUsage(), testee.usageFor(ChatStateStore.contextualKey("tab-1")).value)
    }

    @Test
    fun whenResetThenOnlyThatChatIsEmptied() {
        val tab = testee.usageFor("tab-1")
        testee.setUsage("tab-1", used)
        testee.setUsage("tab-2", used)

        testee.reset("tab-1")

        assertEquals(AIChatAttachmentUsage(), tab.value)
        assertEquals(used, testee.usageFor("tab-2").value)
    }

    @Test
    fun whenTabClearedThenItsSheetUsageIsDroppedToo() {
        val sheet = testee.usageFor(ChatStateStore.contextualKey("tab-1"))
        testee.setUsage("tab-1", used)
        testee.setUsage(ChatStateStore.contextualKey("tab-1"), used)
        testee.setUsage("tab-2", used)

        testee.clearTab("tab-1")

        assertEquals(AIChatAttachmentUsage(), sheet.value)
        assertEquals(AIChatAttachmentUsage(), testee.usageFor("tab-1").value)
        assertEquals(used, testee.usageFor("tab-2").value)
    }

    @Test
    fun whenAllClearedThenEveryChatIsEmpty() {
        val tab = testee.usageFor("tab-1")
        testee.setUsage("tab-1", used)

        testee.clearAll()

        assertEquals(AIChatAttachmentUsage(), tab.value)
        assertEquals(AIChatAttachmentUsage(), testee.usageFor("tab-1").value)
    }
}
