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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceFragmentViewModel.ViewState
import com.duckduckgo.common.ui.compose.button.DaxPrimaryButton
import com.duckduckgo.common.ui.compose.listitem.DaxTwoLineListItem
import com.duckduckgo.common.ui.compose.textfield.DaxTextField
import com.duckduckgo.common.ui.compose.textfield.DaxTextFieldLineLimits
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.mobile.android.R as CommonR

@Composable
fun ComposeReferenceFragmentContent(
    viewState: ViewState,
    onIncrementClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nameState = rememberTextFieldState()
    val contentPadding = dimensionResource(CommonR.dimen.keyline_4)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DuckDuckGoTheme.colors.backgrounds.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .verticalScroll(rememberScrollState()),
    ) {
        DaxTwoLineListItem(
            primaryText = stringResource(R.string.composeReferenceCount),
            secondaryText = viewState.count.toString(),
        )
        DaxPrimaryButton(
            text = stringResource(R.string.composeReferenceIncrement),
            onClick = onIncrementClicked,
            modifier = Modifier.padding(all = contentPadding),
        )
        DaxTextField(
            state = nameState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(all = contentPadding),
            label = stringResource(R.string.composeReferenceNameLabel),
            lineLimits = DaxTextFieldLineLimits.SingleLine,
        )
    }
}

@PreviewLightDark
@Composable
private fun ComposeReferenceFragmentContentPreview() {
    DuckDuckGoTheme {
        ComposeReferenceFragmentContent(
            viewState = ViewState(count = 3),
            onIncrementClicked = {},
        )
    }
}
