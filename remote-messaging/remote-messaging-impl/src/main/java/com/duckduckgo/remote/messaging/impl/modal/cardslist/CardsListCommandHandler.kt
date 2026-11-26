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

package com.duckduckgo.remote.messaging.impl.modal.cardslist

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.os.bundleOf
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.app.widget.AddWidgetLauncher
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browser.api.ui.BrowserScreens.WebViewActivityWithParams
import com.duckduckgo.common.utils.playstore.PlayStoreUtils
import com.duckduckgo.mobile.android.app.tracking.ui.AppTrackingProtectionScreens.AppTrackerOnboardingActivityWithEmptyParamsParams
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.GlobalActivityStarter.DeeplinkActivityParams
import com.duckduckgo.remote.messaging.impl.R
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.DismissMessage
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.LaunchAddWidget
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.LaunchAppTPOnboarding
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.LaunchDefaultBrowser
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.LaunchDefaultCredentialProvider
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.LaunchPlayStore
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.LaunchScreen
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.SharePromoLinkRMF
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.SubmitUrl
import com.duckduckgo.remote.messaging.impl.modal.cardslist.CardsListRemoteMessageViewModel.Command.SubmitUrlInContext
import com.duckduckgo.remote.messaging.impl.newtab.SharePromoLinkBroadCastReceiver
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import javax.inject.Inject

/**
 * Carries out [CardsListRemoteMessageViewModel] commands for any view that hosts the cards list modal.
 */
class CardsListCommandHandler @Inject constructor(
    private val globalActivityStarter: GlobalActivityStarter,
    private val playStoreUtils: PlayStoreUtils,
    private val appBuildConfig: AppBuildConfig,
    private val addWidgetLauncher: AddWidgetLauncher,
    private val browserNav: BrowserNav,
) {

    fun handle(
        context: Context,
        command: Command,
        onDismiss: () -> Unit,
    ) {
        when (command) {
            is SubmitUrl -> submitUrl(context, command.url)
            is SubmitUrlInContext -> submitUrlInContext(context, command.url)
            is DismissMessage -> onDismiss()
            is LaunchDefaultCredentialProvider -> launchDefaultCredentialProvider(context)
            is LaunchAddWidget -> addWidgetLauncher.launchAddWidget(context, command.widgetType)
            is LaunchAppTPOnboarding -> launchAppTPOnboarding(context)
            is LaunchDefaultBrowser -> launchDefaultBrowser(context)
            is LaunchPlayStore -> openPlayStore(command.appPackage)
            is SharePromoLinkRMF -> launchSharePromoRMFPageChooser(context, command.url, command.shareTitle)
            is LaunchScreen -> launchScreen(context, command.screen, command.payload)
        }
    }

    private fun submitUrl(
        context: Context,
        url: String,
    ) {
        context.startActivity(browserNav.openInCurrentTab(context, url))
    }

    private fun submitUrlInContext(
        context: Context,
        url: String,
    ) {
        globalActivityStarter.start(
            context,
            WebViewActivityWithParams(
                url = url,
                "",
            ),
        )
    }

    private fun launchAppTPOnboarding(context: Context) {
        globalActivityStarter.start(context, AppTrackerOnboardingActivityWithEmptyParamsParams)
    }

    @SuppressLint("DenyListedApi")
    private fun launchDefaultCredentialProvider(context: Context) {
        runCatching {
            val intent = if (appBuildConfig.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                Intent(Settings.ACTION_CREDENTIAL_PROVIDER).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            } else {
                Intent(Settings.ACTION_SETTINGS)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            logcat { "RMF: Error launching credential provider / system settings." }
        }
    }

    private fun launchDefaultBrowser(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
            intent.putExtra(":settings:fragment_args_key", "default_browser")
            intent.putExtra(":settings:show_fragment_args", bundleOf(":settings:fragment_args_key" to "default_browser"))
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            val errorMessage = context.getString(R.string.cannotLaunchDefaultAppSettings)
            logcat(WARN) { errorMessage }
            Toast.makeText(context, errorMessage, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openPlayStore(appPackage: String) {
        playStoreUtils.launchPlayStore(appPackage)
    }

    private fun launchSharePromoRMFPageChooser(
        context: Context,
        url: String,
        shareTitle: String,
    ) {
        val share = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, url)
            putExtra(Intent.EXTRA_TITLE, shareTitle)
            type = "text/plain"
        }

        val pi = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, SharePromoLinkBroadCastReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            context.startActivity(Intent.createChooser(share, null, pi.intentSender))
        } catch (e: ActivityNotFoundException) {
            logcat(WARN) { "Activity not found: ${e.asLog()}" }
        }
    }

    private fun launchScreen(
        context: Context,
        screen: String,
        payload: String,
    ) {
        globalActivityStarter.start(context, DeeplinkActivityParams(screenName = screen, jsonArguments = payload), null)
    }
}
