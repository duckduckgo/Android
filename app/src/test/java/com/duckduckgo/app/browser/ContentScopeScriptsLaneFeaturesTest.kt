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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.contentscopescripts.api.ContentScopeJsMessageHandlersPlugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import java.io.File

@RunWith(AndroidJUnit4::class)
class ContentScopeScriptsLaneFeaturesTest {

    @Test
    fun `features handled in lanes are the ones without domain restricted handlers`() {
        val handlers =
            handlerPluginClasses().map { pluginClass ->
                val plugin =
                    pluginClass.fields.firstOrNull { it.name == "INSTANCE" }?.get(null)
                        ?: pluginClass.constructors.single().let { constructor ->
                            constructor.newInstance(*constructor.parameterTypes.map { mock(it) }.toTypedArray())
                        }
                (plugin as ContentScopeJsMessageHandlersPlugin).getJsMessageHandler()
            }
        assertTrue("found only ${handlers.size} handlers, is the source scan still finding them?", handlers.size > 20)

        val laneFeatures =
            handlers
                .groupBy { it.featureName }
                .filterValues { featureHandlers -> featureHandlers.all { it.allowedDomains.isEmpty() } }
                .keys

        assertEquals(
            "With optimizeContentScopeMessaging on, these features are handled in lanes, after the JavaBridge call returns and " +
                "without checking which document sent the message. Review that a changed feature is safe to handle that way.",
            setOf("breakageReporting", "browserUiLock", "pageContext", "webCompat", "webEvents"),
            laneFeatures,
        )
    }

    private fun handlerPluginClasses(): List<Class<*>> =
        File("..")
            .canonicalFile
            .walkTopDown()
            .onEnter { it.name !in SKIPPED_DIRECTORIES && !it.name.startsWith(".") }
            .filter { it.isFile && it.extension == "kt" && "${File.separator}src${File.separator}main${File.separator}" in it.path }
            .flatMap { file ->
                val source = file.readText()
                val packageName = PACKAGE.find(source)?.groupValues?.get(1) ?: return@flatMap emptySequence()
                PLUGIN_CLASS.findAll(source).map { Class.forName("$packageName.${it.groupValues[1]}") }
            }.toList()

    private companion object {
        val PACKAGE = Regex("""^package\s+([\w.]+)""", RegexOption.MULTILINE)
        val PLUGIN_CLASS =
            Regex(
                """^(?:(?:private|internal|public|open|data)\s+)*(?:class|object)\s+(\w+)[^{]*?[:,]\s*ContentScopeJsMessageHandlersPlugin\b""",
                RegexOption.MULTILINE,
            )
        val SKIPPED_DIRECTORIES = setOf("build", "test", "androidTest", "node_modules", "submodules")
    }
}
