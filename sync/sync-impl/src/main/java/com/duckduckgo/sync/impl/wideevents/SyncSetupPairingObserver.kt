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

package com.duckduckgo.sync.impl.wideevents

import com.duckduckgo.sync.impl.exchange.ExchangeProtocolVersion
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2Event
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2Message
import com.duckduckgo.sync.impl.exchange.v2.ExchangeV2State
import com.duckduckgo.sync.impl.exchange.v2.LocalTrigger
import com.duckduckgo.sync.impl.exchange.v2.Role
import com.duckduckgo.sync.impl.exchange.v2.SessionErrorKind
import com.duckduckgo.sync.impl.pixels.SyncPixels.PeerKind
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupPeerOutcome
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupRole
import com.duckduckgo.sync.impl.pixels.SyncPixels.TimeoutStage

internal class SyncSetupPairingObserver(private val setupEvent: SyncSetupWideEvent) {
    private var joinerTimeoutStage: TimeoutStage? = null

    init {
        setupEvent.onUnifiedPairingSessionReset()
    }

    fun onEvent(event: ExchangeV2Event) {
        when (event) {
            is ExchangeV2Event.VersionNegotiated -> {
                val version = when (event.negotiatedVersion) {
                    ExchangeProtocolVersion.V2_0 -> ExchangeProtocolVersion.V2_0
                    ExchangeProtocolVersion.V2_1 -> ExchangeProtocolVersion.V2_1
                    else -> return
                }
                setupEvent.onUnifiedVersionNegotiated(version)
            }
            is ExchangeV2Event.RoleElected -> {
                joinerTimeoutStage = if (event.role == Role.Joiner) TimeoutStage.WAITING_FOR_CONFIRMATION else null
                val role = when (event.role) {
                    Role.Host -> SetupRole.HOST
                    Role.Joiner -> SetupRole.JOINER
                }
                val kind = event.peerKind.toPeerKind()
                setupEvent.onUnifiedRoleElected(role, kind, event.ownPairingRole)
            }
            is ExchangeV2Event.MessageSent -> {
                if (event.message is ExchangeV2Message.RecoveryCodeResponse) setupEvent.onUnifiedHostCodeSent()
            }
            is ExchangeV2Event.Transition -> {
                when {
                    event.trigger is ExchangeV2Message.Bye -> {
                        val outcome = when (event.trigger.reason) {
                            ExchangeV2Message.Bye.Reason.Cancelled -> SetupPeerOutcome.CANCELLED
                            ExchangeV2Message.Bye.Reason.Error -> SetupPeerOutcome.FAILURE
                            else -> SetupPeerOutcome.UNKNOWN
                        }
                        if (event.from is ExchangeV2State.Host) setupEvent.onUnifiedPeerLeft(outcome)
                    }
                    event.to == ExchangeV2State.Host.Done && event.trigger is ExchangeV2Message.RecoveryCodeDone -> {
                        val outcome = when (event.trigger.reason) {
                            ExchangeV2Message.RecoveryCodeDone.Reason.Success -> SetupPeerOutcome.SUCCESS
                            ExchangeV2Message.RecoveryCodeDone.Reason.LoginFailed,
                            ExchangeV2Message.RecoveryCodeDone.Reason.ScopeRejected,
                            -> SetupPeerOutcome.FAILURE
                            is ExchangeV2Message.RecoveryCodeDone.Reason.Unknown -> SetupPeerOutcome.UNKNOWN
                        }
                        setupEvent.onUnifiedHostWaitFinished(outcome)
                    }
                    event.to == ExchangeV2State.Host.Unknown -> setupEvent.onUnifiedHostWaitFinished(SetupPeerOutcome.UNKNOWN)
                    event.from == ExchangeV2State.Bootstrapped && event.to == ExchangeV2State.Negotiating &&
                        event.trigger is ExchangeV2Message.Hello -> {
                        setupEvent.onUnifiedDisplayedCodeAccepted()
                    }
                    event.to == ExchangeV2State.SameAccountAbort -> {
                        val kind = (event.trigger as? ExchangeV2Message.RecoveryCodeAvailable)?.kind.toPeerKind()
                        setupEvent.onUnifiedSameAccountDetected(kind)
                    }
                    event.from == ExchangeV2State.Joiner.Waiting && event.to == ExchangeV2State.Joiner.Waiting &&
                        event.trigger is ExchangeV2Message.RecoveryCodeConfirmed -> {
                        joinerTimeoutStage = TimeoutStage.WAITING_FOR_RECOVERY_CODE
                        setupEvent.onUnifiedSyncPreparationStarted()
                    }
                    event.to == ExchangeV2State.Joiner.Confirming || event.to == ExchangeV2State.Host.Confirming ->
                        setupEvent.onUnifiedConfirmationScreenShown()
                    event.localTrigger == LocalTrigger.UserConfirmedJoiner -> {
                        setupEvent.onUnifiedConfirmationAccepted()
                        setupEvent.onUnifiedWaitingForConfirmation()
                    }
                    event.localTrigger == LocalTrigger.UserConfirmedHost -> {
                        setupEvent.onUnifiedConfirmationAccepted()
                        setupEvent.onUnifiedSyncPreparationStarted()
                    }
                    event.to == ExchangeV2State.Joiner.Joining && event.from != event.to -> {
                        joinerTimeoutStage = TimeoutStage.LOGGING_IN
                        setupEvent.onUnifiedSyncPreparationStarted()
                    }
                }
            }
            is ExchangeV2Event.SessionError -> when (event.kind) {
                SessionErrorKind.SessionTimeout -> {
                    val stage = if (event.timeoutStage == TimeoutStage.WAITING_FOR_RECOVERY_CODE) {
                        joinerTimeoutStage ?: event.timeoutStage
                    } else {
                        event.timeoutStage
                    }
                    setupEvent.onUnifiedSessionTimedOut(stage)
                }
                SessionErrorKind.PeerProtocolTooNew -> setupEvent.onUnifiedPeerProtocolUnsupported()
                else -> Unit
            }
            else -> Unit
        }
    }

    private fun String?.toPeerKind(): PeerKind? = when (this) {
        "ddg" -> PeerKind.DDG
        "3party" -> PeerKind.THIRD_PARTY
        else -> null
    }
}
