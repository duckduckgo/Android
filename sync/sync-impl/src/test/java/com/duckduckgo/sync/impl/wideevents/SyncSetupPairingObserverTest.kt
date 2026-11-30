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
import com.duckduckgo.sync.impl.exchange.v2.PairingRole
import com.duckduckgo.sync.impl.exchange.v2.PeerVersionSource
import com.duckduckgo.sync.impl.exchange.v2.Role
import com.duckduckgo.sync.impl.exchange.v2.SessionErrorKind
import com.duckduckgo.sync.impl.pixels.SyncPixels.PeerKind
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupPeerOutcome
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupRole
import com.duckduckgo.sync.impl.pixels.SyncPixels.TimeoutStage
import org.junit.Test
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class SyncSetupPairingObserverTest {
    private val setupEvent = mock<SyncSetupWideEvent>()
    private val observer = SyncSetupPairingObserver(setupEvent)

    @Test fun `new collection clears previous session metadata`() {
        verify(setupEvent).onUnifiedPairingSessionReset()
    }

    @Test fun `negotiation and election record bounded version role peer and method`() {
        for (role in listOf(Role.Host, Role.Joiner)) {
            for (pairingRole in listOf(PairingRole.Presenter, PairingRole.Scanner)) {
                for ((kind, expected) in listOf("ddg" to PeerKind.DDG, "3party" to PeerKind.THIRD_PARTY, "unknown" to null)) {
                    clearInvocations(setupEvent)
                    observer.onEvent(
                        ExchangeV2Event.VersionNegotiated(
                            1,
                            PeerVersionSource.LinkingCode,
                            ExchangeProtocolVersion.V2_0,
                            ExchangeProtocolVersion.V2_1,
                            ExchangeProtocolVersion.V2_0,
                        ),
                    )
                    observer.onEvent(election(role, pairingRole, kind))
                    verify(setupEvent).onUnifiedVersionNegotiated(ExchangeProtocolVersion.V2_0)
                    verify(setupEvent).onUnifiedRoleElected(
                        if (role == Role.Host) SetupRole.HOST else SetupRole.JOINER,
                        expected,
                        pairingRole,
                    )
                }
            }
        }
    }

    @Test fun `same account reports the known peer`() {
        observer.onEvent(
            transition(
                ExchangeV2State.Negotiating,
                ExchangeV2State.SameAccountAbort,
                ExchangeV2Message.RecoveryCodeAvailable.create("code", "Peer", "ddg"),
            ),
        )
        verify(setupEvent).onUnifiedSameAccountDetected(PeerKind.DDG)
    }

    @Test fun `presenter hello records displayed code before same account abort`() {
        observer.onEvent(transition(ExchangeV2State.Bootstrapped, ExchangeV2State.Negotiating, ExchangeV2Message.Hello.fromJson("{}")))
        observer.onEvent(
            transition(
                ExchangeV2State.Negotiating,
                ExchangeV2State.SameAccountAbort,
                ExchangeV2Message.RecoveryCodeAvailable.create("code", "Peer", "3party"),
            ),
        )
        inOrder(setupEvent) {
            verify(setupEvent).onUnifiedDisplayedCodeAccepted()
            verify(setupEvent).onUnifiedSameAccountDetected(PeerKind.THIRD_PARTY)
        }
    }

    @Test fun `confirmation and accepted host confirmation record preparation steps in order`() {
        observer.onEvent(transition(ExchangeV2State.Negotiating, ExchangeV2State.Joiner.Confirming))
        observer.onEvent(transition(ExchangeV2State.Joiner.Confirming, ExchangeV2State.Joiner.Waiting, local = LocalTrigger.UserConfirmedJoiner))
        observer.onEvent(acceptedConfirmation())
        inOrder(setupEvent) {
            verify(setupEvent).onUnifiedConfirmationScreenShown()
            verify(setupEvent).onUnifiedConfirmationAccepted()
            verify(setupEvent).onUnifiedWaitingForConfirmation()
            verify(setupEvent).onUnifiedSyncPreparationStarted()
        }
    }

    @Test fun `host confirmation records preparation`() {
        observer.onEvent(transition(ExchangeV2State.Negotiating, ExchangeV2State.Host.Confirming))
        observer.onEvent(transition(ExchangeV2State.Host.Confirming, ExchangeV2State.Host.Sending, local = LocalTrigger.UserConfirmedHost))
        inOrder(setupEvent) {
            verify(setupEvent).onUnifiedConfirmationScreenShown()
            verify(setupEvent).onUnifiedConfirmationAccepted()
            verify(setupEvent).onUnifiedSyncPreparationStarted()
        }
    }

    @Test fun `joiner recovery timeout before host confirmation is a human wait`() {
        observer.onEvent(election(Role.Joiner))
        observer.onEvent(timeout(TimeoutStage.WAITING_FOR_RECOVERY_CODE))
        verify(setupEvent).onUnifiedSessionTimedOut(TimeoutStage.WAITING_FOR_CONFIRMATION)
    }

    @Test fun `received but unaccepted host confirmation does not change human wait`() {
        observer.onEvent(election(Role.Joiner))
        observer.onEvent(ExchangeV2Event.MessageReceived(1, ExchangeV2Message.RecoveryCodeConfirmed.create()))
        observer.onEvent(timeout(TimeoutStage.WAITING_FOR_RECOVERY_CODE))
        verify(setupEvent).onUnifiedSessionTimedOut(TimeoutStage.WAITING_FOR_CONFIRMATION)
    }

    @Test fun `joiner recovery timeout after accepted host confirmation is a software wait`() {
        observer.onEvent(election(Role.Joiner))
        observer.onEvent(acceptedConfirmation())
        observer.onEvent(timeout(TimeoutStage.WAITING_FOR_RECOVERY_CODE))
        verify(setupEvent).onUnifiedSessionTimedOut(TimeoutStage.WAITING_FOR_RECOVERY_CODE)
    }

    @Test fun `joining starts preparation and retains login timeout`() {
        observer.onEvent(election(Role.Joiner))
        observer.onEvent(transition(ExchangeV2State.Joiner.Waiting, ExchangeV2State.Joiner.Joining))
        observer.onEvent(timeout(TimeoutStage.LOGGING_IN))
        verify(setupEvent).onUnifiedSyncPreparationStarted()
        verify(setupEvent).onUnifiedSessionTimedOut(TimeoutStage.LOGGING_IN)
    }

    @Test fun `other timeout stages pass through unchanged`() {
        for (stage in TimeoutStage.entries + null) {
            if (stage == TimeoutStage.WAITING_FOR_RECOVERY_CODE) continue
            observer.onEvent(election(Role.Joiner))
            observer.onEvent(timeout(stage))
            verify(setupEvent).onUnifiedSessionTimedOut(stage)
        }
    }

    @Test fun `host recovery timeout remains a software wait`() {
        observer.onEvent(election(Role.Host))
        observer.onEvent(timeout(TimeoutStage.WAITING_FOR_RECOVERY_CODE))
        verify(setupEvent).onUnifiedSessionTimedOut(TimeoutStage.WAITING_FOR_RECOVERY_CODE)
    }

    @Test fun `structured too new protocol reports upgrade without inspecting error text`() {
        observer.onEvent(ExchangeV2Event.SessionError(1, "opaque", SessionErrorKind.PeerProtocolTooNew))
        verify(setupEvent).onUnifiedPeerProtocolUnsupported()
    }

    @Test fun `irrelevant events have no telemetry effect`() {
        clearInvocations(setupEvent)
        observer.onEvent(ExchangeV2Event.SessionStarted(1, PairingRole.Scanner, "channel", null))
        observer.onEvent(ExchangeV2Event.SessionError(1, "opaque", SessionErrorKind.Unknown))
        observer.onEvent(transition(ExchangeV2State.Bootstrapped, ExchangeV2State.Bootstrapped))
        verifyNoInteractions(setupEvent)
    }

    @Test fun `only a successfully sent recovery code starts host completion`() {
        clearInvocations(setupEvent)
        observer.onEvent(ExchangeV2Event.MessageReceived(1, ExchangeV2Message.RecoveryCodeResponse.create("synthetic")))
        verifyNoInteractions(setupEvent)
        observer.onEvent(ExchangeV2Event.MessageSent(1, ExchangeV2Message.RecoveryCodeResponse.create("synthetic")))
        verify(setupEvent).onUnifiedHostCodeSent()
    }

    @Test fun `accepted reports map bounded outcomes and never report host failure`() {
        val reports = listOf(
            ExchangeV2Message.RecoveryCodeDone.Reason.Success to SetupPeerOutcome.SUCCESS,
            ExchangeV2Message.RecoveryCodeDone.Reason.LoginFailed to SetupPeerOutcome.FAILURE,
            ExchangeV2Message.RecoveryCodeDone.Reason.ScopeRejected to SetupPeerOutcome.FAILURE,
            ExchangeV2Message.RecoveryCodeDone.Reason.Unknown("opaque") to SetupPeerOutcome.UNKNOWN,
        )
        for ((reason, expected) in reports) {
            clearInvocations(setupEvent)
            val message = ExchangeV2Message.RecoveryCodeDone.create(reason)
            observer.onEvent(ExchangeV2Event.MessageReceived(1, message))
            verifyNoInteractions(setupEvent)
            observer.onEvent(transition(ExchangeV2State.Host.AwaitingStatus, ExchangeV2State.Host.Done, message))
            verify(setupEvent).onUnifiedHostWaitFinished(expected)
        }
    }

    @Test fun `host peer leave maps cancelled error and missing report to bounded outcomes`() {
        val byes = listOf(
            ExchangeV2Message.Bye.Reason.Cancelled to SetupPeerOutcome.CANCELLED,
            ExchangeV2Message.Bye.Reason.Error to SetupPeerOutcome.FAILURE,
            ExchangeV2Message.Bye.Reason.Done to SetupPeerOutcome.UNKNOWN,
            ExchangeV2Message.Bye.Reason.Unknown("opaque") to SetupPeerOutcome.UNKNOWN,
        )
        for ((reason, expected) in byes) {
            clearInvocations(setupEvent)
            observer.onEvent(transition(ExchangeV2State.Host.AwaitingStatus, ExchangeV2State.Host.Aborted, ExchangeV2Message.Bye.create(reason)))
            verify(setupEvent).onUnifiedPeerLeft(expected)
        }
    }

    private fun election(role: Role, pairingRole: PairingRole = PairingRole.Scanner, kind: String = "ddg") =
        ExchangeV2Event.RoleElected(1, role, pairingRole, false, "ddg", kind, true)

    private fun timeout(stage: TimeoutStage?) = ExchangeV2Event.SessionError(1, "opaque", SessionErrorKind.SessionTimeout, stage)

    private fun acceptedConfirmation() = transition(
        ExchangeV2State.Joiner.Waiting,
        ExchangeV2State.Joiner.Waiting,
        ExchangeV2Message.RecoveryCodeConfirmed.create(),
    )

    private fun transition(
        from: ExchangeV2State,
        to: ExchangeV2State,
        message: ExchangeV2Message? = null,
        local: LocalTrigger? = null,
    ) = ExchangeV2Event.Transition(1, from, to, message, local)
}
