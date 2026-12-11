/*
 * Copyright 2019 The Android Open Source Project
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

package com.duckduckgo.common.ui.internal.ui.palette

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.duckduckgo.common.ui.compose.button.DaxPrimaryButton
import com.duckduckgo.common.ui.compose.text.DaxText
import com.duckduckgo.mobile.android.R as CommonR

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ComposeMaestroReference() {
    val packageName = LocalContext.current.packageName
    var status by rememberSaveable { mutableStateOf("Choose a selector") }
    val contentPadding = dimensionResource(CommonR.dimen.keyline_4)

    Column(
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .padding(start = contentPadding, bottom = contentPadding),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(CommonR.dimen.keyline_1)),
    ) {
        DaxText(text = "Compose selector proof", modifier = Modifier.semantics { heading() })
        DaxPrimaryButton(
            text = "Use simple ID",
            onClick = { status = "Simple ID selected" },
            modifier = Modifier.testTag("compose_maestro_simple"),
        )
        DaxPrimaryButton(
            text = "Use fully qualified ID",
            onClick = { status = "Fully qualified ID selected" },
            modifier = Modifier.testTag("$packageName:id/compose_maestro_qualified"),
        )
        DaxText(text = status)
    }
}
