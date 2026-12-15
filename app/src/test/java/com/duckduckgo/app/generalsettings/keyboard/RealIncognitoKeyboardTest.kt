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

package com.duckduckgo.app.generalsettings.keyboard

import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class RealIncognitoKeyboardTest {

    private val preferences = InMemorySharedPreferences()
    private val sharedPreferencesProvider: SharedPreferencesProvider = mock {
        on { getSharedPreferences(any(), any(), any()) } doReturn preferences
    }
    private val appBuildConfig: AppBuildConfig = mock {
        on { manufacturer } doReturn "Google"
    }
    private val testee = RealIncognitoKeyboard(sharedPreferencesProvider, appBuildConfig)

    @Test
    fun whenSettingNeverChangedThenEnabledInRegularMode() {
        assertTrue(testee.isUserEnabled)
        assertTrue(testee.shouldRequestIncognitoKeyboard(BrowserMode.REGULAR))
    }

    @Test
    fun whenSettingTurnedOffThenDisabledInRegularMode() {
        testee.isUserEnabled = false

        assertFalse(testee.shouldRequestIncognitoKeyboard(BrowserMode.REGULAR))
    }

    @Test
    fun whenSettingTurnedBackOnThenEnabledInRegularMode() {
        testee.isUserEnabled = false
        testee.isUserEnabled = true

        assertTrue(testee.shouldRequestIncognitoKeyboard(BrowserMode.REGULAR))
    }

    @Test
    fun whenSettingChangedByAnotherInstanceThenNextCheckSeesIt() {
        assertTrue(testee.shouldRequestIncognitoKeyboard(BrowserMode.REGULAR))

        RealIncognitoKeyboard(sharedPreferencesProvider, appBuildConfig).isUserEnabled = false

        assertFalse(testee.shouldRequestIncognitoKeyboard(BrowserMode.REGULAR))
    }

    @Test
    fun whenSettingReadThenStoreIsSharedAcrossProcesses() {
        testee.shouldRequestIncognitoKeyboard(BrowserMode.REGULAR)

        verify(sharedPreferencesProvider).getSharedPreferences(any(), eq(true), any())
    }

    @Test
    fun whenSettingTurnedOffThenStillEnabledInFireMode() {
        testee.isUserEnabled = false

        assertTrue(testee.shouldRequestIncognitoKeyboard(BrowserMode.FIRE))
    }

    @Test
    fun whenSettingOnThenEnabledInFireMode() {
        assertTrue(testee.shouldRequestIncognitoKeyboard(BrowserMode.FIRE))
    }

    @Test
    fun whenNotSamsungThenSettingAvailable() {
        assertTrue(testee.isSettingAvailable)
    }

    @Test
    fun whenSamsungThenSettingUnavailable() {
        for (manufacturer in listOf("samsung", "Samsung", "SAMSUNG")) {
            whenever(appBuildConfig.manufacturer).thenReturn(manufacturer)

            assertFalse(manufacturer, testee.isSettingAvailable)
        }
    }

    @Test
    fun whenSamsungAndStoredSettingOffThenEnabledInRegularMode() {
        testee.isUserEnabled = false
        whenever(appBuildConfig.manufacturer).thenReturn("samsung")

        assertTrue(testee.shouldRequestIncognitoKeyboard(BrowserMode.REGULAR))
    }
}
