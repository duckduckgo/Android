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

package com.duckduckgo.app.browser.httpauth

import android.webkit.WebView
import android.webkit.WebViewDatabase
import com.duckduckgo.app.browser.WebViewDatabaseProvider
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import kotlinx.coroutines.test.TestScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock

class RealWebViewHttpAuthStoreTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val savedInWebViewDatabase = mutableMapOf<Pair<String, String>, Array<String>>()
    private val webViewDatabase: WebViewDatabase = mock {
        on { getHttpAuthUsernamePassword(any(), any()) } doAnswer { savedInWebViewDatabase[it.getArgument<String>(0) to it.getArgument(1)] }
        on { setHttpAuthUsernamePassword(any(), any(), any(), any()) } doAnswer {
            savedInWebViewDatabase[it.getArgument<String>(0) to it.getArgument(1)] = arrayOf(it.getArgument(2), it.getArgument(3))
        }
        on { clearHttpAuthUsernamePassword() } doAnswer { savedInWebViewDatabase.clear() }
    }
    private val sharedPreferences = InMemorySharedPreferences()
    private val sharedPreferencesProvider: SharedPreferencesProvider = mock {
        on { getSharedPreferences(any(), any(), any()) } doAnswer { sharedPreferences }
    }
    private val webView: WebView = mock()

    private val store = RealWebViewHttpAuthStore(
        webViewDatabaseProvider = object : WebViewDatabaseProvider {
            override fun get(): WebViewDatabase = webViewDatabase
        },
        databaseCleaner = mock(),
        authDatabaseLocator = mock(),
        dispatcherProvider = coroutineRule.testDispatcherProvider,
        appCoroutineScope = TestScope(),
        appBuildConfig = mock(),
        sharedPreferencesProvider = sharedPreferencesProvider,
    )

    @Test
    fun whenCredentialsWereTypedOnTheOriginThenTheyAreReturnedForIt() {
        save(typedOn = "https://example.com/")

        assertEquals("user" to "pass", store.typedOn("https://example.com/files/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenCredentialsWereTypedOnHttpsThenPlainHttpOnTheHostGetsNone() {
        save(typedOn = "https://example.com/")

        assertNull(store.typedOn("http://example.com/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenCredentialsWereTypedOnTheDefaultPortThenAnotherPortOnTheHostGetsNone() {
        save(typedOn = "https://example.com/")

        assertNull(store.typedOn("https://example.com:8443/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenCredentialsWereTypedOnAnExplicitDefaultPortThenTheOriginMatches() {
        save(typedOn = "https://example.com:443/")

        assertEquals("user" to "pass", store.typedOn("https://example.com/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenAnotherRealmOnTheOriginAsksThenNull() {
        save(typedOn = "https://example.com/")

        assertNull(store.typedOn("https://example.com/report.pdf".toHttpUrl(), "other"))
    }

    @Test
    fun whenTheOriginTheCredentialsWereTypedOnIsUnknownThenNoneAreReturned() {
        save(typedOn = null)

        assertNull(store.typedOn("https://example.com/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenCredentialsWereSavedBeforeOriginsWereRecordedThenNoneAreReturned() {
        savedInWebViewDatabase["example.com" to "files"] = arrayOf("user", "pass")

        assertNull(store.typedOn("https://example.com/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenNewCredentialsAreTypedWhereTheOriginIsUnknownThenTheEarlierOriginNoLongerGetsThem() {
        save(typedOn = "https://example.com/")
        save(typedOn = null)

        assertNull(store.typedOn("https://example.com/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenNewCredentialsAreTypedOnAnotherOriginThenOnlyThatOriginGetsThem() {
        save(typedOn = "https://example.com/")
        save(typedOn = "http://example.com/")

        assertNull(store.typedOn("https://example.com/report.pdf".toHttpUrl(), "files"))
        assertEquals("user" to "pass", store.typedOn("http://example.com/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenTypedOnOriginIsOnAnotherHostThenNoOriginIsRecorded() {
        save(typedOn = "https://other.com/")

        assertNull(store.typedOn("https://other.com/report.pdf".toHttpUrl(), "files"))
        assertNull(store.typedOn("https://example.com/report.pdf".toHttpUrl(), "files"))
    }

    @Test
    fun whenRealmHasSeparatorsThenItsOriginIsKeptApart() {
        store.setHttpAuthUsernamePassword(webView, "example.com", "a/b", "user", "pass", "https://example.com/".toHttpUrl())
        store.setHttpAuthUsernamePassword(webView, "example.com", "a", "user", "pass", "http://example.com/".toHttpUrl())

        assertEquals("user" to "pass", store.typedOn("https://example.com/report.pdf".toHttpUrl(), "a/b"))
        assertNull(store.typedOn("https://example.com/report.pdf".toHttpUrl(), "a"))
    }

    @Test
    fun whenHttpAuthIsClearedThenRecordedOriginsAreCleared() {
        save(typedOn = "https://example.com/")

        store.clearHttpAuthUsernamePassword(webView)
        savedInWebViewDatabase["example.com" to "files"] = arrayOf("user", "pass")

        assertNull(store.typedOn("https://example.com/report.pdf".toHttpUrl(), "files"))
    }

    private fun save(typedOn: String?) {
        store.setHttpAuthUsernamePassword(webView, "example.com", "files", "user", "pass", typedOn?.toHttpUrl())
    }
}
