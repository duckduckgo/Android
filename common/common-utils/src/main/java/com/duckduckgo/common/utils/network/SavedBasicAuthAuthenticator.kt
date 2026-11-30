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

import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import javax.inject.Inject

/**
 * Answers HTTP Basic challenges with the credentials the user typed into the browser's sign-in dialog on the challenging
 * origin, so a request made outside the WebView can fetch what the user signed in to.
 */
class SavedBasicAuthAuthenticator @Inject constructor(
    private val savedCredentials: SavedBasicAuthCredentials,
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        val authorization = authorization(response) ?: return null
        return response.request.newBuilder().header("Authorization", authorization).build()
    }

    fun authorization(challenged: Response): String? {
        if (challenged.code != HTTP_UNAUTHORIZED) return null
        // The saved credentials were already sent and rejected; retrying them again would loop.
        if (challenged.request.header("Authorization") != null) return null
        val challenge = challenged.challenges().firstOrNull { it.scheme.equals("Basic", ignoreCase = true) } ?: return null
        val (username, password) = savedCredentials.typedOn(challenged.request.url, challenge.realm.orEmpty()) ?: return null
        // Chromium encodes Basic credentials as UTF-8, while OkHttp defaults to ISO-8859-1.
        return Credentials.basic(username, password, Charsets.UTF_8)
    }
}
