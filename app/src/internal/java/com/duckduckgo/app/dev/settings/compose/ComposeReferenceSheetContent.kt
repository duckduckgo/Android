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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceSheetViewModel.ViewState
import com.duckduckgo.common.ui.compose.button.DaxGhostButton
import com.duckduckgo.common.ui.compose.button.DaxPrimaryButton
import com.duckduckgo.common.ui.compose.text.DaxText
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.mobile.android.R as CommonR

@Composable
fun ComposeReferenceSheetContent(
    viewState: ViewState,
    onIncrementClicked: () -> Unit,
    onCloseClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .nestedScroll(rememberNestedScrollInteropConnection())
            .verticalScroll(rememberScrollState())
            .padding(all = dimensionResource(CommonR.dimen.keyline_5)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(CommonR.dimen.keyline_4)),
    ) {
        DaxText(
            text = stringResource(R.string.composeReferenceSheetTitle),
            style = DuckDuckGoTheme.typography.h2,
        )
        DaxText(
            text = stringResource(R.string.composeReferenceSheetBody),
            color = DuckDuckGoTheme.textColors.secondary,
        )
        DaxText(text = stringResource(R.string.composeReferenceSheetCount, viewState.count))
        DaxPrimaryButton(
            text = stringResource(R.string.composeReferenceIncrement),
            onClick = onIncrementClicked,
        )
        DaxGhostButton(
            text = stringResource(R.string.composeReferenceClose),
            onClick = onCloseClicked,
        )
    }
}

@PreviewLightDark
@Composable
private fun ComposeReferenceSheetContentPreview() {
    DuckDuckGoTheme {
        ComposeReferenceSheetContent(
            viewState = ViewState(count = 3),
            onIncrementClicked = {},
            onCloseClicked = {},
        )
    }
}
