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

package com.duckduckgo.duckchat.impl.contextual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RealContextualPendingImagesTest {

    private val testee = RealContextualPendingImages()

    @Test
    fun `when another tab takes the image then it gets nothing and the image keeps waiting`() {
        testee.put("tab-a", "token")

        assertNull(testee.take("tab-b"))
        assertEquals("token", testee.take("tab-a"))
    }

    @Test
    fun `when the image is taken then it is gone`() {
        testee.put("tab-a", "token")

        testee.take("tab-a")

        assertFalse(testee.has("tab-a"))
        assertNull(testee.take("tab-a"))
    }

    @Test
    fun `when a new image is put before the first is taken then it replaces it`() {
        testee.put("tab-a", "first")
        testee.put("tab-b", "second")

        assertNull(testee.take("tab-a"))
        assertEquals("second", testee.take("tab-b"))
    }

    @Test
    fun `when an image starts a new chat then only its tab sees that`() {
        testee.put("tab-a", "token", startsNewChat = true)

        assertTrue(testee.startsNewChat("tab-a"))
        assertFalse(testee.startsNewChat("tab-b"))
    }
}
