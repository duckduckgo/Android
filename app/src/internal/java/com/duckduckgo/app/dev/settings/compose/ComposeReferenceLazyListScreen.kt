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

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceLazyListViewModel.ViewState
import com.duckduckgo.common.ui.compose.appbars.DaxTopAppBar
import com.duckduckgo.common.ui.compose.appbars.DaxTopAppBarNavigationIcon
import com.duckduckgo.common.ui.compose.layout.DaxScaffold
import com.duckduckgo.common.ui.compose.listitem.DaxOneLineListItem
import com.duckduckgo.common.ui.compose.progress.DaxProgressSpinner
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme

@Composable
fun ComposeReferenceLazyListScreen(
    viewState: ViewState,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DaxScaffold(
        modifier = modifier,
        topBar = {
            DaxTopAppBar(
                title = stringResource(R.string.composeReferenceLazyListTitle),
                navigationIcon = DaxTopAppBarNavigationIcon.Back(onBackClicked),
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        if (viewState.isLoading) {
            DaxProgressSpinner(modifier = Modifier.padding(innerPadding))
        } else {
            ItemList(
                items = viewState.items,
                contentPadding = innerPadding,
            )
        }
    }
}

@Composable
private fun ItemList(
    items: List<String>,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.consumeWindowInsets(contentPadding),
        state = rememberLazyListState(),
        contentPadding = contentPadding,
    ) {
        items(items = items, key = { item -> item }) { item ->
            DaxOneLineListItem(primaryText = item)
        }
    }
}

@PreviewLightDark
@Composable
private fun ComposeReferenceLazyListScreenPreview() {
    DuckDuckGoTheme {
        ComposeReferenceLazyListScreen(
            viewState = ViewState(isLoading = false, items = listOf("Item 1", "Item 2", "Item 3")),
            onBackClicked = {},
        )
    }
}
