/*
 * Copyright (c) 2022 DuckDuckGo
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
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.impl.auditlog.AuditLogResult
import com.duckduckgo.sync.impl.auditlog.toNoStatusReason
import com.duckduckgo.sync.store.SyncStore
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dev.zacsweers.metro.ContributesBinding
import logcat.LogPriority.INFO
import logcat.LogPriority.VERBOSE
import logcat.logcat
import org.json.JSONObject
import retrofit2.HttpException
import retrofit2.Response
import java.time.Duration
import javax.inject.Inject

interface SyncApi {
    fun createAccount(
        userID: String,
        hashedPassword: String,
        protectedEncryptionKey: String,
        deviceId: String,
        deviceName: String,
        deviceType: String,
        credentialId: String? = null,
        deviceInfo: String? = null,
        keys: List<ProtectedKeyEntry>? = null,
    ): Result<AccountCreatedResponse>

    fun login(
        userID: String,
        hashedPassword: String,
        deviceId: String,
        deviceName: String,
        deviceType: String,
        scope: String? = null,
    ): Result<LoginResponse>

    fun logout(
        token: String,
        deviceId: String,
    ): Result<Logout>

    fun connect(
        token: String,
        deviceId: String,
        publicKey: String,
    ): Result<Boolean>

    fun connectDevice(
        deviceId: String,
    ): Result<String>

    fun getEncryptedMessage(keyId: String): Result<String>

    fun sendEncryptedMessage(
        keyId: String,
        encryptedSecrets: String,
    ): Result<Boolean>

    fun deleteAccount(token: String): Result<Boolean>

    fun getDevices(token: String): Result<DeviceEntries>

    /** Newest page of the audit log, with no cursor. Use [limit] 1 to get only a fresh `after` cursor. */
    fun getAuditLogLatest(
        token: String,
        limit: Int? = null,
    ): AuditLogResult

    /** Entries newer than [cursor], newest first. Empty entries mean nothing new. */
    fun getAuditLogAfter(
        token: String,
        cursor: String,
    ): AuditLogResult

    /** Entries older than [cursor], newest first. */
    fun getAuditLogBefore(
        token: String,
        cursor: String,
        limit: Int? = null,
    ): AuditLogResult

    /**
     * Update this device's `name`, `type` and `info`.
     *
     * A null [deviceInfo] is omitted from the request, which makes the server **clear** this device's stored `info` — the intended
     * behaviour for a legacy-only rename, so nobody reads a name we've stopped keeping up to date.
     *
     * Returns the server's post-update device list.
     */
    fun patchThisDevice(
        token: String,
        encryptedName: String,
        encryptedType: String,
        deviceInfo: String?,
    ): Result<PatchDevicesResponse>

    fun getBookmarks(
        token: String,
        since: String,
    ): Result<JSONObject>

    fun getCredentials(
        token: String,
        since: String,
    ): Result<JSONObject>

    fun getSettings(
        token: String,
        since: String,
    ): Result<JSONObject>

    fun deleteAiChats(
        token: String,
        until: String,
    ): Result<Unit>

    fun patchData(
        token: String,
        updates: JSONObject,
    ): Result<JSONObject>

    fun patchChats(
        token: String,
        body: okhttp3.RequestBody,
        since: String? = null,
    ): Result<JSONObject>

    /**
     * Obtain a new "scoped token" for the sync service
     * A scoped token has a reduced range of capabilities, restricted to only the given scope
     */
    fun rescopeToken(
        token: String,
        scope: String,
    ): Result<String>

    /** List this account's protected keys across all purposes. */
    fun getProtectedKeys(token: String): Result<List<ProtectedKeyEntry>>

    /** First-writer-wins registration of a purpose-scoped protected key.
     * If a key already exists the caller must discard its own mint and adopt the server's. If coming from the server, it could be either:
     *   - the one in [SetKeysIfAbsentResult.Existing],
     *   - or, for [SetKeysIfAbsentResult.ExistsFetchRequired], fetched via [getProtectedKeys]. */
    fun setKeysIfAbsent(
        token: String,
        purpose: String,
        keys: List<ProtectedKeyEntry>,
    ): Result<SetKeysIfAbsentResult>

    fun getAccessCredentials(token: String): Result<List<AccessCredentialEntry>>

    fun createAccessCredential(
        token: String,
        credentialId: String,
        request: CreateAccessCredentialRequest,
    ): Result<Boolean>

    /**
     * Open a relay channel for the v2 pairing flow. [channelSecret] claims the channel and authorizes every later
     * call on it, or null to claim it unauthenticated. Returns Error(code=409) on UUID collision.
     */
    fun createExchangeChannel(
        channelId: String,
        channelSecret: String?,
    ): Result<Unit>

    /**
     * Send a batch of encrypted envelopes to [channelId]. [channelSecret] authorizes the call, or null when the
     * channel is unauthenticated. Writing to a peer's channel carries our own secret, never the peer's.
     */
    fun sendExchangeMessages(
        channelId: String,
        channelSecret: String?,
        envelopes: List<ExchangeEnvelope>,
    ): Result<Unit>

    /**
     * Poll [channelId] for messages with seq > [after]. [channelSecret] authorizes the call, or null when the
     * channel is unauthenticated. Returns Error(code=404) if channel is gone.
     */
    fun pollExchangeMessages(
        channelId: String,
        channelSecret: String?,
        after: Int,
    ): Result<List<ExchangeMessageEntry>>

    /**
     * Best-effort DELETE of our own channel, discarding relay state. [channelSecret] authorizes the call, or null
     * when the channel is unauthenticated.
     */
    fun deleteExchangeChannel(
        channelId: String,
        channelSecret: String?,
    ): Result<Unit>
}

/**
 * Turn a failed response into a [Result.Error] for endpoints whose error body we don't parse,
 * distinguishing "the server said something we don't understand" from "the server said nothing".
 * Reading the body consumes the stream, so it happens exactly once here.
 */
internal fun Response<*>.toUnparsedError(): Result.Error {
    val hasErrorBody = runCatching { !errorBody()?.string().isNullOrEmpty() }.getOrDefault(false)
    return if (hasErrorBody) {
        Result.Error(code = code(), reason = "unexpected status code")
    } else {
        Result.Error(code = code(), reason = "empty response")
    }
}

sealed class SetKeysIfAbsentResult {
    /** Our posted keys won (server returned 201). */
    data object Created : SetKeysIfAbsentResult()

    /** A key already existed and the server returned it */
    data class Existing(val kid: String, val publicKey: RsaJwk?) : SetKeysIfAbsentResult()

    /** A key already existed but wasn't returned (409, or a 200 with no body); the caller must fetch and adopt it. */
    data object ExistsFetchRequired : SetKeysIfAbsentResult()
}

@ContributesBinding(AppScope::class)
class SyncServiceRemote @Inject constructor(
    private val syncService: SyncService,
    private val syncStore: SyncStore,
    private val setKeysIfAbsentCall: SetKeysIfAbsentCall,
    private val currentTimeProvider: CurrentTimeProvider,
) : SyncApi {
    override fun createAccount(
        userID: String,
        hashedPassword: String,
        protectedEncryptionKey: String,
        deviceId: String,
        deviceName: String,
        deviceType: String,
        credentialId: String?,
        deviceInfo: String?,
        keys: List<ProtectedKeyEntry>?,
    ): Result<AccountCreatedResponse> {
        val response = runCatching {
            val call = syncService.signup(
                Signup(
                    userId = userID,
                    hashedPassword = hashedPassword,
                    protectedEncryptionKey = protectedEncryptionKey,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    deviceType = deviceType,
                    credentialId = credentialId,
                    deviceInfo = deviceInfo,
                    keys = keys,
                ),
            )
            call.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val token = response.body()?.token.takeUnless { it.isNullOrEmpty() }
                ?: return@onSuccess Result.Error(reason = "CreateAccount: Token not found in Body")
            val userId = response.body()?.userId.takeUnless { it.isNullOrEmpty() }
                ?: return@onSuccess Result.Error(reason = "CreateAccount: userId missing in Body")
            Result.Success(
                AccountCreatedResponse(
                    token = token,
                    userId = userId,
                ),
            )
        }
    }

    override fun logout(
        token: String,
        deviceId: String,
    ): Result<Logout> {
        val response = runCatching {
            val logoutCall = syncService.logout("Bearer $token", Logout(deviceId))
            logoutCall.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val deviceIdResponse =
                response.body()?.deviceId.takeUnless { it.isNullOrEmpty() } ?: return@onSuccess Result.Error(reason = "Logout: empty body")
            Result.Success(Logout(deviceIdResponse))
        }
    }

    override fun getDevices(token: String): Result<DeviceEntries> {
        val response = runCatching {
            val logoutCall = syncService.getDevices("Bearer $token")
            logoutCall.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val devices = response.body()?.devices ?: return@onSuccess Result.Error(reason = "getDevices: empty body")
            Result.Success(devices)
        }
    }

    override fun getAuditLogLatest(
        token: String,
        limit: Int?,
    ): AuditLogResult = fetchAuditLog(token, after = null, before = null, limit = limit)

    override fun getAuditLogAfter(
        token: String,
        cursor: String,
    ): AuditLogResult = fetchAuditLog(token, after = cursor, before = null, limit = null)

    override fun getAuditLogBefore(
        token: String,
        cursor: String,
        limit: Int?,
    ): AuditLogResult = fetchAuditLog(token, after = null, before = cursor, limit = limit)

    private fun fetchAuditLog(
        token: String,
        after: String?,
        before: String?,
        limit: Int?,
    ): AuditLogResult {
        val startedAt = currentTimeProvider.elapsedRealtime()
        val response = runCatching {
            syncService.getAuditLog(token.asBearerToken(), after = after, before = before, limit = limit).execute()
        }.getOrElse { throwable ->
            logcat(INFO) { "Sync-AuditLog: request failed ${throwable.javaClass.simpleName}" }
            val elapsed = Duration.ofMillis(currentTimeProvider.elapsedRealtime() - startedAt)
            return AuditLogResult.RequestFailed(throwable.toNoStatusReason(), elapsed)
        }

        if (response.isSuccessful) {
            val page: AuditLogPage? = response.body()?.auditLog
            return page?.let { AuditLogResult.Success(it) } ?: AuditLogResult.ServerError(statusCode = response.code())
        }

        runCatching { response.errorBody()?.close() }
        val code = response.code()
        logcat(INFO) { "Sync-AuditLog: request failed with status $code" }
        return when (code) {
            API_CODE.TOO_MANY_REQUESTS_1.code, API_CODE.TOO_MANY_REQUESTS_2.code -> AuditLogResult.RateLimited(code)
            API_CODE.VALIDATION_ERROR.code -> AuditLogResult.InvalidCursor
            API_CODE.INVALID_LOGIN_CREDENTIALS.code, HTTP_FORBIDDEN -> {
                Result.Error(code = code).removeKeysIfInvalid(response.requestAuthToken())
                AuditLogResult.AuthError(code)
            }
            else -> AuditLogResult.ServerError(code)
        }
    }

    override fun patchThisDevice(
        token: String,
        encryptedName: String,
        encryptedType: String,
        deviceInfo: String?,
    ): Result<PatchDevicesResponse> {
        val deviceId = syncStore.deviceId.takeUnless { it.isNullOrEmpty() }
            ?: return Result.Error(reason = "PatchDevices: no device id")

        val response = runCatching {
            val update = DeviceUpdate(id = deviceId, name = encryptedName, type = encryptedType, info = deviceInfo)
            syncService.patchDevices("Bearer $token", PatchDevicesRequest(listOf(update))).execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val body = response.body() ?: return@onSuccess Result.Error(reason = "PatchDevices: empty body")
            logcat(INFO) { "Sync-UnifiedDevices: patchDevices ok — ${body.devicesV2.size} devices_v2 returned" }
            Result.Success(body)
        }
    }

    override fun connect(
        token: String,
        deviceId: String,
        publicKey: String,
    ): Result<Boolean> {
        val response = runCatching {
            val logoutCall = syncService.connect("Bearer $token", Connect(deviceId = deviceId, encryptedRecoveryKey = publicKey))
            logoutCall.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            Result.Success(true)
        }
    }

    override fun connectDevice(deviceId: String): Result<String> {
        val response = runCatching {
            val logoutCall = syncService.connectDevice(deviceId)
            logoutCall.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val sealed = response.body()?.encryptedRecoveryKey.takeUnless { it.isNullOrEmpty() }
                ?: return@onSuccess Result.Error(reason = "ConnectDevice: empty body")
            Result.Success(sealed)
        }
    }

    override fun getEncryptedMessage(keyId: String): Result<String> {
        logcat(VERBOSE) { "Sync-exchange: Looking for exchange for keyId: $keyId" }
        val response = runCatching {
            val request = syncService.getEncryptedMessage(keyId)
            request.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val sealed = response.body()?.encryptedMessage.takeUnless { it.isNullOrEmpty() }
                ?: return@onSuccess Result.Error(reason = "InvitationFlow: empty body")
            Result.Success(sealed)
        }
    }

    override fun sendEncryptedMessage(
        keyId: String,
        encryptedSecrets: String,
    ): Result<Boolean> {
        val response = runCatching {
            val shareRecoveryKeyRequest = EncryptedMessage(
                keyId = keyId,
                encryptedMessage = encryptedSecrets,
            )
            val sendSecretCall = syncService.sendEncryptedMessage(shareRecoveryKeyRequest)
            sendSecretCall.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            Result.Success(true)
        }
    }

    override fun deleteAccount(token: String): Result<Boolean> {
        val response = runCatching {
            val deleteAccountCall = syncService.deleteAccount("Bearer $token")
            deleteAccountCall.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            Result.Success(true)
        }
    }

    override fun login(
        userID: String,
        hashedPassword: String,
        deviceId: String,
        deviceName: String,
        deviceType: String,
        scope: String?,
    ): Result<LoginResponse> {
        val response = runCatching {
            val call = syncService.login(
                Login(
                    userId = userID,
                    hashedPassword = hashedPassword,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    deviceType = deviceType,
                    scope = scope,
                ),
            )
            call.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.toString())
        }

        return onSuccess(response) {
            val body = response.body() ?: return@onSuccess Result.Error(reason = "Login: empty body")
            val token = body.token.takeUnless { it.isEmpty() } ?: return@onSuccess Result.Error(reason = "Login: empty token in Body")
            // PEK is absent on 3party logins (server omits the field). Callers downstream are
            // responsible for null-checking before use on the ddg path.
            val protectedEncryptionKey = body.protected_encryption_key?.takeUnless { it.isEmpty() }

            Result.Success(
                LoginResponse(
                    token = token,
                    protected_encryption_key = protectedEncryptionKey,
                    devices = body.devices,
                    accessCredentials = body.accessCredentials,
                    keys = body.keys,
                ),
            )
        }
    }

    override fun getBookmarks(
        token: String,
        since: String,
    ): Result<JSONObject> {
        logcat(INFO) { "Sync-service: get bookmarks since servertime $since" }
        val response = runCatching {
            val patchCall = if (since.isNotEmpty()) {
                syncService.bookmarksSince("Bearer $token", since)
            } else {
                syncService.bookmarks("Bearer $token")
            }
            patchCall.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val data = response.body() ?: return@onSuccess Result.Error(reason = "GetBookmarks: empty body")
            Result.Success(data)
        }
    }

    override fun getCredentials(
        token: String,
        since: String,
    ): Result<JSONObject> {
        logcat(INFO) { "Sync-service: get credentials since servertime $since" }
        val response = runCatching {
            val patchCall = if (since.isNotEmpty()) {
                syncService.credentialsSince("Bearer $token", since)
            } else {
                syncService.credentials("Bearer $token")
            }
            patchCall.execute()
        }.getOrElse { throwable ->
            logcat(INFO) { "Sync-service: patch response: ${throwable.localizedMessage}" }
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            logcat(INFO) { "Sync-service: get credentials response: $it" }
            val data = response.body() ?: return@onSuccess Result.Error(reason = "GetCredentials: empty body")
            Result.Success(data)
        }
    }

    override fun getSettings(
        token: String,
        since: String,
    ): Result<JSONObject> {
        logcat(INFO) { "Sync-settings: get settings since servertime $since" }
        val response = runCatching {
            val patchCall = if (since.isNotEmpty()) {
                syncService.settingsSince("Bearer $token", since)
            } else {
                syncService.settings("Bearer $token")
            }
            patchCall.execute()
        }.getOrElse { throwable ->
            logcat(INFO) { "Sync-service: patch response: ${throwable.localizedMessage}" }
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            logcat(INFO) { "Sync-service: get settings response: $it" }
            val data = response.body() ?: return@onSuccess Result.Error(reason = "GetSettings: empty body")
            Result.Success(data)
        }
    }

    override fun deleteAiChats(
        token: String,
        until: String,
    ): Result<Unit> {
        val response = runCatching {
            val deleteCall = syncService.deleteAiChats("Bearer $token", until)
            deleteCall.execute()
        }.getOrElse { throwable ->
            logcat(INFO) { "Sync-service: error ${throwable.localizedMessage}" }
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            Result.Success(Unit)
        }
    }

    override fun patchData(
        token: String,
        updates: JSONObject,
    ): Result<JSONObject> {
        logcat(INFO) { "Sync-service: patchData request" }

        val response = runCatching {
            val patchCall = syncService.patchData("Bearer $token", updates)
            patchCall.execute()
        }.getOrElse { throwable ->
            logcat(INFO) { "Sync-service: patchData error ${throwable.localizedMessage}" }
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            logcat(INFO) { "Sync-service: patchData response: $it" }
            val data = response.body() ?: return@onSuccess Result.Error(reason = "PatchData: empty Body")
            Result.Success(data)
        }
    }

    override fun patchChats(
        token: String,
        body: okhttp3.RequestBody,
        since: String?,
    ): Result<JSONObject> {
        logcat(INFO) { "Sync-service: patchChats request" }

        val response = runCatching {
            val patchCall = syncService.patchChats("Bearer $token", body, since)
            patchCall.execute()
        }.getOrElse { throwable ->
            logcat(INFO) { "Sync-service: patchChats error ${throwable.localizedMessage}" }
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            logcat(INFO) { "Sync-service: patchChats response: $it" }
            val data = response.body() ?: return@onSuccess Result.Error(reason = "PatchChats: empty Body")
            Result.Success(data)
        }
    }

    override fun rescopeToken(
        token: String,
        scope: String,
    ): Result<String> {
        return runCatching {
            val rescopeCall = syncService.rescopeToken("Bearer $token", TokenRescopeRequest(scope))
            val response = rescopeCall.execute()

            if (response.isSuccessful) {
                val newToken = response.body()?.token.takeUnless { it.isNullOrEmpty() }
                    ?: return Result.Error(reason = "empty response")
                Result.Success(newToken)
            } else {
                mapRescopeTokenError(response)
            }
        }.getOrElse { throwable ->
            logcat(INFO) { "Sync-service: rescope token error ${throwable.localizedMessage}" }
            val error = if (throwable is HttpException) {
                Result.Error(code = throwable.code(), reason = "unexpected status code")
            } else {
                Result.Error(reason = "internal error")
            }
            error.removeKeysIfInvalid(token)
            error
        }
    }

    private fun mapRescopeTokenError(response: Response<TokenRescopeResponse?>): Result<String> {
        val error = response.toUnparsedError()
        error.removeKeysIfInvalidForExchangeChannel(response)
        return error
    }

    private fun <T, R> onSuccess(
        response: Response<T?>,
        onSuccess: (T?) -> Result<R>,
    ): Result<R> {
        runCatching {
            if (response.isSuccessful) {
                return onSuccess(response.body())
            } else {
                val error = response.errorBody()?.let { errorBody ->
                    val error = Adapters.errorResponseAdapter.fromJson(errorBody.string())
                        ?: ErrorResponse(error = "Can't parse Error body")
                    val code = if (error.code == -1) response.code() else error.code
                    Result.Error(code, error.error)
                } ?: Result.Error(code = response.code(), reason = response.message().toString())
                error.removeKeysIfInvalidForExchangeChannel(response)
                return error
            }
        }.getOrElse {
            val result = Result.Error(response.code(), reason = response.message())
            result.removeKeysIfInvalidForExchangeChannel(response)
            return result
        }
    }

    override fun getProtectedKeys(token: String): Result<List<ProtectedKeyEntry>> {
        val response = runCatching {
            val call = syncService.getProtectedKeys("Bearer $token")
            call.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val keys = response.body()?.keys ?: emptyList()
            Result.Success(keys)
        }
    }

    override fun setKeysIfAbsent(
        token: String,
        purpose: String,
        keys: List<ProtectedKeyEntry>,
    ): Result<SetKeysIfAbsentResult> {
        val result = setKeysIfAbsentCall.execute(token, purpose, keys)
        if (result is Result.Error) result.removeKeysIfInvalid(token)
        return result
    }

    override fun getAccessCredentials(token: String): Result<List<AccessCredentialEntry>> {
        val response = runCatching {
            val call = syncService.getAccessCredentials("Bearer $token")
            call.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            val credentials = response.body()?.accessCredentials
                ?: return@onSuccess Result.Error(reason = "GetAccessCredentials: empty body")
            Result.Success(credentials)
        }
    }

    override fun createAccessCredential(
        token: String,
        credentialId: String,
        request: CreateAccessCredentialRequest,
    ): Result<Boolean> {
        val response = runCatching {
            logcat { "Sync-ScopedToken: createAccessCredential for credentialId=$credentialId" }
            val call = syncService.createAccessCredential("Bearer $token", credentialId, request)
            call.execute()
        }.getOrElse { throwable ->
            return Result.Error(reason = throwable.message.toString())
        }

        return onSuccess(response) {
            Result.Success(true)
        }
    }

    override fun createExchangeChannel(
        channelId: String,
        channelSecret: String?,
    ): Result<Unit> {
        val response = runCatching {
            syncService.createExchangeChannel(
                authorization = channelSecret?.asBearerToken(),
                channelId = channelId,
                body = ExchangeChannelCreateRequest(),
            ).execute()
        }.getOrElse { throwable -> return Result.Error(reason = throwable.message.toString()) }
        return onSuccess(response) { Result.Success(Unit) }
    }

    override fun sendExchangeMessages(
        channelId: String,
        channelSecret: String?,
        envelopes: List<ExchangeEnvelope>,
    ): Result<Unit> {
        val response = runCatching {
            syncService.postExchangeMessages(
                authorization = channelSecret?.asBearerToken(),
                channelId = channelId,
                body = ExchangeMessagesRequest(envelopes),
            ).execute()
        }.getOrElse { throwable -> return Result.Error(reason = throwable.message.toString()) }
        return onSuccess(response) { Result.Success(Unit) }
    }

    override fun pollExchangeMessages(
        channelId: String,
        channelSecret: String?,
        after: Int,
    ): Result<List<ExchangeMessageEntry>> {
        val response = runCatching {
            syncService.pollExchangeMessages(
                authorization = channelSecret?.asBearerToken(),
                channelId = channelId,
                after = after,
            ).execute()
        }.getOrElse { throwable -> return Result.Error(reason = throwable.message.toString()) }
        return onSuccess(response) {
            val messages = response.body()?.messages ?: emptyList()
            Result.Success(messages)
        }
    }

    override fun deleteExchangeChannel(
        channelId: String,
        channelSecret: String?,
    ): Result<Unit> {
        val response = runCatching {
            syncService.deleteExchangeChannel(
                authorization = channelSecret?.asBearerToken(),
                channelId = channelId,
            ).execute()
        }.getOrElse { throwable -> return Result.Error(reason = throwable.message.toString()) }
        return onSuccess(response) { Result.Success(Unit) }
    }

    private fun Result.Error.removeKeysIfInvalidForExchangeChannel(response: Response<*>) {
        // These endpoints never authenticate the sync account, so a 401 from one carries no
        // information about account validity. Regardless of whether we presented a channel secret.
        if (response.isExchangeChannelRequest()) return
        removeKeysIfInvalid(response.requestAuthToken())
    }

    private fun Result.Error.removeKeysIfInvalid(requestToken: String?) {
        if (code != API_CODE.INVALID_LOGIN_CREDENTIALS.code) return

        // A 401 for a token that has since been rotated is stale and must not sign the device out:
        // renaming a device re-logs in (issuing a fresh token), so a concurrent request that raced the
        // token swap can 401 on the old token while the account is still valid. Only wipe local state
        // when the token that failed is still the current one (or unknown, preserving prior behavior).
        val tokenStillCurrent = requestToken == null || requestToken == syncStore.token
        if (!tokenStillCurrent) return

        syncStore.clearAll()
    }

    private fun Response<*>.requestAuthToken(): String? {
        return raw().request.header("Authorization")?.removePrefix("Bearer ")
    }

    private fun Response<*>.isExchangeChannelRequest(): Boolean =
        raw().request.url.encodedPath.startsWith(SyncService.EXCHANGE_CHANNEL_PATH_PREFIX)

    private fun String.asBearerToken(): String {
        return "Bearer $this"
    }

    private companion object {
        const val HTTP_FORBIDDEN = 403
    }

    private class Adapters {
        companion object {
            private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
            val errorResponseAdapter: JsonAdapter<ErrorResponse> =
                moshi.adapter(ErrorResponse::class.java).lenient()
        }
    }
}
