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

package com.duckduckgo.agesignals.impl

import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Failed
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotApplicable
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.NotShared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.Shared
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.UnknownStatus
import com.duckduckgo.agesignals.impl.AgeSignalsOutcome.VerificationRequired
import com.duckduckgo.agesignals.impl.AgeSignalsPixelName.CHECK
import com.duckduckgo.agesignals.impl.AgeSignalsPixelName.FIRST_RESULT
import com.duckduckgo.agesignals.impl.AgeSignalsPixelName.PROMPT_SHOWN
import com.duckduckgo.agesignals.impl.AgeSignalsPixelName.SHARED
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter.PETAL
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.statistics.pixels.Pixel.PixelValues.PETAL_RANDOMIZE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions

class AgeSignalsPixelsTest {

    private val pixel: Pixel = mock()
    private val pixels = AgeSignalsPixels(pixel)

    @Test
    fun whenPlayGivesAUsableAnswerThenTheCheckPixelSaysSuccessWithoutAnErrorCode() {
        listOf(NotApplicable, NotShared, VerificationRequired, Shared, AgeSignalsOutcome.NoSignal).forEach { outcome ->
            clearInvocations(pixel)

            pixels.fireCheck(outcome)

            verifyFiredOnce(CHECK, mapOf("result" to "success", PETAL to PETAL_RANDOMIZE))
        }
    }

    @Test
    fun whenPlayReturnsAnUnknownStatusThenTheCheckPixelSaysFailureWithUnknownStatus() {
        pixels.fireCheck(UnknownStatus)

        verifyFiredOnce(CHECK, mapOf("result" to "failure", "error_code" to "unknown_status", PETAL to PETAL_RANDOMIZE))
    }

    @Test
    fun whenARunFailsThenTheCheckPixelCarriesTheErrorCode() {
        val expectedCodes = mapOf(
            AgeSignalsError.API_NOT_AVAILABLE to "-1",
            AgeSignalsError.PLAY_STORE_NOT_FOUND to "-2",
            AgeSignalsError.NETWORK_ERROR to "-3",
            AgeSignalsError.PLAY_SERVICES_NOT_FOUND to "-4",
            AgeSignalsError.CANNOT_BIND_TO_SERVICE to "-5",
            AgeSignalsError.PLAY_STORE_VERSION_OUTDATED to "-6",
            AgeSignalsError.PLAY_SERVICES_VERSION_OUTDATED to "-7",
            AgeSignalsError.CLIENT_TRANSIENT_ERROR to "-8",
            AgeSignalsError.APP_NOT_OWNED to "-9",
            AgeSignalsError.SDK_VERSION_OUTDATED to "-10",
            AgeSignalsError.DEVICE_NOT_SUPPORTED to "-11",
            AgeSignalsError.INTERNAL_ERROR to "-100",
            AgeSignalsError.UNKNOWN to "unknown",
            AgeSignalsError.TIMEOUT to "timeout",
            AgeSignalsError.ACTIVITY_GONE to "activity_gone",
        )
        assertEquals(AgeSignalsError.entries.toSet(), expectedCodes.keys)

        expectedCodes.forEach { (error, code) ->
            Step.entries.forEach { step ->
                clearInvocations(pixel)

                pixels.fireCheck(Failed(step, error))

                verifyFiredOnce(CHECK, mapOf("result" to "failure", "error_code" to code, PETAL to PETAL_RANDOMIZE))
            }
        }
    }

    @Test
    fun whenThePromptIsShownThenThePromptPixelFiresWithoutData() {
        pixels.firePromptShown()

        verifyFiredOnce(PROMPT_SHOWN, mapOf(PETAL to PETAL_RANDOMIZE))
    }

    @Test
    fun whenPlayReturnsAStateThatCountsThenTheFirstResultPixelFiresOncePerInstallWithThatState() {
        val expected = mapOf(
            VerificationRequired to "verification_required",
            AgeSignalsOutcome.NoSignal to "no_signal",
            NotShared to "not_shared",
        )
        expected.forEach { (outcome, result) ->
            listOf(true, false).forEach { accessRequested ->
                clearInvocations(pixel)

                pixels.fireFirstResult(outcome, accessRequested)

                verify(pixel).fire(
                    eq(FIRST_RESULT),
                    eq(mapOf("result" to result, "access_requested" to "$accessRequested", PETAL to PETAL_RANDOMIZE)),
                    any(),
                    eq(Unique()),
                )
                verifyNoMoreInteractions(pixel)
            }
        }
    }

    @Test
    fun whenPlaySharesTheSignalThenTheFirstResultAndSharedPixelsFireOncePerInstall() {
        listOf(true, false).forEach { accessRequested ->
            clearInvocations(pixel)

            pixels.fireFirstResult(Shared, accessRequested)

            verify(pixel).fire(
                eq(FIRST_RESULT),
                eq(mapOf("result" to "shared", "access_requested" to "$accessRequested", PETAL to PETAL_RANDOMIZE)),
                any(),
                eq(Unique()),
            )
            verify(pixel).fire(eq(SHARED), eq(mapOf(PETAL to PETAL_RANDOMIZE)), any(), eq(Unique()))
            verifyNoMoreInteractions(pixel)
        }
    }

    @Test
    fun whenTheOutcomeIsNotApplicableUnknownOrAFailureThenNoFirstResultPixelFires() {
        val outcomes = listOf(NotApplicable, UnknownStatus) +
            AgeSignalsError.entries.flatMap { error -> Step.entries.map { Failed(it, error) } }
        assertTrue(outcomes.any { it.isFinal } && outcomes.any { it is Failed && !it.isFinal })

        outcomes.forEach { outcome ->
            pixels.fireFirstResult(outcome, accessRequested = true)
            pixels.fireFirstResult(outcome, accessRequested = false)
        }

        verifyNoInteractions(pixel)
    }

    @Test
    fun whenAnyOutcomeIsReportedThenNoParameterValueNamesAnOutcomeOrAStep() {
        val outcomes = listOf(NotApplicable, NotShared, VerificationRequired, Shared, UnknownStatus) +
            AgeSignalsError.entries.flatMap { error -> Step.entries.map { Failed(it, error) } }
        val forbidden = (outcomes.map { it.javaClass.simpleName } + Step.entries.map { it.name }).map { it.lowercase() }.toSet()

        outcomes.forEach { pixels.fireCheck(it) }
        pixels.firePromptShown()

        val parameters = argumentCaptor<Map<String, String>>()
        verify(pixel, atLeastOnce()).fire(any<Pixel.PixelName>(), parameters.capture(), any(), any())
        val values = parameters.allValues.flatMap { it.values }.map { it.lowercase() }.toSet()
        assertTrue("leaked: ${values intersect forbidden}", (values intersect forbidden).isEmpty())
    }

    private fun verifyFiredOnce(name: AgeSignalsPixelName, parameters: Map<String, String>) {
        verify(pixel).fire(eq(name), eq(parameters), any(), eq(Count))
        verifyNoMoreInteractions(pixel)
    }
}
