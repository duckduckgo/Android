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
 * A normalized host: lowercased, Punycode, `www.` stripped, so `WWW.Example.com` equals `example.com`.
 * The host String is not exposed. `toString` is for logs only.
 */
interface DaxDomain {

    /** Lowercase hex SHA-256 of the normalized host. */
    fun hash(): String

    /** True if [child] is this domain or a subdomain of it. */
    fun sameOrSubdomain(child: DaxDomain): Boolean
}
