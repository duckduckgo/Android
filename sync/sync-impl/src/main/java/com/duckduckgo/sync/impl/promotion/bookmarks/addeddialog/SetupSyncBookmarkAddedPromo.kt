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

package com.duckduckgo.sync.impl.promotion.bookmarks.addeddialog

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.duckduckgo.app.bookmarks.BookmarkAddedDialogPlugin
import com.duckduckgo.codegen.annotations.PriorityKey
import com.duckduckgo.di.scopes.ActivityScope
import dev.zacsweers.metro.ContributesIntoMap
import javax.inject.Inject

@ContributesIntoMap(scope = ActivityScope::class)
@PriorityKey(BookmarkAddedDialogPlugin.PRIORITY_KEY_SETUP_SYNC)
class SetupSyncBookmarkAddedPromo @Inject constructor(
    private val activity: AppCompatActivity,
    private val setUpPromotion: SyncBookmarkAddedSetUpPromotion,
    private val multiDevicePromotion: SyncBookmarkAddedMultiDevicePromotion,
) : BookmarkAddedDialogPlugin {

    override suspend fun getView(): View? {
        return when {
            setUpPromotion.canShowPromotion() -> SyncBookmarkAddedSetUpPromotionView(activity)
            multiDevicePromotion.canShowPromotion() -> SyncBookmarkAddedMultiDevicePromotionView(activity)
            else -> null
        }
    }
}
