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

import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsViewState.PackRow

/**
 * A row of the Translations settings list. The whole screen is one list, so the header scrolls with the packs.
 */
sealed interface TranslationsSettingsItem {
    data class Header(val askToTranslate: Boolean) : TranslationsSettingsItem

    data class Pack(val row: PackRow) : TranslationsSettingsItem

    data object Empty : TranslationsSettingsItem
}

/**
 * The header, then one [TranslationsSettingsItem.Pack] per pack, or the empty state when there are none.
 */
fun TranslationsSettingsViewState.toItems(): List<TranslationsSettingsItem> = buildList {
    add(TranslationsSettingsItem.Header(askToTranslate))
    if (packs.isEmpty()) add(TranslationsSettingsItem.Empty) else packs.forEach { add(TranslationsSettingsItem.Pack(it)) }
}

internal fun TranslationsSettingsItem.sameIdentityAs(other: TranslationsSettingsItem): Boolean = when {
    this is TranslationsSettingsItem.Header && other is TranslationsSettingsItem.Header -> true
    this is TranslationsSettingsItem.Pack && other is TranslationsSettingsItem.Pack -> row.pair == other.row.pair
    this is TranslationsSettingsItem.Empty && other is TranslationsSettingsItem.Empty -> true
    else -> false
}
