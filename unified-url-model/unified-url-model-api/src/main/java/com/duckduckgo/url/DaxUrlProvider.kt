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

package com.duckduckgo.url

/** Creates [DaxUrl] and [DaxDomain] instances. */
interface DaxUrlProvider {

    /** Parses [url] into a [DaxUrl]. Never fails: a String without a host gives a [DaxUrl] whose [DaxUrl.domain] is null. */
    fun getUrl(url: String): DaxUrl

    /** Parses [host] into a [DaxDomain], or null when it has no resolvable host. */
    fun getDomain(host: String): DaxDomain?

    /**
     * The threat-feed canonical form of [url].
     * Returns [url] unchanged when it can't be canonicalized.
     */
    fun canonicalize(url: DaxUrl): DaxUrl
}
