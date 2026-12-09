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

package com.duckduckgo.sync.impl.ui.pairing.show

import org.junit.Assert.assertEquals
import org.junit.Test

class FittedQrCodeSizeTest {

    @Test
    fun `content that fits keeps the QR code at its max size`() {
        assertEquals(400, fittedQrCodeSize(viewportHeight = 1000, naturalHeight = 900, qrCodeSizeAtMax = 400, minSize = 180))
    }

    @Test
    fun `content that exactly fills the viewport keeps the QR code at its max size`() {
        assertEquals(400, fittedQrCodeSize(viewportHeight = 900, naturalHeight = 900, qrCodeSizeAtMax = 400, minSize = 180))
    }

    @Test
    fun `content that overflows shrinks the QR code by the overflow`() {
        assertEquals(330, fittedQrCodeSize(viewportHeight = 830, naturalHeight = 900, qrCodeSizeAtMax = 400, minSize = 180))
    }

    @Test
    fun `the QR code shrinks no further than the minimum`() {
        assertEquals(180, fittedQrCodeSize(viewportHeight = 500, naturalHeight = 900, qrCodeSizeAtMax = 400, minSize = 180))
    }

    @Test
    fun `a QR code already below the minimum keeps its size`() {
        assertEquals(150, fittedQrCodeSize(viewportHeight = 200, naturalHeight = 900, qrCodeSizeAtMax = 150, minSize = 180))
    }
}
