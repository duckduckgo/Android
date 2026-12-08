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

package com.duckduckgo.app.browser

import com.duckduckgo.app.global.view.ORIGIN_HATCH
import com.duckduckgo.dataclearing.api.fire.FireDialog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefocusAfterFireDialogTest {

    @Test
    fun whenABurnFromTheHatchIsConfirmedThenEveryOutcomeArmsTheRefocus() {
        listOf(
            FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_COMPLETE,
            FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_FEATURE_NOT_SUPPORTED,
            FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_ERROR,
        ).forEach { event ->
            assertTrue(event, refocusesInputAfterFireDialog(event, origin = ORIGIN_HATCH, armed = false))
        }
    }

    @Test
    fun whenTheDialogShowsOrIsCancelledThenTheRefocusIsDisarmed() {
        assertFalse(refocusesInputAfterFireDialog(FireDialog.EVENT_ON_SHOW, origin = ORIGIN_HATCH, armed = true))
        assertFalse(refocusesInputAfterFireDialog(FireDialog.EVENT_ON_CANCEL, origin = ORIGIN_HATCH, armed = true))
    }

    @Test
    fun whenTheHatchDialogIsCancelledThenNothingIsArmed() {
        assertFalse(refocusesInputAfterFireDialog(FireDialog.EVENT_ON_CANCEL, origin = ORIGIN_HATCH, armed = false))
    }

    @Test
    fun whenABurnFromElsewhereCompletesThenTheRefocusIsNotArmed() {
        assertFalse(refocusesInputAfterFireDialog(FireDialog.EVENT_ON_SINGLE_TAB_CLEAR_COMPLETE, origin = null, armed = false))
    }

    @Test
    fun whenTheClearingStartsThenAnArmedRefocusWaitsForTheOutcome() {
        assertFalse(refocusesInputAfterFireDialog(FireDialog.EVENT_CLEAR_WITHOUT_RESTART_STARTED, origin = null, armed = false))
        assertTrue(refocusesInputAfterFireDialog(FireDialog.EVENT_CLEAR_WITHOUT_RESTART_STARTED, origin = null, armed = true))
    }
}
