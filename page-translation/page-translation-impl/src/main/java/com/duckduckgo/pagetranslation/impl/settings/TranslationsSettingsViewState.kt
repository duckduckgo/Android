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

package com.duckduckgo.pagetranslation.impl.settings

import com.duckduckgo.pagetranslation.impl.language.LanguagePair

/**
 * What the Translations settings screen shows. An empty [packs] list is the empty state.
 * [pendingUndo] is the deleted pair whose delete can still be undone, shown as a snackbar for as long as it is set.
 */
data class TranslationsSettingsViewState(
    val askToTranslate: Boolean,
    val packs: List<PackRow>,
    val pendingUndo: LanguagePair? = null,
) {
    /**
     * An installed language pack. [sizeBytes] is null when the manifest has no entry for it, which hides the size.
     */
    data class PackRow(
        val pair: LanguagePair,
        val title: String,
        val sizeBytes: Long?,
    )
}
