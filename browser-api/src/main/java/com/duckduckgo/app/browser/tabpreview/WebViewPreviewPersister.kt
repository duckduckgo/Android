/*
 * Copyright (c) 2019 DuckDuckGo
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

package com.duckduckgo.app.browser.tabpreview

import android.graphics.Bitmap

/**
 * Stores the page previews shown on tab cards.
 */
interface WebViewPreviewPersister {

    /**
     * Returns the absolute path of the preview called [previewName] in tab [tabId]. The file may not exist.
     */
    fun fullPathForFile(
        tabId: String,
        previewName: String,
    ): String

    /**
     * Saves [bitmap] as a new preview of tab [tabId] and returns its file name. Earlier previews of the tab are kept.
     */
    suspend fun save(
        bitmap: Bitmap,
        tabId: String,
    ): String

    /**
     * Deletes the previews of all tabs.
     */
    suspend fun deleteAll()

    /**
     * Deletes the previews of tab [tabId], except the one called [currentPreviewImage]. Deletes all of them when it is null.
     */
    suspend fun deletePreviewsForTab(
        tabId: String,
        currentPreviewImage: String?,
    )
}
