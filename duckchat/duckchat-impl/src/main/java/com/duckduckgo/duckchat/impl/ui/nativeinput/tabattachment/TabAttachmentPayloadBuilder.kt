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

import org.json.JSONArray
import org.json.JSONObject

object TabAttachmentPayloadBuilder {

    /** The `pageContext` value of a prompt that carries [pages], or null when there is none and the key must be left out. */
    fun toJson(pages: List<JSONObject>): JSONArray? {
        if (pages.isEmpty()) return null
        return JSONArray().apply {
            pages.forEach { page -> put(page) }
        }
    }
}
