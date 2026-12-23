/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.customtabs.impl.service

import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsSessionToken
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.di.android.AndroidInjection
import com.duckduckgo.di.android.HasInjector
import com.duckduckgo.di.scopes.ServiceScope
import logcat.logcat
import javax.inject.Inject

@InjectWith(ServiceScope::class)
class DuckDuckGoCustomTabService : CustomTabsService() {

    @Inject
    lateinit var sessionRegistry: InternalCustomTabsSessionRegistry

    override fun onCreate() {
        super.onCreate()
        if (application is HasInjector) {
            AndroidInjection.inject(this)
        }
    }

    // androidx annotates onBind as non-null, but Service.onBind may return null and that is how a bind is declined without a DI graph.
    @Suppress("RETURN_TYPE_MISMATCH_ON_OVERRIDE")
    override fun onBind(intent: Intent?): IBinder? {
        if (!::sessionRegistry.isInitialized) return null
        return super.onBind(intent)
    }

    override fun warmup(flags: Long): Boolean {
        logcat { "warmup called with flags=$flags" }
        return true
    }

    override fun newSession(sessionToken: CustomTabsSessionToken): Boolean {
        val uid = Binder.getCallingUid()
        val packageName = packageManager.getPackagesForUid(uid)?.singleOrNull()
        logcat { "newSession called with sessionToken=$sessionToken; uid=$uid and packageName=$packageName" }
        if (packageName != null) {
            sessionRegistry.recordSession(sessionToken, packageName)
        }
        return true
    }

    override fun cleanUpSession(sessionToken: CustomTabsSessionToken): Boolean {
        logcat { "cleanUpSession called with sessionToken=$sessionToken" }
        sessionRegistry.clearSession(sessionToken)
        return super.cleanUpSession(sessionToken)
    }

    override fun mayLaunchUrl(
        sessionToken: CustomTabsSessionToken,
        url: Uri?,
        extras: Bundle?,
        otherLikelyBundles: MutableList<Bundle>?,
    ): Boolean {
        logcat { "mayLaunchUrl called with sessionToken=$sessionToken, url=$url, extras=$extras, otherLikelyBundles=$otherLikelyBundles" }
        return true
    }

    override fun extraCommand(commandName: String, args: Bundle?): Bundle? {
        logcat { "extraCommand called with commandName=$commandName and args=$args" }
        return null
    }

    override fun updateVisuals(sessionToken: CustomTabsSessionToken, bundle: Bundle?): Boolean {
        logcat { "updateVisuals called with sessionToken=$sessionToken and bundle=$bundle" }
        return false
    }

    override fun requestPostMessageChannel(
        sessionToken: CustomTabsSessionToken,
        postMessageOrigin: Uri,
    ): Boolean {
        logcat { "requestPostMessageChannel called with sessionToken=$sessionToken and postMessageOrigin=$postMessageOrigin" }
        return false
    }

    override fun postMessage(
        sessionToken: CustomTabsSessionToken,
        message: String,
        extras: Bundle?,
    ): Int {
        logcat { "postMessage called with sessionToken=$sessionToken, message=$message and extras=$extras" }
        return RESULT_FAILURE_DISALLOWED
    }

    override fun validateRelationship(
        sessionToken: CustomTabsSessionToken,
        relation: Int,
        origin: Uri,
        extras: Bundle?,
    ): Boolean {
        logcat { "validateRelationship called with sessionToken=$sessionToken, relation=$relation, origin=$origin, extras=$extras" }
        return true
    }

    override fun receiveFile(
        sessionToken: CustomTabsSessionToken,
        uri: Uri,
        purpose: Int,
        extras: Bundle?,
    ): Boolean {
        logcat { "receiveFile called with sessionToken=$sessionToken, uri=$uri, purpose=$purpose and extras=$extras" }
        return false
    }
}
