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

package com.duckduckgo.sync.impl

import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.sync.impl.SyncService.Companion.SYNC_PROD_ENVIRONMENT_URL
import com.duckduckgo.sync.impl.auditlog.AuditLogNoStatusReason
import com.duckduckgo.sync.impl.auditlog.AuditLogResult
import com.duckduckgo.sync.store.SyncStore
import com.squareup.moshi.JsonDataException
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.internal.http2.ErrorCode
import okhttp3.internal.http2.StreamResetException
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Call
import retrofit2.Response
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Duration
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

class SyncServiceRemoteAuditLogTest {

    private val syncService: SyncService = mock()
    private val syncStore: SyncStore = mock()
    private val call: Call<AuditLogResponse> = mock()
    private val currentTimeProvider: CurrentTimeProvider = mock()
    private val syncRemote = SyncServiceRemote(syncService, syncStore, mock(), currentTimeProvider)

    @Before
    fun setup() {
        whenever(syncStore.token).thenReturn(TOKEN)
        whenever(syncService.getAuditLog(any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(call)
    }

    @Test
    fun whenGetLatestThenNoCursorSentAndLimitPassedThrough() {
        whenever(call.execute()).thenReturn(Response.success(AuditLogResponse(PAGE)))

        syncRemote.getAuditLogLatest(TOKEN, limit = 1)

        verify(syncService).getAuditLog("Bearer $TOKEN", after = null, before = null, limit = 1)
    }

    @Test
    fun whenGetLatestWithoutLimitThenNoLimitSent() {
        whenever(call.execute()).thenReturn(Response.success(AuditLogResponse(PAGE)))

        syncRemote.getAuditLogLatest(TOKEN)

        verify(syncService).getAuditLog("Bearer $TOKEN", after = null, before = null, limit = null)
    }

    @Test
    fun whenGetAfterThenOnlyAfterCursorSent() {
        whenever(call.execute()).thenReturn(Response.success(AuditLogResponse(PAGE)))

        syncRemote.getAuditLogAfter(TOKEN, cursor = "after-cursor")

        verify(syncService).getAuditLog("Bearer $TOKEN", after = "after-cursor", before = null, limit = null)
    }

    @Test
    fun whenGetBeforeThenOnlyBeforeCursorSent() {
        whenever(call.execute()).thenReturn(Response.success(AuditLogResponse(PAGE)))

        syncRemote.getAuditLogBefore(TOKEN, cursor = "before-cursor")

        verify(syncService).getAuditLog("Bearer $TOKEN", after = null, before = "before-cursor", limit = null)
    }

    @Test
    fun whenGetBeforeWithLimitThenLimitSent() {
        whenever(call.execute()).thenReturn(Response.success(AuditLogResponse(PAGE)))

        syncRemote.getAuditLogBefore(TOKEN, cursor = "before-cursor", limit = 5)

        verify(syncService).getAuditLog("Bearer $TOKEN", after = null, before = "before-cursor", limit = 5)
    }

    @Test
    fun whenRequestSucceedsThenReturnPage() {
        whenever(call.execute()).thenReturn(Response.success(AuditLogResponse(PAGE)))

        val result = syncRemote.getAuditLogAfter(TOKEN, cursor = "after-cursor")

        assertEquals(AuditLogResult.Success(PAGE), result)
    }

    @Test
    fun whenSuccessHasNoBodyThenReturnServerError() {
        whenever(call.execute()).thenReturn(Response.success(null))

        val result = syncRemote.getAuditLogLatest(TOKEN)

        assertEquals(AuditLogResult.ServerError(statusCode = 200), result)
    }

    @Test
    fun whenStatus418WithEmptyBodyThenReturnRateLimited() {
        whenever(call.execute()).thenReturn(errorResponse(418, body = ""))

        val result = syncRemote.getAuditLogAfter(TOKEN, cursor = "after-cursor")

        assertEquals(AuditLogResult.RateLimited(statusCode = 418), result)
    }

    @Test
    fun whenStatus429ThenReturnRateLimited() {
        whenever(call.execute()).thenReturn(errorResponse(429))

        val result = syncRemote.getAuditLogAfter(TOKEN, cursor = "after-cursor")

        assertEquals(AuditLogResult.RateLimited(statusCode = 429), result)
    }

    @Test
    fun whenStatus400InvalidCursorThenReturnInvalidCursor() {
        whenever(call.execute()).thenReturn(errorResponse(400, body = """{"code":400,"error":"invalid_cursor"}"""))

        val result = syncRemote.getAuditLogAfter(TOKEN, cursor = "after-cursor")

        assertEquals(AuditLogResult.InvalidCursor, result)
    }

    @Test
    fun whenStatus400BadRequestThenReturnInvalidCursor() {
        whenever(call.execute()).thenReturn(errorResponse(400, body = """{"code":400,"error":"bad_request"}"""))

        val result = syncRemote.getAuditLogBefore(TOKEN, cursor = "before-cursor")

        assertEquals(AuditLogResult.InvalidCursor, result)
    }

    @Test
    fun whenStatus401ThenReturnAuthErrorAndClearStore() {
        whenever(call.execute()).thenReturn(errorResponse(401))

        val result = syncRemote.getAuditLogLatest(TOKEN)

        assertEquals(AuditLogResult.AuthError(statusCode = 401), result)
        verify(syncStore).clearAll()
    }

    @Test
    fun whenStatus401ForRotatedTokenThenReturnAuthErrorAndDoNotClearStore() {
        whenever(syncStore.token).thenReturn("rotated-token")
        whenever(call.execute()).thenReturn(errorResponse(401))

        val result = syncRemote.getAuditLogLatest(TOKEN)

        assertEquals(AuditLogResult.AuthError(statusCode = 401), result)
        verify(syncStore, never()).clearAll()
    }

    @Test
    fun whenStatus403ThenReturnAuthErrorAndDoNotClearStore() {
        whenever(call.execute()).thenReturn(errorResponse(403))

        val result = syncRemote.getAuditLogLatest(TOKEN)

        assertEquals(AuditLogResult.AuthError(statusCode = 403), result)
        verify(syncStore, never()).clearAll()
    }

    @Test
    fun whenStatus5xxThenReturnServerError() {
        whenever(call.execute()).thenReturn(errorResponse(503))

        val result = syncRemote.getAuditLogAfter(TOKEN, cursor = "after-cursor")

        assertEquals(AuditLogResult.ServerError(statusCode = 503), result)
    }

    @Test
    fun whenRequestThrowsThenReasonMatchesTheException() {
        val expected = listOf(
            SocketTimeoutException("Read timed out") to AuditLogNoStatusReason.TIMEOUT,
            InterruptedIOException("timeout") to AuditLogNoStatusReason.TIMEOUT,
            UnknownHostException("Unable to resolve host") to AuditLogNoStatusReason.DNS,
            ConnectException("Failed to connect") to AuditLogNoStatusReason.CONNECT,
            NoRouteToHostException("No route to host") to AuditLogNoStatusReason.CONNECT,
            SSLHandshakeException("Trust anchor not found") to AuditLogNoStatusReason.TLS,
            SSLException("Connection closed by peer") to AuditLogNoStatusReason.TLS,
            SocketException("Connection reset") to AuditLogNoStatusReason.CONNECTION_LOST,
            EOFException("unexpected end of stream") to AuditLogNoStatusReason.CONNECTION_LOST,
            StreamResetException(ErrorCode.PROTOCOL_ERROR) to AuditLogNoStatusReason.CONNECTION_LOST,
            IOException("other") to AuditLogNoStatusReason.OTHER_IO,
            IllegalStateException("bad body") to AuditLogNoStatusReason.UNEXPECTED,
            JsonDataException("unexpected entry shape") to AuditLogNoStatusReason.UNEXPECTED,
        )

        expected.forEach { (exception, reason) ->
            doThrow(exception).whenever(call).execute()

            val result = syncRemote.getAuditLogAfter(TOKEN, cursor = "after-cursor")

            assertEquals("for ${exception.javaClass.simpleName}", reason, (result as AuditLogResult.RequestFailed).reason)
        }
    }

    @Test
    fun whenRequestThrowsThenElapsedRunsFromRequestStartToFailure() {
        whenever(currentTimeProvider.elapsedRealtime()).thenReturn(1_000L, 76_000L)
        whenever(call.execute()).thenThrow(SocketTimeoutException("timeout"))

        val result = syncRemote.getAuditLogAfter(TOKEN, cursor = "after-cursor")

        assertEquals(AuditLogResult.RequestFailed(AuditLogNoStatusReason.TIMEOUT, Duration.ofSeconds(75)), result)
    }

    private fun errorResponse(
        code: Int,
        body: String = """{"code":$code,"error":"error"}""",
    ): Response<AuditLogResponse> {
        val request = Request.Builder()
            .url("$SYNC_PROD_ENVIRONMENT_URL/sync/account/audit-log")
            .header("Authorization", "Bearer $TOKEN")
            .build()
        val raw = okhttp3.Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("error")
            .build()
        return Response.error(body.toResponseBody("application/json".toMediaTypeOrNull()), raw)
    }

    private companion object {
        const val TOKEN = "token"
        val PAGE = AuditLogPage(
            entries = listOf(AuditLogEntry(id = "entry-1", rawVersion = "1", payload = "jwe")),
            after = "next-after",
            before = "next-before",
        )
    }
}
