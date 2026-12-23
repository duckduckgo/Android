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
import com.duckduckgo.url.DaxHost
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
class RealDaxUrlFactoryTest {

    private val feature: UnifiedUrlModelFeature = mock()
    private val toggle: Toggle = mock()
    private lateinit var factory: RealDaxUrlFactory

    @Before
    fun setup() {
        whenever(feature.useUnifiedUrl()).thenReturn(toggle)
        factory = RealDaxUrlFactory(lazy { feature }, UrlCanonicalizer())
    }

    @Test
    fun whenFlagEnabledThenReturnsMemoizingModel() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertTrue((factory.parseUrl("example.com") as RealDaxUrl).memoize)
    }

    @Test
    fun whenFlagDisabledThenReturnsRecomputingModel() {
        whenever(toggle.isEnabled()).thenReturn(false)
        assertFalse((factory.parseUrl("example.com") as RealDaxUrl).memoize)
    }

    @Test
    fun whenSameDomainRequestedTwiceThenReturnsNewInstance() {
        whenever(toggle.isEnabled()).thenReturn(false)
        assertNotSame(factory.parseUrl("example.com"), factory.parseUrl("example.com"))
    }

    @Test
    fun whenDomainExtractedThenNormalizedWwwStripped() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertEquals("example.com", factory.parseUrl("https://www.example.com/path?q=1").host.host)
    }

    @Test
    fun whenHostHasUppercaseOrWwwThenDomainIsNormalizedInBothModes() {
        for (enabled in listOf(true, false)) {
            whenever(toggle.isEnabled()).thenReturn(enabled)
            val factory = RealDaxUrlFactory(lazy { feature }, UrlCanonicalizer())
            assertEquals("example.com", factory.parseHost("WWW.Example.COM").host)
            assertEquals("example.com", factory.parseUrl("https://www.example.com/path").host.host)
            assertEquals(factory.parseHost("example.com"), factory.parseHost("WWW.Example.COM"))
        }
    }

    @Test
    fun whenHostIsInternationalizedThenDomainIsPunycodeInBothModes() {
        for (enabled in listOf(true, false)) {
            whenever(toggle.isEnabled()).thenReturn(enabled)
            val factory = RealDaxUrlFactory(lazy { feature }, UrlCanonicalizer())
            assertEquals("xn--a-5fa.com", factory.parseHost("ça.com").host)
            assertEquals(factory.parseHost("xn--a-5fa.com"), factory.parseHost("ça.com"))
        }
    }

    @Test
    fun whenHostIsOnlyWwwThenDomainIsNull() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertNull(factory.parseUrl("https://www./path").host)
    }

    @Test
    fun whenUrlHasNoResolvableHostThenDomainIsNull() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertNull(factory.parseHost(""))
        assertNull(factory.parseUrl("mailto:someone").host)
    }

    @Test
    fun whenDaxHostSameOrSubdomainThenTruthTableHolds() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val parent = factory.parseHost("example.com")!!

        assertTrue(factory.parseHost("example.com")!!.isSameOrSubdomainOf(parent))
        assertTrue(factory.parseHost("sub.example.com")!!.isSameOrSubdomainOf(parent))
        assertFalse(factory.parseHost("other.com")!!.isSameOrSubdomainOf(parent))
        assertFalse(factory.parseHost("notexample.com")!!.isSameOrSubdomainOf(parent))
    }

    @Test
    fun whenSchemeReadThenReflectsRawUrl() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertEquals(DaxScheme.Https, factory.parseUrl("https://example.com").scheme)
        assertEquals(DaxScheme.Http, factory.parseUrl("http://example.com").scheme)
        assertEquals(DaxScheme.Other, factory.parseUrl("example.com").scheme)
    }

    @Test
    fun whenHostIsLocalhostThenDomainStillBuiltAndMatches() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val localhost = factory.parseHost("localhost")!!
        assertEquals("localhost", localhost.host)
        assertTrue(factory.parseHost("http://localhost")!!.isSameOrSubdomainOf(localhost))
    }

    @Test
    fun whenHostIsIpThenDomainStillBuiltAndMatches() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val ip = factory.parseHost("127.0.0.1")!!
        assertEquals("127.0.0.1", ip.host)
        assertTrue(factory.parseHost("https://127.0.0.1/path")!!.isSameOrSubdomainOf(ip))
    }

    @Test
    fun whenRegexFoundAnywhereThenContainsMatch() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val url = factory.parseUrl("https://example.com/login?next=/account")

        assertTrue(url.contains(Regex("/login")))
        assertTrue(url.contains(Regex("^https://example\\.com/")))
        assertFalse(url.contains(Regex("^/login")))
    }

    @Test
    fun whenBuiltFromSameStringThenUrlsAreEqualRegardlessOfMode() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val memoized = factory.parseUrl("https://example.com/a")
        val recomputing = RealDaxUrl("https://example.com/a", memoize = false)

        assertEquals(memoized, recomputing)
        assertEquals(memoized.hashCode(), recomputing.hashCode())
        assertNotEquals(memoized, factory.parseUrl("https://example.com/b"))
    }

    @Test
    fun whenDomainHashedThenItIsSha256OfTheNormalizedHost() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val expected = MessageDigest.getInstance("SHA-256").digest("example.com".toByteArray()).joinToString("") { "%02x".format(it) }

        assertEquals(expected, factory.parseHost("WWW.Example.com")!!.sha256())
    }

    @Test
    fun whenDomainPrintedThenHostIsLabelled() {
        whenever(toggle.isEnabled()).thenReturn(true)
        assertEquals("DaxHost(host=example.com)", factory.parseHost("example.com").toString())
    }

    @Test
    fun whenUrlDomainIsSameOrSubdomainOfParentThenTrue() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val parent = factory.parseHost("example.com")!!

        assertTrue(factory.parseUrl("https://www.example.com/a").isSameOrSubdomainOf(parent))
        assertTrue(factory.parseUrl("https://sub.example.com/a").isSameOrSubdomainOf(parent))
        assertFalse(factory.parseUrl("https://notexample.com/a").isSameOrSubdomainOf(parent))
        assertFalse(factory.parseUrl("mailto:someone").isSameOrSubdomainOf(parent))
    }

    @Test
    fun whenUrlDomainIsSameOrSubdomainOfParentUrlThenTrue() {
        whenever(toggle.isEnabled()).thenReturn(true)
        val parent = factory.parseUrl("https://example.com/login")

        assertTrue(factory.parseUrl("https://www.example.com/a").isSameOrSubdomainOf(parent))
        assertTrue(factory.parseUrl("https://sub.example.com/a").isSameOrSubdomainOf(parent))
        assertFalse(factory.parseUrl("https://notexample.com/a").isSameOrSubdomainOf(parent))
        assertFalse(factory.parseUrl("https://example.com/a").isSameOrSubdomainOf(factory.parseUrl("mailto:someone")))
    }

    private val DaxHost?.host: String? get() = (this as RealDaxHost?)?.host
}
