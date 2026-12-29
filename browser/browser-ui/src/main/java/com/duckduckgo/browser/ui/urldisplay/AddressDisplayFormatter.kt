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

package com.duckduckgo.browser.ui.urldisplay

import android.content.Context
import androidx.core.net.toUri
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.browser.ui.R
import com.duckduckgo.common.utils.baseHost
import com.duckduckgo.di.scopes.ActivityScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import javax.inject.Inject

interface AddressDisplayFormatter {
    fun getShortUrl(url: String?): String
}

@SingleIn(ActivityScope::class)
@ContributesBinding(ActivityScope::class)
class RealAddressDisplayFormatter @Inject constructor(
    private val context: Context,
    private val duckPlayer: DuckPlayer,
) : AddressDisplayFormatter {
    override fun getShortUrl(url: String?): String {
        return when {
            url == null -> ""
            duckPlayer.isDuckPlayerUri(url) -> context.getString(R.string.browserDuckPlayerShortUrl)
            else -> url.toUri().baseHost ?: url
        }
    }
}
