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

package com.duckduckgo.settings.impl.promo

import android.annotation.SuppressLint
import android.content.Context
import android.widget.FrameLayout
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.duckduckgo.common.ui.view.MessageCta
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.settings.api.promo.SettingsPromoPlugin
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

@SuppressLint("ViewConstructor")
class SettingsPromoBannerView(
    context: Context,
    private val screen: RealSettingsPromoScreen,
) : FrameLayout(context) {

    private val messageCta = MessageCta(context)
    private val bannerJob = ConflatedJob()

    init {
        addView(messageCta)
        gone()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        bannerJob += screen.banner.onEach(::render).launchIn(scope)
    }

    override fun onDetachedFromWindow() {
        bannerJob.cancel()
        super.onDetachedFromWindow()
    }

    private fun render(promo: SettingsPromoPlugin?) {
        if (promo == null) {
            gone()
            return
        }
        messageCta.onPrimaryActionClicked { screen.onBannerAction(context, promo) }
        messageCta.onCloseButtonClicked { screen.onBannerClosed(promo) }
        messageCta.setMessage(
            MessageCta.Message(
                topIllustration = promo.illustration,
                title = context.getString(promo.title),
                subtitle = promo.subtitle?.let(context::getString).orEmpty(),
                action = context.getString(promo.action),
            ),
        )
        show()
    }
}
