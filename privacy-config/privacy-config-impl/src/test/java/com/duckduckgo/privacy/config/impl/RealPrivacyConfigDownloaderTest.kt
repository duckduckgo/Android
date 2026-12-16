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

package com.duckduckgo.privacy.config.impl

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.feature.toggles.api.FeatureException
import com.duckduckgo.privacy.config.impl.PrivacyConfigDownloader.ConfigDownloadResult.Error
import com.duckduckgo.privacy.config.impl.PrivacyConfigDownloader.ConfigDownloadResult.Success
import com.duckduckgo.privacy.config.impl.PrivacyConfigDownloader.Failure
import com.duckduckgo.privacy.config.impl.RealPrivacyConfigPersisterTest.FakeFakePrivacyConfigCallbackPluginPoint
import com.duckduckgo.privacy.config.impl.RealPrivacyConfigPersisterTest.FakePrivacyConfigCallbackPlugin
import com.duckduckgo.privacy.config.impl.models.JsonPrivacyConfig
import com.duckduckgo.privacy.config.impl.network.PrivacyConfigService
import com.squareup.moshi.JsonEncodingException
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

@RunWith(AndroidJUnit4::class)
class RealPrivacyConfigDownloaderTest {

    @get:Rule var coroutineRule = CoroutineTestRule()

    lateinit var testee: RealPrivacyConfigDownloader

    private val mockPrivacyConfigPersister: PrivacyConfigPersister = mock()
    private val pixel: Pixel = mock()
    private val telemetry: PrivacyConfigDownloadTelemetry = mock()
    private val oneCallback = FakePrivacyConfigCallbackPlugin()
    private val anotherCallback = FakePrivacyConfigCallbackPlugin()
    private val callbacks = listOf(oneCallback, anotherCallback)
    private val pluginPoint = FakeFakePrivacyConfigCallbackPluginPoint(callbacks)

    @Before
    fun before() {
        testee = RealPrivacyConfigDownloader(TestPrivacyConfigService(), mockPrivacyConfigPersister, pluginPoint, pixel, telemetry)
    }

    @Test
    fun whenDownloadIsNotSuccessfulThenReturnAndPixelError() = runTest {
        testee =
            RealPrivacyConfigDownloader(
                TestFailingPrivacyConfigService(),
                mockPrivacyConfigPersister,
                pluginPoint,
                pixel,
                telemetry,
            )
        assertEquals(Failure.REQUEST, (testee.download() as Error).reason)
        verify(pixel).fire("m_privacy_config_download_error", mapOf("code" to "unknown", "message" to "unknown"))
        verify(telemetry).onDownloadFailed("unknown")
    }

    @Test
    fun whenDownloadIsEmptyThenReturnAndPixelError() = runTest {
        testee =
            RealPrivacyConfigDownloader(
                TestEmptyPrivacyConfigService(),
                mockPrivacyConfigPersister,
                pluginPoint,
                pixel,
                telemetry,
            )
        assertEquals(Failure.REQUEST, (testee.download() as Error).reason)
        verify(pixel).fire("m_privacy_config_empty_error")
    }

    @Test
    fun whenDownloadIsSuccessfulThenReturnDownloadedVersion() = runTest {
        assertEquals(Success(1), testee.download())
    }

    @Test
    fun whenDownloadIsSuccessfulThenCallCallback() = runTest {
        testee.download()

        callbacks.forEach {
            assertEquals(1, it.downloadCallCount)
        }
    }

    @Test
    fun whenDownloadIsSuccessfulThenPersistPrivacyConfigCalled() = runTest {
        testee.download()

        verify(mockPrivacyConfigPersister).persistPrivacyConfig(any(), any())
    }

    @Test
    fun whenDownloadIsSuccessfulThenReportStageTimingsToTelemetry() = runTest {
        testee.download()

        inOrder(telemetry) {
            verify(telemetry).onDownloadStarted()
            verify(telemetry).onDownloadFinished()
            verify(telemetry).onProcessFinished()
        }
    }

    @Test
    fun whenPersistFailsThenProcessFinishedNotReported() = runTest {
        whenever(mockPrivacyConfigPersister.persistPrivacyConfig(any(), any())).thenThrow(RuntimeException())

        testee.download()

        verify(telemetry, never()).onProcessFinished()
    }

    @Test
    fun whenDownloadStoreErrorThenFireStoreErrorPixel() = runTest {
        whenever(mockPrivacyConfigPersister.persistPrivacyConfig(any(), any())).thenThrow(RuntimeException())

        assertEquals(Failure.PERSISTENCE, (testee.download() as Error).reason)
        verify(pixel).fire("m_privacy_config_store_error")
    }

    @Test
    fun whenConnectionFailsThenReportTransientRequestFailure() = runTest {
        assertEquals(Failure.TRANSIENT_REQUEST, requestFailure(SocketTimeoutException()))
        assertEquals(Failure.TRANSIENT_REQUEST, requestFailure(IOException("stream reset")))
        assertEquals(Failure.TRANSIENT_REQUEST, requestFailure(SSLHandshakeException("connection closed")))
    }

    @Test
    fun whenJsonIsMalformedThenReportRequestFailure() = runTest {
        assertEquals(Failure.REQUEST, requestFailure(JsonEncodingException("invalid JSON")))
    }

    @Test
    fun whenCertificateValidationFailsThenReportRequestFailure() = runTest {
        val handshake = SSLHandshakeException("handshake failed").apply { initCause(CertificateException()) }

        assertEquals(Failure.REQUEST, requestFailure(handshake))
        assertEquals(Failure.REQUEST, requestFailure(SSLPeerUnverifiedException("unverified peer")))
    }

    private suspend fun requestFailure(exception: IOException): Failure {
        val service = object : PrivacyConfigService {
            override suspend fun privacyConfig(): Response<JsonPrivacyConfig> = throw exception
        }
        val downloader = RealPrivacyConfigDownloader(service, mockPrivacyConfigPersister, pluginPoint, pixel, telemetry)
        return (downloader.download() as Error).reason
    }

    @Test
    fun whenServerIsUnavailableThenReportTransientRequestFailure() = runTest {
        val service: PrivacyConfigService = mock()
        val unavailable = Response.error<JsonPrivacyConfig>(503, mock())
        whenever(service.privacyConfig()).thenReturn(unavailable)
        val downloader = RealPrivacyConfigDownloader(service, mockPrivacyConfigPersister, pluginPoint, pixel, telemetry)

        assertEquals(Failure.TRANSIENT_REQUEST, (downloader.download() as Error).reason)
    }

    class TestFailingPrivacyConfigService : PrivacyConfigService {
        override suspend fun privacyConfig(): Response<JsonPrivacyConfig> {
            throw Exception()
        }
    }

    class TestEmptyPrivacyConfigService : PrivacyConfigService {
        override suspend fun privacyConfig(): Response<JsonPrivacyConfig> {
            return Response.success(null)
        }
    }

    class TestPrivacyConfigService : PrivacyConfigService {
        override suspend fun privacyConfig(): Response<JsonPrivacyConfig> {
            return Response.success(
                JsonPrivacyConfig(
                    version = 1,
                    readme = "readme",
                    features = mapOf(FEATURE_NAME to JSONObject(FEATURE_JSON)),
                    unprotectedTemporary = unprotectedTemporaryList,
                    experimentalVariants = VARIANT_MANAGER_JSON,
                ),
            )
        }
    }

    companion object {
        private const val FEATURE_NAME = "test"
        private const val FEATURE_JSON = "{\"state\": \"enabled\"}"
        val unprotectedTemporaryList = listOf(FeatureException("example.com", "reason"))
        private val VARIANT_MANAGER_JSON = null
    }
}
