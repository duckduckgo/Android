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

package com.duckduckgo.localmodels.impl

import com.duckduckgo.localmodels.api.LocalModelsConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelsSettingsStoreTest {

    private val config = object : LocalModelsConfig {
        override val settings = MutableStateFlow<String?>(null)
    }

    @Test
    fun whenFeatureOffThenNoEngineIsAllowed() {
        assertEquals(DEFAULTS.copy(enabled = false, runtimes = emptySet()), LocalModelsSettingsStore.parse(null))
    }

    @Test
    fun whenConfigNotReadYetThenNoEngineIsAllowed() = runTest(UnconfinedTestDispatcher()) {
        val unread = object : LocalModelsConfig {
            override val settings = MutableSharedFlow<String?>()
        }
        val testee = LocalModelsSettingsStore(unread, backgroundScope)

        assertFalse(testee.settings.value.enabled)
        assertEquals(emptySet<String>(), testee.settings.value.runtimes)
    }

    @Test
    fun whenSettingsEmptyThenDefaultsAreUsed() {
        assertEquals(DEFAULTS, LocalModelsSettingsStore.parse("{}"))
    }

    @Test
    fun whenSettingsAreNotJsonThenDefaultsAreUsed() {
        assertEquals(DEFAULTS, LocalModelsSettingsStore.parse("not json"))
    }

    @Test
    fun whenRuntimesListedThenOnlyThoseAreAllowed() {
        assertEquals(setOf("aicore"), LocalModelsSettingsStore.parse("""{"runtimes":["aicore"]}""").runtimes)
        assertEquals(emptySet<String>(), LocalModelsSettingsStore.parse("""{"runtimes":[]}""").runtimes)
    }

    @Test
    fun whenRuntimesIsNotAStringListThenAllAreAllowed() {
        assertNull(LocalModelsSettingsStore.parse("""{"runtimes":"aicore"}""").runtimes)
        assertNull(LocalModelsSettingsStore.parse("""{"runtimes":["aicore",1]}""").runtimes)
    }

    @Test
    fun whenMinRamGbSetThenItIsUsed() {
        assertEquals(6, LocalModelsSettingsStore.parse("""{"minRamGb":6}""").minRamGb)
    }

    @Test
    fun whenMinRamGbInvalidThenDefaultIsUsed() {
        assertEquals(8, LocalModelsSettingsStore.parse("""{"minRamGb":0}""").minRamGb)
        assertEquals(8, LocalModelsSettingsStore.parse("""{"minRamGb":-2}""").minRamGb)
        assertEquals(8, LocalModelsSettingsStore.parse("""{"minRamGb":"6"}""").minRamGb)
    }

    @Test
    fun whenModelSpecValidThenItIsKept() {
        val settings = LocalModelsSettingsStore.parse(withLiteRtModel(VALID_MODEL))

        assertEquals(mapOf("litert" to VALID_SPEC), settings.models)
    }

    @Test
    fun whenModelSpecInvalidThenItIsDropped() {
        val invalidModels = listOf(
            VALID_MODEL.replace("https://", "http://"),
            VALID_MODEL.replace("\"bytes\":2481831936", "\"bytes\":0"),
            VALID_MODEL.replace(SHA, SHA.drop(1)),
            VALID_MODEL.replace(SHA, SHA.replaceFirst('3', 'z')),
            VALID_MODEL.replace("\"id\":\"gemma\",", ""),
            "\"gemma\"",
        )

        invalidModels.forEach { model ->
            assertEquals(model, emptyMap<String, LocalModelSpec>(), LocalModelsSettingsStore.parse(withLiteRtModel(model)).models)
        }
    }

    @Test
    fun whenConfigChangesThenSettingsFollow() = runTest(UnconfinedTestDispatcher()) {
        val testee = LocalModelsSettingsStore(config, backgroundScope)
        assertFalse(testee.settings.value.enabled)

        config.settings.value = """{"runtimes":["litert"]}"""
        assertTrue(testee.settings.value.enabled)
        assertEquals(setOf("litert"), testee.settings.value.runtimes)

        config.settings.value = null
        assertFalse(testee.settings.value.enabled)
    }

    private fun withLiteRtModel(model: String) = """{"models":{"litert":$model}}"""

    private companion object {
        val DEFAULTS = LocalModelsSettings(enabled = true, runtimes = null, minRamGb = 8, models = emptyMap())
        const val SHA = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"
        const val URL = "https://example.com/model.litertlm"
        const val VALID_MODEL = """{"id":"gemma","name":"Gemma","bytes":2481831936,"url":"$URL","sha256":"$SHA"}"""
        val VALID_SPEC = LocalModelSpec(id = "gemma", name = "Gemma", bytes = 2481831936, url = URL, sha256 = SHA)
    }
}
