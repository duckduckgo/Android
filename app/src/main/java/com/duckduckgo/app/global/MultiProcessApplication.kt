/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.app.global

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Process
import android.util.Log
import java.io.File

abstract class MultiProcessApplication : Application() {
    private val shortProcessNameCached: String by lazy { shortProcessName }
    private val isMainProcessCached: Boolean by lazy { isMainProcess }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (Application.getProcessName() == base.packageName + ":pir" && File(base.filesDir, "pir-early-bind").exists()) {
            earlyBindPirProcess(base)
        }
    }

    private fun earlyBindPirProcess(base: Context) {
        val cm = base.getSystemService(ConnectivityManager::class.java)
        val network = pickUnderlyingNetwork(cm)
        val webViewMappings = countWebViewMappings()
        val ok = network != null && cm.bindProcessToNetwork(network)
        Log.i("PIR-VPN-PROTO", "EARLY-BIND pid=${Process.myPid()} network=$network ok=$ok webViewMappingsBeforeBind=$webViewMappings")
    }

    @Suppress("DEPRECATION")
    private fun pickUnderlyingNetwork(cm: ConnectivityManager): Network? {
        var fallback: Network? = null
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            val usable = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            if (!usable) continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return network
            if (fallback == null) fallback = network
        }
        return fallback
    }

    private fun countWebViewMappings(): Int {
        return try {
            File("/proc/self/maps").readLines().count { it.contains("com.google.android.webview") || it.contains("trichrome", ignoreCase = true) }
        } catch (e: Exception) {
            -1
        }
    }

    final override fun onCreate() {
        super.onCreate()

        // Isolated processes (e.g. AndroidX PDF sandbox) have no permissions of their own:
        // most system services return null and bindService() is forbidden. Our DI graph
        // cannot initialise in this environment, so skip all app init and let the isolated
        // service run with just the base Application.
        if (isIsolatedProcess) return

        if (isMainProcessCached) {
            onMainProcessCreate()
        } else {
            onSecondaryProcessCreate(shortProcessNameCached)
        }
    }

    abstract fun onMainProcessCreate()

    open fun onSecondaryProcessCreate(shortProcessName: String) {}
}

inline val Application.shortProcessName: String
    get() = currentProcessName?.substringAfter(delimiter = "$packageName:", missingDelimiterValue = "UNKNOWN") ?: "UNKNOWN"

inline val Application.isMainProcess: Boolean
    get() = packageName == currentProcessName

inline fun Context.runInSecondaryProcessNamed(
    name: String,
    block: () -> Unit,
) {
    if (currentProcessName == "$packageName:$name") {
        block()
    }
}

val Context.isIsolatedProcess: Boolean
    get() = Process.isIsolated()

val Context.currentProcessName: String?
    get() = Application.getProcessName()
