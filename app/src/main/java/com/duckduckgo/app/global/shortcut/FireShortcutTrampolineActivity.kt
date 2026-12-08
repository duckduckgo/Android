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

package com.duckduckgo.app.global.shortcut

import android.os.Bundle
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.fire.AppShortcutDataClearer
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import dev.zacsweers.metro.HasMemberInjections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.LogPriority.INFO
import logcat.logcat
import javax.inject.Inject

/**
 * Entry point for the "Clear Data" launcher shortcut. `exported=false`.
 * Reachable only via the system ShortcutService.
 */
@HasMemberInjections
@InjectWith(ActivityScope::class)
class FireShortcutTrampolineActivity : DuckDuckGoActivity() {

    @Inject
    @AppCoroutineScope
    lateinit var appCoroutineScope: CoroutineScope

    @Inject lateinit var dispatcherProvider: DispatcherProvider

    @Inject lateinit var appShortcutDataClearer: AppShortcutDataClearer

    @Inject lateinit var currentBrowserMode: BrowserMode

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logcat(INFO) { "Clearing everything as a result of the Clear Data launcher shortcut" }
        appCoroutineScope.launch(dispatcherProvider.io()) {
            try {
                appShortcutDataClearer.clearFromAppShortcut(currentBrowserMode)
            } finally {
                finish()
            }
        }
    }
}
