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

package com.duckduckgo.pagetranslation.impl.engine

import com.duckduckgo.dataclearing.api.plugin.ClearableData
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RealTranslationCacheTest {
    private val cache = RealTranslationCache()

    @Test
    fun returnTheTranslationOfTheSameUnitAndPair() {
        cache.put(ES_EN, plain("hola"), "hello", cache.generation)

        assertEquals("hello", cache.get(ES_EN, plain("hola")))
        assertNull(cache.get(ES_EN, TranslationUnit("hola", isHtml = true)))
        assertNull(cache.get(PT_EN, plain("hola")))
    }

    @Test
    fun dropTheLeastRecentlyUsedTranslationsOverTheLimit() {
        cache.put(ES_EN, plain("a"), "x".repeat(400_000), cache.generation)
        cache.put(ES_EN, plain("b"), "x".repeat(400_000), cache.generation)
        cache.get(ES_EN, plain("a"))

        cache.put(ES_EN, plain("c"), "x".repeat(400_000), cache.generation)

        assertEquals(400_000, cache.get(ES_EN, plain("a"))?.length)
        assertNull(cache.get(ES_EN, plain("b")))
        assertEquals(400_000, cache.get(ES_EN, plain("c"))?.length)
    }

    @Test
    fun countAReplacedTranslationOnce() {
        repeat(3) { cache.put(ES_EN, plain("a"), "x".repeat(400_000), cache.generation) }

        cache.put(ES_EN, plain("b"), "x".repeat(400_000), cache.generation)

        assertEquals(400_000, cache.get(ES_EN, plain("a"))?.length)
    }

    @Test
    fun dropOnlyThePairsTranslations() {
        cache.put(ES_EN, plain("hola"), "hello", cache.generation)
        cache.put(PT_EN, plain("olá"), "hello", cache.generation)

        cache.clear(ES_EN)

        assertNull(cache.get(ES_EN, plain("hola")))
        assertEquals("hello", cache.get(PT_EN, plain("olá")))
    }

    @Test
    fun dropEverythingWhenBrowserDataOrTabsAreCleared() = runTest {
        listOf(ClearableData.BrowserData.All, ClearableData.Tabs.All).forEach { data ->
            cache.put(ES_EN, plain("hola"), "hello", cache.generation)

            cache.onClearData(setOf(data))

            assertNull(cache.get(ES_EN, plain("hola")))
        }
    }

    @Test
    fun keepTheTranslationsWhenOnlyChatsAreCleared() = runTest {
        cache.put(ES_EN, plain("hola"), "hello", cache.generation)

        cache.onClearData(setOf(ClearableData.DuckChats.All))

        assertEquals("hello", cache.get(ES_EN, plain("hola")))
    }

    @Test
    fun ignoreATranslationStartedBeforeAClear() = runTest {
        val generation = cache.generation
        cache.onClearData(setOf(ClearableData.Tabs.All))

        cache.put(ES_EN, plain("hola"), "hello", generation)

        assertNull(cache.get(ES_EN, plain("hola")))
    }

    private fun plain(text: String) = TranslationUnit(text, isHtml = false)

    private companion object {
        val ES_EN = LanguagePair("es", "en")
        val PT_EN = LanguagePair("pt", "en")
    }
}
