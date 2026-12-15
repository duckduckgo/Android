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

package com.duckduckgo.di.android

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.Process
import android.os.SystemClock
import java.io.Serializable

/**
 * Starts an intent again once the process that was running it is gone.
 *
 * It runs in its own process so that it survives the death of the main one. Nested intents are dropped from the extras
 * because forwarding them trips the unsafe intent launch check.
 */
@SuppressLint("CustomSplashScreen") // relays an intent, it is not a splash screen
class RelaunchActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra(EXTRA_PID, -1)
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        val poll = object : Runnable {
            override fun run() {
                if (isRunning(pid) && SystemClock.uptimeMillis() < deadline) {
                    handler.postDelayed(this, POLL_MS)
                } else {
                    target()?.let { startActivity(it) }
                    finish()
                }
            }
        }
        poll.run()
    }

    private fun isRunning(pid: Int): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.runningAppProcesses.orEmpty().any { it.pid == pid }
    }

    private fun target(): Intent? {
        val component = intent.getStringExtra(EXTRA_COMPONENT)
        val action = intent.getStringExtra(EXTRA_ACTION)
        val data = intent.getStringExtra(EXTRA_DATA)
        if (component.isNullOrEmpty() && action == null && data == null) return null

        return Intent()
            .apply { if (component.isNullOrEmpty()) setPackage(packageName) else setClassName(packageName, component) }
            .setAction(action)
            .setData(data?.let(Uri::parse))
            .apply {
                intent.getBundleExtra(EXTRA_EXTRAS)?.let { putExtras(it.withoutNestedIntents()) }
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<ClipData>(EXTRA_CLIP_DATA)?.let { clipData = it }
            }
            .setFlags(intent.getIntExtra(EXTRA_FLAGS, 0) and GRANT_FLAGS.inv())
            .putExtra(EXTRA_RELAUNCHED, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    // Values are copied one by one into a new Bundle: a Bundle taken out of a received Intent keeps flags that
    // make StrictMode treat the Intent it is put into as an unsafe launch, even once the nested intents are removed.
    private fun Bundle.withoutNestedIntents(): Bundle {
        val copy = Bundle()
        runCatching {
            keySet().forEach { key ->
                @Suppress("DEPRECATION")
                when (val value = get(key)) {
                    is Intent, is PendingIntent, is IntentSender -> Unit
                    is Parcelable -> copy.putParcelable(key, value)
                    is Serializable -> copy.putSerializable(key, value)
                    is CharSequence -> copy.putCharSequence(key, value)
                }
            }
        }
        return copy
    }

    companion object {
        const val EXTRA_RELAUNCHED = "com.duckduckgo.di.android.RELAUNCHED"
        private const val EXTRA_PID = "pid"
        private const val EXTRA_COMPONENT = "component"
        private const val EXTRA_ACTION = "action"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_EXTRAS = "extras"
        private const val EXTRA_CLIP_DATA = "clipData"
        private const val EXTRA_FLAGS = "flags"
        private const val GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        private const val POLL_MS = 50L
        private const val TIMEOUT_MS = 3_000L

        fun intentFor(context: Context, source: Intent): Intent {
            return Intent(context, RelaunchActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_PID, Process.myPid())
                .putExtra(EXTRA_COMPONENT, source.component?.className)
                .putExtra(EXTRA_ACTION, source.action)
                .putExtra(EXTRA_DATA, source.dataString)
                .putExtra(EXTRA_EXTRAS, source.extras)
                .putExtra(EXTRA_CLIP_DATA, source.clipData)
                .putExtra(EXTRA_FLAGS, source.flags)
        }
    }
}
