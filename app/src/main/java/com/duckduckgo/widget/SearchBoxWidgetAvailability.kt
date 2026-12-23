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

package com.duckduckgo.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.LifecycleOwner
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.lifecycle.MainProcessLifecycleObserver
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.privacy.config.api.PrivacyConfigCallbackPlugin
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * Enables the [SearchBoxWidget] receiver, declared disabled in the manifest, while [SearchBoxWidgetFeature] is on.
 * The widget does not check the flag when rendering, so this receiver state is the only gate: while it is off, hosts
 * cannot add the widget and any placed instance is removed. Classic widgets also read the flag when rendering, so
 * every change re-renders them.
 */
@SingleIn(AppScope::class)
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<MainProcessLifecycleObserver>(),
)
@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<PrivacyConfigCallbackPlugin>(),
)
class SearchBoxWidgetAvailability @Inject constructor(
    private val context: Context,
    private val searchBoxWidgetFeature: SearchBoxWidgetFeature,
    private val dispatcherProvider: DispatcherProvider,
    private val searchWidgetLifecycleDelegate: SearchWidgetLifecycleDelegate,
    private val widgetUpdater: WidgetUpdater,
    private val searchBoxWidgetRenderer: SearchBoxWidgetRenderer,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : MainProcessLifecycleObserver, PrivacyConfigCallbackPlugin {

    private val mutex = Mutex()

    override fun onCreate(owner: LifecycleOwner) {
        launchSync()
    }

    override fun onPrivacyConfigDownloaded() {
        launchSync()
    }

    private fun launchSync() {
        appCoroutineScope.launch(dispatcherProvider.io()) { sync() }
    }

    /**
     * True only when the receiver was explicitly enabled at runtime by [sync].
     * Never set resolves to the manifest default, which is disabled, so this is false.
     */
    private fun isReceiverEnabled(): Boolean {
        val receiver = ComponentName(context, SearchBoxWidget::class.java)
        return context.packageManager.getComponentEnabledSetting(receiver) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    internal suspend fun sync() = mutex.withLock {
        val packageManager = context.packageManager
        val receiver = ComponentName(context, SearchBoxWidget::class.java)
        val enable = searchBoxWidgetFeature.self().isEnabled()
        if (enable != isReceiverEnabled()) {
            val removedWidgetIds = if (enable) intArrayOf() else placedWidgetIds(receiver)
            val state = if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            packageManager.setComponentEnabledSetting(receiver, state, PackageManager.DONT_KILL_APP)
            if (removedWidgetIds.isNotEmpty()) {
                // A disabled receiver no longer gets the removal broadcast, so the removal is reported here.
                searchWidgetLifecycleDelegate.handleOnWidgetDisabled()
                searchBoxWidgetRenderer.onWidgetsDeleted(removedWidgetIds)
            }
            widgetUpdater.updateWidgets(context)
        }
    }

    private fun placedWidgetIds(receiver: ComponentName): IntArray =
        context.getSystemService(AppWidgetManager::class.java)?.getAppWidgetIds(receiver) ?: intArrayOf()
}
