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

package com.duckduckgo.common.utils.file

import com.duckduckgo.common.utils.DefaultDispatcherProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AndroidFileDeleterTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val dispatchers = DefaultDispatcherProvider()
    private val testee = AndroidFileDeleter(dispatchers)

    @Test
    fun whenTwoDeletesOfTheSameDirectoryRunConcurrentlyThenBothCompleteAndDirectoryIsGone() = runBlocking {
        repeat(ITERATIONS) {
            val previews = createTabPreviewsDirectory()

            List(CONCURRENT_DELETES) { async(dispatchers.io()) { testee.deleteDirectory(previews) } }.awaitAll()

            assertFalse(previews.exists())
        }
    }

    @Test
    fun whenContentsAreDeletedConcurrentlyThenBothSucceedAndParentIsKept() = runBlocking {
        repeat(ITERATIONS) {
            val previews = createTabPreviewsDirectory()

            val results = List(CONCURRENT_DELETES) { async(dispatchers.io()) { testee.deleteContents(previews) } }.awaitAll()

            assertTrue(results.all { it.isSuccess })
            assertTrue(previews.exists())
            assertTrue(previews.listFiles()!!.isEmpty())
        }
    }

    @Test
    fun whenAFileCannotBeDeletedThenDeleteContentsFails() = runBlocking {
        val previews = createTabPreviewsDirectory()
        val lockedTab = File(previews, "tab0").apply { setWritable(false) }
        try {
            assumeFalse("running as root, so the folder stays writable", lockedTab.canWrite())

            val result = testee.deleteContents(previews)

            assertTrue(result.exceptionOrNull() is FileDeleteException)
            assertTrue(File(lockedTab, "preview0.jpg").exists())
        } finally {
            lockedTab.setWritable(true)
        }
    }

    @Test
    fun whenDirectoryDoesNotExistThenDeleteDirectoryDoesNothing() = runBlocking {
        val missing = File(temporaryFolder.root, "missing")

        testee.deleteDirectory(missing)

        assertFalse(missing.exists())
    }

    // Mirrors the tab-preview layout: one folder per tab, each holding its preview images.
    private fun createTabPreviewsDirectory(): File {
        val previews = File(temporaryFolder.root, "tabPreviews").apply { mkdirs() }
        repeat(TABS) { tab ->
            val tabDir = File(previews, "tab$tab").apply { mkdirs() }
            repeat(PREVIEWS_PER_TAB) { File(tabDir, "preview$it.jpg").writeText("x") }
        }
        return previews
    }

    private companion object {
        const val ITERATIONS = 50
        const val CONCURRENT_DELETES = 2
        const val TABS = 100
        const val PREVIEWS_PER_TAB = 2
    }
}
