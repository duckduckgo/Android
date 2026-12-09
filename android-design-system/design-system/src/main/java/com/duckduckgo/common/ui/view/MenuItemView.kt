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

package com.duckduckgo.common.ui.view

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.core.view.isVisible
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.mobile.android.R
import com.duckduckgo.mobile.android.databinding.ViewMenuItemBinding

class MenuItemView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    defStyleRes: Int = R.style.Widget_DuckDuckGo_MenuItemView,
) : LinearLayout(context, attrs, defStyleAttr, defStyleRes) {

    private val binding: ViewMenuItemBinding by viewBinding()

    init {
        initAttr(attrs)
    }

    private fun initAttr(attrs: AttributeSet?) {
        val attributes = context.obtainStyledAttributes(
            attrs,
            R.styleable.MenuItemView,
            0,
            R.style.Widget_DuckDuckGo_MenuItemView,
        )

        val typography = if (attributes.hasValue(R.styleable.MenuItemView_typography)) {
            DaxTextView.Typography.from(attributes.getInt(R.styleable.MenuItemView_typography, 0))
        } else {
            DaxTextView.Typography.Body1
        }

        binding.label.setTypography(typography)

        val hasType = attributes.hasValue(R.styleable.MenuItemView_textType)
        if (hasType) {
            val textType = DaxTextView.TextType.from(attributes.getInt(R.styleable.MenuItemView_textType, 0))
            binding.label.setTextColorStateList(textType)
        }

        binding.label.text = attributes.getString(R.styleable.MenuItemView_primaryText) ?: ""
        binding.secondaryText.maxWidth = resources.displayMetrics.widthPixels / 3
        secondaryText(attributes.getString(R.styleable.MenuItemView_secondaryText))
        binding.icon.setImageResource(
            attributes.getResourceId(
                R.styleable.MenuItemView_iconDrawable,
                R.drawable.ic_globe_16,
            ),
        )
        val attrSizeValue = attributes.getInt(R.styleable.MenuItemView_menuSize, 0)
        setSize(MenuItemViewSize.getMenuItemSize(attrSizeValue))
        binding.dotIndicator.isVisible = attributes.getBoolean(R.styleable.MenuItemView_showDotIndicator, false)
        updateContentDescription()
        binding.icon.setEnabledOpacity(isEnabled)
        binding.label.setEnabledOpacity(isEnabled)
        binding.secondaryText.setEnabledOpacity(isEnabled)
        attributes.recycle()
    }

    fun label(label: String) {
        binding.label.text = label
        updateContentDescription()
    }

    fun label(label: () -> String) {
        binding.label.text = label()
        updateContentDescription()
    }

    /**
     * Shows [text] at the end of the row, after the label. Null hides it.
     */
    fun secondaryText(text: String?) {
        binding.secondaryText.text = text
        binding.secondaryText.isVisible = text != null
        updateContentDescription()
    }

    fun setIcon(@DrawableRes iconResId: Int) {
        binding.icon.setImageResource(iconResId)
    }

    var showDotIndicator: Boolean
        get() = binding.dotIndicator.isVisible
        set(value) { binding.dotIndicator.isVisible = value }

    /**
     * Shows a count pill at the end of the row; counts above [MAX_BADGE_COUNT] show as "99+". 0 hides it.
     */
    var badgeCount: Int = 0
        set(value) {
            field = value
            binding.countBadge.text = if (value > MAX_BADGE_COUNT) "$MAX_BADGE_COUNT+" else value.toString()
            binding.countBadge.isVisible = value > 0
            updateContentDescription()
        }

    fun setSize(size: MenuItemViewSize) {
        val dimensionSize = when (size) {
            MenuItemViewSize.SMALL -> resources.getDimensionPixelSize(R.dimen.keyline_4)
            MenuItemViewSize.MEDIUM -> resources.getDimensionPixelSize(R.dimen.keyline_5)
        }
        binding.icon.layoutParams = binding.icon.layoutParams.apply {
            width = dimensionSize
            height = dimensionSize
        }
        val marginStart = when (size) {
            MenuItemViewSize.SMALL -> resources.getDimensionPixelSize(R.dimen.keyline_2)
            MenuItemViewSize.MEDIUM -> resources.getDimensionPixelSize(R.dimen.keyline_4)
        }
        binding.label.layoutParams = (binding.label.layoutParams as MarginLayoutParams).apply {
            this.marginStart = marginStart
        }
        invalidate()
    }

    override fun setEnabled(enabled: Boolean) {
        binding.icon.setEnabledOpacity(enabled)
        binding.label.setEnabledOpacity(enabled)
        binding.secondaryText.setEnabledOpacity(enabled)
        super.setEnabled(enabled)
    }

    private fun updateContentDescription() {
        binding.root.contentDescription = listOfNotNull(
            binding.label.text,
            binding.secondaryText.text.takeIf { binding.secondaryText.isVisible },
            binding.countBadge.text.takeIf { binding.countBadge.isVisible },
        ).joinToString(", ")
    }

    companion object {
        const val MAX_BADGE_COUNT = 99
    }
}

enum class MenuItemViewSize {
    SMALL,
    MEDIUM,
    ;

    companion object {
        fun getMenuItemSize(attrValue: Int): MenuItemViewSize {
            return when (attrValue) {
                0 -> SMALL
                1 -> MEDIUM
                else -> SMALL
            }
        }
    }
}
