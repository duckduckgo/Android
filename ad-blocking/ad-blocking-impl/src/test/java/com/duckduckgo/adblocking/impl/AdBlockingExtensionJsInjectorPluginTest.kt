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

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.adblocking.impl.remoteconfig.AdBlockingExtensionFeature
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SuppressLint("DenyListedApi") // setRawStoredState
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AdBlockingExtensionJsInjectorPluginTest {

    private var canInject = true
    private val scriptletsFlow = MutableStateFlow<List<Scriptlet>>(emptyList())

    private val statusChecker: AdBlockingStatusChecker = mock {
        on { canInject() } doAnswer { canInject }
    }
    private val repository: AdBlockingExtensionRepository = mock {
        on { scriptletsFlow() } doReturn scriptletsFlow
    }
    private val webView: WebView = mock()
    private val contingencyMessageHandler: ContingencyMessageHandler = mock()
    private val testScope = CoroutineScope(UnconfinedTestDispatcher())

    private val isolatedName = "scriptlets/isolated/ublock-filters.js"
    private val mainName = "scriptlets/main/ublock-filters.js"
    private val singleScriptlet = listOf(Scriptlet(name = isolatedName, content = "console.log('a')"))
    private val twoScriptlets = listOf(
        Scriptlet(name = mainName, content = "console.log('b')"),
        Scriptlet(name = isolatedName, content = "console.log('a')"),
    )

    private val mockDomainMatcher: AdBlockingExtensionDomainMatcher = mock() {
        on {
            matches(any<Uri>())
        } doReturn true
        on { matches(any<String>()) } doReturn true
    }

    private val videoSites: AdBlockingVideoSites = mock()
    private val feature = FakeFeatureToggleFactory.create(AdBlockingExtensionFeature::class.java)

    private val adBlockingExampleEntry = """{"group": "adBlocking", "js": ["scriptlets/main/a.js"], "matches": ["*://example.com/*"]}"""
    private val ublockEntry = """{"group": "adBlocking", "js": ["$mainName"], "matches": ["*://*.youtube.com/*"]}"""
    private val allUsersExampleEntry = """{"group": "allUsers", "js": ["scriptlets/main/a.js"], "matches": ["*://example.com/*"]}"""

    private val plugin by lazy {
        AdBlockingExtensionJsInjectorPlugin(
            statusChecker = statusChecker,
            repository = repository,
            domainMatcher = mockDomainMatcher,
            videoSites = videoSites,
            feature = feature,
            contingencyMessageHandler = contingencyMessageHandler,
            appScope = testScope,
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    @Test
    fun whenAllGatesAreOpenThenScriptIsInjected() {
        scriptletsFlow.value = singleScriptlet

        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(
            eq("javascript:console.log('a')"),
            isNull(),
        )
    }

    @Test
    fun whenMultipleScriptletsThenAllAreInjectedInSortedOrder() {
        scriptletsFlow.value = twoScriptlets

        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(
            eq("javascript:console.log('a')\nconsole.log('b')"),
            isNull(),
        )
    }

    @Test
    fun whenUrlIsSubdomainOfConfiguredDomainThenScriptIsInjected() {
        scriptletsFlow.value = singleScriptlet

        plugin.onPageStarted(webView, url = "https://m.youtube.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenUrlHasWwwPrefixThenScriptIsInjected() {
        scriptletsFlow.value = singleScriptlet

        plugin.onPageStarted(webView, url = "https://www.youtube.com", isDesktopMode = null)

        verify(webView).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenUrlMatchesSecondConfiguredDomainThenScriptIsInjected() {
        scriptletsFlow.value = singleScriptlet

        plugin.onPageStarted(webView, url = "https://youtube-nocookie.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenUrlHostNotInConfiguredDomainsThenScriptIsNotInjected() {
        scriptletsFlow.value = singleScriptlet
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenStatusCheckerRejectsThenScriptIsNotInjected() {
        canInject = false
        scriptletsFlow.value = singleScriptlet

        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenUrlIsNullThenScriptIsNotInjected() {
        scriptletsFlow.value = singleScriptlet

        plugin.onPageStarted(webView, url = null, isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenScriptletsListIsEmptyThenScriptIsNotInjected() {
        scriptletsFlow.value = emptyList()

        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenUrlHasNoHostThenScriptIsNotInjected() {
        scriptletsFlow.value = singleScriptlet
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)

        plugin.onPageStarted(webView, url = "data:text/html,<p>hi</p>", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenScriptletDataIsUpdatedThenNextInjectionUsesNewPayload() {
        scriptletsFlow.value = singleScriptlet
        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        scriptletsFlow.value = listOf(Scriptlet(name = isolatedName, content = "console.log('updated')"))
        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(
            eq("javascript:console.log('updated')"),
            isNull(),
        )
    }

    @Test
    fun whenStatusCheckerStartsRejectingMidSessionThenNextInjectionNoOps() {
        scriptletsFlow.value = singleScriptlet
        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        canInject = false
        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenScriptletsIncludeNamesNotInAllowlistThenOnlyAllowlistedScriptletsAreInjected() {
        scriptletsFlow.value = listOf(
            Scriptlet(name = isolatedName, content = "console.log('a')"),
            Scriptlet(name = "rules/youtube.json", content = "{\"some\":\"json\"}"),
            Scriptlet(name = "scriptlets/other/something.js", content = "console.log('other')"),
            Scriptlet(name = mainName, content = "console.log('b')"),
        )

        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(
            eq("javascript:console.log('a')\nconsole.log('b')"),
            isNull(),
        )
    }

    @Test
    fun whenAllScriptletNamesAreNotInAllowlistThenNoInjection() {
        scriptletsFlow.value = listOf(
            Scriptlet(name = "rules/youtube.json", content = "{\"some\":\"json\"}"),
            Scriptlet(name = "scriptlets/other/something.js", content = "console.log('other')"),
        )

        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenOnPageFinishedCalledThenNoInjection() {
        scriptletsFlow.value = singleScriptlet

        plugin.onPageFinished(webView, url = "https://youtube.com/page", site = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenOnPageFinishedCalledThenContingencyMessageHandlerIsNotified() {
        val url = "https://youtube.com/page"

        plugin.onPageFinished(webView, url = url, site = null)

        verify(contingencyMessageHandler).onPageLoaded(webView, url)
    }

    @Test
    fun whenVideoSiteShouldInjectThenScriptIsInjected() {
        scriptletsFlow.value = singleScriptlet
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)
        whenever(videoSites.shouldInject("https://www.pornhub.com/view_video.php")).thenReturn(true)

        plugin.onPageStarted(webView, url = "https://www.pornhub.com/view_video.php", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq("javascript:console.log('a')"), isNull())
    }

    @Test
    fun whenVideoSiteShouldNotInjectThenScriptIsNotInjected() {
        scriptletsFlow.value = singleScriptlet
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)
        whenever(videoSites.shouldInject(any())).thenReturn(false)

        plugin.onPageStarted(webView, url = "https://www.pornhub.com/", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenVideoSiteShouldInjectButStatusCheckerRejectsThenScriptIsNotInjected() {
        canInject = false
        scriptletsFlow.value = singleScriptlet
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)
        whenever(videoSites.shouldInject(any())).thenReturn(true)

        plugin.onPageStarted(webView, url = "https://www.xvideos.com/", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenYouTubeAndVideoSitesRejectsThenScriptIsStillInjected() {
        scriptletsFlow.value = singleScriptlet
        whenever(videoSites.shouldInject(any())).thenReturn(false)

        plugin.onPageStarted(webView, url = "https://www.youtube.com/watch", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq("javascript:console.log('a')"), isNull())
    }

    @Test
    fun whenExtensionManifestStoredThenEachMatchingEntryIsInjectedSeparatelyInEntryOrder() {
        givenAllUsersScripts(enabled = true)
        scriptletsFlow.value = extensionManifestScriptlets(
            """
            {"group": "allUsers", "js": ["scriptlets/main/b.js", "scriptlets/main/a.js"], "matches": ["*://*.example.com/*"]},
            {"group": "allUsers", "js": ["scriptlets/main/c.js"], "matches": ["<all_urls>"]},
            {"group": "allUsers", "js": ["scriptlets/main/d.js"], "matches": ["*://other.com/*"]}
            """,
        )

        plugin.onPageStarted(webView, url = "https://www.example.com/page", isDesktopMode = null)

        inOrder(webView) {
            verify(webView).evaluateJavascript(eq("javascript:console.log('b')\nconsole.log('a')"), isNull())
            verify(webView).evaluateJavascript(eq("javascript:console.log('c')"), isNull())
        }
        verify(webView, times(2)).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenExtensionManifestStoredThenAllowlistedScriptletsAreNotInjectedOutsideTheirEntries() {
        scriptletsFlow.value = extensionManifestScriptlets(
            """{"group": "adBlocking", "js": ["scriptlets/main/a.js"], "matches": ["*://*.youtube.com/*"]}""",
        )

        plugin.onPageStarted(webView, url = "https://www.youtube.com/watch", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq("javascript:console.log('a')"), isNull())
        verify(webView, times(1)).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenAdBlockingEntryMatchesAndStatusCheckerAllowsThenEntryIsInjected() {
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)
        scriptletsFlow.value = extensionManifestScriptlets(adBlockingExampleEntry)

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq("javascript:console.log('a')"), isNull())
    }

    @Test
    fun whenAdBlockingEntryMatchesButStatusCheckerRejectsThenEntryIsNotInjected() {
        canInject = false
        givenAllUsersScripts(enabled = true)
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)
        scriptletsFlow.value = extensionManifestScriptlets(adBlockingExampleEntry)

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenUblockEntryDoesNotMatchButUrlIsVideoSiteThenEntryIsInjected() {
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)
        whenever(videoSites.shouldInject("https://www.pornhub.com/")).thenReturn(true)
        scriptletsFlow.value = extensionManifestScriptlets(ublockEntry)

        plugin.onPageStarted(webView, url = "https://www.pornhub.com/", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq("javascript:console.log('ublock')"), isNull())
    }

    @Test
    fun whenUblockEntryDoesNotMatchButUrlIsYouTubeNocookieThenEntryIsInjected() {
        scriptletsFlow.value = extensionManifestScriptlets(ublockEntry)

        plugin.onPageStarted(webView, url = "https://www.youtube-nocookie.com/embed/1", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq("javascript:console.log('ublock')"), isNull())
    }

    @Test
    fun whenOtherAdBlockingEntryDoesNotMatchThenItIsNotInjectedOnYouTubeOrVideoSites() {
        whenever(mockDomainMatcher.matches("https://www.youtube.com/watch")).thenReturn(true)
        whenever(mockDomainMatcher.matches("https://www.pornhub.com/")).thenReturn(false)
        whenever(mockDomainMatcher.matches("https://example.com/page")).thenReturn(false)
        whenever(videoSites.shouldInject("https://www.pornhub.com/")).thenReturn(true)
        scriptletsFlow.value = extensionManifestScriptlets(adBlockingExampleEntry)

        plugin.onPageStarted(webView, url = "https://www.youtube.com/watch", isDesktopMode = null)
        plugin.onPageStarted(webView, url = "https://www.pornhub.com/", isDesktopMode = null)
        verify(webView, never()).evaluateJavascript(any(), isNull())

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)
        verify(webView).evaluateJavascript(eq("javascript:console.log('a')"), isNull())
    }

    @Test
    fun whenAdBlockingEntryMixesUblockAndOtherFilesThenItIsNotInjectedOnVideoSites() {
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)
        whenever(videoSites.shouldInject("https://www.pornhub.com/")).thenReturn(true)
        scriptletsFlow.value = extensionManifestScriptlets(
            """{"group": "adBlocking", "js": ["$mainName", "scriptlets/main/a.js"], "matches": ["*://*.youtube.com/*"]}""",
        )

        plugin.onPageStarted(webView, url = "https://www.pornhub.com/", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenAdBlockingEntryDoesNotMatchAndUrlIsNotVideoSiteThenEntryIsNotInjected() {
        whenever(mockDomainMatcher.matches(any<String>())).thenReturn(false)
        scriptletsFlow.value = extensionManifestScriptlets(adBlockingExampleEntry)

        plugin.onPageStarted(webView, url = "https://other.com/", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenAllUsersEntryMatchesAndFlagsOnThenEntryIsInjectedEvenIfStatusCheckerRejects() {
        canInject = false
        givenAllUsersScripts(enabled = true)
        scriptletsFlow.value = extensionManifestScriptlets(allUsersExampleEntry)

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq("javascript:console.log('a')"), isNull())
    }

    @Test
    fun whenAllUsersScriptsIsOffThenAllUsersEntryIsNotInjected() {
        givenAllUsersScripts(enabled = false)
        scriptletsFlow.value = extensionManifestScriptlets(allUsersExampleEntry)

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenKillSwitchIsOffThenAllUsersEntryIsNotInjected() {
        givenAllUsersScripts(enabled = true)
        feature.self().setRawStoredState(Toggle.State(remoteEnableState = false))
        scriptletsFlow.value = extensionManifestScriptlets(allUsersExampleEntry)

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenAllUsersEntryDoesNotMatchThenItIsNotInjectedOnVideoSites() {
        givenAllUsersScripts(enabled = true)
        whenever(videoSites.shouldInject(any())).thenReturn(true)
        scriptletsFlow.value = extensionManifestScriptlets(allUsersExampleEntry)

        plugin.onPageStarted(webView, url = "https://www.youtube.com/watch", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenUrlIsExcludedThenAllUsersEntryIsNotInjected() {
        givenAllUsersScripts(enabled = true)
        scriptletsFlow.value = extensionManifestScriptlets(
            """{"group": "allUsers", "js": ["scriptlets/main/a.js"], "matches": ["<all_urls>"], "exclude_matches": ["*://example.com/*"]}""",
        )

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(webView, never()).evaluateJavascript(any(), isNull())
    }

    @Test
    fun whenExtensionManifestIsUnreadableThenAllowlistedScriptletsAreInjectedAsBefore() {
        scriptletsFlow.value = singleScriptlet + Scriptlet(name = EXTENSION_MANIFEST_NAME, content = "not json")

        plugin.onPageStarted(webView, url = "https://youtube.com/page", isDesktopMode = null)

        verify(webView).evaluateJavascript(eq("javascript:console.log('a')"), isNull())
    }

    @Test
    fun whenExtensionManifestStoredThenContingencyMessageShowIsStillCancelled() {
        scriptletsFlow.value = extensionManifestScriptlets(allUsersExampleEntry)

        plugin.onPageStarted(webView, url = "https://example.com/page", isDesktopMode = null)

        verify(contingencyMessageHandler).cancelPendingShow()
    }

    private fun givenAllUsersScripts(enabled: Boolean) {
        feature.allUsersScripts().setRawStoredState(Toggle.State(remoteEnableState = enabled))
    }

    private fun extensionManifestScriptlets(entries: String): List<Scriptlet> = listOf(
        Scriptlet(name = EXTENSION_MANIFEST_NAME, content = """{"content_scripts": [$entries]}"""),
        Scriptlet(name = "scriptlets/main/a.js", content = "console.log('a')"),
        Scriptlet(name = "scriptlets/main/b.js", content = "console.log('b')"),
        Scriptlet(name = "scriptlets/main/c.js", content = "console.log('c')"),
        Scriptlet(name = "scriptlets/main/d.js", content = "console.log('d')"),
        Scriptlet(name = mainName, content = "console.log('ublock')"),
    )
}
