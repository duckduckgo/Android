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

package com.duckduckgo.customtabs.impl.service

import android.app.Application
import android.content.Intent
import android.os.Binder
import android.support.customtabs.ICustomTabsCallback
import android.support.customtabs.ICustomTabsService
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class DuckDuckGoCustomTabServiceTest {

    @Test
    fun whenApplicationCannotInjectThenServiceIsStillCreated() {
        val controller = Robolectric.buildService(DuckDuckGoCustomTabService::class.java).create()

        assertNotNull(controller.get())
    }

    @Test
    fun whenApplicationCannotInjectThenNewSessionIsRejected() {
        val service = Robolectric.buildService(DuckDuckGoCustomTabService::class.java).create().get()
        val binder = ICustomTabsService.Stub.asInterface(service.onBind(Intent()))
        val callback = mock<ICustomTabsCallback>()
        whenever(callback.asBinder()).thenReturn(Binder())

        assertFalse(binder.newSession(callback))
    }
}
