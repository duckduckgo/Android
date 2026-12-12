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

package com.duckduckgo.app.anr

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.anr.CrashPixel.APPLICATION_CRASH_GLOBAL
import com.duckduckgo.app.anr.CrashPixel.APPLICATION_CRASH_GLOBAL_VERIFIED_INSTALL
import com.duckduckgo.app.anrs.store.ExceptionEntity
import com.duckduckgo.app.anrs.store.UncaughtExceptionDao
import com.duckduckgo.app.statistics.api.PixelSender
import com.duckduckgo.app.statistics.api.PixelSender.SendPixelResult.PIXEL_SENT
import com.duckduckgo.verifiedinstallation.IsVerifiedPlayStoreInstall
import io.reactivex.Single
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class CrashOfflinePixelSenderTest {

    private val uncaughtExceptionDao: UncaughtExceptionDao = mock()
    private val isVerifiedPlayStoreInstall: IsVerifiedPlayStoreInstall = mock()
    private val sentPixels = mutableListOf<Pair<String, Map<String, String>>>()
    private val pixelSender: PixelSender = mock()

    private val testee = CrashOfflinePixelSender(
        uncaughtExceptionDao = uncaughtExceptionDao,
        pixelSender = pixelSender,
        isVerifiedPlayStoreInstall = isVerifiedPlayStoreInstall,
    )

    @Before
    fun setup() {
        whenever(pixelSender.sendPixel(any(), any(), any(), anyOrNull())).thenAnswer { invocation ->
            sentPixels.add(invocation.getArgument<String>(0) to invocation.getArgument<Map<String, String>>(1))
            Single.just(PIXEL_SENT)
        }
        whenever(uncaughtExceptionDao.all()).thenReturn(listOf(exceptionCapturedWithWebView("120.0.1")))
    }

    @Test
    fun whenVerifiedInstallThenBothCrashPixelsReportCaptureTimeWebViewVersion() {
        whenever(isVerifiedPlayStoreInstall()).thenReturn(true)

        testee.send().blockingAwait()

        assertEquals(
            listOf(
                APPLICATION_CRASH_GLOBAL_VERIFIED_INSTALL.pixelName to "120.0.1",
                APPLICATION_CRASH_GLOBAL.pixelName to "120.0.1",
            ),
            sentPixels.map { (name, params) -> name to params["webView"] },
        )
    }

    @Test
    fun whenNotVerifiedInstallThenOnlyGlobalCrashPixelReportsCaptureTimeWebViewVersion() {
        whenever(isVerifiedPlayStoreInstall()).thenReturn(false)

        testee.send().blockingAwait()

        assertEquals(
            listOf(APPLICATION_CRASH_GLOBAL.pixelName to "120.0.1"),
            sentPixels.map { (name, params) -> name to params["webView"] },
        )
    }

    private fun exceptionCapturedWithWebView(webView: String) = ExceptionEntity(
        hash = "hash",
        shortName = "java.lang.NullPointerException",
        processName = "main",
        message = "Deliberate",
        stackTrace = "java.lang.NullPointerException: Deliberate",
        version = "5.250.0",
        timestamp = "2026-12-11T10:00:00.000",
        webView = webView,
        customTab = false,
    )
}
