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
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.duckduckgo.app.browser.R
import com.duckduckgo.common.ui.compose.button.DaxPrimaryButton
import com.duckduckgo.common.ui.compose.text.DaxText
import com.duckduckgo.common.ui.compose.textfield.DaxTextField
import com.duckduckgo.common.ui.compose.textfield.DaxTextFieldLineLimits
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.mobile.android.R as CommonR

@Composable
fun ComposeReferenceDialogContent(
    onCloseClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nameState = rememberTextFieldState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(all = dimensionResource(CommonR.dimen.keyline_5)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(CommonR.dimen.keyline_4)),
    ) {
        DaxText(
            text = stringResource(R.string.composeReferenceDialogTitle),
            style = DuckDuckGoTheme.typography.h2,
        )
        DaxTextField(
            state = nameState,
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.composeReferenceNameLabel),
            lineLimits = DaxTextFieldLineLimits.SingleLine,
        )
        DaxPrimaryButton(
            text = stringResource(R.string.composeReferenceClose),
            onClick = onCloseClicked,
        )
    }
}

@PreviewLightDark
@Composable
private fun ComposeReferenceDialogContentPreview() {
    DuckDuckGoTheme {
        ComposeReferenceDialogContent(onCloseClicked = {})
    }
}
