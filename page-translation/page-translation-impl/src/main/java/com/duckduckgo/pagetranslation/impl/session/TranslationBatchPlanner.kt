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

package com.duckduckgo.pagetranslation.impl.session

import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import com.duckduckgo.pagetranslation.impl.messaging.PageUnit
import com.duckduckgo.pagetranslation.impl.settings
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

/** Units translated and applied together. [isViewport] when they belong to the part of the page the user sees first. */
data class TranslationBatch(val units: List<PageUnit>, val isViewport: Boolean)

interface TranslationBatchPlanner {
    /**
     * Splits a page's units into batches: the viewport's units first, then the rest. A batch holds only plain or only HTML units,
     * each kind packed in page order until the next unit would take it past the configured character limit, and the batches of
     * both kinds are ordered by their first unit's place on the page. A longer unit goes alone, and no unit is ever split. HTML is
     * counted without its tags. When no unit is in the viewport, the first batch counts as the viewport.
     */
    fun plan(units: List<PageUnit>): List<TranslationBatch>
}

@ContributesBinding(AppScope::class)
class RealTranslationBatchPlanner @Inject constructor(
    private val feature: PageTranslationFeature,
) : TranslationBatchPlanner {
    override fun plan(units: List<PageUnit>): List<TranslationBatch> {
        val limit = feature.settings().batchCharacterLimit
        val pagePosition = units.withIndex().associate { (i, unit) -> unit.id to i }
        val (viewport, rest) = units.partition { it.isInViewport }
        val viewportBatches = packByKind(viewport, limit, pagePosition).map { TranslationBatch(it, isViewport = true) }
        val restBatches = packByKind(rest, limit, pagePosition).mapIndexed { i, batch ->
            TranslationBatch(batch, isViewport = viewportBatches.isEmpty() && i == 0)
        }

        return viewportBatches + restBatches
    }

    private fun packByKind(units: List<PageUnit>, limit: Int, pagePosition: Map<Int, Int>): List<List<PageUnit>> {
        val (html, plain) = units.partition { it.isHtml }
        return (pack(html, limit) + pack(plain, limit)).sortedBy { pagePosition.getValue(it.first().id) }
    }

    private fun pack(units: List<PageUnit>, limit: Int): List<List<PageUnit>> {
        val batches = mutableListOf<MutableList<PageUnit>>()
        var characters = 0
        units.forEach { unit ->
            val current = batches.lastOrNull()
            val unitCharacters = unit.countCharacters()
            if (current == null || unitCharacters > limit - characters) {
                batches += mutableListOf(unit)
                characters = unitCharacters
            } else {
                current += unit
                characters += unitCharacters
            }
        }

        return batches
    }

    private fun PageUnit.countCharacters(): Int = if (isHtml) text.replace(HTML_TAG, "").length else text.length

    private companion object {
        val HTML_TAG = Regex("<[^>]*>")
    }
}
