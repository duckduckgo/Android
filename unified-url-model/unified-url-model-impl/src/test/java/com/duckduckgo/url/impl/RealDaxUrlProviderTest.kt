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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.url.DaxDomain
import com.duckduckgo.url.DaxScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class RealDaxUrlProviderTest {

    private val feature: UnifiedUrlModelFeature = mock()
    private val toggle: Toggle = mock()
    private lateinit var provider: RealDaxUrlProvider

    @Before
    fun setup() {
        whenever(feature.useUnifiedUrl()).thenReturn(toggle)
        provider = RealDaxUrlProvider(lazy { feature })
    }

    @Test
    fun whenFlagEnabledThenReturnsMemoizingModel() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertTrue((provider.getUrl("example.com") as RealDaxUrl).memoize)
    }

    @Test
    fun whenFlagDisabledThenReturnsRecomputingModel() {
        whenever(toggle.isEnabled()).thenReturn(false)
        assertFalse((provider.getUrl("example.com") as RealDaxUrl).memoize)
    }

    @Test
    fun whenSameDomainRequestedTwiceThenReturnsNewInstance() {
        whenever(toggle.isEnabled()).thenReturn(false)
        assertNotSame(provider.getUrl("example.com"), provider.getUrl("example.com"))
    }

    @Test
    fun whenDomainExtractedThenNormalizedWwwStripped() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertEquals("example.com", provider.getUrl("https://www.example.com/path?q=1").domain.host)
    }

    @Test
    fun whenHostHasUppercaseOrWwwThenDomainIsNormalizedInBothModes() {
        for (enabled in listOf(true, false)) {
            whenever(toggle.isEnabled()).thenReturn(enabled)
            val provider = RealDaxUrlProvider(lazy { feature })
            assertEquals("example.com", provider.getDomain("WWW.Example.COM").host)
            assertEquals("example.com", provider.getUrl("https://www.example.com/path").domain.host)
            assertEquals(provider.getDomain("example.com"), provider.getDomain("WWW.Example.COM"))
        }
    }

    @Test
    fun whenHostIsInternationalizedThenDomainIsPunycodeInBothModes() {
        for (enabled in listOf(true, false)) {
            whenever(toggle.isEnabled()).thenReturn(enabled)
            val provider = RealDaxUrlProvider(lazy { feature })
            assertEquals("xn--a-5fa.com", provider.getDomain("ça.com").host)
            assertEquals(provider.getDomain("xn--a-5fa.com"), provider.getDomain("ça.com"))
        }
    }

    @Test
    fun whenHostIsOnlyWwwThenDomainIsNull() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertNull(provider.getUrl("https://www./path").domain)
    }

    @Test
    fun whenUrlHasNoResolvableHostThenDomainIsNull() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertNull(provider.getDomain(""))
        assertNull(provider.getUrl("mailto:someone").domain)
    }

    @Test
    fun whenDaxDomainSameOrSubdomainThenTruthTableHolds() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val parent = provider.getDomain("example.com")!!

        assertTrue(parent.sameOrSubdomain(provider.getDomain("example.com")!!))
        assertTrue(parent.sameOrSubdomain(provider.getDomain("sub.example.com")!!))
        assertFalse(parent.sameOrSubdomain(provider.getDomain("other.com")!!))
        assertFalse(parent.sameOrSubdomain(provider.getDomain("notexample.com")!!))
    }

    @Test
    fun whenSchemeReadThenReflectsRawUrl() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertEquals(DaxScheme.Https, provider.getUrl("https://example.com").scheme)
        assertEquals(DaxScheme.Http, provider.getUrl("http://example.com").scheme)
        assertEquals(DaxScheme.Other, provider.getUrl("example.com").scheme)
    }

    @Test
    fun whenPathReadThenReflectsUrl() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val model = provider.getUrl("https://example.com/foo/bar")
        assertEquals("/foo/bar", model.path)
    }

    @Test
    fun whenQueryReadThenReflectsUrl() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val model = provider.getUrl("https://example.com:8443/path?q=cats#section")
        assertEquals("q=cats", model.query)
    }

    @Test
    fun whenHostIsLocalhostThenDomainStillBuiltAndMatches() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val localhost = provider.getDomain("localhost")!!
        assertEquals("localhost", localhost.host)
        assertTrue(localhost.sameOrSubdomain(provider.getDomain("http://localhost")!!))
    }

    @Test
    fun whenHostIsIpThenDomainStillBuiltAndMatches() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val ip = provider.getDomain("127.0.0.1")!!
        assertEquals("127.0.0.1", ip.host)
        assertTrue(ip.sameOrSubdomain(provider.getDomain("https://127.0.0.1/path")!!))
    }

    @Test
    fun whenRegexFoundAnywhereThenContainsMatch() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val url = provider.getUrl("https://example.com/login?next=/account")

        assertTrue(url.contains(Regex("/login")))
        assertTrue(url.contains(Regex("^https://example\\.com/")))
        assertFalse(url.contains(Regex("^/login")))
    }

    @Test
    fun whenBuiltFromSameStringThenUrlsAreEqualRegardlessOfMode() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val memoized = provider.getUrl("https://example.com/a")
        val recomputing = RealDaxUrl("https://example.com/a", memoize = false)

        assertEquals(memoized, recomputing)
        assertEquals(memoized.hashCode(), recomputing.hashCode())
        assertNotEquals(memoized, provider.getUrl("https://example.com/b"))
    }

    @Test
    fun whenDomainHashedThenItIsSha256OfTheNormalizedHost() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val expected = MessageDigest.getInstance("SHA-256").digest("example.com".toByteArray()).joinToString("") { "%02x".format(it) }

        assertEquals(expected, provider.getDomain("WWW.Example.com")!!.hash())
    }

    @Test
    fun whenDomainPrintedThenHostIsLabelled() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertEquals("DaxDomain(host=example.com)", provider.getDomain("example.com").toString())
    }

    @Test
    fun whenUrlDomainIsSameOrSubdomainOfParentThenTrue() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val parent = provider.getDomain("example.com")!!

        assertTrue(provider.getUrl("https://www.example.com/a").isSameOrSubdomainOf(parent))
        assertTrue(provider.getUrl("https://sub.example.com/a").isSameOrSubdomainOf(parent))
        assertFalse(provider.getUrl("https://notexample.com/a").isSameOrSubdomainOf(parent))
        assertFalse(provider.getUrl("mailto:someone").isSameOrSubdomainOf(parent))
    }

    @Test
    fun whenUrlDomainIsSameOrSubdomainOfParentUrlThenTrue() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val parent = provider.getUrl("https://example.com/login")

        assertTrue(provider.getUrl("https://www.example.com/a").isSameOrSubdomainOf(parent))
        assertTrue(provider.getUrl("https://sub.example.com/a").isSameOrSubdomainOf(parent))
        assertFalse(provider.getUrl("https://notexample.com/a").isSameOrSubdomainOf(parent))
        assertFalse(provider.getUrl("https://example.com/a").isSameOrSubdomainOf(provider.getUrl("mailto:someone")))
    }

    private val DaxDomain?.host: String? get() = (this as RealDaxDomain?)?.host
}
