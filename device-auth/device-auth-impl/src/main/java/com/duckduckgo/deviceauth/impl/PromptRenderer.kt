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

package com.duckduckgo.deviceauth.impl

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.deviceauth.api.DeviceAuthenticator.VerifyText
import com.duckduckgo.deviceauth.impl.Prompt.Enroll
import com.duckduckgo.deviceauth.impl.Prompt.Verify
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import logcat.LogPriority.VERBOSE
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat

internal fun interface PromptBinder {
    /** Shows [prompts] in [activity] while [lifecycleOwner] is at least started, until the returned job is canceled. */
    fun bind(activity: FragmentActivity, prompts: StateFlow<Prompt?>, lifecycleOwner: LifecycleOwner): Job
}

internal class PromptRenderer(
    private val activity: FragmentActivity,
    private val appBuildConfig: AppBuildConfig,
) {
    fun bind(prompts: StateFlow<Prompt?>, lifecycleOwner: LifecycleOwner): Job = Binding(prompts, lifecycleOwner).start()

    private fun attachBiometricPrompt(onResult: (AuthResult) -> Unit): BiometricPrompt {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                logcat(WARN) { "onAuthenticationError ($errorCode) $errString" }
                onResult(biometricErrorResult(errorCode, errString))
            }

            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                logcat { "onAuthenticationSucceeded ${result.authenticationType}" }
                onResult(AuthResult.Success)
            }

            override fun onAuthenticationFailed() {
                logcat(VERBOSE) { "onAuthenticationFailed" }
            }
        }
        return BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
    }

    private fun promptInfo(text: VerifyText): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(text.title))
            .setSubtitle(activity.getString(text.message))

        // https://developer.android.com/reference/kotlin/androidx/biometric/BiometricPrompt.PromptInfo.Builder#setallowedauthenticators
        // BIOMETRIC_STRONG | DEVICE_CREDENTIAL is unsupported on API 28-29, and build() throws for an unsupported combination.
        if (appBuildConfig.supportsStrongBiometricOrDeviceCredential()) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        return builder.build()
    }

    @SuppressLint("InlinedApi")
    private fun launchAuthEnrollment() {
        when {
            appBuildConfig.manufacturer.equals("Xiaomi", ignoreCase = true) -> {
                // Issue on Xiaomi: https://stackoverflow.com/questions/68484485/intent-action-fingerprint-enroll-on-redmi-results-in-exception
                startSettingsActivity(Intent(Settings.ACTION_SETTINGS), fallbackToSettings = false)
            }

            appBuildConfig.sdkInt >= 30 -> {
                val intent = Intent(Settings.ACTION_BIOMETRIC_ENROLL)
                // TCL devices mishandle the default biometric flags and open nothing, reporting no hardware available.
                // A screen lock only needs a device credential, so ask for that alone.
                if (appBuildConfig.manufacturer.equals("TCL", ignoreCase = true)) {
                    intent.putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                }
                startSettingsActivity(intent, fallbackToSettings = true)
            }

            else -> {
                @Suppress("DEPRECATION")
                startSettingsActivity(Intent(Settings.ACTION_FINGERPRINT_ENROLL), fallbackToSettings = true)
            }
        }
    }

    private fun startSettingsActivity(intent: Intent, fallbackToSettings: Boolean) {
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            logcat(WARN) { "${e.asLog()}. Trying fallback? $fallbackToSettings" }
            if (fallbackToSettings) {
                startSettingsActivity(Intent(Settings.ACTION_SETTINGS), fallbackToSettings = false)
            }
        }
    }

    private inner class Binding(
        private val prompts: StateFlow<Prompt?>,
        private val lifecycleOwner: LifecycleOwner,
    ) {
        private var activePrompt: ShownPrompt? = null

        fun start(): Job = lifecycleOwner.lifecycleScope.launch {
            try {
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    prompts.collect { prompt ->
                        if (prompt == activePrompt?.prompt) return@collect
                        dismissActivePrompt()
                        activePrompt = when (prompt) {
                            is Verify -> showBiometricPrompt(prompt)
                            is Enroll -> showEnrollmentDialog(prompt)
                            null -> null
                        }
                    }
                }
            } finally {
                dismissActivePrompt()
            }
        }

        private fun showBiometricPrompt(prompt: Verify): ShownPrompt {
            val viewModel = ViewModelProvider(activity, BiometricSessionViewModel)[BiometricSessionViewModel::class.java]
            val onResult: (AuthResult) -> Unit = { result ->
                viewModel.runningPrompt = null
                prompt.answer {
                    when (result) {
                        AuthResult.Success -> onVerified()
                        AuthResult.UserCanceled -> onCanceled()
                        is AuthResult.Error -> onError(result.reason, result.message)
                    }
                }
            }

            // androidx keeps the system prompt alive across recreation and only needs a new callback. Cancelling it or
            // authenticating again would end the running session, and its ERROR_CANCELED would reach our new callback.
            val biometricPrompt = attachBiometricPrompt(onResult)
            if (viewModel.runningPrompt != prompt) {
                viewModel.runningPrompt = prompt
                biometricPrompt.authenticate(promptInfo(prompt.text))
            }
            prompt.onShown()
            return ShownPrompt(
                prompt = prompt,
                dismiss = { if (!activity.isChangingConfigurations) biometricPrompt.cancelAuthentication() },
            )
        }

        private fun showEnrollmentDialog(prompt: Enroll): ShownPrompt {
            val dialog = TextAlertDialogBuilder(activity)
                .setTitle(prompt.text.title)
                .setMessage(prompt.text.message)
                .setPositiveButton(prompt.text.cta)
                .addEventListener(
                    object : TextAlertDialogBuilder.EventListener() {
                        override fun onDialogShown() {
                            prompt.onShown()
                        }

                        override fun onPositiveButtonClicked() {
                            prompt.onSettingsRequested()
                            launchAuthEnrollment()
                        }

                        override fun onDialogDismissed() {
                            prompt.answer { onClosed() }
                        }
                    },
                )
                .setCancellable(true)
            dialog.show()
            return ShownPrompt(
                prompt = prompt,
                dismiss = dialog::dismiss,
            )
        }

        private fun dismissActivePrompt() {
            val dismiss = activePrompt?.dismiss
            activePrompt = null
            dismiss?.invoke()
        }

        private fun <P : Prompt> P.answer(block: P.() -> Unit) {
            if (activePrompt?.prompt == this) {
                activePrompt = null
                block()
            }
        }
    }

    private class ShownPrompt(
        val prompt: Prompt,
        val dismiss: () -> Unit,
    )
}

// androidx.biometric has no public way to check whether a prompt is showing. We could look up its fragment by tag, but the
// tag is an implementation detail, so we track the running prompt ourselves.
private class BiometricSessionViewModel : ViewModel() {
    var runningPrompt: Verify? = null

    companion object Factory : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = BiometricSessionViewModel() as T
    }
}
