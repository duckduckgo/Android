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

package com.duckduckgo.app.youtubeshortcut.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.DialogInterface
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.duckduckgo.app.browser.databinding.BottomSheetYoutubeShortcutBinding
import com.duckduckgo.common.ui.view.dialog.applyRebrandBottomSheetSpacing
import com.duckduckgo.common.ui.view.getDimensionFromAttr
import com.duckduckgo.common.ui.view.toPx
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.duckduckgo.mobile.android.R as CommonR
import com.google.android.material.R as MaterialR

@SuppressLint("NoBottomSheetDialog")
class YouTubeShortcutBottomSheetDialog(
    context: Context,
    private val onAddShortcutClicked: () -> Unit,
) : BottomSheetDialog(
    context,
    CommonR.style.Widget_DuckDuckGo_BottomSheetDialog_EdgeToEdge,
) {

    private val binding: BottomSheetYoutubeShortcutBinding =
        BottomSheetYoutubeShortcutBinding.inflate(LayoutInflater.from(context))

    init {
        binding.youTubeShortcutSheet.applyRebrandBottomSheetSpacing(
            header = binding.sheetIllustration,
            title = binding.youTubeShortcutTitle,
            messages = listOf(binding.youTubeShortcutDescription),
            buttons = binding.youTubeShortcutAddButton,
            secondary = listOf(binding.youTubeShortcutNoThanksButton),
            close = binding.youTubeShortcutCloseButton,
            content = binding.youTubeShortcutContent,
        )
        binding.youTubeShortcutContent.updatePadding(
            top = binding.youTubeShortcutContent.paddingTop - DRAG_HANDLE_OVERLAP_DP.toPx(context),
        )
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.youTubeShortcutScroll.updatePadding(bottom = systemBars.bottom)
            behavior.maxHeight = context.resources.displayMetrics.heightPixels - systemBars.top
            insets
        }
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        behavior.skipCollapsed = true

        setOnShowListener { setRoundCorners(it) }
        binding.youTubeShortcutAddButton.setOnClickListener {
            dismiss()
            onAddShortcutClicked()
        }
        binding.youTubeShortcutNoThanksButton.setOnClickListener { dismiss() }
        binding.youTubeShortcutCloseButton.setOnClickListener { dismiss() }
    }

    private fun setRoundCorners(dialogInterface: DialogInterface) {
        val bottomSheetDialog = dialogInterface as BottomSheetDialog
        val bottomSheet = bottomSheetDialog.findViewById<FrameLayout>(MaterialR.id.design_bottom_sheet)

        val shapeDrawable = MaterialShapeDrawable.createWithElevationOverlay(context)
        val radius = bottomSheetDialog.context.getDimensionFromAttr(CommonR.attr.daxSheetRadius, CommonR.dimen.dialogBorderRadius)
        shapeDrawable.shapeAppearanceModel = shapeDrawable.shapeAppearanceModel
            .toBuilder()
            .setTopLeftCorner(CornerFamily.ROUNDED, radius)
            .setTopRightCorner(CornerFamily.ROUNDED, radius)
            .build()
        bottomSheet?.background = shapeDrawable
    }

    companion object {
        private const val DRAG_HANDLE_OVERLAP_DP = 12
    }
}
