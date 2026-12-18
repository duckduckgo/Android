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

import android.net.Uri
import androidx.core.net.toUri
import com.duckduckgo.common.utils.withScheme
import com.duckduckgo.url.DaxDomain
import com.duckduckgo.url.DaxScheme
import com.duckduckgo.url.DaxUrl
import java.net.IDN

/**
 * The single [DaxUrl] implementation. [memoize] selects whether [raw] is parsed once and derived
 * values are cached (true), or every access recomputes (false, mirroring today's re-parse-per-call).
 * Both modes produce identical results; only the repeated work differs. [raw] is kept module-internal,
 * never on the public [DaxUrl] surface.
 *
 * The cheap accessors (path/query) read from [uri] directly rather than caching their own value:
 * `android.net.Uri` caches its parsed components after first access.
 */
internal class RealDaxUrl(
    internal val raw: String,
    internal val memoize: Boolean,
) : DaxUrl {

    private val uri: Uri by held(memoize) { raw.toUri() }

    override val domain: DaxDomain? by held(memoize) {
        uri.withScheme().host
            ?.lowercase()
            ?.let { runCatching { IDN.toASCII(it) }.getOrDefault(it) }
            ?.removePrefix("www.")
            ?.takeIf { it.isNotBlank() }
            ?.let(::RealDaxDomain)
    }

    override val scheme: DaxScheme by held(memoize) { daxSchemeOf(uri.scheme) }

    override val path: String?
        get() = uri.path

    override val query: String?
        get() = uri.query

    override fun contains(regex: Regex): Boolean = regex.containsMatchIn(raw)

    override fun isSameOrSubdomainOf(parent: DaxDomain): Boolean = domain?.let { parent.sameOrSubdomain(it) } ?: false

    override fun isSameOrSubdomainOf(parent: DaxUrl): Boolean = parent.domain?.let { isSameOrSubdomainOf(it) } ?: false

    override fun equals(other: Any?): Boolean = other is RealDaxUrl && other.raw == raw

    override fun hashCode(): Int = raw.hashCode()
}
