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

package com.duckduckgo.autoconsent.impl

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import android.webkit.WebView
import com.duckduckgo.autoconsent.impl.cache.AutoconsentSettingsCache
import com.duckduckgo.autoconsent.impl.handlers.ReplyHandler
import com.duckduckgo.common.utils.extensions.registerExportedReceiver
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.privacy.config.api.PrivacyConfig
import dev.zacsweers.metro.SingleIn
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * CPM rule-count measurement only (local branch, never ship).
 *
 * Writes one perf record as `CPMPERF[<seq>:<part>/<parts>] <json>` logcat lines, in the same format as the iOS build, so
 * the same parser joins them. Long records are split because logcat truncates long lines. Serialization and logging run
 * on one background thread, off the thread that handled the message.
 *
 * The `com.duckduckgo.cpm.MEASURE_PERFORMANCE` broadcast asks the page that sent the last `init` for autoconsent's own
 * `measurePerformance` entries; the report it sends back is logged like any other.
 */
@SingleIn(AppScope::class)
class CpmPerfLogger @Inject constructor(
    private val context: Context,
    private val privacyConfig: PrivacyConfig,
    private val settingsCache: AutoconsentSettingsCache,
) {
    private val executor = Executors.newSingleThreadExecutor()
    private var sequence = 0

    @Volatile
    private var lastInitWebView: WeakReference<WebView>? = null
    private val receiverRegistered = AtomicBoolean(false)

    fun onInit(webView: WebView) {
        lastInitWebView = WeakReference(webView)
        if (receiverRegistered.compareAndSet(false, true)) {
            context.registerExportedReceiver(
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) = requestMeasurePerformance()
                },
                IntentFilter(ACTION_MEASURE_PERFORMANCE),
            )
        }
    }

    private fun requestMeasurePerformance() {
        val webView = lastInitWebView?.get()
        webView?.evaluateJavascript("javascript:${ReplyHandler.constructReply("""{ "type": "measurePerformance" }""")}", null)
        log(mapOf("kind" to "measurePerformanceRequest", "sent" to (webView != null), "webViewId" to webView?.let { System.identityHashCode(it) }))
    }

    fun nowMs(): Double = SystemClock.elapsedRealtimeNanos() / 1_000_000.0

    fun epochMs(): Double = System.currentTimeMillis().toDouble()

    /**
     * Logs [fields] as one record. [rawJson] values are parsed and embedded as JSON objects, and the UTF-8 size of
     * [measureBytesOf] is added as `replyBytes`; both happen on the log thread.
     */
    fun log(
        fields: Map<String, Any?>,
        rawJson: Map<String, String> = emptyMap(),
        measureBytesOf: String? = null,
    ) {
        executor.execute {
            try {
                val record = JSONObject()
                fields.forEach { (key, value) -> record.put(key, value ?: JSONObject.NULL) }
                rawJson.forEach { (key, value) -> record.put(key, JSONObject(value)) }
                measureBytesOf?.let { record.put("replyBytes", it.toByteArray(Charsets.UTF_8).size) }
                val configData = privacyConfig.privacyConfigData()
                record.put("impl", "android")
                record.put("set", ruleSetLabel(configData?.eTag))
                record.put("nativeConfigVersion", configData?.version ?: JSONObject.NULL)
                record.put("cachedRuleCount", settingsCache.getSettings()?.let { it.compactRuleList.r.size } ?: JSONObject.NULL)
                record.put("loggedAtEpochMs", epochMs())
                sequence += 1
                val parts = record.toString().chunked(MAX_PART_CHARS)
                parts.forEachIndexed { index, part ->
                    Log.i(TAG, "$TAG[$sequence:${index + 1}/${parts.size}] $part")
                }
            } catch (e: Exception) {
                Log.e(TAG, "$TAG record failed: ${e.message}")
            }
        }
    }

    /** The rule set label from the config ETag `"<set>-<sha8>"` that the local config server sends. */
    private fun ruleSetLabel(eTag: String?): Any {
        val identifier = eTag?.removePrefix("W/")?.replace("\"", "") ?: return JSONObject.NULL
        val dash = identifier.lastIndexOf('-')
        val suffix = if (dash >= 0) identifier.substring(dash + 1) else ""
        return if (suffix.length == 8 && suffix.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) identifier.substring(0, dash) else identifier
    }

    private companion object {
        const val TAG = "CPMPERF"
        const val ACTION_MEASURE_PERFORMANCE = "com.duckduckgo.cpm.MEASURE_PERFORMANCE"

        // Well under logcat's ~4 KB line limit, even for multi-byte characters.
        const val MAX_PART_CHARS = 800
    }
}
