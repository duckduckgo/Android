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

import android.util.Base64
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.impl.AccountErrorCodes.ALREADY_SIGNED_IN
import com.duckduckgo.sync.impl.AccountErrorCodes.GENERIC_ERROR
import com.duckduckgo.sync.impl.AccountErrorCodes.NEGOTIATION_ABORTED
import com.duckduckgo.sync.impl.AccountErrorCodes.NO_RECOVERY_CODE
import com.duckduckgo.sync.impl.AccountErrorCodes.PAIRING_CANCELLED
import com.duckduckgo.sync.impl.AccountErrorCodes.PAIRING_FAILED
import com.duckduckgo.sync.impl.AccountErrorCodes.PAIRING_REJECTED
import com.duckduckgo.sync.impl.AccountErrorCodes.PAIRING_SESSION_NOT_READY
import com.duckduckgo.sync.impl.AccountErrorCodes.PAIRING_UNAVAILABLE
import com.duckduckgo.sync.impl.AccountErrorCodes.PEER_RECOVERY_CODE_UNAVAILABLE
import com.duckduckgo.sync.impl.AccountErrorCodes.RECOVERY_CODE_PREPARATION_FAILED
import com.duckduckgo.sync.impl.AccountErrorCodes.RELAY_CHANNEL_UNAVAILABLE
import com.duckduckgo.sync.impl.AccountErrorCodes.SESSION_TIMEOUT
import com.duckduckgo.sync.impl.AccountErrorCodes.UNEXPECTED_EVENT
import com.duckduckgo.sync.impl.AccountErrorCodes.UNEXPECTED_SECOND_HELLO
import com.duckduckgo.sync.impl.AccountErrorCodes.UNSUPPORTED_CREDENTIAL_TYPE
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2CodeParseResult
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2Event
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2Message
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2QrCode
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2Runner
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2State
import com.duckduckgo.sync.impl.exchange.v2.LocalTrigger
import com.duckduckgo.sync.impl.exchange.v2.SessionErrorKind
import com.duckduckgo.sync.impl.pixels.SyncPixels.PeerKind
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupCancellationReason
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupPath
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupRole
import com.duckduckgo.sync.impl.wideevents.SyncSetupPairingObserver
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import com.squareup.moshi.Moshi
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.transformWhile
import logcat.logcat
import org.json.JSONObject
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealSyncCodeDispatcher @Inject constructor(
    private val syncAccountRepository: SyncAccountRepository,
    private val qrCode: ExchangeV2QrCode,
    private val runner: ExchangeV2Runner,
    private val setupEvent: SyncSetupWideEvent,
) : SyncCodeDispatcher {

    override fun confirmJoiner() {
        logcat { "$TAG: user confirmed Joiner side" }
        runner.localTrigger(LocalTrigger.UserConfirmedJoiner)
    }

    override fun denyJoiner() {
        logcat { "$TAG: user denied Joiner side" }
        runner.localTrigger(LocalTrigger.UserDeniedJoiner)
    }

    override fun confirmHost() {
        logcat { "$TAG: user confirmed Host side" }
        runner.localTrigger(LocalTrigger.UserConfirmedHost)
    }

    override fun denyHost() {
        logcat { "$TAG: user denied Host side" }
        runner.localTrigger(LocalTrigger.UserDeniedHost)
    }

    /**
     * Drive a v2 Presenter session: start the runner via [ExchangeV2Runner.startPresent] and map
     * each event to a [DispatchOutcome] via [mapV2PresentEventToOutcome]. Role election may elect
     * this device as either Host or Joiner.
     */
    override fun presentV2(): Flow<DispatchOutcome> = flow {
        val observer = SyncSetupPairingObserver(setupEvent)
        val sessionStartMs = System.currentTimeMillis()
        logcat { "$TAG: V2 Presenter starting runner.startPresent (scoped to events since $sessionStartMs)" }
        val session = runner.startPresent()
        var ownChannelId: String? = null
        // Snapshot the peer kind while the session is live; the runner clears it on terminal teardown,
        // so by the time we map the terminal event runner.peerKind is already null.
        var peerKind: PeerKind? = null
        emitAll(
            runner.eventsSince(sessionStartMs)
                .transformWhile { event ->
                    // A later SessionStarted with a different channelId means another caller has
                    // preempted the shared runner; terminate silently so its Flow owns the runner.
                    if (event is ExchangeV2Event.SessionStarted) {
                        if (ownChannelId == null) {
                            ownChannelId = event.ownChannelId
                        } else if (event.ownChannelId != ownChannelId) {
                            logcat { "$TAG: V2 Presenter flow preempted (own=$ownChannelId, new=${event.ownChannelId}); terminating silently" }
                            return@transformWhile false
                        }
                    }
                    observer.onEvent(event)
                    runner.peerKind.toPeerKind()?.let { peerKind = it }
                    val outcome = (mapV2PresentEventToOutcome(event, peerKind) ?: return@transformWhile true)
                        .withFailureContext(SetupPath.PAIRING, roleFromTerminalState(event), peerKind)
                    emit(outcome)
                    !outcome.isTerminal()
                }
                .onCompletion { cause ->
                    if (cause != null) {
                        // Cancelled/threw before a terminal state — tear down the session so the channel
                        // DELETE fires. Spec: Unified Algorithm §Aborting.
                        logcat { "$TAG: V2 Presenter flow completed with cause=${cause::class.simpleName}; cancelling runner" }
                        runner.cancel(session)
                    }
                },
        )
        logcat { "$TAG: V2 Presenter flow completed" }
    }

    private suspend fun mapV2PresentEventToOutcome(event: ExchangeV2Event, peerKind: PeerKind?): DispatchOutcome? = when (event) {
        is ExchangeV2Event.SessionStarted -> event.linkingCode?.let { DispatchOutcome.LinkingCodeReady(it) }
        is ExchangeV2Event.Transition -> mapV2Transition(event, peerKind)
        is ExchangeV2Event.SessionError -> sessionErrorToOutcome(event)
        else -> null
    }

    override fun isV2ExchangeUnderway(): Boolean = when (runner.currentState) {
        null, ExchangeV2State.Bootstrapped -> false
        else -> true
    }

    override fun route(pastedCode: String): RouteDecision {
        val parsed = qrCode.parse(pastedCode)
        logcat { "$TAG: v2 parse=${parsed::class.simpleName}" }
        return when (parsed) {
            is ExchangeV2CodeParseResult.LinkingV2 -> {
                logcat { "$TAG: routing → V2 LinkingV2 (runner.startScan)" }
                RouteDecision.V2InProgress(SyncCodeType.LINKING, driveV2Linking(pastedCode))
            }
            is ExchangeV2CodeParseResult.RecoveryCode -> {
                logcat { "$TAG: routing → V2 RecoveryCode (cid=${parsed.cid})" }
                RouteDecision.V2InProgress(SyncCodeType.RECOVERY, driveV2Recovery(parsed))
            }
            ExchangeV2CodeParseResult.InvalidRecoveryCode -> {
                val outcome = DispatchOutcome.Failed(
                    reason = "Invalid v2 recovery code",
                    cancellationReason = SetupCancellationReason.CODE_REJECTED,
                    path = SetupPath.RECOVERY,
                )
                RouteDecision.V2InProgress(SyncCodeType.RECOVERY, flowOf(outcome))
            }
            ExchangeV2CodeParseResult.LinkingV1,
            ExchangeV2CodeParseResult.Unknown,
            -> legacy(pastedCode, reason = "v2 parser=${parsed::class.simpleName}, falling through to legacy")
        }
    }

    private fun legacy(pastedCode: String, reason: String): RouteDecision.Legacy {
        val authCode = syncAccountRepository.parseSyncAuthCode(pastedCode)
        logcat { "$TAG: routing → legacy v1 ($reason); parseSyncAuthCode=${authCode::class.simpleName}" }
        return RouteDecision.Legacy(authCode)
    }

    /**
     * V2 recovery code (the new `{recovery:{user_id, secret, cid, v}}` shape). cid=ddg drives
     * the existing v1 Recovery login (same fields, just renamed). cid=3party drives the
     * 3party-join upgrade flow on [SyncAccountRepository]. Anything else → error.
     */
    private fun driveV2Recovery(parsed: ExchangeV2CodeParseResult.RecoveryCode): Flow<DispatchOutcome> = flow {
        val (userId, secret, cid, version) = parsed
        when (cid) {
            CID_DDG -> {
                val primaryKey = v2SecretToV1PrimaryKey(secret)
                if (primaryKey == null) {
                    logcat { "$TAG: v2 recovery (ddg) secret is not valid base64" }
                    emit(
                        DispatchOutcome.Failed(
                            reason = "v2 recovery code has a malformed secret",
                            cancellationReason = SetupCancellationReason.CODE_REJECTED,
                        ),
                    )
                    return@flow
                }
                val authCode = SyncAuthCode.Recovery(RecoveryCode(primaryKey = primaryKey, userId = userId))
                logcat { "$TAG: v2 recovery (ddg) → processCode(Recovery)" }
                setupEvent.onUnifiedSyncPreparationStarted()
                emit(
                    syncAccountRepository.processCode(authCode, existingDeviceId = null).toOutcome(
                        label = "v2 recovery (ddg)",
                        path = SetupPath.RECOVERY,
                        codeForAccountSwitch = encodeV1RecoveryCodeAsB64(userId = userId, secret = primaryKey),
                    ),
                )
            }
            CID_3PARTY -> {
                // joinAccountFromThirdPartyRecoveryCode takes the bare b64 code; re-encode the
                // inner recovery JSON. Mint via Moshi (not org.json) to match the Moshi consumer
                // parseThirdPartyRecoveryCode and avoid non-canonical JSON escaping.
                val rewrapped = thirdPartyRecoveryCodeAdapter.toJson(
                    ThirdPartyRecoveryCodeWrapper(
                        recovery = ThirdPartyRecoveryCode(
                            userId = userId,
                            secret = secret,
                            cid = cid,
                            v = version.toString(),
                        ),
                    ),
                )
                val b64 = Base64.encodeToString(
                    rewrapped.toByteArray(Charsets.UTF_8),
                    Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
                )
                logcat { "$TAG: v2 recovery (3party) → joinAccountFromThirdPartyRecoveryCode" }
                setupEvent.onUnifiedSyncPreparationStarted()
                emit(
                    syncAccountRepository.joinAccountFromThirdPartyRecoveryCode(
                        b64,
                    ).toOutcome(label = "v2 recovery (3party)", path = SetupPath.RECOVERY),
                )
            }
            else -> {
                logcat { "$TAG: v2 recovery: unknown cid='$cid'" }
                emit(
                    DispatchOutcome.Failed(
                        reason = "Unknown v2 credential type: $cid",
                        cancellationReason = SetupCancellationReason.CODE_REJECTED,
                    ),
                )
            }
        }
    }.map { it.withFailureContext(SetupPath.RECOVERY, myRole = null, peerKind = null) }

    /**
     * V2 LinkingV2 (`code2=…`) scanner side. Starts [ExchangeV2Runner.startScan] and maps its
     * events to outcomes via [mapV2LinkingEventToOutcome]: confirmation requests (caller shows a
     * prompt and calls [confirmJoiner]/[denyJoiner] or [confirmHost]/[denyHost]) then a single
     * terminal outcome that completes the Flow.
     */
    private fun driveV2Linking(pastedCode: String): Flow<DispatchOutcome> = flow {
        val observer = SyncSetupPairingObserver(setupEvent)
        val sessionStartMs = System.currentTimeMillis()
        logcat { "$TAG: V2 LinkingV2 starting runner.startScan (scoped to events since $sessionStartMs)" }
        val session = runner.startScan(pastedCode)
        var ownChannelId: String? = null
        // Snapshot the peer kind while the session is live (see presentV2): the runner clears it on
        // terminal teardown, before we map the terminal event.
        var peerKind: PeerKind? = null
        emitAll(
            runner.eventsSince(sessionStartMs)
                .transformWhile { event ->
                    // Same preemption guard as presentV2(): bail if another caller takes over the
                    // shared runner mid-flow.
                    if (event is ExchangeV2Event.SessionStarted) {
                        if (ownChannelId == null) {
                            ownChannelId = event.ownChannelId
                        } else if (event.ownChannelId != ownChannelId) {
                            logcat { "$TAG: V2 LinkingV2 flow preempted (own=$ownChannelId, new=${event.ownChannelId}); terminating silently" }
                            return@transformWhile false
                        }
                    }
                    observer.onEvent(event)
                    runner.peerKind.toPeerKind()?.let { peerKind = it }
                    val outcome = (mapV2LinkingEventToOutcome(event, peerKind) ?: return@transformWhile true)
                        .withFailureContext(SetupPath.PAIRING, roleFromTerminalState(event), peerKind)
                    emit(outcome)
                    !outcome.isTerminal()
                }
                .onCompletion { cause ->
                    if (cause != null) {
                        // Cancelled/threw before a terminal state — tear down the session so the channel
                        // DELETE fires. Spec: Unified Algorithm §Aborting.
                        logcat { "$TAG: V2 LinkingV2 flow completed with cause=${cause::class.simpleName}; cancelling runner" }
                        runner.cancel(session)
                    }
                },
        )
        logcat { "$TAG: V2 LinkingV2 flow completed" }
    }

    private fun DispatchOutcome.isTerminal(): Boolean = when (this) {
        is DispatchOutcome.LinkingCodeReady,
        is DispatchOutcome.JoinerConfirmationRequested,
        is DispatchOutcome.HostConfirmationRequested,
        is DispatchOutcome.JoinOutcomeUnknown,
        -> false
        is DispatchOutcome.LoggedIn,
        is DispatchOutcome.AlreadyConnected,
        is DispatchOutcome.UpgradeRequired,
        is DispatchOutcome.Failed,
        -> true
    }

    private suspend fun mapV2LinkingEventToOutcome(event: ExchangeV2Event, peerKind: PeerKind?): DispatchOutcome? = when (event) {
        is ExchangeV2Event.Transition -> mapV2Transition(event, peerKind)
        is ExchangeV2Event.SessionError -> sessionErrorToOutcome(event)
        else -> null
    }

    private suspend fun mapV2Transition(
        transition: ExchangeV2Event.Transition,
        peerKind: PeerKind?,
    ): DispatchOutcome? = when (transition.to) {
        ExchangeV2State.Joiner.Confirming ->
            DispatchOutcome.JoinerConfirmationRequested(
                peerName = runner.peerName,
                protocolVersion = runner.protocolVersion,
                peerKind = peerKind,
            )

        ExchangeV2State.Host.Confirming ->
            DispatchOutcome.HostConfirmationRequested(
                peerName = runner.peerName,
                protocolVersion = runner.protocolVersion,
                peerKind = peerKind,
            )

        ExchangeV2State.Host.Done -> hostDoneToOutcome(transition.trigger, peerKind)

        ExchangeV2State.Host.Unknown -> {
            if (transition.from != ExchangeV2State.Host.Unknown) {
                DispatchOutcome.JoinOutcomeUnknown(peerKind)
            } else {
                null
            }
        }

        ExchangeV2State.Host.Aborted -> hostAbortedToOutcome(transition.localTrigger, transition.trigger)

        // Per spec §"Same-account case": not an abort; both devices share an account already.
        ExchangeV2State.SameAccountAbort -> DispatchOutcome.AlreadyConnected

        ExchangeV2State.Joiner.Joining -> {
            when (val message = transition.trigger) {
                is ExchangeV2Message.RecoveryCodeResponse -> {
                    val outcome = loginWithV2RecoveryCode(message.recoveryCode, peerKind)
                    runner.localTrigger(LocalTrigger.JoinerJoinComplete(outcome.toRecoveryCodeDoneReason())).join()
                    outcome
                }

                is ExchangeV2Message.Bye -> null

                else -> DispatchOutcome.Failed("joiner_joining_missing_recovery_code", NO_RECOVERY_CODE.code)
            }
        }

        ExchangeV2State.Joiner.AbortedByHost -> when (transition.trigger) {
            is ExchangeV2Message.RecoveryCodeDenied ->
                DispatchOutcome.Failed("peer_denied_recovery_code", PAIRING_REJECTED.code, cancellationReason = SetupCancellationReason.PEER_LEFT)

            is ExchangeV2Message.RecoveryCodeUnavailable ->
                DispatchOutcome.Failed("peer_recovery_code_unavailable", PEER_RECOVERY_CODE_UNAVAILABLE.code)

            else ->
                DispatchOutcome.Failed("peer_aborted", PAIRING_REJECTED.code, cancellationReason = SetupCancellationReason.PEER_LEFT)
        }

        ExchangeV2State.Joiner.AbortedLocal ->
            joinerAbortedLocalToOutcome(transition.localTrigger, transition.trigger)

        ExchangeV2State.Aborted -> when (val wireTrigger = transition.trigger) {
            is ExchangeV2Message.Bye -> wireTrigger.toPeerLeftOutcome()
            else -> DispatchOutcome.Failed("negotiation_aborted", UNEXPECTED_EVENT.code)
        }

        else -> null
    }

    private fun sessionErrorToOutcome(event: ExchangeV2Event.SessionError): DispatchOutcome {
        val match = VERSION_TOO_NEW_REGEX.find(event.message)
        if (match != null) {
            return DispatchOutcome.UpgradeRequired(codeMajor = match.groupValues[1].toIntOrNull() ?: -1)
        }
        // The structured kind lets sync_setup_ended_failed distinguish v2 protocol violations from a
        // generic transport failure. Unknown falls back to PAIRING_FAILED → transport_failure.
        val code = when (event.kind) {
            SessionErrorKind.SessionTimeout -> SESSION_TIMEOUT.code
            SessionErrorKind.UnexpectedSecondHello -> UNEXPECTED_SECOND_HELLO.code
            SessionErrorKind.UnexpectedEvent -> UNEXPECTED_EVENT.code
            SessionErrorKind.PairingSessionNotReady -> PAIRING_SESSION_NOT_READY.code
            SessionErrorKind.RelayChannelUnavailable -> RELAY_CHANNEL_UNAVAILABLE.code
            SessionErrorKind.RecoveryCodePreparationFailed -> RECOVERY_CODE_PREPARATION_FAILED.code
            SessionErrorKind.MalformedRelayRequest -> NEGOTIATION_ABORTED.code
            SessionErrorKind.MessageDecryptionFailed -> PAIRING_FAILED.code
            SessionErrorKind.PeerProtocolTooNew -> PAIRING_FAILED.code
            SessionErrorKind.Unknown -> PAIRING_FAILED.code
        }
        return DispatchOutcome.Failed(event.message, code, timeoutStage = event.timeoutStage)
    }

    private fun DispatchOutcome.toRecoveryCodeDoneReason(): ExchangeV2Message.RecoveryCodeDone.Reason = when {
        this is DispatchOutcome.LoggedIn || this is DispatchOutcome.AlreadyConnected -> {
            ExchangeV2Message.RecoveryCodeDone.Reason.Success
        }

        this is DispatchOutcome.Failed && code == UNSUPPORTED_CREDENTIAL_TYPE.code -> {
            ExchangeV2Message.RecoveryCodeDone.Reason.ScopeRejected
        }

        else -> ExchangeV2Message.RecoveryCodeDone.Reason.LoginFailed
    }

    private fun hostDoneToOutcome(
        wireTrigger: ExchangeV2Message?,
        peerKind: PeerKind?,
    ): DispatchOutcome {
        val reason = (wireTrigger as? ExchangeV2Message.RecoveryCodeDone)?.reason
        if (reason != null && reason != ExchangeV2Message.RecoveryCodeDone.Reason.Success) {
            logcat { "$TAG: Host.Done with peer-reported outcome $reason; host sync succeeded regardless" }
        }
        return DispatchOutcome.LoggedIn(SetupPath.PAIRING, SetupRole.HOST, peerKind)
    }

    private fun hostAbortedToOutcome(
        localTrigger: LocalTrigger?,
        wireTrigger: ExchangeV2Message?,
    ): DispatchOutcome = when {
        localTrigger == LocalTrigger.UserDeniedHost -> DispatchOutcome.Failed("user_denied", PAIRING_CANCELLED.code)
        localTrigger == LocalTrigger.HostUnavailable -> DispatchOutcome.Failed("host_unavailable", PAIRING_UNAVAILABLE.code)
        wireTrigger is ExchangeV2Message.Bye -> wireTrigger.toPeerLeftOutcome()
        wireTrigger != null -> DispatchOutcome.Failed("host_protocol_error", UNEXPECTED_EVENT.code)
        else -> DispatchOutcome.Failed("host_aborted", NEGOTIATION_ABORTED.code)
    }

    private fun joinerAbortedLocalToOutcome(
        localTrigger: LocalTrigger?,
        wireTrigger: ExchangeV2Message?,
    ): DispatchOutcome = when {
        localTrigger == LocalTrigger.UserDeniedJoiner -> DispatchOutcome.Failed("user_denied_joiner", PAIRING_CANCELLED.code)
        wireTrigger is ExchangeV2Message.Bye -> wireTrigger.toPeerLeftOutcome()
        wireTrigger != null -> DispatchOutcome.Failed("joiner_protocol_error", UNEXPECTED_EVENT.code)
        else -> DispatchOutcome.Failed("joiner_local_aborted", PAIRING_FAILED.code)
    }

    /**
     * Apply a v2 recovery code received over the LinkingV2 channel (raw base64
     * `{recovery:{user_id, secret, cid, v}}`). Per spec §"Exchange Share Recovery Code → Joiner":
     * cid=ddg logs in directly; cid=3party upgrades the account via
     * [SyncAccountRepository.joinAccountFromThirdPartyRecoveryCode].
     */
    private suspend fun loginWithV2RecoveryCode(b64: String, peerKind: PeerKind?): DispatchOutcome {
        val parsed = decodeV2Recovery(b64) ?: return DispatchOutcome.Failed("Couldn't parse received recovery code as v2.0")
        return when (parsed.cid) {
            CID_DDG -> {
                val primaryKey = v2SecretToV1PrimaryKey(parsed.secret)
                    ?: return DispatchOutcome.Failed("Received recovery code has a malformed secret")
                val recovery = SyncAuthCode.Recovery(RecoveryCode(primaryKey = primaryKey, userId = parsed.userId))
                logcat { "$TAG: v2 LinkingV2 received ddg code → $recovery" }
                syncAccountRepository.processCode(recovery, existingDeviceId = null)
                    .toOutcome(
                        label = "v2 LinkingV2 login (ddg)",
                        path = SetupPath.PAIRING,
                        myRole = SetupRole.JOINER,
                        peerKind = peerKind,
                        codeForAccountSwitch = encodeV1RecoveryCodeAsB64(userId = parsed.userId, secret = primaryKey),
                    )
            }
            CID_3PARTY -> {
                logcat { "$TAG: v2 LinkingV2 received 3party code → joinAccountFromThirdPartyRecoveryCode" }
                syncAccountRepository.joinAccountFromThirdPartyRecoveryCode(b64)
                    .toOutcome(
                        label = "v2 LinkingV2 login (3party upgrade)",
                        path = SetupPath.PAIRING,
                        myRole = SetupRole.JOINER,
                        peerKind = peerKind,
                    )
            }
            else -> DispatchOutcome.Failed(
                "Received unknown credential type '${parsed.cid}' over v2 linking",
                UNSUPPORTED_CREDENTIAL_TYPE.code,
            )
        }
    }

    private data class ParsedV2Recovery(val userId: String, val secret: String, val cid: String, val v: String)

    private fun decodeV2Recovery(b64: String): ParsedV2Recovery? = runCatching {
        val decoded = runCatching { java.util.Base64.getUrlDecoder().decode(b64) }
            .recoverCatching { java.util.Base64.getDecoder().decode(b64) }
            .getOrThrow()
        val root = JSONObject(String(decoded, Charsets.UTF_8))
        val rec = root.getJSONObject("recovery")
        ParsedV2Recovery(
            userId = rec.getString("user_id"),
            secret = rec.getString("secret"),
            cid = rec.optString("cid", CID_DDG),
            v = rec.optString("v", "2.0"),
        )
    }.getOrNull()

    /**
     * v2 wire `secret` is base64url (spec 1214802412121967); re-encode to standard base64 for the
     * v1 native login, normalising the alphabet first to also tolerate an already-standard secret.
     * Returns null if the secret isn't valid base64.
     */
    private fun v2SecretToV1PrimaryKey(secret: String): String? = runCatching {
        val bytes = Base64.decode(secret.replace('-', '+').replace('_', '/'), Base64.NO_WRAP)
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    }.getOrNull()

    /** Map the runner's raw peer credential id ("ddg"/"3party") to the telemetry [PeerKind], or null. */
    private fun String?.toPeerKind(): PeerKind? = when (this) {
        CID_DDG -> PeerKind.DDG
        CID_3PARTY -> PeerKind.THIRD_PARTY
        else -> null
    }

    /** Elected role implied by a terminal transition's target state, for "Setup failed" telemetry. */
    private fun roleFromTerminalState(event: ExchangeV2Event): SetupRole? =
        when ((event as? ExchangeV2Event.Transition)?.to) {
            is ExchangeV2State.Host -> SetupRole.HOST
            is ExchangeV2State.Joiner -> SetupRole.JOINER
            else -> null
        }

    /**
     * Attach best-effort failure telemetry ([path]/[myRole]/[peerKind]) to a terminal error outcome.
     * No-op for non-error outcomes, so a [DispatchOutcome.LoggedIn] keeps the context set at its source.
     */
    private fun DispatchOutcome.withFailureContext(
        path: SetupPath,
        myRole: SetupRole?,
        peerKind: PeerKind?,
    ): DispatchOutcome = when (this) {
        is DispatchOutcome.Failed -> copy(path = path, myRole = myRole, peerKind = peerKind)
        is DispatchOutcome.UpgradeRequired -> copy(path = path, myRole = myRole, peerKind = peerKind)
        else -> this
    }

    private fun Result<Boolean>.toOutcome(
        label: String,
        path: SetupPath,
        myRole: SetupRole? = null,
        peerKind: PeerKind? = null,
        codeForAccountSwitch: String? = null,
    ): DispatchOutcome = when (this) {
        is Result.Success -> {
            logcat { "$TAG: $label → success" }
            DispatchOutcome.LoggedIn(path, myRole, peerKind)
        }
        is Result.Error -> {
            logcat { "$TAG: $label → error: $reason (code=$code)" }
            if (code == ALREADY_SIGNED_IN.code && codeForAccountSwitch != null) {
                logcat { "$TAG: $label → ALREADY_SIGNED_IN, performing transparent logout+rejoin" }
                when (val switched = syncAccountRepository.logoutAndJoinNewAccount(codeForAccountSwitch)) {
                    is Result.Success -> {
                        logcat { "$TAG: $label → logout+rejoin success" }
                        DispatchOutcome.LoggedIn(path, myRole, peerKind)
                    }
                    is Result.Error -> {
                        logcat { "$TAG: $label → logout+rejoin failed: ${switched.reason} (code=${switched.code})" }
                        DispatchOutcome.Failed(switched.reason, switched.code)
                    }
                }
            } else {
                DispatchOutcome.Failed(
                    reason,
                    code,
                    cancellationReason = if (code == ALREADY_SIGNED_IN.code) SetupCancellationReason.ACCOUNT_SWITCH_BLOCKED else null,
                )
            }
        }
    }

    private fun ExchangeV2Message.Bye.toPeerLeftOutcome(): DispatchOutcome.Failed = DispatchOutcome.Failed(
        "peer_left(${reason.value})",
        cancellationReason = if (reason == ExchangeV2Message.Bye.Reason.Done) null else SetupCancellationReason.PEER_LEFT,
        code = when (reason) {
            is ExchangeV2Message.Bye.Reason.Cancelled -> PAIRING_REJECTED.code

            is ExchangeV2Message.Bye.Reason.Error,
            is ExchangeV2Message.Bye.Reason.Unknown,
            -> PAIRING_FAILED.code

            // A bye only aborts a session that hasn't handed the recovery code over yet,
            // so a peer claiming it finished can't legitimately land here and is likely
            // a protocol implementation error.
            is ExchangeV2Message.Bye.Reason.Done -> GENERIC_ERROR.code
        },
    )

    /**
     * Re-encode a v2 ddg recovery (userId + secret) as a v1-shape `{recovery:{primary_key,
     * user_id}}` base64-url string so [SyncAccountRepository.logoutAndJoinNewAccount] (v1-only
     * [SyncAccountRepository.parseSyncAuthCode]) can consume it on account switch.
     */
    private fun encodeV1RecoveryCodeAsB64(userId: String, secret: String): String {
        // Mint via Moshi (not org.json) and reuse the v1 LinkCode shape, keeping this byte-identical
        // to a genuine v1 code so the parseSyncAuthCode round-trip stays robust.
        val v1Json = v1RecoveryCodeAdapter.toJson(LinkCode(recovery = RecoveryCode(primaryKey = secret, userId = userId)))
        return Base64.encodeToString(
            v1Json.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
    }

    private val v1RecoveryCodeAdapter by lazy {
        Moshi.Builder().build().adapter(LinkCode::class.java)
    }

    private val thirdPartyRecoveryCodeAdapter by lazy {
        Moshi.Builder().build().adapter(ThirdPartyRecoveryCodeWrapper::class.java)
    }

    companion object {
        private const val TAG = "Sync-CodeDispatch"
        private const val CID_DDG = "ddg"
        private const val CID_3PARTY = "3party"

        // Extracts the major version from the EnvelopeVersionTooNew SessionError message.
        private val VERSION_TOO_NEW_REGEX = Regex("""protocol v(\d+)""")
    }
}
