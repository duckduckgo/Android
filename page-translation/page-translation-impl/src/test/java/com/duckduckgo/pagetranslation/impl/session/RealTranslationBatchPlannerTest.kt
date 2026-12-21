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

import com.duckduckgo.pagetranslation.impl.messaging.PageUnit
import com.duckduckgo.pagetranslation.impl.translationFeature
import org.junit.Assert.assertEquals
import org.junit.Test

class RealTranslationBatchPlannerTest {
    private val planner = RealTranslationBatchPlanner(translationFeature())

    @Test
    fun splitBatchesAtTheRemoteLimit() {
        val planner = RealTranslationBatchPlanner(translationFeature("""{"batchCharacterLimit":5}"""))
        val units = listOf(createPlainUnit(0, "hola"), createPlainUnit(1, "a"), createPlainUnit(2, "b"))

        assertEquals(listOf(units.take(2), units.drop(2)), planner.plan(units).map { it.units })
    }

    @Test
    fun translateTheViewportFirstThenTheRestEachInPageOrder() {
        val batches = planner.plan(
            listOf(createPlainUnit(0, "a"), createPlainUnit(1, "b", vp = true), createPlainUnit(2, "c"), createPlainUnit(3, "d", vp = true)),
        )

        assertEquals(
            listOf(
                TranslationBatch(listOf(createPlainUnit(1, "b", vp = true), createPlainUnit(3, "d", vp = true)), isViewport = true),
                TranslationBatch(listOf(createPlainUnit(0, "a"), createPlainUnit(2, "c")), isViewport = false),
            ),
            batches,
        )
    }

    @Test
    fun packPlainAndHtmlUnitsSeparatelyInPageOrder() {
        val batches = planner.plan(
            listOf(
                createPlainUnit(0, "a"),
                createHtmlUnit(1, "<b>b</b>"),
                createPlainUnit(2, "c"),
                createHtmlUnit(3, "<i>d</i>"),
                createPlainUnit(4, "e"),
            ),
        )

        assertEquals(listOf(listOf(0, 2, 4), listOf(1, 3)), batches.map { batch -> batch.units.map { it.id } })
    }

    @Test
    fun orderBatchesOfBothKindsByTheirFirstUnit() {
        val batches = planner.plan(listOf(createHtmlUnit(0, "<b>a</b>"), createPlainUnit(1, "b"), createHtmlUnit(2, "<b>c</b>")))

        assertEquals(listOf(listOf(0, 2), listOf(1)), batches.map { batch -> batch.units.map { it.id } })
    }

    @Test
    fun packEachKindSeparatelyWithinTheViewport() {
        val batches = planner.plan(
            listOf(
                createPlainUnit(0, "a", vp = true),
                createHtmlUnit(1, "<b>b</b>", vp = true),
                createPlainUnit(2, "c"),
                createPlainUnit(3, "d", vp = true),
            ),
        )

        assertEquals(listOf(listOf(0, 3), listOf(1), listOf(2)), batches.map { batch -> batch.units.map { it.id } })
        assertEquals(listOf(true, true, false), batches.map { it.isViewport })
    }

    @Test
    fun fillABatchUpToExactlyTheLimit() {
        val batches = planner.plan(listOf(createPlainUnit(0, "a".repeat(1_500)), createPlainUnit(1, "b".repeat(500)), createPlainUnit(2, "c")))

        assertEquals(listOf(listOf(0, 1), listOf(2)), batches.map { batch -> batch.units.map { it.id } })
    }

    @Test
    fun startANewBatchWhenTheNextUnitWouldPassTheLimit() {
        val batches = planner.plan(listOf(createPlainUnit(0, "a".repeat(1_500)), createPlainUnit(1, "b".repeat(501))))

        assertEquals(listOf(listOf(0), listOf(1)), batches.map { batch -> batch.units.map { it.id } })
    }

    @Test
    fun putAUnitLongerThanTheLimitAloneWithoutSplittingIt() {
        val long = createPlainUnit(1, "b".repeat(2_001))

        val batches = planner.plan(listOf(createPlainUnit(0, "a"), long, createPlainUnit(2, "c")))

        assertEquals(listOf(listOf(createPlainUnit(0, "a")), listOf(long), listOf(createPlainUnit(2, "c"))), batches.map { it.units })
    }

    @Test
    fun countHtmlWithoutItsTags() {
        val batches = planner.plan(
            listOf(createHtmlUnit(0, "<p>" + "a".repeat(1_000) + "</p>"), createHtmlUnit(1, "<a href=\"x\">" + "b".repeat(1_000) + "</a>")),
        )

        assertEquals(listOf(listOf(0, 1)), batches.map { batch -> batch.units.map { it.id } })
    }

    @Test
    fun countTheFirstBatchAsTheViewportWhenNoUnitIsInIt() {
        val batches = planner.plan(listOf(createPlainUnit(0, "a".repeat(2_000)), createPlainUnit(1, "b")))

        assertEquals(listOf(true, false), batches.map { it.isViewport })
    }

    @Test
    fun markEveryViewportBatchAndNoOther() {
        val batches = planner.plan(
            listOf(createPlainUnit(0, "a".repeat(2_000), vp = true), createPlainUnit(1, "b", vp = true), createPlainUnit(2, "c")),
        )

        assertEquals(listOf(true, true, false), batches.map { it.isViewport })
    }

    @Test
    fun planNothingForAPageWithoutUnits() {
        assertEquals(emptyList<TranslationBatch>(), planner.plan(emptyList()))
    }

    private fun createPlainUnit(id: Int, text: String, vp: Boolean = false) = PageUnit(id, text, isHtml = false, isInViewport = vp)

    private fun createHtmlUnit(id: Int, text: String, vp: Boolean = false) = PageUnit(id, text, isHtml = true, isInViewport = vp)
}
