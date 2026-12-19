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

import android.content.Context
import android.os.SystemClock
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.deviceauth.api.AuthScope
import com.duckduckgo.deviceauth.api.AuthScopeConfigurationPlugin
import com.duckduckgo.deviceauth.api.DeviceAuthenticator
import com.duckduckgo.deviceauth.api.DeviceSecurity
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<DeviceSecurity>())
class RealDeviceSecurity internal constructor(
    private val screenLock: ScreenLock,
    private val promptBinder: PromptBinder,
    timeSource: TimeSource.WithComparableMarks,
    configurations: Collection<AuthScope.Configuration>,
    private val isAuthRequired: Boolean,
    savedVerifications: SavedVerifications,
    elapsedSinceBoot: () -> Duration,
    deviceLockEvents: DeviceLockEvents,
) : DeviceSecurity {
    private val configurationsByScope: Map<AuthScope, AuthScope.Configuration> = buildMap {
        for (configuration in configurations) {
            val previous = put(configuration.scope, configuration)
            require(previous == null) { "AuthScope '${configuration.scope.id}' is registered more than once" }
        }
    }
    private val suppressions = AuthSuppressions(timeSource)
    private val verification = VerificationCache(
        isDeviceLocked = screenLock::isLocked,
        timeSource = timeSource,
        keptScopes = configurationsByScope.values.filter { it.maxAgeAfterRestart.isPositive() }.mapTo(mutableSetOf()) { it.scope },
        savedVerifications = savedVerifications,
        elapsedSinceBoot = elapsedSinceBoot,
        onDiscardAll = suppressions::endAll,
    )
    private val promptMutex = Mutex()

    init {
        deviceLockEvents.observe(verification::onDeviceLocked)
    }

    @Inject
    constructor(
        context: Context,
        deviceAuthChecker: SupportedDeviceAuthChecker,
        appBuildConfig: AppBuildConfig,
        configurationPlugins: PluginPoint<AuthScopeConfigurationPlugin>,
        sharedPreferencesProvider: SharedPreferencesProvider,
        @AppCoroutineScope appCoroutineScope: CoroutineScope,
        dispatchers: DispatcherProvider,
    ) : this(
        screenLock = ScreenLock(deviceAuthChecker, appBuildConfig),
        promptBinder = { activity, prompts, lifecycleOwner -> PromptRenderer(activity, appBuildConfig).bind(prompts, lifecycleOwner) },
        timeSource = SystemElapsedTime,
        configurations = configurationPlugins.getPlugins().map { it.configuration },
        isAuthRequired = BuildConfig.AUTH_REQUIRED,
        savedVerifications = SavedVerifications(
            preferences = lazy { sharedPreferencesProvider.getSharedPreferences(SavedVerifications.FILE_NAME, multiprocess = true) },
            coroutineScope = appCoroutineScope,
            serialDispatcher = dispatchers.io().limitedParallelism(1),
        ),
        elapsedSinceBoot = { SystemClock.elapsedRealtimeNanos().nanoseconds },
        deviceLockEvents = ScreenOffEvents(context),
    )

    override fun newAuthenticator(authScope: AuthScope, ownerScope: CoroutineScope): DeviceAuthenticator {
        val ownerJob = requireNotNull(ownerScope.coroutineContext[Job]) { "ownerScope must have a Job" }
        val configuration = configurationsByScope[authScope] ?: AuthScope.Configuration(authScope, maxAge = Duration.ZERO)
        return RealDeviceAuthenticator(
            configuration = configuration,
            ownerJob = ownerJob,
            isAuthRequired = isAuthRequired,
            screenLock = screenLock,
            promptBinder = promptBinder,
            verification = verification,
            promptMutex = promptMutex,
            suppressions = suppressions,
        )
    }

    override fun isScreenLockSet(): Boolean = screenLock.isSet()

    override fun isAuthenticationRequired(): Boolean = isAuthRequired

    internal fun onAppBackgrounded() = verification.onAppBackgrounded()
}

// Unlike TimeSource.Monotonic (System.nanoTime), elapsed realtime keeps counting while the device sleeps, so a missed
// screen-off broadcast can't stretch a reuse window across sleep.
private object SystemElapsedTime : AbstractLongTimeSource(DurationUnit.NANOSECONDS) {
    override fun read(): Long = SystemClock.elapsedRealtimeNanos()
}
