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

import com.duckduckgo.app.browser.Domain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContentScriptsParserTest {

    @Test
    fun whenFileIsValidThenAllEntriesAreParsed() {
        val parsed = ContentScriptsParser.parse(
            """
            {
                "manifest_version": 3,
                "permissions": ["scripting", "declarativeNetRequest", "storage"],
                "declarative_net_request": {
                    "rule_resources": [{ "id": "youtube", "group": "adBlocking", "enabled": true, "path": "rules/youtube.json" }]
                },
                "content_scripts": [
                    {
                        "group": "adBlocking",
                        "js": ["scriptlets/main/ublock-filters.js"],
                        "matches": ["*://*.youtube.com/*"],
                        "world": "MAIN",
                        "run_at": "document_start",
                        "all_frames": false
                    },
                    {
                        "group": "allUsers",
                        "js": ["scriptlets/isolated/admiral-stub.js", "scriptlets/main/admiral-stub-2.js"],
                        "matches": ["*://foxnews.com/*", "<all_urls>"],
                        "exclude_matches": ["*://*.nbcsports.com/*"]
                    }
                ]
            }
            """,
        )

        assertEquals(
            listOf(
                ContentScript(
                    group = ContentScriptGroup.AD_BLOCKING,
                    js = listOf("scriptlets/main/ublock-filters.js"),
                    matches = listOf(MatchPattern.HostAndSubdomains(Domain("youtube.com"))),
                    excludeMatches = emptyList(),
                ),
                ContentScript(
                    group = ContentScriptGroup.ALL_USERS,
                    js = listOf("scriptlets/isolated/admiral-stub.js", "scriptlets/main/admiral-stub-2.js"),
                    matches = listOf(MatchPattern.Host("foxnews.com"), MatchPattern.AllUrls),
                    excludeMatches = listOf(MatchPattern.HostAndSubdomains(Domain("nbcsports.com"))),
                ),
            ),
            parsed,
        )
    }

    @Test
    fun whenGroupIsUnknownThenEntryIsDropped() {
        assertEquals(
            listOf("scriptlets/main/kept.js"),
            parseJs("""{"group": "someone", "js": ["scriptlets/main/a.js"], "matches": ["<all_urls>"]}"""),
        )
    }

    @Test
    fun whenGroupIsMissingThenEntryIsDropped() {
        assertEquals(listOf("scriptlets/main/kept.js"), parseJs("""{"js": ["scriptlets/main/a.js"], "matches": ["<all_urls>"]}"""))
    }

    @Test
    fun whenJsIsMissingOrEmptyThenEntryIsDropped() {
        assertEquals(listOf("scriptlets/main/kept.js"), parseJs("""{"group": "allUsers", "matches": ["<all_urls>"]}"""))
        assertEquals(listOf("scriptlets/main/kept.js"), parseJs("""{"group": "allUsers", "js": [], "matches": ["<all_urls>"]}"""))
    }

    @Test
    fun whenAnyJsPathIsNotAScriptletFileThenEntryIsDropped() {
        listOf(
            "scriptlets/other/a.js",
            "scriptlets/main/A.js",
            "scriptlets/main/a_b.js",
            "scriptlets/main/../a.js",
            "rules/youtube.json",
            "extension-manifest.json",
        ).forEach { path ->
            assertEquals(
                path,
                listOf("scriptlets/main/kept.js"),
                parseJs("""{"group": "allUsers", "js": ["scriptlets/main/a.js", "$path"], "matches": ["<all_urls>"]}"""),
            )
        }
    }

    @Test
    fun whenEntryHasWrongTypesThenOnlyThatEntryIsDropped() {
        assertEquals(listOf("scriptlets/main/kept.js"), parseJs("""{"group": "allUsers", "js": "scriptlets/main/a.js", "matches": ["<all_urls>"]}"""))
        assertEquals(listOf("scriptlets/main/kept.js"), parseJs(""""not an entry""""))
        assertEquals(listOf("scriptlets/main/kept.js"), parseJs("null"))
    }

    @Test
    fun whenMatchPatternIsUnsupportedThenItIsDropped() {
        val parsed = ContentScriptsParser.parse(
            """
            {"content_scripts": [{
                "group": "allUsers",
                "js": ["scriptlets/main/a.js"],
                "matches": ["https://example.com/*", "*://example.com/path/*", "*://*/*", "*://example.com:8080/*", "*://example.com/*"],
                "exclude_matches": ["*://*.example.com/foo*"]
            }]}
            """,
        )

        assertEquals(listOf(MatchPattern.Host("example.com")), parsed?.single()?.matches)
        assertEquals(emptyList<MatchPattern>(), parsed?.single()?.excludeMatches)
    }

    @Test
    fun whenFileIsNotJsonThenParseReturnsNull() {
        assertNull(ContentScriptsParser.parse("not json"))
    }

    @Test
    fun whenFileHasNoContentScriptsListThenParseReturnsNull() {
        assertNull(ContentScriptsParser.parse("""{"manifest_version": 3, "permissions": ["scripting"]}"""))
    }

    private fun parseJs(entry: String): List<String>? =
        ContentScriptsParser.parse(
            """{"content_scripts": [$entry, {"group": "adBlocking", "js": ["scriptlets/main/kept.js"], "matches": ["<all_urls>"]}]}""",
        )?.flatMap { it.js }
}
