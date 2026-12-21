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

package com.duckduckgo.sync.impl.ui.setup

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.content.IntentCompat
import com.duckduckgo.sync.impl.ui.SyncEntryPoint
import com.duckduckgo.sync.impl.ui.setup.PreviousSessionReadyContract.Input
import com.duckduckgo.sync.impl.ui.setup.PreviousSessionReadyContract.Output

class PreviousSessionReadyContract : ActivityResultContract<Input, Output>() {
    override fun createIntent(
        context: Context,
        input: Input,
    ): Intent {
        return PreviousSessionReadyActivity.intent(context, input.syncEntryPoint, input.launchSource)
    }

    override fun parseResult(
        resultCode: Int,
        intent: Intent?,
    ): Output {
        return when (resultCode) {
            RESULT_RESUME -> {
                val recoveryCode = intent?.getStringExtra(RECOVERY_CODE_EXTRA_KEY)
                val launchSource = intent?.getStringExtra(LAUNCH_SOURCE_EXTRA_KEY)
                if (recoveryCode != null && launchSource != null) Output.Resume(recoveryCode, launchSource) else Output.Dismissed
            }

            RESULT_CONTINUE_SETUP -> {
                val syncEntryPoint = intent?.let { IntentCompat.getSerializableExtra(it, ORIGINAL_FLOW_EXTRA_KEY, SyncEntryPoint::class.java) }
                val launchSource = intent?.getStringExtra(LAUNCH_SOURCE_EXTRA_KEY)
                if (syncEntryPoint != null && launchSource != null) Output.ContinueSetup(syncEntryPoint, launchSource) else Output.Dismissed
            }

            else -> Output.Dismissed
        }
    }

    data class Input(
        val syncEntryPoint: SyncEntryPoint,
        val launchSource: String,
    )

    sealed interface Output {
        data class Resume(
            val recoveryCode: String,
            val launchSource: String,
        ) : Output

        data class ContinueSetup(
            val syncEntryPoint: SyncEntryPoint,
            val launchSource: String,
        ) : Output

        data object Dismissed : Output
    }

    companion object {
        internal const val RESULT_CONTINUE_SETUP = 220
        internal const val RESULT_RESUME = 221
        private const val ORIGINAL_FLOW_EXTRA_KEY = "original_flow"
        private const val RECOVERY_CODE_EXTRA_KEY = "recovery_code"
        private const val LAUNCH_SOURCE_EXTRA_KEY = "launch_source"

        internal fun resumeResultIntent(recoveryCode: String, launchSource: String): Intent =
            Intent()
                .putExtra(RECOVERY_CODE_EXTRA_KEY, recoveryCode)
                .putExtra(LAUNCH_SOURCE_EXTRA_KEY, launchSource)

        internal fun continueSetupResultIntent(syncEntryPoint: SyncEntryPoint, launchSource: String): Intent =
            Intent()
                .putExtra(ORIGINAL_FLOW_EXTRA_KEY, syncEntryPoint)
                .putExtra(LAUNCH_SOURCE_EXTRA_KEY, launchSource)
    }
}
