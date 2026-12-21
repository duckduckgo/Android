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
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsItem.Empty
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsItem.Header
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsItem.Pack
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsViewState.PackRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationsSettingsItemTest {

    private val french = PackRow(LanguagePair("fr", "en"), "French", 10L)
    private val spanish = PackRow(LanguagePair("es", "en"), "Spanish", null)

    @Test
    fun whenThereAreNoPacksThenTheListIsTheHeaderAndTheEmptyState() {
        val state = TranslationsSettingsViewState(askToTranslate = true, packs = emptyList())

        assertEquals(listOf(Header(true), Empty), state.toItems())
    }

    @Test
    fun whenThereArePacksThenTheListIsTheHeaderFollowedByThePacksInOrder() {
        val state = TranslationsSettingsViewState(askToTranslate = false, packs = listOf(french, spanish))

        assertEquals(listOf(Header(false), Pack(french), Pack(spanish)), state.toItems())
    }

    @Test
    fun whenTheSamePackChangesSizeThenItKeepsItsIdentity() {
        assertTrue(Pack(french).sameIdentityAs(Pack(french.copy(sizeBytes = null))))
    }

    @Test
    fun whenPacksAreForDifferentPairsThenTheyHaveDifferentIdentities() {
        assertFalse(Pack(french).sameIdentityAs(Pack(spanish)))
    }

    @Test
    fun whenItemsAreOfDifferentKindsThenTheyHaveDifferentIdentities() {
        assertFalse(Header(true).sameIdentityAs(Empty))
        assertTrue(Header(true).sameIdentityAs(Header(false)))
    }
}
