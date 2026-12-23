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

package com.duckduckgo.app.dev.settings.compose

import android.os.Bundle
import androidx.fragment.app.commit
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivityComposeReferenceFragmentHostBinding
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams
import javax.inject.Inject

data object ComposeReferenceFragmentScreenParams : ActivityParams {
    private fun readResolve(): Any = ComposeReferenceFragmentScreenParams
}

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(ComposeReferenceFragmentScreenParams::class)
class ComposeReferenceFragmentHostActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private val binding: ActivityComposeReferenceFragmentHostBinding by viewBinding()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)
        edgeToEdgeHandler.applyStatusBarInsets(binding.includeToolbar.appBarLayout)

        if (savedInstanceState == null) {
            supportFragmentManager.commit { replace(R.id.composeReferenceFragmentContainer, ComposeReferenceFragment()) }
        }
    }
}
