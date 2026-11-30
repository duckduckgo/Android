/*
 * Copyright (c) 2021 DuckDuckGo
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
import androidx.annotation.UiThread
import androidx.core.content.edit
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.browser.WebViewDatabaseProvider
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.fire.DatabaseCleaner
import com.duckduckgo.app.fire.DatabaseLocator
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.network.SavedBasicAuthCredentials
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Named

data class WebViewHttpAuthCredentials(
    val username: String,
    val password: String,
)

// Methods are marked to run in the UiThread because it is the thread of webview
// if necessary, the method impls will change thread to access the http auth dao
interface WebViewHttpAuthStore {
    /**
     * Saves the credentials the user typed for [host] and [realm]. [typedOn] is the origin whose prompt they were typed into,
     * or null when the app can't tell. Requests made outside the WebView get them only on that origin.
     */
    @UiThread
    fun setHttpAuthUsernamePassword(
        webView: WebView,
        host: String,
        realm: String,
        username: String,
        password: String,
        typedOn: HttpUrl?,
    )

    @UiThread
    fun getHttpAuthUsernamePassword(
        webView: WebView,
        host: String,
        realm: String,
    ): WebViewHttpAuthCredentials?

    @UiThread
    fun clearHttpAuthUsernamePassword(webView: WebView)

    suspend fun cleanHttpAuthDatabase()
}

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
@ContributesBinding(
    scope = AppScope::class,
    binding = binding<WebViewHttpAuthStore>(),
)
@ContributesBinding(
    scope = AppScope::class,
    binding = binding<SavedBasicAuthCredentials>(),
)
@SingleIn(AppScope::class)
class RealWebViewHttpAuthStore @Inject constructor(
    private val webViewDatabaseProvider: WebViewDatabaseProvider,
    private val databaseCleaner: DatabaseCleaner,
    @Named("authDbLocator") private val authDatabaseLocator: DatabaseLocator,
    private val dispatcherProvider: DispatcherProvider,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val appBuildConfig: AppBuildConfig,
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) : WebViewHttpAuthStore, SavedBasicAuthCredentials, MainProcessLifecycleObserver {

    // WebViewDatabase keys credentials by host and realm alone; this holds the origin each was typed on.
    private val typedOnOrigins by lazy { sharedPreferencesProvider.getSharedPreferences(TYPED_ON_ORIGINS_FILENAME) }

    override fun onCreate(owner: LifecycleOwner) {
        // API 28 seems to use WAL for the http_auth db and changing the journal mode does not seem
        // to work properly
        if (appBuildConfig.sdkInt == android.os.Build.VERSION_CODES.P) return

        appCoroutineScope.launch(dispatcherProvider.io()) {
            databaseCleaner.changeJournalModeToDelete(authDatabaseLocator.getDatabasePath())
        }
    }

    override fun setHttpAuthUsernamePassword(
        webView: WebView,
        host: String,
        realm: String,
        username: String,
        password: String,
        typedOn: HttpUrl?,
    ) {
        webViewDatabaseProvider.get().setHttpAuthUsernamePassword(host, realm, username, password)
        typedOnOrigins.edit {
            // The new password replaces the one an earlier origin was recorded for, so without an origin of its own it gets none.
            if (typedOn != null && typedOn.host.equals(host, ignoreCase = true)) {
                putString(originKey(host, realm), typedOn.origin())
            } else {
                remove(originKey(host, realm))
            }
        }
    }

    override fun typedOn(url: HttpUrl, realm: String): Pair<String, String>? {
        if (typedOnOrigins.getString(originKey(url.host, realm), null) != url.origin()) return null
        val (username, password) = webViewDatabaseProvider.get().getHttpAuthUsernamePassword(url.host, realm) ?: return null
        return username to password
    }

    override fun getHttpAuthUsernamePassword(
        webView: WebView,
        host: String,
        realm: String,
    ): WebViewHttpAuthCredentials? {
        val credentials = webViewDatabaseProvider.get().getHttpAuthUsernamePassword(host, realm) ?: return null

        return WebViewHttpAuthCredentials(username = credentials[0], password = credentials[1])
    }

    override fun clearHttpAuthUsernamePassword(webView: WebView) {
        webViewDatabaseProvider.get().clearHttpAuthUsernamePassword()
        // Synchronous, as the Fire button can restart the process right after clearing.
        typedOnOrigins.edit(commit = true) { clear() }
    }

    override suspend fun cleanHttpAuthDatabase() {
        databaseCleaner.cleanDatabase(authDatabaseLocator.getDatabasePath())
    }

    private fun originKey(host: String, realm: String): String = "${host.lowercase()}/${URLEncoder.encode(realm, Charsets.UTF_8.name())}"

    private fun HttpUrl.origin(): String = "$scheme://$host:$port"

    private companion object {
        const val TYPED_ON_ORIGINS_FILENAME = "com.duckduckgo.app.browser.httpauth.typed_on_origins"
    }
}
