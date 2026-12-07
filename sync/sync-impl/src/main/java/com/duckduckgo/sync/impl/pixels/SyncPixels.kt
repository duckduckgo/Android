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

package com.duckduckgo.sync.impl.pixels

import android.content.SharedPreferences
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelName
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin.PixelParameter
import com.duckduckgo.common.utils.plugins.pixel.PixelParamRemovalPlugin.PixelParameter.Companion.removeAtb
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.sync.api.engine.DeletableType
import com.duckduckgo.sync.api.engine.SyncFeatureType
import com.duckduckgo.sync.impl.API_CODE
import com.duckduckgo.sync.impl.AccountErrorCodes
import com.duckduckgo.sync.impl.DispatchOutcome
import com.duckduckgo.sync.impl.DispatchOutcome.AlreadyConnected
import com.duckduckgo.sync.impl.DispatchOutcome.Failed
import com.duckduckgo.sync.impl.DispatchOutcome.UpgradeRequired
import com.duckduckgo.sync.impl.Result.Error
import com.duckduckgo.sync.impl.SyncCodeType
import com.duckduckgo.sync.impl.exchange.ExchangeProtocolVersion
import com.duckduckgo.sync.impl.pixels.SyncPixelName.SYNC_DAILY
import com.duckduckgo.sync.impl.pixels.SyncPixelName.SYNC_DAILY_SUCCESS_RATE_PIXEL
import com.duckduckgo.sync.impl.pixels.SyncPixelName.SYNC_OBJECT_LIMIT_EXCEEDED_DAILY
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.CONNECTED_DEVICES_WHEN_DELETING
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_FEATURE_PROMOTION_SOURCE
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SCANNER_CAMERA_PERMISSION_AFTER_REQUESTING
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SCANNER_CAMERA_PERMISSION_BEFORE_REQUESTING
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_AUTHENTICATION_RESULT
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_AUTHENTICATION_SOURCE
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_CODE_TYPE
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_CODE_VERSION
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_FLOW_VERSION
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_LAUNCH_SOURCE
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_MY_KIND
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_MY_ROLE
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_PATH
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_PEER_KIND
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_REASON
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_SCREEN_TYPE
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_TIMEOUT_STAGE
import com.duckduckgo.sync.impl.pixels.SyncPixelParameters.SYNC_SETUP_UI_VERSION
import com.duckduckgo.sync.impl.pixels.SyncPixels.AnotherDevicePromptOption
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationResult
import com.duckduckgo.sync.impl.pixels.SyncPixels.AuthenticationSource
import com.duckduckgo.sync.impl.pixels.SyncPixels.CancellationReason
import com.duckduckgo.sync.impl.pixels.SyncPixels.CodeVersion
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_AI_CHAT
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_DEEP_LINK
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_DEVICE_TRANSFER_RESTORE
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_ONBOARDING_RESTORE
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_OTHER
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_AI_CHAT
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_BOOKMARKS
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_BOOKMARKS_IMPORT
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_BOOKMARKS_MULTI_DEVICE
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_BOOKMARK_ADDED_DIALOG
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_BOOKMARK_MULTI_DEVICE_ADDED_DIALOG
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_DEVICE_TRANSFER
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_PASSWORDS
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_PASSWORDS_IMPORT
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_PROMOTION_PASSWORDS_MULTI_DEVICE
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_SETTINGS_PAGE
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_TYPED_URL_DUCK_AI
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_TYPED_URL_DUCK_COM
import com.duckduckgo.sync.impl.pixels.SyncPixels.Companion.LAUNCH_SOURCE_UNKNOWN
import com.duckduckgo.sync.impl.pixels.SyncPixels.PeerKind
import com.duckduckgo.sync.impl.pixels.SyncPixels.ScreenType
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupFailureReason
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupPath
import com.duckduckgo.sync.impl.pixels.SyncPixels.SetupRole
import com.duckduckgo.sync.impl.pixels.SyncPixels.TimeoutStage
import com.duckduckgo.sync.impl.pixels.SyncPixels.TurnOffOption
import com.duckduckgo.sync.impl.stats.SyncStatsRepository
import com.duckduckgo.sync.store.SharedPrefsProvider
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

interface SyncPixels {

    /**
     * Fired once per day, for all users with sync enabled
     * Sent during the first sync of the day
     */
    fun fireDailyPixel()

    /**
     * Fired once per day, for all users with sync enabled
     * It carries the daily stats for errors and sync count
     */
    fun fireDailySuccessRatePixel()

    /**
     * Fired after a sync operation has found timestamp conflict
     */
    fun fireTimestampConflictPixel(feature: String)

    /**
     * Fired when adding new device to existing account
     */
    fun fireLoginPixel()

    /**
     * Fired when user sets up a sync account directly.
     * @param launchSource: the entry point that opened Sync.
     */
    fun fireSignupDirectPixel(launchSource: String)

    fun fireSyncAccountErrorPixel(
        result: Error,
        type: SyncAccountOperation,
    )

    fun fireDailySyncApiErrorPixel(
        feature: SyncFeatureType,
        apiError: Error,
    )

    /**
     * @param launchSource the entry point that opened Sync.
     */
    fun fireSyncSettingsShown(launchSource: String)
    fun fireBackupThisDeviceTapped()
    fun fireRecoverSyncDataTapped()
    fun fireRecoverSyncDataConfirmed()
    fun fireAskUserToSwitchAccount()
    fun fireUserAcceptedSwitchingAccount()
    fun fireUserCancelledSwitchingAccount()
    fun fireUserSwitchedAccount()
    fun fireUserSwitchedLogoutError()
    fun fireUserSwitchedLoginError()
    fun fireTimeoutOnDeepLinkSetup()
    fun fireScanCodeScreenShown(screenType: ScreenType)
    fun fireSyncBarcodeScreenShown(screenType: ScreenType)
    fun fireScannerCameraPermissionState(beforeRequesting: Boolean, afterRequesting: Boolean)
    fun fireSetupAuthenticationResult(result: AuthenticationResult, source: AuthenticationSource)
    fun fireSyncSetupFinishedSuccessfully(
        screenType: ScreenType,
        launchSource: String,
        path: SetupPath?,
        myRole: SetupRole?,
        peerKind: PeerKind?,
    )
    fun fireSyncSetupAbandoned(screenType: ScreenType, launchSource: String, reason: CancellationReason? = null)
    fun fireSyncSetupManualCodeScreenShown(screenType: ScreenType)
    fun fireSyncSetupCodePastedParseSuccess(screenType: ScreenType, codeVersion: CodeVersion, codeType: SyncCodeType? = null)
    fun fireSyncSetupCodePastedParseFailure(screenType: ScreenType, reason: SetupFailureReason? = null)
    fun fireSyncSetupCodeCopiedToClipboard(screenType: ScreenType)
    fun fireBarcodeScannerParseError(screenType: ScreenType, reason: SetupFailureReason? = null)
    fun fireBarcodeScannerParseSuccess(screenType: ScreenType, codeVersion: CodeVersion, codeType: SyncCodeType? = null)
    fun fireSyncAnotherDevicePromptShown()
    fun fireSyncAnotherDevicePromptOptionTapped(option: AnotherDevicePromptOption)
    fun fireTurnOffSheetShown()
    fun fireTurnOffOptionSelected(option: TurnOffOption)
    fun fireDeleteServerDataConfirmationShown()
    fun fireDeleteServerDataConfirmationConfirmed()
    fun fireDeleteServerDataConfirmationDismissed()

    /**
     * "Setup failed" — a v2 setup that started (code recognized) then failed with an error (not a
     * user cancellation). [screenType] identifies the originating screen and [launchSource] the entry point
     * that opened Sync.
     * [path]/[myRole]/[peerKind] are best-effort and omitted when unknown.
     * [timeoutStage] is only meaningful when [reason] is [SetupFailureReason.SESSION_TIMEOUT] and
     * identifies which phase of the flow was reached at the deadline.
     */
    fun fireSyncSetupFailed(
        screenType: ScreenType,
        launchSource: String,
        reason: SetupFailureReason,
        path: SetupPath? = null,
        myRole: SetupRole? = null,
        peerKind: PeerKind? = null,
        timeoutStage: TimeoutStage? = null,
    )

    fun fireSyncSetupJoinerSuccess(
        hostHasAccount: Boolean,
        hostKind: PeerKind,
        joinerHasAccount: Boolean,
        joinerKind: PeerKind,
        negotiatedVersion: ExchangeProtocolVersion,
    )

    fun fireSyncSetupJoinerFailure(
        hostHasAccount: Boolean,
        hostKind: PeerKind,
        joinerHasAccount: Boolean,
        joinerKind: PeerKind,
        negotiatedVersion: ExchangeProtocolVersion,
    )

    enum class ScreenType(val value: String) {
        SYNC_CONNECT("connect"),
        SYNC_EXCHANGE("exchange"),
    }

    /** Protocol version of the code that was scanned/pasted, per the "Code recognized" telemetry. */
    enum class CodeVersion(val value: String) {
        V1("v1"),
        V2("v2"),
    }

    /** Whether a successful setup was a recovery-code login or a device pairing. v2 only. */
    enum class SetupPath(val value: String) {
        RECOVERY("recovery"),
        PAIRING("pairing"),
    }

    /** This device's elected role in a v2 pairing. */
    enum class SetupRole(val value: String) {
        HOST("host"),
        JOINER("joiner"),
    }

    /** The peer device's credential kind in a v2 pairing. */
    enum class PeerKind(val value: String) {
        DDG("ddg"),
        THIRD_PARTY("3party"),
    }

    enum class SetupPeerOutcome(val value: String) {
        SUCCESS("success"),
        FAILURE("failure"),
        CANCELLED("cancelled"),
        UNKNOWN("unknown"),
    }

    enum class SetupMode(val value: String) {
        SINGLE_DEVICE("single_device"),
        MULTI_DEVICE("multi_device"),
        RECOVERY("recovery"),
    }

    enum class ConnectMethod(val value: String) {
        SHOW_CODE("show_code"),
        SCAN_CODE("scan_code"),
        PASTE_CODE("paste_code"),
        LINK("link"),
    }

    enum class SetupStep(val value: String) {
        STARTED("started"),
        CHOICE_SCREEN("choice_screen"),
        DEVICE_AUTH("device_auth"),
        PREPARING_CODE("preparing_code"),
        CODE_SCREEN("code_screen"),
        CODE_ENTRY("code_entry"),
        CODE_ACCEPTED_BY_OTHER_DEVICE("code_accepted_by_other_device"),
        CONFIRMATION_SCREEN("confirmation_screen"),
        WAITING_FOR_CONFIRMATION("waiting_for_confirmation"),
        SYNC_CONFIRMATION("sync_confirmation"),
        PREPARING_SYNC("preparing_sync"),
        HOST_AWAITING_JOINER("host_awaiting_joiner"),
        ACCOUNT_CREATED("account_created"),
        RESTORE_OFFER("restore_offer"),
        ERROR_SCREEN("error_screen"),
        RECOVERY_CODE_SHOWN("recovery_code_shown"),
        SUCCESS_SCREEN_SHOWN("success_screen_shown"),
    }

    enum class SetupCancellationReason(val value: String) {
        USER_CLOSED("user_closed"),
        DEVICE_AUTH_CANCELLED("device_auth_cancelled"),
        DEVICE_AUTH_UNAVAILABLE("device_auth_unavailable"),
        CODE_REJECTED("code_rejected"),
        SYNC_CONFIRMATION_DENIED("sync_confirmation_denied"),
        ACCOUNT_SWITCH_DECLINED("account_switch_declined"),
        ACCOUNT_SWITCH_BLOCKED("account_switch_blocked"),
        PEER_LEFT("peer_left"),
        ALREADY_PAIRED("already_paired"),
        ALREADY_UPGRADED("already_upgraded"),
        ALREADY_SIGNED_IN("already_signed_in"),
    }

    /**
     * Why a setup was cancelled, per the "Cancellation" telemetry. Based on the v2 protocol state at
     * the moment of cancellation: [SCANNING_CANCELLED] before the exchange engages a peer,
     * [CANCELLED_BEFORE_FINISHED] mid-exchange, [CONFIRMATION_DENIED] when this device denied the prompt.
     */
    enum class CancellationReason(val value: String) {
        SCANNING_CANCELLED("scanning_cancelled"),
        CONFIRMATION_DENIED("sync_confirmation_denied"),
        CANCELLED_BEFORE_FINISHED("cancelled_before_finished"),
    }

    enum class AnotherDevicePromptOption(val value: String) {
        THIS_DEVICE_ONLY("this_device_only"),
        WITH_ANOTHER_DEVICE("sync_another_device"),
    }

    enum class TurnOffOption(val value: String) {
        THIS_DEVICE("this_device"),
        ALL_DEVICES_AND_SERVER_DATA("all_devices_and_server_data"),
    }

    enum class SetupFailureReason(val value: String) {
        SESSION_TIMEOUT("session_timeout"),
        TRANSPORT_FAILURE("transport_failure"),
        UNRECOGNIZED_CODE("unrecognized_code"),
        NEEDS_UPGRADE("needs_upgrade"),
        INCOMPATIBLE_CODE("incompatible_code"),
        INVALID_CREDENTIALS("invalid_credentials"),
        ACCOUNT_CREATION_FAILED("account_creation_failed"),
        ACCOUNT_UPGRADE_FAILED("account_upgrade_failed"),
        ALREADY_UPGRADED("already_upgraded"),
        ALREADY_PAIRED("already_paired"),
        RECOVERY_CODE_PREPARATION_FAILED("recovery_code_preparation_failed"),
        RECOVERY_CODE_GENERATION_FAILED("recovery_code_generation_failed"),
        MISSING_3PARTY_CREDENTIAL("missing_3party_credential"),
        UNDECRYPTABLE_3PARTY_CREDENTIAL("undecryptable_3party_credential"),
        ACCOUNT_EXTEND_FAILED("account_extend_failed"),
        MISSING_3PARTY_KEY("missing_3party_key"),
        LOCAL_STORAGE_FAILED("local_storage_failed"),
        PEER_RECOVERY_CODE_UNAVAILABLE("peer_recovery_code_unavailable"),
        UNEXPECTED_SECOND_HELLO("unexpected_second_hello"),
        UNEXPECTED_EVENT("unexpected_event"),
        PAIRING_SESSION_NOT_READY("pairing_session_not_ready"),
        RELAY_CHANNEL_UNAVAILABLE("relay_channel_unavailable"),
        PROTOCOL_ERROR("protocol_error"),
        UNEXPECTED_FAILURE("unexpected_failure"),
        DEVICE_AUTH_ERROR("device_auth_error"),
    }

    enum class AuthenticationResult(val value: String) {
        SUCCEEDED("succeeded"),
        CANCELLED("cancelled"),
        FAILED("failed"),
        UNCONFIGURED("unconfigured"),
    }

    enum class AuthenticationSource(val value: String) {
        SETTINGS_NOT_SYNCED("settings_not_synced"),
        SETTINGS_SYNCED("settings_synced"),
        THIS_DEVICE("this_device"),
        RECOVER("recover"),
        DEEP_LINK("deep_link"),
        SESSION_RESTORE("session_restore"),
    }

    enum class TimeoutStage(val value: String) {
        WAITING_FOR_PEER_HELLO("waiting_for_peer_hello"),
        WAITING_FOR_PEER_STATUS("waiting_for_peer_status"),
        WAITING_FOR_CONFIRMATION("waiting_for_confirmation"),
        WAITING_FOR_RECOVERY_CODE("waiting_for_recovery_code"),
        LOGGING_IN("logging_in"),
    }
    fun fireSetupDeepLinkFlowStarted()
    fun fireSetupDeepLinkFlowSuccess()
    fun fireSetupDeepLinkFlowAbandoned()
    fun fireUserConfirmedToTurnOffSync()
    fun fireUserConfirmedToTurnOffSyncAndDelete(connectedDevices: Int)
    fun fireSetupSyncPromoBookmarkAddedDialogDismissed()
    fun fireSetupSyncPromoBookmarkAddedDialogConfirmed()
    fun fireSetupSyncPromoBookmarkAddedDialogShown()

    fun fireAiChatActive()
    fun fireAiChatsRescopeTokenError(error: Error)

    fun fireUnifiedDeviceListPixel(event: UnifiedDeviceListPixel)

    fun fireAutoRestoreSetupToggleShown()
    fun fireAutoRestoreSetupToggleOptedOut()
    fun fireAutoRestoreSettingsReadyShown(source: String)
    fun fireAutoRestoreSettingsRestoreTapped(source: String)
    fun fireAutoRestoreSettingsSkipRestoreTapped(source: String)
    fun fireAutoRestoreSettingsCancelled(source: String)
    fun fireAutoRestoreSettingsManualRecoveryShown()
    fun fireAutoRestoreSettingsPageShown()
    fun fireAutoRestoreSettingsPageToggleEnabled()
    fun fireAutoRestoreSettingsPageToggleDisabled()
    fun fireAutoRestoreSuccess(source: String)
    fun fireAutoRestoreFailure(source: String, errorCode: String, errorMessage: String)
    fun fireAutoRestorePreservedAccountCleared(source: String)
    fun fireAutoRestorePreservedAccountClearFailed(source: String, errorCode: String, errorMessage: String)

    companion object {
        const val LAUNCH_SOURCE_SETTINGS_PAGE = "settings_page"
        const val LAUNCH_SOURCE_DEEP_LINK = "deep_link"
        const val LAUNCH_SOURCE_ONBOARDING_RESTORE = "onboarding_restore"
        const val LAUNCH_SOURCE_DEVICE_TRANSFER_RESTORE = "device_transfer_restore"
        const val LAUNCH_SOURCE_PROMOTION_BOOKMARKS = "promotion_bookmarks"
        const val LAUNCH_SOURCE_PROMOTION_BOOKMARKS_MULTI_DEVICE = "promotion_bookmarks_multi_device"
        const val LAUNCH_SOURCE_PROMOTION_PASSWORDS = "promotion_passwords"
        const val LAUNCH_SOURCE_PROMOTION_PASSWORDS_MULTI_DEVICE = "promotion_passwords_multi_device"
        const val LAUNCH_SOURCE_PROMOTION_BOOKMARK_ADDED_DIALOG = "promotion_bookmark_added_dialog"
        const val LAUNCH_SOURCE_PROMOTION_BOOKMARK_MULTI_DEVICE_ADDED_DIALOG = "promotion_bookmark_multi_device_added_dialog"
        const val LAUNCH_SOURCE_PROMOTION_AI_CHAT = "promotion_ai_chat"
        const val LAUNCH_SOURCE_PROMOTION_PASSWORDS_IMPORT = "promotion_passwords_import"
        const val LAUNCH_SOURCE_PROMOTION_BOOKMARKS_IMPORT = "promotion_bookmarks_import"
        const val LAUNCH_SOURCE_PROMOTION_DEVICE_TRANSFER = "promotion_device_transfer"
        const val LAUNCH_SOURCE_TYPED_URL_DUCK_COM = "typed_url_duck_com"
        const val LAUNCH_SOURCE_TYPED_URL_DUCK_AI = "typed_url_duck_ai"
        const val LAUNCH_SOURCE_AI_CHAT = "ai_chat"
        const val LAUNCH_SOURCE_OTHER = "other"
        const val LAUNCH_SOURCE_UNKNOWN = "unknown"
    }
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class RealSyncPixels @Inject constructor(
    private val pixel: Pixel,
    private val statsRepository: SyncStatsRepository,
    private val sharedPrefsProvider: SharedPrefsProvider,
) : SyncPixels {

    private val preferences: SharedPreferences by lazy {
        sharedPrefsProvider.getSharedPrefs(SYNC_PIXELS_PREF_FILE)
    }

    /**
     * Common metadata describing the setup flow this device is opening:
     * - [SYNC_SETUP_FLOW_VERSION]: always "v2.1".
     * - [SYNC_SETUP_UI_VERSION]: always "v2"; the simplified sync UI is the only setup UI, so "v1"
     *   is reported only by older app versions.
     * - [SYNC_SETUP_MY_KIND]: always "ddg" — this is the native DuckDuckGo client.
     */
    private fun setupFlowMetadata(): Map<String, String> = buildMap {
        put(SYNC_SETUP_FLOW_VERSION, FLOW_VERSION_V2_1)
        put(SYNC_SETUP_MY_KIND, MY_KIND_DDG)
        putAll(setupUiMetadata())
    }

    /**
     * Which sync setup UI the user is looking at: [SYNC_SETUP_UI_VERSION] is always "v2", the simplified
     * sync UI being the only setup UI. Older app versions can still report "v1".
     */
    private fun setupUiMetadata(): Map<String, String> = mapOf(SYNC_SETUP_UI_VERSION to UI_VERSION_V2)

    /**
     * Params for the "Code recognized" pixels (scanner/manual-entry success): the screen [source],
     * the recognized [codeVersion] (what was scanned/pasted), the common [setupFlowMetadata]
     * (flow_version + my_kind), and — only when known — the [codeType]. The legacy/v1 path does not
     * report a code type, so [codeType] is omitted there; the v2 path always supplies it.
     */
    private fun recognizedCodeParams(
        screenType: ScreenType,
        codeVersion: CodeVersion,
        codeType: SyncCodeType?,
    ): Map<String, String> = buildMap {
        put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
        put(SYNC_SETUP_CODE_VERSION, codeVersion.value)
        when (codeType) {
            SyncCodeType.RECOVERY -> put(SYNC_SETUP_CODE_TYPE, CODE_TYPE_RECOVERY)
            SyncCodeType.LINKING -> put(SYNC_SETUP_CODE_TYPE, CODE_TYPE_LINKING)
            null -> {}
        }
        putAll(setupFlowMetadata())
    }

    /**
     * Params for the "Setup success" pixel: the screen [source], the [launchSource], the common [setupFlowMetadata]
     * (flow_version + my_kind), and — v2 only — the [path] (recovery/pairing) plus, for pairing, the
     * elected [myRole] and the [peerKind]. Each is omitted when null.
     */
    private fun setupSuccessParams(
        screenType: ScreenType,
        launchSource: String,
        path: SetupPath?,
        myRole: SetupRole?,
        peerKind: PeerKind?,
    ): Map<String, String> = buildMap {
        put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
        put(SYNC_SETUP_LAUNCH_SOURCE, launchSource.toLaunchSource())
        if (path != null) put(SYNC_SETUP_PATH, path.value)
        if (myRole != null) put(SYNC_SETUP_MY_ROLE, myRole.value)
        if (peerKind != null) put(SYNC_SETUP_PEER_KIND, peerKind.value)
        putAll(setupFlowMetadata())
    }

    override fun fireDailyPixel() {
        tryToFireDailyPixel(SYNC_DAILY)
    }

    override fun fireDailySuccessRatePixel() {
        val payload = buildMap {
            val dailyStats = statsRepository.getYesterdayDailyStats()
            put(SyncPixelParameters.COUNT, dailyStats.attempts)
            put(SyncPixelParameters.DATE, dailyStats.date)
            putAll(dailyStats.apiErrorStats)
            putAll(dailyStats.operationErrorStats)
        }
        tryToFireDailyPixel(SYNC_DAILY_SUCCESS_RATE_PIXEL, payload)
    }

    override fun fireTimestampConflictPixel(feature: String) {
        pixel.fire(
            String.format(Locale.US, SyncPixelName.SYNC_TIMESTAMP_RESOLUTION_TRIGGERED.pixelName, feature),
        )
    }

    override fun fireLoginPixel() {
        pixel.fire(
            SyncPixelName.SYNC_LOGIN,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireSignupDirectPixel(launchSource: String) {
        pixel.fire(
            SyncPixelName.SYNC_SIGNUP_DIRECT,
            parameters = buildMap {
                putAll(buildSourceMap(launchSource.toLaunchSource()))
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireSyncAccountErrorPixel(
        result: Error,
        type: SyncAccountOperation,
    ) {
        when (type) {
            SyncAccountOperation.SIGNUP -> fireSignupErrorPixel(result)
            SyncAccountOperation.LOGIN -> fireLoginErrorPixel(result)
            SyncAccountOperation.LOGOUT -> fireLogoutErrorPixel(result)
            SyncAccountOperation.UPDATE_DEVICE -> fireUpdateDeviceErrorPixel(result)
            SyncAccountOperation.REMOVE_DEVICE -> fireRemoveDeviceErrorPixel(result)
            SyncAccountOperation.DELETE_ACCOUNT -> fireDeleteAccountErrorPixel(result)
            SyncAccountOperation.USER_SIGNED_IN -> fireAlreadySignedInErrorPixel(result)
            SyncAccountOperation.CREATE_PDF -> fireSaveRecoveryPdfErrorPixel(result)
            SyncAccountOperation.RESCOPE_TOKEN -> fireRescopeTokenErrorPixel(result)
            SyncAccountOperation.GENERIC -> fireSyncAccountErrorPixel(result)
        }
    }

    override fun fireDailySyncApiErrorPixel(
        feature: SyncFeatureType,
        apiError: Error,
    ) {
        when (apiError.code) {
            API_CODE.COUNT_LIMIT.code -> {
                pixel.fire(
                    String.format(Locale.US, SYNC_OBJECT_LIMIT_EXCEEDED_DAILY.pixelName, feature.field),
                    type = PixelType.Daily(),
                )
            }

            API_CODE.CONTENT_TOO_LARGE.code -> {
                pixel.fire(
                    String.format(Locale.US, SyncPixelName.SYNC_REQUEST_SIZE_LIMIT_EXCEEDED_DAILY.pixelName, feature.field),
                    type = PixelType.Daily(),
                )
            }

            API_CODE.VALIDATION_ERROR.code -> {
                pixel.fire(
                    String.format(Locale.US, SyncPixelName.SYNC_VALIDATION_ERROR_DAILY.pixelName, feature.field),
                    type = PixelType.Daily(),
                )
            }

            API_CODE.TOO_MANY_REQUESTS_1.code, API_CODE.TOO_MANY_REQUESTS_2.code -> {
                pixel.fire(
                    String.format(Locale.US, SyncPixelName.SYNC_TOO_MANY_REQUESTS_DAILY.pixelName, feature.field),
                    type = PixelType.Daily(),
                )
            }
        }
    }

    private fun fireSyncAccountErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_ACCOUNT_FAILURE)
    }

    private fun fireSignupErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_SIGN_UP_FAILURE)
    }

    private fun fireLoginErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_LOGIN_FAILURE)
    }

    private fun fireLogoutErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_LOGOUT_FAILURE)
    }

    private fun fireUpdateDeviceErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_UPDATE_DEVICE_FAILURE)
    }

    private fun fireRemoveDeviceErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_REMOVE_DEVICE_FAILURE)
    }

    private fun fireDeleteAccountErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_DELETE_ACCOUNT_FAILURE)
    }

    private fun fireAlreadySignedInErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_USER_SIGNED_IN_FAILURE)
    }

    private fun fireSaveRecoveryPdfErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_CREATE_PDF_FAILURE)
    }

    private fun fireRescopeTokenErrorPixel(result: Error) {
        result.fireAddingErrorAsParams(SyncPixelName.SYNC_RESCOPE_TOKEN_FAILURE)
    }

    private fun Error.fireAddingErrorAsParams(pixelName: SyncPixelName) {
        pixel.fire(
            pixelName,
            parameters = buildMap {
                put(SyncPixelParameters.ERROR_CODE, code.toString())
                put(SyncPixelParameters.ERROR_REASON, reason)
                putAll(setupUiMetadata())
            },
        )
    }

    private fun tryToFireDailyPixel(
        pixel: SyncPixelName,
        payload: Map<String, String> = emptyMap(),
    ) {
        // Older app versions stored the last fire date here instead of using PixelType.Daily. We only read it, so a device
        // that fired the pixel before updating today doesn't fire it again. We can remove this check after a few releases
        // once enough devices update to an app version that has this check and run it.
        // https://app.asana.com/1/137249556945/project/1215321458176118/task/1219486501578915
        val legacyTimestamp = preferences.getString(pixel.name.appendTimestampSuffix(), null)
        if (legacyTimestamp == getUtcIsoLocalDate()) return

        this.pixel.fire(pixel, payload, type = PixelType.Daily())
    }

    private fun getUtcIsoLocalDate(): String {
        // returns YYYY-MM-dd
        return Instant.now().atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    private fun String.appendTimestampSuffix(): String {
        return "${this}_timestamp"
    }

    private fun buildSourceMap(source: String?): Map<String, String> {
        return if (source != null) {
            mapOf(SYNC_FEATURE_PROMOTION_SOURCE to source)
        } else {
            emptyMap()
        }
    }

    override fun fireUserSwitchedAccount() {
        pixel.fire(
            SyncPixelName.SYNC_USER_SWITCHED_ACCOUNT,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireSyncSettingsShown(launchSource: String) {
        pixel.fire(
            SyncPixelName.SYNC_SETTINGS_SCREEN_SHOWN,
            parameters = buildMap {
                putAll(buildSourceMap(launchSource.toLaunchSource()))
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireBackupThisDeviceTapped() {
        pixel.fire(
            SyncPixelName.SYNC_SETTINGS_BACK_UP_THIS_DEVICE_TAPPED,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireRecoverSyncDataTapped() {
        pixel.fire(
            SyncPixelName.SYNC_SETTINGS_RECOVER_SYNC_DATA_TAPPED,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireRecoverSyncDataConfirmed() {
        pixel.fire(
            SyncPixelName.SYNC_SETTINGS_RECOVER_SYNC_DATA_CONFIRMED,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireAskUserToSwitchAccount() {
        pixel.fire(
            SyncPixelName.SYNC_ASK_USER_TO_SWITCH_ACCOUNT,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireUserAcceptedSwitchingAccount() {
        pixel.fire(
            SyncPixelName.SYNC_USER_ACCEPTED_SWITCHING_ACCOUNT,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireUserCancelledSwitchingAccount() {
        pixel.fire(
            SyncPixelName.SYNC_USER_CANCELLED_SWITCHING_ACCOUNT,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireUserSwitchedLoginError() {
        pixel.fire(
            SyncPixelName.SYNC_USER_SWITCHED_LOGIN_ERROR,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireTimeoutOnDeepLinkSetup() {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_DEEP_LINK_TIMEOUT,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireUserSwitchedLogoutError() {
        pixel.fire(
            SyncPixelName.SYNC_USER_SWITCHED_LOGOUT_ERROR,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireSetupDeepLinkFlowStarted() {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_DEEP_LINK_FLOW_STARTED,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireSetupDeepLinkFlowSuccess() {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_DEEP_LINK_FLOW_SUCCESS,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireSetupDeepLinkFlowAbandoned() {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_DEEP_LINK_FLOW_ABANDONED,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireUserConfirmedToTurnOffSync() {
        pixel.fire(
            SyncPixelName.SYNC_USER_CONFIRMED_TO_TURN_OFF_SYNC,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireUserConfirmedToTurnOffSyncAndDelete(connectedDevices: Int) {
        pixel.fire(
            SyncPixelName.SYNC_USER_CONFIRMED_TO_TURN_OFF_SYNC_AND_DELETE,
            parameters = buildMap {
                put(CONNECTED_DEVICES_WHEN_DELETING, connectedDevices.toString())
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireSetupSyncPromoBookmarkAddedDialogDismissed() {
        pixel.fire(SyncPixelName.SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_DISMISSED)
    }

    override fun fireSetupSyncPromoBookmarkAddedDialogConfirmed() {
        pixel.fire(SyncPixelName.SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_CONFIRMED)
    }

    override fun fireSetupSyncPromoBookmarkAddedDialogShown() {
        pixel.fire(SyncPixelName.SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_SHOWN)
    }

    override fun fireScanCodeScreenShown(screenType: ScreenType) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_SCAN_QR_SCREEN_SHOWN,
            parameters = buildMap {
                put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
                putAll(setupFlowMetadata())
            },
        )
    }

    override fun fireSyncBarcodeScreenShown(screenType: ScreenType) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_BARCODE_SCREEN_SHOWN,
            parameters = buildMap {
                put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
                putAll(setupFlowMetadata())
            },
        )
    }

    override fun fireScannerCameraPermissionState(beforeRequesting: Boolean, afterRequesting: Boolean) {
        pixel.fire(
            SyncPixelName.SYNC_SCANNER_CAMERA_PERMISSION_STATE,
            parameters = mapOf(
                SYNC_SCANNER_CAMERA_PERMISSION_BEFORE_REQUESTING to beforeRequesting.toString(),
                SYNC_SCANNER_CAMERA_PERMISSION_AFTER_REQUESTING to afterRequesting.toString(),
            ),
        )
    }

    override fun fireSetupAuthenticationResult(result: AuthenticationResult, source: AuthenticationSource) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_AUTHENTICATION_RESULT,
            parameters = mapOf(
                SYNC_SETUP_AUTHENTICATION_RESULT to result.value,
                SYNC_SETUP_AUTHENTICATION_SOURCE to source.value,
            ),
        )
    }

    override fun fireSyncSetupAbandoned(screenType: ScreenType, launchSource: String, reason: CancellationReason?) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_ENDED_ABANDONED,
            parameters = buildMap {
                put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
                put(SYNC_SETUP_LAUNCH_SOURCE, launchSource.toLaunchSource())
                if (reason != null) put(SYNC_SETUP_REASON, reason.value)
                putAll(setupFlowMetadata())
            },
        )
    }

    override fun fireSyncSetupFinishedSuccessfully(
        screenType: ScreenType,
        launchSource: String,
        path: SetupPath?,
        myRole: SetupRole?,
        peerKind: PeerKind?,
    ) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_ENDED_SUCCESS,
            parameters = setupSuccessParams(screenType, launchSource, path, myRole, peerKind),
        )
    }

    override fun fireSyncSetupFailed(
        screenType: ScreenType,
        launchSource: String,
        reason: SetupFailureReason,
        path: SetupPath?,
        myRole: SetupRole?,
        peerKind: PeerKind?,
        timeoutStage: TimeoutStage?,
    ) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_ENDED_FAILED,
            parameters = buildMap {
                put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
                put(SYNC_SETUP_LAUNCH_SOURCE, launchSource.toLaunchSource())
                put(SYNC_SETUP_REASON, reason.value)
                if (path != null) put(SYNC_SETUP_PATH, path.value)
                if (myRole != null) put(SYNC_SETUP_MY_ROLE, myRole.value)
                if (peerKind != null) put(SYNC_SETUP_PEER_KIND, peerKind.value)
                if (timeoutStage != null) put(SYNC_SETUP_TIMEOUT_STAGE, timeoutStage.value)
                putAll(setupFlowMetadata())
            },
        )
    }

    override fun fireSyncSetupManualCodeScreenShown(screenType: ScreenType) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_MANUAL_CODE_ENTRY_SCREEN_SHOWN,
            parameters = buildMap {
                put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
                putAll(setupFlowMetadata())
            },
        )
    }

    override fun fireSyncSetupCodePastedParseSuccess(screenType: ScreenType, codeVersion: CodeVersion, codeType: SyncCodeType?) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_MANUAL_CODE_ENTERED_SUCCESS,
            parameters = recognizedCodeParams(screenType, codeVersion, codeType),
        )
    }

    override fun fireSyncSetupCodePastedParseFailure(screenType: ScreenType, reason: SetupFailureReason?) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_MANUAL_CODE_ENTERED_FAILED,
            parameters = buildMap {
                put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
                if (reason != null) put(SYNC_SETUP_REASON, reason.value)
                putAll(setupFlowMetadata())
            },
        )
    }

    override fun fireSyncSetupCodeCopiedToClipboard(screenType: ScreenType) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_BARCODE_CODE_COPIED,
            parameters = mapOf(SYNC_SETUP_SCREEN_TYPE to screenType.value),
        )
    }

    override fun fireBarcodeScannerParseSuccess(screenType: ScreenType, codeVersion: CodeVersion, codeType: SyncCodeType?) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_BARCODE_SCANNER_SUCCESS,
            parameters = recognizedCodeParams(screenType, codeVersion, codeType),
        )
    }

    override fun fireBarcodeScannerParseError(screenType: ScreenType, reason: SetupFailureReason?) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_BARCODE_SCANNER_FAILED,
            parameters = buildMap {
                put(SYNC_SETUP_SCREEN_TYPE, screenType.value)
                if (reason != null) put(SYNC_SETUP_REASON, reason.value)
                putAll(setupFlowMetadata())
            },
        )
    }

    override fun fireAiChatActive() {
        pixel.fire(SyncPixelName.SYNC_AI_CHAT_ACTIVE, type = PixelType.Daily())
    }

    override fun fireAiChatsRescopeTokenError(error: Error) {
        // Skip 401 errors - let FE handle those
        if (error.code == API_CODE.INVALID_LOGIN_CREDENTIALS.code) return

        // Reuse existing daily error pixel logic for AI Chats
        fireDailySyncApiErrorPixel(DeletableType.DUCK_AI_CHATS, error)
    }

    override fun fireAutoRestoreSetupToggleShown() {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_TOGGLE_SHOWN,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireAutoRestoreSetupToggleOptedOut() {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_TOGGLE_OPTED_OUT,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireAutoRestoreSettingsReadyShown(source: String) {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SETTINGS_READY_SHOWN,
            parameters = buildMap {
                put(SyncPixelParameters.AUTO_RESTORE_SOURCE, source)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireAutoRestoreSettingsRestoreTapped(source: String) {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SETTINGS_RESTORE_TAPPED,
            parameters = buildMap {
                put(SyncPixelParameters.AUTO_RESTORE_SOURCE, source)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireAutoRestoreSettingsSkipRestoreTapped(source: String) {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SETTINGS_SKIP_RESTORE_TAPPED,
            parameters = buildMap {
                put(SyncPixelParameters.AUTO_RESTORE_SOURCE, source)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireAutoRestoreSettingsCancelled(source: String) {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SETTINGS_CANCELLED,
            parameters = buildMap {
                put(SyncPixelParameters.AUTO_RESTORE_SOURCE, source)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireAutoRestoreSettingsManualRecoveryShown() {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SETTINGS_MANUAL_RECOVERY_SHOWN,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireAutoRestoreSettingsPageShown() {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SETTINGS_PAGE_SHOWN,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireAutoRestoreSettingsPageToggleEnabled() {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SETTINGS_PAGE_TOGGLE_ENABLED,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireAutoRestoreSettingsPageToggleDisabled() {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SETTINGS_PAGE_TOGGLE_DISABLED,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireAutoRestoreSuccess(source: String) {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_SUCCESS,
            parameters = buildMap {
                put(SyncPixelParameters.AUTO_RESTORE_SOURCE, source)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireAutoRestoreFailure(source: String, errorCode: String, errorMessage: String) {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_FAILURE,
            parameters = buildMap {
                put(SyncPixelParameters.AUTO_RESTORE_SOURCE, source)
                put(SyncPixelParameters.AUTO_RESTORE_ERROR_CODE, errorCode)
                put(SyncPixelParameters.AUTO_RESTORE_ERROR_MESSAGE, errorMessage)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireAutoRestorePreservedAccountCleared(source: String) {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_PRESERVED_ACCOUNT_CLEARED,
            parameters = buildMap {
                put(SyncPixelParameters.AUTO_RESTORE_SOURCE, source)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireAutoRestorePreservedAccountClearFailed(source: String, errorCode: String, errorMessage: String) {
        pixel.fire(
            SyncPixelName.SYNC_AUTO_RESTORE_PRESERVED_ACCOUNT_CLEAR_FAILED,
            parameters = buildMap {
                put(SyncPixelParameters.AUTO_RESTORE_SOURCE, source)
                put(SyncPixelParameters.AUTO_RESTORE_ERROR_CODE, errorCode)
                put(SyncPixelParameters.AUTO_RESTORE_ERROR_MESSAGE, errorMessage)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireSyncAnotherDevicePromptShown() {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_ANOTHER_DEVICE_PROMPT_SHOWN,
            parameters = setupUiMetadata(),
        )
    }

    override fun fireSyncAnotherDevicePromptOptionTapped(option: AnotherDevicePromptOption) {
        pixel.fire(
            SyncPixelName.SYNC_SETUP_ANOTHER_DEVICE_PROMPT_OPTION_TAPPED,
            parameters = buildMap {
                put(SyncPixelParameters.OPTION, option.value)
                putAll(setupUiMetadata())
            },
        )
    }

    override fun fireTurnOffSheetShown() {
        pixel.fire(SyncPixelName.SYNC_TURN_OFF_SHEET_SHOWN)
    }

    override fun fireTurnOffOptionSelected(option: TurnOffOption) {
        pixel.fire(
            SyncPixelName.SYNC_TURN_OFF_OPTION_SELECTED,
            parameters = mapOf(SyncPixelParameters.OPTION to option.value),
        )
    }

    override fun fireDeleteServerDataConfirmationShown() {
        pixel.fire(SyncPixelName.SYNC_DELETE_SERVER_DATA_CONFIRMATION_SHOWN)
    }

    override fun fireDeleteServerDataConfirmationConfirmed() {
        pixel.fire(SyncPixelName.SYNC_DELETE_SERVER_DATA_CONFIRMATION_CONFIRMED)
    }

    override fun fireDeleteServerDataConfirmationDismissed() {
        pixel.fire(SyncPixelName.SYNC_DELETE_SERVER_DATA_CONFIRMATION_DISMISSED)
    }

    override fun fireUnifiedDeviceListPixel(event: UnifiedDeviceListPixel) {
        val parameter = event.parameter
        pixel.fire(
            event.pixelName,
            parameters = parameter?.let { mapOf(it.first to it.second) }.orEmpty(),
            type = if (event.isDaily) {
                PixelType.Daily(tag = event.tag)
            } else {
                PixelType.Count
            },
        )
    }

    override fun fireSyncSetupJoinerSuccess(
        hostHasAccount: Boolean,
        hostKind: PeerKind,
        joinerHasAccount: Boolean,
        joinerKind: PeerKind,
        negotiatedVersion: ExchangeProtocolVersion,
    ) {
        val pixels = mapOf(
            SyncPixelName.SYNC_SETUP_JOINER_RECOVERY_CODE_DONE_SUCCESS to PixelType.Count,
            SyncPixelName.SYNC_SETUP_JOINER_RECOVERY_CODE_DONE_SUCCESS_DAILY to PixelType.Daily(),
        )
        for ((name, type) in pixels) {
            fireSyncSetupJoinerOutcome(
                pixelName = name,
                pixelType = type,
                hostHasAccount = hostHasAccount,
                hostKind = hostKind,
                joinerHasAccount = joinerHasAccount,
                joinerKind = joinerKind,
                negotiatedVersion = negotiatedVersion,
            )
        }
    }

    override fun fireSyncSetupJoinerFailure(
        hostHasAccount: Boolean,
        hostKind: PeerKind,
        joinerHasAccount: Boolean,
        joinerKind: PeerKind,
        negotiatedVersion: ExchangeProtocolVersion,
    ) {
        val pixels = mapOf(
            SyncPixelName.SYNC_SETUP_JOINER_RECOVERY_CODE_DONE_FAILED to PixelType.Count,
            SyncPixelName.SYNC_SETUP_JOINER_RECOVERY_CODE_DONE_FAILED_DAILY to PixelType.Daily(),
        )
        for ((name, type) in pixels) {
            fireSyncSetupJoinerOutcome(
                pixelName = name,
                pixelType = type,
                hostHasAccount = hostHasAccount,
                hostKind = hostKind,
                joinerHasAccount = joinerHasAccount,
                joinerKind = joinerKind,
                negotiatedVersion = negotiatedVersion,
            )
        }
    }

    private fun fireSyncSetupJoinerOutcome(
        pixelName: SyncPixelName,
        pixelType: PixelType,
        hostHasAccount: Boolean,
        hostKind: PeerKind,
        joinerHasAccount: Boolean,
        joinerKind: PeerKind,
        negotiatedVersion: ExchangeProtocolVersion,
    ) {
        pixel.fire(
            pixelName,
            parameters = mapOf(
                SyncPixelParameters.SYNC_SETUP_HOST_HAS_ACCOUNT to hostHasAccount.toString(),
                SyncPixelParameters.SYNC_SETUP_HOST_KIND to hostKind.value,
                SyncPixelParameters.SYNC_SETUP_JOINER_HAS_ACCOUNT to joinerHasAccount.toString(),
                SyncPixelParameters.SYNC_SETUP_JOINER_KIND to joinerKind.value,
                SyncPixelParameters.SYNC_SETUP_PROTOCOL_VERSION to negotiatedVersion.toString(),
            ),
            type = pixelType,
        )
    }

    companion object {
        private const val SYNC_PIXELS_PREF_FILE = "com.duckduckgo.sync.pixels.v1"
        const val FLOW_VERSION_V2_1 = "v2.1"
        const val UI_VERSION_V2 = "v2"
        private const val MY_KIND_DDG = "ddg"
        private const val CODE_TYPE_RECOVERY = "recovery"
        private const val CODE_TYPE_LINKING = "linking"
    }
}

enum class SyncAccountOperation {
    GENERIC,
    SIGNUP,
    LOGIN,
    LOGOUT,
    UPDATE_DEVICE,
    REMOVE_DEVICE,
    DELETE_ACCOUNT,
    USER_SIGNED_IN,
    CREATE_PDF,
    RESCOPE_TOKEN,
}

// https://app.asana.com/0/72649045549333/1205649300615861
enum class SyncPixelName(override val pixelName: String) : PixelName {
    SYNC_DAILY("m_sync_daily"),
    SYNC_DAILY_SUCCESS_RATE_PIXEL("m_sync_success_rate_daily"),
    SYNC_TIMESTAMP_RESOLUTION_TRIGGERED("m_sync_%s_local_timestamp_resolution_triggered"),
    SYNC_LOGIN("m_sync_login"),
    SYNC_SIGNUP_DIRECT("m_sync_signup_direct"),
    SYNC_ACCOUNT_FAILURE("m_sync_account_failure"),
    SYNC_SIGN_UP_FAILURE("m_sync_signup_error"),
    SYNC_LOGIN_FAILURE("m_sync_login_error"),
    SYNC_LOGOUT_FAILURE("m_sync_logout_error"),
    SYNC_UPDATE_DEVICE_FAILURE("m_update_device_error"),
    SYNC_REMOVE_DEVICE_FAILURE("m_remove_device_error"),
    SYNC_DELETE_ACCOUNT_FAILURE("m_delete_account_error"),
    SYNC_USER_SIGNED_IN_FAILURE("m_login_existing_account_error"),
    SYNC_CREATE_PDF_FAILURE("m_sync_create_recovery_pdf_error"),
    SYNC_RESCOPE_TOKEN_FAILURE("m_sync_rescope_token_error"),
    SYNC_PATCH_COMPRESS_FAILED("m_sync_patch_compression_failed"),
    SYNC_TOO_MANY_REQUESTS_DAILY("m_sync_%s_too_many_requests_daily"),
    SYNC_OBJECT_LIMIT_EXCEEDED_DAILY("m_sync_%s_object_limit_exceeded_daily"),
    SYNC_REQUEST_SIZE_LIMIT_EXCEEDED_DAILY("m_sync_%s_request_size_limit_exceeded_daily"),
    SYNC_VALIDATION_ERROR_DAILY("m_sync_%s_validation_error_daily"),

    SYNC_FEATURE_PROMOTION_DISPLAYED("sync_promotion_displayed"),
    SYNC_FEATURE_PROMOTION_CONFIRMED("sync_promotion_confirmed"),
    SYNC_FEATURE_PROMOTION_DISMISSED("sync_promotion_dismissed"),

    SYNC_GET_OTHER_DEVICES_SCREEN_SHOWN("sync_get_other_devices"),
    SYNC_GET_OTHER_DEVICES_LINK_COPIED("sync_get_other_devices_copy"),
    SYNC_GET_OTHER_DEVICES_LINK_SHARED("sync_get_other_devices_share"),
    SYNC_ASK_USER_TO_SWITCH_ACCOUNT("sync_ask_user_to_switch_account"),
    SYNC_USER_ACCEPTED_SWITCHING_ACCOUNT("sync_user_accepted_switching_account"),
    SYNC_USER_CANCELLED_SWITCHING_ACCOUNT("sync_user_cancelled_switching_account"),
    SYNC_USER_SWITCHED_ACCOUNT("sync_user_switched_account"),
    SYNC_USER_SWITCHED_LOGOUT_ERROR("sync_user_switched_logout_error"),
    SYNC_USER_SWITCHED_LOGIN_ERROR("sync_user_switched_login_error"),
    SYNC_SETUP_DEEP_LINK_TIMEOUT("sync_setup_deep_link_timeout"),
    SYNC_SETUP_DEEP_LINK_FLOW_STARTED("sync_setup_deep_link_flow_started"),
    SYNC_SETUP_DEEP_LINK_FLOW_SUCCESS("sync_setup_deep_link_flow_success"),
    SYNC_SETUP_DEEP_LINK_FLOW_ABANDONED("sync_setup_deep_link_flow_abandoned"),

    SYNC_SETTINGS_SCREEN_SHOWN("m_settings_sync_open"),
    SYNC_SETTINGS_BACK_UP_THIS_DEVICE_TAPPED("m_settings_sync_back_up_this_device_tapped"),
    SYNC_SETTINGS_RECOVER_SYNC_DATA_TAPPED("m_settings_sync_recover_synced_data_tapped"),
    SYNC_SETTINGS_RECOVER_SYNC_DATA_CONFIRMED("m_settings_sync_recovery_confirmed_tapped"),
    SYNC_SETUP_SCAN_QR_SCREEN_SHOWN("sync_setup_scan_qr_screen_shown"),
    SYNC_SCANNER_CAMERA_PERMISSION_STATE("sync_scanner_camera_permission_state"),
    SYNC_SETUP_AUTHENTICATION_RESULT("sync_setup_authentication_result"),
    SYNC_SETUP_BARCODE_SCREEN_SHOWN("sync_setup_barcode_screen_shown"),
    SYNC_SETUP_BARCODE_SCANNER_SUCCESS("sync_setup_barcode_scanner_success"),
    SYNC_SETUP_BARCODE_SCANNER_FAILED("sync_setup_barcode_scanner_failed"),
    SYNC_SETUP_BARCODE_CODE_COPIED("sync_setup_barcode_code_copied"),
    SYNC_SETUP_MANUAL_CODE_ENTRY_SCREEN_SHOWN("sync_setup_manual_code_entry_screen_shown"),
    SYNC_SETUP_MANUAL_CODE_ENTERED_SUCCESS("sync_setup_manual_code_entered_success"),
    SYNC_SETUP_MANUAL_CODE_ENTERED_FAILED("sync_setup_manual_code_entered_failed"),
    SYNC_SETUP_ENDED_ABANDONED("sync_setup_ended_abandoned"),
    SYNC_SETUP_ENDED_SUCCESS("sync_setup_ended_successful"),
    SYNC_SETUP_ENDED_FAILED("sync_setup_ended_failed"),
    SYNC_USER_CONFIRMED_TO_TURN_OFF_SYNC("sync_disabled"),
    SYNC_USER_CONFIRMED_TO_TURN_OFF_SYNC_AND_DELETE("sync_disabledanddeleted"),
    SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_SHOWN("sync_setup_promo_bookmark_added_dialog_shown"),
    SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_DISMISSED("sync_setup_promo_bookmark_added_dialog_dismissed"),
    SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_CONFIRMED("sync_setup_promo_bookmark_added_dialog_confirmed"),
    SYNC_SETUP_ANOTHER_DEVICE_PROMPT_SHOWN("m_settings_sync_another_device_prompt_shown"),
    SYNC_SETUP_ANOTHER_DEVICE_PROMPT_OPTION_TAPPED("m_settings_sync_another_device_prompt_option_tapped"),
    SYNC_TURN_OFF_SHEET_SHOWN("sync_turn_off_sheet_shown"),
    SYNC_TURN_OFF_OPTION_SELECTED("sync_turn_off_option_selected"),
    SYNC_DELETE_SERVER_DATA_CONFIRMATION_SHOWN("sync_delete_server_data_confirmation_shown"),
    SYNC_DELETE_SERVER_DATA_CONFIRMATION_CONFIRMED("sync_delete_server_data_confirmation_confirmed"),
    SYNC_DELETE_SERVER_DATA_CONFIRMATION_DISMISSED("sync_delete_server_data_confirmation_dismissed"),
    SYNC_SETUP_JOINER_RECOVERY_CODE_DONE_SUCCESS("sync_setup_joiner_recovery_code_done_success_count"),
    SYNC_SETUP_JOINER_RECOVERY_CODE_DONE_SUCCESS_DAILY("sync_setup_joiner_recovery_code_done_success_daily"),
    SYNC_SETUP_JOINER_RECOVERY_CODE_DONE_FAILED("sync_setup_joiner_recovery_code_done_failed_count"),
    SYNC_SETUP_JOINER_RECOVERY_CODE_DONE_FAILED_DAILY("sync_setup_joiner_recovery_code_done_failed_daily"),
    SYNC_AI_CHAT_ACTIVE("sync_ai_chat_active"),

    SYNC_DEVICE_ACTIVITY_SCREEN_SHOWN("sync_device_activity_screen_shown"),
    SYNC_AUDIT_LOG_FETCH_ERROR("sync_audit_log_fetch_error"),
    SYNC_AUDIT_LOG_UNKNOWN_VERSION("sync_audit_log_unknown_version"),
    SYNC_AUDIT_LOG_UNDECRYPTABLE("sync_audit_log_undecryptable"),
    SYNC_DEVICE_LOGIN_NOTIFICATION_SHOWN("sync_device_login_notification_shown"),
    SYNC_DEVICE_LOGIN_NOTIFICATION_DISABLED("sync_device_login_notification_disabled"),
    SYNC_DEVICE_LOGIN_NOTIFICATION_TAPPED("sync_device_login_notification_tapped"),
    SYNC_DEVICE_LOGIN_NOTIFICATION_PERMISSION("sync_device_login_notification_permission"),

    SYNC_UNIFIED_DEVICES_OWN_ROW_RESOLVED_DEVICE_INFO("sync_unified_devices_own_row_resolved_device_info"),
    SYNC_UNIFIED_DEVICES_OWN_ROW_RESOLVED_LEGACY("sync_unified_devices_own_row_resolved_legacy"),
    SYNC_UNIFIED_DEVICES_OWN_ROW_RESOLVED_PLACEHOLDER("sync_unified_devices_own_row_resolved_placeholder"),
    SYNC_UNIFIED_DEVICES_ACCOUNT_INFO_KEY_UNAVAILABLE("sync_unified_devices_account_info_key_unavailable"),
    SYNC_UNIFIED_DEVICES_OTHER_ROW_DEVICE_INFO_FAILED_DECRYPTION("sync_unified_devices_other_row_device_info_failed_decryption"),
    SYNC_UNIFIED_DEVICES_OTHER_ROW_RESOLVED_PLACEHOLDER("sync_unified_devices_other_row_resolved_placeholder"),
    SYNC_UNIFIED_DEVICES_ACCOUNT_INFO_KEY_CREATE_SUCCESS("sync_unified_devices_account_info_key_create_success"),
    SYNC_UNIFIED_DEVICES_ACCOUNT_INFO_KEY_CREATE_FAILED("sync_unified_devices_account_info_key_create_failed"),
    SYNC_UNIFIED_DEVICES_ACCOUNT_INFO_KEY_WRAP_SUCCESS("sync_unified_devices_account_info_key_wrap_success"),
    SYNC_UNIFIED_DEVICES_ACCOUNT_INFO_KEY_WRAP_FAILED("sync_unified_devices_account_info_key_wrap_failed"),
    SYNC_UNIFIED_DEVICES_ACCOUNT_INFO_KEY_ADOPT_SUCCESS("sync_unified_devices_account_info_key_adopt_success"),
    SYNC_UNIFIED_DEVICES_ACCOUNT_INFO_KEY_ADOPT_FAILED("sync_unified_devices_account_info_key_adopt_failed"),
    SYNC_UNIFIED_DEVICES_OWN_ROW_DEVICE_INFO_FIRST_WRITE_SUCCESS("sync_unified_devices_own_row_device_info_first_write_success"),
    SYNC_UNIFIED_DEVICES_OWN_ROW_DEVICE_INFO_FIRST_WRITE_FAILED("sync_unified_devices_own_row_device_info_first_write_failed"),
    SYNC_UNIFIED_DEVICES_OWN_ROW_DEVICE_INFO_UPDATE_SUCCESS("sync_unified_devices_own_row_device_info_update_success"),
    SYNC_UNIFIED_DEVICES_OWN_ROW_DEVICE_INFO_UPDATE_FAILED("sync_unified_devices_own_row_device_info_update_failed"),
    SYNC_UNIFIED_DEVICES_OWN_ROW_DEVICE_INFO_REPAIR_SUCCESS("sync_unified_devices_own_row_device_info_repair_success"),
    SYNC_UNIFIED_DEVICES_OWN_ROW_DEVICE_INFO_REPAIR_FAILED("sync_unified_devices_own_row_device_info_repair_failed"),

    SYNC_AUTO_RESTORE_TOGGLE_SHOWN("sync-auto-restore_toggle_shown"),
    SYNC_AUTO_RESTORE_TOGGLE_OPTED_OUT("sync-auto-restore_toggle_opted_out"),
    SYNC_AUTO_RESTORE_SETTINGS_READY_SHOWN("sync-auto-restore_settings_ready_shown"),
    SYNC_AUTO_RESTORE_SETTINGS_RESTORE_TAPPED("sync-auto-restore_settings_restore_tapped"),
    SYNC_AUTO_RESTORE_SETTINGS_SKIP_RESTORE_TAPPED("sync-auto-restore_settings_skip_restore_tapped"),
    SYNC_AUTO_RESTORE_SETTINGS_CANCELLED("sync-auto-restore_settings_cancelled"),
    SYNC_AUTO_RESTORE_SETTINGS_MANUAL_RECOVERY_SHOWN("sync-auto-restore_settings_manual_recovery_shown"),
    SYNC_AUTO_RESTORE_SETTINGS_PAGE_SHOWN("sync-auto-restore_settings_page_shown"),
    SYNC_AUTO_RESTORE_SETTINGS_PAGE_TOGGLE_ENABLED("sync-auto-restore_settings_page_toggle_enabled"),
    SYNC_AUTO_RESTORE_SETTINGS_PAGE_TOGGLE_DISABLED("sync-auto-restore_settings_page_toggle_disabled"),
    SYNC_AUTO_RESTORE_SUCCESS("sync-auto-restore_success"),
    SYNC_AUTO_RESTORE_FAILURE("sync-auto-restore_failure"),
    SYNC_AUTO_RESTORE_PRESERVED_ACCOUNT_CLEARED("sync-auto-restore_preserved_account_cleared"),
    SYNC_AUTO_RESTORE_PRESERVED_ACCOUNT_CLEAR_FAILED("sync-auto-restore_preserved_account_clear_failed"),
}

object SyncPixelParameters {
    const val COUNT = "sync_count"
    const val DATE = "date"
    const val OBJECT_LIMIT_EXCEEDED_COUNT = "%s_object_limit_exceeded_count"
    const val REQUEST_SIZE_LIMIT_EXCEEDED_COUNT = "%s_request_size_limit_exceeded_count"
    const val VALIDATION_ERROR_COUNT = "%s_validation_error"
    const val TOO_MANY_REQUESTS = "%s_too_many_requests_count"
    const val DATA_ENCRYPT_ERROR = "encrypt_error_count"
    const val DATA_DECRYPT_ERROR = "decrypt_error_count"
    const val DATA_PERSISTER_ERROR_PARAM = "%s_persister_error_count"
    const val DATA_PROVIDER_ERROR_PARAM = "%s_provider_error_count"
    const val TIMESTAMP_CONFLICT = "%s_local_timestamp_resolution_triggered"
    const val ORPHANS_PRESENT = "%s_orphans_present"
    const val ERROR_CODE = "code"
    const val ERROR_REASON = "reason"
    const val ERROR = "error"
    const val OPTION = "option"
    const val SYNC_FEATURE_PROMOTION_SOURCE = "source"
    const val SYNC_FEATURE_PROMOTION_DISMISS_REASON = "reason"
    const val GET_OTHER_DEVICES_SCREEN_LAUNCH_SOURCE = "source"
    const val SYNC_SETUP_SCREEN_TYPE = "source"
    const val SYNC_SCANNER_CAMERA_PERMISSION_BEFORE_REQUESTING = "before_requesting"
    const val SYNC_SCANNER_CAMERA_PERMISSION_AFTER_REQUESTING = "after_requesting"
    const val SYNC_SETUP_AUTHENTICATION_RESULT = "result"
    const val SYNC_SETUP_AUTHENTICATION_SOURCE = "source"
    const val SYNC_SETUP_FLOW_VERSION = "flow_version"
    const val SYNC_SETUP_UI_VERSION = "ui_version"
    const val SYNC_SETUP_MY_KIND = "my_kind"
    const val SYNC_SETUP_CODE_VERSION = "code_version"
    const val SYNC_SETUP_CODE_TYPE = "code_type"
    const val SYNC_SETUP_PATH = "path"
    const val SYNC_SETUP_MY_ROLE = "my_role"
    const val SYNC_SETUP_PEER_KIND = "peer_kind"
    const val SYNC_SETUP_REASON = "reason"
    const val SYNC_SETUP_TIMEOUT_STAGE = "timeout_stage"
    const val SYNC_SETUP_LAUNCH_SOURCE = "launch_source"
    const val SYNC_SETUP_HOST_HAS_ACCOUNT = "host_has_account"
    const val SYNC_SETUP_HOST_KIND = "host_kind"
    const val SYNC_SETUP_JOINER_HAS_ACCOUNT = "joiner_has_account"
    const val SYNC_SETUP_JOINER_KIND = "joiner_kind"
    const val SYNC_SETUP_PROTOCOL_VERSION = "protocol_version"
    const val CONNECTED_DEVICES_WHEN_DELETING = "connected_devices"

    const val AUTO_RESTORE_SOURCE = "source"
    const val AUTO_RESTORE_ERROR_CODE = "errorCode"
    const val AUTO_RESTORE_ERROR_MESSAGE = "errorMessage"
    const val AUTO_RESTORE_SOURCE_PAIRING = "sync_pairing"
    const val AUTO_RESTORE_SOURCE_BACKUP = "sync_backup"
    const val AUTO_RESTORE_SOURCE_RECOVER = "sync_recover"
    const val AUTO_RESTORE_SOURCE_ONBOARDING = "onboarding"
    const val AUTO_RESTORE_SOURCE_SETTINGS = "settings"
}

@ContributesIntoSet(
    scope = AppScope::class,
    binding = binding<PixelParamRemovalPlugin>(),
)
object SyncPixelsRequiringDataCleaning : PixelParamRemovalPlugin {
    override fun names(): List<Pair<String, Set<PixelParameter>>> {
        return listOf(
            SyncPixelName.SYNC_USER_CONFIRMED_TO_TURN_OFF_SYNC.pixelName to removeAtb(),
            SyncPixelName.SYNC_USER_CONFIRMED_TO_TURN_OFF_SYNC_AND_DELETE.pixelName to removeAtb(),
            SyncPixelName.SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_SHOWN.pixelName to removeAtb(),
            SyncPixelName.SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_DISMISSED.pixelName to removeAtb(),
            SyncPixelName.SYNC_SETUP_PROMO_BOOKMARK_ADDED_DIALOG_CONFIRMED.pixelName to removeAtb(),
            SyncPixelName.SYNC_RESCOPE_TOKEN_FAILURE.pixelName to removeAtb(),
            SyncPixelName.SYNC_AI_CHAT_ACTIVE.pixelName to removeAtb(),
        )
    }
}

internal fun Int.toSetupFailureReason(): SetupFailureReason = when (this) {
    AccountErrorCodes.SESSION_TIMEOUT.code -> SetupFailureReason.SESSION_TIMEOUT
    AccountErrorCodes.THIRD_PARTY_ALREADY_UPGRADED.code -> SetupFailureReason.ALREADY_UPGRADED
    AccountErrorCodes.ALREADY_PAIRED.code -> SetupFailureReason.ALREADY_PAIRED
    AccountErrorCodes.LOGIN_FAILED.code,
    AccountErrorCodes.INVALID_CODE.code,
    AccountErrorCodes.EXCHANGE_FAILED.code,
    -> SetupFailureReason.INVALID_CREDENTIALS
    AccountErrorCodes.CREATE_ACCOUNT_FAILED.code -> SetupFailureReason.ACCOUNT_CREATION_FAILED
    AccountErrorCodes.ACCOUNT_UPGRADE_FAILED.code -> SetupFailureReason.ACCOUNT_UPGRADE_FAILED
    AccountErrorCodes.RECOVERY_CODE_PREPARATION_FAILED.code -> SetupFailureReason.RECOVERY_CODE_PREPARATION_FAILED
    AccountErrorCodes.MISSING_3PARTY_CREDENTIAL.code -> SetupFailureReason.MISSING_3PARTY_CREDENTIAL
    AccountErrorCodes.UNDECRYPTABLE_3PARTY_CREDENTIAL.code -> SetupFailureReason.UNDECRYPTABLE_3PARTY_CREDENTIAL
    AccountErrorCodes.ACCOUNT_EXTEND_FAILED.code -> SetupFailureReason.ACCOUNT_EXTEND_FAILED
    AccountErrorCodes.MISSING_3PARTY_KEY.code -> SetupFailureReason.MISSING_3PARTY_KEY
    AccountErrorCodes.LOCAL_STORAGE_FAILED.code -> SetupFailureReason.LOCAL_STORAGE_FAILED
    AccountErrorCodes.PEER_RECOVERY_CODE_UNAVAILABLE.code -> SetupFailureReason.PEER_RECOVERY_CODE_UNAVAILABLE
    AccountErrorCodes.UNEXPECTED_SECOND_HELLO.code -> SetupFailureReason.UNEXPECTED_SECOND_HELLO
    AccountErrorCodes.UNEXPECTED_EVENT.code -> SetupFailureReason.UNEXPECTED_EVENT
    AccountErrorCodes.PAIRING_SESSION_NOT_READY.code -> SetupFailureReason.PAIRING_SESSION_NOT_READY
    AccountErrorCodes.RELAY_CHANNEL_UNAVAILABLE.code -> SetupFailureReason.RELAY_CHANNEL_UNAVAILABLE
    AccountErrorCodes.PAIRING_UNAVAILABLE.code,
    AccountErrorCodes.NEGOTIATION_ABORTED.code,
    AccountErrorCodes.NO_RECOVERY_CODE.code,
    -> SetupFailureReason.PROTOCOL_ERROR
    AccountErrorCodes.PAIRING_FAILED.code -> SetupFailureReason.TRANSPORT_FAILURE
    else -> SetupFailureReason.UNEXPECTED_FAILURE
}

private val LAUNCH_SOURCES = setOf(
    LAUNCH_SOURCE_PROMOTION_BOOKMARKS,
    LAUNCH_SOURCE_PROMOTION_BOOKMARKS_MULTI_DEVICE,
    LAUNCH_SOURCE_PROMOTION_PASSWORDS,
    LAUNCH_SOURCE_PROMOTION_PASSWORDS_MULTI_DEVICE,
    LAUNCH_SOURCE_PROMOTION_BOOKMARK_ADDED_DIALOG,
    LAUNCH_SOURCE_PROMOTION_BOOKMARK_MULTI_DEVICE_ADDED_DIALOG,
    LAUNCH_SOURCE_PROMOTION_AI_CHAT,
    LAUNCH_SOURCE_PROMOTION_PASSWORDS_IMPORT,
    LAUNCH_SOURCE_PROMOTION_BOOKMARKS_IMPORT,
    LAUNCH_SOURCE_TYPED_URL_DUCK_COM,
    LAUNCH_SOURCE_TYPED_URL_DUCK_AI,
)

internal fun String.toLaunchSource(): String = takeIf { it in LAUNCH_SOURCES } ?: LAUNCH_SOURCE_OTHER

private val UNIFIED_LAUNCH_SOURCES = LAUNCH_SOURCES + setOf(
    LAUNCH_SOURCE_SETTINGS_PAGE,
    LAUNCH_SOURCE_DEEP_LINK,
    LAUNCH_SOURCE_ONBOARDING_RESTORE,
    LAUNCH_SOURCE_DEVICE_TRANSFER_RESTORE,
    LAUNCH_SOURCE_PROMOTION_DEVICE_TRANSFER,
    LAUNCH_SOURCE_AI_CHAT,
)

internal fun String.toUnifiedLaunchSource(): String = takeIf { it in UNIFIED_LAUNCH_SOURCES } ?: LAUNCH_SOURCE_UNKNOWN

/**
 * Fire the "Setup failed" pixel for a v2 error [outcome]. No-op for non-error outcomes. User
 * cancellations (`PAIRING_CANCELLED`, `PAIRING_REJECTED`) are intentionally skipped — they are not
 * setup errors (the latter pending the cancellation-telemetry follow-up).
 */
internal fun SyncPixels.fireSetupFailed(screenType: ScreenType, launchSource: String, outcome: DispatchOutcome) {
    when (outcome) {
        is UpgradeRequired ->
            fireSyncSetupFailed(screenType, launchSource, SetupFailureReason.NEEDS_UPGRADE, outcome.path, outcome.myRole, outcome.peerKind)
        is AlreadyConnected ->
            // v2 same-account case: both devices exchanged intros and discovered a matching user_id.
            // Per spec, we report a failed pixel with reason=already_paired even though the user-facing
            // outcome is a benign "Connected" — the flow did not produce a new pairing.
            fireSyncSetupFailed(screenType, launchSource, SetupFailureReason.ALREADY_PAIRED, path = SetupPath.PAIRING)
        is Failed -> {
            if (outcome.code == AccountErrorCodes.PAIRING_CANCELLED.code || outcome.code == AccountErrorCodes.PAIRING_REJECTED.code) {
                return
            }
            fireSyncSetupFailed(
                screenType,
                launchSource,
                outcome.code.toSetupFailureReason(),
                outcome.path,
                outcome.myRole,
                outcome.peerKind,
                timeoutStage = outcome.timeoutStage,
            )
        }
        else -> {}
    }
}

// Both devices fire the "abandoned" pixel on a v2 confirmation denial — from each device's POV the
// setup ended via denial. PAIRING_CANCELLED is this device's own denial; PAIRING_REJECTED is the peer's
// denial received on the wire.
internal fun SyncPixels.fireSetupCancelledIfDenied(screenType: ScreenType, launchSource: String, outcome: DispatchOutcome) {
    if (outcome is Failed &&
        (outcome.code == AccountErrorCodes.PAIRING_CANCELLED.code || outcome.code == AccountErrorCodes.PAIRING_REJECTED.code)
    ) {
        fireSyncSetupAbandoned(screenType, launchSource, CancellationReason.CONFIRMATION_DENIED)
    }
}
