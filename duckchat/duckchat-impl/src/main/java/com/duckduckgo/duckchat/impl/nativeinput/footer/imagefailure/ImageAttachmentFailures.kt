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

package com.duckduckgo.duckchat.impl.nativeinput.footer.imagefailure

import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/** The tabs whose input could not load the image a chat was opened with, until the user dismisses the message or sends a prompt. */
@SingleIn(AppScope::class)
class ImageAttachmentFailures @Inject constructor() {
    private val failedTabIds = MutableStateFlow<Set<String>>(emptySet())
    val tabIds: StateFlow<Set<String>> = failedTabIds.asStateFlow()

    fun report(tabId: String) = failedTabIds.update { it + tabId }

    fun clear(tabId: String) = failedTabIds.update { it - tabId }
}
