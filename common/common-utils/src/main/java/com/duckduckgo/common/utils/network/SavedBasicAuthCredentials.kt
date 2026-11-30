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

package com.duckduckgo.common.utils.network

import okhttp3.HttpUrl

/**
 * The HTTP auth credentials the user typed into the browser's sign-in dialog.
 */
fun interface SavedBasicAuthCredentials {
    /**
     * The username and password saved for [realm] on [url]'s host, only when they were typed on [url]'s origin (scheme, host
     * and port). Null when none were saved, or when the browser can't tell they were typed on that origin.
     */
    fun typedOn(url: HttpUrl, realm: String): Pair<String, String>?
}
