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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.pagetranslation.impl.language.DeviceLanguages
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.duckduckgo.pagetranslation.impl.languagepack.LanguagePackScheduler
import com.duckduckgo.pagetranslation.impl.manifest.ModelsManifestStore
import com.duckduckgo.pagetranslation.impl.pixels.PageTranslationPixels
import com.duckduckgo.pagetranslation.impl.settings.TranslationsSettingsViewState.PackRow
import com.duckduckgo.pagetranslation.impl.store.TranslationPreferencesStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class TranslationsSettingsViewModel @Inject constructor(
    private val preferencesStore: TranslationPreferencesStore,
    private val scheduler: LanguagePackScheduler,
    private val manifestStore: ModelsManifestStore,
    private val deviceLanguages: DeviceLanguages,
    private val dispatchers: DispatcherProvider,
    private val pixels: PageTranslationPixels,
) : ViewModel() {

    /**
     * Pairs deleted on this screen, hidden from the list until the installed set stops containing them, so a stale
     * emission does not bring a deleted row back and a later reinstall still shows.
     */
    private val hiddenPairs = MutableStateFlow<Set<LanguagePair>>(emptySet())

    /**
     * The one delete waiting for [onUndoClicked] or [onUndoExpired]. A newer delete confirms the previous one.
     */
    private val pendingUndo = MutableStateFlow<LanguagePair?>(null)

    init {
        viewModelScope.launch {
            scheduler.getInstalledPairsFlow().flowOn(dispatchers.io()).collect { installed ->
                hiddenPairs.update { hidden -> hidden.filterTo(mutableSetOf()) { it in installed } }
            }
        }
    }

    val viewState: Flow<TranslationsSettingsViewState> = combine(
        preferencesStore.askToTranslatePages,
        scheduler.getInstalledPairsFlow().distinctUntilChanged(),
        hiddenPairs,
        pendingUndo,
    ) { askToTranslate, installedPairs, hidden, undo ->
        val manifest = manifestStore.readManifest()
        val packs = installedPairs
            .filterNot { it in hidden }
            .map { PackRow(it, deviceLanguages.displayName(it.source), manifest?.getModel(it)?.totalBytes) }
            .sortedBy { it.title.lowercase() }
        TranslationsSettingsViewState(askToTranslate, packs, undo)
    }.flowOn(dispatchers.io()).distinctUntilChanged()

    fun onAskToTranslateToggled(enabled: Boolean) {
        pixels.settingsAskToggled(enabled)
        viewModelScope.launch { preferencesStore.setAskToTranslatePages(enabled) }
    }

    fun onDeleteClicked(pair: LanguagePair) {
        pendingUndo.value?.let(::confirmDelete)
        scheduler.delete(pair)
        hiddenPairs.update { it + pair }
        pendingUndo.value = pair
    }

    fun onUndoClicked(pair: LanguagePair) {
        if (!pendingUndo.compareAndSet(pair, null)) return
        hiddenPairs.update { it - pair }
        scheduler.undoDelete(pair)
        pixels.fire(PageTranslationPixelNames.SETTINGS_PACK_DELETE_UNDONE, pair)
    }

    fun onUndoExpired(pair: LanguagePair) {
        if (!pendingUndo.compareAndSet(pair, null)) return
        confirmDelete(pair)
    }

    private fun confirmDelete(pair: LanguagePair) {
        scheduler.confirmDelete(pair)
        pixels.fire(PageTranslationPixelNames.SETTINGS_PACK_DELETED, pair)
    }

    override fun onCleared() {
        pendingUndo.value?.let(::confirmDelete)
        pendingUndo.value = null
    }
}
