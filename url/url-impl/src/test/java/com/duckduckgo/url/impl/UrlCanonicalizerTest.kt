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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class UrlCanonicalizerTest {

    private val feature: UnifiedUrlModelFeature = mock()
    private val toggle: Toggle = mock()
    private lateinit var factory: RealDaxUrlFactory

    @Before
    fun setup() {
        whenever(toggle.isEnabled()).thenReturn(true)
        whenever(feature.useUnifiedUrl()).thenReturn(toggle)
        factory = RealDaxUrlFactory(lazy { feature }, UrlCanonicalizer())
    }

    private fun exactly(expected: String) = Regex("^${Regex.escape(expected)}$")

    @Test
    fun whenUrlHasWWWThenCanonicalFormDropsIt() {
        val canonical = factory.canonicalizeForThreatFeed(factory.parseUrl("https://www.example.com/path"))

        assertEquals(factory.parseHost("example.com"), canonical.host)
        assertTrue(canonical.contains(exactly("https://example.com/path")))
    }

    @Test
    fun whenHostHasRepeatedWwwThenOnlyOneIsStrippedInBothModes() {
        assertCanonicalInBothModes("https://www.www.example.com/a", expectedHost = "www.example.com", expectedUrl = "https://www.example.com/a")
    }

    @Test
    fun whenSixLabelLimitExposesWwwThenHostStillMatchesCanonicalUrlInBothModes() {
        assertCanonicalInBothModes(
            "https://a.www.b.c.d.example.com/a",
            expectedHost = "www.b.c.d.example.com",
            expectedUrl = "https://www.b.c.d.example.com/a",
        )
    }

    @Test
    fun whenWwwFollowsLeadingDotThenItIsStrippedInBothModes() {
        assertCanonicalInBothModes("https://.www.example.com./a", expectedHost = "example.com", expectedUrl = "https://example.com/a")
    }

    @Test
    fun whenHostNeedsEscapingThenHostIsDecodedInBothModes() {
        assertCanonicalInBothModes("https://under_score.com/a", expectedHost = "under_score.com", expectedUrl = "https://under%5Fscore.com/a")
    }

    @Test
    fun whenSchemeIsNotHttpThenSchemeAndHostAreKeptInBothModes() {
        assertCanonicalInBothModes("intent://www.example.com/a#Intent;end", expectedHost = "example.com", expectedUrl = "intent://example.com/a")
        assertCanonicalInBothModes("ftp://example.com/a", expectedHost = "example.com", expectedUrl = "ftp://example.com/a")
    }

    @Test
    fun whenUrlIsOpaqueThenSchemeIsKeptWithoutHostInBothModes() {
        assertCanonicalInBothModes("mailto:someone", expectedHost = null, expectedUrl = "mailto:/")
    }

    @Test
    fun whenUrlHasNoSchemeThenCanonicalUrlHasNoHostInBothModes() {
        assertCanonicalInBothModes("example.com/path", expectedHost = null, expectedUrl = "/example.com/path")
        assertCanonicalInBothModes("1.2.3.4:8080/path", expectedHost = null, expectedUrl = "1.2.3.4:/")
    }

    @Test
    fun whenUrlHasQueryThenItIsKeptDecodedInBothModes() {
        assertCanonicalInBothModes("https://example.com/a?b=c%26d", expectedHost = "example.com", expectedUrl = "https://example.com/a?b=c&d")
    }

    @Test
    fun whenUrlIsEmptyThenCanonicalUrlHasNoHostOrAuthority() {
        val canonical = factory.canonicalizeForThreatFeed(factory.parseUrl(""))

        assertNull(canonical.host)
        assertTrue(canonical.contains(exactly("/")))
    }

    private fun assertCanonicalInBothModes(url: String, expectedHost: String?, expectedUrl: String) {
        for (memoize in listOf(true, false)) {
            val canonical = UrlCanonicalizer().canonicalize(RealDaxUrl(url, memoize), memoize)

            assertEquals(expectedHost, (canonical.host as RealDaxHost?)?.host)
            assertTrue(canonical.contains(exactly(expectedUrl)))
        }
    }

    @Test
    fun whenFlagDisabledThenCanonicalUrlDoesNotMemoize() {
        whenever(toggle.isEnabled()).thenReturn(false)
        val factory = RealDaxUrlFactory(lazy { feature }, UrlCanonicalizer())

        assertFalse((factory.canonicalizeForThreatFeed(factory.parseUrl("https://example.com/a")) as RealDaxUrl).memoize)
    }
}
