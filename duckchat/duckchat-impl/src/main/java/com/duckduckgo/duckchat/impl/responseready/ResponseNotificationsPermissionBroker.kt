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

package com.duckduckgo.duckchat.impl.responseready

import android.content.Context
import android.content.Intent
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.logcat
import java.util.UUID
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Runs the notification permission flow in [ResponseNotificationsPermissionActivity].
 * At most one flow runs at a time. A caller that asks while a flow runs waits for that flow to end.
 * Each activity reports with the id of the request it was started for, so a late report can't end a newer flow.
 */
@SingleIn(AppScope::class)
class ResponseNotificationsPermissionBroker @Inject constructor(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) {
    private class Request(val id: String) {
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
    }

    // Touched only on the main thread, where the activity's callbacks also run.
    private var pending: Request? = null

    /** Returns once the flow ended, however it ended. The caller checks the permission state itself. */
    suspend fun runPermissionFlow() = withContext(dispatchers.main()) {
        val request = pending ?: Request(UUID.randomUUID().toString()).also {
            pending = it
            start(it)
        }
        request.finished.await()
    }

    private suspend fun start(request: Request) {
        try {
            context.startActivity(ResponseNotificationsPermissionActivity.intent(context, request.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            logcat { "Duck.ai notification permission flow failed to start: ${e::class.simpleName}" }
        }
        // Android can drop an activity start without an error, which would leave every later caller waiting on this request.
        if (withTimeoutOrNull(START_TIMEOUT) { request.started.await() } == null) finish(request)
    }

    fun onFlowStarted(requestId: String?) {
        pendingWith(requestId)?.started?.complete(Unit)
    }

    /** Returns whether a caller was waiting for the flow of [requestId]. */
    fun onFlowFinished(requestId: String?): Boolean {
        val request = pendingWith(requestId) ?: return false
        finish(request)
        return true
    }

    private fun pendingWith(requestId: String?): Request? = pending?.takeIf { it.id == requestId }

    private fun finish(request: Request) {
        if (pending === request) pending = null
        request.finished.complete(Unit)
    }

    private companion object {
        val START_TIMEOUT = 5.seconds
    }
}
