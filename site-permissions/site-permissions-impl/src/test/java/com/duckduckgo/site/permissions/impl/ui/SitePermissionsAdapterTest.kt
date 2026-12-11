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

package com.duckduckgo.site.permissions.impl.ui

import com.duckduckgo.site.permissions.impl.R
import com.duckduckgo.site.permissions.impl.ui.SitePermissionListItem.SiteAllowedItem
import com.duckduckgo.site.permissions.impl.ui.SitePermissionListItem.SitePermissionSetting
import com.duckduckgo.site.permissions.impl.ui.SitePermissionListItem.SitePermissionsHeader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SitePermissionsAdapterTest {

    @Test
    fun whenSitesExistThenSitePermissionsAndManageSitesSectionsShown() {
        val items = build(sites = listOf("example.com"))

        assertEquals(
            listOf(
                SitePermissionsHeader(R.string.settingsSitePermissions),
                SitePermissionSetting(R.string.sitePermissionsSettingsLocation, true),
                SitePermissionSetting(R.string.sitePermissionsSettingsCamera, false),
                SitePermissionSetting(R.string.sitePermissionsSettingsMicrophone, true),
                SitePermissionSetting(R.string.sitePermissionsSettingsDRM, false),
                SitePermissionsHeader(R.string.sitePermissionsSettingsAllowedSitesTitle),
                SiteAllowedItem("example.com"),
            ),
            items,
        )
    }

    @Test
    fun whenNoSitesExistThenManageSitesSectionHidden() {
        val items = build(sites = emptyList())

        assertEquals(5, items.size)
        assertTrue(items.none { it == SitePermissionsHeader(R.string.sitePermissionsSettingsAllowedSitesTitle) })
    }

    private fun build(sites: List<String>) = buildSitePermissionItems(
        sites = sites,
        isLocationEnabled = true,
        isCameraEnabled = false,
        isMicEnabled = true,
        isDrmEnabled = false,
    )
}
