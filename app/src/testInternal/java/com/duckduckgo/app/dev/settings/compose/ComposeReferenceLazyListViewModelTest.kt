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

package com.duckduckgo.app.dev.settings.compose

import com.duckduckgo.common.test.CoroutineTestRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class ComposeReferenceLazyListViewModelTest {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val items = listOf("Item 1", "Item 2")

    private val repository = object : ComposeReferenceRepository {
        override suspend fun savedNames(): List<String> = emptyList()

        override suspend fun saveName(name: String) = Unit

        override suspend fun items(): List<String> = items
    }

    @Test
    fun whenCreatedThenItemsLoadedFromRepository() {
        val viewState = ComposeReferenceLazyListViewModel(
            repository = repository,
            dispatcherProvider = coroutineRule.testDispatcherProvider,
        ).viewState.value

        assertFalse(viewState.isLoading)
        assertEquals(items, viewState.items)
    }
}
