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
import com.duckduckgo.browser.api.SkipsLaunchLanding
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.di.scopes.ActivityScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Opens the chat when the user taps the response-ready notification. It's an activity because Android 12+ blocks
 * services and receivers from starting activities after a notification tap.
 */
@InjectWith(ActivityScope::class)
class ResponseReadyTapActivity : DuckDuckGoActivity(), SkipsLaunchLanding {

    @Inject
    lateinit var tapHandler: ResponseReadyTapHandler

    private var routing: Job? = null

    // Routes in onStart, not onCreate. Finishing in onCreate skips onStart, and the browser skips its launch landing only once this
    // activity starts.
    override fun onStart() {
        super.onStart()
        if (routing != null) return
        routing = lifecycleScope.launch {
            tapHandler.destinationIntent(this@ResponseReadyTapActivity, intent)?.let { startActivity(it) }
            finish()
        }
    }

    companion object {
        internal const val TAB_ID_EXTRA = "TAB_ID_EXTRA"
        internal const val CHAT_ID_EXTRA = "CHAT_ID_EXTRA"
        internal const val BROWSER_MODE_EXTRA = "BROWSER_MODE_EXTRA"
        private const val DATA_SCHEME = "duckai-response-ready"

        /**
         * [tag] goes into the intent's data, so each chat gets its own PendingIntent. It identifies the chat without exposing its ID.
         * Not built through GlobalActivityStarter, because this activity is private to the module and needs the data URI.
         */
        fun intent(context: Context, tabId: String, chatId: String, browserMode: BrowserMode, tag: String): Intent =
            Intent(context, ResponseReadyTapActivity::class.java)
                .setData(Uri.Builder().scheme(DATA_SCHEME).authority(tag).build())
                .putExtra(TAB_ID_EXTRA, tabId)
                .putExtra(CHAT_ID_EXTRA, chatId)
                .putExtra(BROWSER_MODE_EXTRA, browserMode.name)
    }
}
