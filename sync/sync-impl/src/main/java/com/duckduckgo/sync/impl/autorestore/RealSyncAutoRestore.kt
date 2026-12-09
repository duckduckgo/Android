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

package com.duckduckgo.sync.impl.autorestore

import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.devicemigration.api.DeviceMigration
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.api.SyncAutoRestore
import com.duckduckgo.sync.impl.Result
import com.duckduckgo.sync.impl.SyncAccountRepository
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters
import com.duckduckgo.sync.impl.pixels.SyncPixels
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_DEVICE_TRANSFER_RESTORE
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_ONBOARDING_RESTORE
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupFailureReason
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupMode
import com.duckduckgo.sync.impl.pixels.toSetupFailureReason
import com.duckduckgo.sync.impl.wideevents.SyncSetupWideEvent
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import logcat.logcat
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<SyncAutoRestore>())
@ContributesBinding(AppScope::class, binding = binding<SyncOnboardingRestoreState>())
class RealSyncAutoRestore @Inject constructor(
    private val manager: SyncAutoRestoreManager,
    private val syncAccountRepository: SyncAccountRepository,
    private val syncPixels: SyncPixels,
    private val syncSetupWideEvent: SyncSetupWideEvent,
    private val deviceMigration: DeviceMigration,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val dispatcherProvider: DispatcherProvider,
) : SyncAutoRestore, SyncOnboardingRestoreState {

    @Volatile private var restoreTimestamp: Long? = null

    override suspend fun canRestore(): Boolean {
        return withContext(dispatcherProvider.io()) {
            manager.retrieveRecoveryPayload() != null
        }
    }

    override fun restoreSyncAccount() {
        appScope.launch(dispatcherProvider.io()) {
            try {
                logcat { "Sync-Recovery: restoreSyncAccount called" }

                val payload = manager.retrieveRecoveryPayload()
                if (payload == null) {
                    logcat(LogPriority.WARN) { "Sync-Recovery: no recovery key found in persistent storage" }
                    return@launch
                }

                logcat { "Sync-Recovery: recovery key retrieved, attempting login" }
                syncSetupWideEvent.onUnifiedFlowStarted(restoreLaunchSource(), SetupMode.RECOVERY)
                syncSetupWideEvent.onUnifiedSyncPreparationStarted()

                val parsedCode = syncAccountRepository.parseSyncAuthCode(payload.recoveryCode)
                when (val result = syncAccountRepository.processCode(parsedCode, existingDeviceId = payload.deviceId)) {
                    is Result.Success -> {
                        logcat(LogPriority.INFO) { "Sync-Recovery: account restored successfully" }
                        restoreTimestamp = System.currentTimeMillis()
                        syncSetupWideEvent.onUnifiedSessionRestored()
                        syncPixels.fireAutoRestoreSuccess(SyncPixelParameters.AUTO_RESTORE_SOURCE_ONBOARDING)
                        val signedInDeviceId = syncAccountRepository.getAccountInfo().deviceId.ifEmpty { payload.deviceId }
                        manager.saveAutoRestoreData(payload.recoveryCode, signedInDeviceId)
                    }
                    is Result.Error -> {
                        logcat(LogPriority.WARN) { "Sync-Recovery: restore failed - code=${result.code}, reason=${result.reason}" }
                        syncSetupWideEvent.onUnifiedSessionRestoreFailed(result.code.toSetupFailureReason())
                        syncPixels.fireAutoRestoreFailure(
                            source = SyncPixelParameters.AUTO_RESTORE_SOURCE_ONBOARDING,
                            errorCode = result.code.toString(),
                            errorMessage = result.reason,
                        )
                    }
                }
            } catch (t: Throwable) {
                coroutineContext.ensureActive()
                syncSetupWideEvent.onUnifiedSessionRestoreFailed(SetupFailureReason.UNEXPECTED_FAILURE)
                logcat(LogPriority.ERROR) { "Sync-Recovery: unexpected error during restore - ${t.message}" }
            }
        }
    }

    // Only the device transfer restorer and the new user onboarding call us. On a transferred install with the migration
    // experience on, onboarding runs the migration plan instead of offering a restore, so this check tells the two apart
    // without asking callers to pass their source through the public API. If onboarding ever offers a restore on such
    // an install, we would report that tap as a device transfer restore.
    private suspend fun restoreLaunchSource(): String {
        val isDeviceTransfer = deviceMigration.isMigratedInstall() && deviceMigration.isMigrationExperienceEnabled()
        return if (isDeviceTransfer) LAUNCH_SOURCE_DEVICE_TRANSFER_RESTORE else LAUNCH_SOURCE_ONBOARDING_RESTORE
    }

    override fun autoRestoredTimestamp(): Long? = restoreTimestamp
}
