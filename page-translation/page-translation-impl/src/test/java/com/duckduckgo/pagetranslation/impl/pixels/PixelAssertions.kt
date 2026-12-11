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

package com.duckduckgo.pagetranslation.impl.pixels

import com.duckduckgo.app.statistics.pixels.Pixel
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

fun Pixel.verifyCountAndDaily(name: String, parameters: Map<String, String> = emptyMap()) {
    verify(this).enqueueFire("m_page_translation_${name}_c", parameters)
    verify(this).enqueueFire("m_page_translation_${name}_d", parameters, type = Pixel.PixelType.Daily())
}

fun Pixel.verifyDailyOnly(name: String, tag: String, parameters: Map<String, String> = emptyMap()) {
    verify(this, never()).enqueueFire(eq("m_page_translation_${name}_c"), any(), any(), any())
    verify(this).enqueueFire("m_page_translation_${name}_d", parameters, type = Pixel.PixelType.Daily("m_page_translation_${name}_d$tag"))
}
