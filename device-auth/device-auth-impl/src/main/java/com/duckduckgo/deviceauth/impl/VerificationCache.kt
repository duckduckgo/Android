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

package com.duckduckgo.deviceauth.impl

import com.duckduckgo.deviceauth.api.AuthScope
import kotlinx.coroutines.Job
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeSource

internal class VerificationCache(
    private val isDeviceLocked: () -> Boolean,
    private val timeSource: TimeSource.WithComparableMarks,
    private val keptScopes: Set<AuthScope>,
    private val savedVerifications: SavedVerifications,
    elapsedSinceBoot: () -> Duration,
    private val onDiscardAll: () -> Unit,
) {
    private val verifications = mutableMapOf<AuthScope, Verification>()
    private val firstBackgroundsAfterVerification = mutableMapOf<AuthScope, ComparableTimeMark>()
    private val requiredVerificationStarts = mutableMapOf<AuthScope, ComparableTimeMark>()
    private var lastTimestamp = timeSource.markNow() - 1.nanoseconds
    private var version = 0L
    private var lockEpoch = 0L
    private val bootedAt = timeSource.markNow() - elapsedSinceBoot()
    private val restore: Job? = if (keptScopes.isNotEmpty()) savedVerifications.read(::restoreSavedVerifications) else null

    suspend fun awaitRestore() {
        restore?.join()
    }

    /** Returns true if an earlier verification satisfies [configuration]. [holder] then holds it if it is the scope's own. */
    fun reuse(configuration: AuthScope.Configuration, holder: Job): Boolean {
        val selected = selectVerification(configuration) ?: return false
        return synchronized(this) {
            if (checkDeviceLock() || selected.version != version) return false
            if (selected.verification.scope == configuration.scope) addHolder(configuration.scope, holder)
            true
        }
    }

    @Synchronized
    fun beginVerification(scope: AuthScope, isRequired: Boolean): VerificationAttempt? {
        if (checkDeviceLock()) return null
        if (isRequired) requiredVerificationStarts[scope] = nextTimestamp()
        firstBackgroundsAfterVerification.remove(scope)
        if (verifications.remove(scope) != null || isRequired) version++
        if (scope in keptScopes) savedVerifications.delete(scope)
        return VerificationAttempt(lockEpoch)
    }

    @Synchronized
    fun completeVerification(attempt: VerificationAttempt): CompletedVerification? {
        if (checkDeviceLock() || attempt.lockEpoch != lockEpoch) return null
        return CompletedVerification(version, nextTimestamp())
    }

    @Synchronized
    fun recordVerification(scope: AuthScope, completed: CompletedVerification, holder: Job): Boolean {
        if (checkDeviceLock() || completed.version != version) return false
        verifications[scope] = Verification(scope, completed.verifiedAt, holders = setOf(holder))
        firstBackgroundsAfterVerification.remove(scope)
        version++
        if (scope in keptScopes) savedVerifications.write(scope, completed.verifiedAt - bootedAt)
        return true
    }

    @Synchronized
    fun onAppBackgrounded() {
        val backgroundedAt = nextTimestamp()
        verifications.keys.forEach { firstBackgroundsAfterVerification.putIfAbsent(it, backgroundedAt) }
        version++
    }

    @Synchronized
    fun onDeviceLocked() {
        lockEpoch++
        discardAll()
    }

    /** Discards every scope's verification and runs [onDiscardAll]. */
    @Synchronized
    fun discardAll() {
        version++
        verifications.clear()
        firstBackgroundsAfterVerification.clear()
        requiredVerificationStarts.clear()
        keptScopes.forEach(savedVerifications::delete)
        onDiscardAll()
    }

    @Synchronized
    private fun restoreSavedVerifications(saved: Map<AuthScope, Duration>) {
        val now = timeSource.markNow()
        val lockedSinceStart = lockEpoch != 0L
        for ((scope, verifiedSinceBoot) in saved) {
            val verifiedAt = bootedAt + verifiedSinceBoot
            if (!lockedSinceStart && scope in keptScopes && verifiedAt <= now) {
                verifications[scope] = Verification(scope, verifiedAt, restored = true)
                firstBackgroundsAfterVerification[scope] = verifiedAt
                version++
            } else {
                savedVerifications.delete(scope)
            }
        }
    }

    private fun addHolder(scope: AuthScope, holder: Job) {
        val verification = verifications[scope] ?: return
        verifications[scope] = verification.copy(holders = verification.holders.filterTo(mutableSetOf()) { it.isActive } + holder)
    }

    private fun selectVerification(configuration: AuthScope.Configuration): Selected? {
        val scope = configuration.scope
        val snapshot = snapshot() ?: return null
        val requiredVerificationStart = snapshot.requiredVerificationStarts[scope]
        return snapshot.verifications.values
            .filter { requiredVerificationStart == null || it.verifiedAt > requiredVerificationStart }
            .sortedWith(compareByDescending<Verification> { it.scope == scope }.thenByDescending { it.verifiedAt })
            .firstOrNull { verification ->
                val maxAge = configuration.maxAgeFor(verification)
                maxAge != null &&
                    snapshot.age(verification) < maxAge &&
                    !snapshot.backgroundRequiresVerification(configuration, verification)
            }
            ?.let { Selected(it, snapshot.version) }
    }

    @Synchronized
    private fun snapshot(): Snapshot? {
        if (checkDeviceLock()) return null
        return Snapshot(
            now = maxOf(timeSource.markNow(), lastTimestamp),
            verifications = verifications.toMap(),
            firstBackgroundsAfterVerification = firstBackgroundsAfterVerification.toMap(),
            requiredVerificationStarts = requiredVerificationStarts.toMap(),
            version = version,
        )
    }

    private fun nextTimestamp(): ComparableTimeMark {
        // Preserve the order of lifecycle events and prompt callbacks that read the same clock tick.
        lastTimestamp = maxOf(timeSource.markNow(), lastTimestamp + 1.nanoseconds)
        return lastTimestamp
    }

    private fun checkDeviceLock(): Boolean {
        if (!isDeviceLocked()) return false
        onDeviceLocked()
        return true
    }

    private fun AuthScope.Configuration.maxAgeFor(verification: Verification): Duration? {
        if (verification.scope != scope) return trustedScopes[verification.scope].takeUnless { verification.restored }
        val heldOrNot = if (verification.isHeld()) maxAgeWhileHeld else minOf(maxAge, maxAgeWhileHeld)
        return if (verification.restored) minOf(heldOrNot, maxAge, maxAgeAfterRestart) else heldOrNot
    }

    data class VerificationAttempt(val lockEpoch: Long)

    data class CompletedVerification(val version: Long, val verifiedAt: ComparableTimeMark)

    /**
     * A verification in [scope]. [holders] are the owner jobs of the authenticators of [scope] that obtained it. It is
     * held while one of them is active. A [restored] verification was saved before the app's process restarted.
     */
    data class Verification(
        val scope: AuthScope,
        val verifiedAt: ComparableTimeMark,
        val restored: Boolean = false,
        val holders: Set<Job> = emptySet(),
    ) {
        fun isHeld(): Boolean = holders.any { it.isActive }
    }

    private class Selected(val verification: Verification, val version: Long)

    private class Snapshot(
        val now: ComparableTimeMark,
        val verifications: Map<AuthScope, Verification>,
        val firstBackgroundsAfterVerification: Map<AuthScope, ComparableTimeMark>,
        val requiredVerificationStarts: Map<AuthScope, ComparableTimeMark>,
        val version: Long,
    ) {
        fun age(verification: Verification): Duration = now - verification.verifiedAt

        fun backgroundRequiresVerification(configuration: AuthScope.Configuration, verification: Verification): Boolean {
            val firstBackground = firstBackgroundsAfterVerification[verification.scope] ?: return false
            if (verification.scope != configuration.scope) return true
            return now - firstBackground >= configuration.maxAgeAfterBackground
        }
    }
}
