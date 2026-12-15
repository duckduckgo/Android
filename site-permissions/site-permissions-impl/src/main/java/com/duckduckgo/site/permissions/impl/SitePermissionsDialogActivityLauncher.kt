/*
 * Copyright (c) 2022 DuckDuckGo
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

package com.duckduckgo.site.permissions.impl

import android.Manifest
import android.app.Activity
import android.content.res.Configuration
import android.view.ViewGroup
import android.webkit.PermissionRequest
import androidx.activity.result.ActivityResultCaller
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.common.ui.view.button.ButtonType.PRIMARY
import com.duckduckgo.common.ui.view.button.ButtonType.SECONDARY
import com.duckduckgo.common.ui.view.dialog.StackedAlertDialogBuilder
import com.duckduckgo.common.ui.view.dialog.StackedButton
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.utils.extensions.launchApplicationInfoSettings
import com.duckduckgo.common.utils.extensions.toTldPlusOneOrSelf
import com.duckduckgo.common.utils.extensions.websiteFromGeoLocationsApiOrigin
import com.duckduckgo.common.utils.extractDomain
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.duckchat.api.DuckAiHostProvider
import com.duckduckgo.site.permissions.api.SitePermissionsDialogLauncher
import com.duckduckgo.site.permissions.api.SitePermissionsGrantedListener
import com.duckduckgo.site.permissions.api.SitePermissionsManager.LocationPermissionRequest
import com.duckduckgo.site.permissions.api.SitePermissionsManager.SitePermissions
import com.duckduckgo.site.permissions.impl.feature.DrmPolicyFeature
import com.duckduckgo.site.permissions.impl.feature.isCentralPolicyEnabled
import com.duckduckgo.site.permissions.store.sitepermissions.SitePermissionAskSettingType.ALLOW_ALWAYS
import com.duckduckgo.site.permissions.store.sitepermissions.SitePermissionAskSettingType.DENY_ALWAYS
import com.google.android.material.snackbar.BaseTransientBottomBar.BaseCallback
import com.google.android.material.snackbar.Snackbar
import dev.zacsweers.metro.ContributesBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import logcat.LogPriority.WARN
import logcat.logcat
import java.lang.IllegalStateException
import javax.inject.Inject
import com.duckduckgo.mobile.android.R as CommonR

private enum class PermissionTier(@StringRes val textId: Int) {
    ALLOW_WHILE_USING_SITE(R.string.sitePermissionsDialogAllowWhileUsingSiteButton),
    ALLOW_THIS_TIME(R.string.sitePermissionsDialogAllowThisTimeButton),
    NEVER_ALLOW(R.string.sitePermissionsDialogNeverAllowButton),
    DENY(R.string.sitePermissionsDialogDenyButton),
}

@ContributesBinding(FragmentScope::class)
class SitePermissionsDialogActivityLauncher @Inject constructor(
    private val systemPermissionsHelper: SystemPermissionsHelper,
    private val sitePermissionsRepository: SitePermissionsRepository,
    private val faviconManager: FaviconManager,
    private val pixel: Pixel,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val duckAiHostProvider: DuckAiHostProvider,
    private val browserMode: BrowserMode,
    private val drmPolicyFeature: DrmPolicyFeature,
    private val tabRepository: TabRepository,
) : SitePermissionsDialogLauncher {

    private lateinit var sitePermissionRequest: PermissionRequest
    private lateinit var activity: Activity
    private lateinit var permissionRequested: SitePermissionsRequestedType
    private var permissionPermanent: Boolean = false
    private lateinit var permissionsGrantedListener: SitePermissionsGrantedListener
    private lateinit var permissionsHandledByUser: List<String>
    private lateinit var permissionsHandledAutomatically: List<String>
    private var siteURL: String = ""
    private var tabId: String = ""
    private var isDuckAiAudioCapture: Boolean = false
    private var isThirdParty: Boolean = false

    override fun registerPermissionLauncher(caller: ActivityResultCaller) {
        systemPermissionsHelper.registerPermissionLaunchers(
            caller,
            this::onResultSystemPermissionRequest,
            this::onResultMultipleSystemPermissionsRequest,
        )
    }

    override fun askForSitePermission(
        activity: Activity,
        url: String,
        tabId: String,
        permissionsRequested: SitePermissions,
        request: PermissionRequest,
        permissionsGrantedListener: SitePermissionsGrantedListener,
    ) {
        logcat { "Permissions: permission askForSitePermission $permissionsRequested" }
        sitePermissionRequest = request
        siteURL = url
        this.tabId = tabId
        this.activity = activity
        this.permissionsGrantedListener = permissionsGrantedListener
        permissionsHandledByUser = permissionsRequested.userHandled
        permissionsHandledAutomatically = permissionsRequested.autoAccept
        isDuckAiAudioCapture = false
        isThirdParty = isThirdPartyOrigin(url)

        when {
            permissionsHandledByUser.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE) && permissionsHandledByUser.contains(
                PermissionRequest.RESOURCE_AUDIO_CAPTURE,
            ) -> {
                showSitePermissionsRationaleDialog(
                    R.string.sitePermissionsTieredMicAndCameraDialogTitle,
                    R.string.sitePermissionsTieredThirdPartyMicAndCameraDialogTitle,
                    CommonR.drawable.ic_video_24,
                    url,
                    SitePermissionsPixelValues.CAMERA_AND_MICROPHONE,
                    ::askForMicAndCameraPermissions,
                )
            }

            permissionsHandledByUser.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) -> {
                if (request.origin.host == duckAiHostProvider.getHost()) {
                    handleDuckAiAudioCapture()
                } else {
                    showSitePermissionsRationaleDialog(
                        R.string.sitePermissionsTieredMicDialogTitle,
                        R.string.sitePermissionsTieredThirdPartyMicDialogTitle,
                        CommonR.drawable.ic_microphone_24,
                        url,
                        SitePermissionsPixelValues.MICROPHONE,
                        ::askForMicPermissions,
                    )
                }
            }

            permissionsHandledByUser.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE) -> {
                showSitePermissionsRationaleDialog(
                    R.string.sitePermissionsTieredCameraDialogTitle,
                    R.string.sitePermissionsTieredThirdPartyCameraDialogTitle,
                    CommonR.drawable.ic_video_24,
                    url,
                    SitePermissionsPixelValues.CAMERA,
                    ::askForCameraPermissions,
                )
            }

            permissionsHandledByUser.contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID) -> {
                showSiteDrmPermissionsDialog(activity, url)
            }

            permissionsHandledByUser.contains(LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION) -> {
                showSiteLocationPermissionDialog(request as LocationPermissionRequest)
            }
        }
    }

    private fun showSiteLocationPermissionDialog(locationPermissionRequest: LocationPermissionRequest) {
        sendDialogImpressionPixel(SitePermissionsPixelValues.LOCATION)

        val domain = locationPermissionRequest.origin.websiteFromGeoLocationsApiOrigin()
        val isDdgSite = domain == "duckduckgo.com"

        val titleRes = when {
            isDdgSite -> R.string.sitePermissionsTieredDdgLocationDialogTitle
            isThirdParty -> R.string.sitePermissionsTieredThirdPartyLocationDialogTitle
            else -> R.string.sitePermissionsTieredLocationDialogTitle
        }
        showTieredSitePermissionsDialog(
            iconRes = CommonR.drawable.ic_location_24,
            title = String.format(activity.getString(titleRes), domain),
            messageRes = R.string.sitePermissionsTieredDdgLocationDialogSubtitle.takeIf { isDdgSite },
            pixelType = SitePermissionsPixelValues.LOCATION,
            faviconUrl = locationPermissionRequest.origin,
            onPermissionAllowed = ::askForLocationPermissions,
        )
    }

    private fun showSitePermissionsRationaleDialog(
        @StringRes titleRes: Int,
        @StringRes thirdPartyTitleRes: Int,
        @DrawableRes iconRes: Int,
        url: String,
        pixelType: String,
        onPermissionAllowed: (Boolean) -> Unit,
    ) {
        sendDialogImpressionPixel(pixelType)

        showTieredSitePermissionsDialog(
            iconRes = iconRes,
            title = String.format(
                activity.getString(if (isThirdParty) thirdPartyTitleRes else titleRes),
                url.websiteFromGeoLocationsApiOrigin(),
            ),
            messageRes = null,
            pixelType = pixelType,
            faviconUrl = null,
            onPermissionAllowed = onPermissionAllowed,
        )
    }

    private fun showTieredSitePermissionsDialog(
        @DrawableRes iconRes: Int,
        title: CharSequence,
        @StringRes messageRes: Int?,
        pixelType: String,
        faviconUrl: String?,
        onPermissionAllowed: (Boolean) -> Unit,
        onPermissionDenied: (Boolean) -> Unit = ::denyPermissions,
    ) {
        val tiers = when {
            browserMode == BrowserMode.FIRE && drmPolicyFeature.fireModeDenyButton().isEnabled() -> listOf(
                PermissionTier.ALLOW_THIS_TIME,
                PermissionTier.DENY,
            )
            isThirdParty -> listOf(PermissionTier.ALLOW_THIS_TIME, PermissionTier.NEVER_ALLOW)
            else -> listOf(PermissionTier.ALLOW_WHILE_USING_SITE, PermissionTier.ALLOW_THIS_TIME, PermissionTier.NEVER_ALLOW)
        }

        StackedAlertDialogBuilder(activity)
            .setRebrandUpdate(true)
            .setCancellable(true)
            .setHeaderImageResource(iconRes)
            .setTitle(title)
            .setMessage(messageRes?.let { activity.getText(it) } ?: "")
            .setStackedButtons(tiers.map { StackedButton(it.textId, SECONDARY) })
            .addEventListener(
                object : StackedAlertDialogBuilder.EventListener() {
                    override fun onButtonClicked(position: Int) {
                        when (tiers[position]) {
                            PermissionTier.ALLOW_WHILE_USING_SITE -> {
                                faviconUrl?.let { storeFavicon(it) }
                                sendPositiveDialogClickPixel(pixelType, rememberChoice = true)
                                onPermissionAllowed(true)
                            }

                            PermissionTier.ALLOW_THIS_TIME -> {
                                sendPositiveDialogClickPixel(pixelType, rememberChoice = false)
                                onPermissionAllowed(false)
                            }

                            PermissionTier.NEVER_ALLOW -> {
                                faviconUrl?.let { storeFavicon(it) }
                                sendNegativeDialogClickPixel(pixelType, rememberChoice = true)
                                onPermissionDenied(true)
                            }

                            PermissionTier.DENY -> denyOnce()
                        }
                    }

                    override fun onDialogCancelled() = denyOnce()

                    private fun denyOnce() {
                        sendNegativeDialogClickPixel(pixelType, rememberChoice = false)
                        onPermissionDenied(false)
                    }
                },
            )
            .show()
    }

    private fun showSiteDrmPermissionsDialog(
        activity: Activity,
        url: String,
    ) {
        val domain = url.extractDomain() ?: url

        // Session state and the block list are rules in the central policy, which has already decided PROMPT
        // by the time we get here. Re-checking them would be a second evaluator, and its outcome would not
        // appear in the policy decision or the auto-grant pixel.
        if (!drmPolicyFeature.isCentralPolicyEnabled()) {
            // Check if user allowed or denied per session
            val sessionSetting = sitePermissionsRepository.getDrmForSession(tabId, domain)
            if (sessionSetting != null) {
                if (sessionSetting) {
                    grantPermissions()
                } else {
                    denyPermissions()
                }
                return
            }

            // No session-based setting --> check if DRM blocked by config
            if (sitePermissionsRepository.isDrmBlockedForUrlByConfig(url)) {
                denyPermissions()
                return
            }
        }

        // No session-based setting and no config --> proceed to show dialog
        val title = url.websiteFromGeoLocationsApiOrigin()

        sendDialogImpressionPixel(SitePermissionsPixelValues.DRM)
        showTieredSitePermissionsDialog(
            iconRes = CommonR.drawable.ic_video_player_24,
            title = String.format(
                activity.getString(
                    if (isThirdParty) R.string.sitePermissionsTieredThirdPartyDrmDialogTitle else R.string.drmSitePermissionDialogTitle,
                ),
                title,
            ),
            messageRes = R.string.sitePermissionsTieredDrmDialogSubtitle,
            pixelType = SitePermissionsPixelValues.DRM,
            faviconUrl = url,
            onPermissionAllowed = { rememberChoice -> allowDrmPermissions(domain, rememberChoice) },
            onPermissionDenied = { rememberChoice -> denyDrmPermissions(domain, rememberChoice) },
        )
    }

    private fun allowDrmPermissions(
        domain: String,
        rememberChoice: Boolean,
    ) {
        if (browserMode != BrowserMode.FIRE) {
            if (rememberChoice) {
                sitePermissionsRepository.sitePermissionPermanentlySaved(siteURL, PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID, ALLOW_ALWAYS)
            } else {
                sitePermissionsRepository.saveDrmForSession(tabId, domain, true)
            }
        }
        grantPermissions()
    }

    private fun isThirdPartyOrigin(requestOrigin: String): Boolean {
        val pageDomain = tabRepository.retrieveSiteData(tabId).value?.url?.extractDomain() ?: return true
        val originDomain = requestOrigin.extractDomain() ?: return true

        return pageDomain.toTldPlusOneOrSelf() != originDomain.toTldPlusOneOrSelf()
    }

    private fun denyDrmPermissions(
        domain: String,
        rememberChoice: Boolean,
    ) {
        if (!rememberChoice && browserMode != BrowserMode.FIRE) {
            sitePermissionsRepository.saveDrmForSession(tabId, domain, false)
        }
        denyPermissions(rememberChoice)
    }

    private fun sendDialogImpressionPixel(type: String) {
        pixel.fire(
            SitePermissionsPixelName.PERMISSION_DIALOG_IMPRESSION,
            mapOf(SitePermissionsPixelParameters.PERMISSION_TYPE to type),
        )
    }

    private fun sendNegativeDialogClickPixel(
        type: String,
        rememberChoice: Boolean,
    ) {
        val selection = if (rememberChoice) {
            SitePermissionsPixelValues.DENY_ALWAYS
        } else {
            SitePermissionsPixelValues.DENY_ONCE
        }
        pixel.fire(
            SitePermissionsPixelName.PERMISSION_DIALOG_CLICK,
            mapOf(
                SitePermissionsPixelParameters.PERMISSION_TYPE to type,
                SitePermissionsPixelParameters.PERMISSION_SELECTION to selection,
            ),
        )
    }

    private fun sendPositiveDialogClickPixel(
        type: String,
        rememberChoice: Boolean,
    ) {
        val selection = if (rememberChoice) {
            SitePermissionsPixelValues.ALLOW_ALWAYS
        } else {
            SitePermissionsPixelValues.ALLOW_ONCE
        }
        pixel.fire(
            SitePermissionsPixelName.PERMISSION_DIALOG_CLICK,
            mapOf(
                SitePermissionsPixelParameters.PERMISSION_TYPE to type,
                SitePermissionsPixelParameters.PERMISSION_SELECTION to selection,
            ),
        )
    }

    private fun askForMicAndCameraPermissions(rememberChoice: Boolean) {
        permissionRequested = SitePermissionsRequestedType.CAMERA_AND_AUDIO
        permissionPermanent = rememberChoice
        when {
            systemPermissionsHelper.hasMicPermissionsGranted() && systemPermissionsHelper.hasCameraPermissionsGranted() -> {
                systemPermissionGranted()
            }

            systemPermissionsHelper.hasMicPermissionsGranted() -> {
                systemPermissionsHelper.requestPermission(Manifest.permission.CAMERA)
            }

            systemPermissionsHelper.hasCameraPermissionsGranted() -> {
                systemPermissionsHelper.requestMultiplePermissions(
                    arrayOf(
                        Manifest.permission.RECORD_AUDIO,
                        Manifest.permission.MODIFY_AUDIO_SETTINGS,
                    ),
                )
            }

            else -> {
                systemPermissionsHelper.requestMultiplePermissions(
                    arrayOf(
                        Manifest.permission.RECORD_AUDIO,
                        Manifest.permission.MODIFY_AUDIO_SETTINGS,
                        Manifest.permission.CAMERA,
                    ),
                )
            }
        }
    }

    private fun handleDuckAiAudioCapture() {
        // Grant mic access for this request only — never persist the site permission
        isDuckAiAudioCapture = true
        askForMicPermissions(rememberChoice = false)
    }

    private fun askForMicPermissions(rememberChoice: Boolean = false) {
        permissionRequested = SitePermissionsRequestedType.AUDIO
        permissionPermanent = rememberChoice
        if (systemPermissionsHelper.hasMicPermissionsGranted()) {
            systemPermissionGranted()
        } else {
            systemPermissionsHelper.requestMultiplePermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.MODIFY_AUDIO_SETTINGS))
        }
    }

    private fun askForCameraPermissions(rememberChoice: Boolean = false) {
        permissionRequested = SitePermissionsRequestedType.CAMERA
        permissionPermanent = rememberChoice
        if (systemPermissionsHelper.hasCameraPermissionsGranted()) {
            systemPermissionGranted()
        } else {
            systemPermissionsHelper.requestPermission(Manifest.permission.CAMERA)
        }
    }

    private fun askForLocationPermissions(rememberChoice: Boolean = false) {
        permissionRequested = SitePermissionsRequestedType.LOCATION
        permissionPermanent = rememberChoice
        if (systemPermissionsHelper.hasLocationPermissionsGranted()) {
            systemPermissionGranted()
        } else {
            systemPermissionsHelper.requestMultiplePermissions(
                // ACCESS_FINE_LOCATION is now considered optional, so ACCESS_COARSE_LOCATION should be first on the list,
                // because of how systemPermissionsHelper handles showing rationale dialog in case permissions are rejected.
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
            )
        }
    }

    private fun onResultSystemPermissionRequest(granted: Boolean) {
        when (granted) {
            true -> systemPermissionGranted()
            false -> systemPermissionDenied()
        }
    }

    private fun onResultMultipleSystemPermissionsRequest(grantedPermissions: Map<String, Boolean>) {
        if (grantedPermissions.values.contains(false)) {
            systemPermissionDenied()
        } else {
            systemPermissionGranted()
        }
    }

    private fun grantPermissions() {
        val permissions = permissionsHandledAutomatically.toTypedArray() + permissionsHandledByUser
        try {
            sitePermissionRequest.grant(permissions)
        } catch (e: IllegalStateException) {
            // IllegalStateException is thrown when grant() or deny() have been called already.
            logcat(WARN) { "IllegalStateException when calling grant() site permissions" }
        }
    }

    private fun systemPermissionGranted() {
        grantPermissions()

        // Fire mode grants the in-session WebView permission above so the page works, but must not
        // persist the grant into the shared site-permissions store.
        if (browserMode != BrowserMode.FIRE) {
            permissionsHandledByUser.forEach {
                logcat(WARN) { "Permissions: sitePermission $it granted for $siteURL rememberChoice $permissionPermanent" }
                if (permissionPermanent) {
                    sitePermissionsRepository.sitePermissionPermanentlySaved(siteURL, it, ALLOW_ALWAYS)
                } else {
                    sitePermissionsRepository.sitePermissionGranted(siteURL, tabId, it)
                }
            }
        }
        checkIfActionNeeded()
    }

    private fun checkIfActionNeeded() {
        when (siteURL.extractDomain().orEmpty()) {
            "whereby.com" -> permissionsGrantedListener.permissionsGrantedOnWhereby()
            else -> {
                // No action needed
            }
        }
    }

    private fun systemPermissionDenied() {
        when (systemPermissionsHelper.isPermissionsRejectedForever(activity)) {
            true -> showSystemPermissionsDeniedDialog()
            false -> showPermissionsDeniedSnackBar(permissionPermanent)
        }
    }

    private fun showPermissionsDeniedSnackBar(rememberChoice: Boolean = false) {
        val onPermissionAllowed: () -> Unit
        val message =
            when (permissionRequested) {
                SitePermissionsRequestedType.CAMERA -> {
                    onPermissionAllowed = {
                        askForCameraPermissions(rememberChoice)
                    }
                    R.string.sitePermissionsTieredCameraDeniedSnackBarMessage
                }

                SitePermissionsRequestedType.AUDIO -> {
                    onPermissionAllowed = {
                        askForMicPermissions(rememberChoice)
                    }
                    if (isDuckAiAudioCapture) {
                        R.string.duckAiMicPermissionDeniedSnackBarMessage
                    } else {
                        R.string.sitePermissionsTieredMicDeniedSnackBarMessage
                    }
                }

                SitePermissionsRequestedType.CAMERA_AND_AUDIO -> {
                    onPermissionAllowed = {
                        askForMicAndCameraPermissions(rememberChoice)
                    }
                    R.string.sitePermissionsTieredCameraAndMicDeniedSnackBarMessage
                }

                SitePermissionsRequestedType.LOCATION -> {
                    onPermissionAllowed = {
                        askForLocationPermissions(rememberChoice)
                    }
                    R.string.sitePermissionsTieredLocationDeniedSnackBarMessage
                }
            }

        val snackbar = Snackbar.make(activity.window.decorView.rootView, message, Snackbar.LENGTH_LONG)
        val snackbarView = snackbar.view
        if (activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            val layoutParams = snackbarView.layoutParams as ViewGroup.MarginLayoutParams
            layoutParams.setMargins(layoutParams.leftMargin, layoutParams.topMargin, layoutParams.rightMargin, 32.toPx())
            snackbarView.layoutParams = layoutParams
        }
        snackbar.apply {
            setAction(R.string.sitePermissionsDeniedSnackBarAction) { onPermissionAllowed() }
            addCallback(
                object : Snackbar.Callback() {
                    override fun onDismissed(
                        transientBottomBar: Snackbar?,
                        event: Int,
                    ) {
                        if (event == BaseCallback.DISMISS_EVENT_TIMEOUT) {
                            denyPermissions()
                        }
                    }
                },
            )
            show()
        }
    }

    private fun denyPermissions(rememberChoice: Boolean = false) {
        logcat(WARN) { "Permissions: sitePermission ${sitePermissionRequest.resources.asList()} denied for $siteURL rememberChoice $rememberChoice" }
        try {
            if (permissionsHandledAutomatically.isNotEmpty()) {
                sitePermissionRequest.grant(permissionsHandledAutomatically.toTypedArray())
            } else {
                sitePermissionRequest.deny()
            }

            // Only the permissions the dialog offered: a request can also carry auto-accepted ones.
            // Fire mode answers the request in-session but must not persist the choice.
            if (rememberChoice && browserMode != BrowserMode.FIRE) {
                permissionsHandledByUser.forEach { permission ->
                    sitePermissionsRepository.sitePermissionPermanentlySaved(
                        siteURL,
                        permission,
                        DENY_ALWAYS,
                    )
                }
            }
        } catch (e: IllegalStateException) {
            // IllegalStateException is thrown when grant() or deny() have been called already.
            logcat(WARN) { "IllegalStateException when calling grant() or deny() site permissions" }
        }
    }

    private fun showSystemPermissionsDeniedDialog() {
        // OS-level denial is not a site-level Never Allow, so no site choice is persisted here
        denyPermissions()

        val openAppSettings: () -> Unit = { activity.launchApplicationInfoSettings() }

        if (isDuckAiAudioCapture) {
            showChangePermissionsDialog(
                iconRes = CommonR.drawable.ic_microphone_24,
                titleRes = R.string.duckAiMicPermissionDeniedDialogTitle,
                contentRes = R.string.duckAiMicPermissionDeniedDialogContent,
                buttonRes = R.string.sitePermissionsDialogChangePermissionsButton,
                openAppSettings = openAppSettings,
            )
        } else {
            showChangePermissionsDialog(
                iconRes = when (permissionRequested) {
                    SitePermissionsRequestedType.CAMERA, SitePermissionsRequestedType.CAMERA_AND_AUDIO -> CommonR.drawable.ic_video_24
                    SitePermissionsRequestedType.AUDIO -> CommonR.drawable.ic_microphone_24
                    SitePermissionsRequestedType.LOCATION -> CommonR.drawable.ic_location_24
                },
                titleRes = when (permissionRequested) {
                    SitePermissionsRequestedType.CAMERA -> R.string.sitePermissionsTieredSystemDeniedCameraTitle
                    SitePermissionsRequestedType.AUDIO -> R.string.sitePermissionsTieredSystemDeniedMicTitle
                    SitePermissionsRequestedType.CAMERA_AND_AUDIO -> R.string.sitePermissionsTieredSystemDeniedCameraAndMicTitle
                    SitePermissionsRequestedType.LOCATION -> R.string.sitePermissionsTieredSystemDeniedLocationTitle
                },
                contentRes = when (permissionRequested) {
                    SitePermissionsRequestedType.CAMERA -> R.string.sitePermissionsTieredSystemDeniedCameraContent
                    SitePermissionsRequestedType.AUDIO -> R.string.sitePermissionsTieredSystemDeniedMicContent
                    SitePermissionsRequestedType.CAMERA_AND_AUDIO -> R.string.sitePermissionsTieredSystemDeniedCameraAndMicContent
                    SitePermissionsRequestedType.LOCATION -> R.string.sitePermissionsTieredSystemDeniedLocationContent
                },
                buttonRes = R.string.sitePermissionsDialogChangePermissionsButton,
                openAppSettings = openAppSettings,
            )
        }
    }

    private fun showChangePermissionsDialog(
        @DrawableRes iconRes: Int,
        @StringRes titleRes: Int,
        @StringRes contentRes: Int,
        @StringRes buttonRes: Int,
        openAppSettings: () -> Unit,
    ) {
        StackedAlertDialogBuilder(activity)
            .setRebrandUpdate(true)
            .setCancellable(true)
            .setHeaderImageResource(iconRes)
            .setTitle(titleRes)
            .setMessage(contentRes)
            .setStackedButtons(
                listOf(
                    StackedButton(buttonRes, PRIMARY, CommonR.drawable.ic_open_in_16),
                    StackedButton(R.string.systemPermissionsDeniedDialogNegativeButton, SECONDARY),
                ),
            )
            .addEventListener(
                object : StackedAlertDialogBuilder.EventListener() {
                    override fun onButtonClicked(position: Int) {
                        if (position == CHANGE_PERMISSIONS_BUTTON) {
                            openAppSettings()
                        }
                    }
                },
            )
            .show()
    }

    private fun storeFavicon(url: String) {
        // Fire mode must not persist a site favicon: it is a domain-keyed file kept outside the WebView
        // profile the burn clears, so it would be a cross-session trace of a visited site. The favicon
        // only ever backs a saved permission, which Fire mode never writes, so it is safe to skip here.
        if (browserMode == BrowserMode.FIRE) return

        appCoroutineScope.launch {
            faviconManager.persistCachedFavicon(tabId, url)
        }
    }

    companion object {
        private const val CHANGE_PERMISSIONS_BUTTON = 0
    }
}

enum class SitePermissionsRequestedType {
    CAMERA,
    AUDIO,
    CAMERA_AND_AUDIO,
    LOCATION,
}
