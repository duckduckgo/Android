/*
 * Copyright (c) 2019 DuckDuckGo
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

package com.duckduckgo.app.widget.ui

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import javax.inject.Inject

interface WidgetCapabilities {
    val supportsAutomaticWidgetAdd: Boolean
    val hasInstalledWidgets: Boolean
    fun hasInstalledWidgets(providers: List<Class<out AppWidgetProvider>>): Boolean
}

class AppWidgetCapabilities @Inject constructor(
    private val context: Context,
) : WidgetCapabilities {

    override val supportsAutomaticWidgetAdd: Boolean
        get() {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            return manager.isRequestPinAppWidgetSupported
        }

    override val hasInstalledWidgets: Boolean
        get() = context.hasInstalledWidgets

    override fun hasInstalledWidgets(providers: List<Class<out AppWidgetProvider>>): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        return providers.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }
}

val Context.hasInstalledWidgets: Boolean
    get() {
        val manager = AppWidgetManager.getInstance(this) ?: return false
        return manager.getInstalledProvidersForPackage(packageName, null).any { manager.getAppWidgetIds(it.provider).isNotEmpty() }
    }
