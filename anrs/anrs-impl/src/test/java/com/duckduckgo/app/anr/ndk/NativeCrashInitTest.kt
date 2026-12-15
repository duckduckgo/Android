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

import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.anr.CrashPixel.APPLICATION_CRASH_NATIVE
import com.duckduckgo.app.anr.CrashPixel.APPLICATION_CRASH_NATIVE_HANDLER_REGISTERED
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.appbuildconfig.api.BuildFlavor
import com.duckduckgo.browser.api.WebViewVersionProvider
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.feature.toggles.api.Toggle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class NativeCrashInitTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule(StandardTestDispatcher())

    private val ioScheduler = TestCoroutineScheduler()
    private val ioDispatcher = StandardTestDispatcher(ioScheduler)

    // io() has its own scheduler, so work launched on any other dispatcher cannot be mistaken for io work.
    private val dispatcherProvider = object : DispatcherProvider {
        override fun main(): CoroutineDispatcher = coroutineRule.testDispatcher
        override fun computation(): CoroutineDispatcher = coroutineRule.testDispatcher
        override fun io(): CoroutineDispatcher = ioDispatcher
        override fun unconfined(): CoroutineDispatcher = coroutineRule.testDispatcher
    }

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
        whenever(mockWebViewVersionProvider.getMajorVersion()).thenReturn("120")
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
        ioScheduler.advanceUntilIdle()
        verify(mockPixel).enqueueFire(eq(APPLICATION_CRASH_NATIVE), any(), any(), any())
    }

    @Test
    fun `onCrash pixel params include version, process name, customTab and webview`() {
        whenever(mockAppBuildConfig.versionName).thenReturn("5.0.0")
        whenever(mockAppBuildConfig.flavor).thenReturn(BuildFlavor.FDROID)
        whenever(mockCustomTabDetector.isCustomTab()).thenReturn(true)

        val onCrash = captureOnCrash(processName = "com.example:vpn")
        onCrash?.invoke()
        ioScheduler.advanceUntilIdle()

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

    // ── Main thread safety ────────────────────────────────────────────────────

    @Test
    fun `onCreate does not query the WebView package on the calling thread`() {
        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(mockWebViewVersionProvider, never()).getPackageName()
        verify(mockWebViewVersionProvider, never()).getMajorVersion()
        verify(mockWebViewVersionProvider, never()).getFullVersion()
    }

    @Test
    fun `Crashpad is initialised without WebView annotations`() {
        var annotations: Map<String, String>? = null
        var dynamicKeys: Set<String>? = null
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenAnswer { invocation ->
            annotations = invocation.getArgument(0)
            dynamicKeys = invocation.getArgument(1)
            true
        }

        buildNativeCrashInit().onCreate(mockLifecycleOwner)

        assertEquals(setOf("customTab"), annotations?.keys)
        assertEquals(setOf("webViewPackage", "webViewVersion"), dynamicKeys)
    }

    @Test
    fun `WebView annotations are set once the background work runs`() {
        buildNativeCrashInit().onCreate(mockLifecycleOwner)

        verify(mockCrashpadInitializer, never()).setAnnotation(any(), any())

        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        verify(mockCrashpadInitializer, never()).setAnnotation(any(), any())

        ioScheduler.advanceUntilIdle()

        inOrder(mockCrashpadInitializer).apply {
            verify(mockCrashpadInitializer).setAnnotation("webViewPackage", "com.google.android.webview")
            verify(mockCrashpadInitializer).setAnnotation("webViewVersion", "120")
        }
    }

    @Test
    fun `WebView annotations are not set when Crashpad fails to initialise`() {
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenReturn(false)

        buildNativeCrashInit().onCreate(mockLifecycleOwner)
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()
        ioScheduler.advanceUntilIdle()

        verify(mockCrashpadInitializer, never()).setAnnotation(any(), any())
    }

    @Test
    fun `onCrash does not query the WebView on the calling thread`() {
        val onCrash = captureOnCrash()

        onCrash?.invoke()
        coroutineRule.testDispatcher.scheduler.advanceUntilIdle()

        verify(mockWebViewVersionProvider, never()).getPackageName()
        verify(mockWebViewVersionProvider, never()).getMajorVersion()
        verify(mockPixel, never()).enqueueFire(eq(APPLICATION_CRASH_NATIVE), any(), any(), any())

        ioScheduler.advanceUntilIdle()

        verify(mockWebViewVersionProvider).getPackageName()
        verify(mockWebViewVersionProvider).getMajorVersion()
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun captureOnCrash(processName: String = "com.example"): (() -> Unit)? {
        var captured: (() -> Unit)? = null
        whenever(mockCrashpadInitializer.initialize(any(), any(), anyOrNull())).thenAnswer { invocation ->
            captured = invocation.getArgument(2)
            true
        }
        buildNativeCrashInit(processName = processName).onCreate(mockLifecycleOwner)
        return captured
    }

    private fun buildNativeCrashInit(
        isMainProcess: Boolean = true,
        processName: String = "com.example",
    ) = NativeCrashInit(
        isMainProcess = isMainProcess,
        customTabDetector = mockCustomTabDetector,
        appBuildConfig = mockAppBuildConfig,
        nativeCrashFeature = mockNativeCrashFeature,
        webViewVersionProvider = mockWebViewVersionProvider,
        pixel = mockPixel,
        processName = processName,
        crashpadInitializer = mockCrashpadInitializer,
        dispatcherProvider = dispatcherProvider,
        appCoroutineScope = CoroutineScope(SupervisorJob()),
    )
}
