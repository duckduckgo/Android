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

package com.duckduckgo.promptscoordinator.impl

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.browser.api.ActivityLifecycleCallbacks
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/**
 * How the app got to the foreground this time. An arrival starts [Pending] when the process stops and
 * is settled by the first sign of how the user came back; later signs in the same arrival are ignored.
 */
sealed interface Arrival {
    val id: Int

    /** [stoppedAtMillis] is the elapsed realtime the process stopped at, or null for the first arrival of a process. */
    data class Pending(override val id: Int, val stoppedAtMillis: Long? = null) : Arrival

    /** [timeAwayMillis] is how long the app was in the background before this arrival, or null when that is unknown. */
    data class Settled(override val id: Int, val canShowPrompts: Boolean, val timeAwayMillis: Long? = null) : Arrival
}

/**
 * Tells launcher and Recents arrivals apart from ones carrying an intent (a link, a shortcut, a widget,
 * a notification, a share).
 *
 * A warm intent can reach the app after the process has already started, through onNewIntent, so the
 * process start alone cannot decide it.
 *
 * A recreated activity carries the intent it was first started with, not the one that brought the user back,
 * so only a fresh create settles from its intent. Fresh and recreated creates are told apart in
 * onActivityPreCreated, the only callback that receives the platform's saved state before an activity can drop
 * it (BrowserActivity does on a fresh process). It runs from API 29; on API 28, creates leave the arrival to
 * onNewIntent and the first resume, so a cold intent there counts as a plain open.
 */
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<ActivityLifecycleCallbacks>(),
)
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
@SingleIn(AppScope::class)
class ForegroundArrivalClassifier @Inject constructor(
    private val currentTimeProvider: CurrentTimeProvider,
) : ActivityLifecycleCallbacks, MainProcessLifecycleObserver {

    private val _arrival = MutableStateFlow<Arrival>(Arrival.Pending(0))
    val arrival: StateFlow<Arrival> = _arrival.asStateFlow()

    override fun onActivityPreCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) {
        if (savedInstanceState == null) settle(canShowPrompts = activity.intent.canShowPrompts())
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) {
        (activity as? ComponentActivity)?.addOnNewIntentListener { settle(canShowPrompts = it.canShowPrompts()) }
    }

    // Settles only an arrival that no fresh create or new intent settled first: a warm launcher tap, a return through Recents,
    // or either of those after the system killed the process.
    override fun onActivityResumed(activity: Activity) {
        settle(canShowPrompts = true)
    }

    override fun onStop(owner: LifecycleOwner) {
        val stoppedAtMillis = currentTimeProvider.elapsedRealtime()
        _arrival.update { Arrival.Pending(it.id + 1, stoppedAtMillis) }
    }

    private fun settle(canShowPrompts: Boolean) {
        _arrival.update {
            if (it !is Arrival.Pending) return@update it
            val timeAwayMillis = it.stoppedAtMillis?.let { stoppedAt -> currentTimeProvider.elapsedRealtime() - stoppedAt }
            Arrival.Settled(it.id, canShowPrompts, timeAwayMillis)
        }
    }

    // Extras are never read: a foreign intent's Parcelable can throw while unparcelling.
    private fun Intent?.canShowPrompts(): Boolean =
        this == null || isLauncherOrHistory(action, categories, flags)

    private fun isLauncherOrHistory(action: String?, categories: Set<String>?, flags: Int): Boolean {
        val fromLauncher = action == Intent.ACTION_MAIN && categories?.contains(Intent.CATEGORY_LAUNCHER) == true
        val fromHistory = (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        return fromLauncher || fromHistory
    }
}
