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

package com.duckduckgo.url.impl

import com.duckduckgo.url.DaxDomain
import java.security.MessageDigest

/**
 * The single [DaxDomain] implementation. [host] is an already-normalized host (see [RealDaxUrl.domain]);
 * callers only obtain one through the provider, so the invariant holds.
 */
internal class RealDaxDomain(
    internal val host: String,
) : DaxDomain {

    override fun hash(): String =
        MessageDigest.getInstance("SHA-256").digest(host.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    override fun sameOrSubdomain(child: DaxDomain): Boolean {
        // Every DaxDomain is produced by DaxUrlProvider (no public constructor), so it is always a
        // RealDaxDomain — the cast is intentional. Do not "soften" it to equals/toString: this is a
        // protection matcher, where a silent wrong match is worse than a loud failure on a foreign impl.
        val childHost = (child as RealDaxDomain).host
        return host == childHost || childHost.endsWith(".$host")
    }

    override fun equals(other: Any?): Boolean = other is RealDaxDomain && other.host == host

    override fun hashCode(): Int = host.hashCode()

    override fun toString(): String = "DaxDomain(host=$host)"
}
