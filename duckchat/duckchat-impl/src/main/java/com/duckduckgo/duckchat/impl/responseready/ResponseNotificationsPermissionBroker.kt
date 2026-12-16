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
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import logcat.logcat
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Runs the notification permission flow in [ResponseNotificationsPermissionActivity] for callers that have no Activity of their own,
 * such as a page message. At most one flow runs at a time. A caller that asks while a flow runs waits for that flow to end.
 */
@SingleIn(AppScope::class)
class ResponseNotificationsPermissionBroker @Inject constructor(
    private val context: Context,
) {
    private class Request {
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
    }

    private val lock = Any()
    private var pending: Request? = null

    /** Returns once the flow ended, however it ended. The caller checks the permission state itself. */
    suspend fun runPermissionFlow() {
        var startsFlow = false
        val request = synchronized(lock) {
            pending ?: Request().also {
                pending = it
                startsFlow = true
            }
        }
        if (startsFlow) {
            try {
                context.startActivity(ResponseNotificationsPermissionActivity.intent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                logcat { "Duck.ai notification permission flow failed to start: ${e::class.simpleName}" }
            }
            // Android can drop an activity start without an error, which would leave every later caller waiting on this request.
            if (withTimeoutOrNull(START_TIMEOUT) { request.started.await() } == null) finish(request)
        }
        request.finished.await()
    }

    fun onFlowStarted() {
        synchronized(lock) { pending?.started?.complete(Unit) }
    }

    fun onFlowFinished() {
        synchronized(lock) { pending?.let { finish(it) } }
    }

    private fun finish(request: Request) {
        synchronized(lock) {
            if (pending === request) pending = null
        }
        request.finished.complete(Unit)
    }

    private companion object {
        val START_TIMEOUT = 5.seconds
    }
}
