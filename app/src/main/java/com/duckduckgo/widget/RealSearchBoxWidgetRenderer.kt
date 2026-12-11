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
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_BOX_WIDGET_ADDED
import com.duckduckgo.app.pixels.AppPixelName.SEARCH_BOX_WIDGET_DELETED
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.systemsearch.SystemSearchActivity
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

@ContributesBinding(AppScope::class)
class RealSearchBoxWidgetRenderer @Inject constructor(
    private val configurator: SearchWidgetConfigurator,
    private val searchBoxWidgetFeature: SearchBoxWidgetFeature,
    private val dispatcherProvider: DispatcherProvider,
    private val pixel: Pixel,
    private val sharedPreferencesProvider: SharedPreferencesProvider,
) : SearchBoxWidgetRenderer {

    private val preferences: SharedPreferences by lazy { sharedPreferencesProvider.getSharedPreferences(FILENAME) }

    override suspend fun renderIfEligible(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ): RemoteViews? {
        val eligible = withContext(dispatcherProvider.io()) {
            val hostCategory = appWidgetManager.getAppWidgetOptions(appWidgetId).getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, -1)
            hostCategory == AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX && searchBoxWidgetFeature.self().isEnabled()
        }
        return if (eligible) render(context, appWidgetId) else null
    }

    override suspend fun render(
        context: Context,
        appWidgetId: Int,
    ): RemoteViews {
        trackAdded(appWidgetId)
        return if (Build.VERSION.SDK_INT >= 31) {
            RemoteViews(SIZE_VARIANTS.mapValues { (_, layoutId) -> populatedViews(context, layoutId) })
        } else {
            populatedViews(context, R.layout.search_box_widget_centered)
        }
    }

    override suspend fun onWidgetsDeleted(appWidgetIds: IntArray) {
        withContext(dispatcherProvider.io()) {
            trackingLock.withLock {
                val tracked = trackedIds()
                val deleted = appWidgetIds.map { it.toString() }.filter { it in tracked }
                if (deleted.isEmpty()) return@withLock
                preferences.edit().putStringSet(KEY_TRACKED_IDS, tracked - deleted.toSet()).commit()
                repeat(deleted.size) { pixel.fire(SEARCH_BOX_WIDGET_DELETED) }
            }
        }
    }

    private suspend fun trackAdded(appWidgetId: Int) {
        withContext(dispatcherProvider.io()) {
            trackingLock.withLock {
                // A render queued before the flag turned off must not re-track ids that sync() already untracked.
                if (!searchBoxWidgetFeature.self().isEnabled()) return@withLock
                val tracked = trackedIds()
                if (appWidgetId.toString() in tracked) return@withLock
                preferences.edit().putStringSet(KEY_TRACKED_IDS, tracked + appWidgetId.toString()).commit()
                pixel.fire(SEARCH_BOX_WIDGET_ADDED)
            }
        }
    }

    private fun trackedIds(): Set<String> = preferences.getStringSet(KEY_TRACKED_IDS, emptySet()).orEmpty().toSet()

    private suspend fun populatedViews(
        context: Context,
        layoutId: Int,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, layoutId)
        val searchIntent = PendingIntent.getActivity(
            context,
            SEARCH_BOX_WIDGET_REQUEST_CODE,
            SystemSearchActivity.fromWidget(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(android.R.id.background, searchIntent)
        views.setOnClickPendingIntent(R.id.searchButton, searchIntent)
        configurator.populateRemoteViews(
            context = context,
            remoteViews = views,
            variant = SearchWidgetVariant.SEARCH_BOX,
            widgetTheme = WidgetTheme.SYSTEM_DEFAULT,
        )
        return views
    }

    companion object {
        private const val FILENAME = "com.duckduckgo.widget.searchbox.tracking"
        private const val KEY_TRACKED_IDS = "trackedWidgetIds"

        // The renderer is unscoped, so the lock is shared across instances.
        private val trackingLock = Mutex()

        private const val SEARCH_BOX_WIDGET_REQUEST_CODE = 1570
        private const val MIN_WIDTH_DP = 110f
        private const val MIN_HEIGHT_DP = 40f

        // Slots shorter than this cannot hold the fixed 52dp pill, so the pill fills the slot instead.
        private const val FIXED_PILL_MIN_HEIGHT_DP = 52f

        // Below this the host slot is a single search bar row (Pixel Launcher, 63dp), so a 52dp pill is centred in it
        // to match Google's docked bar. Above it the cell is a regular grid cell (One UI, 91dp) and a 56dp pill is
        // centred: One UI scales grid widgets by 0.83, so it lands on the 48dp of Google's dock bar.
        private const val CENTERED_PILL_MIN_HEIGHT_DP = 72f

        internal val SIZE_VARIANTS = mapOf(
            SizeF(MIN_WIDTH_DP, MIN_HEIGHT_DP) to R.layout.search_box_widget_compact,
            SizeF(MIN_WIDTH_DP, FIXED_PILL_MIN_HEIGHT_DP) to R.layout.search_box_widget,
            SizeF(MIN_WIDTH_DP, CENTERED_PILL_MIN_HEIGHT_DP) to R.layout.search_box_widget_centered,
        )
    }
}
