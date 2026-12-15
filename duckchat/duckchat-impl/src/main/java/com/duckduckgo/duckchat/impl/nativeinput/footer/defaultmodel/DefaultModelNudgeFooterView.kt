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
package com.duckduckgo.duckchat.impl.nativeinput.footer.defaultmodel

import android.content.Context
import android.text.SpannedString
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import com.duckduckgo.common.ui.spans.DuckDuckGoClickableSpan
import com.duckduckgo.common.ui.view.addClickableSpan
import com.duckduckgo.common.ui.view.text.DaxTextView
import com.duckduckgo.duckchat.impl.R

class DefaultModelNudgeFooterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private val message: DaxTextView
    private val dismiss: ImageView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_default_model_nudge_footer, this, true)
        message = findViewById(R.id.defaultModelNudgeFooterMessage)
        dismiss = findViewById(R.id.defaultModelNudgeFooterDismiss)
    }

    fun render(
        onSettingsClick: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        message.addClickableSpan(
            textSequence = SpannedString(context.getText(R.string.duckChatDefaultModelNudgeFooterMessage)),
            spans = listOf(
                SETTINGS_ANNOTATION to object : DuckDuckGoClickableSpan() {
                    override fun onClick(widget: View) = onSettingsClick()
                },
            ),
        )
        dismiss.setOnClickListener { onDismiss() }
    }

    private companion object {
        const val SETTINGS_ANNOTATION = "settings_link"
    }
}
