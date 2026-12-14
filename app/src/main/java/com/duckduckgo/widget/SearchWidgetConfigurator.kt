/*
 * Copyright (c) 2025 DuckDuckGo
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
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.duckduckgo.app.accessibility.AccessibilityScreens
import com.duckduckgo.app.browser.BrowserActivity
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.mode.SearchWidgetDuckAi
import com.duckduckgo.app.systemsearch.SystemSearchActivity
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.voice.api.VoiceSearchAvailability
import kotlinx.coroutines.withContext
import logcat.logcat
import javax.inject.Inject

internal fun resolveSearchBarBackground(
    widgetTheme: WidgetTheme,
    isAddressBarRebrandEnabled: Boolean,
): Int = when (widgetTheme) {
    WidgetTheme.LIGHT -> if (isAddressBarRebrandEnabled) {
        R.drawable.search_widget_background_rebrand_light
    } else {
        R.drawable.search_widget_background_light
    }
    WidgetTheme.DARK -> if (isAddressBarRebrandEnabled) {
        R.drawable.search_widget_background_rebrand_dark
    } else {
        R.drawable.search_widget_background_dark
    }
    WidgetTheme.SYSTEM_DEFAULT -> if (isAddressBarRebrandEnabled) {
        R.drawable.search_widget_background_rebrand_daynight
    } else {
        R.drawable.search_widget_background_daynight
    }
}

class SearchWidgetConfigurator @Inject constructor(
    private val voiceSearchAvailability: VoiceSearchAvailability,
    private val duckChat: DuckChat,
    private val dispatcherProvider: DispatcherProvider,
    private val appBrandDesignUpdateToggles: AppBrandDesignUpdateToggles,
    private val globalActivityStarter: GlobalActivityStarter,
) {

    suspend fun populateRemoteViews(
        context: Context,
        remoteViews: RemoteViews,
        variant: SearchWidgetVariant,
        widgetTheme: WidgetTheme,
    ) {
        val (voiceSearchEnabled, voiceSearchSupported, duckAiEnabled) = withContext(dispatcherProvider.io()) {
            Triple(
                voiceSearchAvailability.isVoiceSearchAvailable,
                voiceSearchAvailability.isVoiceSearchSupported,
                duckChat.isEnabled() && duckChat.wasOpenedBefore(),
            )
        }

        logcat { "SearchWidgetConfigurator voiceSearchEnabled=$voiceSearchEnabled, duckAiEnabled=$duckAiEnabled, variant=$variant" }

        val showDuckAi = variant.allowsDuckAi && duckAiEnabled
        val voiceSearchSetupIntent = if (!voiceSearchEnabled && variant.offersVoiceSearchSetup && voiceSearchSupported) {
            buildVoiceSearchSetupPendingIntent(context)
        } else {
            null
        }
        val showVoiceSearch = voiceSearchEnabled || voiceSearchSetupIntent != null
        withContext(dispatcherProvider.main()) {
            variant.backgroundViewId?.let { backgroundViewId ->
                remoteViews.setInt(
                    backgroundViewId,
                    "setBackgroundResource",
                    resolveSearchBarBackground(
                        widgetTheme = widgetTheme,
                        isAddressBarRebrandEnabled = appBrandDesignUpdateToggles.addressBar().isEnabled(),
                    ),
                )
            }
            remoteViews.setViewVisibility(R.id.voiceSearch, if (showVoiceSearch) View.VISIBLE else View.GONE)
            remoteViews.setViewVisibility(R.id.duckAi, if (showDuckAi) View.VISIBLE else View.GONE)
            remoteViews.setViewVisibility(R.id.separator, if (showVoiceSearch && showDuckAi) View.VISIBLE else View.GONE)
            remoteViews.setViewVisibility(R.id.search, if (!showVoiceSearch && !showDuckAi) View.VISIBLE else View.GONE)

            if (showVoiceSearch) {
                val pendingIntent = voiceSearchSetupIntent ?: buildVoiceSearchPendingIntent(context, variant)
                remoteViews.setOnClickPendingIntent(R.id.voiceSearch, pendingIntent)
            }

            if (showDuckAi) {
                val pendingIntent = buildDuckAiPendingIntent(context)
                remoteViews.setOnClickPendingIntent(R.id.duckAi, pendingIntent)
            }
        }
    }

    private fun buildVoiceSearchPendingIntent(
        context: Context,
        variant: SearchWidgetVariant,
    ): PendingIntent {
        val (intent, requestCode) = when (variant) {
            SearchWidgetVariant.SEARCH_AND_FAVORITES -> {
                SystemSearchActivity.fromFavWidget(context, launchVoice = true) to REQUEST_CODE_SEARCH_WITH_FAV_WIDGET_VOICE_INTENT
            }
            SearchWidgetVariant.SEARCH_ONLY -> {
                SystemSearchActivity.fromSearchOnlyWidget(context, launchVoice = true) to REQUEST_CODE_SEARCH_ONLY_WIDGET_VOICE_INTENT
            }
            SearchWidgetVariant.SEARCH -> {
                SystemSearchActivity.fromWidget(context, launchVoice = true) to REQUEST_CODE_SEARCH_WIDGET_VOICE_INTENT
            }
            SearchWidgetVariant.SEARCH_BOX -> {
                SystemSearchActivity.fromWidget(context, launchVoice = true) to REQUEST_CODE_SEARCH_BOX_WIDGET_VOICE_INTENT
            }
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun buildVoiceSearchSetupPendingIntent(context: Context): PendingIntent? {
        val intent = globalActivityStarter.startIntent(context, AccessibilityScreens.HighlightedItem(VOICE_SEARCH_SETTING_ITEM)) ?: return null
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE_SEARCH_BOX_WIDGET_VOICE_SETUP_INTENT,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildDuckAiPendingIntent(
        context: Context,
    ): PendingIntent {
        val intent = BrowserActivity.intent(
            context,
            launchSource = SearchWidgetDuckAi,
            openDuckChat = true,
            duckChatSessionActive = true,
        ).also { it.action = Intent.ACTION_VIEW }
        val requestCode = REQUEST_CODE_WIDGET_DUCK_AI_INTENT
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private companion object {
        private const val REQUEST_CODE_SEARCH_WIDGET_VOICE_INTENT = 1531
        private const val REQUEST_CODE_SEARCH_WITH_FAV_WIDGET_VOICE_INTENT = 1541
        private const val REQUEST_CODE_SEARCH_ONLY_WIDGET_VOICE_INTENT = 1551
        private const val REQUEST_CODE_WIDGET_DUCK_AI_INTENT = 1561
        private const val REQUEST_CODE_SEARCH_BOX_WIDGET_VOICE_INTENT = 1571
        private const val REQUEST_CODE_SEARCH_BOX_WIDGET_VOICE_SETUP_INTENT = 1581
        private const val VOICE_SEARCH_SETTING_ITEM = "voiceSearch"
    }
}
