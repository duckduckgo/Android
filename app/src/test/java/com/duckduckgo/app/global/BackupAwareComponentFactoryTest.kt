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

package com.duckduckgo.app.global

import android.app.Activity
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.browser.shortcut.ShortcutReceiver
import com.duckduckgo.app.notification.NotificationHandlerService
import com.duckduckgo.di.android.AndroidInjector
import com.duckduckgo.mobile.android.vpn.appupdates.AppUpdateReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class BackupAwareComponentFactoryTest {
    private val loader = javaClass.classLoader!!
    private val factory = BackupAwareComponentFactory()
    private var starts = 0

    @Test
    fun whenAndroidCreatesRestoreComponentsThenObserversWaitUntilAnActivityStarts() {
        val intent = Intent(Intent.ACTION_BOOT_COMPLETED).setPackage("com.duckduckgo.app")
        factory.instantiateProvider(loader, FileProvider::class.java.name)
        BackupAwareComponentFactory.startWhenNeeded { starts++ }
        factory.instantiateProvider(loader, FileProvider::class.java.name)
        factory.instantiateReceiver(loader, "androidx.work.impl.background.systemalarm.RescheduleReceiver", intent)
        factory.instantiateService(loader, "androidx.room.MultiInstanceInvalidationService", null)
        assertEquals(0, starts)

        factory.instantiateActivity(loader, Activity::class.java.name, null)
        assertEquals(1, starts)
        BackupAwareComponentFactory().instantiateActivity(loader, Activity::class.java.name, null)
        assertEquals(1, starts)
    }

    @Test
    fun whenAServiceNeedsInjectionThenObserversStartOnceEvenIfAnObserverNeedsInjection() {
        val application = DuckDuckGoApplication()
        val injector = mock<AndroidInjector.Factory<*, *>>()
        application.injectorFactoryMap = mapOf(NotificationHandlerService::class to injector, ShortcutReceiver::class to injector)
        BackupAwareComponentFactory.startWhenNeeded {
            starts++
            application.injectorFactoryFor(ShortcutReceiver::class.java)
        }
        assertEquals(0, starts)
        assertSame(injector, application.injectorFactoryFor(NotificationHandlerService::class.java))
        assertEquals(1, starts)
    }

    @Test
    fun whenWorkManagerStartsAJobThenObserversStartWithoutAnActivity() {
        BackupAwareComponentFactory.startWhenNeeded { starts++ }
        factory.instantiateService(loader, "androidx.work.impl.background.systemjob.SystemJobService", null)
        assertEquals(1, starts)
    }

    @Test
    fun whenAndroidReplacesTheAppThenObserversStartWithoutInjection() {
        BackupAwareComponentFactory.startWhenNeeded { starts++ }
        factory.instantiateReceiver(loader, AppUpdateReceiver::class.java.name, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertEquals(1, starts)
    }

    @Test
    @Config(sdk = [28, 35])
    fun beforeAndroid16ThenObserversStartImmediately() {
        BackupAwareComponentFactory.startWhenNeeded { starts++ }
        assertEquals(1, starts)
    }
}
