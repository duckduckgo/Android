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

package com.duckduckgo.app.anr.ndk

import android.content.SharedPreferences
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.anr.CrashPixel.APPLICATION_CRASH_NATIVE
import com.duckduckgo.app.anr.CrashPixel.APPLICATION_CRASH_NATIVE_HANDLER_REGISTERED
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.appbuildconfig.api.BuildFlavor
import com.duckduckgo.browser.api.WebViewVersionProvider
import com.duckduckgo.browser.api.WebViewVersionProvider.Companion.WEBVIEW_UNKNOWN_VERSION
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.data.store.api.FakeSharedPreferencesProvider
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
class NativeCrashInitTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher(TestCoroutineScheduler()))

    private val mockCustomTabDetector: CustomTabDetector = mock()
    private val mockAppBuildConfig: AppBuildConfig = mock()
    private val mockNativeCrashFeature: NativeCrashFeature = mock()
    private val mockWebViewVersionProvider: WebViewVersionProvider = mock()
    private val mockPixel: Pixel = mock()
    private val mockCrashpadInitializer: CrashpadInitializer = mock()
    private val mockLifecycleOwner: LifecycleOwner = mock()
    private val mockToggle: Toggle = mock()
    private val mockEnabledToggle: Toggle = mock()

    @Before
    fun setup() {
        whenever(mockAppBuildConfig.versionName).thenReturn("1.0.0")
        whenever(mockAppBuildConfig.flavor).thenReturn(BuildFlavor.PLAY)
        whenever(mockAppBuildConfig.sdkInt).thenReturn(33)
        whenever(mockCustomTabDetector.isCustomTab()).thenReturn(false)
        whenever(mockWebViewVersionProvider.getFullVersion()).thenReturn(FULL_VERSION)
        whenever(mockWebViewVersionProvider.getPackageName()).thenReturn("com.google.android.webview")
        whenever(mockToggle.isEnabled()).thenReturn(false)
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        whenever(mockNativeCrashFeature.nativeCrashReportsFullWebViewVersion()).thenReturn(mockToggle)
        whenever(mockNativeCrashFeature.nativeCrashHandling()).thenReturn(mockEnabledToggle)
        whenever(mockNativeCrashFeature.nativeCrashHandlingSecondaryProcess()).thenReturn(mockEnabledToggle)
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenReturn(true)
    }

    // ── Process routing ────────────────────────────────────────────────────────

    @Test
    fun `onCreate initialises Crashpad in main process`() {
        buildNativeCrashInit(isMainProcess = true).onCreate(mockLifecycleOwner)
        verify(mockCrashpadInitializer).initialize(any(), any(), anyOrNull())
    }

    @Test
    fun `onCreate skips Crashpad init in secondary process`() {
        buildNativeCrashInit(isMainProcess = false).onCreate(mockLifecycleOwner)
        verify(mockCrashpadInitializer, never()).initialize(any(), any(), anyOrNull())
    }

    @Test
    fun `onVpnProcessCreated initialises Crashpad in secondary process`() {
        buildNativeCrashInit(isMainProcess = false).onVpnProcessCreated()
        verify(mockCrashpadInitializer).initialize(any(), any(), anyOrNull())
    }

    @Test
    fun `onVpnProcessCreated skips Crashpad init in main process`() {
        buildNativeCrashInit(isMainProcess = true).onVpnProcessCreated()
        verify(mockCrashpadInitializer, never()).initialize(any(), any(), anyOrNull())
    }

    @Test
    fun `onPirProcessCreated initialises Crashpad in secondary process`() {
        buildNativeCrashInit(isMainProcess = false).onPirProcessCreated()
        verify(mockCrashpadInitializer).initialize(any(), any(), anyOrNull())
    }

    @Test
    fun `onPirProcessCreated skips Crashpad init in main process`() {
        buildNativeCrashInit(isMainProcess = true).onPirProcessCreated()
        verify(mockCrashpadInitializer, never()).initialize(any(), any(), anyOrNull())
    }

    // ── Feature toggles ───────────────────────────────────────────────────────

    @Test
    fun `onCreate skips Crashpad init when main process toggle disabled`() {
        whenever(mockNativeCrashFeature.nativeCrashHandling()).thenReturn(mockToggle)
        buildNativeCrashInit(isMainProcess = true).onCreate(mockLifecycleOwner)
        verify(mockCrashpadInitializer, never()).initialize(any(), any(), anyOrNull())
    }

    @Test
    fun `onVpnProcessCreated skips Crashpad init when secondary process toggle disabled`() {
        whenever(mockNativeCrashFeature.nativeCrashHandlingSecondaryProcess()).thenReturn(mockToggle)
        buildNativeCrashInit(isMainProcess = false).onVpnProcessCreated()
        verify(mockCrashpadInitializer, never()).initialize(any(), any(), anyOrNull())
    }

    @Test
    fun `onPirProcessCreated skips Crashpad init when secondary process toggle disabled`() {
        whenever(mockNativeCrashFeature.nativeCrashHandlingSecondaryProcess()).thenReturn(mockToggle)
        buildNativeCrashInit(isMainProcess = false).onPirProcessCreated()
        verify(mockCrashpadInitializer, never()).initialize(any(), any(), anyOrNull())
    }

    // ── Handler registered pixel ───────────────────────────────────────────────

    @Test
    fun `handler registered pixel fired when initializer returns true`() {
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenReturn(true)
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        verify(mockPixel).fire(eq(APPLICATION_CRASH_NATIVE_HANDLER_REGISTERED), any(), any(), any())
    }

    @Test
    fun `handler registered pixel NOT fired when initializer returns false`() {
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenReturn(false)
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        verify(mockPixel, never()).fire(eq(APPLICATION_CRASH_NATIVE_HANDLER_REGISTERED), any(), any(), any())
    }

    @Test
    fun `initializer throwing does not propagate and no pixel is fired`() {
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenThrow(UnsatisfiedLinkError("boom"))
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        verify(mockPixel, never()).fire(eq(APPLICATION_CRASH_NATIVE_HANDLER_REGISTERED), any(), any(), any())
    }

    // ── onCrash pixel ─────────────────────────────────────────────────────────

    @Test
    fun `onCrash lambda fires APPLICATION_CRASH_NATIVE pixel`() {
        val onCrash = captureOnCrash()
        onCrash?.invoke()
        coroutineRule.testScope.advanceUntilIdle()
        verify(mockPixel).enqueueFire(eq(APPLICATION_CRASH_NATIVE), any(), any(), any())
    }

    @Test
    fun `onCrash pixel params include version, process name, customTab and webview`() {
        whenever(mockAppBuildConfig.versionName).thenReturn("5.0.0")
        whenever(mockAppBuildConfig.flavor).thenReturn(BuildFlavor.FDROID)
        whenever(mockCustomTabDetector.isCustomTab()).thenReturn(true)
        seedPreviousSession("com.google.android.webview", "120", processName = "com.example:vpn")

        val onCrash = captureOnCrash(processName = "com.example:vpn")
        onCrash?.invoke()
        coroutineRule.testScope.advanceUntilIdle()

        verify(mockPixel).enqueueFire(
            eq(APPLICATION_CRASH_NATIVE),
            eq(
                mapOf(
                    "v" to "5.0.0-FDROID",
                    "pn" to "com.example:vpn",
                    "customTab" to "true",
                    "webViewPackage" to "com.google.android.webview",
                    "webViewVersion" to "120",
                ),
            ),
            any(),
            any(),
        )
    }

    @Test
    fun `onCrash lambda not invoked during normal init — only fires on crash`() {
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        verify(mockPixel, never()).enqueueFire(eq(APPLICATION_CRASH_NATIVE), any(), any(), any())
    }

    // ── WebView lookups stay off the calling thread ───────────────────────────

    @Test
    fun `onCreate resolves the WebView values on the IO dispatcher only`() {
        val ranOn = mutableListOf<QueueDispatcher?>()
        whenever(mockWebViewVersionProvider.getPackageName()).thenAnswer {
            ranOn += QueueDispatcher.current
            "com.google.android.webview"
        }
        whenever(mockWebViewVersionProvider.getFullVersion()).thenAnswer {
            ranOn += QueueDispatcher.current
            FULL_VERSION
        }

        buildNativeCrashInit(dispatchers = splitDispatchers).onCreate(mockLifecycleOwner)
        splitDispatchers.drain()

        assertEquals(listOf(splitDispatchers.io, splitDispatchers.io), ranOn)
    }

    @Test
    fun `annotations are written on the main dispatcher once the IO lookup completes`() {
        buildNativeCrashInit(dispatchers = splitDispatchers).onCreate(mockLifecycleOwner)

        splitDispatchers.io.runAll()
        verify(mockCrashpadInitializer, never()).setAnnotation(any(), any())

        splitDispatchers.main.runAll()
        verify(mockCrashpadInitializer).setAnnotation("webViewPackage", "com.google.android.webview")

        splitDispatchers.drain()
        verify(mockCrashpadInitializer).setAnnotation("webViewVersion", "120")
    }

    @Test
    fun `onCrash never touches the WebView and enqueues from the IO dispatcher`() {
        seedPreviousSession("com.google.android.webview", "120")
        val onCrash = captureOnCrash(dispatchers = splitDispatchers)
        splitDispatchers.drain()
        clearInvocations(mockWebViewVersionProvider)
        var enqueuedOn: QueueDispatcher? = null
        whenever(mockPixel.enqueueFire(eq(APPLICATION_CRASH_NATIVE), any<Map<String, String>>(), any(), any())).thenAnswer {
            enqueuedOn = QueueDispatcher.current
            Unit
        }

        onCrash?.invoke()
        splitDispatchers.drain()

        verifyNoInteractions(mockWebViewVersionProvider)
        assertEquals(splitDispatchers.io, enqueuedOn)
    }

    @Test
    fun `onCrash enqueues the pixel even when the WebView lookup never returns`() {
        seedPreviousSession("com.google.android.webview", "120")
        val release = CountDownLatch(1)
        whenever(mockWebViewVersionProvider.getPackageName()).thenAnswer {
            release.await()
            "com.google.android.webview"
        }
        val threads = Executors.newCachedThreadPool().asCoroutineDispatcher()
        val realThreads = object : DispatcherProvider {
            override fun io(): CoroutineDispatcher = threads
            override fun main(): CoroutineDispatcher = threads
            override fun computation(): CoroutineDispatcher = threads
            override fun unconfined(): CoroutineDispatcher = threads
        }
        val onCrash = captureOnCrash(dispatchers = realThreads, scope = CoroutineScope(threads))

        try {
            onCrash?.invoke()
            verify(mockPixel, timeout(5_000)).enqueueFire(eq(APPLICATION_CRASH_NATIVE), any<Map<String, String>>(), any(), any())
        } finally {
            release.countDown()
            threads.close()
        }
    }

    @Test
    fun `onCrash reports the previous session's WebView values, not the ones resolved at this startup`() {
        seedPreviousSession("com.previous.webview", "100")
        val onCrash = captureOnCrash(dispatchers = splitDispatchers)

        onCrash?.invoke()
        splitDispatchers.drain()

        verify(mockPixel).enqueueFire(
            eq(APPLICATION_CRASH_NATIVE),
            eq(
                mapOf(
                    "v" to "1.0.0-PLAY",
                    "pn" to "com.example",
                    "customTab" to "false",
                    "webViewPackage" to "com.previous.webview",
                    "webViewVersion" to "100",
                ),
            ),
            any(),
            any(),
        )
    }

    @Test
    fun `startup persists the resolved WebView values for the next session`() {
        buildNativeCrashInit(dispatchers = splitDispatchers).onCreate(mockLifecycleOwner)
        splitDispatchers.drain()

        val prefs = prefsProvider.getSharedPreferences(NativeCrashInit.prefsName("com.example"))
        assertEquals("com.google.android.webview", prefs.getString("webViewPackage", null))
        assertEquals(FULL_VERSION, prefs.getString("webViewVersion", null))
    }

    @Test
    fun `onCrash reports unknown values when nothing was persisted yet`() {
        val onCrash = captureOnCrash()
        onCrash?.invoke()
        coroutineRule.testScope.advanceUntilIdle()

        verify(mockPixel).enqueueFire(
            eq(APPLICATION_CRASH_NATIVE),
            eq(
                mapOf(
                    "v" to "1.0.0-PLAY",
                    "pn" to "com.example",
                    "customTab" to "false",
                    "webViewPackage" to WEBVIEW_UNKNOWN_VERSION,
                    "webViewVersion" to WEBVIEW_UNKNOWN_VERSION,
                ),
            ),
            any(),
            any(),
        )
    }

    @Test
    fun `flag enabled when the version was cached and disabled when reporting sends the major version`() {
        val reported = cacheThenCrash(flagAtCache = true, flagAtReport = false)
        assertEquals("120", reported)
    }

    @Test
    fun `flag disabled when the version was cached and enabled when reporting sends the full version`() {
        val reported = cacheThenCrash(flagAtCache = false, flagAtReport = true)
        assertEquals(FULL_VERSION, reported)
    }

    @Test
    fun `flag enabled at both ends sends the full version`() {
        assertEquals(FULL_VERSION, cacheThenCrash(flagAtCache = true, flagAtReport = true))
    }

    @Test
    fun `flag disabled at both ends sends the major version`() {
        assertEquals("120", cacheThenCrash(flagAtCache = false, flagAtReport = false))
    }

    @Test
    fun `unknown cached version is reported as unknown whatever the flag`() {
        whenever(mockWebViewVersionProvider.getFullVersion()).thenReturn(WEBVIEW_UNKNOWN_VERSION)
        assertEquals(WEBVIEW_UNKNOWN_VERSION, cacheThenCrash(flagAtCache = true, flagAtReport = true))
        assertEquals(WEBVIEW_UNKNOWN_VERSION, cacheThenCrash(flagAtCache = false, flagAtReport = false))
    }

    @Test
    fun `nothing cached is reported as unknown whatever the flag`() {
        whenever(mockToggle.isEnabled()).thenReturn(true)
        val onCrash = captureOnCrash()
        onCrash?.invoke()
        coroutineRule.testScope.advanceUntilIdle()

        verify(mockPixel).enqueueFire(
            eq(APPLICATION_CRASH_NATIVE),
            argThat<Map<String, String>> { this["webViewVersion"] == WEBVIEW_UNKNOWN_VERSION },
            any(),
            any(),
        )
    }

    @Test
    fun `startup persists the package and the version in one commit`() {
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testScope.advanceUntilIdle()

        assertEquals(1, prefsProvider.commits)
        val prefs = prefsProvider.getSharedPreferences(NativeCrashInit.prefsName("com.example"))
        assertEquals("com.google.android.webview", prefs.getString("webViewPackage", null))
        assertEquals(FULL_VERSION, prefs.getString("webViewVersion", null))
    }

    @Test
    fun `a failing version lookup persists the new package with an unknown version, never the old version`() {
        seedPreviousSession("com.previous.webview", "100.0.1")
        whenever(mockWebViewVersionProvider.getFullVersion()).thenThrow(RuntimeException("no WebView"))
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testScope.advanceUntilIdle()

        val prefs = prefsProvider.getSharedPreferences(NativeCrashInit.prefsName("com.example"))
        assertEquals("com.google.android.webview", prefs.getString("webViewPackage", null))
        assertEquals(WEBVIEW_UNKNOWN_VERSION, prefs.getString("webViewVersion", null))
    }

    @Test
    fun `a failing package lookup does not skip the version annotation and does not throw`() {
        whenever(mockWebViewVersionProvider.getPackageName()).thenThrow(RuntimeException("no WebView"))
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testScope.advanceUntilIdle()

        verify(mockCrashpadInitializer, never()).setAnnotation(eq("webViewPackage"), any())
        verify(mockCrashpadInitializer).setAnnotation("webViewVersion", "120")
    }

    @Test
    fun `a failing version lookup does not skip the package annotation and does not throw`() {
        whenever(mockWebViewVersionProvider.getFullVersion()).thenThrow(RuntimeException("no WebView"))
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testScope.advanceUntilIdle()

        verify(mockCrashpadInitializer).setAnnotation("webViewPackage", "com.google.android.webview")
        verify(mockCrashpadInitializer, never()).setAnnotation(eq("webViewVersion"), any())
    }

    @Test
    fun `WebView package and version are declared dynamic and set once resolved`() {
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testScope.advanceUntilIdle()

        verify(mockCrashpadInitializer).initialize(
            eq(mapOf("customTab" to "false")),
            eq(setOf("webViewPackage", "webViewVersion")),
            anyOrNull(),
        )
        verify(mockCrashpadInitializer).setAnnotation("webViewPackage", "com.google.android.webview")
        verify(mockCrashpadInitializer).setAnnotation("webViewVersion", "120")
    }

    @Test
    fun `annotations are not set when Crashpad fails to initialise`() {
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenReturn(false)
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testScope.advanceUntilIdle()

        verify(mockCrashpadInitializer, never()).setAnnotation(any(), any())
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private class QueueDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue.addLast(block)
        }

        val hasWork get() = queue.isNotEmpty()

        fun runAll() {
            while (queue.isNotEmpty()) {
                val previous = current
                current = this
                try {
                    queue.removeFirst().run()
                } finally {
                    current = previous
                }
            }
        }

        companion object {
            var current: QueueDispatcher? = null
        }
    }

    private class SplitDispatchers : DispatcherProvider {
        val io = QueueDispatcher()
        val main = QueueDispatcher()

        override fun io(): CoroutineDispatcher = io
        override fun main(): CoroutineDispatcher = main
        override fun computation(): CoroutineDispatcher = io
        override fun unconfined(): CoroutineDispatcher = io

        fun drain() {
            while (io.hasWork || main.hasWork) {
                io.runAll()
                main.runAll()
            }
        }
    }

    private companion object {
        const val FULL_VERSION = "120.0.6099.43"
    }

    private val splitDispatchers = SplitDispatchers()

    private class SharedFakePreferencesProvider : SharedPreferencesProvider by FakeSharedPreferencesProvider() {
        private val stores = mutableMapOf<String, SharedPreferences>()
        var commits = 0
            private set

        override fun getSharedPreferences(name: String, multiprocess: Boolean, migrate: Boolean): SharedPreferences =
            stores.getOrPut(name) { CountingPreferences(InMemorySharedPreferences()) }

        private inner class CountingPreferences(private val delegate: SharedPreferences) : SharedPreferences by delegate {
            override fun edit(): SharedPreferences.Editor = CountingEditor(delegate.edit())
        }

        private inner class CountingEditor(private val delegate: SharedPreferences.Editor) : SharedPreferences.Editor by delegate {
            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { delegate.putString(key, value) }

            override fun commit(): Boolean = delegate.commit().also { commits++ }
        }
    }

    private val prefsProvider = SharedFakePreferencesProvider()

    private fun seedPreviousSession(webViewPackage: String?, webViewVersion: String?, processName: String = "com.example") {
        prefsProvider.getSharedPreferences(NativeCrashInit.prefsName(processName)).edit()
            .putString("webViewPackage", webViewPackage)
            .putString("webViewVersion", webViewVersion)
            .commit()
    }

    private fun cacheThenCrash(flagAtCache: Boolean, flagAtReport: Boolean): String {
        whenever(mockToggle.isEnabled()).thenReturn(flagAtCache)
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testScope.advanceUntilIdle()

        whenever(mockToggle.isEnabled()).thenReturn(flagAtReport)
        clearInvocations(mockPixel)
        captureOnCrash()?.invoke()
        coroutineRule.testScope.advanceUntilIdle()

        val params = argumentCaptor<Map<String, String>>()
        verify(mockPixel).enqueueFire(eq(APPLICATION_CRASH_NATIVE), params.capture(), any(), any())
        return params.firstValue.getValue("webViewVersion")
    }

    private fun captureOnCrash(
        processName: String = "com.example",
        dispatchers: DispatcherProvider = coroutineRule.testDispatcherProvider,
        scope: CoroutineScope = coroutineRule.testScope,
    ): (() -> Unit)? {
        var captured: (() -> Unit)? = null
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenAnswer { invocation ->
            captured = invocation.getArgument(2)
            true
        }
        buildNativeCrashInit(processName = processName, dispatchers = dispatchers, scope = scope).onCreate(mockLifecycleOwner)
        return captured
    }

    private fun buildNativeCrashInit(
        isMainProcess: Boolean = true,
        processName: String = "com.example",
        dispatchers: DispatcherProvider = coroutineRule.testDispatcherProvider,
        scope: CoroutineScope = coroutineRule.testScope,
    ) = NativeCrashInit(
        isMainProcess = isMainProcess,
        customTabDetector = mockCustomTabDetector,
        appBuildConfig = mockAppBuildConfig,
        nativeCrashFeature = mockNativeCrashFeature,
        webViewVersionProvider = mockWebViewVersionProvider,
        pixel = mockPixel,
        processName = processName,
        crashpadInitializer = mockCrashpadInitializer,
        appCoroutineScope = scope,
        dispatcherProvider = dispatchers,
        sharedPreferencesProvider = prefsProvider,
    )
}
