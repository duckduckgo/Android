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

package com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.View
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.autofill.api.AutofillImportLaunchSource
import com.duckduckgo.autofill.api.ImportPasswords
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsParams
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsRequest
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsResult
import com.duckduckgo.autofill.api.ImportPasswords.ImportPasswordsStatus
import com.duckduckgo.autofill.api.promotion.PasswordsImportScreenPromotionPlugin
import com.duckduckgo.autofill.impl.R
import com.duckduckgo.autofill.impl.importing.CredentialImporter
import com.duckduckgo.autofill.impl.importing.CredentialImporter.ImportResult
import com.duckduckgo.autofill.impl.importing.credentialtransfer.CredentialExchangePasswordImporter
import com.duckduckgo.autofill.impl.time.TimeProvider
import com.duckduckgo.autofill.impl.ui.credential.management.MAX_AUTH_SUPPRESSION
import com.duckduckgo.autofill.impl.ui.credential.management.SuppressesAuthDuringTrips
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.ImportPasswordsPixelSender
import com.duckduckgo.autofill.impl.ui.credential.management.importpassword.google.ImportFromGooglePasswordsDialog.ImportPasswordsDialog
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.ui.store.AppBrandDesignUpdateToggles
import com.duckduckgo.common.utils.FragmentViewModelFactory
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.common.utils.plugins.view_model.FragmentViewModelFactoryPluginPoint
import com.duckduckgo.common.utils.plugins.view_model.ViewModelFactoryPlugin
import com.duckduckgo.di.android.AndroidInjector
import com.duckduckgo.di.android.HasInjector
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import kotlin.time.Duration
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class ImportFromGooglePasswordsDialogRecreationTest {

    @get:Rule
    val coroutineTestRule: CoroutineTestRule = CoroutineTestRule()

    private val credentialImporter: CredentialImporter = mock()
    private val credentialExchangePasswordImporter: CredentialExchangePasswordImporter = mock()
    private val dialogPixelSender: ImportPasswordsPixelSender = mock()

    private val viewModel by lazy {
        ImportFromGooglePasswordsDialogViewModel(
            credentialImporter = credentialImporter,
            dispatchers = coroutineTestRule.testDispatcherProvider,
            importPasswordsPixelSender = mock(),
            autofillStore = mock(),
            promptExposureReporter = mock(),
            credentialExchangePasswordImporter = credentialExchangePasswordImporter,
            appBrandDesignUpdateToggles = FakeFeatureToggleFactory.create(AppBrandDesignUpdateToggles::class.java),
            importScreenPromotionPlugins = object : PluginPoint<PasswordsImportScreenPromotionPlugin> {
                override fun getPlugins() = promoPlugins
            },
            timeProvider = object : TimeProvider {
                override fun currentTimeMillis(): Long = 0
            },
        )
    }

    private var promoPlugins = emptyList<PasswordsImportScreenPromotionPlugin>()

    private lateinit var controller: ActivityController<ImportDialogHostActivity>

    @Before
    fun setup() = runTest {
        whenever(credentialImporter.getImportStatus()).thenReturn(emptyFlow())
        whenever(credentialExchangePasswordImporter.isSupported()).thenReturn(false)
        DialogInjector.inject = { dialog ->
            dialog.importPasswordsPixelSender = dialogPixelSender
            dialog.faviconManager = mock()
            dialog.importPasswords = FakeImportPasswords()
            dialog.viewModelFactory = FragmentViewModelFactory(
                FragmentViewModelFactoryPluginPoint(
                    setOf(
                        object : ViewModelFactoryPlugin {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel?> create(modelClass: Class<T>): T? = viewModel as T
                        },
                    ),
                ),
            )
        }
        controller = Robolectric.buildActivity(ImportDialogHostActivity::class.java).setup()
    }

    @After
    fun tearDown() {
        DialogInjector.inject = {}
    }

    @Test
    fun whenHostRecreatedThenDialogStaysWithItsState() {
        showDialog()

        val dialog = recreate().findDialog()

        assertTrue(dialog.requireDialog().isShowing)
        assertTrue(dialog.requireView().findViewById<View>(R.id.preImport).isShown)
    }

    @Test
    fun whenImportResultArrivesAfterHostRecreatedThenImportFinishesAndIsReportedToRecreatedHost() {
        whenever(credentialImporter.getImportStatus()).thenReturn(
            flowOf(ImportResult.Finished(savedCredentials = 3, numberSkipped = 0, source = AutofillImportLaunchSource.AutofillSettings)),
        )
        val events = mutableListOf<String>()
        val activity = controller.get()
        activity.listenForImports(events)
        showDialog()
        activity.findDialog().requireView().findViewById<View>(R.id.preImportButton).performClick()
        val requestCode = shadowOf(activity).nextStartedActivityForResult.requestCode

        val recreated = recreate()
        recreated.listenForImports(events)
        shadowOf(recreated).callOnActivityResult(requestCode, Activity.RESULT_OK, Intent())
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf("started", "finished"), events)
        assertTrue(recreated.findDialog().requireView().findViewById<View>(R.id.importSuccess).isShown)
    }

    @Test
    fun whenImportTappedAfterHostRecreatedThenImportLaunched() {
        showDialog()
        val recreated = recreate()

        recreated.findDialog().requireView().findViewById<View>(R.id.preImportButton).performClick()

        assertEquals(IMPORT_ACTION, shadowOf(recreated).nextStartedActivityForResult.intent.action)
    }

    @Test
    fun whenHostRecreatedThenDialogDoesNotReportItsResult() {
        val results = mutableListOf<Bundle>()
        controller.get().supportFragmentManager.setFragmentResultListener(ImportPasswordsDialog.resultKey(TAB_ID), AlwaysResumed()) { _, result ->
            results += result
        }
        showDialog(tabId = TAB_ID)

        recreate()

        assertTrue(results.isEmpty())
    }

    @Test
    fun whenHostRecreatedAfterWebImportTappedThenClosingDialogIsNotReportedAsCancellation() {
        showDialog()
        controller.get().findDialog().requireView().findViewById<View>(R.id.preImportButton).performClick()

        val recreated = recreate()
        recreated.findDialog().requireDialog().cancel()
        shadowOf(Looper.getMainLooper()).idle()

        verify(dialogPixelSender, never()).onUserCancelledImportPasswordsDialog(any())
    }

    @Test
    fun whenCardStartsTripAfterHostRecreatedThenRecreatedHostSuppressesAuthDuringIt() = runTest {
        whenever(credentialImporter.getImportStatus()).thenReturn(
            flowOf(ImportResult.Finished(savedCredentials = 3, numberSkipped = 0, source = AutofillImportLaunchSource.AutofillSettings)),
        )
        val card = CardPromo()
        promoPlugins = listOf(card)
        showDialog()
        controller.get().findDialog().requireView().findViewById<View>(R.id.preImportButton).performClick()
        val requestCode = shadowOf(controller.get()).nextStartedActivityForResult.requestCode
        val recreated = recreate()
        shadowOf(recreated).callOnActivityResult(requestCode, Activity.RESULT_OK, Intent())
        shadowOf(Looper.getMainLooper()).idle()

        var tripRan = false
        card.callback!!.withSuppressedAuth { tripRan = true }

        assertTrue(tripRan)
        assertEquals(listOf(MAX_AUTH_SUPPRESSION), recreated.trips)
    }

    private fun showDialog(tabId: String? = null) {
        ImportFromGooglePasswordsDialog.instance(AutofillImportLaunchSource.AutofillSettings, tabId = tabId)
            .showNow(controller.get().supportFragmentManager, TAG)
    }

    private fun recreate(): ImportDialogHostActivity {
        controller.recreate()
        shadowOf(Looper.getMainLooper()).idle()
        return controller.get()
    }

    private fun FragmentActivity.findDialog() = supportFragmentManager.findFragmentByTag(TAG) as ImportFromGooglePasswordsDialog

    private fun FragmentActivity.listenForImports(events: MutableList<String>) {
        ImportFromGooglePasswordsDialog.listenForImports(
            fragmentManager = supportFragmentManager,
            owner = this,
            onImportStarted = { events += "started" },
            onImportFinished = { events += "finished" },
        )
    }

    private class AlwaysResumed : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    private class CardPromo : PasswordsImportScreenPromotionPlugin {
        var callback: PasswordsImportScreenPromotionPlugin.Callback? = null

        override suspend fun isEligible(data: PasswordsImportScreenPromotionPlugin.ImportResult) = true

        override fun createView(context: Context, callback: PasswordsImportScreenPromotionPlugin.Callback): View {
            this.callback = callback
            return View(context)
        }
    }

    private class FakeImportPasswords : ImportPasswords {
        override suspend fun isSupported() = true

        override fun importContract() = object : ActivityResultContract<ImportPasswordsRequest, ImportPasswordsResult>() {
            override fun createIntent(context: Context, input: ImportPasswordsRequest) = Intent(IMPORT_ACTION)

            override fun parseResult(resultCode: Int, intent: Intent?) =
                if (resultCode == Activity.RESULT_OK) ImportPasswordsResult.Success else ImportPasswordsResult.UserCancelled
        }

        override suspend fun launchImport(params: ImportPasswordsParams, launcher: ActivityResultLauncher<ImportPasswordsRequest>) {
            launcher.launch(object : ImportPasswordsRequest {
                override val params = params
            })
        }

        override fun importStatus(): Flow<ImportPasswordsStatus> = emptyFlow()
    }

    private companion object {
        const val TAG = "import"
        const val TAB_ID = "tab"
        const val IMPORT_ACTION = "import"
    }
}

class ImportDialogHostActivity : FragmentActivity(), HasInjector, SuppressesAuthDuringTrips {
    val trips = mutableListOf<Duration>()

    override suspend fun withSuppressedAuth(maxDuration: Duration, block: suspend () -> Unit) {
        trips += maxDuration
        block()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(CommonR.style.Theme_DuckDuckGo_Light)
        super.onCreate(savedInstanceState)
    }

    override fun injectorFactoryFor(key: Class<*>): AndroidInjector.Factory<*, *> = DialogInjector
}

object DialogInjector : AndroidInjector.Factory<ImportFromGooglePasswordsDialog, DialogInjector.Injector> {
    var inject: (ImportFromGooglePasswordsDialog) -> Unit = {}

    override fun create(instance: ImportFromGooglePasswordsDialog) = Injector()

    class Injector : AndroidInjector<ImportFromGooglePasswordsDialog> {
        override fun inject(instance: ImportFromGooglePasswordsDialog) = DialogInjector.inject(instance)
    }
}
