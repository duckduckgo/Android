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

package com.duckduckgo.pagetranslation.impl.translate

import com.duckduckgo.pagetranslation.impl.language.LanguagePair

interface TranslateAction {
    /**
     * Translates the current page. When the language pack for [pair] is missing, downloads it first.
     */
    fun translate(pair: LanguagePair)
}

/**
 * Asks the user whether to download a missing language pack.
 */
interface LanguagePackDownloadPrompt {
    /**
     * Shows the download sheet for [pair] and returns whether the user agreed, or false when the sheet can't be shown. Canceling
     * the caller closes the sheet. Call it on the main thread.
     */
    suspend fun confirmDownload(pair: LanguagePair): Boolean
}
