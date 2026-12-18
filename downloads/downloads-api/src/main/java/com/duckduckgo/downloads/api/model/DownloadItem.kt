/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.downloads.api.model

/** Public data class for a downloaded file. */
data class DownloadItem(
    val downloadId: Long,
    val downloadStatus: Int,
    val fileName: String,
    val contentLength: Long,
    val createdAt: String,
    val filePath: String,
    /**
     * True only for files downloaded in regular browsing mode. False for Fire mode downloads and for downloads whose
     * mode is unknown, so features that must never surface Fire mode data can skip anything that isn't true.
     */
    val fromRegularMode: Boolean,
)
