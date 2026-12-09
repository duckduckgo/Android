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

package com.duckduckgo.pagetranslation.impl.settings

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.isGone
import com.duckduckgo.codegen.annotations.PriorityKey
import com.duckduckgo.common.ui.view.listitem.OneLineListItem
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.pagetranslation.impl.PageTranslationDeviceSupport
import com.duckduckgo.pagetranslation.impl.PageTranslationFeature
import com.duckduckgo.pagetranslation.impl.R
import com.duckduckgo.settings.api.OtherSettingsPlugin
import dev.zacsweers.metro.ContributesIntoMap
import javax.inject.Inject

/**
 * The "Translations" row of the main Settings screen. It stays hidden unless page translation is on and the device supports it.
 */
@ContributesIntoMap(ActivityScope::class)
@PriorityKey(300)
class TranslationsSettingsEntry @Inject constructor(
    private val globalActivityStarter: GlobalActivityStarter,
    private val feature: PageTranslationFeature,
    private val deviceSupport: PageTranslationDeviceSupport,
) : OtherSettingsPlugin {

    override fun getView(context: Context): View {
        val row = OneLineListItem(context).apply {
            setLeadingIconResource(R.drawable.translate_color_24)
            setPrimaryText(context.getString(R.string.pageTranslationSettingsTitle))
            setOnClickListener { globalActivityStarter.start(context, TranslationsSettingsNoParams) }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(row)
            isGone = !(feature.self().isEnabled() && feature.translation().isEnabled() && deviceSupport.isSupported())
        }
    }
}
