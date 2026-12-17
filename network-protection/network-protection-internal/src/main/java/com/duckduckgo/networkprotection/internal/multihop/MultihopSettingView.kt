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

package com.duckduckgo.networkprotection.internal.multihop

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.CompoundButton.OnCheckedChangeListener
import android.widget.FrameLayout
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.codegen.annotations.PriorityKey
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.di.scopes.ViewScope
import com.duckduckgo.mobile.android.vpn.VpnFeaturesRegistry
import com.duckduckgo.mobile.android.vpn.VpnRestartTrigger
import com.duckduckgo.networkprotection.impl.settings.VpnSettingPlugin
import com.duckduckgo.networkprotection.internal.databinding.VpnViewSettingsMultihopBinding
import com.duckduckgo.networkprotection.internal.feature.MULTIHOP_PRIORITY
import com.duckduckgo.networkprotection.internal.network.NetPInternalMultihopStore
import dev.zacsweers.metro.ContributesIntoMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The multihop proof-of-concept switch in the VPN settings "Employee only settings" section. */
@InjectWith(ViewScope::class)
class MultihopSettingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : FrameLayout(context, attrs, defStyle) {

    @Inject lateinit var multihopStore: NetPInternalMultihopStore

    @Inject lateinit var vpnFeaturesRegistry: VpnFeaturesRegistry

    @Inject lateinit var dispatcherProvider: DispatcherProvider

    @Inject
    @AppCoroutineScope
    lateinit var appCoroutineScope: CoroutineScope

    private val binding: VpnViewSettingsMultihopBinding by viewBinding()

    private val toggleListener = OnCheckedChangeListener { _, isChecked ->
        // the app scope lets the write and restart outlive this screen
        appCoroutineScope.launch(dispatcherProvider.io()) {
            multihopStore.isEnabled = isChecked
            vpnFeaturesRegistry.requestReconfiguration(VpnRestartTrigger.INTERNAL)
        }
    }

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()

        binding.multihopToggle.setOnCheckedChangeListener(toggleListener)
        findViewTreeLifecycleOwner()?.lifecycleScope?.launch {
            val isEnabled = withContext(dispatcherProvider.io()) { multihopStore.isEnabled }
            binding.multihopToggle.quietlySetIsChecked(isEnabled, toggleListener)
        }
    }
}

@ContributesIntoMap(ActivityScope::class)
@PriorityKey(MULTIHOP_PRIORITY)
class MultihopSettingViewPlugin @Inject constructor() : VpnSettingPlugin {
    override fun getView(context: Context): View = MultihopSettingView(context)
}
