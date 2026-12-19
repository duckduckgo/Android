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

/**
 * A parsed URL. The raw String is not exposed. URLs built from the same String are equal, so a [DaxUrl]
 * can be a cache key.
 */
interface DaxUrl {

    /** The normalized [DaxDomain] of this URL, or null when it has no resolvable host. */
    val domain: DaxDomain?

    /** The scheme of this URL; [DaxScheme.Other] when it is neither HTTP nor HTTPS, or missing. */
    val scheme: DaxScheme

    /** The decoded path, or null when there is none (e.g. opaque URLs). */
    val path: String?

    /** The decoded query component (everything after `?`), or null when there is none. */
    val query: String?

    /** True if [regex] matches anywhere in the URL (`find`, not a full match). */
    fun contains(regex: Regex): Boolean

    /** True if this URL's [domain] is [parent] or a subdomain of it; false when there is no [domain]. */
    fun isSameOrSubdomainOf(parent: DaxDomain): Boolean

    /** True if this URL's [domain] is [parent]'s domain or a subdomain of it; false when either has no [domain]. */
    fun isSameOrSubdomainOf(parent: DaxUrl): Boolean
}
