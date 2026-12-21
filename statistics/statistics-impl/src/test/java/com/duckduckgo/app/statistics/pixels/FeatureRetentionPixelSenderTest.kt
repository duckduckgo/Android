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

package com.duckduckgo.app.statistics.pixels

import android.annotation.SuppressLint
import android.content.Context
import com.duckduckgo.app.statistics.api.BrowserFeatureStateReporterPlugin
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.PluginPoint
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class FeatureRetentionPixelSenderTest {

    private val pixel: Pixel = mock()
    private val preferences = InMemorySharedPreferences()

    @SuppressLint("DenyListedApi")
    private val context: Context = mock<Context>().also { whenever(it.getSharedPreferences(any(), any())).thenReturn(preferences) }
    private val appBuildConfig: AppBuildConfig = mock<AppBuildConfig>().also { whenever(it.deviceLocale).thenReturn(Locale.US) }
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private val scope = CoroutineScope(SupervisorJob() + CoroutineExceptionHandler { _, t -> uncaught += t })
    private val bothCallbacksReadingFeatureState = CountDownLatch(2)

    @Volatile
    private var featureStateFailure: Throwable? = null

    private val featureState = object : BrowserFeatureStateReporterPlugin {
        override fun featureStateParams(): Map<String, String> {
            featureStateFailure?.let { failure ->
                featureStateFailure = null
                throw failure
            }
            bothCallbacksReadingFeatureState.countDown()
            bothCallbacksReadingFeatureState.await(1, TimeUnit.SECONDS)
            return emptyMap()
        }
    }

    private val testee = FeatureRetentionPixelSender(
        context = context,
        pixel = pixel,
        coroutineScope = scope,
        dispatcherProvider = object : DispatcherProvider {},
        plugins = object : PluginPoint<BrowserFeatureStateReporterPlugin> {
            override fun getPlugins(): Collection<BrowserFeatureStateReporterPlugin> = listOf(featureState)
        },
        appBuildConfig = appBuildConfig,
    )

    @Test
    fun whenSearchAndAppUseCallbacksOverlapThenFeatureStatePixelIsSentOnce() = runBlocking {
        testee.onSearchRetentionAtbRefreshed("v105-1", "v105-2")
        testee.onAppRetentionAtbRefreshed("v105-1", "v105-2")
        awaitCallbacks()

        verifyFeatureStatePixelSent(times(1))
    }

    @Test
    fun whenAlreadySentTodayThenFeatureStatePixelIsNotSentAgain() = runBlocking {
        preferences.edit().putString(TIMESTAMP_KEY, today()).apply()

        testee.onSearchRetentionAtbRefreshed("v105-1", "v105-2")
        awaitCallbacks()

        verifyFeatureStatePixelSent(never())
    }

    @Test
    fun whenLastSentOnAnEarlierDayThenFeatureStatePixelIsSent() = runBlocking {
        preferences.edit().putString(TIMESTAMP_KEY, today().let { LocalDate.parse(it).minusDays(1).toString() }).apply()

        testee.onSearchRetentionAtbRefreshed("v105-1", "v105-2")
        awaitCallbacks()

        verifyFeatureStatePixelSent(times(1))
        assert(preferences.getString(TIMESTAMP_KEY, null) == today())
    }

    @Test
    fun whenReadingFeatureStateFailsThenTheDayIsNotClaimedAndTheNextRefreshSendsThePixel() = runBlocking {
        val failure = IllegalStateException("feature state unavailable")
        featureStateFailure = failure

        testee.onSearchRetentionAtbRefreshed("v105-1", "v105-2")
        awaitCallbacks()

        assertEquals(listOf(failure), uncaught.toList())
        verifyFeatureStatePixelSent(never())
        assert(preferences.getString(TIMESTAMP_KEY, null) == null)

        testee.onSearchRetentionAtbRefreshed("v105-1", "v105-2")
        awaitCallbacks()

        verifyFeatureStatePixelSent(times(1))
        assert(preferences.getString(TIMESTAMP_KEY, null) == today())
    }

    private suspend fun awaitCallbacks() {
        scope.coroutineContext.job.children.toList().joinAll()
    }

    private fun verifyFeatureStatePixelSent(mode: org.mockito.verification.VerificationMode) {
        verify(pixel, mode).fire(
            pixelName = eq(PIXEL_NAME),
            parameters = any(),
            encodedParameters = any(),
            type = any(),
        )
    }

    private fun today(): String = LocalDate.now(ZoneOffset.UTC).toString()

    private companion object {
        val PIXEL_NAME = StatisticsPixelName.BROWSER_DAILY_ACTIVE_FEATURE_STATE.pixelName
        val TIMESTAMP_KEY = "${PIXEL_NAME}_timestamp"
    }
}
