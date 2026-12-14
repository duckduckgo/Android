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

import com.duckduckgo.duckchat.impl.pendingresponse.PendingResponseStatus
import com.duckduckgo.duckchat.impl.pendingresponse.PendingResponseStatus.Blocked
import com.duckduckgo.duckchat.impl.pendingresponse.PendingResponseStatus.Error
import com.duckduckgo.duckchat.impl.pendingresponse.PendingResponseStatus.Ready
import com.duckduckgo.duckchat.impl.pendingresponse.PendingResponseStatus.StartStream
import com.duckduckgo.duckchat.impl.pendingresponse.PendingResponseStatus.Streaming

enum class PageSignal { READY, START_ERROR_SETTLE, CANCEL_ERROR_SETTLE, NONE }

/** Maps the page's statuses for one response to [PageSignal]s. It sees every status, on screen or away, so it remembers a `start_stream`. */
internal class PageSignals {

    // After a reconnection, the page can post `ready` with no response. So `ready` counts only once `streaming` follows the reconnection.
    // Other restarts can post `ready` with no `streaming`, such as a reopened chat that reads back a stored response.
    private var awaitingStreaming = false

    fun onStatus(status: PendingResponseStatus): PageSignal = when (status) {
        is StartStream -> {
            awaitingStreaming = status.isReconnection
            PageSignal.CANCEL_ERROR_SETTLE
        }
        Streaming -> {
            awaitingStreaming = false
            PageSignal.NONE
        }
        Ready -> if (awaitingStreaming) PageSignal.NONE else PageSignal.READY
        Error, Blocked -> PageSignal.START_ERROR_SETTLE
        else -> PageSignal.NONE
    }
}
