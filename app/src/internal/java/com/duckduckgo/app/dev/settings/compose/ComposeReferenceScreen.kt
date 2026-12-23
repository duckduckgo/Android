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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceViewModel.UserMessage
import com.duckduckgo.app.dev.settings.compose.ComposeReferenceViewModel.ViewState
import com.duckduckgo.common.ui.compose.appbars.DaxTopAppBar
import com.duckduckgo.common.ui.compose.appbars.DaxTopAppBarNavigationIcon
import com.duckduckgo.common.ui.compose.button.DaxPrimaryButton
import com.duckduckgo.common.ui.compose.dialog.DaxTextAlertDialog
import com.duckduckgo.common.ui.compose.layout.DaxScaffold
import com.duckduckgo.common.ui.compose.listitem.DaxOneLineListItem
import com.duckduckgo.common.ui.compose.listitem.DaxSectionHeader
import com.duckduckgo.common.ui.compose.listitem.DaxTwoLineListItem
import com.duckduckgo.common.ui.compose.progress.DaxProgressSpinner
import com.duckduckgo.common.ui.compose.snackbar.DaxSnackbar
import com.duckduckgo.common.ui.compose.textfield.DaxTextField
import com.duckduckgo.common.ui.compose.textfield.DaxTextFieldLineLimits
import com.duckduckgo.common.ui.compose.theme.DuckDuckGoTheme
import com.duckduckgo.mobile.android.R as CommonR

@Composable
fun ComposeReferenceScreen(
    viewState: ViewState,
    onBackClicked: () -> Unit,
    onBackWithUnsavedName: () -> Unit,
    onSaveClicked: (String) -> Unit,
    onDetailsClicked: () -> Unit,
    onDiscardConfirmed: () -> Unit,
    onDiscardDismissed: () -> Unit,
    onUserMessageShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nameState = rememberTextFieldState()
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler(enabled = nameState.text.isNotEmpty(), onBack = onBackWithUnsavedName)

    UserMessageEffect(
        userMessage = viewState.userMessage,
        snackbarHostState = snackbarHostState,
        onUserMessageShown = onUserMessageShown,
    )

    DaxScaffold(
        modifier = modifier,
        topBar = {
            DaxTopAppBar(
                title = stringResource(R.string.composeReferenceTitle),
                navigationIcon = DaxTopAppBarNavigationIcon.Back(onBackClicked),
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { snackbarData -> DaxSnackbar(snackbarData = snackbarData) }
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        if (viewState.isLoading) {
            DaxProgressSpinner(modifier = Modifier.padding(innerPadding))
        } else {
            LoadedContent(
                viewState = viewState,
                nameState = nameState,
                onSaveClicked = onSaveClicked,
                onDetailsClicked = onDetailsClicked,
                modifier = Modifier
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            )
        }
    }

    if (viewState.showDiscardDialog) {
        DaxTextAlertDialog(
            onDismissRequest = onDiscardDismissed,
            title = stringResource(R.string.composeReferenceDiscardTitle),
            message = stringResource(R.string.composeReferenceDiscardMessage),
            positiveButtonText = stringResource(R.string.composeReferenceDiscardConfirm),
            onPositiveClick = onDiscardConfirmed,
            negativeButtonText = stringResource(R.string.composeReferenceDiscardCancel),
            onNegativeClick = onDiscardDismissed,
        )
    }
}

@Composable
private fun LoadedContent(
    viewState: ViewState,
    nameState: TextFieldState,
    onSaveClicked: (String) -> Unit,
    onDetailsClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentPadding = dimensionResource(CommonR.dimen.keyline_4)

    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        DaxOneLineListItem(
            primaryText = stringResource(R.string.composeReferenceOpenSheet),
            onClick = onDetailsClicked,
        )
        if (viewState.showSavedNames) {
            SavedNames(savedNames = viewState.savedNames)
        }
        DaxSectionHeader(title = stringResource(R.string.composeReferenceSectionInput), overflowMenuEnabled = false)
        DaxTextField(
            state = nameState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = contentPadding),
            label = stringResource(R.string.composeReferenceNameLabel),
            lineLimits = DaxTextFieldLineLimits.SingleLine,
            error = if (viewState.showNameError) stringResource(R.string.composeReferenceNameError) else null,
        )
        DaxPrimaryButton(
            text = stringResource(R.string.composeReferenceSave),
            onClick = { onSaveClicked(nameState.text.toString()) },
            modifier = Modifier.padding(all = contentPadding),
        )
    }
}

@Composable
private fun SavedNames(savedNames: List<String>) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    DaxSectionHeader(title = stringResource(R.string.composeReferenceSectionSavedNames), overflowMenuEnabled = false)
    DaxTwoLineListItem(
        primaryText = stringResource(
            if (expanded) R.string.composeReferenceHideSavedNames else R.string.composeReferenceShowSavedNames,
        ),
        secondaryText = savedNames.size.toString(),
        onClick = { expanded = !expanded },
    )
    if (expanded) {
        savedNames.forEach { name ->
            DaxOneLineListItem(primaryText = name)
        }
    }
}

@Composable
private fun UserMessageEffect(
    userMessage: UserMessage?,
    snackbarHostState: SnackbarHostState,
    onUserMessageShown: () -> Unit,
) {
    val text = when (userMessage) {
        is UserMessage.NameSaved -> stringResource(R.string.composeReferenceNameSaved, userMessage.name)
        null -> return
    }
    LaunchedEffect(userMessage) {
        snackbarHostState.showSnackbar(message = text)
        onUserMessageShown()
    }
}

@PreviewLightDark
@Composable
private fun ComposeReferenceScreenPreview() {
    DuckDuckGoTheme {
        ComposeReferenceScreen(
            viewState = ViewState(
                isLoading = false,
                showSavedNames = true,
                savedNames = listOf("Dax"),
            ),
            onBackClicked = {},
            onBackWithUnsavedName = {},
            onSaveClicked = {},
            onDetailsClicked = {},
            onDiscardConfirmed = {},
            onDiscardDismissed = {},
            onUserMessageShown = {},
        )
    }
}
