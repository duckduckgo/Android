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

package com.duckduckgo.url.test

import com.duckduckgo.url.DaxDomain
import com.duckduckgo.url.DaxScheme
import com.duckduckgo.url.DaxUrl
import com.duckduckgo.url.DaxUrlProvider
import java.net.IDN
import java.net.Inet4Address
import java.net.InetAddress
import java.security.MessageDigest

/**
 * A pure-JVM [DaxUrlProvider] for unit tests in modules that consume the URL model.
 *
 * Consumers can't reach the real implementation: it lives in `:unified-url-model-impl` (it needs
 * `android.net.Uri`), and only `:app` may depend on an `-impl` module — including on a test
 * classpath. So a migrating module has no way to build a [DaxUrl]/[DaxDomain] for a test, and
 * mocking won't do either, because the real `sameOrSubdomain` casts its argument to its own type.
 * This is the same arrangement as `FakeFeatureToggleFactory` in `:feature-toggles-test`.
 *
 * Host normalization follows the [DaxDomain] contract (lowercased, ASCII/Punycode, `www.` stripped)
 * for the ordinary inputs a matching test uses. It is an approximation, not a second implementation:
 * percent-encoding, IPv6 and userinfo edge cases are not modelled. Tests that turn on any of that
 * belong in `:unified-url-model-impl`, against the real implementation. [canonicalize] is a plain-Kotlin
 * copy of the real threat-feed rules, so a consumer's tests see the same canonical form; the reference
 * tests in `:unified-url-model-impl` pin the real one.
 */
class FakeDaxUrlProvider : DaxUrlProvider {

    override fun getUrl(url: String): DaxUrl = FakeDaxUrl(url)

    override fun getDomain(host: String): DaxDomain? = getUrl(host).domain

    override fun canonicalize(url: DaxUrl): DaxUrl = FakeUrlCanonicalizer.canonicalize(url)
}

private val PERCENT_ESCAPE = Regex("%([0-9a-fA-F]{2})")

/**
 * Mirrors what `Uri` does when it reports a component: `getHost`/`getPath`/`getQuery` all hand back
 * decoded text. Consumers that re-encode on the way out (see `:malicious-site-protection-impl`) only
 * produce the same bytes as the real implementation if the fake decodes on the way in too.
 */
private fun String.percentDecoded(): String =
    PERCENT_ESCAPE.replace(this) { it.groupValues[1].toInt(16).toChar().toString() }

internal class FakeDaxUrl(private val raw: String) : DaxUrl {

    /** [raw] with any scheme removed, i.e. everything from the authority onwards. */
    private val authorityAndBelow: String = raw.substringAfter("://", raw)

    private val authority: String = authorityAndBelow
        .takeWhile { it != '/' && it != '?' && it != '#' }
        .substringAfterLast('@')

    override val domain: DaxDomain? = authority
        .substringBeforeLast(':', authority)
        .takeIf { it.isNotBlank() }
        ?.percentDecoded()
        ?.lowercase()
        ?.let { runCatching { IDN.toASCII(it) }.getOrDefault(it) }
        ?.removePrefix("www.")
        ?.takeIf { it.isNotBlank() }
        ?.let { FakeDaxDomain(it) }

    override val scheme: DaxScheme = when (raw.substringBefore("://", "").lowercase()) {
        "http" -> DaxScheme.Http
        "https" -> DaxScheme.Https
        else -> DaxScheme.Other
    }

    override val path: String?
        get() = authorityAndBelow.dropWhile { it != '/' }.takeWhile { it != '?' && it != '#' }.takeIf { it.isNotEmpty() }?.percentDecoded()

    override val query: String?
        get() = raw.substringAfter('?', "").substringBefore('#').takeIf { it.isNotEmpty() }?.percentDecoded()

    override fun contains(regex: Regex): Boolean = regex.containsMatchIn(raw)

    override fun isSameOrSubdomainOf(parent: DaxDomain): Boolean = domain?.let { parent.sameOrSubdomain(it) } ?: false

    override fun isSameOrSubdomainOf(parent: DaxUrl): Boolean = parent.domain?.let { isSameOrSubdomainOf(it) } ?: false

    override fun equals(other: Any?): Boolean = other is FakeDaxUrl && other.raw == raw

    override fun hashCode(): Int = raw.hashCode()
}

internal class FakeDaxDomain(internal val host: String) : DaxDomain {

    override fun hash(): String =
        MessageDigest.getInstance("SHA-256").digest(host.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    override fun sameOrSubdomain(child: DaxDomain): Boolean {
        val childHost = (child as FakeDaxDomain).host
        return host == childHost || childHost.endsWith(".$host")
    }

    override fun equals(other: Any?): Boolean = other is FakeDaxDomain && other.host == host

    override fun hashCode(): Int = host.hashCode()

    override fun toString(): String = "DaxDomain(host=$host)"
}

internal object FakeUrlCanonicalizer {

    private val multipleDotsRegex = Regex("\\.{2,}")
    private val multipleSlashesRegex = Regex("/+")
    private val ipAddressRegex = Regex(
        "((25[0-5]|2[0-4][0-9]|[0-1][0-9]{2}|[1-9][0-9]|[1-9])\\.(25[0-5]|2[0-4][0-9]|[0-1][0-9]{2}|[1-9][0-9]|[1-9]|0)\\." +
            "(25[0-5]|2[0-4][0-9]|[0-1][0-9]{2}|[1-9][0-9]|[1-9]|0)\\.(25[0-5]|2[0-4][0-9]|[0-1][0-9]{2}|[1-9][0-9]|[0-9]))",
    )

    fun canonicalize(url: DaxUrl): DaxUrl {
        return runCatching {
            val host = (url.domain as FakeDaxDomain?)?.host?.clean()?.canonicalizeDomain()
            val path = url.path?.clean().canonicalizePath()
            val query = url.query?.clean()
            FakeDaxUrl(
                buildString {
                    when (url.scheme) {
                        DaxScheme.Http -> append("http://")
                        DaxScheme.Https -> append("https://")
                        DaxScheme.Other -> Unit
                    }
                    host?.let { append(it) }
                    append(path)
                    query?.let { append('?').append(it) }
                },
            )
        }.getOrDefault(url)
    }

    private fun String.canonicalizeDomain(): String {
        return this
            .lowercase()
            .filter { it.code in 0x20..0x7E }
            .trim('.')
            .replace(multipleDotsRegex, ".")
            .normalizeIpAddress()
            .percentEncodeDomain()
            .removePrefix("www.")
            .split('.')
            .takeLast(6)
            .joinToString(".")
    }

    private fun String.percentEncodePath(): String {
        return buildString(length) {
            this@percentEncodePath.forEach { c ->
                when {
                    c.code <= 32 || c.code >= 127 || c == '#' || c == '%' ->
                        append('%').append(c.code.toString(16).padStart(2, '0').uppercase())
                    else -> append(c)
                }
            }
        }
    }

    private fun String.percentEncodeDomain(): String {
        return buildString(length) {
            this@percentEncodeDomain.forEach { c ->
                when {
                    c.isLetterOrDigit() || c == '.' || c == '-' -> append(c)
                    else -> append('%').append(c.code.toString(16).padStart(2, '0').uppercase())
                }
            }
        }
    }

    private fun String?.canonicalizePath(): String {
        if (isNullOrBlank()) return "/"

        return this
            .trimEnd('/')
            .let { multipleSlashesRegex.replace(it, "/") }
            .split("/")
            .normalizePath()
            .joinToString("/", prefix = "/")
            .percentEncodePath()
    }

    private fun String.normalizeIpAddress(): String {
        if (!ipAddressRegex.matches(this)) return this

        return runCatching {
            (InetAddress.getByName(this) as Inet4Address).hostAddress
        }.getOrDefault(this)
    }

    private fun List<String>.normalizePath(): List<String> {
        val stack = mutableListOf<String>()
        for (part in this) {
            when (part) {
                "", "." -> continue
                ".." -> if (stack.isNotEmpty() && stack.last() != "..") stack.removeAt(stack.lastIndex) else stack.add(part)
                else -> stack.add(part)
            }
        }
        return stack
    }

    private fun String.clean(): String = filterNot { it.code in listOf(0x09, 0x0d, 0x0a) }
}
