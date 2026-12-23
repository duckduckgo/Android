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

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabAttachmentPayloadBuilderTest {

    @Test
    fun whenPagesAreGivenThenTheyAreSentAsAnArrayInOrder() {
        val pages = listOf(
            JSONObject().put("title", "Page A").put("tabId", "tab-a"),
            JSONObject().put("title", "Page B").put("tabId", "tab-b"),
        )

        assertEquals(
            """[{"title":"Page A","tabId":"tab-a"},{"title":"Page B","tabId":"tab-b"}]""",
            TabAttachmentPayloadBuilder.toJson(pages).toString(),
        )
    }

    @Test
    fun whenThereIsNoPageThenThereIsNoPayload() {
        assertNull(TabAttachmentPayloadBuilder.toJson(emptyList()))
    }
}
