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

package com.duckduckgo.pagetranslation.impl.language

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.LocaleListCompat
import com.duckduckgo.common.ui.view.verticallyCenteredImageSpan
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.pagetranslation.impl.R
import dev.zacsweers.metro.ContributesBinding
import java.util.Locale
import javax.inject.Inject

interface DeviceLanguages {
    /**
     * Language tags, the preferred one first.
     */
    fun get(): List<String>

    /**
     * Name of [languageCode] in the user's language, e.g. "Spanish". Falls back to [languageCode] when unknown.
     */
    fun displayName(languageCode: String): String
}

@ContributesBinding(AppScope::class)
class RealDeviceLanguages @Inject constructor(
    private val context: Context,
) : DeviceLanguages {

    override fun get(): List<String> {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val systemLocales = LocaleManagerCompat.getSystemLocales(context)
        return (appLocales.tags() + systemLocales.tags()).distinct()
    }

    private fun LocaleListCompat.tags(): List<String> = (0 until size()).mapNotNull { get(it)?.toLanguageTag() }

    override fun displayName(languageCode: String): String {
        val display = Locale.getDefault()
        return Locale.forLanguageTag(languageCode).getDisplayLanguage(display)
            .ifBlank { languageCode }
            .replaceFirstChar { it.titlecase(display) }
    }
}

/**
 * Both names of [pair], e.g. "Spanish → English", so neither has to sit inside a sentence.
 */
fun DeviceLanguages.pairName(pair: LanguagePair): String = "${displayName(pair.source)} $PAIR_ARROW ${displayName(pair.target)}"

/**
 * [text] with the arrow of a [pairName] in it drawn as the Arrow-Right-12 icon.
 */
fun Context.withPairArrowIcon(text: CharSequence): CharSequence {
    val index = text.indexOf(PAIR_ARROW)
    if (index < 0) return text
    val icon = verticallyCenteredImageSpan(R.drawable.ic_arrow_right_12) ?: return text
    return SpannableStringBuilder(text).apply { setSpan(icon, index, index + PAIR_ARROW.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
}

private const val PAIR_ARROW = "→"
