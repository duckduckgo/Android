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

package com.duckduckgo.adblocking.impl

import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContentScriptMatchingTest {

    @Test
    fun whenPatternIsHostAndSubdomainsThenHostAndSubdomainsMatch() {
        val pattern = parse("*://*.example.com/*")

        assertTrue(pattern.matches("https://example.com/".toUri()))
        assertTrue(pattern.matches("http://www.example.com/page?q=1".toUri()))
        assertTrue(pattern.matches("https://a.b.example.com/".toUri()))
        assertFalse(pattern.matches("https://notexample.com/".toUri()))
        assertFalse(pattern.matches("https://example.com.evil.com/".toUri()))
    }

    @Test
    fun whenPatternIsHostThenOnlyThatHostMatches() {
        val pattern = parse("*://example.com/*")

        assertTrue(pattern.matches("https://example.com/page".toUri()))
        assertTrue(pattern.matches("http://example.com".toUri()))
        assertFalse(pattern.matches("https://www.example.com/".toUri()))
        assertFalse(pattern.matches("https://example.org/".toUri()))
    }

    @Test
    fun whenPatternIsAllUrlsThenAnyHttpOrHttpsUrlMatches() {
        val pattern = parse("<all_urls>")

        assertTrue(pattern.matches("https://example.com/".toUri()))
        assertTrue(pattern.matches("http://foo.bar/".toUri()))
    }

    @Test
    fun whenUrlIsNotHttpOrHttpsThenNoPatternMatches() {
        listOf("<all_urls>", "*://example.com/*", "*://*.example.com/*").map(::parse).forEach { pattern ->
            assertFalse(pattern.matches("ftp://example.com/".toUri()))
            assertFalse(pattern.matches("file:///example.com/".toUri()))
            assertFalse(pattern.matches("data:text/html,<p>example.com</p>".toUri()))
            assertFalse(pattern.matches("duck://example.com/".toUri()))
        }
    }

    @Test
    fun whenPatternHasAnyOtherFormThenItIsNotParsed() {
        listOf(
            "https://example.com/*",
            "*://example.com/path*",
            "*://example.com/",
            "*://*/*",
            "*://*.example.com:443/*",
            "*://ex*ample.com/*",
            "example.com",
            "",
        ).forEach { assertNull(it, MatchPattern.parse(it)) }
    }

    @Test
    fun whenUrlMatchesAndIsNotExcludedThenContentScriptApplies() {
        val contentScript = contentScript(matches = listOf("*://*.example.com/*"), excludeMatches = listOf("*://shop.example.com/*"))

        assertTrue(contentScript.appliesTo("https://www.example.com/".toUri()))
    }

    @Test
    fun whenUrlIsExcludedThenContentScriptDoesNotApplyEvenIfItMatches() {
        val contentScript = contentScript(matches = listOf("*://*.example.com/*"), excludeMatches = listOf("*://shop.example.com/*"))

        assertFalse(contentScript.appliesTo("https://shop.example.com/".toUri()))
    }

    @Test
    fun whenNoPatternMatchesThenContentScriptDoesNotApply() {
        val contentScript = contentScript(matches = listOf("*://example.com/*"))

        assertFalse(contentScript.appliesTo("https://example.org/".toUri()))
    }

    @Test
    fun whenContentScriptHasNoMatchesThenItNeverApplies() {
        assertFalse(contentScript(matches = emptyList()).appliesTo("https://example.com/".toUri()))
    }

    private fun parse(pattern: String): MatchPattern = MatchPattern.parse(pattern)!!

    private fun contentScript(matches: List<String>, excludeMatches: List<String> = emptyList()) = ContentScript(
        group = ContentScriptGroup.ALL_USERS,
        js = listOf("scriptlets/main/a.js"),
        matches = matches.map(::parse),
        excludeMatches = excludeMatches.map(::parse),
    )
}
