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

package com.duckduckgo.app.dev.settings.tabs

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.Lifecycle.State.STARTED
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivityDevTabsBinding
import com.duckduckgo.app.dev.settings.tabs.DevTabsViewModel.Command
import com.duckduckgo.app.dev.settings.tabs.DevTabsViewModel.Command.NoMoreCandidatesForBookmarks
import com.duckduckgo.app.dev.settings.tabs.DevTabsViewModel.Command.NoMoreCandidatesForFavorites
import com.duckduckgo.app.dev.settings.tabs.DevTabsViewModel.ViewState
import com.duckduckgo.app.notification.NotificationFactory
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

@InjectWith(ActivityScope::class)
class DevTabsActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var viewModel: DevTabsViewModel

    @Inject
    lateinit var factory: NotificationFactory

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val binding: ActivityDevTabsBinding by viewBinding()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        configureEdgeToEdgeInsets()
        setupToolbar(binding.includeToolbar.toolbar)

        binding.addTabsButton.setOnClickListener {
            viewModel.addTabs(binding.tabCount.text.toInt())
        }

        binding.clearTabsButton.setOnClickListener {
            viewModel.clearTabs()
        }

        binding.addFireTabsButton.setOnClickListener {
            viewModel.addFireTabs(binding.fireTabCount.text.toInt())
        }

        binding.clearFireTabsButton.setOnClickListener {
            viewModel.clearFireTabs()
        }

        binding.ageTabsButton.setOnClickListener {
            binding.tabAgeInDays.text.toLongOrNull()?.let { viewModel.ageAllTabs(it) }
        }

        binding.addBookmarksButton.setOnClickListener {
            viewModel.addBookmarks(binding.bookmarksCount.text.toInt())
        }

        binding.clearBookmarksButton.setOnClickListener {
            viewModel.clearBookmarks()
        }

        binding.addFavoritesButton.setOnClickListener {
            viewModel.addFavorites(binding.favoritesCount.text.toInt())
        }

        binding.clearFavoritesButton.setOnClickListener {
            viewModel.clearFavorites()
        }

        observeViewState()
        observeCommands()
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        edgeToEdgeHandler.applyNavigationBarInsets(binding.contentLayout, drawBehindGestureNav = false)
    }

    private fun observeViewState() {
        viewModel.viewState.flowWithLifecycle(lifecycle, STARTED).onEach { render(it) }
            .launchIn(lifecycleScope)
    }

    private fun observeCommands() {
        viewModel.commands.flowWithLifecycle(lifecycle, STARTED).onEach { processCommand(it) }
            .launchIn(lifecycleScope)
    }

    private fun render(viewState: ViewState) {
        binding.tabCountHeader.text = getString(R.string.devSettingsTabsScreenHeader, viewState.tabCount)
        binding.fireTabCountHeader.text = getString(R.string.devSettingsFireTabsScreenHeader, viewState.fireTabCount)
        binding.bookmarksCountHeader.text = getString(R.string.devSettingsTabsBookmarksScreenHeader, viewState.bookmarkCount)
        binding.favoritesCountHeader.text = getString(R.string.devSettingsTabsFavoritesScreenHeader, viewState.favoritesCount)
    }

    private fun processCommand(command: Command) {
        when (command) {
            NoMoreCandidatesForBookmarks -> {
                Snackbar.make(binding.root, "No more bookmark candidates", Snackbar.LENGTH_LONG).show()
            }
            NoMoreCandidatesForFavorites -> {
                Snackbar.make(binding.root, "No more favorite candidates", Snackbar.LENGTH_LONG).show()
            }
        }
    }

    companion object {

        fun intent(context: Context): Intent {
            return Intent(context, DevTabsActivity::class.java)
        }
    }
}
