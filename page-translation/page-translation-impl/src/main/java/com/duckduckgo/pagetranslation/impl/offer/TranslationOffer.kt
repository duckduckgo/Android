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

package com.duckduckgo.pagetranslation.impl.offer

import com.duckduckgo.pagetranslation.impl.language.LanguagePair

/** What a document is offered. */
sealed interface TranslationOffer {
    /** Not decided yet: there is no document, or its language is still being detected. */
    data object Undecided : TranslationOffer

    /** Translating the document isn't offered. */
    data object None : TranslationOffer

    /** Translating the document into [pair] is offered in the menu row, and in the banner too when [withBanner]. */
    data class Translate(val pair: LanguagePair, val withBanner: Boolean) : TranslationOffer
}

sealed interface Detection {
    data class Reliable(val language: String) : Detection

    data object Unreliable : Detection
}
