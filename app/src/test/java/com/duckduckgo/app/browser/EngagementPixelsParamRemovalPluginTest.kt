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

import com.duckduckgo.app.pixels.AppPixelName.BROWSER_MODE_SWITCHED
import com.duckduckgo.app.pixels.AppPixelName.LONG_PRESS_ASK_DUCK_AI_CLICKED
import com.duckduckgo.app.pixels.AppPixelName.LONG_PRESS_ASK_DUCK_AI_SHOWN
import com.duckduckgo.app.pixels.AppPixelName.TAB_MANAGER_LONG_PRESS
import com.duckduckgo.app.pixels.AppPixelName.TAB_MANAGER_LONG_PRESS_MENU_ITEM_CLICKED
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin.PixelParameter
import org.junit.Assert.assertEquals
import org.junit.Test

class EngagementPixelsParamRemovalPluginTest {

    @Test
    fun whenBrowserModeIsSwitchedThenAtbIsRemoved() {
        val parameters = EngagementPixelsParamRemovalPlugin()
            .names()
            .single { it.first == BROWSER_MODE_SWITCHED.pixelName }
            .second

        assertEquals(PixelParameter.removeAtb(), parameters)
    }

    @Test
    fun whenAskDuckAiIsShownInTheLongPressMenuThenAtbIsRemoved() {
        val parameters = EngagementPixelsParamRemovalPlugin()
            .names()
            .single { it.first == LONG_PRESS_ASK_DUCK_AI_SHOWN.pixelName }
            .second

        assertEquals(PixelParameter.removeAtb(), parameters)
    }

    @Test
    fun whenAskDuckAiIsClickedInTheLongPressMenuThenAtbIsRemoved() {
        val parameters = EngagementPixelsParamRemovalPlugin()
            .names()
            .single { it.first == LONG_PRESS_ASK_DUCK_AI_CLICKED.pixelName }
            .second

        assertEquals(PixelParameter.removeAtb(), parameters)
    }

    @Test
    fun whenTabLongPressMenuPixelsAreSentThenAtbIsRemoved() {
        val names = EngagementPixelsParamRemovalPlugin().names().toMap()

        assertEquals(PixelParameter.removeAtb(), names[TAB_MANAGER_LONG_PRESS.pixelName])
        assertEquals(PixelParameter.removeAtb(), names[TAB_MANAGER_LONG_PRESS_MENU_ITEM_CLICKED.pixelName])
    }
}
