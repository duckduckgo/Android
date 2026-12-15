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

package com.duckduckgo.quack.server.internal

import android.content.Context
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.quack.QuackAction
import com.duckduckgo.quack.android.QuackServer
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.binding
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
class QuackServerStartupObserver @Inject constructor(
    private val context: Context,
    private val actions: Set<QuackAction>,
    private val dispatchers: DispatcherProvider,
    private val buildConfig: QuackServerBuildConfig,
) : MainProcessLifecycleObserver {

    override fun onCreate(owner: LifecycleOwner) {
        if (!buildConfig.isQuackEnabled) return

        // build() reads every action's params. The feature flag actions build name hints by creating every toggle via reflection.
        // This can take tens of milliseconds, which would block the main thread during startup.
        owner.lifecycleScope.launch(dispatchers.io()) {
            QuackServer.Builder(context)
                .actions(actions)
                .build()
                .start()
        }
    }
}
