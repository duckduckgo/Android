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

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.global.DuckDuckGoApplication
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_BOX_WIDGET_ADDED
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_BOX_WIDGET_DELETED
import com.duckduckgo.app.systemsearch.SystemSearchActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.logcat
import javax.inject.Inject

class SearchBoxWidget : AppWidgetProvider() {

    @Inject
    lateinit var searchWidgetConfigurator: SearchWidgetConfigurator

    @Inject
    lateinit var searchWidgetLifecycleDelegate: SearchWidgetLifecycleDelegate

    @Inject
    @AppCoroutineScope
    lateinit var appCoroutineScope: CoroutineScope

    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        inject(context)
        super.onReceive(context, intent)
    }

    private fun inject(context: Context) {
        val application = context.applicationContext as DuckDuckGoApplication
        application.appComponent.inject(this)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        appCoroutineScope.launch {
            searchWidgetLifecycleDelegate.handleOnWidgetEnabled(SEARCH_BOX_WIDGET_ADDED)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        logcat { "SearchBoxWidget onUpdate" }
        for (appWidgetId in appWidgetIds) {
            logcat { "SearchBoxWidget onUpdate called for widget id = $appWidgetId" }
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?,
    ) {
        logcat { "SearchBoxWidget onAppWidgetOptionsChanged called for widget id = $appWidgetId" }
        updateAppWidget(context, appWidgetManager, appWidgetId)
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
    }

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ) {
        logcat { "SearchBoxWidget updateAppWidget called for widget id = $appWidgetId" }

        appCoroutineScope.launch {
            val views = if (Build.VERSION.SDK_INT >= 31) {
                RemoteViews(SIZE_VARIANTS.mapValues { (_, layoutId) -> populatedViews(context, layoutId) })
            } else {
                populatedViews(context, R.layout.search_box_widget_centered)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
            logcat { "SearchBoxWidget updateAppWidget completed for widget id = $appWidgetId" }
        }
    }

    private suspend fun populatedViews(
        context: Context,
        layoutId: Int,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, layoutId)
        val searchIntent = buildPendingIntent(context)
        views.setOnClickPendingIntent(android.R.id.background, searchIntent)
        views.setOnClickPendingIntent(R.id.searchButton, searchIntent)
        searchWidgetConfigurator.populateRemoteViews(
            context = context,
            remoteViews = views,
            variant = SearchWidgetVariant.SEARCH_BOX,
            widgetTheme = WidgetTheme.SYSTEM_DEFAULT,
        )
        return views
    }

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = SystemSearchActivity.fromWidget(context)
        return PendingIntent.getActivity(
            context,
            SEARCH_BOX_WIDGET_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onDisabled(context: Context?) {
        super.onDisabled(context)
        searchWidgetLifecycleDelegate.handleOnWidgetDisabled(SEARCH_BOX_WIDGET_DELETED)
    }

    companion object {
        private const val SEARCH_BOX_WIDGET_REQUEST_CODE = 1570
        private const val MIN_WIDTH_DP = 110f
        private const val MIN_HEIGHT_DP = 40f

        // Below this the host slot is a single search bar row (Pixel Launcher, 63dp), so the pill fills it. Above it
        // the cell is a regular grid cell (One UI, 91dp) and a 56dp pill is centred: One UI scales grid widgets by
        // 0.83, so it lands on the 48dp of Google's dock bar.
        private const val CENTERED_PILL_MIN_HEIGHT_DP = 72f

        internal val SIZE_VARIANTS = mapOf(
            SizeF(MIN_WIDTH_DP, MIN_HEIGHT_DP) to R.layout.search_box_widget,
            SizeF(MIN_WIDTH_DP, CENTERED_PILL_MIN_HEIGHT_DP) to R.layout.search_box_widget_centered,
        )
    }
}
