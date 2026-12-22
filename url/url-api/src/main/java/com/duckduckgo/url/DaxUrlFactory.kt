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

/** Creates [DaxUrl] and [DaxHost] instances. */
interface DaxUrlFactory {

    /** Parses [url] into a [DaxUrl]. Never fails: a String without a host gives a [DaxUrl] whose [DaxUrl.host] is null. */
    fun parseUrl(url: String): DaxUrl

    /** Parses [host] into a [DaxHost], or null when it has no resolvable host. */
    fun parseHost(host: String): DaxHost?

    /**
     * The threat-feed canonical form of [url]. `www.` is stripped once, before the host is cut to its last six
     * labels, so the resulting [DaxUrl.host] can still start with `www.`.
     * Returns [url] unchanged when it can't be canonicalized.
     */
    fun canonicalizeForThreatFeed(url: DaxUrl): DaxUrl
}
