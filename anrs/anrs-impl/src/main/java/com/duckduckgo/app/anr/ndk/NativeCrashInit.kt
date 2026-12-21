/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.app.anr.ndk

import androidx.core.content.edit
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.anr.CrashPixel.APPLICATION_CRASH_NATIVE
import com.duckduckgo.app.anr.CrashPixel.APPLICATION_CRASH_NATIVE_HANDLER_REGISTERED
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.di.IsMainProcess
import com.duckduckgo.app.di.ProcessName
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.app.lifecycle.PirProcessLifecycleObserver
import com.duckduckgo.app.lifecycle.VpnProcessLifecycleObserver
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.api.WebViewVersionProvider
import com.duckduckgo.browser.api.WebViewVersionProvider.Companion.WEBVIEW_UNKNOWN_VERSION
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<VpnProcessLifecycleObserver>(),
)
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<PirProcessLifecycleObserver>(),
)
@SingleIn(AppScope::class)
class NativeCrashInit @Inject constructor(
    @param:IsMainProcess private val isMainProcess: Boolean,
    private val customTabDetector: CustomTabDetector,
    private val appBuildConfig: AppBuildConfig,
    private val nativeCrashFeature: NativeCrashFeature,
    private val webViewVersionProvider: WebViewVersionProvider,
    @param:ProcessName private val processName: String,
    private val crashpadInitializer: CrashpadInitializer,
    private val pixel: Pixel,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) : MainProcessLifecycleObserver, VpnProcessLifecycleObserver, PirProcessLifecycleObserver {

    private val isCustomTab: Boolean by lazy { customTabDetector.isCustomTab() }

    private val prefs by lazy { sharedPreferencesProvider.getSharedPreferences(prefsName(processName)) }

    // The flag is read when the value is used, so the pixel and the annotation follow it on the launch that reports them.
    private fun reducedVersion(fullVersion: String): String =
        if (nativeCrashFeature.nativeCrashReportsFullWebViewVersion().isEnabled()) {
            fullVersion
        } else {
            fullVersion.substringBefore(WEBVIEW_VERSION_DELIMITER).takeIf { it.isNotBlank() && it.all(Char::isDigit) } ?: WEBVIEW_UNKNOWN_VERSION
        }

    override fun onCreate(owner: LifecycleOwner) {
        if (isMainProcess) {
            initNativeCrashHandler()
        } else {
            logcat(ERROR) { "ndk-crash: onCreate wrongly called in a secondary process" }
        }
    }

    override fun onVpnProcessCreated() {
        if (!isMainProcess) {
            initNativeCrashHandler()
        } else {
            logcat(ERROR) { "ndk-crash: onVpnProcessCreated wrongly called in the main process" }
        }
    }

    override fun onPirProcessCreated() {
        if (!isMainProcess) {
            initNativeCrashHandler()
        } else {
            logcat(ERROR) { "ndk-crash: onPirProcessCreated wrongly called in the main process" }
        }
    }

    private fun initNativeCrashHandler() {
        if (isMainProcess && !nativeCrashFeature.nativeCrashHandling().isEnabled()) return
        if (!isMainProcess && !nativeCrashFeature.nativeCrashHandlingSecondaryProcess().isEnabled()) return

        initCrashpad()
    }

    private fun initCrashpad() {
        // The persisted values describe the previous session. Both the crash pixel and this session's write wait on this read, so the
        // write can never overwrite them first.
        val previousSession = appCoroutineScope.async(dispatcherProvider.io()) { readPersistedWebView() }
        val initialized = runCatching {
            crashpadInitializer.initialize(
                extraAnnotations = mapOf("customTab" to "$isCustomTab"),
                dynamicAnnotationKeys = setOf(WEBVIEW_PACKAGE, WEBVIEW_VERSION),
                onCrash = {
                    appCoroutineScope.launch(dispatcherProvider.io()) {
                        // crashkit deletes the crash marker before calling this, so the pixel can't wait on a WebView lookup that may hang.
                        val (webViewPackage, persistedVersion) = previousSession.await()
                        runCatching {
                            pixel.enqueueFire(
                                APPLICATION_CRASH_NATIVE,
                                mapOf(
                                    "v" to "${appBuildConfig.versionName}-${appBuildConfig.flavor}",
                                    "pn" to processName,
                                    "customTab" to "$isCustomTab",
                                    WEBVIEW_PACKAGE to webViewPackage,
                                    WEBVIEW_VERSION to reducedVersion(persistedVersion),
                                ),
                            )
                        }.onFailure {
                            if (it is CancellationException) throw it
                            logcat(ERROR) { "ndk-crash: error enqueueing the previous crash pixel: ${it.asLog()}" }
                        }
                    }
                },
            )
        }.onFailure {
            logcat(ERROR) { "ndk-crash: error initializing Crashpad: ${it.asLog()}" }
        }.getOrDefault(false)

        if (initialized) {
            appCoroutineScope.launch(dispatcherProvider.io()) {
                previousSession.await()
                val webViewPackage = lookup(WEBVIEW_PACKAGE) { webViewVersionProvider.getPackageName() }
                val fullVersion = lookup(WEBVIEW_VERSION) { webViewVersionProvider.getFullVersion() }
                persist(webViewPackage, fullVersion)
                webViewPackage?.let { setAnnotation(WEBVIEW_PACKAGE) { it } }
                fullVersion?.let { setAnnotation(WEBVIEW_VERSION) { reducedVersion(it) } }
            }
            pixel.fire(
                APPLICATION_CRASH_NATIVE_HANDLER_REGISTERED,
                mapOf(
                    "v" to "${appBuildConfig.versionName}-${appBuildConfig.flavor}",
                    "pn" to processName,
                    "customTab" to "$isCustomTab",
                ),
            )
        }
    }

    private fun lookup(key: String, resolve: () -> String): String? =
        runCatching(resolve).onFailure {
            if (it is CancellationException) throw it
            logcat(ERROR) { "ndk-crash: error resolving $key: ${it.asLog()}" }
        }.getOrNull()

    // One commit, so a process death can't leave this session's package next to the previous session's version.
    private fun persist(webViewPackage: String?, fullVersion: String?) {
        runCatching {
            prefs.edit(commit = true) {
                putString(WEBVIEW_PACKAGE, webViewPackage ?: WEBVIEW_UNKNOWN_VERSION)
                putString(WEBVIEW_VERSION, fullVersion ?: WEBVIEW_UNKNOWN_VERSION)
            }
        }.onFailure {
            logcat(ERROR) { "ndk-crash: error persisting the WebView metadata: ${it.asLog()}" }
        }
    }

    // The lookup runs on IO; the write goes back to main, where Crashpad was initialised, because its annotation dictionary has no locking.
    private suspend fun setAnnotation(
        key: String,
        value: () -> String,
    ) {
        runCatching {
            val resolved = value()
            withContext(dispatcherProvider.main()) { crashpadInitializer.setAnnotation(key, resolved) }
        }.onFailure {
            if (it is CancellationException) throw it
            logcat(ERROR) { "ndk-crash: error setting $key annotation: ${it.asLog()}" }
        }
    }

    private fun readPersistedWebView(): Pair<String, String> =
        runCatching {
            prefs.getString(WEBVIEW_PACKAGE, null).orEmpty().ifEmpty { WEBVIEW_UNKNOWN_VERSION } to
                prefs.getString(WEBVIEW_VERSION, null).orEmpty().ifEmpty { WEBVIEW_UNKNOWN_VERSION }
        }.getOrElse {
            logcat(ERROR) { "ndk-crash: error reading the persisted WebView metadata: ${it.asLog()}" }
            WEBVIEW_UNKNOWN_VERSION to WEBVIEW_UNKNOWN_VERSION
        }

    internal companion object {
        const val WEBVIEW_PACKAGE = "webViewPackage"
        const val WEBVIEW_VERSION = "webViewVersion"
        private const val WEBVIEW_VERSION_DELIMITER = '.'

        fun prefsName(processName: String) = "com.duckduckgo.app.anr.ndk.webview.v1.${processName.replace(':', '_')}"
    }
}
