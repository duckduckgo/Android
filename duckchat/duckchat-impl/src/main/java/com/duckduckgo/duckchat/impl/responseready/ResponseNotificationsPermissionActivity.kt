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

package com.duckduckgo.duckchat.impl.responseready

import android.Manifest.permission.POST_NOTIFICATIONS
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.di.android.AndroidInjection
import com.duckduckgo.di.android.InjectableActivity
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.impl.responseready.ResponseReadyNotificationPermission.Ask
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Asks for what response-ready notifications need: the permission prompt, or the system notification settings when Android won't
 * prompt. It has no UI of its own. It isn't a [DuckDuckGoActivity], because that class applies the app's opaque theme.
 */
@InjectWith(ActivityScope::class)
class ResponseNotificationsPermissionActivity : InjectableActivity() {

    @Inject
    lateinit var permission: ResponseReadyNotificationPermission

    @Inject
    lateinit var broker: ResponseNotificationsPermissionBroker

    @Inject
    lateinit var userSettings: ResponseReadyNotificationsUserSettings

    private val requestId: String? get() = intent.getStringExtra(EXTRA_REQUEST_ID)

    private var stepLaunched = false

    private val requestPermission = registerForActivityResult(RequestPermission()) { finishFlow() }
    private val openSettings = registerForActivityResult(StartActivityForResult()) { finishFlow() }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The activity component is keyed by InjectableActivity, not by each activity class.
        AndroidInjection.inject(this, bindingKey = InjectableActivity::class.java)
        super.onCreate(savedInstanceState)
        // When recreated, a step already launched delivers its result to the new instance.
        stepLaunched = savedInstanceState?.getBoolean(STEP_LAUNCHED) == true
        if (stepLaunched) return
        broker.onFlowStarted(requestId)
        lifecycleScope.launch {
            val shouldShowRationale = Build.VERSION.SDK_INT >= 33 && shouldShowRequestPermissionRationale(POST_NOTIFICATIONS)
            val ask = permission.whatToAsk(shouldShowRationale)
            stepLaunched = true
            when (ask) {
                Ask.None -> finishFlow()
                Ask.PermissionPrompt -> requestPermission.launch(POST_NOTIFICATIONS)
                is Ask.SystemSettings -> runCatching { openSettings.launch(ask.intent) }.onFailure { finishFlow() }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STEP_LAUNCHED, stepLaunched)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) broker.onFlowFinished(requestId)
    }

    private fun finishFlow() {
        // No caller waits when the app's process died during the flow, or when the activity started after the broker gave up on it.
        // The user asked to turn the setting on, so it is stored here.
        if (!broker.onFlowFinished(requestId) && permission.canPost()) {
            lifecycleScope.launch { userSettings.tryEnable() }
        }
        finish()
    }

    companion object {
        private const val STEP_LAUNCHED = "STEP_LAUNCHED"
        internal const val EXTRA_REQUEST_ID = "REQUEST_ID"

        fun intent(context: Context, requestId: String): Intent =
            Intent(context, ResponseNotificationsPermissionActivity::class.java).putExtra(EXTRA_REQUEST_ID, requestId)
    }
}
