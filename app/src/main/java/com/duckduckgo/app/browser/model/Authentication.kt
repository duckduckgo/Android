/*
 * Copyright (c) 2019 DuckDuckGo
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

package com.duckduckgo.app.browser.model

import android.webkit.HttpAuthHandler
import okhttp3.HttpUrl

data class BasicAuthenticationRequest(
    val handler: HttpAuthHandler,
    val host: String,
    val realm: String,
    val site: String,
    /** The origin that asked for the credentials, or null when the app can't tell which of the host's origins did. */
    val origin: HttpUrl? = null,
)

data class BasicAuthenticationCredentials(
    val username: String,
    val password: String,
)
