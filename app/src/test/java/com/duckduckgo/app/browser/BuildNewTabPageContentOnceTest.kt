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

import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BuildNewTabPageContentOnceTest {

    private val container = FrameLayout(ApplicationProvider.getApplicationContext())
    private var builds = 0

    @Test
    fun whenAskedOnEveryRoundTripThenTheContentIsBuiltOnce() {
        repeat(3) { buildNewTabPageContentOnce(container) { builds++ } }

        assertEquals(1, builds)
    }

    @Test
    fun whenTheContainerAlreadyHasContentThenNothingIsBuilt() {
        container.addView(View(container.context))

        buildNewTabPageContentOnce(container) { builds++ }

        assertEquals(0, builds)
    }

    @Test
    fun whenTheViewIsRecreatedThenItsNewContainerIsBuiltAgain() {
        buildNewTabPageContentOnce(container) { builds++ }

        buildNewTabPageContentOnce(FrameLayout(container.context)) { builds++ }

        assertEquals(2, builds)
    }
}
