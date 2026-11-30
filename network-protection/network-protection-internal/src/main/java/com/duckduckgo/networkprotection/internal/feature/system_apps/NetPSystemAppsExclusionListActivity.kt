/*
 * Copyright (c) 2023 DuckDuckGo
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

package com.duckduckgo.networkprotection.internal.feature.system_apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.common.utils.extensions.safeGetInstalledApplications
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.mobile.android.vpn.VpnFeaturesRegistry
import com.duckduckgo.mobile.android.vpn.VpnRestartTrigger
import com.duckduckgo.networkprotection.internal.databinding.ActivityNetpInternalSystemAppsExclusionBinding
import com.duckduckgo.networkprotection.internal.network.NetPInternalExclusionListProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import logcat.logcat
import javax.inject.Inject

@InjectWith(ActivityScope::class)
class NetPSystemAppsExclusionListActivity : DuckDuckGoActivity(), SystemAppView.SystemAppListener {

    @Inject
    lateinit var dispatchers: DispatcherProvider

    @Inject
    lateinit var exclusionListProvider: NetPInternalExclusionListProvider

    @Inject
    lateinit var vpnFeaturesRegistry: VpnFeaturesRegistry

    @Inject
    @AppCoroutineScope
    lateinit var appCoroutineScope: CoroutineScope

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    private var initialExclusionList: Int? = null

    private val binding: ActivityNetpInternalSystemAppsExclusionBinding by viewBinding()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        configureEdgeToEdgeInsets()

        binding.progress.isVisible = true

        packageManager.safeGetInstalledApplications(this.applicationContext)
            .asSequence()
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
            .sortedBy { it.packageName }
            .map { it.packageName }
            .asFlow()
            .flowOn(dispatchers.io())
            .map { packageName ->
                SystemAppView(this).apply {
                    systemAppPackageName = packageName
                    systemAppClickListener = this@NetPSystemAppsExclusionListActivity
                    isChecked = !exclusionListProvider.getExclusionList().firstOrNull { it == packageName }.isNullOrBlank()
                    tag = packageName
                }
            }
            .onEach { systemAppView ->
                binding.systemApps.addView(systemAppView)
                binding.systemApps.isVisible = true
                binding.progress.isVisible = false
            }
            .flowOn(dispatchers.main())
            .launchIn(lifecycleScope)
    }

    override fun onResume() {
        super.onResume()
        initialExclusionList = exclusionListProvider.getExclusionList().hashCode()
    }

    override fun onPause() {
        super.onPause()
        if (initialExclusionList != exclusionListProvider.getExclusionList().hashCode()) {
            restartNetP()
        }
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applySystemBarInsets(binding.root)
    }

    private fun restartNetP() {
        // the app scope lets the restart outlive this screen
        appCoroutineScope.launch(dispatchers.io()) {
            vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.INTERNAL)
        }
    }

    companion object {
        fun intent(context: Context): Intent {
            return Intent(context, NetPSystemAppsExclusionListActivity::class.java)
        }
    }

    override fun onViewClicked(view: View, enabled: Boolean) {
        val packageName = (view.tag as String?) ?: return
        logcat { "System app $packageName clicked" }
        if (enabled) {
            exclusionListProvider.excludeSystemApp(packageName)
        } else {
            exclusionListProvider.includeSystemApp(packageName)
        }
    }
}
