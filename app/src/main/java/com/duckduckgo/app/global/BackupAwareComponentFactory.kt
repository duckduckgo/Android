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
import android.app.Service
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Build
import androidx.core.app.AppComponentFactory

class BackupAwareComponentFactory : AppComponentFactory() {

    override fun instantiateActivityCompat(cl: ClassLoader, className: String, intent: Intent?): Activity {
        startIfNeeded()
        return super.instantiateActivityCompat(cl, className, intent)
    }

    override fun instantiateServiceCompat(cl: ClassLoader, className: String, intent: Intent?): Service {
        // WorkManager creates its workers independently of AndroidInjection.
        val service = super.instantiateServiceCompat(cl, className, intent)
        if (service is JobService) startIfNeeded()
        return service
    }

    override fun instantiateReceiverCompat(cl: ClassLoader, className: String, intent: Intent?): BroadcastReceiver {
        // AppUpdateReceiver relies on process startup to restart VPN monitoring after an update.
        if (intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) startIfNeeded()
        return super.instantiateReceiverCompat(cl, className, intent)
    }

    internal companion object {
        // Android can replace the factory within a process. Application and component creation run on the main thread.
        private var pendingStartup: (() -> Unit)? = null

        fun startWhenNeeded(start: () -> Unit) {
            // A restore can start Room services and WorkManager's boot receiver before Android replaces the databases.
            if (Build.VERSION.SDK_INT >= 36) {
                pendingStartup = start
            } else {
                start()
            }
        }

        fun startIfNeeded() {
            val start = pendingStartup ?: return
            pendingStartup = null
            start()
        }
    }
}
