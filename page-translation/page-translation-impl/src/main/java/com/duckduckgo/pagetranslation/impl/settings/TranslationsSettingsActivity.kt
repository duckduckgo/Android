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

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.menu.PopupMenu
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.pagetranslation.impl.R
import com.duckduckgo.pagetranslation.impl.databinding.ActivityTranslationsSettingsBinding
import com.duckduckgo.pagetranslation.impl.language.LanguagePair
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(TranslationsSettingsNoParams::class, screenName = "translationsSettings")
class TranslationsSettingsActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val viewModel: TranslationsSettingsViewModel by bindViewModel()
    private val binding: ActivityTranslationsSettingsBinding by viewBinding()

    private val adapter = TranslationsSettingsAdapter(
        onAskToTranslateToggled = { viewModel.onAskToTranslateToggled(it) },
        onPackOptionsClicked = ::showPackMenu,
    )

    private var shownUndoPair: LanguagePair? = null
    private var shownUndoSnackbar: Snackbar? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)

        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.translationsSettingsRoot)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyScrollableNavigationBarInsets(binding.translationsList)

        binding.translationsList.adapter = adapter

        viewModel.viewState
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { render(it) }
            .launchIn(lifecycleScope)
    }

    private fun render(viewState: TranslationsSettingsViewState) {
        adapter.submitList(viewState.toItems())
        renderUndoSnackbar(viewState.pendingUndo)
    }

    private fun showPackMenu(
        anchor: View,
        pair: LanguagePair,
    ) {
        val popupMenu = PopupMenu(
            layoutInflater = LayoutInflater.from(this),
            resourceId = R.layout.popup_window_language_pack_menu,
            width = resources.getDimensionPixelSize(R.dimen.languagePackMenuWidth),
        )
        popupMenu.onMenuItemClicked(popupMenu.contentView.findViewById(R.id.deleteLanguagePack)) { viewModel.onDeleteClicked(pair) }
        popupMenu.show(binding.root, anchor)
    }

    private fun renderUndoSnackbar(pendingUndo: LanguagePair?) {
        if (pendingUndo == shownUndoPair) return
        shownUndoSnackbar?.dismiss()
        shownUndoPair = pendingUndo
        shownUndoSnackbar = pendingUndo?.let { showPackDeletedSnackbar(it) }
    }

    private fun showPackDeletedSnackbar(pair: LanguagePair): Snackbar {
        return Snackbar.make(binding.root, R.string.pageTranslationLanguagePackDeleted, Snackbar.LENGTH_LONG)
            .setAction(CommonR.string.undo) { viewModel.onUndoClicked(pair) }
            .addCallback(
                object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    override fun onDismissed(
                        transientBottomBar: Snackbar?,
                        event: Int,
                    ) {
                        if (event == DISMISS_EVENT_TIMEOUT || event == DISMISS_EVENT_SWIPE || event == DISMISS_EVENT_CONSECUTIVE) {
                            viewModel.onUndoExpired(pair)
                        }
                    }
                },
            )
            .also { it.show() }
    }
}
