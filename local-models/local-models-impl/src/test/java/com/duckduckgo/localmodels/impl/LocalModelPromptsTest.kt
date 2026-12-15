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

package com.duckduckgo.localmodels.impl

import com.duckduckgo.localmodels.api.LocalModelRequest
import com.duckduckgo.localmodels.api.LocalModelTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelPromptsTest {

    @Test
    fun whenSummaryChipThenItsSystemPromptAnd512Tokens() {
        val chips = listOf("summarize-page", "key-takeaways", "summarize-thread", "faq-summary", "event-details")

        val prompts = chips.map { LocalModelPrompts.forRequest(summary(action = it)) }

        prompts.forEach {
            assertEquals(512, it.maxOutputTokens)
            assertTrue(it.systemInstruction!!.isNotBlank())
        }
        assertEquals(chips.size, prompts.map { it.systemInstruction }.toSet().size)
    }

    @Test
    fun whenSummarizePageThenSummarizePrompt() {
        val prompt = LocalModelPrompts.forRequest(summary(action = "summarize-page"))

        assertTrue(prompt.systemInstruction!!.startsWith("Summarize the page the user shares clearly and objectively"))
    }

    @Test
    fun whenTitleThenNoSystemPromptAnd32Tokens() {
        val prompt = LocalModelPrompts.forRequest(LocalModelRequest(LocalModelTask.TITLE, action = null, instruction = "Title", content = "c"))

        assertEquals(LocalModelPrompt(systemInstruction = null, maxOutputTokens = 32), prompt)
    }

    @Test
    fun whenActionIsMissingOrUnknownThenSummarizePrompt() {
        val summarize = LocalModelPrompts.forRequest(summary(action = "summarize-page"))

        listOf("unknown", null).forEach {
            assertEquals(summarize, LocalModelPrompts.forRequest(summary(action = it)))
        }
    }

    @Test
    fun whenUserMessageThenInstructionBlankLineContent() {
        assertEquals("Summarize this page.\n\npage text", LocalModelPrompts.userMessage("Summarize this page.", "page text"))
    }

    @Test
    fun whenContentFitsThenNotTrimmed() {
        assertEquals("abcdef" to false, LocalModelPrompts.trim("abcdef", maxChars = 6))
    }

    @Test
    fun whenContentTooLongThenKeepsStartAndEndsWithEllipsis() {
        val (trimmed, truncated) = LocalModelPrompts.trim("abcdefghij", maxChars = 6)

        assertEquals("abc...", trimmed)
        assertTrue(truncated)
    }

    private fun summary(action: String?) =
        LocalModelRequest(LocalModelTask.SUMMARIZE, action = action, instruction = "Summarize this page.", content = "page text")
}
