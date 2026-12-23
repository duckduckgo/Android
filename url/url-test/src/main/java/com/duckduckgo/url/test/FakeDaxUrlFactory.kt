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

import com.duckduckgo.url.DaxHost
import com.duckduckgo.url.DaxScheme
import com.duckduckgo.url.DaxUrl
import com.duckduckgo.url.DaxUrlFactory
import java.net.IDN
import java.net.Inet4Address
import java.net.InetAddress
import java.security.MessageDigest

/**
 * A pure-JVM [DaxUrlFactory] for unit tests in modules that consume the URL model.
 *
 * Consumers can't reach the real implementation: it lives in `:url-impl` (it needs
 * `android.net.Uri`), and only `:app` may depend on an `-impl` module — including on a test
 * classpath. So a migrating module has no way to build a [DaxUrl]/[DaxHost] for a test, and
 * mocking won't do either, because the real `isSameOrSubdomainOf` casts its argument to its own type.
 * This is the same arrangement as `FakeFeatureToggleFactory` in `:feature-toggles-test`.
 *
 * Host normalization follows the [DaxHost] contract (lowercased, ASCII/Punycode, `www.` stripped)
 * for the ordinary inputs a matching test uses. It is an approximation, not a second implementation:
 * percent-encoding, IPv6 and userinfo edge cases are not modelled. Tests that turn on any of that
 * belong in `:url-impl`, against the real implementation. [canonicalizeForThreatFeed] is a plain-Kotlin
 * copy of the real threat-feed rules, so a consumer's tests see the same canonical form; the reference
 * tests in `:url-impl` pin the real one.
 */
class FakeDaxUrlFactory : DaxUrlFactory {

    override fun parseUrl(url: String): DaxUrl = FakeDaxUrl(url)

    override fun parseHost(host: String): DaxHost? = parseUrl(host).host

    override fun canonicalizeForThreatFeed(url: DaxUrl): DaxUrl = FakeUrlCanonicalizer.canonicalize(url)
}

private val PERCENT_ESCAPE = Regex("(%[0-9a-fA-F]{2})+")
private val PORT = Regex(":\\d*$")

/**
 * Mirrors what `Uri` does when it reports a component: `getHost`/`getPath`/`getQuery` all hand back
 * decoded text. Consumers that re-encode on the way out (see `:malicious-site-protection-impl`) only
 * produce the same bytes as the real implementation if the fake decodes on the way in too.
 */
private fun String.percentDecoded(): String =
    PERCENT_ESCAPE.replace(this) { escapes ->
        escapes.value.split('%').drop(1).map { it.toInt(16).toByte() }.toByteArray().toString(Charsets.UTF_8)
    }

internal class FakeDaxUrl(
    private val raw: String,
    private val canonicalHost: String? = null,
) : DaxUrl {

    private val uri = FakeUri(raw)

    override val host: DaxHost? = (canonicalHost ?: normalizedHost())
        ?.takeIf { it.isNotBlank() }
        ?.let { FakeDaxHost(it) }

    override val scheme: DaxScheme = when (uri.scheme?.lowercase()) {
        "http" -> DaxScheme.Http
        "https" -> DaxScheme.Https
        else -> DaxScheme.Other
    }

    internal val rawScheme: String? = uri.scheme

    internal val rawHost: String? = uri.host

    internal val path: String? = uri.path

    internal val query: String? = uri.query

    override fun contains(regex: Regex): Boolean = regex.containsMatchIn(raw)

    override fun isSameOrSubdomainOf(parent: DaxHost): Boolean = host?.isSameOrSubdomainOf(parent) ?: false

    override fun isSameOrSubdomainOf(parent: DaxUrl): Boolean = parent.host?.let { isSameOrSubdomainOf(it) } ?: false

    override fun equals(other: Any?): Boolean = other is FakeDaxUrl && other.raw == raw

    override fun hashCode(): Int = raw.hashCode()

    private fun normalizedHost(): String? =
        (if (uri.scheme == null) FakeUri("http://$raw") else uri).host
            ?.lowercase()
            ?.let { runCatching { IDN.toASCII(it) }.getOrDefault(it) }
            ?.removePrefix("www.")
}

/** Splits [text] into the components `android.net.Uri` reports for it. */
private class FakeUri(text: String) {

    val scheme: String? = if (':' in text) text.substringBefore(':') else null

    private val afterScheme: String = if (scheme == null) text else text.substringAfter(':')

    private val authority: String? = afterScheme
        .takeIf { it.startsWith("//") }
        ?.drop(2)
        ?.takeWhile { it !in "/\\?#" }

    val host: String? = authority
        ?.substringAfterLast('@')
        ?.replace(PORT, "")
        ?.percentDecoded()

    val path: String? = afterScheme
        .takeIf { scheme == null || it.startsWith("/") }
        ?.drop(authority?.let { it.length + 2 } ?: 0)
        ?.takeWhile { it != '?' && it != '#' }
        ?.percentDecoded()

    val query: String? = afterScheme
        .substringBefore('#')
        .takeIf { '?' in it }
        ?.substringAfter('?')
        ?.percentDecoded()
}

internal class FakeDaxHost(internal val host: String) : DaxHost {

    override fun sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(host.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    override fun isSameOrSubdomainOf(parent: DaxHost): Boolean {
        val parentHost = (parent as FakeDaxHost).host
        return host == parentHost || host.endsWith(".$parentHost")
    }

    override fun equals(other: Any?): Boolean = other is FakeDaxHost && other.host == host

    override fun hashCode(): Int = host.hashCode()

    override fun toString(): String = "DaxHost(host=$host)"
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
            val fake = url as FakeDaxUrl
            val host = fake.rawHost?.clean()?.canonicalizeDomain()
            val path = fake.path?.clean().canonicalizePath()
            val query = fake.query?.clean()
            FakeDaxUrl(
                buildString {
                    fake.rawScheme?.clean()?.let { append(it).append(':') }
                    host?.let { append("//").append(it) }
                    append(path)
                    query?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
                },
                canonicalHost = host?.percentDecoded().orEmpty(),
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
