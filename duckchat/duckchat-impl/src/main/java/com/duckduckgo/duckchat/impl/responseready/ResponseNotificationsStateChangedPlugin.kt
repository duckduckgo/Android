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

import com.duckduckgo.contentscopescripts.api.ContentScopeScriptsSubscriptionEventPlugin
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.duckchat.impl.DuckChatConstants
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import dev.zacsweers.metro.ContributesIntoSet
import org.json.JSONObject
import javax.inject.Inject

/**
 * Tells a resumed page the current notification setting, so a Duck.ai settings page shows a change made on the native screen or in
 * system settings. The event goes to every resumed tab, because the payload is one boolean.
 */
@ContributesIntoSet(AppScope::class)
class ResponseNotificationsStateChangedPlugin @Inject constructor(
    private val userSettings: ResponseReadyNotificationsUserSettings,
) : ContentScopeScriptsSubscriptionEventPlugin {

    override fun getSubscriptionEventData(): SubscriptionEventData = eventData(
        userSettings.state.value == ResponseReadyNotificationsUserSettings.State.ON,
    )

    companion object {
        fun eventData(enabled: Boolean): SubscriptionEventData = SubscriptionEventData(
            featureName = DuckChatConstants.JS_MESSAGING_FEATURE_NAME,
            subscriptionName = "responseNotificationsStateChanged",
            params = JSONObject().put("enabled", enabled),
        )
    }
}
