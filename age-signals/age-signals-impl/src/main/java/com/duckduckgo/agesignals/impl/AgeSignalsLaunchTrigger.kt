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

package com.duckduckgo.agesignals.impl

import android.app.Activity
import android.os.Bundle
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.browser.api.ActivityLifecycleCallbacks
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.customtabs.api.CustomTabDetector
import com.duckduckgo.di.scopes.AppScope
import com.google.android.play.agesignals.AgeSharingConsentWrapperActivity
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesIntoSet(AppScope::class, binding = binding<ActivityLifecycleCallbacks>())
class AgeSignalsLaunchTrigger @Inject constructor(
    private val feature: AgeSignalsFeature,
    private val checker: AgeSignalsChecker,
    private val store: AgeSignalsStore,
    private val pixels: AgeSignalsPixels,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val customTabDetector: CustomTabDetector,
    private val timeProvider: CurrentTimeProvider,
) : ActivityLifecycleCallbacks {

    private val launched = AtomicBoolean(false)

    @Volatile
    private var resumedActivity = WeakReference<Activity>(null)

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (savedInstanceState == null && activity.javaClass.name == CONSENT_ACTIVITY) {
            launchGuarded {
                store.recordPromptShown()
                pixels.firePromptShown()
            }
        }
    }

    override fun onActivityResumed(activity: Activity) {
        resumedActivity = WeakReference(activity)

        if (launched.compareAndSet(false, true)) {
            launchGuarded {
                if (customTabDetector.isCustomTab()) return@launchGuarded
                if (!feature.self().isEnabled()) return@launchGuarded
                if (!AgeSignalsRecheckPolicy.shouldCheck(store.lastOutcome(), store.lastFailure(), timeProvider.currentTimeMillis())) {
                    return@launchGuarded
                }
                val outcome = checker.check { resumedActivity.get() }
                pixels.fireCheck(outcome)
                pixels.fireFirstResult(outcome, accessRequested = feature.requestAccess().isEnabled())
            }
        }
    }

    private fun launchGuarded(block: suspend () -> Unit) {
        appCoroutineScope.launch(dispatchers.io()) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(WARN) { "Age signals: launch work failed: ${e.asLog()}" }
            }
        }
    }

    override fun onActivityPaused(activity: Activity) {
        if (resumedActivity.get() === activity) resumedActivity = WeakReference(null)
    }

    private companion object {
        val CONSENT_ACTIVITY: String = AgeSharingConsentWrapperActivity::class.java.name
    }
}
