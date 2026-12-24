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

package com.duckduckgo.browser.ui.tabs.card

import android.graphics.Rect
import android.view.LayoutInflater
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView.ViewHolder
import com.duckduckgo.browser.ui.databinding.ItemDuckAiTabGridBinding
import com.duckduckgo.browser.ui.databinding.ItemTabGridBinding
import com.duckduckgo.browser.ui.databinding.ItemTabListBinding
import com.duckduckgo.common.ui.view.toPx
import kotlinx.coroutines.Job

/**
 * The views of one tab card. [TabCardBinder] fills them in.
 *
 * @param tabPreview null on list cards.
 * @param url null on grid cards.
 */
class TabCardViewHolder(
    val type: TabCardType,
    val rootView: View,
    val favicon: ImageView,
    val title: TextView,
    val close: ImageView,
    val tabUnread: ImageView,
    val selectionIndicator: ImageView,
    val tabPreview: ImageView? = null,
    val url: TextView? = null,
) : ViewHolder(rootView) {

    private val loadJobs = mutableListOf<Job>()

    internal fun trackJob(job: Job) {
        loadJobs.removeAll { it.isCompleted }
        loadJobs.add(job)
    }

    internal fun cancelLoadJobs() {
        loadJobs.forEach { it.cancel() }
        loadJobs.clear()
    }

    companion object {
        private const val EXTRA_CLOSE_BUTTON_TOUCH_AREA = 6 // dp

        fun create(
            parent: ViewGroup,
            type: TabCardType,
        ): TabCardViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            val holder = when (type) {
                TabCardType.GRID -> with(ItemTabGridBinding.inflate(inflater, parent, false)) {
                    TabCardViewHolder(type, root, favicon, title, close, tabUnread, selectionIndicator, tabPreview = tabPreview)
                }
                TabCardType.DUCK_AI_GRID -> with(ItemDuckAiTabGridBinding.inflate(inflater, parent, false)) {
                    TabCardViewHolder(type, root, favicon, title, close, tabUnread, selectionIndicator, tabPreview = tabPreview)
                }
                TabCardType.LIST, TabCardType.DUCK_AI_LIST -> with(ItemTabListBinding.inflate(inflater, parent, false)) {
                    TabCardViewHolder(type, root, favicon, title, close, tabUnread, selectionIndicator, url = url)
                }
            }
            addExtraCloseButtonTouchArea(holder.close)
            return holder
        }

        private fun addExtraCloseButtonTouchArea(closeButton: ImageView) {
            val parent = closeButton.parent as View
            parent.post {
                val extraSpace = EXTRA_CLOSE_BUTTON_TOUCH_AREA.toPx()
                val touchableArea = Rect()
                closeButton.getHitRect(touchableArea)
                touchableArea.top -= extraSpace
                touchableArea.bottom += extraSpace
                touchableArea.left -= extraSpace
                touchableArea.right += extraSpace
                parent.touchDelegate = TouchDelegate(touchableArea, closeButton)
            }
        }
    }
}
