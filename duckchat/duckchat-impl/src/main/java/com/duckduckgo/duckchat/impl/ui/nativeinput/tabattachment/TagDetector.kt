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

data class TagQuery(
    val atIndex: Int,
    val query: String,
) {
    /** One past the last character of the mention, which is where the caret sits. */
    val end: Int get() = atIndex + 1 + query.length
}

object TagDetector {

    fun detect(
        text: String,
        selectionStart: Int,
        selectionEnd: Int = selectionStart,
    ): TagQuery? {
        if (selectionStart != selectionEnd) return null
        if (selectionStart < 1 || selectionStart > text.length) return null

        val beforeCursor = text.take(selectionStart)
        val atIndex = beforeCursor.lastIndexOf('@')
        if (atIndex < 0) return null

        // An @ inside a word is an email address or a handle, not a mention.
        if (atIndex > 0 && !beforeCursor[atIndex - 1].isWhitespace()) return null

        val query = beforeCursor.substring(atIndex + 1)

        // "@ " and a line break are how the user moves on without picking a tab.
        if (query.startsWith(' ') || query.contains('\n')) return null

        return TagQuery(atIndex = atIndex, query = query)
    }
}
