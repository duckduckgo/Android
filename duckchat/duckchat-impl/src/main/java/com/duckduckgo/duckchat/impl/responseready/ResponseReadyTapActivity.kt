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

package com.duckduckgo.duckchat.impl.responseready

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.app.tabs.BrowserNav
import com.duckduckgo.browser.api.SkipsLaunchLanding
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.duckchat.impl.DuckChatInternal
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixels
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Receives the tap on the response-ready notification and opens the chat. Android 12+ forbids a service or a receiver from starting
 * an activity after a notification tap, so this has to be an activity.
 */
@InjectWith(ActivityScope::class)
class ResponseReadyTapActivity : DuckDuckGoActivity(), SkipsLaunchLanding {

    @Inject
    lateinit var router: ResponseReadyTapRouter

    @Inject
    lateinit var browserNav: BrowserNav

    @Inject
    lateinit var duckChat: DuckChatInternal

    @Inject
    lateinit var pixels: DuckChatPixels

    private var routing: Job? = null

    // Routes in onStart, not onCreate: this activity's start is what lets the browser skip its launch landing, and finishing in onCreate
    // would skip onStart.
    override fun onStart() {
        super.onStart()
        if (routing != null) return
        routing = lifecycleScope.launch {
            destinationIntent()?.let { startActivity(it) }
            finish()
        }
    }

    private suspend fun destinationIntent(): Intent? {
        val tabId = intent.getStringExtra(TAB_ID_EXTRA)
        val chatId = intent.getStringExtra(CHAT_ID_EXTRA)
        val browserMode = BrowserMode.entries.firstOrNull { it.name == intent.getStringExtra(BROWSER_MODE_EXTRA) }
        if (tabId == null || chatId == null || browserMode == null) return launcherIntent()

        val destination = router.destination(tabId, chatId, browserMode)
        pixels.reportResponseReadyNotificationTapped(destination)
        return when (destination) {
            ResponseReadyTapDestination.EXISTING_TAB -> browserNav.openExistingTab(this, tabId)
            ResponseReadyTapDestination.NEW_TAB -> browserNav.openInNewTab(
                this,
                // The variant without attribution, so a notification tap doesn't use up the address bar picker's pending attribution.
                duckChat.buildChatUrlWithoutAttribution(chatId),
                mode = browserMode,
            )
            ResponseReadyTapDestination.CHAT_MISSING -> launcherIntent()
        }
    }

    private fun launcherIntent(): Intent? =
        packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        private const val TAB_ID_EXTRA = "TAB_ID_EXTRA"
        private const val CHAT_ID_EXTRA = "CHAT_ID_EXTRA"
        private const val BROWSER_MODE_EXTRA = "BROWSER_MODE_EXTRA"
        private const val DATA_SCHEME = "duckai-response-ready"

        /**
         * [tag] identifies the chat without revealing its ID. It goes into the intent's data, so each chat gets its own PendingIntent
         * instead of sharing one and its extras.
         */
        fun intent(context: Context, tabId: String, chatId: String, browserMode: BrowserMode, tag: String): Intent =
            Intent(context, ResponseReadyTapActivity::class.java)
                .setData(Uri.Builder().scheme(DATA_SCHEME).authority(tag).build())
                .putExtra(TAB_ID_EXTRA, tabId)
                .putExtra(CHAT_ID_EXTRA, chatId)
                .putExtra(BROWSER_MODE_EXTRA, browserMode.name)
    }
}
