/*
 * Copyright (c) 2025 DuckDuckGo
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

package com.duckduckgo.app.browser.omnibar

import android.view.View
import android.widget.ImageView
import androidx.appcompat.widget.Toolbar
import com.airbnb.lottie.LottieAnimationView
import com.duckduckgo.app.browser.databinding.IncludeFindInPageBinding
import com.duckduckgo.app.browser.omnibar.Omnibar.ItemPressedListener
import com.duckduckgo.app.browser.omnibar.Omnibar.LogoClickListener
import com.duckduckgo.app.browser.omnibar.Omnibar.NativeInputLaunchListener
import com.duckduckgo.app.browser.omnibar.Omnibar.TextListener
import com.duckduckgo.app.browser.omnibar.model.Decoration
import com.duckduckgo.app.browser.omnibar.model.StateChange
import com.duckduckgo.common.ui.view.KeyboardAwareEditText

interface OmnibarView {
    val omnibarType: OmnibarType
    var isScrollingEnabled: Boolean
    var isUiLocked: Boolean
    val findInPage: IncludeFindInPageBinding
    val omnibarTextInput: KeyboardAwareEditText
    val omniBarContainer: View
    val toolbar: Toolbar
    val shieldIcon: LottieAnimationView
    val daxIcon: ImageView
    fun setOmnibarTextListener(textListener: TextListener)
    fun setOmnibarItemPressedListener(itemPressedListener: ItemPressedListener)
    fun setLogoClickListener(logoClickListener: LogoClickListener)
    fun setNativeInputLaunchListener(listener: NativeInputLaunchListener)
    fun decorate(decoration: Decoration)
    fun reduce(stateChange: StateChange)
    fun isPulseAnimationPlaying(): Boolean
    fun setDraftTextIfNtpOrSerp(query: String)
    fun setExpanded(expanded: Boolean)
    fun disableViewStateSaving()
    fun setExpanded(
        expanded: Boolean,
        animate: Boolean,
    )
    fun setMenuHighlighted(highlighted: Boolean)

    /** Swaps the Duck.ai header for a back button labelled [label] while a chat page shows; null restores it. */
    fun setChatPageBack(label: String?, onBack: (() -> Unit)?)
    fun show()
    fun gone()
}
