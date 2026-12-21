/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.app.anr.internal.setting

import android.content.Context
import android.os.TransactionTooLargeException
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.duckduckgo.app.anr.internal.R
import com.duckduckgo.app.anr.internal.databinding.CrashAnrsListViewBinding
import com.duckduckgo.app.anr.internal.feature.CrashANRsSettingPlugin
import com.duckduckgo.app.anr.internal.setting.VitalsAdapterList.VitalsItem
import com.duckduckgo.app.clipboard.ClipboardInteractor
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.android.support.AndroidSupportInjection
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.di.scopes.ViewScope
import dev.zacsweers.metro.ContributesIntoSet
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import javax.inject.Inject

@InjectWith(ViewScope::class)
class CrashANRsListView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : FrameLayout(context, attrs, defStyle) {

    @Inject
    lateinit var clipboardInteractor: ClipboardInteractor

    @Inject
    lateinit var dispatcherProvider: DispatcherProvider

    @Inject
    lateinit var crashANRsRepository: CrashANRsRepository

    private val binding: CrashAnrsListViewBinding by viewBinding()
    private val collectionJob = ConflatedJob()

    override fun onAttachedToWindow() {
        AndroidSupportInjection.inject(this)
        super.onAttachedToWindow()

        val adapter = VitalsAdapterList()
        binding.anrList.layoutManager = LinearLayoutManager(context)
        binding.anrList.adapter = adapter
        binding.copyCrashAnrHistory.isEnabled = false
        binding.copyCrashAnrHistory.setOnClickListener {
            if (adapter.itemCount > 0) {
                copyHistory(adapter.historyText())
            }
        }

        val lifecycleOwner = findViewTreeLifecycleOwner() ?: return
        collectionJob += lifecycleOwner.lifecycleScope.launch {
            crashANRsRepository.getANRs().combine(crashANRsRepository.getCrashes()) { anrs, crashes ->
                (
                    anrs.map {
                        VitalsItem(
                            timestamp = it.timestamp,
                            title = "ANR at ${it.timestamp} in custom tab: ${it.customTab}",
                            stackTrace = it.stackTrace,
                        )
                    } + crashes.map {
                        VitalsItem(
                            timestamp = it.timestamp,
                            title = "Crash at ${it.timestamp} in process: ${it.processName} in custom tab: ${it.customTab}",
                            stackTrace = it.stackTrace,
                        )
                    }
                    ).sortedByDescending { it.timestamp }
            }.flowOn(dispatcherProvider.io()).collect {
                adapter.setItems(it)
                binding.copyCrashAnrHistory.isEnabled = it.isNotEmpty()
            }
        }
    }

    override fun onDetachedFromWindow() {
        collectionJob.cancel()
        super.onDetachedFromWindow()
    }

    private fun copyHistory(history: String) {
        val systemShowsFeedback = try {
            clipboardInteractor.copyToClipboard(history, isSensitive = true)
        } catch (e: RuntimeException) {
            if (e.cause !is TransactionTooLargeException) throw e
            Toast.makeText(context, R.string.crash_anr_history_too_large, Toast.LENGTH_SHORT).show()
            return
        }
        if (!systemShowsFeedback) {
            Toast.makeText(context, R.string.crash_anr_history_copied, Toast.LENGTH_SHORT).show()
        }
    }
}

@ContributesIntoSet(ActivityScope::class)
class CrashANRsListViewPlugin @Inject constructor() : CrashANRsSettingPlugin {
    override fun getView(context: Context): View {
        return CrashANRsListView(context)
    }
}
