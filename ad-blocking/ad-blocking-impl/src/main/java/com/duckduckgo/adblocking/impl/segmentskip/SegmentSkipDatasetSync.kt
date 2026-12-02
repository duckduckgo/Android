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

package com.duckduckgo.adblocking.impl.segmentskip

import com.duckduckgo.adblocking.impl.AdBlockingPixelNames
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import retrofit2.await
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@SingleIn(AppScope::class)
class SegmentSkipDatasetSync @Inject constructor(
    private val service: SegmentSkipDatasetService,
    private val binary: SegmentSkipBinaryStore,
    private val segmentsProvider: SegmentSkipSegmentsProvider,
    private val pixel: Pixel,
) {
    internal suspend fun sync(verifyOwner: suspend () -> Unit = {}, publishIfOwned: suspend (() -> Unit) -> Unit = { it() }) {
        val latest = try {
            requireNotNull(service.revision().revision).also { require(it in 0..0xffffffffL) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fire(AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_FETCH_ERROR_DAILY, AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_FETCH_ERROR_COUNT)
            throw e
        }
        var current = binary.revision()
        while (current < latest) {
            try {
                download(current, current, verifyOwner, publishIfOwned)
            } catch (e: InvalidSegmentSkipFile) {
                if (current == 0L) throw e
                download(0L, current, verifyOwner, publishIfOwned, requireFull = true)
            }
            current = binary.revision()
        }
        currentCoroutineContext().ensureActive()
    }

    private suspend fun download(
        revision: Long,
        expected: Long,
        verifyOwner: suspend () -> Unit,
        publishIfOwned: suspend (() -> Unit) -> Unit,
        requireFull: Boolean = false,
    ) = coroutineScope {
        verifyOwner()
        val call = try {
            service.binaryHashPrefixes(revision)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            fire(AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_FETCH_ERROR_DAILY, AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_FETCH_ERROR_COUNT)
            throw e
        }
        val completed = AtomicBoolean(false)
        val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (!completed.get()) call.cancel()
            }
        }
        try {
            val response = try {
                call.await()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                fire(AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_FETCH_ERROR_DAILY, AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_FETCH_ERROR_COUNT)
                throw e
            }
            response.use {
                try {
                    binary.apply(expected, NetworkStream(it.byteStream()), requireFull, publishIfOwned) {
                        segmentsProvider.clearCache()
                        completed.set(true)
                        fire(AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_UPDATED_DAILY, AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_UPDATED_COUNT)
                    }
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    when (e) {
                        is NetworkReadException -> fire(
                            AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_FETCH_ERROR_DAILY,
                            AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_FETCH_ERROR_COUNT,
                        )
                        is InvalidSegmentSkipFile, is UnsupportedSegmentSkipFormat -> fire(
                            AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_VALIDATION_ERROR_DAILY,
                            AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_VALIDATION_ERROR_COUNT,
                            mapOf(
                                "reason" to if (e is InvalidSegmentSkipFile) {
                                    e.reason.pixelValue
                                } else {
                                    SegmentSkipValidationReason.DECODE_ERROR.pixelValue
                                },
                            ),
                        )
                        else -> fire(
                            AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_UPDATE_ERROR_DAILY,
                            AdBlockingPixelNames.SEGMENT_SKIP_PREFIXES_UPDATE_ERROR_COUNT,
                        )
                    }
                    throw e
                }
            }
            completed.set(true)
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            canceller.cancel()
        }
    }
    private fun fire(daily: AdBlockingPixelNames, count: AdBlockingPixelNames, parameters: Map<String, String> = emptyMap()) {
        pixel.enqueueFire(daily, parameters = parameters, type = Pixel.PixelType.Daily())
        pixel.enqueueFire(count, parameters = parameters)
    }

    private class NetworkReadException(cause: IOException) : IOException(cause)

    private class NetworkStream(input: InputStream) : FilterInputStream(input) {
        override fun read(): Int = try { super.read() } catch (e: IOException) { throw NetworkReadException(e) }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            try { super.read(buffer, offset, length) } catch (e: IOException) { throw NetworkReadException(e) }
    }
}
