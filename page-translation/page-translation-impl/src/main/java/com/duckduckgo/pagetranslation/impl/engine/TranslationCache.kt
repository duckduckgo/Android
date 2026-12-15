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
import com.duckduckgo.dataclearing.api.plugin.DataClearingPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import javax.inject.Inject

/**
 * Translations of units already translated, kept in memory only, so a text repeated within a page or across pages isn't
 * translated again. It's emptied when browser data or tabs are cleared.
 */
interface TranslationCache {
    /** Changes whenever browser data or tabs are cleared, so translations started before that aren't put back. */
    val generation: Int

    fun get(pair: LanguagePair, unit: TranslationUnit): String?

    /** Ignored when translations were dropped since [generation] was read. */
    fun put(pair: LanguagePair, unit: TranslationUnit, translation: String, generation: Int)

    /** Drops [pair]'s translations, so a replaced pack's translations aren't mixed with the new pack's. */
    fun clear(pair: LanguagePair)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<TranslationCache>())
@ContributesIntoSet(AppScope::class, binding = binding<DataClearingPlugin>())
class RealTranslationCache @Inject constructor() : TranslationCache, DataClearingPlugin {
    private val entries = LinkedHashMap<Key, String>(16, 0.75f, true)
    private var characters = 0

    @Volatile
    override var generation = 0
        private set

    @Synchronized
    override fun get(pair: LanguagePair, unit: TranslationUnit): String? = entries[Key(pair, unit)]

    @Synchronized
    override fun put(pair: LanguagePair, unit: TranslationUnit, translation: String, generation: Int) {
        if (generation != this.generation) return

        val key = Key(pair, unit)
        entries.put(key, translation)?.let { characters -= key.size(it) }
        characters += key.size(translation)

        val leastRecentlyUsedFirst = entries.entries.iterator()
        while (characters > MAX_CHARACTERS && leastRecentlyUsedFirst.hasNext()) {
            val (oldKey, oldTranslation) = leastRecentlyUsedFirst.next()
            characters -= oldKey.size(oldTranslation)
            leastRecentlyUsedFirst.remove()
        }
    }

    @Synchronized
    override fun clear(pair: LanguagePair) = removeAll { it.pair == pair }

    // the cache isn't kept per tab or mode, so any clear of browser data or tabs empties it
    override suspend fun onClearData(types: Set<ClearableData>) {
        if (types.any { it !is ClearableData.DuckChats }) clearAll()
    }

    @Synchronized
    private fun clearAll() {
        generation++
        removeAll { true }
    }

    private fun removeAll(predicate: (Key) -> Boolean) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val (key, translation) = iterator.next()
            if (predicate(key)) {
                characters -= key.size(translation)
                iterator.remove()
            }
        }
    }

    private data class Key(val pair: LanguagePair, val unit: TranslationUnit) {
        fun size(translation: String) = unit.text.length + translation.length
    }

    private companion object {
        const val MAX_CHARACTERS = 1_000_000
    }
}
