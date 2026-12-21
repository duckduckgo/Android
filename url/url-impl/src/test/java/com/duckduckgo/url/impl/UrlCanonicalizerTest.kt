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
    fun whenFlagDisabledThenCanonicalUrlDoesNotMemoize() {
        whenever(toggle.isEnabled()).thenReturn(false)
        val factory = RealDaxUrlFactory(lazy { feature }, UrlCanonicalizer())

        assertFalse((factory.canonicalizeForThreatFeed(factory.parseUrl("https://example.com/a")) as RealDaxUrl).memoize)
    }
}
