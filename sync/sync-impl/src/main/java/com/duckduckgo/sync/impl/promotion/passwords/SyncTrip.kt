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

package com.duckduckgo.sync.impl.promotion.passwords

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/**
 * Opens Sync from a promotion and waits until Sync closes, passing that trip to [runTrip] so the host can suppress
 * authentication while the user is away. The trip runs in the activity's scope, not the promotion view's, because the
 * host may rebuild the view while the user is in Sync.
 */
internal fun Context.openSyncAndAwaitReturn(
    globalActivityStarter: GlobalActivityStarter,
    params: ActivityParams,
    runTrip: suspend (trip: suspend () -> Unit) -> Unit,
) {
    val activity = findComponentActivity()
    val intent = activity?.let { globalActivityStarter.startIntent(it, params) }
    if (activity == null || intent == null) {
        globalActivityStarter.start(this, params)
        return
    }
    activity.lifecycleScope.launch {
        runTrip { activity.startAndAwaitResult(intent) }
    }
}

private suspend fun ComponentActivity.startAndAwaitResult(intent: Intent) {
    val result = CompletableDeferred<ActivityResult>()
    val launcher = activityResultRegistry.register(SYNC_TRIP_RESULT_KEY, ActivityResultContracts.StartActivityForResult()) {
        result.complete(it)
    }
    try {
        launcher.launch(intent)
        result.await()
    } finally {
        launcher.unregister()
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}

private const val SYNC_TRIP_RESULT_KEY = "SyncPromotion/SyncTrip"
