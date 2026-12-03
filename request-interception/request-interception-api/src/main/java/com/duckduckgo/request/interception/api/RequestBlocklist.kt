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

package com.duckduckgo.request.interception.api

import android.net.Uri
import com.duckduckgo.url.DaxUrl

interface RequestBlocklist {
    /**
     * Checks whether a request is contained in the blocklist rules
     * from the Privacy Configuration.
     *
     * @param documentUrl the URL of the page making the request
     * @param requestUrl the URL being requested
     * @return true if the request matches a blocklist rule
     */
    fun containedInBlocklist(documentUrl: Uri, requestUrl: Uri): Boolean

    /** Same as [containedInBlocklist], for a [document] the caller already resolved, so it isn't re-parsed per request. */
    fun containedInBlocklist(document: DaxUrl, requestUrl: Uri): Boolean
}
