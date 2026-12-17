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

package com.duckduckgo.duckchat.impl.responseready.optincard

import com.duckduckgo.duckchat.impl.feature.DuckChatFeature
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

class OptInCardRemoteSettingsTest {

    private val feature = FakeFeatureToggleFactory.create(DuckChatFeature::class.java)
    private val defaults = OptInCardRemoteSettings(
        longResponse = 10.seconds,
        showsBeforeCooldown = 4,
        cooldowns = listOf(7.days, 14.days, 90.days),
        longResponsesBeforeReshow = 3,
        confirmation = 3.seconds,
    )

    private fun read(json: String?): OptInCardRemoteSettings {
        feature.responseReadyOptInCard().setRawStoredState(State(settings = json))
        return feature.optInCardRemoteSettings()
    }

    @Test
    fun `when no settings then every value is its default`() {
        assertEquals(defaults, read(null))
    }

    @Test
    fun `when every key is set then every value is read`() {
        val json = """{"longResponseSeconds":5,"showsBeforeCooldown":2,"cooldownDays":[1,2],"longResponsesBeforeReshow":6,"confirmationSeconds":4}"""

        assertEquals(OptInCardRemoteSettings(5.seconds, 2, listOf(1.days, 2.days), 6, 4.seconds), read(json))
    }

    @Test
    fun `when only longResponseSeconds is set then only it changes`() {
        assertEquals(defaults.copy(longResponse = 20.seconds), read("""{"longResponseSeconds":20}"""))
    }

    @Test
    fun `when only showsBeforeCooldown is set then only it changes`() {
        assertEquals(defaults.copy(showsBeforeCooldown = 1), read("""{"showsBeforeCooldown":1}"""))
    }

    @Test
    fun `when only cooldownDays is set then only it changes`() {
        assertEquals(defaults.copy(cooldowns = listOf(30.days)), read("""{"cooldownDays":[30]}"""))
    }

    @Test
    fun `when cooldownDays has fractions then they are read as parts of a day`() {
        assertEquals(defaults.copy(cooldowns = listOf(12.hours, 1.days)), read("""{"cooldownDays":[0.5,1]}"""))
    }

    @Test
    fun `when only longResponsesBeforeReshow is set then only it changes`() {
        assertEquals(defaults.copy(longResponsesBeforeReshow = 1), read("""{"longResponsesBeforeReshow":1}"""))
    }

    @Test
    fun `when only confirmationSeconds is set then only it changes`() {
        assertEquals(defaults.copy(confirmation = 9.seconds), read("""{"confirmationSeconds":9}"""))
    }

    @Test
    fun `when values are zero, negative or not numbers then each falls back on its own`() {
        val json = """{"longResponseSeconds":0,"showsBeforeCooldown":-1,"longResponsesBeforeReshow":"many","confirmationSeconds":7}"""

        assertEquals(defaults.copy(confirmation = 7.seconds), read(json))
    }

    @Test
    fun `when cooldownDays is empty then it falls back`() {
        assertEquals(defaults, read("""{"cooldownDays":[]}"""))
    }

    @Test
    fun `when cooldownDays has a non-positive entry then it falls back`() {
        assertEquals(defaults, read("""{"cooldownDays":[7,0,90]}"""))
    }

    @Test
    fun `when cooldownDays has a non-number entry then it falls back`() {
        assertEquals(defaults, read("""{"cooldownDays":[7,"x"]}"""))
    }

    @Test
    fun `when cooldownDays is not an array then it falls back`() {
        assertEquals(defaults, read("""{"cooldownDays":7}"""))
    }

    @Test
    fun `when settings do not parse then every value is its default`() {
        assertEquals(defaults, read("not-json"))
    }

    @Test
    fun `when the kill switch is not set remotely then it is off`() {
        assertFalse(feature.responseReadyOptInCard().isEnabled())
    }
}
