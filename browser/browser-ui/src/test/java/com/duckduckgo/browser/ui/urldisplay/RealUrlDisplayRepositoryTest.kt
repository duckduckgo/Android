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

package com.duckduckgo.browser.ui.urldisplay

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

@OptIn(ExperimentalCoroutinesApi::class)
@SuppressLint("DenyListedApi")
@RunWith(AndroidJUnit4::class)
class RealUrlDisplayRepositoryTest {
    @get:Rule
    var coroutineRule = CoroutineTestRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // Literals on purpose. Existing installs have their values under these names, so a renamed constant must fail here.
    private val filename = "com.duckduckgo.app.settings_activity.settings"
    private val preferences = context.getSharedPreferences(filename, Context.MODE_PRIVATE)
    private val sharedPreferencesProvider = mock<SharedPreferencesProvider> {
        on { getSharedPreferences(filename) }.thenReturn(preferences)
    }
    private var fullUrlEnabled by StoredBoolean("KEY_IS_FULL_URL_ENABLED")
    private var migrated by StoredBoolean("URL_PREFERENCE_MIGRATED")
    private var setByUser by StoredBoolean("URL_PREFERENCE_SET_BY_USER")
    private val appBuildConfig = mock<AppBuildConfig>()
    private lateinit var testee: UrlDisplayRepository

    @Before
    fun setup() {
        preferences.edit(commit = true) { clear() }
        testee = RealUrlDisplayRepository(
            sharedPreferencesProvider = sharedPreferencesProvider,
            appBuildConfig = appBuildConfig,
            appCoroutineScope = coroutineRule.testScope,
        )
    }

    @Test
    fun `when an earlier app version saved the user's choice then it is kept`() = runTest {
        preferences.edit(commit = true) {
            putBoolean("KEY_IS_FULL_URL_ENABLED", false)
            putBoolean("URL_PREFERENCE_MIGRATED", true)
            putBoolean("URL_PREFERENCE_SET_BY_USER", true)
        }

        assertFalse(testee.isFullUrlEnabled())
        verifyNoInteractions(appBuildConfig)
    }

    @Test
    fun `when user manually set preference to true then return true and ignore everything else`() = runTest {
        // Given: User manually set preference to true
        setByUser = true
        fullUrlEnabled = true

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Return user's manual choice, ignore feature flag
        assertTrue(result)
        verifyNoInteractions(appBuildConfig)
    }

    @Test
    fun `when user manually set preference to false then return false and ignore everything else`() = runTest {
        // Given: User manually set preference to false
        setByUser = true
        fullUrlEnabled = false

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Return user's manual choice, ignore feature flag
        assertFalse(result)
        verifyNoInteractions(appBuildConfig)
    }

    @Test
    fun `when old app user with preference and not migrated then migrate to manual`() = runTest {
        // Given: Old app user who manually set shorter URL (before migration flag existed)
        setByUser = false
        migrated = false
        fullUrlEnabled = false

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Migrates to manual preference
        assertFalse(result)
        assertEquals(true, setByUser)
        assertEquals(true, migrated)
    }

    @Test
    fun `when old app user with full url preference and not migrated then migrate to manual`() = runTest {
        // Given: Old app user who manually set full URL (before migration flag existed)
        setByUser = false
        migrated = false
        fullUrlEnabled = true

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Migrates to manual preference
        assertTrue(result)
        assertEquals(true, setByUser)
        assertEquals(true, migrated)
    }

    @Test
    fun `when old app user migrated then rollback does not affect them`() = runTest {
        // Given: Old app user who was migrated to manual (chose shorter URL)
        setByUser = true
        fullUrlEnabled = false

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Manual preference wins over rollback
        assertFalse(result)
    }

    @Test
    fun `when preference exists and already migrated then skip migration`() = runTest {
        // Given: User has preference and already migrated
        setByUser = false
        migrated = true
        fullUrlEnabled = false

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Skip migration, use stored value
        assertFalse(result)
        assertEquals(false, setByUser)
    }

    @Test
    fun `when new user with auto-assigned preference then not migrated to manual`() = runTest {
        // Given: New user (fresh install), feature enabled, no preference
        setByUser = false
        whenever(appBuildConfig.isNewInstall()).thenReturn(true)

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Auto-assigned, NOT manual
        assertFalse(result)
        assertEquals(true, migrated)
        assertEquals(false, setByUser)
    }

    @Test
    fun `when auto assigned preference exists and feature enabled then return stored value`() = runTest {
        // Given: Auto-assigned preference (not manual), feature enabled
        setByUser = false
        migrated = true
        fullUrlEnabled = false

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Return stored auto-assigned value
        assertFalse(result)
        assertEquals(false, fullUrlEnabled)
        assertEquals(false, setByUser)
    }

    @Test
    fun `when existing user and feature enabled then set and return true`() = runTest {
        // Given: Existing user (app update), feature enabled, no preference
        setByUser = false
        whenever(appBuildConfig.isNewInstall()).thenReturn(false)

        // When
        val result = testee.isFullUrlEnabled()

        // Then: Existing user gets full URL (preserve legacy)
        assertTrue(result)
        assertEquals(true, fullUrlEnabled)
        assertEquals(true, migrated) // Auto-assigned, mark migrated
        assertEquals(false, setByUser)
    }

    @Test
    fun `when new user and feature enabled then set and return false`() = runTest {
        // Given: New user (fresh install), feature enabled, no preference
        setByUser = false
        whenever(appBuildConfig.isNewInstall()).thenReturn(true)

        // When
        val result = testee.isFullUrlEnabled()

        // Then: New user gets shorter URL
        assertFalse(result)
        assertEquals(false, fullUrlEnabled)
        assertEquals(true, migrated) // Auto-assigned, mark migrated
        assertEquals(false, setByUser)
    }

    @Test
    fun `when set full url enabled to true then set manual flag and persist`() = runTest {
        // When
        testee.setFullUrlEnabled(true)

        // Then: All flags set
        assertEquals(true, setByUser)
        assertEquals(true, migrated)
        assertEquals(true, fullUrlEnabled)
    }

    @Test
    fun `when set full url enabled to false then set manual flag and persist`() = runTest {
        // When
        testee.setFullUrlEnabled(false)

        // Then: All flags set
        assertEquals(true, setByUser)
        assertEquals(true, migrated)
        assertEquals(false, fullUrlEnabled)
    }

    @Test
    fun `when flow collected first time then emit value from suspend function`() = runTest {
        // Given: User has manual preference
        setByUser = true
        fullUrlEnabled = true

        // When: Collect flow
        testee.isFullUrlEnabled.test {
            // Then: First emission from suspend function
            assertEquals(true, awaitItem())

            cancel()
        }
    }

    @Test
    fun `when flow collected and setter called then emit new value`() = runTest {
        // Given: Initial state - new user
        setByUser = false
        whenever(appBuildConfig.isNewInstall()).thenReturn(true)

        testee.isFullUrlEnabled.test {
            // First emission: new user gets false
            assertEquals(false, awaitItem())

            // When: User manually changes preference
            testee.setFullUrlEnabled(true)

            // Then: Flow emits new value
            assertEquals(true, awaitItem())

            cancel()
        }
    }

    @Test
    fun `when flow collected multiple times then each gets latest value`() = runTest {
        // Given: Initial state
        setByUser = true
        fullUrlEnabled = false

        // When: First collector
        testee.isFullUrlEnabled.test {
            assertEquals(false, awaitItem())

            // When: Change value
            testee.setFullUrlEnabled(true)

            assertEquals(true, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }

        // When: Second collector starts after change
        testee.isFullUrlEnabled.test {
            // Then: Gets cached latest value immediately
            assertEquals(true, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `when same value set multiple times then distinct until changed prevents reemission`() = runTest {
        // Given
        setByUser = true
        fullUrlEnabled = true

        testee.isFullUrlEnabled.test {
            // First emission
            assertEquals(true, awaitItem())

            // When: Set same value multiple times
            testee.setFullUrlEnabled(true)
            testee.setFullUrlEnabled(true)

            // Then: No new emissions (distinctUntilChanged filters them)
            expectNoEvents()

            cancel()
        }
    }

    @Test
    fun `when user manually changes from auto-assigned then manual flag locks preference`() = runTest {
        // Given: User starts with auto-assigned preference
        setByUser = false
        migrated = true
        fullUrlEnabled = false

        // Initial value is auto-assigned
        val initialResult = testee.isFullUrlEnabled()
        assertFalse(initialResult)

        // When: User manually changes it
        testee.setFullUrlEnabled(true)

        // Then: Manual flag is set
        assertEquals(true, setByUser)

        // And: Future calls honor manual preference even if feature flag changes
        val manualResult = testee.isFullUrlEnabled()
        assertTrue(manualResult)
    }

    private inner class StoredBoolean(private val key: String) : ReadWriteProperty<Any, Boolean?> {
        override fun getValue(
            thisRef: Any,
            property: KProperty<*>,
        ): Boolean? = if (preferences.contains(key)) preferences.getBoolean(key, false) else null

        override fun setValue(
            thisRef: Any,
            property: KProperty<*>,
            value: Boolean?,
        ) = preferences.edit(commit = true) { if (value == null) remove(key) else putBoolean(key, value) }
    }
}
