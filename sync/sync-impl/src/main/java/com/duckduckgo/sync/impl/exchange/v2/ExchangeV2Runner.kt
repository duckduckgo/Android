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

package com.duckduckgo.sync.impl.exchange.v2

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.impl.Result
import com.duckduckgo.sync.impl.SyncDeviceIds
import com.duckduckgo.sync.impl.SyncFeature
import com.duckduckgo.sync.impl.crypto.RsaKeyPair
import com.duckduckgo.sync.impl.crypto.SyncJweCrypto
import com.duckduckgo.sync.impl.exchange.ExchangeProtocolVersion
import com.duckduckgo.sync.impl.pixels.SyncPixels.TimeoutStage
import com.duckduckgo.sync.store.SyncStore
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.logcat
import org.json.JSONObject
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Drives a single Exchange V2 pairing session, from the linking code to a terminal state.
 *
 * Two entry points open a session: [startPresent] publishes a linking code for a peer to scan,
 * [startScan] joins the session behind a code this device scanned. Either way the runner owns
 * everything the [ExchangeV2StateMachine] deliberately does not: the relay channel, the poll loop,
 * the session keys, role election, the session deadline, and executing the [SideEffect]s each
 * transition declares. The state machine decides what is allowed; the runner makes it happen.
 *
 * Only a single session is allowed. Opening a session abandons any session already running, and
 * reaching a terminal state tears the current one down, so nothing outlives it.
 *
 * Callers observe through [events] rather than polling the getters: the session advances on the
 * poll loop's own coroutine, so [currentState] and friends are snapshots that can change between
 * two reads.
 *
 * Spec:
 *  - Asana 1214739740392701, Unified Algorithm: role election, and the abort rules applied around
 *    the state machine.
 *  - Asana 1214486492252757, Transport TD: channel lifecycle, polling, and the session deadline.
 */
interface ExchangeV2Runner {

    /**
     * Everything that happened in this runner, including sessions that have already ended: the
     * buffer is not cleared at teardown. Scope to one session with [eventsSince].
     */
    val events: SharedFlow<ExchangeV2Event>

    /**
     * Events emitted at or after [sinceMs]. Lets a consumer scope observation to one session,
     * since [events] has a replay buffer that persists stale events across sessions.
     */
    fun eventsSince(sinceMs: Long): Flow<ExchangeV2Event> = events.filter { it.timestampMs >= sinceMs }

    /** Where the session currently is, or null when no session is running. */
    val currentState: ExchangeV2State?

    /** How this device entered the session (scanned or presented), which is not its elected [Role]. */
    val pairingRole: PairingRole?

    /** Linking code URL for the Presenter side, populated once [startPresent] has bootstrapped. */
    val linkingCode: String?

    /**
     * Whether this device can start as Presenter. Always true: per spec §"Exchange Share Recovery
     * Code" a fresh device creates an account mid-flow. UI may read it to vary copy.
     */
    val canStartAsPresenter: Boolean

    /** Peer device's human-readable name, learned from `recovery_code_available` / `recovery_code_request`. */
    val peerName: String?

    /** Peer device's credential kind ("ddg" / "3party"), learned during role election. Null before then. */
    val peerKind: String?

    /**
     * Protocol version negotiated with the peer: the lower of the two sides' versions. Baseline
     * v2.0 until the peer's version is learned (from the scanned linking code or the hello message).
     */
    val protocolVersion: ExchangeProtocolVersion.V2

    /**
     * Join the session behind a linking code this device scanned or pasted. Returns immediately;
     * the session is only usable once [ExchangeV2Event.SessionStarted] has been emitted, and a code
     * that doesn't parse surfaces as a [ExchangeV2Event.SessionError] rather than a thrown exception.
     *
     * Starts in [ExchangeV2State.Negotiating]: the code already identifies the peer, so unlike the
     * Presenter this side has no hello to wait for.
     *
     * The returned token ends this session, and only this one, via [cancel].
     */
    fun startScan(pastedUrl: String): SessionToken

    /**
     * Open a session for a peer to scan and publish a linking code for it. Returns immediately; the
     * code is on [linkingCode], and in the emitted [ExchangeV2Eve nt.SessionStarted], once bootstrap
     * completes.
     *
     * Starts in [ExchangeV2State.Bootstrapped], waiting for the peer's hello.
     *
     * The returned token ends this session, and only this one, via [cancel].
     */
    fun startPresent(): SessionToken

    /**
     * Tear down the active session. Suspends until done, so callers can sequence work after it
     * (e.g. sign-out, which invalidates the recovery code).
     */
    suspend fun cancel()

    /**
     * Tear down the session [token] was returned for, or drop its start if it has not run yet. A no-op
     * once a later start or cancel was called, so a caller that is late to clean up can't end a
     * session someone else started.
     */
    suspend fun cancel(token: SessionToken)

    /**
     * Drive the state machine with something that didn't come off the wire, such as the user
     * answering a confirmation prompt. Returns immediately, and a trigger the current state does not
     * allow aborts the session rather than being ignored.
     *
     * The returned [Job] is that work. Most callers can ignore it, but one about to end the session
     * must join it first, and never from code holding the runner's mutex.
     */
    fun localTrigger(trigger: LocalTrigger): Job
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealExchangeV2Runner @Inject constructor(
    private val smFactory: ExchangeV2StateMachineFactory,
    private val clock: ExchangeV2Clock,
    private val syncStore: SyncStore,
    private val jweCrypto: SyncJweCrypto,
    private val channel: ExchangeV2Channel,
    private val qrCode: ExchangeV2QrCode,
    private val recoveryCodeProvider: RecoveryCodeProvider,
    private val syncDeviceIds: SyncDeviceIds,
    private val advertisedExchangeV2Version: AdvertisedExchangeV2Version,
    private val syncFeature: SyncFeature,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : ExchangeV2Runner {

    private val _events = MutableSharedFlow<ExchangeV2Event>(
        replay = EVENT_BUFFER_SIZE,
        extraBufferCapacity = EVENT_BUFFER_SIZE,
    )
    override val events: SharedFlow<ExchangeV2Event> = _events.asSharedFlow()

    // Mutex serialises SM mutations + peer-state writes across the poll loop + user clicks.
    private val mutex = Mutex()

    // Bumped by every start and by [cancel]; a start runs only if no bump happened while it waited for [mutex].
    private val startGeneration = AtomicLong()

    @Volatile private var session: ExchangeV2StateMachine? = null

    @Volatile private var ownChannel: OwnChannelData? = null

    @Volatile private var ownData: OwnData? = null

    @Volatile private var peerChannel: PeerChannelData? = null

    @Volatile private var peerData: PeerData? = null

    @Volatile private var messagePollJob: Job? = null

    @Volatile private var syncTimeoutJob: Job? = null

    @Volatile private var lateJoinerDeadlineJob: Job? = null

    @Volatile private var sentOwnAvailability: Boolean = false

    @Volatile private var advertisedVersion: ExchangeProtocolVersion.V2 = BASELINE_PROTOCOL_VERSION

    @Volatile private var negotiatedVersion: ExchangeProtocolVersion.V2 = BASELINE_PROTOCOL_VERSION

    /**
     * Host-side messages arriving while the Joiner is still at the user-confirm prompt, buffered
     * and replayed on confirm (Joiner.Confirming → Joiner.Waiting) so the SM doesn't reject them
     * as implicit aborts. Cleared on cancel, terminal, or user-deny.
     */
    private val pendingJoinerWaitingMessages = mutableListOf<ExchangeV2Message>()

    override val currentState: ExchangeV2State? get() = session?.currentState
    override val pairingRole: PairingRole? get() = ownData?.role
    override val linkingCode: String? get() = ownData?.linkingCode
    override val canStartAsPresenter: Boolean get() = true
    override val peerName: String? get() = peerData?.name
    override val peerKind: String? get() = peerData?.kind
    override val protocolVersion: ExchangeProtocolVersion.V2 get() = negotiatedVersion

    // -----------------------------------------------------------------------
    // Entry points
    // -----------------------------------------------------------------------

    override fun startScan(pastedUrl: String): SessionToken {
        val generation = startGeneration.incrementAndGet()
        appScope.launch(dispatchers.io()) {
            mutex.withLock {
                if (isSupersededLocked(generation)) return@launch
                logcat { "Sync-ExchangeV2: startScan (parsing pasted URL)" }
                val parsed = qrCode.parse(pastedUrl)
                if (parsed !is ExchangeV2CodeParseResult.LinkingV2) {
                    emitSessionError("Pasted code is not a v2 linking code: $parsed")
                    return@launch
                }
                cancelLocked(ExchangeV2Message.Bye.Reason.Cancelled) // abandon any prior session
                ownData = OwnData(PairingRole.Scanner, linkingCode = null)
                peerChannel = PeerChannelData(parsed.channelId, parsed.publicKey)
                bootstrapLocked(PairingRole.Scanner)
                if (ownChannel == null) {
                    // bootstrap already emitted the error; just clear the half-set state
                    cancelLocked(ExchangeV2Message.Bye.Reason.Error)
                    return@launch
                }
                negotiatedVersion = negotiateProtocolVersion(parsed.version, PeerVersionSource.LinkingCode)
                // Scanner already knows the peer; SM starts directly in Negotiating.
                session = smFactory.create(
                    localUserId = syncStore.userId,
                    initialState = ExchangeV2State.Negotiating,
                )
                emitSessionStarted()
                if (!sendHello()) {
                    // sendHello already emitted a SessionError (incomplete state or HTTP status)
                    cancelLocked(ExchangeV2Message.Bye.Reason.Error)
                    return@launch
                }
                sendOwnAvailability()
                startPolling()
                startSessionTimer()
            }
        }
        return SessionToken(generation)
    }

    override fun startPresent(): SessionToken {
        val generation = startGeneration.incrementAndGet()
        appScope.launch(dispatchers.io()) {
            // No pre-flight account check: per spec §"Exchange Share Recovery Code" a Host without
            // an account creates one mid-flow ([sendRecoveryCodeResponse] at Host.Sending).
            mutex.withLock {
                if (isSupersededLocked(generation)) return@launch
                logcat { "Sync-ExchangeV2: startPresent (signedIn=${syncStore.userId != null})" }
                cancelLocked(ExchangeV2Message.Bye.Reason.Cancelled) // abandon any prior session
                bootstrapLocked(PairingRole.Presenter)
                val own = ownChannel ?: run {
                    // bootstrap already emitted the error; just clear the half-set state
                    cancelLocked(ExchangeV2Message.Bye.Reason.Error)
                    return@launch
                }
                val linkingCode = qrCode.buildLinkingCode(
                    channelId = own.id,
                    publicKeyBase64Url = own.keyPair.publicKeyBase64,
                    version = advertisedVersion,
                )
                ownData = OwnData(PairingRole.Presenter, linkingCode)
                // Presenter waits to receive hello before transitioning out of Bootstrapped.
                session = smFactory.create(
                    localUserId = syncStore.userId,
                    initialState = ExchangeV2State.Bootstrapped,
                )
                emitSessionStarted()
                startPolling()
                startSessionTimer()
            }
        }
        return SessionToken(generation)
    }

    /**
     * Caller must hold [mutex]. A start is superseded when a later start or [cancel] was called
     * before it got the lock; it must then do nothing, or it would open a session no caller owns.
     */
    private fun isSupersededLocked(generation: Long): Boolean {
        val superseded = generation != startGeneration.get()
        if (superseded) logcat { "Sync-ExchangeV2: start superseded before it ran; skipping" }
        return superseded
    }

    /**
     * Caller must hold [mutex]. Generates ephemeral keypair, allocates channel_id, and creates
     * the relay channel (with 409 retry). Sets [ownChannel] on success, and leaves it null on
     * error, in which case an error event was already emitted.
     */
    private fun bootstrapLocked(role: PairingRole) {
        advertisedVersion = advertisedExchangeV2Version.resolve()
        val keyPair = jweCrypto.generateRsaKeyPair(EXCHANGE_RSA_KEY_SIZE)
        repeat(MAX_CHANNEL_CREATE_RETRIES) { attempt ->
            val candidate = UUID.randomUUID().toString()
            val candidateSecret = generateChannelSecret()
            when (val r = channel.createChannel(candidate, candidateSecret)) {
                is Result.Success -> {
                    ownChannel = OwnChannelData(candidate, keyPair, candidateSecret)
                    logcat { "Sync-ExchangeV2: bootstrap as $role channel_id=$candidate" }
                    return
                }
                is Result.Error -> {
                    if (r.code == HTTP_CONFLICT) {
                        logcat { "Sync-ExchangeV2: channel_id $candidate already taken, retrying (${attempt + 1}/$MAX_CHANNEL_CREATE_RETRIES)" }
                    } else {
                        emitSessionError("Failed to create channel", SessionErrorKind.RelayChannelUnavailable)
                        return
                    }
                }
            }
        }
        emitSessionError(
            "Could not allocate unique channel_id after $MAX_CHANNEL_CREATE_RETRIES attempts",
            SessionErrorKind.RelayChannelUnavailable,
        )
        return
    }

    override suspend fun cancel() {
        startGeneration.incrementAndGet()
        // NonCancellable: teardown must finish even when the caller's coroutine is itself being
        // cancelled (e.g. the dispatcher cancels this from a flow's onCompletion).
        withContext(NonCancellable) { mutex.withLock { cancelLocked(ExchangeV2Message.Bye.Reason.Cancelled) } }
    }

    override suspend fun cancel(token: SessionToken) {
        val cancelGeneration = token.generation + 1
        if (!startGeneration.compareAndSet(token.generation, cancelGeneration)) return
        withContext(NonCancellable) {
            mutex.withLock {
                // A start called after the bump abandons this session itself, and may already have replaced it.
                if (startGeneration.get() == cancelGeneration) cancelLocked(ExchangeV2Message.Bye.Reason.Cancelled)
            }
        }
    }

    /**
     * Emit one error, then tear down. No-op if the session already ended, so a late timeout or poll error
     * can't produce an error if a session already completed.
     */
    private suspend fun failSession(
        reason: String,
        kind: SessionErrorKind = SessionErrorKind.Unknown,
        timeoutStage: TimeoutStage? = null,
    ) {
        withContext(NonCancellable) {
            mutex.withLock {
                failSessionLocked(reason, kind, timeoutStage)
            }
        }
    }

    /** Caller MUST hold [mutex]. Same as [failSession] but assumes the lock is already held — call
     *  this from paths already inside `mutex.withLock` (e.g. [processIncomingLocked]) to avoid the
     *  non-reentrant `Mutex` deadlocking on itself. */
    private fun failSessionLocked(
        reason: String,
        kind: SessionErrorKind = SessionErrorKind.Unknown,
        timeoutStage: TimeoutStage? = null,
    ) {
        if (session == null) return
        emitSessionError(reason, kind, timeoutStage)
        cancelLocked(ExchangeV2Message.Bye.Reason.Error)
    }

    /** Caller MUST hold [mutex]. The single teardown path, so field resets can't drift between
     *  call sites: stop the jobs, say [byeReason] to the peer, best-effort DELETE the channel,
     *  discard keys, clear all state. */
    private fun cancelLocked(byeReason: ExchangeV2Message.Bye.Reason) {
        if (session != null || messagePollJob != null) {
            emit(ExchangeV2Event.SessionEnded(clock.nowMs(), session?.currentState, byeReason))
        }
        messagePollJob?.cancel()
        messagePollJob = null
        lateJoinerDeadlineJob?.cancel()
        lateJoinerDeadlineJob = null
        syncTimeoutJob?.cancel()
        syncTimeoutJob = null
        val own = ownChannel
        if (own != null) {
            val peer = peerChannel
            val version = negotiatedVersion

            appScope.launch(dispatchers.io()) {
                // Sequenced before the DELETE so the peer can learn we've gone rather than
                // discovering it when its next write 404s. Sent once, never retried, and delivery
                // is never depended on.
                if (peer != null) {
                    runCatching { sendMessage(ExchangeV2Message.Bye.create(byeReason), own, peer, version) }
                }
                // Best-effort DELETE.
                runCatching { channel.deleteChannel(own.id, own.secret) }
            }
        }
        session = null
        ownChannel = null
        ownData = null
        peerChannel = null
        peerData = null
        advertisedVersion = BASELINE_PROTOCOL_VERSION
        negotiatedVersion = BASELINE_PROTOCOL_VERSION
        sentOwnAvailability = false
        pendingJoinerWaitingMessages.clear()
    }

    // -----------------------------------------------------------------------
    // Polling
    // -----------------------------------------------------------------------

    private fun startPolling() {
        val own = ownChannel ?: return
        messagePollJob = appScope.launch(dispatchers.io()) {
            try {
                // collect suspends per message so envelopes are handled in poll() seq order. A
                // message driving the SM terminal cancels this very poll job; that
                // self-cancellation surfaces as the CancellationException caught below.
                channel.poll(own.id, own.keyPair.privateKeyBase64, own.secret).collect { incoming ->
                    deliverIncomingMessage(incoming)
                }
            } catch (versionTooNew: EnvelopeVersionTooNew) {
                failSession("Peer requires protocol v${versionTooNew.version}; please update this app", SessionErrorKind.PeerProtocolTooNew)
            } catch (decryptFailure: EnvelopeDecryptFailure) {
                // Permanent — the cursor would just re-pull the same broken bytes forever.
                failSession(
                    "Couldn't decrypt a message from the peer (seq=${decryptFailure.seq}): " +
                        "${decryptFailure.cause?.message}. The keys probably don't match — try restarting pairing.",
                    SessionErrorKind.MessageDecryptionFailed,
                )
            } catch (gone: ChannelGone) {
                failSession("Poll got ${gone.status} — channel gone", SessionErrorKind.RelayChannelUnavailable)
            } catch (badRequest: PollBadRequest) {
                failSession("Poll rejected with ${badRequest.status} — malformed request", SessionErrorKind.MalformedRelayRequest)
            } catch (authDenied: PollAuthDenied) {
                failSession("Poll denied with ${authDenied.status} — auth or policy", SessionErrorKind.Unknown)
            } catch (cancellation: CancellationException) {
                throw cancellation // normal teardown (cancel() / scope cancellation) — let it propagate
            } catch (t: Throwable) {
                // Fail fast rather than dying silently and lingering until the 5-min timeout.
                logcat(ERROR) { "Sync-ExchangeV2: poll loop failed: ${t.message}" }
                failSession("Pairing failed: ${t.message}")
            }
        }
    }

    /**
     * Client-side session deadline. Per Transport TD 1214486492252757 §Session Lifecycle, abort the
     * session 5 minutes after the QR code is generated (a single fixed deadline, NOT reset by
     * activity). Cancelled when the session ends (terminal state or [cancel]) — which subsumes the
     * spec's per-event cancel conditions, since those all drive the SM to a terminal state.
     */
    private fun startSessionTimer() {
        syncTimeoutJob = appScope.launch(dispatchers.io()) {
            delay(SESSION_TIMEOUT)
            logcat { "Sync-ExchangeV2: session deadline ($SESSION_TIMEOUT) reached" }
            // Capture the phase we were stuck in before failSession() tears the state machine down
            val stage = mutex.withLock { session?.currentState?.toTimeoutStage() }
            failSession("Session timed out", kind = SessionErrorKind.SessionTimeout, timeoutStage = stage)
        }
    }

    /**
     * Host-side deadline for the Joiner's report. Elapsing here is not a failure, it just moves us
     * to [ExchangeV2State.Host.Unknown], where a late report is still accepted until the 5-minute
     * session deadline.
     */
    private fun startLateJoinerDeadlineLocked() {
        lateJoinerDeadlineJob?.cancel()
        lateJoinerDeadlineJob = appScope.launch(dispatchers.io()) {
            val deadline = lateJoinStatusDeadline()
            delay(deadline)
            mutex.withLock {
                // The report may have landed while we were waiting on the lock.
                if (session?.currentState != ExchangeV2State.Host.AwaitingStatus) return@withLock
                logcat { "Sync-ExchangeV2: join status deadline ($deadline) reached" }
                processLocalTriggerLocked(LocalTrigger.HostStatusDeadlineElapsed(deadline))
            }
        }
    }

    private fun lateJoinStatusDeadline(): Duration {
        val configured = runCatching {
            syncFeature.self().getSettings()?.let { settings ->
                JSONObject(settings)
                    .getLong(SETTING_JOIN_STATUS_DEADLINE_MS)
                    .milliseconds
                    .coerceIn(MIN_JOIN_STATUS_DEADLINE, MAX_JOIN_STATUS_DEADLINE)
            }
        }.getOrNull()
        return configured ?: DEFAULT_JOIN_STATUS_DEADLINE
    }

    /**
     * Map the state active at the moment the 5-min deadline fires into a [TimeoutStage].
     */
    private fun ExchangeV2State.toTimeoutStage(): TimeoutStage? = when (this) {
        ExchangeV2State.Bootstrapped -> TimeoutStage.WAITING_FOR_PEER_HELLO
        ExchangeV2State.Negotiating -> TimeoutStage.WAITING_FOR_PEER_STATUS
        ExchangeV2State.Host.Confirming, ExchangeV2State.Joiner.Confirming -> TimeoutStage.WAITING_FOR_CONFIRMATION
        ExchangeV2State.Host.Sending, ExchangeV2State.Joiner.Waiting -> TimeoutStage.WAITING_FOR_RECOVERY_CODE
        ExchangeV2State.Host.AwaitingStatus, ExchangeV2State.Host.Unknown, ExchangeV2State.Joiner.Joining -> TimeoutStage.LOGGING_IN
        else -> null
    }

    // -----------------------------------------------------------------------
    // Inbound message handling + orchestration
    // -----------------------------------------------------------------------

    internal suspend fun deliverIncomingMessage(message: ExchangeV2Message) {
        // Suspends until processing completes so the poll loop processes messages in wire order;
        // a fire-and-forget launch here would let a poll batch race to the SM out of sequence.
        mutex.withLock { processIncomingLocked(message) }
    }

    private fun processIncomingLocked(
        message: ExchangeV2Message,
        isReplayedFromBuffer: Boolean = false,
    ) {
        val sm = session ?: run {
            logcat { "Sync-ExchangeV2: deliverIncomingMessage ${message.messageType} rejected — no active session" }
            emitSessionError(
                "Received ${message.messageType} with no active pairing session",
                SessionErrorKind.PairingSessionNotReady,
            )
            return
        }

        if (message.protocolVersion > negotiatedVersion) {
            logcat {
                "Sync-ExchangeV2: dropping ${message.messageType}: " +
                    "requires ${message.protocolVersion.prettyPrint()}, session negotiated ${negotiatedVersion.prettyPrint()}"
            }
            emit(ExchangeV2Event.MessageRejected(clock.nowMs(), message, sm.currentState, RejectReason.TooHighProtocolDropped))
            return
        }

        // A replayed message already emitted MessageReceived when it first came off the wire.
        if (!isReplayedFromBuffer) {
            emit(ExchangeV2Event.MessageReceived(clock.nowMs(), message))
        }

        // Race guard: a Host with auto-approve enabled can finish sending its messages before
        // the Joiner's user has tapped Confirm. Stash them and replay after the SM enters Waiting.
        if (sm.currentState == ExchangeV2State.Joiner.Confirming && message.isJoinerWaitingPhase()) {
            logcat { "Sync-ExchangeV2: buffering ${message.messageType} (Joiner still in Confirming; will replay after user confirms)" }
            pendingJoinerWaitingMessages.add(message)
            return
        }

        // Hello is only valid as the first inbound message. Surface it as UnexpectedSecondHello for a precise error.
        if (message is ExchangeV2Message.Hello && sm.currentState != ExchangeV2State.Bootstrapped) {
            logcat { "Sync-ExchangeV2: unexpected hello in state ${sm.currentState} — aborting" }
            failSessionLocked("Unexpected hello received in state ${sm.currentState}", kind = SessionErrorKind.UnexpectedSecondHello)
            return
        }

        logcat { "Sync-ExchangeV2: deliverIncomingMessage ${message.messageType} in state ${sm.currentState}" }
        val result = sm.receive(message)
        emit(result.event)

        recordPeerContext(message)
        result.sideEffects.forEach { applySideEffectLocked(it) }

        if (canAutoElectRole(sm, message, result)) {
            autoElectRoleLocked(sm)
        }
        if (canSendOwnAvailability(sm)) {
            sendOwnAvailability()
        }

        if (sm.currentState.isTerminal()) onTerminalReachedLocked(sm.currentState, localTrigger = null, message)
    }

    /**
     * Execute one spec-defined [SideEffect] emitted by the state machine. Each effect maps
     * directly to a wire-protocol action or to a composite runner workflow (e.g.
     * [SideEffect.RequestRecoveryCodeShare] kicks off the fetch+send+advance dance).
     */
    private fun applySideEffectLocked(effect: SideEffect) {
        when (effect) {
            SideEffect.SendAwaitingConfirmation -> {
                logcat { "Sync-ExchangeV2: side effect → SendAwaitingConfirmation" }
                sendMessage(ExchangeV2Message.RecoveryCodeAwaitingConfirmation.create())
            }
            SideEffect.SendConfirmed -> {
                logcat { "Sync-ExchangeV2: side effect → SendConfirmed" }
                sendMessage(ExchangeV2Message.RecoveryCodeConfirmed.create())
            }
            SideEffect.SendDenied -> {
                logcat { "Sync-ExchangeV2: side effect → SendDenied" }
                sendMessage(ExchangeV2Message.RecoveryCodeDenied.create())
            }
            SideEffect.RequestRecoveryCodeShare -> {
                logcat { "Sync-ExchangeV2: side effect → RequestRecoveryCodeShare" }
                shareRecoveryCodeAndAdvanceLocked()
            }
            is SideEffect.SendRecoveryCodeDone -> {
                logcat { "Sync-ExchangeV2: side effect → SendRecoveryCodeDone(${effect.reason.value})" }
                sendMessage(ExchangeV2Message.RecoveryCodeDone.create(effect.reason))
            }
            SideEffect.AwaitJoinStatus -> {
                logcat { "Sync-ExchangeV2: side effect → AwaitJoinStatus" }
                startLateJoinerDeadlineLocked()
            }
        }
    }

    /**
     * Composite of [SideEffect.RequestRecoveryCodeShare]: fetch + send the recovery code
     * (or `recovery_code_unavailable` if it can't be produced), then advance the SM.
     */
    private fun shareRecoveryCodeAndAdvanceLocked() {
        appScope.launch(dispatchers.io()) {
            if (session == null) return@launch
            val responseOk = sendRecoveryCodeResponse()
            mutex.withLock {
                val s = session ?: return@withLock
                if (s.currentState != ExchangeV2State.Host.Sending) return@withLock
                val terminalTrigger = if (responseOk) {
                    LocalTrigger.HostSendComplete(negotiatedVersion)
                } else {
                    LocalTrigger.HostUnavailable
                }
                val r = s.localTrigger(terminalTrigger)
                emit(r.event)
                r.sideEffects.forEach { applySideEffectLocked(it) }
                if (s.currentState.isTerminal()) onTerminalReachedLocked(s.currentState, terminalTrigger, peerTrigger = null)
            }
        }
    }

    /**
     * Only the success-path messages get buffered when received during Joiner.Confirming:
     * if the peer is telling us they're aborting (denied / unavailable), we let the SM act on
     * that immediately rather than holding the prompt open over a dead session.
     */
    private fun ExchangeV2Message.isJoinerWaitingPhase(): Boolean = when (this) {
        is ExchangeV2Message.RecoveryCodeAwaitingConfirmation,
        is ExchangeV2Message.RecoveryCodeConfirmed,
        is ExchangeV2Message.RecoveryCodeResponse,
        -> true
        else -> false
    }

    private fun recordPeerContext(message: ExchangeV2Message) {
        when (message) {
            is ExchangeV2Message.Hello -> {
                peerChannel = PeerChannelData(message.channelId, message.publicKey)
                negotiatedVersion = negotiateProtocolVersion(message.version, PeerVersionSource.HelloMessage)
            }
            is ExchangeV2Message.RecoveryCodeAvailable -> {
                peerData = PeerData(message.userId, message.kind, message.name)
            }
            is ExchangeV2Message.RecoveryCodeRequest -> {
                peerData = PeerData(userId = null, message.kind, message.name)
            }
            else -> Unit
        }
    }

    /**
     * Can we auto-elect a role now? Requires an accepted transition, SM in Negotiating, and a
     * peer availability message ([ExchangeV2Message.RecoveryCodeAvailable]/[ExchangeV2Message.RecoveryCodeRequest])
     * carrying peer kind/userId.
     */
    private fun canAutoElectRole(
        sm: ExchangeV2StateMachine,
        message: ExchangeV2Message,
        receiveResult: TransitionResult,
    ): Boolean {
        if (receiveResult.outcome !is TransitionOutcome.Accepted) return false
        if (sm.currentState != ExchangeV2State.Negotiating) return false
        if (message !is ExchangeV2Message.RecoveryCodeAvailable &&
            message !is ExchangeV2Message.RecoveryCodeRequest
        ) {
            return false
        }
        return true
    }

    /**
     * Perform auto-election (preconditions via [canAutoElectRole]). Drives the SM via
     * [LocalTrigger.RoleElected], emits the transition event, and runs its side effects.
     */
    private fun autoElectRoleLocked(sm: ExchangeV2StateMachine) {
        val elected = electRole() ?: run {
            logcat { "Sync-ExchangeV2: cannot auto-elect role yet (role=${ownData?.role}, peerKind=${peerData?.kind})" }
            return
        }
        emit(
            ExchangeV2Event.RoleElected(
                timestampMs = clock.nowMs(),
                role = elected,
                ownPairingRole = ownData?.role,
                ownSignedIn = syncStore.userId != null,
                ownKind = OWN_DEVICE_KIND,
                peerKind = peerData?.kind,
                peerSignedIn = peerData?.userId != null,
            ),
        )
        val electResult = sm.localTrigger(LocalTrigger.RoleElected(elected))
        emit(electResult.event)
        electResult.sideEffects.forEach { applySideEffectLocked(it) }
    }

    /**
     * True when we should send our own availability/request now: SM is in Negotiating, peer
     * has been identified, and we haven't sent already.
     */
    private fun canSendOwnAvailability(sm: ExchangeV2StateMachine): Boolean {
        if (sentOwnAvailability) return false
        if (sm.currentState != ExchangeV2State.Negotiating) return false
        if (peerChannel == null) return false
        return true
    }

    private fun electRole(): Role? {
        val peerData = peerData ?: return null
        val ownData = ownData ?: return null
        val ownUserId = syncStore.userId

        return when {
            ownUserId != null && peerData.userId == null -> Role.Host
            ownUserId == null && peerData.userId != null -> Role.Joiner
            OWN_DEVICE_KIND == "ddg" && peerData.kind == "3party" -> Role.Host
            OWN_DEVICE_KIND == "3party" && peerData.kind == "ddg" -> Role.Joiner
            ownData.role == PairingRole.Presenter -> Role.Host
            else -> Role.Joiner
        }
    }

    // -----------------------------------------------------------------------
    // Local triggers — drive SM + send outbound messages on Host transitions
    // -----------------------------------------------------------------------

    override fun localTrigger(trigger: LocalTrigger): Job =
        appScope.launch(dispatchers.io()) {
            mutex.withLock { processLocalTriggerLocked(trigger) }
        }

    private fun processLocalTriggerLocked(trigger: LocalTrigger) {
        val sm = session ?: run {
            logcat { "Sync-ExchangeV2: localTrigger $trigger ignored — no active session" }
            return
        }
        logcat { "Sync-ExchangeV2: localTrigger $trigger in state ${sm.currentState}" }
        val priorState = sm.currentState
        val result = sm.localTrigger(trigger)
        emit(result.event)
        result.sideEffects.forEach { applySideEffectLocked(it) }
        if (priorState == ExchangeV2State.Joiner.Confirming) {
            replayBufferedJoinerMessagesLocked(newState = sm.currentState)
        }
        if (sm.currentState.isTerminal()) onTerminalReachedLocked(sm.currentState, trigger, peerTrigger = null)
    }

    /** On a terminal SM state, tear down via [cancelLocked]. Caller holds [mutex]. */
    private fun onTerminalReachedLocked(
        terminalState: ExchangeV2State,
        localTrigger: LocalTrigger?,
        peerTrigger: ExchangeV2Message?,
    ) {
        logcat { "Sync-ExchangeV2: session reached terminal state $terminalState, tearing down" }
        cancelLocked(computeByeReason(terminalState, localTrigger, peerTrigger))
    }

    /**
     * Per Messages spec 1216906886019334: `done` is nothing left to do, `cancelled` is the user
     * backing out, `error` is a local failure. The trigger is checked first because the same
     * terminal is reachable both ways: a denied prompt and a protocol error both land on
     * [ExchangeV2State.Host.Aborted] / [ExchangeV2State.Joiner.AbortedLocal]. A teardown answering
     * the peer's own `bye` is not a local failure either, even when it lands on an error terminal:
     * the peer left and there is simply nothing left to do.
     */
    private fun computeByeReason(
        state: ExchangeV2State,
        localTrigger: LocalTrigger?,
        peerTrigger: ExchangeV2Message?,
    ): ExchangeV2Message.Bye.Reason = when {
        localTrigger in CANCELLED_BYE_TRIGGERS -> ExchangeV2Message.Bye.Reason.Cancelled
        peerTrigger is ExchangeV2Message.Bye -> ExchangeV2Message.Bye.Reason.Done
        state in ERROR_BYE_STATES -> ExchangeV2Message.Bye.Reason.Error
        else -> ExchangeV2Message.Bye.Reason.Done
    }

    /**
     * Caller must have come from [ExchangeV2State.Joiner.Confirming]. On confirm (→ Joiner.Waiting)
     * replay buffered host-side messages; on any other exit discard them.
     */
    private fun replayBufferedJoinerMessagesLocked(newState: ExchangeV2State) {
        if (pendingJoinerWaitingMessages.isEmpty()) return
        if (newState == ExchangeV2State.Joiner.Waiting) {
            val buffered = pendingJoinerWaitingMessages.toList()
            pendingJoinerWaitingMessages.clear()
            logcat { "Sync-ExchangeV2: replaying ${buffered.size} buffered Joiner message(s) now that user confirmed" }
            for (m in buffered) {
                processIncomingLocked(m, isReplayedFromBuffer = true)
                if (session == null) return // terminal reached, stop replay
            }
        } else {
            logcat { "Sync-ExchangeV2: discarding ${pendingJoinerWaitingMessages.size} buffered Joiner message(s) (user denied)" }
            pendingJoinerWaitingMessages.clear()
        }
    }

    // -----------------------------------------------------------------------
    // Outbound message helpers
    // -----------------------------------------------------------------------

    /** Returns true if hello reached the relay; false signals a fatal abort to the caller. */
    private fun sendHello(): Boolean {
        if (ownChannel == null || peerChannel == null) {
            emitSessionError("Cannot send hello — pairing session state is incomplete", SessionErrorKind.PairingSessionNotReady)
            return false
        }
        return sendMessage(ExchangeV2Message.Hello.TYPE) { own, _ ->
            ExchangeV2Message.Hello.create(
                channelId = own.id,
                publicKey = own.keyPair.publicKeyBase64,
                version = advertisedVersion,
            )
        }
    }

    private fun sendOwnAvailability() {
        if (sentOwnAvailability) return

        val userId = syncStore.userId
        val deviceName = syncDeviceIds.deviceName()
        val message = if (userId != null) {
            ExchangeV2Message.RecoveryCodeAvailable.create(
                userId = userId,
                name = deviceName,
                kind = OWN_DEVICE_KIND,
            )
        } else {
            ExchangeV2Message.RecoveryCodeRequest.create(
                name = deviceName,
                kind = OWN_DEVICE_KIND,
            )
        }
        sentOwnAvailability = sendMessage(message)
        // Re-elect in case the peer's availability arrived before we sent ours.
        // REVIEW: likely unreachable under eager-send ordering — confirm against the ordering spec
        // (Unified Algorithm 1214739740392701) and delete if dead.
        val sm = session ?: return
        if (sm.currentState == ExchangeV2State.Negotiating && peerData != null) {
            autoElectRoleLocked(sm)
        }
    }

    /**
     * Send `recovery_code_response` carrying a real recovery code. Returns true on success;
     * false if we couldn't produce a code (in which case we've already sent
     * `recovery_code_unavailable` to the peer + emitted a SessionError event, and the SM
     * should be driven to [ExchangeV2State.Host.Aborted] rather than Done).
     */
    private suspend fun sendRecoveryCodeResponse(): Boolean {
        if (peerChannel == null) return false
        val peerKind = peerData?.kind
        // Recovery code per peer kind. Per spec §"Exchange Share Recovery Code": create the host
        // account if absent; extend it with a 3party credential when peer is 3party. Provisioning
        // failure falls through to recovery_code_unavailable below.
        // peerKind is set during role election; reaching Host.Sending without it means something
        // upstream is broken — bail rather than silently assuming ddg.
        val codeResult = when (peerKind) {
            "ddg" -> provisionForDdgPeer()
            "3party" -> provisionForThirdPartyPeer()
            null -> Result.Error(reason = "Host.Sending reached without a known peer kind")
            else -> Result.Error(reason = "Unsupported peer kind '$peerKind'")
        }
        return when (codeResult) {
            is Result.Success -> {
                val recoveryCode = codeResult.data
                // Propagate the send result
                sendMessage(ExchangeV2Message.RecoveryCodeResponse.create(recoveryCode))
            }
            is Result.Error -> {
                logcat(ERROR) { "Sync-ExchangeV2: recovery code unavailable for peerKind=$peerKind: ${codeResult.reason}" }
                sendMessage(ExchangeV2Message.RecoveryCodeUnavailable.create())
                emitSessionError(
                    "Couldn't generate a recovery code: ${codeResult.reason}",
                    SessionErrorKind.RecoveryCodePreparationFailed,
                )
                // No code went out, so the Host aborts regardless of whether the peer got told.
                false
            }
        }
    }

    private fun provisionForDdgPeer(): Result<String> =
        when (val provision = recoveryCodeProvider.createDdgAccountIfNeeded()) {
            is Result.Success -> {
                logcat { "Sync-ExchangeV2: ddg account ready, fetching ddg recovery code" }
                recoveryCodeProvider.getDdgRecoveryCode()
            }
            is Result.Error -> {
                logcat(ERROR) { "Sync-ExchangeV2: failed to provision ddg account: ${provision.reason}" }
                Result.Error(reason = "Couldn't create a sync account: ${provision.reason}")
            }
        }

    private suspend fun provisionForThirdPartyPeer(): Result<String> {
        when (val ddg = recoveryCodeProvider.createDdgAccountIfNeeded()) {
            is Result.Success -> Unit
            is Result.Error -> {
                logcat(ERROR) { "Sync-ExchangeV2: failed to provision ddg account for 3party flow: ${ddg.reason}" }
                return Result.Error(reason = "Couldn't create a sync account: ${ddg.reason}")
            }
        }
        when (val extend = recoveryCodeProvider.createThirdPartyCredentialIfNeeded()) {
            is Result.Success -> Unit
            is Result.Error -> {
                logcat(ERROR) { "Sync-ExchangeV2: failed to extend account with 3party credential: ${extend.reason}" }
                return Result.Error(reason = "Couldn't extend account with 3party credential: ${extend.reason}")
            }
        }
        logcat { "Sync-ExchangeV2: ddg account + 3party credential ready, fetching 3party recovery code" }
        return recoveryCodeProvider.getThirdPartyRecoveryCode()
    }

    private fun sendMessage(
        message: ExchangeV2Message,
        ownChannel: OwnChannelData? = this.ownChannel,
        peerChannel: PeerChannelData? = this.peerChannel,
        negotiatedVersion: ExchangeProtocolVersion.V2 = this.negotiatedVersion,
    ): Boolean {
        return sendMessage(message.messageType, ownChannel, peerChannel, negotiatedVersion) { _, _ -> message }
    }

    private fun sendMessage(
        messageType: String,
        ownChannel: OwnChannelData? = this.ownChannel,
        peerChannel: PeerChannelData? = this.peerChannel,
        negotiatedVersion: ExchangeProtocolVersion.V2 = this.negotiatedVersion,
        message: (OwnChannelData, PeerChannelData) -> ExchangeV2Message,
    ): Boolean {
        if (ownChannel == null || peerChannel == null) {
            emit(ExchangeV2Event.MessageNotSent(clock.nowMs(), NotSentReason.OwnChannelNotConfigured, messageType, message = null))
            return false
        }

        val message = message(ownChannel, peerChannel)
        if (message.protocolVersion > negotiatedVersion) {
            emit(ExchangeV2Event.MessageNotSent(clock.nowMs(), NotSentReason.TooHighProtocol(negotiatedVersion), messageType, message))
            return false
        }

        return when (val r = channel.sendMessage(message, peerChannel.id, peerChannel.publicKey, ownChannel.id, ownChannel.secret)) {
            is Result.Success -> {
                recordSentMessage(message)
                true
            }
            is Result.Error -> {
                emit(ExchangeV2Event.MessageNotSent(clock.nowMs(), NotSentReason.HttpError(r.code), message.messageType, message))
                if (messageType != ExchangeV2Message.Bye.TYPE) {
                    emitSessionError("Failed to send message '$messageType' to peer over channel (${r.code})", r.code.toSendFailureKind())
                }
                false
            }
        }
    }

    /**
     * Map HTTP status returned by [ExchangeV2Channel.sendMessage] into a [SessionErrorKind]
     * Allows us to differentiate between a peer-channel-gone (404/410), client-side malformed body (400), and a generic transport failure
     */
    private fun Int.toSendFailureKind(): SessionErrorKind = when (this) {
        404, 410 -> SessionErrorKind.RelayChannelUnavailable
        400 -> SessionErrorKind.MalformedRelayRequest
        else -> SessionErrorKind.Unknown
    }

    internal fun recordSentMessage(message: ExchangeV2Message) {
        emit(ExchangeV2Event.MessageSent(clock.nowMs(), message))
    }

    // -----------------------------------------------------------------------
    // Event emission
    // -----------------------------------------------------------------------

    private fun emit(event: ExchangeV2Event) {
        when (event) {
            is ExchangeV2Event.SessionStarted -> {
                logcat {
                    val codeLine = event.linkingCode?.let { " linkingCode=$it" } ?: ""
                    "Sync-ExchangeV2: session started role=${event.pairingRole} channel_id=${event.ownChannelId}$codeLine"
                }
            }

            is ExchangeV2Event.VersionNegotiated -> {
                logcat {
                    "Sync-ExchangeV2: negotiated protocol version: ${event.negotiatedVersion.prettyPrint()}, " +
                        "our version: ${event.ourVersion.prettyPrint()}, peer version: ${event.peerVersion.prettyPrint()}"
                }
            }

            is ExchangeV2Event.RoleElected -> {
                logcat {
                    "Sync-ExchangeV2: role elected ${event.role} " +
                        "(own role=${event.ownPairingRole}, own signedIn=${event.ownSignedIn}, own kind=${event.ownKind}, " +
                        "peer kind=${event.peerKind}, peer signedIn=${event.peerSignedIn})"
                }
            }

            is ExchangeV2Event.Transition -> {
                logcat {
                    "Sync-ExchangeV2: transition ${event.from} → ${event.to} " +
                        "(trigger=${event.trigger?.messageType ?: event.localTrigger})"
                }
            }

            is ExchangeV2Event.MessageSent -> {
                logcat { "Sync-ExchangeV2: sent ${event.message.messageType}" }
            }

            is ExchangeV2Event.MessageNotSent -> {
                logcat { "Sync-ExchangeV2: not sent ${event.messageType} reason=${event.reason}" }
            }

            is ExchangeV2Event.MessageReceived -> {
                logcat { "Sync-ExchangeV2: received ${event.message.messageType}" }
            }

            is ExchangeV2Event.MessageRejected -> {
                logcat { "Sync-ExchangeV2: rejected ${event.message.messageType} in ${event.state} reason=${event.reason}" }
            }

            is ExchangeV2Event.SessionError -> {
                logcat(ERROR) { "Sync-ExchangeV2: session error: ${event.message}" }
            }

            is ExchangeV2Event.SessionEnded -> {
                logcat { "Sync-ExchangeV2: session ended lastState=${event.lastState} bye=${event.byeReason.value}" }
            }
        }
        _events.tryEmit(event)
    }

    private fun emitSessionStarted() {
        val ch = ownChannel?.id ?: return
        val own = ownData ?: return
        emit(ExchangeV2Event.SessionStarted(clock.nowMs(), own.role, ch, own.linkingCode))
    }

    private fun emitSessionError(
        message: String,
        kind: SessionErrorKind = SessionErrorKind.Unknown,
        timeoutStage: TimeoutStage? = null,
    ) {
        emit(ExchangeV2Event.SessionError(clock.nowMs(), message, kind, timeoutStage))
    }

    private fun ExchangeV2State.isTerminal(): Boolean = when (this) {
        ExchangeV2State.SameAccountAbort,
        ExchangeV2State.Aborted,
        ExchangeV2State.Host.Aborted,
        ExchangeV2State.Host.Done,
        ExchangeV2State.Joiner.AbortedLocal,
        ExchangeV2State.Joiner.AbortedByHost,
        ExchangeV2State.Joiner.Done,
        ExchangeV2State.Joiner.JoinFailed,
        -> true
        else -> false
    }

    private fun negotiateProtocolVersion(
        peerVersion: ExchangeProtocolVersion,
        peerSource: PeerVersionSource,
    ): ExchangeProtocolVersion.V2 {
        val ourVersion = advertisedVersion
        val negotiatedVersion = when (peerVersion) {
            is ExchangeProtocolVersion.V2 -> minOf(ourVersion, peerVersion)
            else -> BASELINE_PROTOCOL_VERSION
        }
        emit(ExchangeV2Event.VersionNegotiated(clock.nowMs(), peerSource, peerVersion, advertisedVersion, negotiatedVersion))
        return negotiatedVersion
    }

    private fun generateChannelSecret(): String {
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(jweCrypto.generateSecureBytes(CHANNEL_SECRET_SIZE))
    }

    companion object {
        // RSA modulus size (bits) for the v2 exchange pairing keypair.
        private const val EXCHANGE_RSA_KEY_SIZE = 2048

        // Channel authorization secret size for the v2 exchange transport layer.
        private const val CHANNEL_SECRET_SIZE = 32

        // Max count ExchangeV2Event held in buffer that will be replayed to consumers.
        private const val EVENT_BUFFER_SIZE = 100

        // Transport TD 1214486492252757 §Session Lifecycle: 5-minute client session deadline.
        private val SESSION_TIMEOUT = 5.minutes

        // Spec 1216906888491126 §"Account join status": 30 seconds, remotely tunable.
        private const val SETTING_JOIN_STATUS_DEADLINE_MS = "joinStatusDeadlineMs"
        private val DEFAULT_JOIN_STATUS_DEADLINE = 30.seconds
        private val MIN_JOIN_STATUS_DEADLINE = 5.seconds
        private val MAX_JOIN_STATUS_DEADLINE = 2.minutes

        // Android is always a ddg-kind device.
        private const val OWN_DEVICE_KIND = "ddg"
        private const val MAX_CHANNEL_CREATE_RETRIES = 3
        private const val HTTP_CONFLICT = 409

        private val BASELINE_PROTOCOL_VERSION get() = ExchangeProtocolVersion.V2_0

        // Triggers that make a terminal state a user cancellation rather than a failure.
        private val CANCELLED_BYE_TRIGGERS: Set<LocalTrigger> = setOf(
            LocalTrigger.UserDeniedHost,
            LocalTrigger.UserDeniedJoiner,
        )

        // Terminal states we only reach because something went wrong on this device.
        private val ERROR_BYE_STATES: Set<ExchangeV2State> = setOf(
            ExchangeV2State.Aborted,
            ExchangeV2State.Host.Aborted,
            ExchangeV2State.Joiner.AbortedLocal,
            ExchangeV2State.Joiner.JoinFailed,
        )
    }
}

/** Identifies one [ExchangeV2Runner.startScan] or [ExchangeV2Runner.startPresent] call. */
@JvmInline
value class SessionToken internal constructor(internal val generation: Long)

private data class OwnChannelData(
    val id: String,
    val keyPair: RsaKeyPair,
    val secret: String?,
)

private data class OwnData(
    val role: PairingRole,
    val linkingCode: String?,
)

private data class PeerChannelData(
    val id: String,
    val publicKey: String,
)

private data class PeerData(
    val userId: String?,
    val kind: String,
    val name: String,
)
