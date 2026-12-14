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

package com.duckduckgo.pir.internal.settings

import android.os.Bundle
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.GlobalActivityStarter.ActivityParams
import com.duckduckgo.pir.api.PirScreens.PirDashboardWebViewScreen
import com.duckduckgo.pir.impl.PirFeatureDataCleaner
import com.duckduckgo.pir.impl.checker.PirRunMode
import com.duckduckgo.pir.impl.checker.PirWorkHandler
import com.duckduckgo.pir.impl.checker.isEnabled
import com.duckduckgo.pir.impl.dashboard.PirDashboardUrlProvider
import com.duckduckgo.pir.impl.dashboard.messaging.PirDashboardWebConstants
import com.duckduckgo.pir.impl.notifications.PirNotificationManager
import com.duckduckgo.pir.impl.store.PirFreemiumDataStore
import com.duckduckgo.pir.impl.store.PirFreemiumFirstScanResult
import com.duckduckgo.pir.impl.store.PirRepository
import com.duckduckgo.pir.internal.R
import com.duckduckgo.pir.internal.databinding.ActivityPirInternalSettingsBinding
import com.duckduckgo.pir.internal.settings.PirResultsScreenParams.PirEventsResultsScreen
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(PirSettingsScreenNoParams::class)
class PirDevSettingsActivity : DuckDuckGoActivity() {
    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    lateinit var repository: PirRepository

    @Inject
    lateinit var dispatcherProvider: DispatcherProvider

    @Inject
    lateinit var pirWorkHandler: PirWorkHandler

    @Inject
    lateinit var pirNotificationManager: PirNotificationManager

    @Inject
    lateinit var pirInternalSettingsDataStore: PirInternalSettingsDataStore

    @Inject
    lateinit var pirDashboardUrlProvider: PirDashboardUrlProvider

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    @Inject
    lateinit var pirFeatureDataCleaner: PirFeatureDataCleaner

    @Inject
    lateinit var pirFreemiumDataStore: PirFreemiumDataStore

    private val binding: ActivityPirInternalSettingsBinding by viewBinding()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        configureEdgeToEdgeInsets()
        setupToolbar(binding.toolbar)
        setupViews()
        bindViews()
        pirNotificationManager.createNotificationChannel()
    }

    private fun configureEdgeToEdgeInsets() {
        edgeToEdgeHandler.applyHorizontalSystemBarInsets(binding.root)
        edgeToEdgeHandler.applyStatusBarInsets(binding.appBar)
        edgeToEdgeHandler.applyScrollableNavigationBarInsets(binding.contentScrollView)
    }

    private fun setupViews() {
        // intentionally not gated on canRunPir(): this exists so a non-subscriber can reach the
        // dashboard while the subscription-gated entry point is hidden for them
        binding.pirOpenDashboard.setOnClickListener {
            globalActivityStarter.start(this, PirDashboardWebViewScreen)
        }

        binding.pirDebugScan.setOnClickListener {
            globalActivityStarter.start(this, PirDevScanScreenNoParams)
        }

        binding.pirDebugOptOut.setOnClickListener {
            globalActivityStarter.start(this, PirDevOptOutScreenNoParams)
        }

        binding.pirDebugEmail.setOnClickListener {
            globalActivityStarter.start(this, PirDevEmailScreenNoParams)
        }

        binding.pirVpnBypassCheck.setOnClickListener {
            globalActivityStarter.start(this, PirDevWebViewScreenParams.PirDevVpnBypassCheckScreenParams)
        }
        binding.pirVpnBypassEgress.setOnClickListener {
            globalActivityStarter.start(this, PirDevWebViewScreenParams.PirDevVpnBypassEgressScreenParams)
        }

        binding.viewRunEvents.setOnClickListener {
            globalActivityStarter.start(this, PirEventsResultsScreen)
        }

        binding.brokerConfig.setOnClickListener {
            globalActivityStarter.start(this, PirBrokerConfigScreenNoParams)
        }

        binding.pirCustomUrlInput.text = pirDashboardUrlProvider.getUrl()

        binding.pirSetCustomUrl.setOnClickListener {
            val url = binding.pirCustomUrlInput.text
            if (url.isBlank()) {
                Toast.makeText(this, getString(R.string.pirDevCustomUrlEmpty), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            pirInternalSettingsDataStore.customDashboardUrl = url
            Toast.makeText(this, getString(R.string.pirDevCustomUrlSet), Toast.LENGTH_SHORT).show()
        }

        binding.pirResetCustomUrl.setOnClickListener {
            pirInternalSettingsDataStore.customDashboardUrl = null
            binding.pirCustomUrlInput.text = PirDashboardWebConstants.DEFAULT_WEB_UI_URL
            Toast.makeText(this, getString(R.string.pirDevCustomUrlReset), Toast.LENGTH_SHORT).show()
        }

        binding.pirResetFreemiumState.setOnClickListener {
            lifecycleScope.launch(dispatcherProvider.io()) {
                pirFeatureDataCleaner.removeUserData()
                withContext(dispatcherProvider.main()) {
                    Toast.makeText(this@PirDevSettingsActivity, getString(R.string.pirDevResetFreemiumStateDone), Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.pirSimulateFreeScanMatches.setOnClickListener { simulateFreeScanResult(PirFreemiumFirstScanResult.MATCHES_FOUND) }
        binding.pirSimulateFreeScanNoMatches.setOnClickListener { simulateFreeScanResult(PirFreemiumFirstScanResult.NO_MATCHES) }

        binding.pirShowFreemiumScanCompleteNotification.setOnClickListener {
            if (!pirNotificationManager.showScanCompleteNotification(PirRunMode.SCAN_ONLY)) {
                Toast.makeText(this, getString(R.string.pirDevShowFreemiumScanCompleteNotificationDenied), Toast.LENGTH_SHORT).show()
            }
        }

        binding.pirForceFreemiumEligibility.setIsChecked(pirInternalSettingsDataStore.isFreemiumEligibilityForced)
        binding.pirForceFreemiumEligibility.setOnCheckedChangeListener { _, isChecked ->
            pirInternalSettingsDataStore.isFreemiumEligibilityForced = isChecked
        }

        val environment = pirInternalSettingsDataStore.environment
        binding.pirUseStagingEnvironment.setIsChecked(environment == PirEnvironment.STAGING)
        binding.pirUseStagingEnvironment.setSecondaryText(getString(R.string.pirDevEnvironmentHost, environment.dbpHost))
        binding.pirUseStagingEnvironment.setOnCheckedChangeListener { _, isChecked ->
            val selected = if (isChecked) PirEnvironment.STAGING else PirEnvironment.PRODUCTION
            pirInternalSettingsDataStore.environment = selected
            binding.pirUseStagingEnvironment.setSecondaryText(getString(R.string.pirDevEnvironmentHost, selected.dbpHost))
            Toast.makeText(this, getString(R.string.pirDevEnvironmentSwitched, selected.dbpHost), Toast.LENGTH_SHORT).show()
        }
    }

    private fun simulateFreeScanResult(result: PirFreemiumFirstScanResult) {
        lifecycleScope.launch(dispatcherProvider.io()) {
            pirFreemiumDataStore.clearFirstScanResult()
            pirFreemiumDataStore.recordFirstScanResult(result)
            withContext(dispatcherProvider.main()) {
                Toast.makeText(this@PirDevSettingsActivity, getString(R.string.pirDevSimulateFreeScanDone), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun bindViews() {
        lifecycleScope.launch {
            pirWorkHandler.canRunPir().collectLatest { eligibility ->
                val canRunPir = eligibility.isEnabled
                binding.pirDebugScan.isEnabled = canRunPir
                binding.pirDebugOptOut.isEnabled = canRunPir && repository.getBrokersForOptOut(true).isNotEmpty()
            }
        }
    }
}

object PirSettingsScreenNoParams : ActivityParams
