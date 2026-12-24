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

import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WithoutSystemBarInsetsTest {

    @Test
    fun whenThereAreSystemBarAndCutoutInsetsThenTheyAreZeroed() {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(Type.statusBars(), Insets.of(0, 63, 0, 0))
            .setInsets(Type.navigationBars(), Insets.of(0, 0, 0, 63))
            .setInsets(Type.displayCutout(), Insets.of(0, 80, 0, 0))
            .build()

        val result = insets.withoutSystemBarInsets()

        assertEquals(Insets.NONE, result.getInsets(Type.systemBars() or Type.displayCutout()))
    }

    @Test
    fun whenThereIsAnImeInsetThenItIsKept() {
        val ime = Insets.of(0, 0, 0, 800)
        val insets = WindowInsetsCompat.Builder()
            .setInsets(Type.navigationBars(), Insets.of(0, 0, 0, 63))
            .setInsets(Type.ime(), ime)
            .build()

        assertEquals(ime, insets.withoutSystemBarInsets().getInsets(Type.ime()))
    }

    @Test
    fun whenThereAreNoSystemBarInsetsThenTheSameInsetsAreReturned() {
        val insets = WindowInsetsCompat.Builder().setInsets(Type.ime(), Insets.of(0, 0, 0, 800)).build()

        assertSame(insets, insets.withoutSystemBarInsets())
    }

    @Test
    @Config(sdk = [28])
    fun whenImeAndSystemBarInsetsCannotBeToldApartThenTheSameInsetsAreReturned() {
        val insets = WindowInsetsCompat.Builder().setInsets(Type.navigationBars(), Insets.of(0, 0, 0, 63)).build()

        assertSame(insets, insets.withoutSystemBarInsets())
    }
}
