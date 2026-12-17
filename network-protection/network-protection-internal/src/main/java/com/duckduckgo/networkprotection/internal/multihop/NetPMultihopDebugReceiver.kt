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

package com.duckduckgo.networkprotection.internal.multihop

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.android.AndroidInjection
import com.duckduckgo.di.scopes.ReceiverScope
import com.duckduckgo.mobile.android.vpn.VpnFeaturesRegistry
import com.duckduckgo.mobile.android.vpn.VpnRestartTrigger
import com.duckduckgo.networkprotection.internal.network.NetPInternalMultihopStore
import com.duckduckgo.networkprotection.store.remote_config.NetPServerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.LogPriority.INFO
import logcat.logcat
import javax.inject.Inject

/**
 * Lets automated tests drive the multihop proof of concept from adb. The manifest guards it with the DUMP permission, which only
 * the shell holds.
 *
 * adb shell am broadcast -a com.duckduckgo.networkprotection.internal.MULTIHOP -p <package> \
 *   --ez enabled true [--es entry <server name>|auto] [--es exit <server name>|auto]
 */
@InjectWith(ReceiverScope::class)
class NetPMultihopDebugReceiver : BroadcastReceiver() {
    @Inject lateinit var multihopStore: NetPInternalMultihopStore

    @Inject lateinit var serverRepository: NetPServerRepository

    @Inject lateinit var vpnFeaturesRegistry: VpnFeaturesRegistry

    @Inject
    @AppCoroutineScope
    lateinit var appCoroutineScope: CoroutineScope

    @Inject lateinit var dispatcherProvider: DispatcherProvider

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_MULTIHOP) return
        AndroidInjection.inject(this, context)

        val pendingResult = goAsync()
        appCoroutineScope.launch(dispatcherProvider.io()) {
            try {
                if (intent.hasExtra(EXTRA_ENABLED)) {
                    multihopStore.isEnabled = intent.getBooleanExtra(EXTRA_ENABLED, false)
                }
                intent.getStringExtra(EXTRA_ENTRY)?.let { multihopStore.entryServerName = it.orNullIfAuto() }
                intent.getStringExtra(EXTRA_EXIT)?.let { serverRepository.setSelectedServer(it.orNullIfAuto()) }

                logcat(INFO, tag = LOG_TAG) {
                    "enabled=${multihopStore.isEnabled} entry=${multihopStore.entryServerName ?: AUTO} " +
                        "exit=${serverRepository.getSelectedServer()?.name ?: AUTO}"
                }
                vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.INTERNAL)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun String.orNullIfAuto(): String? = takeUnless { it.isBlank() || it == AUTO }

    companion object {
        const val ACTION_MULTIHOP = "com.duckduckgo.networkprotection.internal.MULTIHOP"
        private const val EXTRA_ENABLED = "enabled"
        private const val EXTRA_ENTRY = "entry"
        private const val EXTRA_EXIT = "exit"
        private const val AUTO = "auto"
        private const val LOG_TAG = "NetPMultihop"
    }
}
