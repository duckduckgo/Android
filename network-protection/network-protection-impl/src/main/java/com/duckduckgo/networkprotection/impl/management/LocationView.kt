/*
 * Copyright (c) 2024 DuckDuckGo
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

package com.duckduckgo.networkprotection.impl.management

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.listitem.DaxListItem.ImageBackground
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.ui.view.text.DaxTextView.TextType
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.networkprotection.impl.databinding.ViewLocationBinding

class LocationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val binding: ViewLocationBinding by viewBinding()

    val details: DaxTextView
        get() = binding.locationViewDetails
    val status: DaxTextView
        get() = binding.locationViewStatus

    fun setClickListener(onClick: () -> Unit) {
        binding.itemContainer.setOnClickListener { onClick() }
    }

    /** Sets the primary text title */
    fun setDetails(title: String?) {
        binding.locationViewDetails.text = (title)
    }

    /** Sets the secondary text title */
    fun setStatus(title: String?) {
        binding.locationViewStatus.text = title
    }

    /** Highlights the status label in the design-system warning color when [warning] is true. */
    fun setStatusWarning(warning: Boolean) {
        if (warning) {
            binding.locationViewStatus.setTextColor(
                context.getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorDestructive),
            )
        } else {
            binding.locationViewStatus.setTextColorStateList(TextType.Secondary)
        }
    }

    /** Sets the leading icon using emoji*/
    fun setLeadingIcon(emoji: String) {
        binding.locationViewIcon.gone()
        binding.locationViewEmojiIcon.show()
        binding.locationViewEmojiBackground.setBackgroundResource(ImageBackground.background(ImageBackground.from(1)))
        binding.locationViewEmojiIcon.text = emoji
    }

    /** Sets the leading icon using drawable res */
    fun setLeadingIcon(@DrawableRes icon: Int) {
        binding.locationViewEmojiIcon.gone()
        binding.locationViewIcon.show()
        binding.locationViewEmojiBackground.setBackgroundResource(ImageBackground.background(ImageBackground.from(1)))
        binding.locationViewIcon.setImageResource(icon)
    }

    /** Sets the small bottom-right badge over the leading icon, hidden when [emoji] is null. */
    fun setLeadingIconBadge(
        emoji: String?,
        unavailable: Boolean = false,
        contentDescription: String? = null,
    ) {
        if (emoji == null) {
            binding.locationViewBadgeContainer.gone()
            binding.locationViewBadgeWarning.gone()
            binding.locationViewBadgeEmoji.alpha = 1f
            binding.locationViewIconContainer.contentDescription = null
            binding.locationViewIconContainer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } else {
            binding.locationViewBadgeContainer.show()
            binding.locationViewBadgeEmoji.text = emoji
            binding.locationViewBadgeEmoji.alpha = if (unavailable) BADGE_UNAVAILABLE_ALPHA else 1f
            if (unavailable) binding.locationViewBadgeWarning.show() else binding.locationViewBadgeWarning.gone()
            binding.locationViewIconContainer.contentDescription = contentDescription
            binding.locationViewIconContainer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
    }

    companion object {
        private const val BADGE_UNAVAILABLE_ALPHA = 0.4f
    }
}
