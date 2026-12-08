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

package com.duckduckgo.sync.impl.promotion.bookmarks

import android.content.Context
import android.view.View
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.savedsites.api.promotion.BookmarksScreenPromotionPlugin
import dev.zacsweers.metro.ContributesIntoSet
import javax.inject.Inject

@ContributesIntoSet(scope = AppScope::class)
class SyncBookmarksPromotion @Inject constructor(
    private val setUpPromotion: SyncBookmarksSetUpPromotion,
) : BookmarksScreenPromotionPlugin {

    override suspend fun getView(context: Context, numberSavedBookmarks: Int): View? {
        return if (setUpPromotion.canShowPromotion(numberSavedBookmarks)) SyncBookmarksSetUpPromotionView(context) else null
    }
}
