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

    private fun scope(partition: String = SITE) = CacheScope(partition, cache.generation)

    @Test
    fun returnTheTranslationOfTheSameUnitAndPair() {
        cache.put(ES_EN, plain("hola"), "hello", scope())

        assertEquals("hello", cache.get(ES_EN, plain("hola"), scope()))
        assertNull(cache.get(ES_EN, TranslationUnit("hola", isHtml = true), scope()))
        assertNull(cache.get(PT_EN, plain("hola"), scope()))
    }

    @Test
    fun dropTheLeastRecentlyUsedTranslationsOverTheLimit() {
        cache.put(ES_EN, plain("a"), "x".repeat(400_000), scope())
        cache.put(ES_EN, plain("b"), "x".repeat(400_000), scope())
        cache.get(ES_EN, plain("a"), scope())

        cache.put(ES_EN, plain("c"), "x".repeat(400_000), scope())

        assertEquals(400_000, cache.get(ES_EN, plain("a"), scope())?.length)
        assertNull(cache.get(ES_EN, plain("b"), scope()))
        assertEquals(400_000, cache.get(ES_EN, plain("c"), scope())?.length)
    }

    @Test
    fun countAReplacedTranslationOnce() {
        repeat(3) { cache.put(ES_EN, plain("a"), "x".repeat(400_000), scope()) }

        cache.put(ES_EN, plain("b"), "x".repeat(400_000), scope())

        assertEquals(400_000, cache.get(ES_EN, plain("a"), scope())?.length)
    }

    @Test
    fun dropOnlyThePairsTranslations() {
        cache.put(ES_EN, plain("hola"), "hello", scope())
        cache.put(PT_EN, plain("olá"), "hello", scope())

        cache.clear(ES_EN)

        assertNull(cache.get(ES_EN, plain("hola"), scope()))
        assertEquals("hello", cache.get(PT_EN, plain("olá"), scope()))
    }

    @Test
    fun dropEverythingWhenBrowserDataOrTabsAreCleared() = runTest {
        listOf(ClearableData.BrowserData.All, ClearableData.Tabs.All).forEach { data ->
            cache.put(ES_EN, plain("hola"), "hello", scope())

            cache.onClearData(setOf(data))

            assertNull(cache.get(ES_EN, plain("hola"), scope()))
        }
    }

    @Test
    fun keepTheTranslationsWhenOnlyChatsAreCleared() = runTest {
        cache.put(ES_EN, plain("hola"), "hello", scope())

        cache.onClearData(setOf(ClearableData.DuckChats.All))

        assertEquals("hello", cache.get(ES_EN, plain("hola"), scope()))
    }

    @Test
    fun ignoreATranslationStartedBeforeAClear() = runTest {
        val generation = cache.generation
        cache.onClearData(setOf(ClearableData.Tabs.All))

        cache.put(ES_EN, plain("hola"), "hello", CacheScope(SITE, generation))

        assertNull(cache.get(ES_EN, plain("hola"), scope()))
    }

    private fun plain(text: String) = TranslationUnit(text, isHtml = false)

    @Test
    fun keepEachSiteAndModesTranslationsApart() {
        cache.put(ES_EN, plain("hola"), "hello", scope("REGULAR:example.es"))

        assertNull(cache.get(ES_EN, plain("hola"), scope("REGULAR:other.es")))
        assertNull(cache.get(ES_EN, plain("hola"), scope("FIRE:example.es")))
        assertEquals("hello", cache.get(ES_EN, plain("hola"), scope("REGULAR:example.es")))
    }

    private companion object {
        const val SITE = "REGULAR:example.es"
        val ES_EN = LanguagePair("es", "en")
        val PT_EN = LanguagePair("pt", "en")
    }
}
