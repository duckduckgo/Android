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

package com.duckduckgo.common.ui.view

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.core.content.withStyledAttributes
import androidx.core.view.isVisible
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.mobile.android.R
import com.duckduckgo.mobile.android.databinding.ViewMiniMessageBinding

class MiniMessageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val binding: ViewMiniMessageBinding by viewBinding()

    init {
        with(binding) {
            context.withStyledAttributes(attrs, R.styleable.MiniMessageView, defStyleAttr) {
                headerImage.setImageDrawable(getDrawable(R.styleable.MiniMessageView_headerImage))
                title.text = getText(R.styleable.MiniMessageView_titleText)
                message.text = getText(R.styleable.MiniMessageView_messageText)
                primaryButton.text = getText(R.styleable.MiniMessageView_primaryButtonText)
                primaryButton.icon = getDrawable(R.styleable.MiniMessageView_primaryButtonIcon)
                secondaryButton.text = getText(R.styleable.MiniMessageView_secondaryButtonText)
                secondaryButton.isVisible = !secondaryButton.text.isNullOrEmpty()
            }
            root.addBottomShadow()
            close.setOnClickListener { gone() }
        }
    }

    fun onPrimaryButtonClicked(listener: () -> Unit) {
        binding.primaryButton.setOnClickListener { listener() }
    }

    fun onSecondaryButtonClicked(listener: () -> Unit) {
        binding.secondaryButton.setOnClickListener { listener() }
    }

    fun onCloseButtonClicked(listener: () -> Unit) {
        binding.close.setOnClickListener { listener() }
    }
}
