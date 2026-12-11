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

package com.duckduckgo.subscriptions.impl.billing

import android.annotation.SuppressLint
import android.content.Context
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.subscriptions.impl.SubscriptionsFeature
import com.duckduckgo.subscriptions.impl.pixels.SubscriptionPixelSender
import com.duckduckgo.subscriptions.impl.repository.AuthRepository
import com.duckduckgo.subscriptions.impl.repository.isActive
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

enum class PlayProductsUnavailableReason(val pixelValue: String) {
    BILLING_UNAVAILABLE("billing_unavailable"),
    CONNECT_FAILED("connect_failed"),
    QUERY_FAILED("query_failed"),
    NO_PRODUCTS("no_products"),
    ;

    companion object {
        fun fromConnectError(error: BillingError): PlayProductsUnavailableReason =
            if (error == BillingError.BILLING_UNAVAILABLE) BILLING_UNAVAILABLE else CONNECT_FAILED
    }
}

enum class PlayStoreInstaller(val pixelValue: String) {
    PLAY("play"),
    GALAXY_STORE("galaxy_store"),
    AURORA("aurora"),
    OEM_STORE("oem_store"),
    SIDELOAD("sideload"),
    OTHER("other"),
    ;

    companion object {
        private val packages = mapOf(
            "com.android.vending" to PLAY,
            "com.google.android.feedback" to PLAY,
            "com.sec.android.app.samsungapps" to GALAXY_STORE,
            "com.aurora.store" to AURORA,
            "com.huawei.appmarket" to OEM_STORE,
            "com.hihonor.appmarket" to OEM_STORE,
            "com.xiaomi.market" to OEM_STORE,
            "com.xiaomi.mipicks" to OEM_STORE,
            "com.heytap.market" to OEM_STORE,
            "com.oppo.market" to OEM_STORE,
            "com.bbk.appstore" to OEM_STORE,
            "com.amazon.venezia" to OEM_STORE,
            "com.google.android.packageinstaller" to SIDELOAD,
            "com.android.packageinstaller" to SIDELOAD,
            "com.samsung.android.packageinstaller" to SIDELOAD,
            "com.android.shell" to SIDELOAD,
        )

        fun fromInstallerPackage(installerPackage: String?): PlayStoreInstaller =
            if (installerPackage == null) SIDELOAD else packages[installerPackage] ?: OTHER
    }
}

interface PlayProductsUnavailableReporter {
    suspend fun report(reason: PlayProductsUnavailableReason)
}

@ContributesBinding(AppScope::class)
class RealPlayProductsUnavailableReporter @Inject constructor(
    private val context: Context,
    private val appBuildConfig: AppBuildConfig,
    private val authRepository: AuthRepository,
    private val subscriptionsFeature: SubscriptionsFeature,
    private val pixelSender: SubscriptionPixelSender,
) : PlayProductsUnavailableReporter {

    override suspend fun report(reason: PlayProductsUnavailableReason) {
        if (!subscriptionsFeature.sendPlayProductsUnavailablePixel().isEnabled()) return
        if (authRepository.getStatus().isActive()) return
        pixelSender.reportPlayProductsUnavailable(
            installer = installer(),
            reason = reason,
        )
    }

    @SuppressLint("NewApi")
    @Suppress("DEPRECATION")
    private fun installer(): PlayStoreInstaller = runCatching {
        val installerPackage = if (appBuildConfig.sdkInt >= 30) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            context.packageManager.getInstallerPackageName(context.packageName)
        }
        PlayStoreInstaller.fromInstallerPackage(installerPackage)
    }.getOrDefault(PlayStoreInstaller.OTHER)
}
