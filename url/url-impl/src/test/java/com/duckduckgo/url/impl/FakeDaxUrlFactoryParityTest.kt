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
import com.duckduckgo.common.test.FileUtilities
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.url.DaxUrl
import com.duckduckgo.url.test.FakeDaxUrlFactory
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class FakeDaxUrlFactoryParityTest {

    private val feature: UnifiedUrlModelFeature = mock()
    private val toggle: Toggle = mock()
    private lateinit var real: RealDaxUrlFactory
    private val fake = FakeDaxUrlFactory()

    @Before
    fun setup() {
        whenever(toggle.isEnabled()).thenReturn(true)
        whenever(feature.useUnifiedUrl()).thenReturn(toggle)
        real = RealDaxUrlFactory(lazy { feature }, UrlCanonicalizer())
    }

    @Test
    fun whenInputIsAReferenceUrlOrAnEdgeCaseThenFakeAndRealAgree() {
        val mismatches = (referenceUrls() + edgeCases).distinct().flatMap { input ->
            val parsed = describe(real.parseUrl(input), fake.parseUrl(input), "parse")
            val canonical = describe(
                real.canonicalizeForThreatFeed(real.parseUrl(input)),
                fake.canonicalizeForThreatFeed(fake.parseUrl(input)),
                "canonical",
            )
            (parsed + canonical).map { "$input: $it" }
        }

        assertEquals("", mismatches.joinToString("\n"))
    }

    private fun describe(real: DaxUrl, fake: DaxUrl, label: String): List<String> = buildList {
        if (real.host?.sha256() != fake.host?.sha256()) add("$label host differs, real=${real.host} fake=${fake.host}")
        if (real.scheme != fake.scheme) add("$label scheme differs, real=${real.scheme} fake=${fake.scheme}")
        val realRaw = (real as RealDaxUrl).raw
        if (!fake.contains(Regex("^${Regex.escape(realRaw)}$"))) add("$label string differs, real=$realRaw")
    }

    private fun referenceUrls(): List<String> {
        val text = FileUtilities.loadText(
            javaClass.classLoader!!,
            "reference_tests/canonicalization/canonicalization_tests.json",
        )
        val urls = mutableListOf<String>()

        fun collect(node: Any?) {
            when (node) {
                is Map<*, *> -> node.forEach { (key, value) -> if (key == "siteURL" && value is String) urls.add(value) else collect(value) }
                is List<*> -> node.forEach(::collect)
            }
        }
        collect(Moshi.Builder().build().adapter(Any::class.java).fromJson(text))
        return urls
    }

    private val edgeCases = listOf(
        "https://www.www.evil.com/",
        "https://a.www.b.c.d.example.com/",
        "intent://evil.com/x",
        "ftp://evil.com/x",
        "HTTP://WWW.Evil.com/A",
        "example.com/path",
        "example.com",
        "mailto:someone",
        "https://example.com?next=/login",
        "https://example.com/a?b=c#frag",
        "https://user:pass@www.example.com:8080/a/../b//c",
        "https://example.com/a?",
        "https://münchen.de/straße",
    )
}
