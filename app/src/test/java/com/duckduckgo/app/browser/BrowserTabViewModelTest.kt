/*
 * Copyright (c) 2017 DuckDuckGo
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

package com.duckduckgo.app.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslCertificate
import android.net.http.SslError
import android.print.PrintAttributes
import android.view.MenuItem
import android.view.View
import android.webkit.HttpAuthHandler
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebBackForwardList
import android.webkit.WebChromeClient.FileChooserParams
import android.webkit.WebHistoryItem
import android.webkit.WebView
import androidx.arch.core.executor.ArchTaskExecutor
import androidx.arch.core.executor.TaskExecutor
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.webkit.JavaScriptReplyProxy
import app.cash.turbine.test
import com.duckduckgo.adblocking.api.AdBlockingAnimation
import com.duckduckgo.adblocking.api.AdBlockingOmnibarAnimationProvider
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.DuckPlayerOrigin.AUTO
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.DuckPlayerOrigin.OVERLAY
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.DuckPlayerState.ENABLED
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab.Off
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab.On
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab.Unavailable
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.UserPreferences
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayerPageSettingsPlugin
import com.duckduckgo.adblocking.api.duckplayer.PrivatePlayerMode.AlwaysAsk
import com.duckduckgo.adblocking.api.duckplayer.PrivatePlayerMode.Disabled
import com.duckduckgo.adblocking.api.duckplayer.PrivatePlayerMode.Enabled
import com.duckduckgo.adclick.api.AdClickManager
import com.duckduckgo.app.ValueCaptorObserver
import com.duckduckgo.app.accessibility.data.AccessibilitySettingsDataStore
import com.duckduckgo.app.accessibility.data.AccessibilitySettingsSharedPreferences
import com.duckduckgo.app.autocomplete.AutocompleteSpeedFeature
import com.duckduckgo.app.autocomplete.SuggestQueryTiming
import com.duckduckgo.app.autocomplete.SuggestQueryTimingProvider
import com.duckduckgo.app.autocomplete.api.AutoCompleteApi
import com.duckduckgo.app.autocomplete.api.AutoCompleteScorer
import com.duckduckgo.app.autocomplete.api.AutoCompleteService
import com.duckduckgo.app.browser.LongPressHandler.RequiredAction
import com.duckduckgo.app.browser.LongPressHandler.RequiredAction.DownloadFile
import com.duckduckgo.app.browser.LongPressHandler.RequiredAction.OpenInNewTab
import com.duckduckgo.app.browser.SSLErrorType.EXPIRED
import com.duckduckgo.app.browser.SSLErrorType.GENERIC
import com.duckduckgo.app.browser.SSLErrorType.NONE
import com.duckduckgo.app.browser.SSLErrorType.UNTRUSTED_HOST
import com.duckduckgo.app.browser.SSLErrorType.WRONG_HOST
import com.duckduckgo.app.browser.WebViewErrorResponse.BAD_URL
import com.duckduckgo.app.browser.WebViewErrorResponse.CONNECTION
import com.duckduckgo.app.browser.WebViewErrorResponse.CONNECTION_REFUSED
import com.duckduckgo.app.browser.WebViewErrorResponse.LOADING
import com.duckduckgo.app.browser.WebViewErrorResponse.OMITTED
import com.duckduckgo.app.browser.WebViewErrorResponse.SSL_PROTOCOL_ERROR
import com.duckduckgo.app.browser.WebViewErrorResponse.TIMEOUT
import com.duckduckgo.app.browser.addtohome.AddToHomeCapabilityDetector
import com.duckduckgo.app.browser.animations.AddressBarTrackersAnimationManager
import com.duckduckgo.app.browser.api.OmnibarRepository
import com.duckduckgo.app.browser.applinks.AppLinkFeature
import com.duckduckgo.app.browser.applinks.AppLinksHandler
import com.duckduckgo.app.browser.applinks.DuckDuckGoAppLinksHandler
import com.duckduckgo.app.browser.camera.CameraHardwareChecker
import com.duckduckgo.app.browser.certificates.BypassedSSLCertificatesRepository
import com.duckduckgo.app.browser.certificates.remoteconfig.SSLCertificatesFeature
import com.duckduckgo.app.browser.commands.Command
import com.duckduckgo.app.browser.commands.Command.CloseCustomTab
import com.duckduckgo.app.browser.commands.Command.EnqueueCookiesAnimation
import com.duckduckgo.app.browser.commands.Command.EscapeMaliciousSite
import com.duckduckgo.app.browser.commands.Command.HideBrokenSitePromptCta
import com.duckduckgo.app.browser.commands.Command.HideKeyboard
import com.duckduckgo.app.browser.commands.Command.HideOnboardingDaxBubbleCta
import com.duckduckgo.app.browser.commands.Command.HideOnboardingDaxDialog
import com.duckduckgo.app.browser.commands.Command.HideWarningMaliciousSite
import com.duckduckgo.app.browser.commands.Command.LaunchNewTab
import com.duckduckgo.app.browser.commands.Command.LaunchSubscription
import com.duckduckgo.app.browser.commands.Command.LaunchSyncSetup
import com.duckduckgo.app.browser.commands.Command.LoadExtractedUrl
import com.duckduckgo.app.browser.commands.Command.OpenBrokenSiteLearnMore
import com.duckduckgo.app.browser.commands.Command.RefreshAndShowPrivacyProtectionDisabledConfirmation
import com.duckduckgo.app.browser.commands.Command.RefreshAndShowPrivacyProtectionEnabledConfirmation
import com.duckduckgo.app.browser.commands.Command.ReportBrokenSiteError
import com.duckduckgo.app.browser.commands.Command.ShareLink
import com.duckduckgo.app.browser.commands.Command.ShowAutoconsentAnimation
import com.duckduckgo.app.browser.commands.Command.ShowBackNavigationHistory
import com.duckduckgo.app.browser.commands.Command.ShowKeyboard
import com.duckduckgo.app.browser.commands.NavigationCommand
import com.duckduckgo.app.browser.commands.NavigationCommand.Navigate
import com.duckduckgo.app.browser.customtabs.CustomTabPixelNames
import com.duckduckgo.app.browser.customtabs.CustomTabsFeature
import com.duckduckgo.app.browser.defaultbrowsing.prompts.AdditionalDefaultBrowserPrompts
import com.duckduckgo.app.browser.duckplayer.DUCK_PLAYER_FEATURE_NAME
import com.duckduckgo.app.browser.duckplayer.DUCK_PLAYER_PAGE_FEATURE_NAME
import com.duckduckgo.app.browser.duckplayer.DuckPlayerJSHelper
import com.duckduckgo.app.browser.errorpage.BadUrlErrorPageWideEvent
import com.duckduckgo.app.browser.favicon.FaviconFetchingFixFeature
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.favicon.FaviconSource
import com.duckduckgo.app.browser.history.NavigationHistoryEntry
import com.duckduckgo.app.browser.httperrors.HttpCodeSiteErrorHandler
import com.duckduckgo.app.browser.httperrors.HttpErrorPixelName
import com.duckduckgo.app.browser.httperrors.HttpErrorPixels
import com.duckduckgo.app.browser.httperrors.StringSiteErrorHandler
import com.duckduckgo.app.browser.logindetection.FireproofDialogsEventHandler
import com.duckduckgo.app.browser.logindetection.LoginDetected
import com.duckduckgo.app.browser.logindetection.NavigationAwareLoginDetector
import com.duckduckgo.app.browser.logindetection.NavigationEvent
import com.duckduckgo.app.browser.logindetection.NavigationEvent.LoginAttempt
import com.duckduckgo.app.browser.menu.BrowserMenuAcknowledgement
import com.duckduckgo.app.browser.menu.BrowserMenuHighlightPlugin
import com.duckduckgo.app.browser.menu.BrowserViewMode
import com.duckduckgo.app.browser.menu.RealBrowserMenuHighlight
import com.duckduckgo.app.browser.menu.VpnMenuStateProvider
import com.duckduckgo.app.browser.modals.NewTabPageModalPresenterRegistry
import com.duckduckgo.app.browser.model.BasicAuthenticationCredentials
import com.duckduckgo.app.browser.model.BasicAuthenticationRequest
import com.duckduckgo.app.browser.model.LongPressTarget
import com.duckduckgo.app.browser.newtab.FavoritesQuickAccessAdapter.QuickAccessFavorite
import com.duckduckgo.app.browser.omnibar.Omnibar
import com.duckduckgo.app.browser.omnibar.Omnibar.ViewMode
import com.duckduckgo.app.browser.omnibar.OmnibarEntryConverter
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.omnibar.QueryOrigin.FromAutocomplete
import com.duckduckgo.app.browser.omnibar.QueryOrigin.FromBookmark
import com.duckduckgo.app.browser.omnibar.QueryOrigin.FromUser
import com.duckduckgo.app.browser.omnibar.QueryUrlPredictor
import com.duckduckgo.app.browser.omnibar.StandardizedLeadingIconFeatureToggle
import com.duckduckgo.app.browser.pageload.PageLoadFeature
import com.duckduckgo.app.browser.pageload.PageLoadWideEvent
import com.duckduckgo.app.browser.pdf.CachedFileDownloader
import com.duckduckgo.app.browser.pdf.InlinePdfHandler
import com.duckduckgo.app.browser.pdf.PdfDownloadResult
import com.duckduckgo.app.browser.pdf.PdfDownloadTooltipDataStore
import com.duckduckgo.app.browser.pdf.PdfErrorType
import com.duckduckgo.app.browser.pdf.PdfPageContextRegistry
import com.duckduckgo.app.browser.pdf.PdfPixelName
import com.duckduckgo.app.browser.pdf.PdfRenderDecision
import com.duckduckgo.app.browser.progressbar.ProgressBarUpgradeFeature
import com.duckduckgo.app.browser.refreshpixels.RefreshPixelSender
import com.duckduckgo.app.browser.returnsession.ReturnSessionLandingListener
import com.duckduckgo.app.browser.santize.NonHttpAppLinkChecker
import com.duckduckgo.app.browser.session.WebViewSessionStorage
import com.duckduckgo.app.browser.suggestredirect.RedirectSuggestion
import com.duckduckgo.app.browser.suggestredirect.SuggestRedirectEvaluator
import com.duckduckgo.app.browser.tabs.TabManager
import com.duckduckgo.app.browser.trafficquality.AndroidFeaturesHeaderPlugin.Companion.X_DUCKDUCKGO_ANDROID_HEADER
import com.duckduckgo.app.browser.uilock.BROWSER_UI_LOCK_FEATURE_NAME
import com.duckduckgo.app.browser.uilock.BrowserUiLockFeature
import com.duckduckgo.app.browser.urldisplay.UrlDisplayRepository
import com.duckduckgo.app.browser.viewstate.BrowserViewState
import com.duckduckgo.app.browser.viewstate.CtaViewState
import com.duckduckgo.app.browser.viewstate.FindInPageViewState
import com.duckduckgo.app.browser.viewstate.GlobalLayoutViewState
import com.duckduckgo.app.browser.viewstate.HighlightableButton
import com.duckduckgo.app.browser.viewstate.LoadingViewState
import com.duckduckgo.app.browser.viewstate.PrivacyShieldViewState
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout.Action.LearnMore
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout.Action.LeaveSite
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout.Action.ReportError
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout.Action.VisitSite
import com.duckduckgo.app.browser.webview.SslWarningLayout.Action
import com.duckduckgo.app.cta.db.DismissedCtaDao
import com.duckduckgo.app.cta.model.CtaId
import com.duckduckgo.app.cta.model.CtaId.DAX_DIALOG_NETWORK
import com.duckduckgo.app.cta.model.CtaId.DAX_DIALOG_TRACKERS_FOUND
import com.duckduckgo.app.cta.model.CtaId.DAX_END
import com.duckduckgo.app.cta.model.DismissedCta
import com.duckduckgo.app.cta.ui.BrokenSitePromptDialogCta
import com.duckduckgo.app.cta.ui.Cta
import com.duckduckgo.app.cta.ui.CtaViewModel
import com.duckduckgo.app.cta.ui.DaxDuckAiEndBubbleCta
import com.duckduckgo.app.cta.ui.DaxDuckAiFireButtonContextualCta
import com.duckduckgo.app.cta.ui.DaxEndBubbleCta
import com.duckduckgo.app.cta.ui.DaxFireButtonContextualCta
import com.duckduckgo.app.cta.ui.DaxMainNetworkContextualCta
import com.duckduckgo.app.cta.ui.DaxSerpContextualCta
import com.duckduckgo.app.cta.ui.DaxSiteSuggestionsContextualCta
import com.duckduckgo.app.cta.ui.DaxSubscriptionBubbleCta
import com.duckduckgo.app.cta.ui.DaxTrackersBlockedContextualCta
import com.duckduckgo.app.cta.ui.DaxTryASearchBubbleCta
import com.duckduckgo.app.cta.ui.DaxVisitSiteOptionsBubbleCta
import com.duckduckgo.app.cta.ui.FakeSyncAfterDeviceTransferPrompt
import com.duckduckgo.app.cta.ui.SubscriptionPromoFlow
import com.duckduckgo.app.cta.ui.SubscriptionPromoModalCta
import com.duckduckgo.app.cta.ui.SubscriptionPromoModalDecider
import com.duckduckgo.app.cta.ui.SyncAfterDeviceTransferBubbleCta
import com.duckduckgo.app.fire.fireproofwebsite.data.FireproofWebsiteDao
import com.duckduckgo.app.fire.fireproofwebsite.data.FireproofWebsiteEntity
import com.duckduckgo.app.fire.fireproofwebsite.data.FireproofWebsiteRepositoryImpl
import com.duckduckgo.app.fire.fireproofwebsite.ui.AutomaticFireproofSetting
import com.duckduckgo.app.fire.store.TabVisitedSitesRepository
import com.duckduckgo.app.generalsettings.showonapplaunch.ShowOnAppLaunchOptionHandler
import com.duckduckgo.app.global.db.AppDatabase
import com.duckduckgo.app.global.events.db.UserEventsStore
import com.duckduckgo.app.global.install.AppInstallStore
import com.duckduckgo.app.global.model.MaliciousSiteStatus.PHISHING
import com.duckduckgo.app.global.model.PrivacyShield.MALICIOUS
import com.duckduckgo.app.global.model.PrivacyShield.PROTECTED
import com.duckduckgo.app.global.model.PrivacyShield.UNPROTECTED
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.app.global.model.SiteFactoryImpl
import com.duckduckgo.app.location.data.LocationPermissionsDao
import com.duckduckgo.app.onboarding.CustomAiOnboardingStore
import com.duckduckgo.app.onboarding.FakeContextualOnboardingTimeLimit
import com.duckduckgo.app.onboarding.OnboardingInputScreenLaunchTarget
import com.duckduckgo.app.onboarding.store.AppStage
import com.duckduckgo.app.onboarding.store.AppStage.ESTABLISHED
import com.duckduckgo.app.onboarding.store.OnboardingStore
import com.duckduckgo.app.onboarding.store.UserStageStore
import com.duckduckgo.app.onboarding.ui.page.OnboardingPixelAction
import com.duckduckgo.app.onboarding.ui.page.OnboardingPixelSender
import com.duckduckgo.app.onboarding.ui.page.extendedonboarding.ExtendedOnboardingFeatureToggles
import com.duckduckgo.app.onboarding.ui.page.welcome.DownloadReasonSelection
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.pixels.AppPixelName.DUCK_PLAYER_SETTING_ALWAYS_DUCK_PLAYER
import com.duckduckgo.app.pixels.AppPixelName.DUCK_PLAYER_SETTING_ALWAYS_OVERLAY_YOUTUBE
import com.duckduckgo.app.pixels.AppPixelName.DUCK_PLAYER_SETTING_NEVER_OVERLAY_YOUTUBE
import com.duckduckgo.app.pixels.AppPixelName.ONBOARDING_DAX_CTA_DISMISS_BUTTON
import com.duckduckgo.app.pixels.AppPixelName.ONBOARDING_SEARCH_CUSTOM
import com.duckduckgo.app.pixels.AppPixelName.ONBOARDING_VISIT_SITE_CUSTOM
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_FIRE_BUTTON
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_SEARCH
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_SEARCH_RESULTS
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_TRACKERS_BLOCKED
import com.duckduckgo.app.pixels.OnboardingPixelName.ONBOARDING_VISIT_SITE
import com.duckduckgo.app.privacy.db.NetworkLeaderboardDao
import com.duckduckgo.app.privacy.db.TrackerStatsWriter
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.app.privacy.model.TestingEntity
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.statistics.api.StatisticsUpdater
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.statistics.pixels.Pixel.PixelValues.DAX_INITIAL_CTA
import com.duckduckgo.app.statistics.pixels.Pixel.PixelValues.DAX_SERP_CTA
import com.duckduckgo.app.surrogates.SurrogateResponse
import com.duckduckgo.app.systemsearch.DeviceAppLookup
import com.duckduckgo.app.tabs.model.AggregateTabProvider
import com.duckduckgo.app.tabs.model.DuckAiTabSessionRepository
import com.duckduckgo.app.tabs.model.TabAtomicOperations
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabPageContextRepository
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.store.TabStatsBucketing
import com.duckduckgo.app.trackerdetection.EntityLookup
import com.duckduckgo.app.trackerdetection.model.TrackerStatus
import com.duckduckgo.app.trackerdetection.model.TrackerType
import com.duckduckgo.app.trackerdetection.model.TrackingEvent
import com.duckduckgo.app.usage.search.SearchCountDao
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutExperimentMetrics
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutPrompt
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.autoconsent.api.AutoconsentResult
import com.duckduckgo.autoconsent.impl.pixels.AutoConsentPixel
import com.duckduckgo.autoconsent.impl.pixels.AutoconsentPixelManager
import com.duckduckgo.autofill.api.AutofillCapabilityChecker
import com.duckduckgo.autofill.api.domain.app.LoginCredentials
import com.duckduckgo.autofill.api.email.EmailManager
import com.duckduckgo.autofill.api.passwordgeneration.AutomaticSavedLoginsMonitor
import com.duckduckgo.autofill.impl.AutofillFireproofDialogSuppressor
import com.duckduckgo.brokensite.api.BrokenSitePrompt
import com.duckduckgo.brokensite.api.RefreshPattern
import com.duckduckgo.browser.api.BrowserRefreshTriggerPlugin
import com.duckduckgo.browser.api.UserBrowserProperties
import com.duckduckgo.browser.api.autocomplete.AutoComplete
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteResult
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteDefaultSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteSwitchToTabSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoCompleteSettings
import com.duckduckgo.browser.api.brokensite.BrokenSiteContext
import com.duckduckgo.browser.api.brokensite.BrokenSiteData
import com.duckduckgo.browser.api.brokensite.BrokenSiteReportTriggerPlugin
import com.duckduckgo.browser.api.pdf.PdfPageContext
import com.duckduckgo.browser.api.pdf.PdfPageContextProvider
import com.duckduckgo.browser.api.webviewcompat.WebViewCompatWrapper
import com.duckduckgo.browser.api.wideevents.BrowserInteractionsPlugin
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.browser.ui.autocomplete.AutocompleteHistoryDeleteFeature
import com.duckduckgo.browser.ui.browsermenu.VpnMenuState
import com.duckduckgo.browser.ui.newtab.hatch.NewTabReturnHatchFeature
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.BrowserModeDataProvider
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.InstantSchedulersRule
import com.duckduckgo.common.ui.store.AppTheme
import com.duckduckgo.common.ui.tabs.SwipingTabsFeature
import com.duckduckgo.common.ui.tabs.SwipingTabsFeatureProvider
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DefaultDispatcherProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.baseHost
import com.duckduckgo.common.utils.device.DeviceInfo
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.common.utils.plugins.headers.CustomHeadersProvider
import com.duckduckgo.contentscopescripts.api.ContentScopeScriptsSubscriptionEventPlugin
import com.duckduckgo.downloads.api.DownloadCommand
import com.duckduckgo.downloads.api.DownloadStateListener
import com.duckduckgo.downloads.api.DownloadsRepository
import com.duckduckgo.downloads.api.FileDownloader
import com.duckduckgo.downloads.api.FileDownloader.PendingFileDownload
import com.duckduckgo.downloads.api.NewDownloadState
import com.duckduckgo.downloads.api.model.DownloadItem
import com.duckduckgo.downloads.store.DownloadStatus
import com.duckduckgo.duckchat.api.AskAboutImageResult
import com.duckduckgo.duckchat.api.DuckAiAskActions
import com.duckduckgo.duckchat.api.DuckAiEntryCallback
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckAiHostProvider
import com.duckduckgo.duckchat.api.DuckAiPdfMetadata
import com.duckduckgo.duckchat.api.DuckAiSessionCallback
import com.duckduckgo.duckchat.api.DuckAiSessionExitTrigger
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatHistorySource
import com.duckduckgo.duckchat.api.DuckChatInputModeState
import com.duckduckgo.duckchat.api.InputMode
import com.duckduckgo.duckchat.api.PromoRecordObserver
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState
import com.duckduckgo.duckchat.impl.contextual.PageContextJSHelper
import com.duckduckgo.duckchat.impl.contextual.RealPageContextJSHelper.Companion.PAGE_CONTEXT_FEATURE_NAME
import com.duckduckgo.duckchat.impl.helper.DuckChatJSHelper
import com.duckduckgo.duckchat.impl.helper.NativeAction
import com.duckduckgo.duckchat.impl.helper.RealDuckChatJSHelper.Companion.DUCK_CHAT_FEATURE_NAME
import com.duckduckgo.duckchat.impl.messaging.sync.SyncStatusChangedObserver
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.feature.toggles.api.FakeFeatureToggleFactory
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.feature.toggles.api.Toggle.State
import com.duckduckgo.history.api.HistoryEntry.VisitedPage
import com.duckduckgo.history.api.NavigationHistory
import com.duckduckgo.js.messaging.api.JsCallbackData
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.MALWARE
import com.duckduckgo.newtabpage.api.NtpAfterIdleManager
import com.duckduckgo.newtabpage.impl.pixels.NewTabPixels
import com.duckduckgo.onboarding.api.LinearOnboardingOrchestrator
import com.duckduckgo.onboarding.api.LinearOnboardingState
import com.duckduckgo.privacy.config.api.AmpLinkInfo
import com.duckduckgo.privacy.config.api.AmpLinks
import com.duckduckgo.privacy.config.api.ContentBlocking
import com.duckduckgo.privacy.config.api.TrackingParameters
import com.duckduckgo.privacy.config.impl.features.gpc.RealGpc.Companion.GPC_HEADER
import com.duckduckgo.privacy.config.impl.features.gpc.RealGpc.Companion.GPC_HEADER_VALUE
import com.duckduckgo.privacy.dashboard.api.PrivacyProtectionTogglePlugin
import com.duckduckgo.privacy.dashboard.api.PrivacyToggleOrigin
import com.duckduckgo.privacy.dashboard.api.ui.ToggleReports
import com.duckduckgo.promptscoordinator.api.NewTabPageModalTrigger
import com.duckduckgo.savedsites.api.SavedSitesRepository
import com.duckduckgo.savedsites.api.models.SavedSite.Bookmark
import com.duckduckgo.savedsites.api.models.SavedSite.Favorite
import com.duckduckgo.savedsites.impl.SavedSitesPixelName
import com.duckduckgo.serp.logos.api.SerpLogo
import com.duckduckgo.serp.logos.api.SerpLogos
import com.duckduckgo.site.permissions.api.SitePermissionsManager
import com.duckduckgo.site.permissions.api.SitePermissionsManager.LocationPermissionRequest
import com.duckduckgo.site.permissions.api.SitePermissionsManager.SitePermissionQueryResponse
import com.duckduckgo.site.permissions.api.SitePermissionsManager.SitePermissions
import com.duckduckgo.site.preferences.api.DesktopModeSettings
import com.duckduckgo.site.preferences.impl.RememberDesktopModeFeature
import com.duckduckgo.subscriptions.api.SUBSCRIPTIONS_FEATURE_NAME
import com.duckduckgo.subscriptions.api.SubscriptionPromoCtaShownPlugin
import com.duckduckgo.subscriptions.api.SubscriptionStatus
import com.duckduckgo.subscriptions.api.Subscriptions
import com.duckduckgo.subscriptions.api.SubscriptionsJSHelper
import com.duckduckgo.sync.api.favicons.FaviconsFetchingPrompt
import com.duckduckgo.sync.api.setup.SyncUrlIdentifier
import com.duckduckgo.voice.api.VoiceSearchAvailabilityPixelLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.MockitoAnnotations
import org.mockito.internal.util.DefaultMockingDetails
import org.mockito.kotlin.KArgumentCaptor
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.stub
import org.mockito.kotlin.whenever
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigInteger
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.time.Duration.Companion.seconds
import com.duckduckgo.duckchat.api.PageContextTrigger as Trigger
import com.duckduckgo.mobile.android.R as CommonR

@SuppressLint("DenyListedApi")
@FlowPreview
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowserTabViewModelTest {
    @get:Rule
    var instantTaskExecutorRule = InstantTaskExecutorRule()

    @get:Rule
    val schedulers = InstantSchedulersRule()

    @get:Rule
    var coroutineRule = CoroutineTestRule()

    private val mockEntityLookup: EntityLookup = mock()

    private val mockNetworkLeaderboardDao: NetworkLeaderboardDao = mock()
    private val mockTrackerStatsWriter: TrackerStatsWriter = mock()

    private val mockStatisticsUpdater: StatisticsUpdater = mock()

    private val mockCommandObserver: Observer<Command> = mock()

    private val ctaViewModelMockSettingsStore: SettingsDataStore = mock()

    private val mockSavedSitesRepository: SavedSitesRepository = mock()

    private val mockNavigationHistory: NavigationHistory = mock()

    private val mockLongPressHandler: LongPressHandler = mock()

    private val mockOmnibarConverter: OmnibarEntryConverter = mock()

    private val mockTabRepository: TabRepository = mock()

    private val mockTabAtomicOperations: TabAtomicOperations = mock()

    private val mockAggregateTabProvider: AggregateTabProvider = mock()

    private val webViewSessionStorage: WebViewSessionStorage = mock()

    private val mockFaviconManager: FaviconManager = mock()

    private val mockAddToHomeCapabilityDetector: AddToHomeCapabilityDetector = mock()
    private val mockYouTubeShortcutPrompt: YouTubeShortcutPrompt = mock {
        onBlocking { claimPromptFor(any()) } doReturn false
    }
    private val mockYouTubeShortcutExperimentMetrics: YouTubeShortcutExperimentMetrics = mock()
    private val appCoroutineTestScope = TestScope()

    private val mockDismissedCtaDao: DismissedCtaDao = mock()

    private val mockSearchCountDao: SearchCountDao = mock()

    private val mockAppInstallStore: AppInstallStore = mock()

    private val mockPixel: Pixel = mock()

    private val mockNewTabPixels: NewTabPixels = mock()

    private val mockNewTabPageModalTrigger: NewTabPageModalTrigger = mock()

    private val mockHttpErrorPixels: HttpErrorPixels = mock()

    private val mockAutoconsentPixelManager: AutoconsentPixelManager = mock()

    private val mockOnboardingStore: OnboardingStore = mock()
    private val mockCustomAiOnboardingStore: CustomAiOnboardingStore = mock()
    private val mockOnboardingInputScreenLaunchTarget: OnboardingInputScreenLaunchTarget = mock()

    private val mockAutoCompleteService: AutoCompleteService = mock()

    private val mockAutoCompleteScorer: AutoCompleteScorer = mock()

    private val mockSubscriptionPromoModalDecider: SubscriptionPromoModalDecider = mock()

    private val mockUserStageStore: UserStageStore = mock()

    private val mockContentBlocking: ContentBlocking = mock()

    private val mockNavigationAwareLoginDetector: NavigationAwareLoginDetector = mock()

    private val mockUserEventsStore: UserEventsStore = mock()

    private val mockFileDownloader: FileDownloader = mock()

    private val fireproofDialogsEventHandler: FireproofDialogsEventHandler = mock()

    private val mockEmailManager: EmailManager = mock()

    private val mockSpecialUrlDetector: SpecialUrlDetector = mock()

    private val mockSyncUrlIdentifier: SyncUrlIdentifier = mock()

    private val mockAppLinksHandler: AppLinksHandler = mock()

    private val mockAmpLinks: AmpLinks = mock()

    private val mockTrackingParameters: TrackingParameters = mock()

    private val mockDownloadCallback: DownloadStateListener = mock()

    private val voiceSearchPixelLogger: VoiceSearchAvailabilityPixelLogger = mock()

    private val mockSettingsDataStore: SettingsDataStore = mock()
    private val mockUrlDisplayRepository: UrlDisplayRepository = mock()

    private val mockAutoCompleteSettings: AutoCompleteSettings = mock()

    private val mockAdClickManager: AdClickManager = mock()

    private val mockUserAllowListRepository: UserAllowListRepository = mock()

    private val mockBrokenSiteContext: BrokenSiteContext = mock()

    private val mockFileChooserCallback: ValueCallback<Array<Uri>> = mock()

    private val mockDuckPlayer: DuckPlayer = mock()
    private val mockStandardizedLeadingIconToggle: StandardizedLeadingIconFeatureToggle = mock()

    private val mockDuckAiFeatureState: DuckAiFeatureState = mock()
    private val mockDuckChatInputModeState: DuckChatInputModeState = mock()

    private val mockInputModeCapability = MutableStateFlow(NativeInputState.InputMode.SEARCH_ONLY)

    private val mockDuckAiContextualModeFlow = MutableStateFlow(false)

    private val mockVpnMenuStateProvider: VpnMenuStateProvider = mock()

    private val mockHasPendingTabLaunchFlow = MutableStateFlow(false)

    private val mockHasPendingDuckAiOpenFlow = MutableStateFlow(false)

    private val mockAppBuildConfig: AppBuildConfig = mock()

    private val mockDuckDuckGoUrlDetector: DuckDuckGoUrlDetector = mock()

    private val mockPagesSettingPlugin: PluginPoint<DuckPlayerPageSettingsPlugin> = mock()

    private val mockShowOnAppLaunchHandler: ShowOnAppLaunchOptionHandler = mock()

    private val mockPageLoadWideEvent: PageLoadWideEvent = mock()
    private val mockQueryUrlPredictor: QueryUrlPredictor = mock()

    private val lazyFaviconManager = lazy { mockFaviconManager }

    private lateinit var mockAutoCompleteApi: AutoComplete

    private lateinit var ctaViewModel: CtaViewModel

    private val commandCaptor = argumentCaptor<Command>()

    private val appLinkCaptor = argumentCaptor<() -> Unit>()

    private lateinit var db: AppDatabase

    private lateinit var testee: BrowserTabViewModel

    private var browserMode: BrowserMode = BrowserMode.REGULAR

    private lateinit var fireproofWebsiteDao: FireproofWebsiteDao

    private lateinit var locationPermissionsDao: LocationPermissionsDao

    private lateinit var accessibilitySettingsDataStore: AccessibilitySettingsDataStore

    private val context: Context = RuntimeEnvironment.getApplication()

    private val selectedTabLiveData = MutableLiveData<TabEntity>()

    private val tabsLiveData = MutableLiveData<List<TabEntity>>()

    private val loginEventLiveData = MutableLiveData<LoginDetected>()

    private val fireproofDialogsEventHandlerLiveData = MutableLiveData<FireproofDialogsEventHandler.Event>()

    private val dismissedCtaDaoChannel = Channel<List<DismissedCta>>()

    private val childClosedTabsSharedFlow = MutableSharedFlow<String>()

    private val childClosedTabsFlow = childClosedTabsSharedFlow.asSharedFlow()

    private val emailStateFlow = MutableStateFlow(false)

    private val bookmarksListFlow = Channel<List<Bookmark>>()

    private val favoriteListFlow = Channel<List<Favorite>>()

    private val autofillCapabilityChecker: FakeCapabilityChecker = FakeCapabilityChecker(enabled = false)

    private val autofillFireproofDialogSuppressor: AutofillFireproofDialogSuppressor = mock()

    private val automaticSavedLoginsMonitor: AutomaticSavedLoginsMonitor = mock()

    private val mockDeviceInfo: DeviceInfo = mock()

    private val mockOnboardingPixelSender: OnboardingPixelSender = mock()

    private val fakeSyncAfterDeviceTransferPrompt = FakeSyncAfterDeviceTransferPrompt()

    private val mockSitePermissionsManager: SitePermissionsManager = mock()

    private val cameraHardwareChecker: CameraHardwareChecker = mock()

    private val mockEnabledToggle: Toggle = mock { on { it.isEnabled() } doReturn true }

    private val mockDisabledToggle: Toggle =
        mock {
            on { it.isEnabled() } doReturn false
        }

    private val subscriptions: Subscriptions = mock()

    private val refreshPixelSender: RefreshPixelSender = mock()

    private val mockFaviconFetchingPrompt: FaviconsFetchingPrompt = mock()
    private val mockSSLCertificatesFeature: SSLCertificatesFeature = mock()
    private val mockBypassedSSLCertificatesRepository: BypassedSSLCertificatesRepository = mock()
    private val mockExtendedOnboardingFeatureToggles: ExtendedOnboardingFeatureToggles = mock()
    private val mockUserBrowserProperties: UserBrowserProperties = mock()
    private val protectionTogglePlugin = FakePrivacyProtectionTogglePlugin()
    private val protectionTogglePluginPoint = FakePluginPoint(protectionTogglePlugin)
    private var fakeAndroidConfigBrowserFeature = FakeFeatureToggleFactory.create(AndroidBrowserConfigFeature::class.java)
    private val fakeCustomTabsFeature = FakeFeatureToggleFactory.create(CustomTabsFeature::class.java)
    private val fakeAppLinkFeature = FakeFeatureToggleFactory.create(AppLinkFeature::class.java)
    private val fakeCustomHeadersPlugin = FakeCustomHeadersProvider(emptyMap())
    private val mockToggleReports: ToggleReports = mock()
    private val mockBrokenSitePrompt: BrokenSitePrompt = mock()
    private val mockTabStatsBucketing: TabStatsBucketing = mock()
    private val mockNtpAfterIdleManager: NtpAfterIdleManager = mock()
    private val mockReturnSessionLandingListener: ReturnSessionLandingListener = mock()
    private val mockBrowserInteractionsPlugins: PluginPoint<BrowserInteractionsPlugin> = mock()
    private val mockDuckAiTabSessionRepository: DuckAiTabSessionRepository = mock()
    private val browserRefreshTriggerFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val browserRefreshTriggerPlugin: BrowserRefreshTriggerPlugin = mock {
        on { observeRefreshRequests() } doReturn browserRefreshTriggerFlow
    }
    private val mockBrowserRefreshTriggerPlugins: PluginPoint<BrowserRefreshTriggerPlugin> = mock {
        on { getPlugins() } doReturn listOf(browserRefreshTriggerPlugin)
    }
    private val mockAdBlockingOmnibarAnimationProvider: AdBlockingOmnibarAnimationProvider = mock {
        onBlocking { getAnimation(any(), any()) } doReturn AdBlockingAnimation.Skip
    }
    private val brokenSiteReportTriggerFlow = MutableSharedFlow<BrokenSiteData.ReportFlow>(extraBufferCapacity = 1)
    private val brokenSiteReportTriggerPlugin: BrokenSiteReportTriggerPlugin = mock {
        on { observeReportRequests() } doReturn brokenSiteReportTriggerFlow
    }
    private val mockBrokenSiteReportTriggerPlugins: PluginPoint<BrokenSiteReportTriggerPlugin> = mock {
        on { getPlugins() } doReturn listOf(brokenSiteReportTriggerPlugin)
    }
    private val mockDuckChatJSHelper: DuckChatJSHelper = mock()
    private val swipingTabsFeature = FakeFeatureToggleFactory.create(SwipingTabsFeature::class.java)
    private val swipingTabsFeatureProvider = SwipingTabsFeatureProvider(swipingTabsFeature)
    private val voiceSessionEndTriggerFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)
    private val mockDuckChat: DuckChat = mock {
        on { observeTriggerVoiceChatSessionEnd() } doReturn voiceSessionEndTriggerFlow
    }
    private val mockDuckAiHostProvider: DuckAiHostProvider = mock()
    private val mockSyncStatusChangedObserver: SyncStatusChangedObserver = mock()
    private val syncStatusChangedEventsFlow = MutableSharedFlow<JSONObject>()
    private val promoRecordChangedEventsFlow = MutableSharedFlow<SubscriptionEventData>()
    private val mockPromoRecordObserver: PromoRecordObserver = mock {
        on { promoRecordChangedEvents } doReturn promoRecordChangedEventsFlow
    }
    private val subscriptionStatusFlow = MutableSharedFlow<SubscriptionStatus>()
    private val mockHistory: NavigationHistory = mock()
    private val pdfPageContextProvider: PdfPageContextProvider = mock()
    private val pdfPageContextRegistry: PdfPageContextRegistry = mock()
    private val pdfPageContextResolver: com.duckduckgo.duckchat.api.DuckAiPdfPageContext = mock()
    private val mockPageContextJSHelper: PageContextJSHelper = mock()
    private val mockTabPageContextRepository: TabPageContextRepository = mock()

    private val defaultBrowserPromptsExperimentShowPopupMenuItemFlow = MutableStateFlow(false)
    private val mockAdditionalDefaultBrowserPrompts: AdditionalDefaultBrowserPrompts = mock()
    val mockStack: WebBackForwardList = mock()

    private val mockSiteErrorHandler: StringSiteErrorHandler = mock()
    private val mockSiteHttpErrorHandler: HttpCodeSiteErrorHandler = mock()
    private val mockSubscriptionsJSHelper: SubscriptionsJSHelper = mock()
    private val fakeBufferedSubscriptionBridgeRepliesFeature = FakeFeatureToggleFactory.create(BufferedSubscriptionBridgeRepliesFeature::class.java)
    private val tabManager: TabManager = mock()
    private val mockOmnibarFeatureRepository: OmnibarRepository = mock()

    private val mockAddressDisplayFormatter: AddressDisplayFormatter by lazy {
        mock {
            on { getShortUrl(any()) } doAnswer { invocation ->
                val url = invocation.getArgument<String>(0)
                if (url.startsWith("duck://player")) {
                    "Duck Player"
                } else {
                    url.toUri().baseHost ?: url
                }
            }
        }
    }

    private val mockAddressBarTrackersAnimationManager: AddressBarTrackersAnimationManager = mock()

    private val nonHttpAppLinkChecker: NonHttpAppLinkChecker = mock()

    private val exampleUrl = "http://example.com"
    private val shortExampleUrl = "example.com"
    private val duckChatURL = "https://duckduckgo.com/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5"
    private val duckChatAutoPromptURL = "$duckChatURL&prompt=1"

    private val selectedTab = TabEntity("TAB_ID", exampleUrl, position = 0, sourceTabId = "TAB_ID_SOURCE")
    private val flowSelectedTab = MutableStateFlow(selectedTab)
    private val isFullSiteAddressEnabledFlow = MutableStateFlow(true)

    private val mockWebViewCompatWrapper: WebViewCompatWrapper = mock()

    private val mockWebView: WebView = mock()

    private val mockDeviceAppLookup: DeviceAppLookup = mock()

    private lateinit var fakeContentScopeScriptsSubscriptionEventPluginPoint: FakeContentScopeScriptsSubscriptionEventPluginPoint
    private var fakeBrowserUiLockFeature = FakeFeatureToggleFactory.create(BrowserUiLockFeature::class.java)
    private var fakeFaviconFetchingFixFeature = FakeFeatureToggleFactory.create(FaviconFetchingFixFeature::class.java)
    private var fakeProgressBarUpgradeFeature = FakeFeatureToggleFactory.create(ProgressBarUpgradeFeature::class.java)
    private val fakeAutocompleteHistoryDeleteFeature = FakeFeatureToggleFactory.create(AutocompleteHistoryDeleteFeature::class.java)
    private val fakeAutocompleteSpeedFeature = FakeFeatureToggleFactory.create(AutocompleteSpeedFeature::class.java)
    private var suggestQueryTiming: SuggestQueryTiming? = null
    private val fakeCurrentTimeProvider = object : CurrentTimeProvider {
        override fun elapsedRealtime(): Long = coroutineRule.testDispatcher.scheduler.currentTime
        override fun currentTimeMillis(): Long = coroutineRule.testDispatcher.scheduler.currentTime
        override fun localDateTimeNow(): LocalDateTime = LocalDateTime.now()
    }
    private val fakeNewTabReturnHatchFeature = FakeFeatureToggleFactory.create(NewTabReturnHatchFeature::class.java)
    private val mockDesktopModeSettings: DesktopModeSettings = mock()
    private val fakeRememberDesktopModeFeature = FakeFeatureToggleFactory.create(RememberDesktopModeFeature::class.java)
    private val fakeWarningPageCallbackGuardFeature = FakeFeatureToggleFactory.create(WarningPageCallbackGuardFeature::class.java)
    private val fakePageLoadFeature = FakeFeatureToggleFactory.create(PageLoadFeature::class.java, ioDispatcher = coroutineRule.testDispatcher)
    private val mockSuggestRedirectEvaluator: SuggestRedirectEvaluator = mock()
    private val mockBadUrlErrorPageWideEvent: BadUrlErrorPageWideEvent = mock()
    private val mockDuckAiEntryCallback: DuckAiEntryCallback = mock()
    private val mockDuckAiSessionCallback: DuckAiSessionCallback = mock()
    private val mockDuckAiAskActions: DuckAiAskActions = mock()
    private val mockBrowserMenuAcknowledgement: BrowserMenuAcknowledgement = mock()
    private val appMenuHighlight = MutableStateFlow(false)
    private val tabMenuHighlights = mapOf("abc" to MutableStateFlow(false), "other" to MutableStateFlow(false))
    private val appMenuHighlightPlugin = object : BrowserMenuHighlightPlugin {
        override fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean> =
            if (mode == BrowserViewMode.Browser) appMenuHighlight else flowOf(false)
    }
    private val tabMenuHighlightPlugin = object : BrowserMenuHighlightPlugin {
        override fun isHighlighted(tabId: String, mode: BrowserViewMode): Flow<Boolean> =
            if (mode == BrowserViewMode.CustomTab) flowOf(false) else tabMenuHighlights[tabId] ?: flowOf(false)
    }
    private val mockInlinePdfHandler: InlinePdfHandler = mock()
    private val mockPdfDownloadTooltipDataStore: PdfDownloadTooltipDataStore = mock()
    private val mockCachedFileDownloader: CachedFileDownloader = mock()
    private val mockNewDownloadState: NewDownloadState = mock()
    private val mockDownloadsRepository: DownloadsRepository = mock()
    private val mockSerpLogos: SerpLogos = mock()
    private val mockTabVisitedSitesRepository: TabVisitedSitesRepository = mock()
    private val favouriteLogoFlow = MutableStateFlow<String?>(null)
    private val mockAppTheme: AppTheme = mock { on { isLightModeEnabled() } doReturn true }

    @Before
    fun before() =
        runTest {
            MockitoAnnotations.openMocks(this)

            // Register MIME types needed by file chooser tests (Robolectric's MimeTypeMap is empty by default)
            val mimeTypeMap = android.webkit.MimeTypeMap.getSingleton()
            org.robolectric.Shadows.shadowOf(mimeTypeMap).addExtensionMimeTypeMapping("doc", "application/msword")
            org.robolectric.Shadows.shadowOf(
                mimeTypeMap,
            ).addExtensionMimeTypeMapping("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
            org.robolectric.Shadows.shadowOf(mimeTypeMap).addExtensionMimeTypeMapping("pdf", "application/pdf")
            org.robolectric.Shadows.shadowOf(mimeTypeMap).addExtensionMimeTypeMapping("jpeg", "image/jpeg")
            org.robolectric.Shadows.shadowOf(mimeTypeMap).addExtensionMimeTypeMapping("jpg", "image/jpeg")

            swipingTabsFeature.self().setRawStoredState(State(enable = true))
            swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))
            fakeAutocompleteHistoryDeleteFeature.self().setRawStoredState(State(enable = true))

            fakeRememberDesktopModeFeature.self().setRawStoredState(State(enable = true))

            fakeCustomTabsFeature.handleTrustedCallersNonHttpLinks().setRawStoredState(State(enable = true))

            whenever(mockDuckChatJSHelper.enrichPageContextIfPossible(any(), any())).thenAnswer { it.getArgument<String>(1) }
            whenever(mockDuckChatJSHelper.localModelEvents(any(), any())).thenReturn(emptyFlow())
            whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.NotApplicable)
            whenever(mockPdfDownloadTooltipDataStore.canShow()).thenReturn(false)

            db =
                Room
                    .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            fireproofWebsiteDao = db.fireproofWebsiteDao()
            locationPermissionsDao = db.locationPermissionsDao()

            val tabRepositoryProvider: BrowserModeDataProvider<TabRepository> = mock()
            whenever(tabRepositoryProvider.forMode(BrowserMode.REGULAR)).thenReturn(mockTabRepository)
            whenever(tabRepositoryProvider.forMode(BrowserMode.FIRE)).thenReturn(mockTabRepository)

            mockAutoCompleteApi =
                AutoCompleteApi(
                    mockAutoCompleteService,
                    mockSavedSitesRepository,
                    mockNavigationHistory,
                    mockAutoCompleteScorer,
                    tabRepositoryProvider,
                    BrowserMode.REGULAR,
                    fakeAutocompleteSpeedFeature,
                    mockDuckChat,
                    mockHistory,
                    DefaultDispatcherProvider(),
                    mockPixel,
                    mockDeviceAppLookup,
                    coroutineRule.testScope,
                    AutoComplete.Config(),
                    isOmnibar = true,
                )
            val fireproofWebsiteRepositoryImpl =
                FireproofWebsiteRepositoryImpl(
                    fireproofWebsiteDao,
                    coroutineRule.testDispatcherProvider,
                    lazyFaviconManager,
                )

            whenever(mockDuckPlayer.observeUserPreferences()).thenReturn(flowOf(UserPreferences(false, Disabled)))
            whenever(mockDismissedCtaDao.dismissedCtas()).thenReturn(dismissedCtaDaoChannel.consumeAsFlow())
            whenever(mockTabRepository.flowTabs).thenReturn(flowOf(emptyList()))
            whenever(mockTabRepository.getTabs()).thenReturn(emptyList())
            whenever(mockTabRepository.flowSelectedTab).thenReturn(flowSelectedTab)
            whenever(mockTabRepository.liveTabs).thenReturn(tabsLiveData)
            whenever(mockAggregateTabProvider.observe()).thenReturn(flowOf(emptyList()))
            whenever(mockEmailManager.signedInFlow()).thenReturn(emailStateFlow.asStateFlow())
            whenever(mockSavedSitesRepository.getFavorites()).thenReturn(favoriteListFlow.consumeAsFlow())
            whenever(mockSavedSitesRepository.getBookmarks()).thenReturn(bookmarksListFlow.consumeAsFlow())
            whenever(mockSettingsDataStore.automaticFireproofSetting).thenReturn(AutomaticFireproofSetting.ASK_EVERY_TIME)
            whenever(mockSettingsDataStore.omnibarType).thenReturn(OmnibarType.SINGLE_TOP)
            whenever(mockSettingsDataStore.showTrackersCountInAddressBar).thenReturn(true)
            whenever(mockUrlDisplayRepository.isFullUrlEnabled).then { isFullSiteAddressEnabledFlow }
            whenever(mockSSLCertificatesFeature.allowBypass()).thenReturn(mockEnabledToggle)
            whenever(subscriptions.shouldLaunchSubscriptionForUrl(any())).thenReturn(false)
            whenever(mockCustomAiOnboardingStore.isEnabled()).thenReturn(false)
            whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoUrl(any())).thenReturn(false)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie(any())).thenReturn(false)
            whenever(mockDuckPlayer.isDuckPlayerUri(anyString())).thenReturn(false)
            whenever(mockDuckPlayer.getDuckPlayerState()).thenReturn(ENABLED)
            val mockFeatureToggle: com.duckduckgo.feature.toggles.api.Toggle = mock()
            whenever(mockFeatureToggle.isEnabled()).thenReturn(false)
            whenever(mockStandardizedLeadingIconToggle.self()).thenReturn(mockFeatureToggle)
            whenever(mockSitePermissionsManager.hasSitePermanentPermission(any(), any())).thenReturn(false)
            whenever(mockToggleReports.shouldPrompt()).thenReturn(false)
            whenever(subscriptions.isEligible()).thenReturn(false)
            whenever(mockSubscriptionPromoModalDecider.isSubscriptionCtaAvailable()).thenReturn(false)
            whenever(mockExtendedOnboardingFeatureToggles.subscriptionPromoModalCta()).thenReturn(mockDisabledToggle)
            whenever(mockExtendedOnboardingFeatureToggles.subscriptionPromoModalCtaExistingUsers()).thenReturn(mockDisabledToggle)
            whenever(mockExtendedOnboardingFeatureToggles.freeTrialCopy()).thenReturn(mockDisabledToggle)
            whenever(mockDuckAiFeatureState.showPopupMenuShortcut).thenReturn(MutableStateFlow(false))
            whenever(mockDuckAiFeatureState.showContextualMode).thenReturn(mockDuckAiContextualModeFlow)
            whenever(mockDuckAiFeatureState.nativeDuckAiSidebar).thenReturn(MutableStateFlow(false))
            whenever(mockDuckChatInputModeState.inputModeCapability).thenReturn(mockInputModeCapability)
            whenever(mockVpnMenuStateProvider.getVpnMenuState()).thenReturn(flowOf(VpnMenuState.Hidden))
            whenever(nonHttpAppLinkChecker.isPermitted(anyOrNull())).thenReturn(true)
            whenever(mockAddressBarTrackersAnimationManager.shouldShowAnimation(anyOrNull(), anyOrNull())).thenReturn(true)

            ctaViewModel =
                CtaViewModel(
                    appInstallStore = mockAppInstallStore,
                    pixel = mockPixel,
                    subscriptionPromoModalDecider = mockSubscriptionPromoModalDecider,
                    dismissedCtaDao = mockDismissedCtaDao,
                    userAllowListRepository = mockUserAllowListRepository,
                    settingsDataStore = ctaViewModelMockSettingsStore,
                    onboardingStore = mockOnboardingStore,
                    customAiOnboarding = mockCustomAiOnboardingStore,
                    userStageStore = mockUserStageStore,
                    aggregateTabProvider = mockAggregateTabProvider,
                    dispatchers = coroutineRule.testDispatcherProvider,
                    duckDuckGoUrlDetector = DuckDuckGoUrlDetectorImpl(),
                    extendedOnboardingFeatureToggles = mockExtendedOnboardingFeatureToggles,
                    subscriptions = subscriptions,
                    duckPlayer = mockDuckPlayer,
                    brokenSitePrompt = mockBrokenSitePrompt,
                    subscriptionPromoCtaShownPlugins = mock<PluginPoint<SubscriptionPromoCtaShownPlugin>> {
                        on { getPlugins() } doReturn emptyList()
                    },
                    duckChat = mockDuckChat,
                    appTheme = mockAppTheme,
                    deviceInfo = mockDeviceInfo,
                    coroutineScope = coroutineRule.testScope,
                    linearOnboardingOrchestrator = mock<LinearOnboardingOrchestrator> {
                        on { state } doReturn MutableStateFlow(LinearOnboardingState.NotStarted)
                    },
                    onboardingPixelSender = mockOnboardingPixelSender,
                    contextualOnboardingTimeLimit = FakeContextualOnboardingTimeLimit(),
                    contextualCtaSuppressorPlugins = mock(),
                    syncAfterDeviceTransferPrompt = fakeSyncAfterDeviceTransferPrompt,
                )

            accessibilitySettingsDataStore = AccessibilitySettingsSharedPreferences(context)

            whenever(mockOmnibarConverter.convertQueryToUrl(any(), any(), any(), any())).thenReturn("duckduckgo.com")
            whenever(mockTabRepository.liveSelectedTab).thenReturn(selectedTabLiveData)
            whenever(mockNavigationAwareLoginDetector.loginEventLiveData).thenReturn(loginEventLiveData)
            whenever(mockTabRepository.retrieveSiteData(any())).thenReturn(MutableLiveData())
            whenever(mockTabRepository.childClosedTabs).thenReturn(childClosedTabsFlow)
            whenever(mockAppInstallStore.installTimestamp).thenReturn(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1))
            whenever(mockUserAllowListRepository.isDomainInUserAllowList(anyString())).thenReturn(false)
            whenever(mockUserAllowListRepository.domainsInUserAllowListFlow()).thenReturn(flowOf(emptyList()))
            whenever(mockContentBlocking.isAnException(anyString())).thenReturn(false)
            whenever(fireproofDialogsEventHandler.event).thenReturn(fireproofDialogsEventHandlerLiveData)
            whenever(cameraHardwareChecker.hasCameraHardware()).thenReturn(true)
            whenever(mockAppBuildConfig.buildType).thenReturn("debug")
            whenever(mockDuckPlayer.observeUserPreferences()).thenReturn(flowOf(UserPreferences(false, AlwaysAsk)))
            whenever(mockAdditionalDefaultBrowserPrompts.showSetAsDefaultPopupMenuItem).thenReturn(
                defaultBrowserPromptsExperimentShowPopupMenuItemFlow,
            )

            fakeContentScopeScriptsSubscriptionEventPluginPoint = FakeContentScopeScriptsSubscriptionEventPluginPoint()

            whenever(mockDuckAiHostProvider.getHost()).thenReturn("duck.ai")
            whenever(mockDuckChat.getDuckChatUrl(any(), any(), any())).thenReturn(duckChatURL)
            whenever(mockDuckChat.isChatHistoryAvailable()).thenReturn(false)
            whenever(mockQueryUrlPredictor.isReady()).thenReturn(true)
            whenever(mockSyncStatusChangedObserver.syncStatusChangedEvents).thenReturn(syncStatusChangedEventsFlow)
            whenever(subscriptions.getSubscriptionStatusFlow()).thenReturn(subscriptionStatusFlow)

            // SERP favourite logo mocks
            whenever(mockSerpLogos.favouriteSerpEasterEggLogoUrlFlow).thenReturn(favouriteLogoFlow)

            initialiseViewModel()

            val mockWebHistoryItem: WebHistoryItem = mock()
            whenever(mockWebHistoryItem.title).thenReturn("title")
            whenever(mockWebHistoryItem.url).thenReturn(exampleUrl)
            whenever(mockStack.getItemAtIndex(any())).thenReturn(mockWebHistoryItem)
        }

    private fun initialiseViewModel(
        viewModelDispatchers: DispatcherProvider = coroutineRule.testDispatcherProvider,
        loadData: Boolean = true,
    ) {
        // Detach the previous instance's command observer before creating a new VM, so tests that
        // call initialiseViewModel() more than once (e.g. to swap browserMode mid-test) don't leave
        // a stale VM attached to mockCommandObserver and emitting unexpected commands.
        val previousTestee = if (::testee.isInitialized) testee else null
        previousTestee?.command?.removeObserver(mockCommandObserver)

        val siteFactory =
            SiteFactoryImpl(
                mockEntityLookup,
                mockContentBlocking,
                mockUserAllowListRepository,
                mockBypassedSSLCertificatesRepository,
                coroutineRule.testScope,
                coroutineRule.testDispatcherProvider,
                DuckDuckGoUrlDetectorImpl(),
                mockDuckPlayer,
                mockStandardizedLeadingIconToggle,
            )

        val fireproofWebsiteRepositoryImpl =
            FireproofWebsiteRepositoryImpl(
                fireproofWebsiteDao,
                coroutineRule.testDispatcherProvider,
                lazyFaviconManager,
            )

        testee =
            BrowserTabViewModel(
                pdfPageContextProvider = pdfPageContextProvider,
                pdfPageContextRegistry = pdfPageContextRegistry,
                pdfPageContextResolver = pdfPageContextResolver,
                statisticsUpdater = mockStatisticsUpdater,
                queryUrlConverter = mockOmnibarConverter,
                duckDuckGoUrlDetector = DuckDuckGoUrlDetectorImpl(),
                siteFactory = siteFactory,
                tabRepository = mockTabRepository,
                tabAtomicOperations = mockTabAtomicOperations,
                newTabReturnHatchFeature = fakeNewTabReturnHatchFeature,
                userAllowListRepository = mockUserAllowListRepository,
                networkLeaderboardDao = mockNetworkLeaderboardDao,
                autoComplete = mockAutoCompleteApi,
                appSettingsPreferencesStore = ctaViewModelMockSettingsStore,
                longPressHandler = mockLongPressHandler,
                webViewSessionStorage = webViewSessionStorage,
                specialUrlDetector = mockSpecialUrlDetector,
                faviconManager = mockFaviconManager,
                addToHomeCapabilityDetector = mockAddToHomeCapabilityDetector,
                ctaViewModel = ctaViewModel,
                searchCountDao = mockSearchCountDao,
                pixel = mockPixel,
                dispatchers = viewModelDispatchers,
                fireproofWebsiteRepository = fireproofWebsiteRepositoryImpl,
                savedSitesRepository = mockSavedSitesRepository,
                navigationAwareLoginDetector = mockNavigationAwareLoginDetector,
                userEventsStore = mockUserEventsStore,
                fileDownloader = mockFileDownloader,
                fireproofDialogsEventHandler = fireproofDialogsEventHandler,
                emailManager = mockEmailManager,
                appCoroutineScope = appCoroutineTestScope,
                appLinksHandler = mockAppLinksHandler,
                contentBlocking = mockContentBlocking,
                accessibilitySettingsDataStore = accessibilitySettingsDataStore,
                ampLinks = mockAmpLinks,
                downloadCallback = mockDownloadCallback,
                trackingParameters = mockTrackingParameters,
                settingsDataStore = mockSettingsDataStore,
                urlDisplayRepository = mockUrlDisplayRepository,
                adClickManager = mockAdClickManager,
                autofillCapabilityChecker = autofillCapabilityChecker,
                autofillFireproofDialogSuppressor = autofillFireproofDialogSuppressor,
                automaticSavedLoginsMonitor = automaticSavedLoginsMonitor,
                device = mockDeviceInfo,
                sitePermissionsManager = mockSitePermissionsManager,
                cameraHardwareChecker = cameraHardwareChecker,
                androidBrowserConfig = fakeAndroidConfigBrowserFeature,
                customTabsFeature = fakeCustomTabsFeature,
                appLinkFeature = fakeAppLinkFeature,
                faviconsFetchingPrompt = mockFaviconFetchingPrompt,
                subscriptions = subscriptions,
                sslCertificatesFeature = mockSSLCertificatesFeature,
                bypassedSSLCertificatesRepository = mockBypassedSSLCertificatesRepository,
                userBrowserProperties = mockUserBrowserProperties,
                history = mockNavigationHistory,
                newTabPixels = lazy { mockNewTabPixels },
                httpErrorPixels = lazy { mockHttpErrorPixels },
                duckPlayer = mockDuckPlayer,
                duckChat = mockDuckChat,
                duckAiHostProvider = mockDuckAiHostProvider,
                syncUrlIdentifier = mockSyncUrlIdentifier,
                duckAiFeatureState = mockDuckAiFeatureState,
                duckChatInputModeState = mockDuckChatInputModeState,
                duckPlayerJSHelper =
                DuckPlayerJSHelper(
                    mockDuckPlayer,
                    mockAppBuildConfig,
                    mockPixel,
                    mockDuckDuckGoUrlDetector,
                    mockPagesSettingPlugin,
                ),
                duckChatJSHelper = mockDuckChatJSHelper,
                refreshPixelSender = refreshPixelSender,
                privacyProtectionTogglePlugin = protectionTogglePluginPoint,
                showOnAppLaunchOptionHandler = mockShowOnAppLaunchHandler,
                customHeadersProvider = fakeCustomHeadersPlugin,
                toggleReports = mockToggleReports,
                brokenSitePrompt = mockBrokenSitePrompt,
                tabStatsBucketing = mockTabStatsBucketing,
                additionalDefaultBrowserPrompts = mockAdditionalDefaultBrowserPrompts,
                swipingTabsFeature = swipingTabsFeatureProvider,
                siteErrorHandler = mockSiteErrorHandler,
                siteHttpErrorHandler = mockSiteHttpErrorHandler,
                subscriptionsJSHelper = mockSubscriptionsJSHelper,
                bufferedSubscriptionBridgeRepliesFeature = fakeBufferedSubscriptionBridgeRepliesFeature,
                tabManager = tabManager,
                addressDisplayFormatter = mockAddressDisplayFormatter,
                autoCompleteSettings = mockAutoCompleteSettings,
                nonHttpAppLinkChecker = nonHttpAppLinkChecker,
                vpnMenuStateProvider = mockVpnMenuStateProvider,
                webViewCompatWrapper = mockWebViewCompatWrapper,
                addressBarTrackersAnimationManager = mockAddressBarTrackersAnimationManager,
                autoconsentPixelManager = mockAutoconsentPixelManager,
                omnibarRepository = mockOmnibarFeatureRepository,
                contentScopeScriptsSubscriptionEventPluginPoint = fakeContentScopeScriptsSubscriptionEventPluginPoint,
                syncStatusChangedObserver = mockSyncStatusChangedObserver,
                promoRecordObserver = mockPromoRecordObserver,
                pageContextJSHelper = mockPageContextJSHelper,
                tabPageContextRepository = mockTabPageContextRepository,
                serpLogos = mockSerpLogos,
                tabVisitedSitesRepository = mockTabVisitedSitesRepository,
                pageLoadWideEvent = mockPageLoadWideEvent,
                queryUrlPredictor = mockQueryUrlPredictor,
                browserUiLockFeature = fakeBrowserUiLockFeature,
                progressBarUpgradeFeature = fakeProgressBarUpgradeFeature,
                faviconFetchingFixFeature = fakeFaviconFetchingFixFeature,
                ntpAfterIdleManager = mockNtpAfterIdleManager,
                returnSessionLandingListener = mockReturnSessionLandingListener,
                browserInteractionsPlugins = mockBrowserInteractionsPlugins,
                duckAiTabSessionRepository = mockDuckAiTabSessionRepository,
                browserRefreshTriggerPlugins = mockBrowserRefreshTriggerPlugins,
                brokenSiteReportTriggerPlugins = mockBrokenSiteReportTriggerPlugins,
                inlinePdfHandler = mockInlinePdfHandler,
                pdfDownloadTooltipDataStore = mockPdfDownloadTooltipDataStore,
                cachedFileDownloader = mockCachedFileDownloader,
                newDownloadState = mockNewDownloadState,
                downloadsRepository = mockDownloadsRepository,
                onboardingStore = mockOnboardingStore,
                autocompleteHistoryDeleteFeature = fakeAutocompleteHistoryDeleteFeature,
                customAiOnboardingStore = mockCustomAiOnboardingStore,
                onboardingInputScreenLaunchTarget = mockOnboardingInputScreenLaunchTarget,
                browserMode = browserMode,
                desktopModeSettings = mockDesktopModeSettings,
                rememberDesktopModeFeature = fakeRememberDesktopModeFeature,
                adBlockingOmnibarAnimationProvider = mockAdBlockingOmnibarAnimationProvider,
                newTabPageModalPresenterRegistry = NewTabPageModalPresenterRegistry(),
                newTabPageModalTrigger = mockNewTabPageModalTrigger,
                suggestRedirectEvaluator = mockSuggestRedirectEvaluator,
                badUrlErrorPageWideEvent = mockBadUrlErrorPageWideEvent,
                duckAiSessionCallback = mockDuckAiSessionCallback,
                duckAiEntryCallback = lazy { mockDuckAiEntryCallback },
                browserMenuAcknowledgement = mockBrowserMenuAcknowledgement,
                browserMenuHighlight = RealBrowserMenuHighlight(
                    object : PluginPoint<BrowserMenuHighlightPlugin> {
                        override fun getPlugins() = listOf(appMenuHighlightPlugin, tabMenuHighlightPlugin)
                    },
                ),
                currentTimeProvider = fakeCurrentTimeProvider,
                trackerStatsWriter = mockTrackerStatsWriter,
                suggestQueryTimingProvider = object : SuggestQueryTimingProvider {
                    override fun timing(): SuggestQueryTiming? = suggestQueryTiming
                },
                youTubeShortcutPrompt = mockYouTubeShortcutPrompt,
                youTubeShortcutExperimentMetrics = mockYouTubeShortcutExperimentMetrics,
                duckAiAskActions = mockDuckAiAskActions,
                warningPageCallbackGuardFeature = fakeWarningPageCallbackGuardFeature,
                pageLoadFeature = fakePageLoadFeature,
            )

        if (loadData) {
            testee.loadData("abc", null, false, false)
        }
        testee.command.observeForever(mockCommandObserver)
    }

    @Test
    fun whenClearedBeforeLoadDataThenNoCollectionIsCancelled() {
        resetChannels()
        initialiseViewModel(loadData = false)

        testee.onCleared()

        verify(mockPageContextJSHelper, never()).cancelCollection(any())
        verify(pdfPageContextRegistry, never()).hide(any())
    }

    @Test
    fun whenClearedAfterLoadDataThenCollectionIsCancelled() {
        testee.onCleared()

        verify(mockPageContextJSHelper).cancelCollection("abc")
        verify(pdfPageContextRegistry).hide("abc")
    }

    @Test
    fun whenClearedAfterLoadDataThenTheChatPageIsGone() {
        testee.onCleared()

        verify(mockDuckChatJSHelper).onChatPageGone("abc", contextual = false)
    }

    @Test
    fun whenLocalModelEventArrivesForTheTabThenItIsSentToThePage() = runTest {
        val event = SubscriptionEventData(
            featureName = "aiChat",
            subscriptionName = "submitAIChatLocalRunChunk",
            params = JSONObject().put("requestId", "r1"),
        )
        whenever(mockDuckChatJSHelper.localModelEvents("abc", contextual = false)).thenReturn(flowOf(event))
        resetChannels()
        initialiseViewModel(loadData = true)

        testee.subscriptionEventDataFlow.test {
            assertEquals(event, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun resetChannels() {
        whenever(mockDismissedCtaDao.dismissedCtas()).thenReturn(flowOf(emptyList()))
        whenever(mockSavedSitesRepository.getFavorites()).thenReturn(flowOf(emptyList()))
        whenever(mockSavedSitesRepository.getBookmarks()).thenReturn(flowOf(emptyList()))
    }

    @After
    fun after() {
        dismissedCtaDaoChannel.close()
        bookmarksListFlow.close()
        favoriteListFlow.close()
        testee.onCleared()
        db.close()
        testee.command.removeObserver(mockCommandObserver)
        clearAccessibilitySettings()
    }

    @Test
    fun whenSearchUrlSharedThenAtbAndSourceParametersAreRemoved() {
        loadUrl("https://duckduckgo.com/?q=test&atb=v117-1&t=ddg_test")
        testee.onShareSelected()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.lastValue is ShareLink)

        val shareLink = commandCaptor.lastValue as ShareLink
        assertEquals("https://duckduckgo.com/?q=test", shareLink.url)
    }

    @Test
    fun whenNonSearchUrlSharedThenUrlIsUnchanged() {
        val url = "https://duckduckgo.com/about?atb=v117-1&t=ddg_test"
        loadUrl(url)
        testee.onShareSelected()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.lastValue is ShareLink)

        val shareLink = commandCaptor.lastValue as ShareLink
        assertEquals(url, shareLink.url)
    }

    @Test
    fun whenOpenInNewBackgroundRequestedThenTabRepositoryUpdatedAndCommandIssued() =
        runTest {
            val url = "http://www.example.com"
            testee.openInNewBackgroundTab(url)

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            assertTrue(commandCaptor.lastValue is Command.OpenInNewBackgroundTab)

            verify(mockTabRepository).addNewTabAfterExistingTab(url, "abc")
        }

    @Test
    fun whenReturningToRegularHatchAndDefaultOnFeatureAndAtomicOperationSucceedsThenFallbackNavigationIsSuppressed() = runTest {
        whenever(mockTabAtomicOperations.deleteSelectedBlankTabAndSelectTarget("current", "target")).thenReturn(true)
        val navigations = mutableListOf<Pair<BrowserMode, String>>()

        testee.returnToHatch("current", BrowserMode.REGULAR, "target") { mode, id -> navigations += mode to id }

        verify(mockTabAtomicOperations).deleteSelectedBlankTabAndSelectTarget("current", "target")
        assertTrue(navigations.isEmpty())
    }

    @Test
    fun whenReturningToRegularHatchAndAtomicOperationIsRejectedThenFallbackNavigationUsesExactTarget() = runTest {
        whenever(mockTabAtomicOperations.deleteSelectedBlankTabAndSelectTarget("current", "target")).thenReturn(false)
        val navigations = mutableListOf<Pair<BrowserMode, String>>()

        testee.returnToHatch("current", BrowserMode.REGULAR, "target") { mode, id -> navigations += mode to id }

        assertEquals(listOf(BrowserMode.REGULAR to "target"), navigations)
    }

    @Test
    fun whenReturningToRegularHatchAndFeatureIsDisabledThenFallbackUsesExactTargetWithoutAtomicDeletion() = runTest {
        fakeNewTabReturnHatchFeature.closeNewTabOnReturn().setRawStoredState(State(enable = false))
        val navigations = mutableListOf<Pair<BrowserMode, String>>()

        testee.returnToHatch("current", BrowserMode.REGULAR, "target") { mode, id -> navigations += mode to id }

        verifyNoInteractions(mockTabAtomicOperations)
        assertEquals(listOf(BrowserMode.REGULAR to "target"), navigations)
    }

    @Test
    fun whenReturningToFireHatchThenCleanupIsBypassedAndFallbackNavigationUsesExactTarget() = runTest {
        val navigations = mutableListOf<Pair<BrowserMode, String>>()

        testee.returnToHatch("current", BrowserMode.FIRE, "fire-target") { mode, id -> navigations += mode to id }

        verifyNoInteractions(mockTabAtomicOperations)
        assertEquals(listOf(BrowserMode.FIRE to "fire-target"), navigations)
    }

    @Test
    fun whenViewBecomesVisibleAndHomeShowingThenKeyboardShown() =
        runTest {
            setBrowserShowing(false)

            testee.onViewVisible()
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            assertTrue(commandCaptor.allValues.contains(Command.ShowKeyboard))
            verify(mockReturnSessionLandingListener).onLandingFocusCaptured(focused = true)
        }

    @Test
    fun whenViewBecomesVisibleAndMaliciousSiteBlockedThenKeyboardNotShown() =
        runTest {
            testee.browserViewState.value = browserViewState().copy(maliciousSiteBlocked = true)

            testee.onViewVisible()

            assertCommandNotIssued<ShowKeyboard>()
        }

    @Test
    fun whenOmnibarTypeSplitThenThenKeyboardShownOnlyTheFirstTimeNtpIsVisible() =
        runTest {
            testee.browserViewState.value = browserViewState().copy(browserShowing = false)
            whenever(mockSettingsDataStore.omnibarType).thenReturn(OmnibarType.SPLIT)

            testee.onViewVisible()

            assertCommandIssued<ShowKeyboard>()

            testee.onViewVisible()

            assertCommandIssued<Command.DropAddressBarFocus>()
            verify(mockReturnSessionLandingListener).onLandingFocusCaptured(focused = false)
        }

    @Test
    fun whenOmnibarTypeSplitAndInputModeTargetArmedThenKeyboardShownAgain() =
        runTest {
            testee.browserViewState.value = browserViewState().copy(browserShowing = false)
            whenever(mockSettingsDataStore.omnibarType).thenReturn(OmnibarType.SPLIT)
            testee.onViewVisible()
            testee.onViewVisible()

            testee.armInputModeTarget(InputMode.SEARCH)
            testee.onViewVisible()

            // Shown the first time and again for the armed target; the visit in between dropped focus.
            assertCommandIssuedTimes<ShowKeyboard>(2)
        }

    @Test
    fun whenOmnibarTypeNotSplitThenThenKeyboardNotHiddenWhenOpenedMultipleTimes() =
        runTest {
            testee.browserViewState.value = browserViewState().copy(browserShowing = false)
            whenever(mockSettingsDataStore.omnibarType).thenReturn(OmnibarType.SINGLE_TOP)

            testee.onViewVisible()

            assertCommandIssued<ShowKeyboard>()

            testee.onViewVisible()

            assertCommandNotIssued<HideKeyboard>()
        }

    @Test
    fun whenInputModeTargetArmedThenConsumeInitialInputModeReturnsItThenClears() =
        runTest {
            testee.loadData("abc", null, false, false, InputMode.SEARCH)

            assertEquals(InputMode.SEARCH, testee.consumeInitialInputMode())
            // One-shot: a second read no longer returns it.
            assertNull(testee.consumeInitialInputMode())
        }

    @Test
    fun whenViewBecomesVisibleAndInputModeTargetNotArmedThenConsumeReturnsNull() =
        runTest {
            testee.loadData("abc", null, false, false)

            testee.onViewVisible()

            assertNull(testee.consumeInitialInputMode())
        }

    @Test
    fun whenViewBecomesVisibleAndBrowserShowingThenKeyboardHidden() {
        setBrowserShowing(true)
        testee.onViewVisible()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.contains(Command.HideKeyboard))
    }

    @Test
    fun whenViewBecomesVisibleAndHomeShowingThenRefreshCtaIsCalled() {
        runTest {
            setBrowserShowing(false)
            val observer = ValueCaptorObserver<CtaViewState>()
            testee.ctaViewState.observeForever(observer)

            testee.onViewVisible()

            testee.ctaViewState.removeObserver(observer)
            assertTrue(observer.hasReceivedValue)
        }
    }

    @Test
    fun whenViewBecomesVisibleAndBrowserShowingThenRefreshCtaIsNotCalled() {
        runTest {
            setBrowserShowing(true)
            val observer = ValueCaptorObserver<CtaViewState>()
            testee.ctaViewState.observeForever(observer)

            testee.onViewVisible()

            testee.ctaViewState.removeObserver(observer)
            assertFalse(observer.hasReceivedValue)
        }
    }

    @Test
    fun whenViewBecomesVisibleAndDuckChatDisabledThenDuckChatNotVisible() {
        whenever(mockDuckAiFeatureState.showPopupMenuShortcut).thenReturn(MutableStateFlow(false))
        setBrowserShowing(true)
        testee.onViewVisible()
        assertFalse(browserViewState().showDuckChatOption)
    }

    @Test
    fun whenViewBecomesVisibleAndDuckChatEnabledThenDuckChatIsVisible() {
        whenever(mockDuckAiFeatureState.showPopupMenuShortcut).thenReturn(MutableStateFlow(true))
        setBrowserShowing(true)
        testee.onViewVisible()
        assertTrue(browserViewState().showDuckChatOption)
    }

    @Test
    fun whenInvalidatedGlobalLayoutRestoredThenErrorIsShown() {
        givenInvalidatedGlobalLayout()
        setBrowserShowing(true)
        testee.onViewResumed()
        assertCommandIssued<Command.ShowErrorWithAction>()
    }

    @Test
    fun whenSubmittedQueryIsSubscriptionThenSendLaunchSubscriptionComment() {
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchSubscriptionLink)
        whenever(mockOmnibarConverter.convertQueryToUrl("https://duckduckgo.com/pro", null)).thenReturn("https://duckduckgo.com/pro")
        whenever(subscriptions.shouldLaunchSubscriptionForUrl(any())).thenReturn(true)
        testee.onUserSubmittedQuery("https://duckduckgo.com/pro")
        assertCommandIssued<LaunchSubscription> {
            assertEquals("https://duckduckgo.com/pro", uri.toString())
        }
    }

    @Test
    fun whenSubmittedQueryIsSubscriptionAndNavigationStateNullThenCloseTab() =
        runTest {
            givenOneActiveTabSelected()
            whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchSubscriptionLink)
            whenever(mockOmnibarConverter.convertQueryToUrl("https://duckduckgo.com/pro", null)).thenReturn("https://duckduckgo.com/pro")
            whenever(subscriptions.shouldLaunchSubscriptionForUrl(any())).thenReturn(true)

            testee.onUserSubmittedQuery("https://duckduckgo.com/pro")
            assertCommandIssued<LaunchSubscription> {
                assertEquals("https://duckduckgo.com/pro", uri.toString())
            }
            verify(mockAdClickManager).clearTabId(any())
            verify(mockTabRepository).deleteTabAndSelectSource(any())
        }

    @Test
    fun whenSubmittedQueryIsSubscriptionAndNoNavigationHistoryThenCloseTab() =
        runTest {
            givenOneActiveTabSelected()
            whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchSubscriptionLink)
            whenever(mockOmnibarConverter.convertQueryToUrl("https://duckduckgo.com/pro", null)).thenReturn("https://duckduckgo.com/pro")
            whenever(subscriptions.shouldLaunchSubscriptionForUrl(any())).thenReturn(true)
            val nav: WebNavigationState = mock()
            whenever(nav.hasNavigationHistory).thenReturn(false)

            testee.navigationStateChanged(nav)
            testee.onUserSubmittedQuery("https://duckduckgo.com/pro")
            assertCommandIssued<LaunchSubscription> {
                assertEquals("https://duckduckgo.com/pro", uri.toString())
            }
            verify(mockAdClickManager).clearTabId(any())
            verify(mockTabRepository).deleteTabAndSelectSource(any())
        }

    @Test
    fun whenSubmittedQueryIsSubscriptionAndNavigationHistoryThenDoNotCloseTab() =
        runTest {
            givenOneActiveTabSelected()
            whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchSubscriptionLink)
            whenever(mockOmnibarConverter.convertQueryToUrl("https://duckduckgo.com/pro", null)).thenReturn("https://duckduckgo.com/pro")
            whenever(subscriptions.shouldLaunchSubscriptionForUrl(any())).thenReturn(true)
            val nav: WebNavigationState = mock()
            whenever(nav.hasNavigationHistory).thenReturn(true)

            testee.navigationStateChanged(nav)
            testee.onUserSubmittedQuery("https://duckduckgo.com/pro")
            assertCommandIssued<LaunchSubscription> {
                assertEquals("https://duckduckgo.com/pro", uri.toString())
            }
            verify(mockAdClickManager, never()).clearTabId(any())
            verify(mockTabRepository, never()).deleteTabAndSelectSource(any())
        }

    @Test
    fun whenSubmittedQueryHasWhitespaceItIsTrimmed() {
        whenever(mockOmnibarConverter.convertQueryToUrl("nytimes.com", null)).thenReturn("nytimes.com")
        testee.onUserSubmittedQuery(" nytimes.com ")
        assertEquals("nytimes.com", omnibarViewState().omnibarText)
    }

    @Test
    fun whenSearchSubmittedFromDuckAiThenEntrySearchIntentReported() {
        whenever(mockQueryUrlPredictor.isUrl("cats")).thenReturn(false)
        val duckChatUrl = "https://duck.ai/"
        whenever(mockDuckChat.isDuckChatUrl(duckChatUrl.toUri())).thenReturn(true)
        loadUrl(duckChatUrl)
        whenever(mockOmnibarConverter.convertQueryToUrl("cats", null)).thenReturn("https://duckduckgo.com/?q=cats")

        testee.onUserSubmittedQuery("cats")

        verify(mockDuckAiEntryCallback).onSearchStarted("abc")
    }

    @Test
    fun whenSearchSubmittedFromWebpageThenEntrySearchIntentNotReported() {
        whenever(mockQueryUrlPredictor.isUrl("cats")).thenReturn(false)
        loadUrl("https://example.com")
        whenever(mockOmnibarConverter.convertQueryToUrl("cats", null)).thenReturn("https://duckduckgo.com/?q=cats")

        testee.onUserSubmittedQuery("cats")

        verify(mockDuckAiEntryCallback, never()).onSearchStarted(any())
    }

    @Test
    fun whenDuckChatUrlSubmittedThenOmnibarTextAndQueryRemainBlank() {
        val duckChatUrl = "https://duck.ai/chat?q=test&prompt=1&duckai=5"
        whenever(mockDuckChat.isDuckChatUrl(duckChatUrl.toUri())).thenReturn(true)
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatUrl, null)).thenReturn(duckChatUrl)

        testee.onUserSubmittedQuery(duckChatUrl)

        assertEquals("", omnibarViewState().omnibarText)
        assertEquals("", omnibarViewState().queryOrFullUrl)
    }

    @Test
    fun whenQuerySubmittedWhileOnNtpAndFeatureEnabledThenNtpSearchSubmittedNotified() {
        fakeAndroidConfigBrowserFeature.showNTPAfterIdleReturn().setRawStoredState(State(enable = true))
        whenever(mockOmnibarConverter.convertQueryToUrl("cats", null)).thenReturn("https://duckduckgo.com/?q=cats")
        testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = true)

        testee.onUserSubmittedQuery("cats")

        verify(mockNtpAfterIdleManager).onNtpSearchSubmitted()
    }

    @Test
    fun whenQuerySubmittedWhileOnLoadedPageThenNtpSearchSubmittedNotNotified() {
        fakeAndroidConfigBrowserFeature.showNTPAfterIdleReturn().setRawStoredState(State(enable = true))
        whenever(mockOmnibarConverter.convertQueryToUrl("cats", null)).thenReturn("https://duckduckgo.com/?q=cats")
        testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = false)

        testee.onUserSubmittedQuery("cats")

        verify(mockNtpAfterIdleManager, never()).onNtpSearchSubmitted()
    }

    @Test
    fun whenBlankQuerySubmittedWhileOnNtpThenNtpSearchSubmittedNotNotified() {
        fakeAndroidConfigBrowserFeature.showNTPAfterIdleReturn().setRawStoredState(State(enable = true))
        testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = true)

        testee.onUserSubmittedQuery("   ")

        verify(mockNtpAfterIdleManager, never()).onNtpSearchSubmitted()
    }

    @Test
    fun whenQuerySubmittedWhileOnNtpAndFeatureDisabledThenNtpSearchSubmittedNotNotified() {
        fakeAndroidConfigBrowserFeature.showNTPAfterIdleReturn().setRawStoredState(State(enable = false))
        whenever(mockOmnibarConverter.convertQueryToUrl("cats", null)).thenReturn("https://duckduckgo.com/?q=cats")
        testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = true)

        testee.onUserSubmittedQuery("cats")

        verify(mockNtpAfterIdleManager, never()).onNtpSearchSubmitted()
    }

    @Test
    fun whenQuerySubmittedWhileUrlAlreadyLoadedAndIsNewTabStateTrueThenNtpSearchSubmittedNotNotified() {
        // Restoration path (onViewReady / restoreWebViewState) calls onUserSubmittedQuery with
        // the previous URL while globalLayoutState is still the default Browser(isNewTabState=true)
        // from ViewModel init. The presence of a loaded URL means it isn't a real NTP search.
        fakeAndroidConfigBrowserFeature.showNTPAfterIdleReturn().setRawStoredState(State(enable = true))
        whenever(mockOmnibarConverter.convertQueryToUrl("https://example.com/", null)).thenReturn("https://example.com/")
        loadUrl("https://example.com/", isBrowserShowing = true)
        testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = true)

        testee.onUserSubmittedQuery("https://example.com/")

        verify(mockNtpAfterIdleManager, never()).onNtpSearchSubmitted()
    }

    @Test
    fun whenBrowsingAndUrlPresentThenAddBookmarkButtonEnabled() {
        loadUrl("https://www.example.com", isBrowserShowing = true)
        assertTrue(browserViewState().canSaveSite)
    }

    @Test
    fun whenBrowsingAndNoUrlThenAddBookmarkButtonDisabled() {
        loadUrl(null, isBrowserShowing = true)
        assertFalse(browserViewState().canSaveSite)
    }

    @Test
    fun whenNotBrowsingAndUrlPresentThenAddBookmarkButtonDisabled() {
        loadUrl("https://www.example.com", isBrowserShowing = false)
        assertFalse(browserViewState().canSaveSite)
    }

    @Test
    fun whenLoadUrlDoNotUpdateSiteMaliciousSiteStatus() {
        val maliciousUri = "https://www.malicious.com".toUri()
        testee.onReceivedMaliciousSiteWarning(
            maliciousUri,
            Feed.PHISHING,
            exempted = false,
            clientSideHit = false,
            isMainframe = true,
        )

        testee.navigationStateChanged(
            buildWebNavigation(originalUrl = "https://www.example.com", currentUrl = "https://www.example.com", title = "title"),
        )

        assertEquals(PHISHING, testee.getSite()?.maliciousSiteStatus)
    }

    @Test
    fun whenOnReceivedSafeSiteUpdateSiteMaliciousSiteStatus() {
        val maliciousUri = "https://www.malicious.com".toUri()
        testee.onReceivedMaliciousSiteWarning(
            maliciousUri,
            Feed.PHISHING,
            exempted = false,
            clientSideHit = false,
            isMainframe = true,
        )
        testee.navigationStateChanged(
            buildWebNavigation(originalUrl = "https://www.example.com", currentUrl = "https://www.example.com", title = "title"),
        )

        testee.onReceivedMaliciousSiteSafe("https://www.example.com".toUri(), true)

        assertNull(testee.getSite()?.maliciousSiteStatus)
    }

    @Test
    fun whenBookmarkEditedThenRepositoryIsUpdated() =
        runTest {
            val folderId = "folder1"
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = "A title",
                    url = "www.example.com",
                    parentId = folderId,
                    lastModified = "timestamp",
                )
            testee.onBookmarkEdited(bookmark, folderId, false)
            verify(mockSavedSitesRepository).updateBookmark(bookmark, folderId)
        }

    @Test
    fun whenFavoriteEditedThenRepositoryUpdated() =
        runTest {
            val favorite =
                Favorite(
                    id = UUID.randomUUID().toString(),
                    title = "A title",
                    url = "www.example.com",
                    lastModified = "timestamp",
                    position = 1,
                )
            testee.onFavouriteEdited(favorite)
            verify(mockSavedSitesRepository).updateFavourite(favorite)
        }

    @Test
    fun whenBookmarkDeleteRequestedThenViewStateUpdated() =
        runTest {
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = "A title",
                    url = "www.example.com",
                    lastModified = "timestamp",
                )

            testee.onSavedSiteDeleted(bookmark)

            assertTrue(browserViewState().bookmark == null)
            assertTrue(browserViewState().favorite == null)
        }

    @Test
    fun whenBookmarkDeletionConfirmedThenFaviconDeletedAndRepositoryIsUpdated() =
        runTest {
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = "A title",
                    url = "www.example.com",
                    lastModified = "timestamp",
                )

            testee.onDeleteFavoriteSnackbarDismissed(bookmark)

            verify(mockFaviconManager).deletePersistedFavicon(bookmark.url)
            verify(mockSavedSitesRepository).delete(bookmark)
        }

    @Test
    fun whenBookmarkAddedThenRepositoryIsUpdatedAndUserNotified() =
        runTest {
            val url = "http://www.example.com"
            val title = "A title"
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    url = url,
                    parentId = UUID.randomUUID().toString(),
                    lastModified = "timestamp",
                )
            whenever(mockSavedSitesRepository.insertBookmark(title = anyString(), url = anyString())).thenReturn(bookmark)
            loadUrl(url = url, title = title)

            testee.onBookmarkMenuClicked()

            verify(mockSavedSitesRepository)
                .insertBookmark(title = title, url = url)
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            assertTrue(commandCaptor.lastValue is Command.ShowSavedSiteAddedConfirmation)
        }

    @Test
    fun whenFavoriteAddedThenRepositoryUpdatedAndUserNotified() =
        runTest {
            val url = "http://www.example.com"
            val title = "A title"

            val savedSite = Favorite(UUID.randomUUID().toString(), title, url, lastModified = "timestamp", 0)
            whenever(mockSavedSitesRepository.insertFavorite(url = url, title = title)).thenReturn(savedSite)
            loadUrl(url = url, title = title)

            testee.onFavoriteMenuClicked()
            verify(mockSavedSitesRepository).insertFavorite(title = title, url = url)
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        }

    @Test
    fun whenNoSiteAndUserSelectsToAddFavoriteThenSiteIsNotAdded() =
        runTest {
            testee.onFavoriteMenuClicked()

            verify(mockSavedSitesRepository, times(0)).insertFavorite(any(), any(), any(), any())
        }

    @Test
    fun whenDeleteQuickAccessItemCalledWithFavoriteThenRepositoryUpdated() =
        runTest {
            val savedSite = Favorite(UUID.randomUUID().toString(), "title", exampleUrl, lastModified = "timestamp", 0)

            testee.onDeleteFavoriteSnackbarDismissed(savedSite)

            verify(mockSavedSitesRepository).delete(savedSite)
        }

    @Test
    fun whenDeleteQuickAccessItemCalledWithBookmarkThenRepositoryUpdated() =
        runTest {
            val savedSite = Bookmark(UUID.randomUUID().toString(), "title", exampleUrl, lastModified = "timestamp")

            testee.onDeleteFavoriteSnackbarDismissed(savedSite)

            verify(mockSavedSitesRepository).delete(savedSite)
        }

    @Test
    fun whenDeleteSavedSiteCalledThenRepositoryUpdated() =
        runTest {
            val savedSite = Favorite(UUID.randomUUID().toString(), "title", exampleUrl, lastModified = "timestamp", 0)

            testee.onDeleteSavedSiteSnackbarDismissed(savedSite)

            verify(mockSavedSitesRepository).delete(savedSite, true)
        }

    @Test
    fun whenQuickAccessListChangedThenRepositoryUpdated() {
        val savedSite = Favorite(UUID.randomUUID().toString(), "title", exampleUrl, lastModified = "timestamp", 0)
        val savedSites = listOf(QuickAccessFavorite(savedSite))

        testee.onQuickAccessListChanged(savedSites)

        verify(mockSavedSitesRepository).updateWithPosition(listOf(savedSite))
    }

    @Test
    fun whenTrackerDetectedThenNetworkLeaderboardUpdated() {
        val networkEntity = TestingEntity("Network1", "Network1", 10.0)
        val event =
            TrackingEvent(
                documentUrl = "http://www.example.com",
                trackerUrl = "http://www.tracker.com/tracker.js",
                categories = emptyList(),
                entity = networkEntity,
                surrogateId = null,
                status = TrackerStatus.ALLOWED,
                type = TrackerType.OTHER,
            )
        testee.trackerDetected(event)
        verify(mockTrackerStatsWriter).incrementNetworkCount("Network1")
    }

    @Test
    fun whenEmptyInputQueryThenQueryNavigateCommandNotSubmittedToActivity() {
        testee.onUserSubmittedQuery("")
        assertCommandNotIssued<Navigate>()
    }

    @Test
    fun whenBlankInputQueryThenQueryNavigateCommandNotSubmittedToActivity() {
        testee.onUserSubmittedQuery("     ")
        assertCommandNotIssued<Navigate>()
    }

    @Test
    fun whenNonEmptyInputThenNavigateCommandSubmittedToActivity() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.lastValue is Navigate)
    }

    @Test
    fun whenInvalidatedGlobalLayoutAndNonEmptyInputThenOpenInNewTab() {
        givenOneActiveTabSelected()
        givenInvalidatedGlobalLayout()
        testee.onUserSubmittedQuery("foo")
        assertCommandIssued<Command.OpenInNewTab> {
            assertNull(sourceTabId)
        }
    }

    @Test
    fun whenInvalidatedGlobalLayoutAndNonEmptyInputThenCloseCurrentTab() {
        givenOneActiveTabSelected()
        givenInvalidatedGlobalLayout()

        testee.onUserSubmittedQuery("foo")

        runTest {
            verify(mockTabRepository).deleteTabAndSelectSource(selectedTabLiveData.value!!.tabId)
        }
    }

    @Test
    fun whenUserSubmitsSearchFromInvalidatedTabThenOnlyReturnSessionSpecificClassifierFires() {
        givenOneActiveTabSelected()
        givenInvalidatedGlobalLayout()
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockQueryUrlPredictor.isUrl("foo")).thenReturn(false)

        testee.onUserSubmittedQuery("foo")

        verify(plugin, never()).onInputSubmitted()
        verify(plugin, times(1)).onSearchSubmitted()
        verify(plugin, never()).onUrlSubmitted()
    }

    @Test
    fun whenUserSubmitsCurrentUrlThenOnlyReturnSessionSpecificUrlClassifierFires() {
        val currentUrl = "https://example.com/"
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockQueryUrlPredictor.isUrl(currentUrl)).thenReturn(true)
        whenever(mockOmnibarConverter.convertQueryToUrl(currentUrl, null)).thenReturn(currentUrl)
        loadUrl(currentUrl, isBrowserShowing = true)

        testee.onUserSubmittedQuery(currentUrl)

        // The generic callback deliberately retains its pre-return-session query != url guard;
        // only the new specific classifier distinguishes this genuine user submission from restoration.
        verify(plugin, never()).onInputSubmitted()
        verify(plugin, times(1)).onUrlSubmitted()
        verify(plugin, never()).onSearchSubmitted()
    }

    @Test
    fun whenUserSubmitsSearchThenGenericAndSpecificClassifiersEachFireOnce() {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockQueryUrlPredictor.isUrl("cats")).thenReturn(false)
        whenever(mockOmnibarConverter.convertQueryToUrl("cats", null)).thenReturn("https://duckduckgo.com/?q=cats")

        testee.onUserSubmittedQuery("cats")

        verify(plugin, times(1)).onInputSubmitted()
        verify(plugin, times(1)).onSearchSubmitted()
        verify(plugin, never()).onUrlSubmitted()
    }

    @Test
    fun whenUserSubmitsUrlThenGenericAndSpecificClassifiersEachFireOnce() {
        val submittedUrl = "https://duckduckgo.com/"
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockQueryUrlPredictor.isUrl(submittedUrl)).thenReturn(true)
        whenever(mockOmnibarConverter.convertQueryToUrl(submittedUrl, null)).thenReturn(submittedUrl)

        testee.onUserSubmittedQuery(submittedUrl)

        verify(plugin, times(1)).onInputSubmitted()
        verify(plugin, times(1)).onUrlSubmitted()
        verify(plugin, never()).onSearchSubmitted()
    }

    @Test
    fun whenBrowsingAndUrlLoadedThenSiteVisitedEntryAddedToLeaderboardDao() =
        runTest {
            loadUrl("http://example.com/abc", isBrowserShowing = true)
            verify(mockNetworkLeaderboardDao).incrementSitesVisited()
        }

    @Test
    fun whenBrowsingAndUrlClearedThenSiteVisitedEntryNotAddedToLeaderboardDao() {
        loadUrl(null, isBrowserShowing = true)
        verify(mockNetworkLeaderboardDao, never()).incrementSitesVisited()
    }

    @Test
    fun whenNotBrowsingAndUrlLoadedThenSiteVisitedEntryNotAddedToLeaderboardDao() {
        loadUrl("http://example.com/abc", isBrowserShowing = false)
        verify(mockNetworkLeaderboardDao, never()).incrementSitesVisited()
    }

    @Test
    fun whenBrowsingAndUrlLoadedThenUrlTitleAndOmnibarTextUpdatedToMatch() {
        val exampleUrl = "http://example.com/abc"
        val exampleTitle = "Title"
        loadUrl(exampleUrl, title = exampleTitle, isBrowserShowing = true)
        assertEquals(exampleUrl, testee.url)
        assertEquals(exampleUrl, omnibarViewState().omnibarText)
        assertEquals(exampleTitle, testee.title)
    }

    @Test
    fun whenBrowsingAndUrlLoadedAndFullUrlDisabledThenUrlTitleAndOmnibarTextUpdatedToMatch() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)
        val exampleUrl = "http://example.com/abc"
        val exampleTitle = "Title"
        loadUrl(exampleUrl, title = exampleTitle, isBrowserShowing = true)
        assertEquals(exampleUrl, testee.url)
        assertEquals(shortExampleUrl, omnibarViewState().omnibarText)
        assertEquals(exampleTitle, testee.title)
    }

    @Test
    fun whenNotBrowsingAndUrlLoadedThenUrlAndTitleNullAndOmnibarTextRemainsBlank() {
        loadUrl("http://example.com/abc", "Title", isBrowserShowing = false)
        assertEquals(null, testee.url)
        assertEquals("", omnibarViewState().omnibarText)
        assertEquals(null, testee.title)
    }

    @Test
    fun whenBrowsingAndUrlIsUpdatedThenUrlAndOmnibarTextUpdatedToMatch() {
        val originalUrl = "http://example.com/"
        val currentUrl = "http://example.com/current"
        loadUrl(originalUrl, isBrowserShowing = true)
        updateUrl(originalUrl, currentUrl, true)
        assertEquals(currentUrl, testee.url)
        assertEquals(currentUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenBrowsingAndUrlIsUpdatedAndFullUrlDisabledThenUrlAndOmnibarTextUpdatedToMatch() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)
        val currentUrl = "http://example.com/current"
        loadUrl(exampleUrl, isBrowserShowing = true)
        updateUrl(exampleUrl, currentUrl, true)
        assertEquals(currentUrl, testee.url)
        assertEquals(shortExampleUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenNotBrowsingAndUrlIsUpdatedThenUrlAndOmnibarTextRemainUnchanged() {
        val originalUrl = "http://example.com/"
        val currentUrl = "http://example.com/current"
        loadUrl(originalUrl, isBrowserShowing = true)
        updateUrl(originalUrl, currentUrl, false)
        assertEquals(originalUrl, testee.url)
        assertEquals(originalUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenNotBrowsingAndUrlIsUpdatedAndFullUrlDisabledThenUrlAndOmnibarTextRemainUnchanged() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)
        val currentUrl = "http://example.com/current"
        loadUrl(exampleUrl, isBrowserShowing = true)
        updateUrl(exampleUrl, currentUrl, false)
        assertEquals(exampleUrl, testee.url)
        assertEquals(shortExampleUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenBrowsingAndUrlLoadedWithQueryUrlThenOmnibarTextUpdatedToShowQuery() {
        val queryUrl = "http://duckduckgo.com?q=test"
        loadUrl(queryUrl, isBrowserShowing = true)
        assertEquals("test", omnibarViewState().omnibarText)
    }

    @Test
    fun whenNotBrowsingAndUrlLoadedWithQueryUrlThenOmnibarTextextRemainsBlank() {
        loadUrl("http://duckduckgo.com?q=test", isBrowserShowing = false)
        assertEquals("", omnibarViewState().omnibarText)
    }

    @Test
    fun whenBrowsingAndDuckChatUrlLoadedThenOmnibarTextRemainsBlank() {
        val duckChatUrl = "https://duck.ai/chat?q=DuckDuckGo+AI+Chat&duckai=5"
        whenever(mockDuckChat.isDuckChatUrl(duckChatUrl.toUri())).thenReturn(true)
        loadUrl(duckChatUrl, isBrowserShowing = true)
        assertEquals("", omnibarViewState().omnibarText)
        assertEquals("", omnibarViewState().queryOrFullUrl)
    }

    @Test
    fun whenUserRedirectedBeforePreviousSiteLoadedAndNewContentDelayedThenWebContentIsBlankedOut() =
        runTest {
            loadUrl("http://duckduckgo.com")
            testee.progressChanged(50, WebViewNavigationState(mockStack, 50))

            overrideUrl(exampleUrl)
            advanceTimeBy(2000)

            assertCommandIssued<Command.HideWebContent>()
        }

    @Test
    fun whenUserRedirectedAfterSiteLoadedAndNewContentDelayedThenWebContentNotBlankedOut() =
        runTest {
            loadUrl("http://duckduckgo.com")
            testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

            overrideUrl(exampleUrl)
            advanceTimeBy(2000)

            assertCommandNotIssued<Command.HideWebContent>()
        }

    @Test
    fun whenUserRedirectedThenNotifyLoginDetector() =
        runTest {
            loadUrl("http://duckduckgo.com")
            testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

            overrideUrl(exampleUrl)

            verify(mockNavigationAwareLoginDetector).onEvent(NavigationEvent.Redirect(exampleUrl))
        }

    @Test
    fun whenLoadingProgressReaches50ThenShowWebContent() =
        runTest {
            loadUrl("http://duckduckgo.com")
            testee.progressChanged(50, WebViewNavigationState(mockStack, 50))
            overrideUrl(exampleUrl)
            advanceTimeBy(2000)

            onProgressChanged(url = exampleUrl, newProgress = 50)

            assertCommandIssued<Command.ShowWebContent>()
        }

    @Test
    fun whenNoOmnibarTextEverEnteredThenViewStateHasEmptyString() = runTest {
        assertEquals("", omnibarViewState().omnibarText)
    }

    @Test
    fun whenDuckDuckGoUrlContainingQueryLoadedThenUrlRewrittenToContainQuery() {
        loadUrl("http://duckduckgo.com?q=test")
        assertEquals("test", omnibarViewState().omnibarText)
    }

    @Test
    fun whenDuckDuckGoUrlContainingQueryLoadedThenAtbRefreshed() {
        loadUrl("http://duckduckgo.com?q=test")
        verify(mockStatisticsUpdater).refreshSearchRetentionAtb()
    }

    @Test
    fun whenDuckDuckGoUrlNotContainingQueryLoadedAndFullUrlDisabledThenShortUrlShown() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)
        loadUrl("http://duckduckgo.com")
        assertEquals("duckduckgo.com", omnibarViewState().omnibarText)
    }

    @Test
    fun whenNonDuckDuckGoUrlLoadedThenFullUrlShown() {
        loadUrl(exampleUrl)
        assertEquals(exampleUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenNonDuckDuckGoUrlLoadedAndFullUrlDisabledThenShortUrlShown() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)
        loadUrl(exampleUrl)
        assertEquals(shortExampleUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenBrowsingAndViewModelGetsProgressUpdateThenViewStateIsUpdated() {
        setBrowserShowing(true)

        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))
        assertEquals(50, loadingViewState().progress)
        assertEquals(true, loadingViewState().isLoading)

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertEquals(100, loadingViewState().progress)
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenBrowsingAndViewModelGetsProgressUpdateLowerThan50ThenViewStateIsUpdatedTo50() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = false))
        setBrowserShowing(true)

        testee.progressChanged(15, WebViewNavigationState(mockStack, 15))
        assertEquals(50, loadingViewState().progress)
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenNotBrowserAndViewModelGetsProgressUpdateThenViewStateIsNotUpdated() {
        setBrowserShowing(false)
        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))
        assertEquals(0, loadingViewState().progress)
        assertEquals(false, loadingViewState().isLoading)
    }

    // --- hasCompletedPageLoad tests ---

    @Test
    fun whenProgressReaches100ThenSubsequentProgressEventsAreIgnored() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))
        assertEquals(true, loadingViewState().isLoading)

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertEquals(false, loadingViewState().isLoading)

        // Simulate iframe progress after main page completed — should be ignored
        testee.progressChanged(30, WebViewNavigationState(mockStack, 30))
        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenPageStartedAfterCompletionThenProgressEventsFlowAgain() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertEquals(false, loadingViewState().isLoading)

        // Verify iframe progress is blocked
        testee.progressChanged(30, WebViewNavigationState(mockStack, 30))
        assertEquals(false, loadingViewState().isLoading)

        // New navigation starts — resets hasCompletedPageLoad
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        // Progress events should now be accepted
        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenPageStartedThenTabsWaitingClientToolCallsAreCancelled() {
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        verify(mockDuckChatJSHelper).onChatPageGone("abc", contextual = false)
    }

    @Test
    fun whenWillOverrideUrlAfterCompletionThenProgressEventsFlowWithoutWaitingForCommit() {
        enableStartProgressAtIntent()
        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertEquals(false, loadingViewState().isLoading)

        // willOverrideUrl fires from shouldOverrideUrlLoading, well before pageStarted (commit)
        testee.willOverrideUrl("http://example.com/next")

        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenUserSubmittedQueryAfterCompletionThenProgressEventsFlowWithoutWaitingForCommit() {
        enableStartProgressAtIntent()
        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertEquals(false, loadingViewState().isLoading)

        // App-initiated loads never reach shouldOverrideUrlLoading, so willOverrideUrl never fires
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        testee.onUserSubmittedQuery("foo")

        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenStartProgressAtIntentDisabledAndWillOverrideUrlAfterCompletionThenProgressStaysGatedUntilPageStarted() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        completeLoadedPage()

        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        reportProgress(30)
        assertEquals(false, loadingViewState().isLoading)

        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(30)
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenStartProgressAtIntentDisabledAndUserSubmittedQueryAfterCompletionThenProgressStaysGatedUntilPageStarted() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        completeLoadedPage()
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo")
        reportProgress(30)
        assertEquals(false, loadingViewState().isLoading)

        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(30)
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenStartProgressAtIntentDisabledAndSslErrorAfterNavigationRequestedThenLoadingNotStuck() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        givenCurrentSite(exampleUrl)
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        completeLoadedPage()
        testee.willOverrideUrl(exampleUrl)
        testee.onMainFrameNavigationDecided(true)
        reportProgress(30)

        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, aRSASslCertificate(), exampleUrl), EXPIRED, exampleUrl)
        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        assertCommandIssued<Command.ShowSSLError>()
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenStartProgressAtIntentDisabledAndWillOverrideUrlThenLoadingNotStartedBeforeProgressEvent() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)

        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenWillOverrideUrlThenLoadingStartsBeforeAnyProgressEvent() {
        enableStartProgressAtIntent()

        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(0, loadingViewState().progress)
    }

    @Test
    fun whenMainFrameNavigationDecidedAsLoadingInThisTabThenLoadingStartsAtProgressZero() {
        enableStartProgressAtIntent()

        testee.onMainFrameNavigationDecided(true)

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(0, loadingViewState().progress)
    }

    @Test
    fun whenMainFrameNavigationDecidedAsLoadingInThisTabWhileAlreadyLoadingThenBarNotRestarted() {
        enableStartProgressAtIntent()
        reportProgress(50)
        val states = recordLoadingStates()

        testee.onMainFrameNavigationDecided(true)

        assertTrue(states.none { it.progress == 0 })
        assertEquals(true, loadingViewState().isLoading)
        assertEquals(50, loadingViewState().progress)
    }

    @Test
    fun whenMainFrameNavigationDecidedAsLeavingThisTabAfterPreviousHopStartedBarThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.onMainFrameNavigationDecided(true)

        testee.onMainFrameNavigationDecided(false)

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenMainFrameNavigationDecidedAsLeavingThisTabWithNothingPendingThenNothingChanges() {
        enableStartProgressAtIntent()
        reportProgress(50)
        val states = recordLoadingStates()

        testee.onMainFrameNavigationDecided(false)

        assertTrue(states.none { !it.isLoading })
        assertEquals(true, loadingViewState().isLoading)
        assertEquals(50, loadingViewState().progress)
    }

    @Test
    fun whenMainFrameNavigationDecidedAsLeavingThisTabAfterCommitThenRunningBarKeepsRunning() {
        enableStartProgressAtIntent()
        testee.onMainFrameNavigationDecided(true)
        testee.onMainFrameNavigationCommitted()
        testee.onPageContentStart("http://example.com/next")

        testee.onMainFrameNavigationDecided(false)

        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenGoingHomeWhileNavigationPendingThenProgressEventsNoLongerSwallowed() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.onUserPressedBack()
        setBrowserShowing(true)
        reportProgress(40)

        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenStartProgressAtIntentDisabledAndMainFrameNavigationDecidedAsLoadingInThisTabThenLoadingNotStarted() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        val states = recordLoadingStates()

        testee.onMainFrameNavigationDecided(true)

        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenUserSubmittedQueryThenLoadingStartsBeforeNavigate() {
        enableStartProgressAtIntent()
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo")

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(0, loadingViewState().progress)
        assertCommandIssued<Navigate>()
    }

    @Test
    fun whenOutgoingPageReaches100BeforeCommitThenBarIsNotCompleted() {
        enableStartProgressAtIntent()
        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(50, loadingViewState().progress)
    }

    @Test
    fun whenPageStartedAfterNavigationRequestedThenRealProgressFlowsAndCompletes() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        testee.onMainFrameNavigationCommitted()
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        testee.progressChanged(40, WebViewNavigationState(mockStack, 40))
        assertEquals(40, loadingViewState().progress)
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
        assertCommandIssued<Command.RefreshUserAgent>()
        verify(mockNavigationAwareLoginDetector, atLeastOnce()).onEvent(NavigationEvent.PageFinished)
    }

    @Test
    fun whenMainFrameNavigationCommittedAfterNavigationRequestedThenRealProgressFlows() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.onMainFrameNavigationCommitted()
        testee.progressChanged(40, WebViewNavigationState(mockStack, 40))

        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenPreviousCommitCallbacksArriveAfterNewNavigationPendingThenOutgoingProgressStaysHeldBack() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/first")
        testee.onMainFrameNavigationDecided(true)
        testee.onMainFrameNavigationCommitted()
        testee.willOverrideUrl("http://example.com/client-redirect")
        testee.onMainFrameNavigationDecided(true)

        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        testee.onPageContentStart("http://example.com/first")
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(0, loadingViewState().progress)
    }

    @Test
    fun whenPendingNavigationFinishesWithoutCommitThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)
        assertEquals(true, loadingViewState().isLoading)

        testee.onNavigationFinishedWithoutCommit()
        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenPendingNavigationFinishesWithoutCommitThenProgressNoLongerHeldBack() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)

        testee.onNavigationFinishedWithoutCommit()
        reportProgress(40)

        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenRedirectedNavigationFinishesWithoutCommitThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/redirect")
        testee.onMainFrameNavigationDecided(true)
        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)

        testee.onNavigationFinishedWithoutCommit()
        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenPendingNavigationFinishesWithoutCommitWhileOutgoingPageLoadingThenOutgoingProgressFlowsAgain() {
        enableStartProgressAtIntent()
        reportProgress(30)
        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)

        testee.onNavigationFinishedWithoutCommit()
        reportProgress(60)
        assertEquals(60, loadingViewState().progress)
        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenOutgoingPageCompletedWhilePendingAndNavigationFinishesWithoutCommitThenLoadingEnds() {
        enableStartProgressAtIntent()
        reportProgress(30)
        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)
        reportProgress(100)

        testee.onNavigationFinishedWithoutCommit()

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenNavigationFinishesWithoutCommitWithNothingPendingThenRunningBarUntouched() {
        enableStartProgressAtIntent()
        reportProgress(50)

        testee.onNavigationFinishedWithoutCommit()

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(50, loadingViewState().progress)
    }

    @Test
    fun whenStartProgressAtIntentDisabledAndMainFrameNavigationCommittedThenProgressFlows() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        reportProgress(30)
        val states = recordLoadingStates()

        testee.onMainFrameNavigationCommitted()
        reportProgress(60)

        assertEquals(60, loadingViewState().progress)
        assertTrue(states.drop(1).none { it.progress != 60 })
    }

    @Test
    fun whenFlagOffAndCompletedPageAndNavigationFinishesWithoutCommitThenLoadingStateUntouched() {
        enableStartProgressAtIntent()
        reportProgress(30)
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        reportProgress(100)
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = false))
        val before = loadingViewState()
        assertEquals(true, before.isLoading)

        testee.onNavigationFinishedWithoutCommit()

        assertEquals(before, loadingViewState())
    }

    @Test
    fun whenBehaviourUpdateOffAndStartProgressAtIntentOnThenNewCallbacksChangeNothing() {
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        reportProgress(50)
        val before = loadingViewState()

        testee.onMainFrameNavigationCommitted()
        testee.onNavigationFinishedWithoutCommit()

        assertEquals(before, loadingViewState())
        reportProgress(70)
        assertEquals(70, loadingViewState().progress)
    }

    @Test
    fun whenFlagFlippedOffWhilePendingAndAbandonedThenProgressNotSwallowedAfterFlippingBackOn() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = false))
        testee.onNavigationFinishedWithoutCommit()
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = true))

        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenFlagFlippedOffWhilePendingAndCommittedThenProgressNotSwallowedAfterFlippingBackOn() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = false))
        testee.onMainFrameNavigationCommitted()
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = true))

        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenStartProgressAtIntentDisabledAndNavigationFinishesWithoutCommitThenRunningBarUntouched() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        reportProgress(50)

        testee.onNavigationFinishedWithoutCommit()

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(50, loadingViewState().progress)
    }

    @Test
    fun whenHttpsUpgradeCancelsHttpRequestThenSingleBarCycleAndProgressNeverGoesBackwards() {
        enableStartProgressAtIntent()
        givenQueryConvertsTo("http://example.com")
        val states = recordLoadingStates()

        testee.onUserSubmittedQuery("example.com")
        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))
        testee.upgradedToHttps()
        testee.onNavigationFinishedWithoutCommit()
        assertEquals(true, loadingViewState().isLoading)
        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))
        testee.onMainFrameNavigationCommitted()
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        testee.progressChanged(60, WebViewNavigationState(mockStack, 60))
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        assertEquals(1, states.loadingStarts())
        assertEquals(0, states.progressDecreasesWhileLoading())
        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenNoHttpsUpgradeAndNavigationFinishesWithoutCommitThenLoadingEnds() {
        enableStartProgressAtIntent()
        givenQueryConvertsTo("http://example.com")

        testee.onUserSubmittedQuery("example.com")
        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))
        testee.onNavigationFinishedWithoutCommit()

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenHttpsUpgradeThenHttpsLoadFailsThenLoadingNoLongerHeldAndLaterAbandonEndsBar() {
        enableStartProgressAtIntent()
        givenQueryConvertsTo("http://example.com")

        testee.onUserSubmittedQuery("example.com")
        testee.upgradedToHttps()
        testee.onReceivedError(BAD_URL, "https://example.com/", "ERROR_HOST_LOOKUP")
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenHttpsUpgradeThenHttpsLoadFailsThenFinishedWithoutCommitEndsAgainOnNextPendingNavigation() {
        enableStartProgressAtIntent()
        givenQueryConvertsTo("http://example.com")
        testee.onUserSubmittedQuery("example.com")
        testee.upgradedToHttps()
        testee.onReceivedError(BAD_URL, "https://example.com/", "ERROR_HOST_LOOKUP")

        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)
        testee.onNavigationFinishedWithoutCommit()

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenHttpsUpgradeThenNewUserIntentThenFinishedWithoutCommitEndsBar() {
        enableStartProgressAtIntent()
        givenQueryConvertsTo("http://example.com")
        testee.onUserSubmittedQuery("example.com")
        testee.upgradedToHttps()

        givenQueryConvertsTo("http://example.org/no-content")
        testee.onUserSubmittedQuery("example.org/no-content")
        testee.onNavigationFinishedWithoutCommit()

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenHttpsUpgradeThenNavigationAbandonedThenLaterFinishedWithoutCommitIsNotSwallowed() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/")
        testee.onMainFrameNavigationDecided(true)
        testee.upgradedToHttps()
        testee.onMainFrameNavigationDecided(false)
        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)

        testee.onNavigationFinishedWithoutCommit()

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenStartProgressAtIntentDisabledAndHttpsUpgradedThenFinishedWithoutCommitLeavesBarAndNothingStaysMarked() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        reportProgress(50)

        testee.upgradedToHttps()
        testee.onNavigationFinishedWithoutCommit()
        assertEquals(true, loadingViewState().isLoading)
        assertEquals(50, loadingViewState().progress)

        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)
        testee.onNavigationFinishedWithoutCommit()

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenNavigationRequestedBecomesDownloadThenLoadingEnds() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/file.zip")
        testee.onMainFrameNavigationDecided(true)

        testee.requestFileDownload(
            webView = mockWebView,
            url = "blob:https://example.com/abc",
            contentDisposition = null,
            mimeType = "application/zip",
            requestUserConfirmation = true,
            isBlobDownloadWebViewFeatureEnabled = false,
        )

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenNavigationRequestedOpensInNewTabThenLoadingEnds() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.openLinkInNewTab(Uri.parse("http://example.com/next"))
        testee.onMainFrameNavigationDecided(false)

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenVisibleMainFrameErrorBeforeCommitThenBarKeepsRunningAndErrorPageProgressFlows() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.onReceivedError(BAD_URL, "http://example.com/next", "ERROR_HOST_LOOKUP")

        assertEquals(true, loadingViewState().isLoading)
        testee.progressChanged(40, WebViewNavigationState(mockStack, 40))
        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenOmittedMainFrameErrorBeforeCommitThenBarKeepsRunningAndNewProgressFlows() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        val states = mutableListOf<LoadingViewState>()
        testee.loadingViewState.observeForever { states.add(it) }

        testee.onReceivedError(OMITTED, "http://example.com/next", "ERROR_UNKNOWN")
        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))

        assertTrue(states.none { !it.isLoading })
        assertEquals(true, loadingViewState().isLoading)
        assertEquals(10, loadingViewState().progress)
    }

    @Test
    fun whenWillOverrideUrlWhileAlreadyLoadingAfterPendingClearedThenProgressNotReset() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        testee.onReceivedError(OMITTED, "http://example.com/next", "ERROR_UNKNOWN")
        testee.progressChanged(30, WebViewNavigationState(mockStack, 30))

        testee.willOverrideUrl("http://www.example.com/next")
        testee.onMainFrameNavigationDecided(true)

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(30, loadingViewState().progress)
    }

    @Test
    fun whenWillOverrideUrlAfterCommitWhileStillLoadingThenProgressNotReset() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        testee.onMainFrameNavigationCommitted()
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))

        testee.willOverrideUrl("http://example.com/client-redirect")
        testee.onMainFrameNavigationDecided(true)

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(50, loadingViewState().progress)
    }

    @Test
    fun whenHttpsUpgradeSequenceThenSingleBarCycleAndProgressNeverGoesBackwards() {
        enableStartProgressAtIntent()
        whenever(mockOmnibarConverter.convertQueryToUrl("example.com", null)).thenReturn("http://example.com")
        val states = mutableListOf<LoadingViewState>()
        testee.loadingViewState.observeForever { states.add(it) }

        testee.onUserSubmittedQuery("example.com")
        testee.progressChanged(10, WebViewNavigationState(mockStack, 10))
        testee.onReceivedError(OMITTED, "http://example.com/", "ERROR_UNKNOWN")
        testee.willOverrideUrl("https://www.example.com/")
        testee.onMainFrameNavigationDecided(true)
        testee.progressChanged(30, WebViewNavigationState(mockStack, 30))
        testee.onMainFrameNavigationCommitted()
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        val starts = states.zipWithNext().count { (previous, current) -> !previous.isLoading && current.isLoading }
        val backwards = states.zipWithNext().count { (previous, current) ->
            previous.isLoading && current.isLoading && current.progress < previous.progress
        }
        assertEquals(1, starts)
        assertEquals(0, backwards)
        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenSecondRedirectHopAfterNavigationRequestedThenWebContentNotBlankedOut() =
        runTest {
            enableStartProgressAtIntent()
            testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
            testee.willOverrideUrl("http://example.com/hop1")
            testee.onMainFrameNavigationDecided(true)

            testee.willOverrideUrl("http://example.com/hop2")
            testee.onMainFrameNavigationDecided(true)
            advanceTimeBy(2000)

            assertCommandNotIssued<Command.HideWebContent>()
            assertEquals(true, loadingViewState().isLoading)
        }

    @Test
    fun whenSerpQuerySubmittedThenLoadingStartedBeforeNavigateCommand() {
        enableStartProgressAtIntent()
        whenever(mockOmnibarConverter.convertQueryToUrl("cats", null)).thenReturn("https://duckduckgo.com/?q=cats")
        val loadingAtNavigate = recordLoadingAtNavigate()

        testee.onUserSubmittedQuery("cats")

        assertEquals(listOf(true), loadingAtNavigate)
    }

    @Test
    fun whenAutocompleteSuggestionSelectedThenLoadingStartedBeforeNavigateCommand() =
        runTest {
            givenQueryConvertsTo("https://example.com/target")
            enableStartProgressAtIntent()
            val loadingAtNavigate = recordLoadingAtNavigate()

            testee.userSelectedAutocomplete(AutoCompleteDefaultSuggestion("cats"))
            advanceUntilIdle()

            assertEquals(listOf(true), loadingAtNavigate)
        }

    @Test
    fun whenBookmarkOpenedThenLoadingStartedBeforeNavigateCommand() {
        givenQueryConvertsTo("https://example.com/target")
        enableStartProgressAtIntent()
        val loadingAtNavigate = recordLoadingAtNavigate()

        testee.onUserSubmittedQuery("https://example.com/saved", FromBookmark)

        assertEquals(listOf(true), loadingAtNavigate)
    }

    @Test
    fun whenRefreshRequestedOnCompletedPageThenLoadingNotStarted() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        val states = recordLoadingStates()

        testee.onRefreshRequested(triggeredByUser = true)

        assertCommandIssued<NavigationCommand.Refresh>()
        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenRefreshRequestedWhileLoadingThenProgressKeepsFlowing() {
        enableStartProgressAtIntent()
        reportProgress(50)

        testee.onRefreshRequested(triggeredByUser = true)
        reportProgress(70)

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(70, loadingViewState().progress)
    }

    @Test
    fun whenRedirectChainOfThreeHopsThenSingleBarCycleAndNoBlankingBeforeCommit() =
        runTest {
            enableStartProgressAtIntent()
            completeLoadedPage()
            val states = recordLoadingStates()

            testee.willOverrideUrl("http://example.com/hop1")
            testee.onMainFrameNavigationDecided(true)
            advanceTimeBy(2000)
            assertCommandNotIssued<Command.HideWebContent>()
            testee.willOverrideUrl("http://example.com/hop2")
            testee.onMainFrameNavigationDecided(true)
            testee.willOverrideUrl("http://example.com/hop3")
            testee.onMainFrameNavigationDecided(true)
            advanceTimeBy(2000)
            testee.onMainFrameNavigationCommitted()
            testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
            reportProgress(30)
            reportProgress(100)

            assertEquals(1, states.loadingStarts())
            assertEquals(0, states.progressDecreasesWhileLoading())
            assertCommandNotIssued<Command.HideWebContent>()
            assertEquals(false, loadingViewState().isLoading)
            assertEquals(100, loadingViewState().progress)
        }

    @Test
    fun whenRedirectHopResolvesToAppLinkHandledExternallyThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/hop1")
        testee.onMainFrameNavigationDecided(true)
        whenever(mockAppLinksHandler.handleAppLink(any(), any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), any())).thenReturn(true)

        val handled = testee.handleAppLink(SpecialUrlDetector.UrlType.AppLink(uriString = "http://app.example.com/hop2"), true, true)
        testee.onMainFrameNavigationDecided(false)

        assertTrue(handled)
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenRedirectHopResolvesToEmailThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/hop1")
        testee.onMainFrameNavigationDecided(true)

        testee.sendEmailRequested("someone@example.com")
        testee.onMainFrameNavigationDecided(false)

        assertCommandIssued<Command.SendEmail>()
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenRedirectHopResolvesToTelephoneThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/hop1")
        testee.onMainFrameNavigationDecided(true)

        testee.dialTelephoneNumberRequested("+1234567890")
        testee.onMainFrameNavigationDecided(false)

        assertCommandIssued<Command.DialNumber>()
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenRedirectHopResolvesToSmsThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/hop1")
        testee.onMainFrameNavigationDecided(true)

        testee.sendSmsRequested("+1234567890")
        testee.onMainFrameNavigationDecided(false)

        assertCommandIssued<Command.SendSms>()
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenRedirectHopResolvesToNonHttpAppLinkThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        testee.willOverrideUrl("http://example.com/hop1")
        testee.onMainFrameNavigationDecided(true)

        val handled = testee.handleNonHttpAppLink(
            SpecialUrlDetector.UrlType.NonHttpAppLink("market://details?id=com.example", Intent(), null),
            hasGesture = false,
        )
        testee.onMainFrameNavigationDecided(false)

        assertTrue(handled)
        assertCommandIssued<Command.HandleNonHttpAppLink>()
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenTrackingLinkProcessingStartsThenLoadingNotStartedEarlyAndProgressKeepsFlowing() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        val states = recordLoadingStates()

        testee.startProcessingTrackingLink()

        assertTrue(states.none { it.isLoading })
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(40)
        assertEquals(true, loadingViewState().isLoading)
        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenTrackingLinkProcessingStartsWhileLoadingThenProgressKeepsFlowing() {
        enableStartProgressAtIntent()
        reportProgress(50)

        testee.startProcessingTrackingLink()
        reportProgress(60)

        assertEquals(60, loadingViewState().progress)
    }

    @Test
    fun whenCloakedAmpLinkHandledThenLoadingNotStartedEarlyAndProgressKeepsFlowing() {
        enableStartProgressAtIntent()
        reportProgress(50)
        val states = recordLoadingStates()

        testee.handleCloakedAmpLink("http://example.com/amp")
        reportProgress(60)

        assertCommandIssued<Command.ExtractUrlFromCloakedAmpLink>()
        assertTrue(states.none { it.progress == 0 })
        assertEquals(60, loadingViewState().progress)
    }

    @Test
    fun whenCloakedAmpLinkSubmittedThenNoPendingNavigationBlocksProgress() {
        givenQueryConvertsTo("https://example.com/target")
        enableStartProgressAtIntent()
        completeLoadedPage()
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.CloakedAmpLink("http://example.com/amp"))
        val states = recordLoadingStates()

        testee.onUserSubmittedQuery("http://example.com/amp")

        assertTrue(states.none { it.isLoading })
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(40)
        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenInlinePdfRequestedAfterNavigationRequestedThenPdfLoadingDrivesBar() =
        runTest {
            enableStartProgressAtIntent()
            completeLoadedPage()
            testee.willOverrideUrl("https://example.com/doc.pdf")
            testee.onMainFrameNavigationDecided(true)
            whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
            whenever(mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false))
                .thenReturn(PdfDownloadResult.Success(Uri.parse("file:///cache/doc.pdf")))

            testee.requestFileDownload(mockWebView, "https://example.com/doc.pdf", null, "application/pdf", true, false)

            assertCommandIssued<Command.ShowPdfInTab>()
            assertEquals(false, loadingViewState().isLoading)
            reportProgress(40)
            assertEquals(40, loadingViewState().progress)
        }

    @Test
    fun whenLinkOpenedInNewTabRightAfterNavigationRequestedThenBarNeverShown() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        val states = recordLoadingStates()

        testee.willOverrideUrl("http://example.com/next")
        testee.openLinkInNewTab(Uri.parse("http://example.com/next"))
        testee.onMainFrameNavigationDecided(false)

        assertEquals(false, loadingViewState().isLoading)
        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenOutgoingPageLoadingAndLinkBecomesDownloadThenOutgoingBarKeepsRunning() {
        enableStartProgressAtIntent()
        reportProgress(50)
        val states = recordLoadingStates()

        testee.willOverrideUrl("http://example.com/file.zip")
        testee.onMainFrameNavigationDecided(true)
        testee.requestFileDownload(mockWebView, "blob:https://example.com/abc", null, "application/zip", true, false)
        reportProgress(70)

        assertTrue(states.none { !it.isLoading })
        assertEquals(70, loadingViewState().progress)
    }

    @Test
    fun whenOutgoingPageLoadingAndLinkOpensInNewTabThenOutgoingBarKeepsRunning() {
        enableStartProgressAtIntent()
        reportProgress(50)
        val states = recordLoadingStates()

        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        testee.openLinkInNewTab(Uri.parse("http://example.com/next"))
        testee.onMainFrameNavigationDecided(false)
        reportProgress(70)

        assertTrue(states.none { !it.isLoading })
        assertEquals(70, loadingViewState().progress)
    }

    @Ignore(
        "Known gap, out of scope of the design: no commit and no error (e.g. HTTP 204) reaches the app, only the page load timeout releases the bar",
    )
    @Test
    fun whenNavigationNeverCommitsAndPageFinishedThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/no-content")
        testee.onMainFrameNavigationDecided(true)

        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "http://example.com/")

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenHashOnlySubmitThenBarNotStartedAndLoadingNeverStuck() {
        val states = givenCompletedPageThenSubmit("https://example.com/a", "https://example.com/a#b")

        assertTrue(states.none { it.isLoading })
        testee.navigationStateChanged(buildWebNavigation(originalUrl = "https://example.com/a", currentUrl = "https://example.com/a#b"))
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenHashOnlySubmitConvertsToSchemeLessUrlThenBarNotStarted() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        loadUrl("http://example.com/a")
        givenQueryConvertsTo("example.com/a#b")
        val states = recordLoadingStates()

        testee.onUserSubmittedQuery("example.com/a#b")

        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenSubmitChangesFragmentOnlyThenBarNotStarted() {
        val states = givenCompletedPageThenSubmit("https://example.com/a#b", "https://example.com/a#c")

        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenSubmitRemovesFragmentThenBarStarted() {
        val states = givenCompletedPageThenSubmit("https://example.com/a#b", "https://example.com/a")

        assertEquals(1, states.loadingStarts())
    }

    @Test
    fun whenSubmitDifferentPathWithFragmentThenBarStarted() {
        val states = givenCompletedPageThenSubmit("https://example.com/a", "https://example.com/b#c")

        assertEquals(1, states.loadingStarts())
    }

    @Test
    fun whenSubmitSameUrlWithoutFragmentThenBarStarted() {
        val states = givenCompletedPageThenSubmit("https://example.com/a", "https://example.com/a")

        assertEquals(1, states.loadingStarts())
    }

    @Test
    fun whenSubmitFragmentUrlWithNoCurrentPageThenBarStarted() {
        givenQueryConvertsTo("https://example.com/a#b")
        enableStartProgressAtIntent()
        val states = recordLoadingStates()

        testee.onUserSubmittedQuery("https://example.com/a#b")

        assertEquals(1, states.loadingStarts())
    }

    @Test
    fun whenHashOnlySubmitAndFlagOffThenBarNotStarted() {
        loadUrl("https://example.com/a")
        givenQueryConvertsTo("https://example.com/a#b")
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = false))
        val states = recordLoadingStates()

        testee.onUserSubmittedQuery("https://example.com/a#b")

        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenFlagOffAndOmittedErrorAfterCompletedPageThenProgressStillIgnoredUntilPageStarted() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = false))
        setBrowserShowing(true)
        completeLoadedPage()

        testee.onReceivedError(OMITTED, "http://example.com/next", "ERROR_UNKNOWN")
        reportProgress(30)

        assertEquals(100, loadingViewState().progress)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(30)
        assertEquals(30, loadingViewState().progress)
    }

    @Test
    fun whenFlagOffAndVisibleErrorAfterCompletedPageThenProgressStillIgnoredUntilPageStarted() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = false))
        setBrowserShowing(true)
        completeLoadedPage()

        testee.onReceivedError(BAD_URL, "http://example.com/next", "ERROR_UNKNOWN")
        reportProgress(30)

        assertEquals(100, loadingViewState().progress)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(30)
        assertEquals(30, loadingViewState().progress)
    }

    @Test
    fun whenSameDocumentUrlChangesAfterCommitThenBarNotStartedAndProgressNotBlocked() {
        enableStartProgressAtIntent()
        loadUrl("https://example.com/a")
        val states = recordLoadingStates()

        testee.onHistoryUrlChanged("https://example.com/a#b")
        updateUrl("https://example.com/a", "https://example.com/a#c", isBrowserShowing = true)

        assertTrue(states.none { it.isLoading })
        reportProgress(40)
        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenVisibleErrorBeforeCommitThenAtMostOneBarCycle() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        val states = recordLoadingStates()

        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        testee.onReceivedError(BAD_URL, "http://example.com/next", "ERROR_HOST_LOOKUP")
        assertEquals(true, loadingViewState().isLoading)
        reportProgress(30)
        reportProgress(100)

        assertEquals(1, states.loadingStarts())
    }

    @Test
    fun whenOmittedErrorThenNoFurtherLoadAndOutgoingProgress100ThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        testee.onReceivedError(OMITTED, "http://example.com/next", "ERROR_UNKNOWN")

        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenSslErrorAfterNavigationRequestedThenLoadingEnds() {
        givenNavigationRequestedThenSslError()

        assertCommandIssued<Command.ShowSSLError>()
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenSslErrorProceededThenProgressOfCommittedPageIsNotSwallowed() {
        givenNavigationRequestedThenSslError()

        testee.onSSLCertificateWarningAction(Action.Proceed, exampleUrl, false)
        setBrowserShowing(true)
        reportProgress(40)

        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenSslErrorLeftThenProgressOfCommittedPageIsNotSwallowed() {
        givenNavigationRequestedThenSslError()

        testee.onSSLCertificateWarningAction(Action.LeaveSite, exampleUrl, false)
        testee.recoverFromWarningPage(showBrowser = true)
        reportProgress(40)

        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenSslErrorLeftWithoutHistoryThenProgressOfCommittedPageIsNotSwallowed() {
        givenNavigationRequestedThenSslError()

        testee.onSSLCertificateWarningAction(Action.LeaveSite, exampleUrl, false)
        testee.recoverFromWarningPage(showBrowser = false)
        setBrowserShowing(true)
        reportProgress(40)

        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenMaliciousSiteWarningAfterNavigationRequestedThenLoadingEndsAndVisitSiteRestartsAndCompletes() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        val maliciousUri = "https://www.malicious.com".toUri()
        testee.willOverrideUrl(maliciousUri.toString())
        testee.onMainFrameNavigationDecided(true)

        testee.onReceivedMaliciousSiteWarning(maliciousUri, Feed.PHISHING, exempted = false, clientSideHit = false, isMainframe = true)

        assertEquals(false, loadingViewState().isLoading)
        testee.onMaliciousSiteUserAction(VisitSite, maliciousUri, Feed.PHISHING, activeCustomTab = false)
        assertEquals(true, loadingViewState().isLoading)
        setBrowserShowing(true)
        testee.onMainFrameNavigationCommitted()
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(60)
        assertEquals(60, loadingViewState().progress)
        reportProgress(100)
        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenVisitSiteFromMaliciousSiteWarningAndPageStartsThenBrowserShows() {
        val maliciousUri = "https://www.malicious.com".toUri()
        testee.onReceivedMaliciousSiteWarning(maliciousUri, Feed.PHISHING, exempted = false, clientSideHit = false, isMainframe = true)
        assertFalse(browserViewState().browserShowing)
        assertTrue(browserViewState().maliciousSiteBlocked)
        assertFalse(browserViewState().isNewTabPageShowing)

        testee.onMaliciousSiteUserAction(VisitSite, maliciousUri, Feed.PHISHING, activeCustomTab = false)
        testee.onReceivedMaliciousSiteWarning(maliciousUri, Feed.PHISHING, exempted = true, clientSideHit = true, isMainframe = true)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        assertTrue(browserViewState().browserShowing)
        assertFalse(browserViewState().maliciousSiteBlocked)
    }

    @Test
    fun whenWarningPageCallbackGuardDisabledThenWarningCountsAsNewTabPage() {
        fakeWarningPageCallbackGuardFeature.self().setRawStoredState(State(enable = false))
        val maliciousUri = "https://www.malicious.com".toUri()
        testee.onReceivedMaliciousSiteWarning(maliciousUri, Feed.PHISHING, exempted = false, clientSideHit = false, isMainframe = true)
        assertTrue(testee.isNewTabPageShowing(browserViewState()))

        testee.onMaliciousSiteUserAction(VisitSite, maliciousUri, Feed.PHISHING, activeCustomTab = false)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        assertFalse(browserViewState().browserShowing)
        assertTrue(browserViewState().maliciousSiteBlocked)
    }

    @Test
    fun whenPageStartsLateUnderMaliciousSiteWarningThenWarningStays() {
        val maliciousUri = "https://www.malicious.com".toUri()
        testee.onReceivedMaliciousSiteWarning(maliciousUri, Feed.PHISHING, exempted = false, clientSideHit = false, isMainframe = true)

        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        assertFalse(browserViewState().browserShowing)
        assertTrue(browserViewState().maliciousSiteBlocked)
    }

    @Test
    fun whenSecondMaliciousSiteWarningAfterVisitSiteAndPageStartsLateThenWarningStays() {
        val maliciousUri = "https://www.malicious.com".toUri()
        testee.onReceivedMaliciousSiteWarning(maliciousUri, Feed.PHISHING, exempted = false, clientSideHit = false, isMainframe = true)
        testee.onMaliciousSiteUserAction(VisitSite, maliciousUri, Feed.PHISHING, activeCustomTab = false)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        val otherMaliciousUri = "https://www.other-malicious.com".toUri()
        testee.onReceivedMaliciousSiteWarning(otherMaliciousUri, Feed.MALWARE, exempted = false, clientSideHit = false, isMainframe = true)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        assertFalse(browserViewState().browserShowing)
        assertTrue(browserViewState().maliciousSiteBlocked)
    }

    @Test
    fun whenCommittedPageFailsWithHttpErrorThenSingleBarCycle() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        val states = recordLoadingStates()

        testee.willOverrideUrl("http://example.com/missing")
        testee.onMainFrameNavigationDecided(true)
        testee.onMainFrameNavigationCommitted()
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(40)
        reportProgress(100)

        assertEquals(1, states.loadingStarts())
        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenPageLoadTimesOutWhileNavigationPendingThenLoadingEnds() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl("http://example.com/slow")
        testee.onMainFrameNavigationDecided(true)

        testee.onPageLoadTimeout()

        assertCommandIssued<Command.WebViewError>()
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenBackPressedThenLoadingNotStartedEarly() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        setupNavigation(isBrowsing = true, canGoBack = true, stepsToPreviousPage = 1)
        val states = recordLoadingStates()

        assertTrue(testee.onUserPressedBack())

        assertCommandIssued<NavigationCommand.NavigateBack>()
        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenForwardPressedThenLoadingNotStartedEarly() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        setupNavigation(isBrowsing = true, canGoForward = true)
        val states = recordLoadingStates()

        testee.onUserPressedForward()

        assertCommandIssued<NavigationCommand.NavigateForward>()
        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenBackPressedWhileNavigationPendingThenCommitOfBackTargetCompletesBar() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        setupNavigation(isBrowsing = true, canGoBack = true, stepsToPreviousPage = 1)
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.onUserPressedBack()
        testee.onMainFrameNavigationCommitted()
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(40)
        assertEquals(40, loadingViewState().progress)
        reportProgress(100)

        assertCommandIssued<NavigationCommand.NavigateBack>()
        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenGoingHomeWhileNavigationPendingThenLoadingEndsAndLaterCommitFlows() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.onUserPressedBack()

        assertEquals(false, loadingViewState().isLoading)
        setBrowserShowing(true)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(40)
        assertEquals(true, loadingViewState().isLoading)
        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenWebSessionRestoredThenLoadingNotStartedEarly() =
        runTest {
            enableStartProgressAtIntent()
            webViewSessionStorage.stub { onBlocking { restoreSession(anyOrNull(), anyString()) }.thenReturn(true) }
            val states = recordLoadingStates()

            testee.restoreWebViewState(null, "foo.com")

            assertTrue(states.none { it.isLoading })
        }

    @Test
    fun whenWebSessionNotRestorableThenFallbackNavigationStartsLoadingBeforeNavigate() =
        runTest {
            givenQueryConvertsTo("https://example.com/target")
            enableStartProgressAtIntent()
            webViewSessionStorage.stub { onBlocking { restoreSession(anyOrNull(), anyString()) }.thenReturn(false) }
            val loadingAtNavigate = recordLoadingAtNavigate()

            testee.restoreWebViewState(null, "foo.com")

            assertEquals(listOf(true), loadingAtNavigate)
        }

    @Test
    fun whenRapidRepeatedTapsWithoutCommitThenSingleBarCycleAndCommitCompletes() {
        enableStartProgressAtIntent()
        completeLoadedPage()
        val states = recordLoadingStates()

        repeat(3) {
            testee.willOverrideUrl("http://example.com/next")
            testee.onMainFrameNavigationDecided(true)
        }
        testee.onMainFrameNavigationCommitted()
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(40)
        reportProgress(100)

        assertEquals(1, states.loadingStarts())
        assertEquals(1, states.count { it.isLoading && it.progress == 0 })
        assertEquals(0, states.progressDecreasesWhileLoading())
        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenQuerySubmittedWhileLinkNavigationPendingThenSingleBarCycle() {
        givenQueryConvertsTo("https://example.com/target")
        enableStartProgressAtIntent()
        completeLoadedPage()
        val states = recordLoadingStates()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.onUserSubmittedQuery("cats")

        assertCommandIssued<Navigate>()
        assertEquals(1, states.loadingStarts())
        assertEquals(1, states.count { it.isLoading && it.progress == 0 })
        assertEquals(0, states.progressDecreasesWhileLoading())
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenDuckAiLinkSubmittedAndOpensDuckAiScreenThenLoadingNotStarted() {
        givenQueryConvertsTo("https://example.com/target")
        enableStartProgressAtIntent()
        completeLoadedPage()
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink)
        val states = recordLoadingStates()

        testee.onUserSubmittedQuery("https://duckduckgo.com/?q=hi&ia=chat&duckai=5")

        verify(mockDuckChat).openDuckChat(DuckChatEntryPoint.DIRECT_URL)
        assertTrue(states.none { it.isLoading })
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(40)
        assertEquals(40, loadingViewState().progress)
    }

    @Test
    fun whenBehaviourUpdateDisabledAndStartProgressAtIntentEnabledThenNoEarlyStart() {
        givenQueryConvertsTo("https://example.com/target")
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = false))
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        val states = recordLoadingStates()

        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)
        testee.onUserSubmittedQuery("cats")

        assertTrue(states.none { it.isLoading })
    }

    @Test
    fun whenBehaviourUpdateTurnedOffBetweenStartAndCommitThenProgressStillFlows() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = false))
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(80)

        assertEquals(80, loadingViewState().progress)
    }

    @Test
    fun whenStartProgressAtIntentTurnedOffBetweenStartAndCommitThenProgressStillFlows() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = false))
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(80)

        assertEquals(80, loadingViewState().progress)
    }

    @Test
    fun whenCommittedPageReaches100AfterNavigationRequestedThenCompletionEffectsFireOnce() {
        enableStartProgressAtIntent()
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        testee.onMainFrameLoadStarted(7L)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())
        reportProgress(96)
        reportProgress(100)

        verify(mockPageLoadWideEvent, times(1)).onProgressChanged(any(), eq(7L))
        assertCommandIssuedTimes<Command.RefreshUserAgent>(1)
        verify(mockNavigationAwareLoginDetector, times(1)).onEvent(NavigationEvent.PageFinished)
    }

    @Test
    fun whenOutgoingPageReaches100WhileNavigationPendingThenItsCompletionEffectsStillFire() {
        enableStartProgressAtIntent()
        reportProgress(50)
        testee.willOverrideUrl("http://example.com/next")
        testee.onMainFrameNavigationDecided(true)

        reportProgress(100)

        assertCommandIssued<Command.RefreshUserAgent>()
        verify(mockNavigationAwareLoginDetector).onEvent(NavigationEvent.PageFinished)
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenAdBlockingBadgeDeferredDuringLoadAfterNavigationRequestedThenFlushedAtProgress100() =
        runTest {
            enableStartProgressAtIntent()
            givenAdBlockingBadgeWillShow()
            testee.willOverrideUrl("https://www.youtube.com/watch?v=abc")
            testee.onMainFrameNavigationDecided(true)
            testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

            loadUrl("https://www.youtube.com/watch?v=abc")
            advanceUntilIdle()
            assertCommandNotIssued<Command.StartAdBlockingAnimation>()
            reportProgress(100)

            assertCommandIssued<Command.StartAdBlockingAnimation>()
        }

    @Test
    fun whenProgressBarUpgradeEnabledThenRawProgressPassedThrough() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        setBrowserShowing(true)

        testee.progressChanged(15, WebViewNavigationState(mockStack, 15))
        assertEquals(15, loadingViewState().progress)
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenProgressBarUpgradeDisabledThenProgressFlooredAtFixedProgress() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = false))
        setBrowserShowing(true)

        testee.progressChanged(15, WebViewNavigationState(mockStack, 15))
        assertEquals(50, loadingViewState().progress)
        assertEquals(true, loadingViewState().isLoading)
    }

    @Test
    fun whenProgressChangedFiresWhileBrowserNotShowingThenWebNavigationStateStillUpdatedSoBackPressNavigatesBack() {
        // Regression: the browserShowing early-return in progressChanged once skipped
        // navigationStateChanged, leaving webNavigationState stale. A subsequent back press
        // saw canGoBack=false and exited the browser instead of navigating to the previous page.
        whenever(mockStack.currentIndex).thenReturn(1)
        setBrowserShowing(false)

        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))

        setBrowserShowing(true)
        val handled = testee.onUserPressedBack()

        assertTrue(handled)
        assertCommandIssued<NavigationCommand.NavigateBack>()
    }

    @Test
    fun whentrackersDetectedThenPrivacyGradeIsUpdated() {
        val grade = privacyShieldState().privacyShield
        loadUrl("https://example.com")
        val entity = TestingEntity("Network1", "Network1", 10.0)
        for (i in 1..10) {
            testee.trackerDetected(
                TrackingEvent(
                    documentUrl = "https://example.com",
                    trackerUrl = "",
                    categories = null,
                    entity = entity,
                    surrogateId = null,
                    status = TrackerStatus.ALLOWED,
                    type = TrackerType.OTHER,
                ),
            )
        }
        assertNotEquals(grade, privacyShieldState().privacyShield)
    }

    @Test
    fun whenOnSiteChangedThenPrivacyShieldIsUpdated() {
        givenCurrentSite("https://www.example.com/").also {
            whenever(it.privacyProtection()).thenReturn(PROTECTED)
        }
        loadUrl("https://example.com")
        val entity = TestingEntity("Network1", "Network1", 10.0)
        for (i in 1..10) {
            testee.trackerDetected(
                TrackingEvent(
                    documentUrl = "https://example.com",
                    trackerUrl = "",
                    categories = null,
                    entity = entity,
                    surrogateId = null,
                    status = TrackerStatus.ALLOWED,
                    type = TrackerType.OTHER,
                ),
            )
        }
        assertEquals(PROTECTED, privacyShieldState().privacyShield)
    }

    @Test
    fun whenProgressChangesAndIsProcessingTrackingLinkThenVisualProgressEqualsFixedProgress() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = false))
        setBrowserShowing(true)
        testee.startProcessingTrackingLink()
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertEquals(50, loadingViewState().progress)
    }

    @Test
    fun whenInitialisedThenPrivacyGradeIsNotShown() {
        assertFalse(browserViewState().showPrivacyShield.isEnabled())
    }

    @Test
    fun whenUrlUpdatedThenPrivacyGradeIsShown() {
        loadUrl("")
        assertTrue(browserViewState().showPrivacyShield.isEnabled())
    }

    @Test
    fun whenInitialisedThenFireButtonIsShown() {
        assertTrue(browserViewState().fireButton is HighlightableButton.Visible)
    }

    @Test
    fun whenInitialisedThenMenuHighlightIsHidden() {
        assertFalse(browserViewState().showBrowserMenuHighlight)
    }

    @Test
    fun whenOwnTabHighlightIsOnThenMenuHighlightIsShown() {
        tabMenuHighlights.getValue("abc").value = true

        assertTrue(browserViewState().showBrowserMenuHighlight)
    }

    @Test
    fun whenAnotherTabHighlightIsOnThenMenuHighlightIsHidden() {
        tabMenuHighlights.getValue("other").value = true

        assertFalse(browserViewState().showBrowserMenuHighlight)
    }

    @Test
    fun whenOwnTabHighlightFlipsThenMenuHighlightFollows() {
        tabMenuHighlights.getValue("abc").value = true
        assertTrue(browserViewState().showBrowserMenuHighlight)

        tabMenuHighlights.getValue("abc").value = false
        assertFalse(browserViewState().showBrowserMenuHighlight)
    }

    @Test
    fun whenAppHighlightIsOnThenMenuHighlightIsShown() {
        appMenuHighlight.value = true

        assertTrue(browserViewState().showBrowserMenuHighlight)
    }

    @Test
    fun whenViewModeExcludesAppHighlightThenMenuHighlightIsHidden() {
        appMenuHighlight.value = true

        testee.onBrowserMenuViewModeChanged(BrowserViewMode.NewTab)

        assertFalse(browserViewState().showBrowserMenuHighlight)
    }

    @Test
    fun whenViewModeIsCustomTabThenNoHighlightIsShown() {
        appMenuHighlight.value = true
        tabMenuHighlights.getValue("abc").value = true

        testee.onBrowserMenuViewModeChanged(BrowserViewMode.CustomTab)

        assertFalse(browserViewState().showBrowserMenuHighlight)
    }

    @Test
    fun whenTriggeringAutocompleteThenAutoCompleteSuggestionsShown() =
        runTest {
            whenever(mockAutoCompleteService.autoComplete("foo")).thenReturn(emptyList())
            doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
            testee.triggerAutocomplete("foo", true, hasQueryChanged = true)
            assertTrue(autoCompleteViewState().showSuggestions)
        }

    @Test
    fun whenTriggeringAutoCompleteButNoQueryChangeThenAutoCompleteSuggestionsNotShown() {
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
        testee.triggerAutocomplete("foo", true, hasQueryChanged = false)
        assertFalse(autoCompleteViewState().showSuggestions)
    }

    @Test
    fun whenTriggeringAutocompleteWithUrlAndUserHasFavoritesThenAutoCompleteShowsFavorites() {
        testee.autoCompleteViewState.value =
            autoCompleteViewState().copy(
                favorites = listOf(
                    QuickAccessFavorite(
                        Favorite(
                            UUID.randomUUID().toString(),
                            "title",
                            exampleUrl,
                            lastModified = "timestamp",
                            1,
                        ),
                    ),
                ),
            )
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
        testee.triggerAutocomplete("https://example.com", true, hasQueryChanged = false)
        assertFalse(autoCompleteViewState().showSuggestions)
        assertTrue(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenTriggeringAutocompleteWithUrlAndNoFavoritesThenFocusedViewShown() {
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
        testee.triggerAutocomplete("https://example.com", true, hasQueryChanged = false)
        assertFalse(autoCompleteViewState().showSuggestions)
        assertTrue(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenTriggeringAutocompleteWithEmptyQueryWhileBrowsingThenFocusedViewShown() {
        setBrowserShowing(true)
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
        testee.triggerAutocomplete("", true, hasQueryChanged = false)
        assertFalse(autoCompleteViewState().showSuggestions)
        assertTrue(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenUrlExpandedOnFocusThenAutoCompleteSuggestionsNotShown() = runTest {
        val siteUrl = "https://example.com/"
        loadUrl(siteUrl, title = "Example", isBrowserShowing = true)
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
        testee.triggerAutocomplete(siteUrl, true, hasQueryChanged = true)
        assertFalse(autoCompleteViewState().showSuggestions)
        assertTrue(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenUserTypesNewQueryThenAutoCompleteSuggestionsShown() = runTest {
        val siteUrl = "https://example.com/"
        loadUrl(siteUrl, title = "Example", isBrowserShowing = true)
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
        testee.triggerAutocomplete("new query", true, hasQueryChanged = true)
        assertTrue(autoCompleteViewState().showSuggestions)
        assertFalse(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenTriggeringAutocompleteOnSerpOnFirstFocusWithPrefilledQueryThenAutoCompleteSuggestionsShown() = runTest {
        val serpUrl = "https://duckduckgo.com/?q=cats"
        loadUrl(serpUrl, title = "cats", isBrowserShowing = true)
        whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoQueryUrl(serpUrl)).thenReturn(true)
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled

        // First focus on SERP fires triggerAutocomplete with hasQueryChanged=false. Autocomplete
        // suggestions should still be shown so the user can refine the pre-filled query.
        testee.triggerAutocomplete("cats", true, hasQueryChanged = false)

        assertTrue(autoCompleteViewState().showSuggestions)
        assertFalse(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenTriggeringAutocompleteOnSerpOnSecondFocusWithPrefilledQueryThenAutoCompleteSuggestionsShown() = runTest {
        val serpUrl = "https://duckduckgo.com/?q=cats"
        loadUrl(serpUrl, title = "cats", isBrowserShowing = true)
        whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoQueryUrl(serpUrl)).thenReturn(true)
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled

        // Second focus on SERP fires showSuggestions with hasQueryChanged=true.
        testee.triggerAutocomplete("cats", true, hasQueryChanged = true)

        assertTrue(autoCompleteViewState().showSuggestions)
        assertFalse(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenTriggeringAutocompleteOnSerpWithEmptyQueryThenFocusedViewShown() = runTest {
        val serpUrl = "https://duckduckgo.com/?q=cats"
        loadUrl(serpUrl, title = "cats", isBrowserShowing = true)
        whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoQueryUrl(serpUrl)).thenReturn(true)
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled

        // After clearing the query with the X button on SERP, the focused view (favorites/Dax logo)
        // should be shown instead of autocomplete suggestions.
        testee.triggerAutocomplete("", true, hasQueryChanged = true)

        assertFalse(autoCompleteViewState().showSuggestions)
        assertTrue(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenAutoCompleteSuggestionsShownThenFireAutocompleteDisplayed() = runTest {
        stubAutoCompleteSourcesForQuery()

        testee.triggerAutocomplete("query", hasFocus = true, hasQueryChanged = true)
        delay(500)

        verify(mockPixel).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED)
        verify(mockPixel).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED_DAILY, type = Daily())
    }

    @Test
    fun whenAutoCompleteSuggestionsShownAndThenSelectedThenAutocompleteDisplayedFiredOnce() = runTest {
        stubAutoCompleteSourcesForQuery()
        whenever(mockOmnibarConverter.convertQueryToUrl("query", null)).thenReturn("https://example.com")

        testee.triggerAutocomplete("query", hasFocus = true, hasQueryChanged = true)
        delay(500)
        testee.userSelectedAutocomplete(AutoCompleteDefaultSuggestion("query"))
        delay(500)

        verify(mockPixel).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED)
        verify(mockPixel).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED_DAILY, type = Daily())
    }

    @Test
    fun whenAutoCompleteSuggestionsShownAndThenGoneThenAutocompleteDisplayedFiredOnce() = runTest {
        stubAutoCompleteSourcesForQuery()

        testee.triggerAutocomplete("query", hasFocus = true, hasQueryChanged = true)
        delay(500)
        testee.autoCompleteSuggestionsGone()

        verify(mockPixel).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED)
        verify(mockPixel).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED_DAILY, type = Daily())
    }

    @Test
    fun whenAutoCompleteSuggestionsShownAgainForNewQueryThenFireAutocompleteDisplayedAgain() = runTest {
        stubAutoCompleteSourcesForQuery()

        testee.triggerAutocomplete("query", hasFocus = true, hasQueryChanged = true)
        delay(500)
        testee.triggerAutocomplete("", hasFocus = true, hasQueryChanged = true)
        testee.triggerAutocomplete("query", hasFocus = true, hasQueryChanged = true)
        delay(500)

        verify(mockPixel, times(2)).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED)
        verify(mockPixel, times(2)).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED_DAILY, type = Daily())
    }

    @Test
    fun whenAutoCompleteSuggestionsAreEmptyThenDoNotFireAutocompleteDisplayed() = runTest {
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
        whenever(mockAutoCompleteService.autoComplete("query")).thenReturn(emptyList())

        testee.triggerAutocomplete("query", hasFocus = true, hasQueryChanged = true)
        delay(500)

        verify(mockPixel, never()).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED)
        verify(mockPixel, never()).fire(
            pixel = eq(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED_DAILY),
            parameters = any(),
            encodedParameters = any(),
            type = any(),
        )
    }

    @Test
    fun whenRestoreOmnibarAutocompleteAndCacheEmptyThenReturnsNull() = runTest {
        // Default state: native input flag is false, cache initial value is empty.
        assertNull(testee.restoreOmnibarAutocomplete("foo"))
    }

    @Test
    fun whenRestoreOmnibarAutocompleteAndQueryDoesNotMatchCacheThenReturnsNull() = runTest {
        primeOmnibarAutocompleteCacheForQuery()
        delay(500)
        // Cache populated for "query"; ask for a different query.
        assertNull(testee.restoreOmnibarAutocomplete("different"))
    }

    @Test
    fun whenRestoreOmnibarAutocompleteAndCacheMatchesThenRestoresAndUpdatesViewState() = runTest {
        primeOmnibarAutocompleteCacheForQuery()
        delay(500)

        // Pretend the in-widget query changed the view state so we can prove the restore overwrote it.
        testee.autoCompleteViewState.value =
            autoCompleteViewState().copy(
                searchResults = AutoCompleteResult("widget-query", emptyList()),
                showSuggestions = true,
                showFocusedView = true,
            )

        val result = testee.restoreOmnibarAutocomplete("query")

        assertNotNull(result)
        assertEquals("query", result!!.query)
        assertTrue(result.suggestions.isNotEmpty())
        assertEquals("query", autoCompleteViewState().searchResults.query)
        assertFalse(autoCompleteViewState().showSuggestions)
        assertFalse(autoCompleteViewState().showFocusedView)
    }

    @Test
    fun whenRestoreOmnibarAutocompleteThenLastAutoCompleteStateUpdatedSoSubsequentGonePixelReflectsRestoredSuggestions() = runTest {
        primeOmnibarAutocompleteCacheForQuery()
        delay(500)

        // Overwrite lastAutoCompleteState with empty suggestions (simulating in-widget typing that
        // produced no results) so we can prove the restore re-populates it.
        testee.autoCompleteViewState.value =
            autoCompleteViewState().copy(searchResults = AutoCompleteResult("widget-query", emptyList()))
        assertNotNull(testee.restoreOmnibarAutocomplete("query"))

        testee.autoCompleteSuggestionsGone()

        verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_DISPLAYED_LOCAL_HISTORY)
    }

    @Test
    fun whenAutoCompleteSettingDisabledThenOmnibarAutocompleteCacheStaysEmpty() = runTest {
        doReturn(false).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled

        testee.onOmnibarTextRendered("query")
        delay(500)

        assertTrue(testee.omnibarAutocompleteCache.value.suggestions.isEmpty())
    }

    @Test
    fun whenOmnibarTextRenderedWithBlankThenOmnibarAutocompleteCacheStaysEmpty() = runTest {
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled

        testee.onOmnibarTextRendered("   ")
        delay(500)

        assertTrue(testee.omnibarAutocompleteCache.value.suggestions.isEmpty())
    }

    @Test
    fun whenNoSuggestQueryTimingThenQueryWaitsForTypingPause() = runTest {
        stubAutoCompleteSourcesForQuery()

        testee.triggerAutocomplete("query", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(250)
        assertEquals("", autoCompleteViewState().searchResults.query)

        advanceTimeBy(100)
        assertEquals("query", autoCompleteViewState().searchResults.query)
    }

    @Test
    fun whenTwoPhaseTimingThenQueriesSentAtPhase1MarksWhateverTheTypingSpeed() = runTest {
        useTwoPhaseTiming()

        testee.triggerAutocomplete("q", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(100)
        testee.triggerAutocomplete("qu", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(99)
        assertEquals("", autoCompleteViewState().searchResults.query)
        advanceTimeBy(2)
        assertEquals("qu", autoCompleteViewState().searchResults.query)

        testee.triggerAutocomplete("que", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(100)
        testee.triggerAutocomplete("quer", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(98)
        assertEquals("qu", autoCompleteViewState().searchResults.query)
        advanceTimeBy(2)
        assertEquals("quer", autoCompleteViewState().searchResults.query)
    }

    @Test
    fun whenTwoPhaseTimingAndPhase1OverThenQueriesDebounced() = runTest {
        useTwoPhaseTiming()

        testee.triggerAutocomplete("q", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(500)
        testee.triggerAutocomplete("qu", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(299)
        assertEquals("q", autoCompleteViewState().searchResults.query)
        advanceTimeBy(2)
        assertEquals("qu", autoCompleteViewState().searchResults.query)
    }

    @Test
    fun whenTwoPhaseTimingAndQueryClearedThenPhase1StartsAgain() = runTest {
        useTwoPhaseTiming()

        testee.triggerAutocomplete("q", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(1000)
        testee.triggerAutocomplete("", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(1000)
        testee.triggerAutocomplete("x", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(199)
        assertEquals("", autoCompleteViewState().searchResults.query)
        advanceTimeBy(2)
        assertEquals("x", autoCompleteViewState().searchResults.query)
    }

    @Test
    fun whenTwoPhaseTimingAndOmnibarRefocusedThenPhase1StartsAgain() = runTest {
        useTwoPhaseTiming()

        testee.triggerAutocomplete("q", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(1000)
        testee.triggerAutocomplete("q", hasFocus = false, hasQueryChanged = false)
        testee.triggerAutocomplete("q", hasFocus = true, hasQueryChanged = false)
        advanceTimeBy(1000)
        testee.triggerAutocomplete("qu", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(199)
        assertEquals("q", autoCompleteViewState().searchResults.query)
        advanceTimeBy(2)
        assertEquals("qu", autoCompleteViewState().searchResults.query)
    }

    @Test
    fun whenTwoPhaseTimingAndUserKeepsTypingThenPhase1ResultsShownWhenTheyArrive() = runTest {
        useTwoPhaseTiming()
        whenever(mockAutoCompleteService.autoComplete(any(), any(), any())).doSuspendableAnswer {
            delay(100)
            emptyList()
        }

        testee.triggerAutocomplete("q", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(150)
        testee.triggerAutocomplete("qu", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(100)
        testee.triggerAutocomplete("que", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(100)
        testee.triggerAutocomplete("quer", hasFocus = true, hasQueryChanged = true)

        assertEquals("qu", autoCompleteViewState().searchResults.query)
    }

    @Test
    fun whenTwoPhaseTimingAndInputOpensWithPrefilledTextThenPhase1StartsAtFirstKeystroke() = runTest {
        useTwoPhaseTiming()

        testee.onSearchInputOpened(prefill = "query")
        testee.triggerAutocomplete("query", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(1000)
        testee.triggerAutocomplete("query x", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(199)
        assertEquals("query", autoCompleteViewState().searchResults.query)
        advanceTimeBy(2)
        assertEquals("query x", autoCompleteViewState().searchResults.query)
    }

    @Test
    fun whenTwoPhaseTimingAndInputReopenedThenPhase1StartsAgain() = runTest {
        useTwoPhaseTiming()

        testee.onSearchInputOpened(prefill = "")
        testee.triggerAutocomplete("q", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(1000)
        testee.onSearchInputOpened(prefill = "q")
        testee.triggerAutocomplete("q", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(1000)
        testee.triggerAutocomplete("qu", hasFocus = true, hasQueryChanged = true)
        advanceTimeBy(199)
        assertEquals("q", autoCompleteViewState().searchResults.query)
        advanceTimeBy(2)
        assertEquals("qu", autoCompleteViewState().searchResults.query)
    }

    private suspend fun useTwoPhaseTiming() {
        suggestQueryTiming = SuggestQueryTiming(phase1MarksMillis = listOf(200L, 400L), debounceMillis = 300L)
        stubAutoCompleteSourcesForQuery()
        whenever(mockAutoCompleteService.autoComplete(any(), any(), any())).thenReturn(emptyList())
    }

    /** Stubs every autocomplete source so the AutoCompleteApi produces a non-empty result for "query". */
    private suspend fun stubAutoCompleteSourcesForQuery() {
        doReturn(true).whenever(mockAutoCompleteSettings).autoCompleteSuggestionsEnabled
        whenever(mockAutoCompleteService.autoComplete("query")).thenReturn(emptyList())
        whenever(mockSavedSitesRepository.getBookmarks()).thenReturn(
            flowOf(listOf(Bookmark("abc", "query", "https://example.com", lastModified = null))),
        )
        whenever(mockSavedSitesRepository.getFavorites()).thenReturn(
            flowOf(listOf(Favorite("abc", "query", "https://example.com", position = 1, lastModified = null))),
        )
        whenever(mockNavigationHistory.getHistory()).thenReturn(
            flowOf(listOf(VisitedPage("https://foo.com".toUri(), "query", listOf(LocalDateTime.now())))),
        )
        whenever(mockTabRepository.flowTabs).thenReturn(
            flowOf(listOf(TabEntity(tabId = "1", position = 1, url = "https://example.com", title = "query"))),
        )
        whenever(mockAutoCompleteScorer.score("query", "https://foo.com".toUri(), 1, "query")).thenReturn(1)
        whenever(mockUserStageStore.getUserAppStage()).thenReturn(ESTABLISHED)
    }

    /**
     * Stubs the autocomplete sources for "query" and triggers the omnibar cache pipeline.
     * Caller still needs to wait for the debounce.
     */
    private suspend fun primeOmnibarAutocompleteCacheForQuery() {
        stubAutoCompleteSourcesForQuery()

        testee.onOmnibarTextRendered("query")
    }

    @Test
    fun whenEnteringEmptyQueryThenHideKeyboardCommandNotIssued() {
        testee.onUserSubmittedQuery("")
        verify(mockCommandObserver, never()).onChanged(any<Command.HideKeyboard>())
    }

    @Test
    fun whenEnteringNonEmptyQueryThenHideKeyboardCommandIssued() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it == Command.HideKeyboard })
    }

    @Test
    fun whenEnteringAppLinkQueryAndShouldShowAppLinksPromptThenNavigateInBrowserAndSetPreviousUrlToNull() {
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it == Command.HideKeyboard })
        verify(mockAppLinksHandler).updatePreviousUrl(null)
    }

    @Test
    fun whenEnteringAppLinkQueryAndShouldNotShowAppLinksPromptThenNavigateInBrowserAndSetUserQueryState() {
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it == Command.HideKeyboard })
        verify(mockAppLinksHandler).updatePreviousUrl("foo.com")
        verify(mockAppLinksHandler).setUserQueryState(true)
    }

    @Test
    fun whenNotifiedEnteringFullScreenThenViewStateUpdatedWithFullScreenFlag() {
        val stubView = View(context)
        testee.goFullScreen(stubView)
        assertTrue(browserViewState().isFullScreen)
    }

    @Test
    fun whenNotifiedEnteringFullScreenThenEnterFullScreenCommandIssued() {
        val stubView = View(context)
        testee.goFullScreen(stubView)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.lastValue is Command.ShowFullScreen)
    }

    @Test
    fun whenNotifiedLeavingFullScreenThenViewStateUpdatedWithFullScreenFlagDisabled() {
        testee.exitFullScreen()
        assertFalse(browserViewState().isFullScreen)
    }

    @Test
    fun whenViewModelInitialisedThenFullScreenFlagIsDisabled() {
        assertFalse(browserViewState().isFullScreen)
    }

    @Test
    fun whenUserSelectsDownloadImageOptionFromContextMenuThenDownloadCommandIssuedWithoutRequirementForFurtherUserConfirmation() {
        whenever(mockLongPressHandler.userSelectedMenuItem(any(), any()))
            .thenReturn(DownloadFile("example.com"))

        val mockMenuItem: MenuItem = mock()
        val longPressTarget = LongPressTarget(url = "example.com", type = WebView.HitTestResult.SRC_ANCHOR_TYPE)
        testee.userSelectedItemFromLongPressMenu(longPressTarget, mockMenuItem)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.lastValue is Command.DownloadImage)

        val lastCommand = commandCaptor.lastValue as Command.DownloadImage
        assertEquals("example.com", lastCommand.url)
        assertFalse(lastCommand.requestUserConfirmation)
    }

    @Test
    fun whenUserTypesSearchTermThenViewStateUpdatedToDenoteUserIsFindingInPage() {
        testee.userFindingInPage("foo")
        assertTrue(findInPageViewState().visible)
    }

    @Test
    fun whenUserTypesSearchTermThenViewStateUpdatedToContainSearchTerm() {
        testee.userFindingInPage("foo")
        assertEquals("foo", findInPageViewState().searchTerm)
    }

    @Test
    fun whenUserDismissesFindInPageThenViewStateUpdatedToDenoteUserIsNotFindingInPage() {
        testee.dismissFindInView()
        assertFalse(findInPageViewState().visible)
    }

    @Test
    fun whenUserDismissesFindInPageThenViewStateUpdatedToClearSearchTerm() {
        testee.userFindingInPage("foo")
        testee.dismissFindInView()
        assertEquals("", findInPageViewState().searchTerm)
    }

    @Test
    fun whenUserSelectsDesktopSiteThenDesktopModeStateUpdated() {
        loadUrl(exampleUrl)
        setDesktopBrowsingMode(false)
        testee.onChangeBrowserModeClicked()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        verify(mockPixel).fire(AppPixelName.MENU_ACTION_DESKTOP_SITE_ENABLE_PRESSED)
        verify(mockDesktopModeSettings).rememberDesktopMode("http://example.com")
        assertTrue(browserViewState().isDesktopBrowsingMode)
        val site = testee.siteLiveData.value
        assertTrue(site?.isDesktopMode == true)
    }

    @Test
    fun whenUserSelectsMobileSiteThenMobileModeStateUpdated() {
        loadUrl(exampleUrl)
        setDesktopBrowsingMode(true)
        testee.onChangeBrowserModeClicked()
        verify(mockPixel).fire(AppPixelName.MENU_ACTION_DESKTOP_SITE_DISABLE_PRESSED)
        verify(mockDesktopModeSettings).forgetDesktopMode("http://example.com")
        assertFalse(browserViewState().isDesktopBrowsingMode)
        val site = testee.siteLiveData.value
        assertFalse(site?.isDesktopMode == true)
    }

    @Test
    fun whenHomeShowingAndNeverBrowsedThenForwardButtonInactive() {
        setupNavigation(isBrowsing = false)
        assertFalse(browserViewState().canGoForward)
    }

    @Test
    fun whenHomeShowingByPressingBackOnBrowserThenForwardButtonActive() {
        setupNavigation(isBrowsing = true)
        testee.onUserPressedBack()
        assertFalse(browserViewState().browserShowing)
        assertTrue(browserViewState().canGoForward)
    }

    @Test
    fun whenFindInPageShowingByPressingBackOnBrowserThenViewStateUpdatedInvisibleAndDoesNotGoToPreviousPage() {
        setupNavigation(isBrowsing = true, canGoBack = true)
        testee.onFindInPageSelected()
        testee.onUserPressedBack()

        assertFalse(findInPageViewState().visible)
        assertCommandIssued<Command.DismissFindInPage>()

        val issuedCommand = commandCaptor.allValues.find { it is NavigationCommand.NavigateBack }
        assertNull(issuedCommand)
    }

    @Test
    fun whenNavigationToEmptyUrlFromParentThenRemoveTabAndReturnTrue() = runTest {
        resetChannels()
        initialiseViewModel()
        loadUrl(null)
        setupNavigation(isBrowsing = true, canGoBack = true)
        testee.onMessageReceived()
        selectedTabLiveData.value = aTabEntity(id = "id").copy(sourceTabId = "source")

        val result = testee.onUserPressedBack(isCustomTab = false)

        assertTrue(result)
        verify(mockTabRepository).deleteTabAndSelectSource("id")
        verify(mockAdClickManager).clearTabId("id")
    }

    @Test
    fun whenNotLinkOpenedInNewTabThenDoNotRemoveTab() = runTest {
        resetChannels()
        initialiseViewModel()
        loadUrl(null, isBrowserShowing = true)
        setupNavigation(isBrowsing = true, canGoBack = true)
        selectedTabLiveData.value = aTabEntity(id = "id").copy(sourceTabId = "source")

        val result = testee.onUserPressedBack(isCustomTab = false)

        assertTrue(result)
        verify(mockTabRepository, never()).deleteTabAndSelectSource(any())
    }

    @Test
    fun whenIsCustomTabAndNavigationToEmptyUrlFromParentThenDoNotRemoveTab() = runTest {
        resetChannels()
        initialiseViewModel()

        loadUrl(null, isBrowserShowing = true)
        setupNavigation(isBrowsing = true, canGoBack = true)
        selectedTabLiveData.value = aTabEntity(id = "id").copy(sourceTabId = "source")
        testee.onMessageReceived()

        testee.onUserPressedBack(isCustomTab = true)

        verify(mockTabRepository, never()).deleteTabAndSelectSource(any())
    }

    @Test
    fun whenIsCustomTabAndCannotGoBackThenReturnFalse() {
        setupNavigation(isBrowsing = true, canGoBack = false)
        assertFalse(testee.onUserPressedBack(isCustomTab = true))
    }

    @Test
    fun whenIsCustomTabAndCannotGoBackThenNavigateBackAndReturnTrue() {
        setupNavigation(isBrowsing = true, canGoBack = true)
        assertTrue(testee.onUserPressedBack(isCustomTab = true))

        val backCommand = captureCommands().lastValue as NavigationCommand.NavigateBack
        assertNotNull(backCommand)
    }

    @Test
    fun whenBackToHomeWithActiveVoiceSessionThenEndsVoiceChatSession() {
        setupNavigation(isBrowsing = true, canGoBack = false)
        whenever(mockDuckChat.isVoiceChatSessionActive(any())).thenReturn(true)

        testee.onUserPressedBack()

        verify(mockDuckChat).endVoiceChatSession(any())
    }

    @Test
    fun whenBackToHomeWithNoActiveVoiceSessionThenDoesNotEndVoiceChatSession() {
        setupNavigation(isBrowsing = true, canGoBack = false)
        whenever(mockDuckChat.isVoiceChatSessionActive(any())).thenReturn(false)

        testee.onUserPressedBack()

        verify(mockDuckChat, never()).endVoiceChatSession(any())
    }

    @Test
    fun whenHomeShowingByPressingBackOnInvalidatedBrowserThenForwardButtonInactive() {
        setupNavigation(isBrowsing = true)
        givenInvalidatedGlobalLayout()
        testee.onUserPressedBack()
        assertFalse(browserViewState().browserShowing)
        assertFalse(browserViewState().canGoForward)
    }

    @Test
    fun whenMaliciousSiteWarningShowingByPressingBackThenHideMaliciousSiteBlocked() {
        setupNavigation(isBrowsing = false, isMaliciousSiteBlocked = true, canGoBack = true, stepsToPreviousPage = 1)

        val result = testee.onUserPressedBack()

        assertFalse(browserViewState().browserShowing)
        assertCommandIssued<HideWarningMaliciousSite>()
        assertTrue(result)
    }

    @Test
    fun whenBrowserShowingAndCanGoForwardThenForwardButtonActive() {
        setupNavigation(isBrowsing = true, canGoForward = true)
        assertTrue(browserViewState().canGoForward)
    }

    @Test
    fun whenBrowserShowingAndCannotGoForwardThenForwardButtonInactive() {
        setupNavigation(isBrowsing = true, canGoForward = false)
        assertFalse(browserViewState().canGoForward)
    }

    @Test
    fun whenHomeShowingThenBackButtonInactiveEvenIfBrowserCanGoBack() {
        setupNavigation(isBrowsing = false, canGoBack = false)
        assertFalse(browserViewState().canGoBack)

        setupNavigation(isBrowsing = false, canGoBack = true)
        assertFalse(browserViewState().canGoBack)
    }

    @Test
    fun whenBrowserShowingAndCanGoBackThenBackButtonActive() {
        setupNavigation(isBrowsing = true, canGoBack = true)
        assertTrue(browserViewState().canGoBack)
    }

    @Test
    fun whenBrowserShowingAndCannotGoBackAndSkipHomeThenBackButtonInactive() {
        setupNavigation(skipHome = true, isBrowsing = true, canGoBack = false)
        assertFalse(browserViewState().canGoBack)
    }

    @Test
    fun whenBrowserShowingAndCannotGoBackAndNotSkipHomeThenBackButtonActive() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(browserViewState().canGoBack)
    }

    @Test
    fun whenUserBrowsingPressesForwardThenNavigatesForward() {
        setBrowserShowing(true)
        testee.onUserPressedForward()
        assertTrue(captureCommands().lastValue == NavigationCommand.NavigateForward)
    }

    @Test
    fun whenUserOnHomePressesForwardThenBrowserShownAndPageRefreshed() {
        setBrowserShowing(false)
        testee.onUserPressedForward()
        assertTrue(browserViewState().browserShowing)
        assertTrue(captureCommands().lastValue == NavigationCommand.Refresh)
    }

    @Test
    fun whenRefreshRequestedWithInvalidatedGlobalLayoutThenOpenCurrentUrlInNewTab() {
        givenOneActiveTabSelected()
        givenInvalidatedGlobalLayout()

        testee.onRefreshRequested(triggeredByUser = true)

        assertCommandIssued<Command.OpenInNewTab> {
            assertNull(sourceTabId)
        }
    }

    @Test
    fun whenRefreshRequestedWithInvalidatedGlobalLayoutThenCloseCurrentTab() {
        givenOneActiveTabSelected()
        givenInvalidatedGlobalLayout()

        testee.onRefreshRequested(triggeredByUser = true)

        runTest {
            verify(mockTabRepository).deleteTabAndSelectSource(selectedTabLiveData.value!!.tabId)
        }
    }

    @Test
    fun whenRefreshRequestedWithBrowserGlobalLayoutThenRefresh() {
        testee.onRefreshRequested(triggeredByUser = true)
        assertCommandIssued<NavigationCommand.Refresh>()
    }

    @Test
    fun whenRefreshRequestedWithQuerySearchThenFireQueryChangePixelZero() {
        loadUrl("query")

        testee.onRefreshRequested(triggeredByUser = true)

        verify(mockPixel).fire("rq_0")
    }

    @Test
    fun whenRefreshRequestedWithUrlThenDoNotFireQueryChangePixel() {
        loadUrl("https://example.com")

        testee.onRefreshRequested(triggeredByUser = true)

        verify(mockPixel, never()).fire("rq_0")
    }

    @Test
    fun whenUserSubmittedQueryWithPreviousBlankQueryThenDoNotSendQueryChangePixel() {
        whenever(mockOmnibarConverter.convertQueryToUrl("another query", null)).thenReturn("another query")
        loadUrl("")

        testee.onUserSubmittedQuery("another query")

        verify(mockPixel, never()).fire("rq_0")
        verify(mockPixel, never()).fire("rq_1")
    }

    @Test
    fun whenUserSubmittedQueryWithDifferentPreviousQueryThenSendQueryChangePixel() {
        whenever(mockOmnibarConverter.convertQueryToUrl("another query", null)).thenReturn("another query")
        loadUrl("query")

        testee.onUserSubmittedQuery("another query")

        verify(mockPixel, never()).fire("rq_0")
        verify(mockPixel).fire("rq_1")
    }

    @Test
    fun whenUserSubmittedDifferentQueryAndOldQueryIsUrlThenDoNotSendQueryChangePixel() {
        whenever(mockOmnibarConverter.convertQueryToUrl("another query", null)).thenReturn("another query")
        loadUrl("www.foo.com")

        testee.onUserSubmittedQuery("another query")

        verify(mockPixel, never()).fire("rq_0")
        verify(mockPixel, never()).fire("rq_1")
    }

    @Test
    fun whenUserBrowsingPressesBackAndBrowserCanGoBackThenNavigatesToPreviousPageAndHandledTrue() {
        setupNavigation(isBrowsing = true, canGoBack = true, stepsToPreviousPage = 2)
        assertTrue(testee.onUserPressedBack())

        val backCommand = captureCommands().lastValue as NavigationCommand.NavigateBack
        assertNotNull(backCommand)
        assertEquals(2, backCommand.steps)
    }

    @Test
    fun whenUserBrowsingPressesBackAndBrowserCannotGoBackAndHomeNotSkippedThenHomeShownAndHandledTrue() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().browserShowing)
        assertEquals("", omnibarViewState().omnibarText)
    }

    @Test
    fun whenUserBrowsingPressesBackAndBrowserCannotGoBackAndHomeIsSkippedThenHandledFalse() {
        setupNavigation(skipHome = true, isBrowsing = false, canGoBack = false)
        assertFalse(testee.onUserPressedBack())
    }

    @Test
    fun whenUserOnHomePressesBackThenReturnsHandledFalse() {
        setBrowserShowing(false)
        assertFalse(testee.onUserPressedBack())
    }

    @Test
    fun whenUserSelectsDesktopSiteWhenOnMobileSpecificSiteThenUrlModified() {
        loadUrl("http://m.example.com")
        setDesktopBrowsingMode(false)
        testee.onChangeBrowserModeClicked()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val ultimateCommand = commandCaptor.lastValue as Navigate
        assertEquals(exampleUrl, ultimateCommand.url)
        // The raw URL is passed through; the site-preferences impl collapses m./www./paths to the site key.
        verify(mockDesktopModeSettings).rememberDesktopMode("http://m.example.com")
    }

    @Test
    fun whenUserSelectsDesktopSiteWhenNotOnMobileSpecificSiteThenNavigatesToSameUrl() {
        loadUrl(exampleUrl)
        setDesktopBrowsingMode(false)
        testee.onChangeBrowserModeClicked()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val ultimateCommand = commandCaptor.lastValue as Navigate
        assertEquals(exampleUrl, ultimateCommand.url)
    }

    @Test
    fun whenUserSelectsMobileSiteWhenOnMobileSpecificSiteThenNavigatesToSameUrl() {
        loadUrl("http://m.example.com")
        setDesktopBrowsingMode(true)
        testee.onChangeBrowserModeClicked()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val ultimateCommand = commandCaptor.lastValue as Navigate
        assertEquals("http://m.example.com", ultimateCommand.url)
    }

    @Test
    fun whenUserSelectsMobileSiteWhenNotOnMobileSpecificSiteThenNavigatesToSameUrl() {
        loadUrl(exampleUrl)
        setDesktopBrowsingMode(true)
        testee.onChangeBrowserModeClicked()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val ultimateCommand = commandCaptor.lastValue as Navigate
        assertEquals(exampleUrl, ultimateCommand.url)
    }

    @Test
    fun whenDesktopToggledOnHostWithoutRegistrableDomainThenUrlStillPersisted() {
        // IPs / localhost / single-label intranet hosts have no eTLD+1; the impl keys them on the raw
        // host so desktop mode still works (e.g. router admin pages on 192.168.x.x). The VM passes the URL.
        loadUrl("http://localhost")
        setDesktopBrowsingMode(false)
        testee.onChangeBrowserModeClicked()
        verify(mockDesktopModeSettings).rememberDesktopMode("http://localhost")
        verify(mockPixel).fire(AppPixelName.MENU_ACTION_DESKTOP_SITE_ENABLE_PRESSED)
    }

    @Test
    fun whenNavigatingToNonRememberedSiteThenDesktopModeResetAndNotInheritedFromPreviousSite() {
        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync("http://a.com")).thenReturn(true)
        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync("http://b.com")).thenReturn(false)

        loadUrl("http://a.com")
        assertTrue(browserViewState().isDesktopBrowsingMode)
        assertTrue(testee.siteLiveData.value?.isDesktopMode == true)

        loadUrl("http://b.com")
        assertFalse(browserViewState().isDesktopBrowsingMode)
        assertFalse(testee.siteLiveData.value?.isDesktopMode == true)
    }

    @Test
    fun whenUserRefreshesAndDesktopModeChangedSinceLoadThenFullReloadToReframe() {
        // Mobile loaded, then desktop remembered (e.g. in another tab): a user refresh should reframe (Navigate).
        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync(exampleUrl)).thenReturn(false)
        loadUrl(exampleUrl)
        assertFalse(testee.siteLiveData.value?.isDesktopMode == true)

        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync(exampleUrl)).thenReturn(true)
        testee.onRefreshRequested(triggeredByUser = true)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val command = commandCaptor.lastValue
        assertTrue(command is Navigate)
        assertEquals(exampleUrl, (command as Navigate).url)
        assertTrue(browserViewState().isDesktopBrowsingMode)
        assertTrue(testee.siteLiveData.value?.isDesktopMode == true)
    }

    @Test
    fun whenUserRefreshesAndModeChangedDesktopToMobileSinceLoadThenFullReloadToReframe() {
        // Desktop loaded, then reverted to mobile (e.g. in another tab): refresh must reframe in this direction too.
        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync(exampleUrl)).thenReturn(true)
        loadUrl(exampleUrl)
        assertTrue(testee.siteLiveData.value?.isDesktopMode == true)

        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync(exampleUrl)).thenReturn(false)
        testee.onRefreshRequested(triggeredByUser = true)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val command = commandCaptor.lastValue
        assertTrue(command is Navigate)
        assertFalse(browserViewState().isDesktopBrowsingMode)
        assertFalse(testee.siteLiveData.value?.isDesktopMode == true)
    }

    @Test
    fun whenUserRefreshesAndDesktopModeUnchangedSinceLoadThenPlainRefresh() {
        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync(exampleUrl)).thenReturn(false)
        loadUrl(exampleUrl)

        testee.onRefreshRequested(triggeredByUser = true)

        assertCommandIssued<NavigationCommand.Refresh>()
    }

    @Test
    fun whenNonUserRefreshAndDesktopModeChangedSinceLoadThenPlainRefreshNotReframe() {
        // The reframing full-reload only applies to user-initiated refreshes.
        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync(exampleUrl)).thenReturn(false)
        loadUrl(exampleUrl)
        whenever(mockDesktopModeSettings.isDesktopModeRememberedSync(exampleUrl)).thenReturn(true)

        testee.onRefreshRequested(triggeredByUser = false)

        assertCommandIssued<NavigationCommand.Refresh>()
    }

    @Test
    fun whenRememberDesktopModeEnabledThenIsDesktopSiteEnabledUsesPrimingAwareRead() = runTest {
        // The interceptor-facing read passes the raw URL to the canonical, priming-aware lookup (which the
        // impl resolves via its site key) so the first load of a remembered site picks desktop mode.
        whenever(mockDesktopModeSettings.isDesktopModeRemembered("http://example.com/some/path")).thenReturn(true)

        assertTrue(testee.isDesktopSiteEnabled("http://example.com/some/path"))
    }

    @Test
    fun whenUserSelectsOpenTabAndItIsSubscriptionThenLaunchSubscriptionCommandSent() {
        whenever(mockLongPressHandler.userSelectedMenuItem(any(), any())).thenReturn(OpenInNewTab(exampleUrl))
        whenever(subscriptions.shouldLaunchSubscriptionForUrl(any())).thenReturn(true)

        val mockMenItem: MenuItem = mock()
        val longPressTarget = LongPressTarget(url = exampleUrl, type = WebView.HitTestResult.SRC_ANCHOR_TYPE)
        testee.userSelectedItemFromLongPressMenu(longPressTarget, mockMenItem)

        assertCommandIssued<LaunchSubscription>()
        assertCommandNotIssued<Command.OpenInNewTab>()
    }

    @Test
    fun whenUserSelectsOpenInBackgroundTabAndItIsSubscriptionThenLaunchSubscriptionCommandSent() {
        whenever(mockLongPressHandler.userSelectedMenuItem(any(), any())).thenReturn(RequiredAction.OpenInNewBackgroundTab(exampleUrl))
        whenever(subscriptions.shouldLaunchSubscriptionForUrl(any())).thenReturn(true)

        val mockMenItem: MenuItem = mock()
        val longPressTarget = LongPressTarget(url = exampleUrl, type = WebView.HitTestResult.SRC_ANCHOR_TYPE)
        testee.userSelectedItemFromLongPressMenu(longPressTarget, mockMenItem)

        assertCommandIssued<LaunchSubscription>()
        assertCommandNotIssued<Command.OpenInNewBackgroundTab>()
    }

    @Test
    fun whenUserSelectsOpenTabThenTabCommandSent() {
        whenever(mockLongPressHandler.userSelectedMenuItem(any(), any())).thenReturn(OpenInNewTab(exampleUrl))
        val mockMenItem: MenuItem = mock()
        val longPressTarget = LongPressTarget(url = exampleUrl, type = WebView.HitTestResult.SRC_ANCHOR_TYPE)
        testee.userSelectedItemFromLongPressMenu(longPressTarget, mockMenItem)
        val command = captureCommands().lastValue as Command.OpenInNewTab
        assertEquals(exampleUrl, command.query)

        assertCommandIssued<Command.OpenInNewTab> {
            assertNotNull(sourceTabId)
        }
    }

    @Test
    fun whenOnLongPressRequiredActionWithOpenInFireTabInRegularModeThenOpensFreshFireTabWithoutSource() = runTest {
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_ANCHOR_TYPE)

        val handled = testee.onLongPressRequiredAction(target, RequiredAction.OpenInFireTab("https://example.com"))

        assertTrue(handled)
        assertCommandIssued<Command.GenerateWebViewPreviewImage>()
        assertCommandIssued<Command.OpenInFireTab> {
            assertEquals("https://example.com", query)
            assertNull(sourceTabId)
        }
    }

    @Test
    fun whenOnLongPressRequiredActionWithOpenInFireTabInFireModeThenOpensFromSourceTab() = runTest {
        browserMode = BrowserMode.FIRE
        resetChannels()
        initialiseViewModel()
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_ANCHOR_TYPE)

        val handled = testee.onLongPressRequiredAction(target, RequiredAction.OpenInFireTab("https://example.com"))

        assertTrue(handled)
        assertCommandIssued<Command.GenerateWebViewPreviewImage>()
        assertCommandIssued<Command.OpenInFireTab> {
            assertEquals("https://example.com", query)
            assertNotNull(sourceTabId)
        }
    }

    @Test
    fun whenOnLongPressRequiredActionWithOpenInNewTabThenPendingNewTabOpenedExitRecorded() = runTest {
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_ANCHOR_TYPE)

        testee.onLongPressRequiredAction(target, RequiredAction.OpenInNewTab("https://example.com"))

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
    }

    @Test
    fun whenOnLongPressRequiredActionWithOpenInFireTabThenPendingFireTabOpenedExitRecorded() = runTest {
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_ANCHOR_TYPE)

        testee.onLongPressRequiredAction(target, RequiredAction.OpenInFireTab("https://example.com"))

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.FIRE_TAB_OPENED)
    }

    @Test
    fun whenOnLongPressRequiredActionWithOpenInFireTabAndSubscriptionUrlThenNoPendingExitRecorded() = runTest {
        whenever(subscriptions.shouldLaunchSubscriptionForUrl(any())).thenReturn(true)
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_ANCHOR_TYPE)

        testee.onLongPressRequiredAction(target, RequiredAction.OpenInFireTab("https://example.com"))

        verify(mockDuckAiSessionCallback, never()).onExitIntent(any(), any())
    }

    @Test
    fun whenOnLongPressRequiredActionWithAskDuckAiAboutImageThenImageIsAskedAboutAndNoSnackbarShown() = runTest {
        whenever(mockDuckAiAskActions.askAboutImage(any(), any(), any())).thenReturn(AskAboutImageResult.OpenedNewChat)
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)

        val handled = testee.onLongPressRequiredAction(target, RequiredAction.AskDuckAiAboutImage("https://example.com/image.png"))

        assertTrue(handled)
        verify(mockDuckAiAskActions).askAboutImage("https://example.com/image.png", false, "abc")
        assertCommandNotIssued<Command.ShowSnackbar>()
        assertCommandNotIssued<Command.LaunchDuckAIContextualSheet>()
    }

    @Test
    fun whenOnLongPressRequiredActionWithAskDuckAiAboutImageAndImageWaitsForTheContextualChatThenTheSheetIsShown() = runTest {
        whenever(mockDuckAiAskActions.askAboutImage(any(), any(), any())).thenReturn(AskAboutImageResult.AttachedToContextualChat)
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)

        testee.onLongPressRequiredAction(target, RequiredAction.AskDuckAiAboutImage("https://example.com/image.png"))

        assertCommandIssued<Command.LaunchDuckAIContextualSheet>()
        assertCommandNotIssued<Command.ShowSnackbar>()
    }

    @Test
    fun whenOnLongPressRequiredActionWithAskDuckAiAboutImageAndImageNotAttachedThenSnackbarShown() = runTest {
        whenever(mockDuckAiAskActions.askAboutImage(any(), any(), any())).thenReturn(AskAboutImageResult.NotAsked)
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)

        testee.onLongPressRequiredAction(target, RequiredAction.AskDuckAiAboutImage("https://example.com/image.png"))

        assertCommandIssued<Command.ShowSnackbar> {
            assertEquals(R.string.askDuckAiAboutImageFailed, textResId)
        }
    }

    @Test
    fun whenOnLongPressRequiredActionWithAskDuckAiAboutImageTwiceThenFirstAskIsCancelled() = runTest {
        var firstAskCancelled = false
        whenever(mockDuckAiAskActions.askAboutImage("https://example.com/first.png", false, "abc")).doSuspendableAnswer {
            try {
                awaitCancellation()
            } finally {
                firstAskCancelled = true
            }
        }
        whenever(mockDuckAiAskActions.askAboutImage("https://example.com/second.png", false, "abc")).thenReturn(AskAboutImageResult.OpenedNewChat)
        val target = LongPressTarget(url = "https://example.com", type = WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)

        testee.onLongPressRequiredAction(target, RequiredAction.AskDuckAiAboutImage("https://example.com/first.png"))
        assertFalse(firstAskCancelled)
        testee.onLongPressRequiredAction(target, RequiredAction.AskDuckAiAboutImage("https://example.com/second.png"))

        assertTrue(firstAskCancelled)
        verify(mockDuckAiAskActions).askAboutImage("https://example.com/second.png", false, "abc")
        assertCommandNotIssued<Command.ShowSnackbar>()
    }

    @Test
    fun whenSiteLoadedAndUserSelectsToAddBookmarkThenAddBookmarkCommandSentWithUrlAndTitle() =
        runTest {
            val url = "http://foo.com"
            val title = "Foo Title"
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    url = url,
                    parentId = UUID.randomUUID().toString(),
                    lastModified = "timestamp",
                )
            whenever(mockSavedSitesRepository.insertBookmark(title = anyString(), url = anyString())).thenReturn(bookmark)
            loadUrl(url = url)
            testee.titleReceived(newTitle = title)
            testee.onBookmarkMenuClicked()
            val command = captureCommands().lastValue as Command.ShowSavedSiteAddedConfirmation
            assertEquals(url, command.savedSiteChangedViewState.savedSite.url)
            assertEquals(title, command.savedSiteChangedViewState.savedSite.title)
        }

    @Test
    fun whenNoSiteAndUserSelectsToAddBookmarkThenBookmarkIsNotAdded() =
        runTest {
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = "A title",
                    url = "www.example.com",
                    parentId = UUID.randomUUID().toString(),
                    lastModified = "timestamp",
                )
            whenever(mockSavedSitesRepository.insertBookmark(anyString(), anyString())).thenReturn(bookmark)

            testee.onBookmarkMenuClicked()

            verify(mockSavedSitesRepository, times(0)).insert(bookmark)
        }

    @Test
    fun whenPrivacyProtectionMenuClickedAndSiteNotInAllowListThenSiteAddedToAllowListAndPixelSentAndPageRefreshed() =
        runTest {
            whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(false)
            loadUrl("http://www.example.com/home.html")
            testee.onPrivacyProtectionMenuClicked()
            verify(mockUserAllowListRepository).addDomainToUserAllowList("www.example.com")
            verify(mockPixel).fire(AppPixelName.BROWSER_MENU_ALLOWLIST_ADD)
            assertEquals(1, protectionTogglePlugin.toggleOff)
        }

    @Test
    fun whenPrivacyProtectionMenuClickedToTurnOffProtectionsThenTogglePromptIsShownWhenCheckIsTrue() =
        runTest {
            whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(false)
            loadUrl("http://www.example.com/home.html")
            testee.onPrivacyProtectionMenuClicked()
            verify(mockToggleReports).shouldPrompt()
        }

    @Test
    fun whenPrivacyProtectionMenuClickedForNonAllowListedSiteThenRefreshAndShowDisabledConfirmationMessage() =
        runTest {
            val domain = "www.example.com"
            val url = "http://www.example.com/home.html"

            val allowlistFlow = MutableStateFlow(listOf<String>())
            whenever(mockUserAllowListRepository.domainsInUserAllowListFlow()).thenReturn(allowlistFlow)

            loadUrl(url)
            testee.onPrivacyProtectionMenuClicked()
            allowlistFlow.value = listOf(domain)

            assertCommandIssued<RefreshAndShowPrivacyProtectionDisabledConfirmation> {
                assertEquals(domain, this.domain)
            }
        }

    @Test
    fun whenPrivacyProtectionMenuClickedForAllowListedSiteThenRefreshAndShowEnabledConfirmationMessage() =
        runTest {
            val domain = "www.example.com"
            val url = "http://www.example.com/home.html"

            val allowlistFlow = MutableStateFlow(listOf(domain))
            whenever(mockUserAllowListRepository.domainsInUserAllowListFlow()).thenReturn(allowlistFlow)

            loadUrl(url)
            testee.onPrivacyProtectionMenuClicked()
            allowlistFlow.value = emptyList()

            assertCommandIssued<RefreshAndShowPrivacyProtectionEnabledConfirmation> {
                assertEquals(domain, this.domain)
            }
        }

    @Test
    fun whenPrivacyProtectionMenuClickedForAllowListedSiteThenSiteRemovedFromAllowListAndPixelSentAndPageRefreshed() =
        runTest {
            whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(true)
            loadUrl("http://www.example.com/home.html")
            testee.onPrivacyProtectionMenuClicked()
            verify(mockUserAllowListRepository).removeDomainFromUserAllowList("www.example.com")
            verify(mockPixel).fire(AppPixelName.BROWSER_MENU_ALLOWLIST_REMOVE)
            assertEquals(1, protectionTogglePlugin.toggleOn)
        }

    @Test
    fun whenInCustomTabAndPrivacyProtectionMenuClickedAndSiteNotInAllowListThenSiteAddedToAllowListAndPixelSentAndPageRefreshed() =
        runTest {
            whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(false)
            loadUrl("http://www.example.com/home.html")
            testee.onPrivacyProtectionMenuClicked(clickedFromCustomTab = true)
            verify(mockUserAllowListRepository).addDomainToUserAllowList("www.example.com")
            verify(mockPixel).fire(CustomTabPixelNames.CUSTOM_TABS_MENU_DISABLE_PROTECTIONS_ALLOW_LIST_ADD)
        }

    @Test
    fun whenInCustomTabAndPrivacyProtectionMenuClickedForAllowListedSiteThenSiteRemovedFromAllowListAndPixelSentAndPageRefreshed() =
        runTest {
            whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(true)
            loadUrl("http://www.example.com/home.html")
            testee.onPrivacyProtectionMenuClicked(clickedFromCustomTab = true)
            verify(mockUserAllowListRepository).removeDomainFromUserAllowList("www.example.com")
            verify(mockPixel).fire(CustomTabPixelNames.CUSTOM_TABS_MENU_DISABLE_PROTECTIONS_ALLOW_LIST_REMOVE)
        }

    @Test
    fun whenOnSiteAndBrokenSiteSelectedThenBrokenSiteFeedbackCommandSentWithUrl() =
        runTest {
            loadUrl("foo.com", isBrowserShowing = true)
            testee.onBrokenSiteSelected()
            val command = captureCommands().lastValue as Command.BrokenSiteFeedback
            assertEquals("foo.com", command.data.url)
        }

    @Test
    fun whenNoSiteAndBrokenSiteSelectedThenBrokenSiteFeedbackCommandSentWithoutUrl() {
        testee.onBrokenSiteSelected()
        val command = captureCommands().lastValue as Command.BrokenSiteFeedback
        assertEquals("", command.data.url)
    }

    @Test
    fun whenBrokenSiteReportTriggerPluginEmitsThenBrokenSiteFeedbackCommandIssued() = runTest {
        loadUrl("foo.com", isBrowserShowing = true)

        brokenSiteReportTriggerFlow.emit(BrokenSiteData.ReportFlow.MENU)
        advanceUntilIdle()

        val command = captureCommands().lastValue as Command.BrokenSiteFeedback
        assertEquals("foo.com", command.data.url)
    }

    @Test
    fun whenBrokenSiteReportTriggerPluginEmitsWhileTabHiddenThenNoReport() = runTest {
        loadUrl("foo.com", isBrowserShowing = true)
        testee.onViewHidden()
        advanceUntilIdle()

        brokenSiteReportTriggerFlow.emit(BrokenSiteData.ReportFlow.MENU)
        advanceUntilIdle()

        assertCommandNotIssued<Command.BrokenSiteFeedback>()
    }

    @Test
    fun whenUserSelectsToShareLinkThenShareLinkCommandSent() {
        loadUrl("foo.com")
        testee.onShareSelected()
        val command = captureCommands().lastValue as ShareLink
        assertEquals("foo.com", command.url)
    }

    @Test
    fun whenUserSelectsToShareLinkWithNullUrlThenShareLinkCommandNotSent() {
        loadUrl(null)
        testee.onShareSelected()
        assertCommandNotIssued<ShareLink>()
    }

    @Test
    fun whenWebSessionRestoredThenGlobalLayoutSwitchedToShowingBrowser() {
        testee.onWebSessionRestored()
        assertFalse(browserGlobalLayoutViewState().isNewTabState)
    }

    @Test
    fun whenWebViewSessionIsToBeSavedThenUnderlyingSessionStoredCalled() {
        testee.saveWebViewState(null, "")
        verify(webViewSessionStorage).saveSession(anyOrNull(), anyString())
    }

    @Test
    fun whenRestoringWebViewSessionNotRestorableThenPreviousUrlLoaded() = runTest {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo.com")).thenReturn("foo.com")
        webViewSessionStorage.stub { onBlocking { restoreSession(anyOrNull(), anyString()) }.thenReturn(false) }
        testee.restoreWebViewState(null, "foo.com")

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val command = commandCaptor.lastValue as Navigate
        assertEquals("foo.com", command.url)
    }

    @Test
    fun whenRestoringCurrentUrlThenNoBrowserInteractionClassifierFires() = runTest {
        val currentUrl = "https://example.com/"
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockOmnibarConverter.convertQueryToUrl(currentUrl)).thenReturn(currentUrl)
        loadUrl(currentUrl, isBrowserShowing = true)
        webViewSessionStorage.stub { onBlocking { restoreSession(anyOrNull(), anyString()) }.thenReturn(false) }

        testee.restoreWebViewState(null, currentUrl)

        verifyNoInteractions(plugin)
    }

    @Test
    fun whenRestoringDifferentFallbackUrlThenOldGenericClassifierStillFiresButSpecificClassifiersDoNot() = runTest {
        val currentUrl = "https://example.com/current"
        val fallbackUrl = "https://example.com/restored"
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockOmnibarConverter.convertQueryToUrl(fallbackUrl)).thenReturn(fallbackUrl)
        loadUrl(currentUrl, isBrowserShowing = true)
        webViewSessionStorage.stub { onBlocking { restoreSession(anyOrNull(), anyString()) }.thenReturn(false) }

        testee.restoreWebViewState(null, fallbackUrl)

        // The generic callback is intentionally unchanged: historically query != url fired it.
        verify(plugin, times(1)).onInputSubmitted()
        verify(plugin, never()).onSearchSubmitted()
        verify(plugin, never()).onUrlSubmitted()
    }

    @Test
    fun whenRestoringWebViewSessionNotRestorableAndNoPreviousUrlThenNoUrlLoaded() = runTest {
        webViewSessionStorage.stub { onBlocking { restoreSession(anyOrNull(), anyString()) }.thenReturn(false) }
        testee.restoreWebViewState(null, "")
        assertFalse(commandCaptor.allValues.any { it is Navigate })
    }

    @Test
    fun whenWebViewSessionRestorableThenSessionRestored() = runTest {
        webViewSessionStorage.stub { onBlocking { restoreSession(anyOrNull(), anyString()) }.thenReturn(true) }
        testee.restoreWebViewState(null, "")
        assertFalse(browserGlobalLayoutViewState().isNewTabState)
    }

    @Test
    fun whenRestoringWebViewSessionNotRestorableAndLastUrlBlankThenTabEntityUrlLoaded() = runTest {
        val tabUrl = "https://example.com/"
        whenever(mockOmnibarConverter.convertQueryToUrl(tabUrl)).thenReturn(tabUrl)
        testee.loadData("TAB_ID", tabUrl, skipHome = false, isExternal = false)
        webViewSessionStorage.stub { onBlocking { restoreSession(anyOrNull(), anyString()) }.thenReturn(false) }

        testee.restoreWebViewState(null, "")

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val command = commandCaptor.allValues.filterIsInstance<Navigate>().last()
        assertEquals(tabUrl, command.url)
    }

    @Test
    fun whenUrlNullThenSetBrowserNotShowing() =
        runTest {
            testee.loadData("id", null, false, false)
            testee.determineShowBrowser()
            assertEquals(false, testee.browserViewState.value?.browserShowing)
        }

    @Test
    fun whenUrlBlankThenSetBrowserNotShowing() =
        runTest {
            testee.loadData("id", "  ", false, false)
            testee.determineShowBrowser()
            assertEquals(false, testee.browserViewState.value?.browserShowing)
        }

    @Test
    fun whenUrlPresentThenSetBrowserShowing() =
        runTest {
            testee.loadData("id", "https://example.com", false, false)
            testee.determineShowBrowser()
            assertEquals(true, testee.browserViewState.value?.browserShowing)
        }

    @Test
    fun whenRecoveringFromProcessGoneThenShowErrorWithAction() {
        testee.recoverFromRenderProcessGone()
        assertCommandIssued<Command.ShowErrorWithAction>()
    }

    @Test
    fun whenUserClicksOnErrorActionThenOpenCurrentUrlInNewTab() {
        givenOneActiveTabSelected()
        testee.recoverFromRenderProcessGone()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val showErrorWithAction = commandCaptor.lastValue as Command.ShowErrorWithAction

        showErrorWithAction.action()

        assertCommandIssued<Command.OpenInNewTab> {
            assertEquals("https://example.com", query)
            assertNull(sourceTabId)
        }
    }

    @Test
    fun whenUserClicksOnErrorActionThenOpenCurrentTabIsClosed() {
        givenOneActiveTabSelected()
        testee.recoverFromRenderProcessGone()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val showErrorWithAction = commandCaptor.lastValue as Command.ShowErrorWithAction

        showErrorWithAction.action()

        runTest {
            verify(mockTabRepository).deleteTabAndSelectSource(selectedTabLiveData.value!!.tabId)
        }
    }

    @Test
    fun whenUserClicksOnErrorRecoveryActionThenNoBrowserInteractionClassifierFires() {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        givenOneActiveTabSelected()
        testee.recoverFromRenderProcessGone()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val showErrorWithAction = commandCaptor.lastValue as Command.ShowErrorWithAction

        showErrorWithAction.action()

        verifyNoInteractions(plugin)
    }

    @Test
    fun whenRecoveringFromProcessGoneThenGlobalLayoutIsInvalidated() {
        testee.recoverFromRenderProcessGone()

        assertTrue(globalLayoutViewState() is GlobalLayoutViewState.Invalidated)
    }

    @Test
    fun whenRecoveringFromProcessGoneThenLoadingIsReset() {
        testee.recoverFromRenderProcessGone()

        assertEquals(loadingViewState(), LoadingViewState())
    }

    @Test
    fun whenRecoveringFromProcessGoneThenFindInPageIsReset() {
        testee.recoverFromRenderProcessGone()

        assertEquals(findInPageViewState(), FindInPageViewState())
    }

    @Test
    fun whenRecoveringFromProcessGoneThenExpectedBrowserOptionsAreDisabled() {
        setupNavigation(skipHome = true, isBrowsing = true, canGoForward = true, canGoBack = true, stepsToPreviousPage = 1)

        testee.recoverFromRenderProcessGone()

        assertFalse(browserViewState().canGoBack)
        assertFalse(browserViewState().canGoForward)
        assertFalse(browserViewState().canReportSite)
        assertFalse(browserViewState().canChangeBrowsingMode)
        assertFalse(browserViewState().canFireproofSite)
        assertFalse(browserViewState().canFindInPage)
    }

    @Test
    fun whenAuthenticationIsRequiredThenRequiresAuthenticationCommandSent() {
        val mockHandler = mock<HttpAuthHandler>()
        val siteURL = "http://example.com/requires-auth"
        val authenticationRequest = BasicAuthenticationRequest(mockHandler, "example.com", "test realm", siteURL)
        testee.requiresAuthentication(authenticationRequest)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val command = commandCaptor.lastValue
        assertTrue(command is Command.RequiresAuthentication)

        val requiresAuthCommand = command as Command.RequiresAuthentication
        assertSame(authenticationRequest, requiresAuthCommand.request)
    }

    @Test
    fun whenAuthenticationIsRequiredForSameHostThenNoChangesOnBrowser() {
        val mockHandler = mock<HttpAuthHandler>()
        val siteURL = "http://example.com/requires-auth"
        val authenticationRequest = BasicAuthenticationRequest(mockHandler, "example.com", "test realm", siteURL)

        loadUrl(url = exampleUrl, isBrowserShowing = true)
        testee.requiresAuthentication(authenticationRequest)

        assertCommandNotIssued<Command.HideWebContent>()
        assertEquals(exampleUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenAuthenticationIsRequiredForSameHostAndFullUrlDisabledThenNoChangesOnBrowser() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)

        val mockHandler = mock<HttpAuthHandler>()
        val siteURL = "http://example.com/requires-auth"
        val authenticationRequest = BasicAuthenticationRequest(mockHandler, "example.com", "test realm", siteURL)

        loadUrl(url = exampleUrl, isBrowserShowing = true)
        testee.requiresAuthentication(authenticationRequest)

        assertCommandNotIssued<Command.HideWebContent>()
        assertEquals(shortExampleUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenAuthenticationIsRequiredForDifferentHostThenUpdateUrlAndHideWebContent() {
        val mockHandler = mock<HttpAuthHandler>()
        val siteURL = "http://example.com/requires-auth"
        val authenticationRequest = BasicAuthenticationRequest(mockHandler, "example.com", "test realm", siteURL)

        loadUrl(url = "http://another.website.com", isBrowserShowing = true)
        testee.requiresAuthentication(authenticationRequest)

        assertCommandIssued<Command.HideWebContent>()
        assertEquals(siteURL, omnibarViewState().omnibarText)
    }

    @Test
    fun whenAuthenticationIsRequiredForDifferentHostAndFullUrlDisabledThenUpdateUrlAndHideWebContent() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)
        val mockHandler = mock<HttpAuthHandler>()
        val siteURL = "http://example.com/requires-auth"
        val authenticationRequest = BasicAuthenticationRequest(mockHandler, "example.com", "test realm", siteURL)

        loadUrl(url = "http://another.website.com", isBrowserShowing = true)
        testee.requiresAuthentication(authenticationRequest)

        assertCommandIssued<Command.HideWebContent>()
        assertEquals(shortExampleUrl, omnibarViewState().omnibarText)
    }

    @Test
    fun whenHandleAuthenticationThenHandlerCalledWithParameters() {
        val mockHandler = mock<HttpAuthHandler>()
        val username = "user"
        val password = "password"
        val authenticationRequest = BasicAuthenticationRequest(mockHandler, "example.com", "test realm", "")
        val credentials = BasicAuthenticationCredentials(username = username, password = password)
        testee.handleAuthentication(request = authenticationRequest, credentials = credentials)

        verify(mockHandler, atLeastOnce()).proceed(username, password)
    }

    @Test
    fun whenAuthenticationDialogAcceptedThenShowWebContent() {
        val authenticationRequest = BasicAuthenticationRequest(mock(), "example.com", "test realm", "")
        val credentials = BasicAuthenticationCredentials(username = "user", password = "password")

        testee.handleAuthentication(request = authenticationRequest, credentials = credentials)

        assertCommandIssued<Command.ShowWebContent>()
    }

    @Test
    fun whenAuthenticationHandledInRegularModeThenOffersToSaveCredentials() {
        browserMode = BrowserMode.REGULAR
        resetChannels()
        initialiseViewModel()
        val authenticationRequest = BasicAuthenticationRequest(mock(), "example.com", "test realm", "")
        val credentials = BasicAuthenticationCredentials(username = "user", password = "password")

        testee.handleAuthentication(request = authenticationRequest, credentials = credentials)

        assertCommandIssued<Command.SaveCredentials>()
    }

    @Test
    fun whenAuthenticationHandledInFireModeThenNeverOffersToSaveCredentials() {
        browserMode = BrowserMode.FIRE
        resetChannels()
        initialiseViewModel()
        val mockHandler = mock<HttpAuthHandler>()
        val authenticationRequest = BasicAuthenticationRequest(mockHandler, "example.com", "test realm", "")
        val credentials = BasicAuthenticationCredentials(username = "user", password = "password")

        testee.handleAuthentication(request = authenticationRequest, credentials = credentials)

        // Authentication still proceeds for the session, but the save prompt is suppressed.
        verify(mockHandler, atLeastOnce()).proceed("user", "password")
        assertCommandIssued<Command.ShowWebContent>()
        assertCommandNotIssued<Command.SaveCredentials>()
    }

    @Test
    fun whenAuthenticationDialogCanceledThenShowWebContent() {
        val authenticationRequest = BasicAuthenticationRequest(mock(), "example.com", "test realm", "")

        testee.cancelAuthentication(request = authenticationRequest)

        assertCommandIssued<Command.ShowWebContent>()
    }

    @Test
    fun whenUserSelectToEditQueryThenMoveCaretToTheEnd() =
        runTest {
            testee.onUserSelectedToEditQuery("foo")

            assertCommandIssued<Command.EditWithSelectedQuery>()
        }

    @Test
    fun whenUserRequestedToOpenNewTabThenGenerateWebViewPreviewImage() {
        testee.onNewTabMenuItemClicked()
        assertCommandIssued<Command.GenerateWebViewPreviewImage>()
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_NEW_TAB_LONG_PRESSED)
    }

    @Test
    fun whenUserRequestedToOpenNewTabAndNoEmptyTabExistsThenNewTabCommandIssued() {
        tabsLiveData.value = listOf(TabEntity("1", "https://example.com", position = 0))
        testee.onNewTabMenuItemClicked()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val command = commandCaptor.lastValue
        assertTrue(command is Command.LaunchNewTab)
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_NEW_TAB_LONG_PRESSED)
    }

    @Test
    fun whenUserRequestedToOpenNewTabAndEmptyTabExistsThenSelectTheEmptyTab() =
        runTest {
            val emptyTabId = "EMPTY_TAB"
            whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity(emptyTabId)))
            testee.onNewTabMenuItemClicked()

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val command = commandCaptor.lastValue
            assertFalse(command is Command.LaunchNewTab)

            verify(mockTabRepository).select(emptyTabId)
            verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_NEW_TAB_LONG_PRESSED)
        }

    @Test
    fun whenUserRequestedToOpenNewTabByLongPressAndBrowserShowingThenNewTabOpenedAndPixelFired() {
        setBrowserShowing(true)

        testee.onNewTabMenuItemClicked(longPress = true)

        assertCommandIssued<Command.GenerateWebViewPreviewImage>()
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_NEW_TAB_LONG_PRESSED, mapOf(PixelParameter.BROWSER_MODE to "regular"))
    }

    @Test
    fun whenUserRequestedToOpenNewTabByLongPressAndAlreadyOnNewTabPageThenNoNewTabOpenedAndNoPixelFired() {
        setBrowserShowing(false)

        testee.onNewTabMenuItemClicked(longPress = true)

        assertCommandNotIssued<Command.GenerateWebViewPreviewImage>()
        assertCommandNotIssued<Command.LaunchNewTab>()
        verify(mockPixel, never()).fire(AppPixelName.TAB_MANAGER_NEW_TAB_LONG_PRESSED)
    }

    @Test
    fun whenUserRequestedToOpenNewTabByLongPressAndBrowserShowingThenReturnsTrue() {
        setBrowserShowing(true)

        val handled = testee.onNewTabMenuItemClicked(longPress = true)

        assertTrue(handled)
    }

    @Test
    fun whenUserRequestedToOpenNewTabByLongPressAndAlreadyOnNewTabPageThenReturnsFalse() {
        setBrowserShowing(false)

        val handled = testee.onNewTabMenuItemClicked(longPress = true)

        assertFalse(handled)
    }

    @Test
    fun whenUserRequestedToOpenNewTabByLongPressAndMaliciousSiteBlockedThenNewTabOpenedAndPixelFired() {
        testee.browserViewState.value =
            browserViewState().copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
            )

        testee.onNewTabMenuItemClicked(longPress = true)

        assertCommandIssued<Command.GenerateWebViewPreviewImage>()
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_NEW_TAB_LONG_PRESSED, mapOf(PixelParameter.BROWSER_MODE to "regular"))
    }

    @Test
    fun whenUserRequestedToOpenNewTabByLongPressAndSslWarningShowingThenNewTabOpenedAndPixelFired() {
        testee.browserViewState.value =
            browserViewState().copy(
                browserShowing = false,
                sslError = EXPIRED,
            )

        testee.onNewTabMenuItemClicked(longPress = true)

        assertCommandIssued<Command.GenerateWebViewPreviewImage>()
        verify(mockPixel).fire(AppPixelName.TAB_MANAGER_NEW_TAB_LONG_PRESSED, mapOf(PixelParameter.BROWSER_MODE to "regular"))
    }

    @Test
    fun whenUserRequestedToOpenNewTabByNormalClickAndAlreadyOnNewTabPageThenReturnsTrue() {
        setBrowserShowing(false)

        val handled = testee.onNewTabMenuItemClicked(longPress = false)

        assertTrue(handled)
    }

    @Test
    fun whenNewTabMenuItemClickedAndEmptyTabExistsAndInputScreenDisabledThenShowKeyboard() =
        runTest {
            swipingTabsFeature.self().setRawStoredState(State(enable = true))
            swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))

            val emptyTabId = "EMPTY_TAB"
            whenever(mockTabRepository.getTabs()).thenReturn(
                listOf(
                    TabEntity("1", "https://example.com", position = 0),
                    TabEntity(emptyTabId, url = "", sourceTabId = null, position = 1),
                ),
            )

            testee.onNewTabMenuItemClicked()

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val command = commandCaptor.allValues.find { it is Command.LaunchNewTab }
            assertNull(command)
            verify(mockTabRepository).select(emptyTabId)
            assertCommandIssued<ShowKeyboard>()
        }

    @Test
    fun whenNewTabMenuItemClickedAndEmptyTabWithBlankUrlButSourceTabIdExistsThenAddNewTab() =
        runTest {
            swipingTabsFeature.self().setRawStoredState(State(enable = true))
            swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))

            whenever(mockTabRepository.getTabs()).thenReturn(
                listOf(
                    TabEntity("1", "https://example.com", position = 0),
                    TabEntity("EMPTY_TAB", url = "", sourceTabId = "SOURCE_TAB", position = 1),
                ),
            )
            resetChannels()
            initialiseViewModel()

            testee.onNewTabMenuItemClicked()

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val command = commandCaptor.allValues.find { it is Command.LaunchNewTab }
            assertNotNull(command)
            assertTrue(command is Command.LaunchNewTab)
            verify(mockTabRepository, never()).select(any())
            assertCommandNotIssued<ShowKeyboard>()
        }

    @Test
    fun whenNewTabMenuItemClickedAndNoEmptyTabWithBlankUrlExistsThenAddNewTab() =
        runTest {
            swipingTabsFeature.self().setRawStoredState(State(enable = true))
            swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))

            whenever(mockTabRepository.getTabs()).thenReturn(
                listOf(
                    TabEntity("1", "https://example.com", position = 0),
                    TabEntity("2", "https://test.com", position = 1),
                ),
            )

            testee.onNewTabMenuItemClicked()

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val command = commandCaptor.allValues.find { it is Command.LaunchNewTab }
            assertNotNull(command)
            assertTrue(command is Command.LaunchNewTab)
            verify(mockTabRepository, never()).select(any())
            assertCommandNotIssued<ShowKeyboard>()
        }

    @Test
    fun whenNavigationBarNewTabButtonClickedThenGenerateWebViewPreviewImage() {
        testee.onNavigationBarNewTabButtonClicked()
        assertCommandIssued<Command.GenerateWebViewPreviewImage>()
    }

    @Test
    fun whenNavigationBarNewTabButtonClickedAndSwipingTabsEnabledAndNoEmptyTabExistsThenLaunchNewTabCommandIssued() =
        runTest {
            swipingTabsFeature.self().setRawStoredState(State(enable = true))
            swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))
            whenever(mockTabRepository.getTabs()).thenReturn(
                listOf(
                    TabEntity("1", "https://example.com", position = 0),
                    TabEntity("2", "https://test.com", position = 1),
                ),
            )

            testee.onNavigationBarNewTabButtonClicked()

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val command = commandCaptor.allValues.find { it is Command.LaunchNewTab }
            assertNotNull(command)
            assertTrue(command is Command.LaunchNewTab)
            verify(mockTabRepository, never()).select(any())
        }

    @Test
    fun whenNavigationBarNewTabButtonClickedAndSwipingTabsEnabledAndEmptyTabExistsWithThenSelectEmptyTab() =
        runTest {
            swipingTabsFeature.self().setRawStoredState(State(enable = true))
            swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))
            val emptyTabId = "EMPTY_TAB"
            whenever(mockTabRepository.getTabs()).thenReturn(
                listOf(
                    TabEntity("1", "https://example.com", position = 0),
                    TabEntity(emptyTabId, url = "", sourceTabId = null, position = 1),
                ),
            )

            testee.onNavigationBarNewTabButtonClicked()

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val launchNewTabCommand = commandCaptor.allValues.find { it is Command.LaunchNewTab }
            assertNull(launchNewTabCommand)
            verify(mockTabRepository).select(emptyTabId)
        }

    @Test
    fun whenNavigationBarNewTabButtonClickedAndSwipingTabsEnabledAndEmptyTabWithSourceTabIdExistsThenLaunchNewTab() =
        runTest {
            swipingTabsFeature.self().setRawStoredState(State(enable = true))
            swipingTabsFeature.enabledForUsers().setRawStoredState(State(enable = true))
            whenever(mockTabRepository.getTabs()).thenReturn(
                listOf(
                    TabEntity("1", url = "", sourceTabId = "SOURCE_TAB", position = 0),
                ),
            )
            resetChannels()
            initialiseViewModel()

            testee.onNavigationBarNewTabButtonClicked()

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val command = commandCaptor.allValues.find { it is Command.LaunchNewTab }
            assertNotNull(command)
            assertTrue(command is Command.LaunchNewTab)
            verify(mockTabRepository, never()).select(any())
        }

    @Test
    fun whenCloseCurrentTabSelectedAndNotInCustomTabThenTabDeletedFromRepository() =
        runTest {
            testee.setIsCustomTab(false)
            givenOneActiveTabSelected()
            testee.closeCurrentTab()
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            verify(mockTabRepository).deleteTabAndSelectSource(selectedTabLiveData.value!!.tabId)
            val command = commandCaptor.allValues.find { it is Command.NavigateBackInCustomTab }
            assertNull(command)
        }

    @Test
    fun whenCloseCurrentTabAndCustomTabAndCustomTabScreenEmitNavigateBackInCustomTabCommand() =
        runTest {
            testee.setIsCustomTab(true)
            testee.closeCurrentTab()
            verify(mockTabRepository, never()).deleteTabAndSelectSource(any())
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val command = commandCaptor.allValues.find { it is Command.NavigateBackInCustomTab }
            assertNotNull(command)
            assertTrue(command is Command.NavigateBackInCustomTab)
        }

    @Test
    fun whenCloseAndSelectSourceTabSelectedThenTabDeletedFromRepository() =
        runTest {
            givenOneActiveTabSelected()
            testee.closeAndSelectSourceTab()
            verify(mockTabRepository).deleteTabAndSelectSource(selectedTabLiveData.value!!.tabId)
        }

    @Test
    fun whenBackInteractionThenBrowserInteractionPluginFiresOnce() {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))

        testee.onBackInteraction()

        verify(plugin, times(1)).onBackPressed()
    }

    @Test
    fun whenUserPressesBackAndSkippingHomeThenWebViewPreviewGenerated() {
        setupNavigation(isBrowsing = true, canGoBack = false, skipHome = true)
        testee.onUserPressedBack()
        assertCommandIssued<Command.GenerateWebViewPreviewImage>()
    }

    @Test
    fun whenUserPressesBackAndNotSkippingHomeThenWebViewPreviewNotGenerated() {
        setupNavigation(isBrowsing = true, canGoBack = false, skipHome = false)
        testee.onUserPressedBack()
        assertFalse(commandCaptor.allValues.contains(Command.GenerateWebViewPreviewImage))
    }

    @Test
    fun whenUserPressesBackAndGoesToHomeThenKeyboardNotShown() {
        setupNavigation(isBrowsing = true, canGoBack = false, skipHome = false)
        testee.onUserPressedBack()
        assertCommandNotIssued<ShowKeyboard>()
    }

    @Test
    fun whenUserPressesBackAndGoesToHomeThenHomeShown() {
        setupNavigation(isBrowsing = true, canGoBack = false, skipHome = false)

        val result = testee.onUserPressedBack()

        assertFalse(browserViewState().browserShowing)
        assertTrue(result)
    }

    @Test
    fun whenUserPressesBackToHomeAndPageStartsLateThenHomeStillShown() {
        setupNavigation(isBrowsing = true, canGoBack = false, skipHome = false)
        testee.onUserPressedBack()

        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        assertFalse(browserViewState().browserShowing)
        assertTrue(browserViewState().isNewTabPageShowing)
    }

    @Test
    fun whenUserPressesBackOnATabWithASourceTabThenDeleteCurrentAndSelectSource() =
        runTest {
            selectedTabLiveData.value = TabEntity("TAB_ID", "https://example.com", position = 0, sourceTabId = "TAB_ID_SOURCE")
            setupNavigation(isBrowsing = true)

            testee.onUserPressedBack()

            verify(mockTabRepository).deleteTabAndSelectSource("TAB_ID")
        }

    @Test
    fun whenCtaRefreshedWithoutActiveOnboardingThenCtaIsNull() =
        runTest {
            whenever(mockUserStageStore.getUserAppStage()).thenReturn(ESTABLISHED)
            testee.refreshCta()
            assertNull(testee.ctaViewState.value!!.cta)
        }

    @Test
    fun whenSyncSuggestionIsDueThenNewTabTakesItOverInsteadOfItsContent() =
        runTest {
            whenever(mockUserStageStore.getUserAppStage()).thenReturn(ESTABLISHED)
            fakeSyncAfterDeviceTransferPrompt.due = true

            testee.refreshCta()

            assertTrue(testee.ctaViewState.value!!.cta is SyncAfterDeviceTransferBubbleCta)
        }

    @Test
    fun whenSyncSuggestionAcceptedThenSyncSetupOpensAndTheSuggestionStays() =
        runTest {
            val cta = syncAfterDeviceTransferBubbleCta()
            fakeSyncAfterDeviceTransferPrompt.due = true
            setCta(cta)

            testee.onUserClickCtaOkButton(cta)
            advanceUntilIdle()

            assertCommandIssued<LaunchSyncSetup>()
            assertFalse(fakeSyncAfterDeviceTransferPrompt.dismissed)
            assertEquals(cta, testee.ctaViewState.value?.cta)
        }

    @Test
    fun whenSyncSuggestionClosedThenItIsDismissedAndTheNewTabPageComesBack() =
        runTest {
            val cta = syncAfterDeviceTransferBubbleCta()
            fakeSyncAfterDeviceTransferPrompt.due = true

            testee.onUserClickCtaDismissButton(cta)
            advanceUntilIdle()

            assertTrue(fakeSyncAfterDeviceTransferPrompt.dismissed)
            assertCommandIssued<HideOnboardingDaxBubbleCta> {
                assertEquals(cta, this.daxBubbleCta)
            }
        }

    @Test
    fun whenSyncSuggestionStopsBeingDueOnTheNewTabPageThenTheBubbleIsHidden() =
        runTest {
            whenever(mockUserStageStore.getUserAppStage()).thenReturn(ESTABLISHED)
            val cta = syncAfterDeviceTransferBubbleCta()
            setCta(cta)
            fakeSyncAfterDeviceTransferPrompt.due = false

            testee.refreshCta()

            assertNull(testee.ctaViewState.value?.cta)
            assertCommandIssued<HideOnboardingDaxBubbleCta> {
                assertEquals(cta, this.daxBubbleCta)
            }
        }

    private fun syncAfterDeviceTransferBubbleCta() = SyncAfterDeviceTransferBubbleCta(
        onboardingStore = mockOnboardingStore,
        appInstallStore = mockAppInstallStore,
        isLightTheme = true,
        deviceInfo = mockDeviceInfo,
    )

    @Test
    fun whenCtaRefreshedAndIsNewTabIsFalseThenReturnNull() =
        runTest {
            setBrowserShowing(true)
            testee.refreshCta()
            assertNull(testee.ctaViewState.value!!.cta)
        }

    @Test
    fun whenCtaRefreshedAndOnboardingCompleteThenViewStateUpdated() =
        runTest {
            whenever(mockDismissedCtaDao.exists(DAX_END)).thenReturn(true)
            whenever(mockDismissedCtaDao.exists(DAX_DIALOG_TRACKERS_FOUND)).thenReturn(true)
            testee.refreshCta()
            assertNull(testee.ctaViewState.value!!.cta)
            assertTrue(testee.ctaViewState.value!!.isOnboardingCompleteInNewTabPage)
            assertFalse(testee.ctaViewState.value!!.isBrowserShowing)
        }

    @Test
    fun whenCtaRefreshedAndBrowserShowingThenViewStateUpdated() =
        runTest {
            setBrowserShowing(true)
            whenever(mockDismissedCtaDao.exists(DAX_END)).thenReturn(true)
            whenever(mockDismissedCtaDao.exists(DAX_DIALOG_NETWORK)).thenReturn(true)
            testee.refreshCta()
            assertNull(testee.ctaViewState.value!!.cta)
            assertTrue(testee.ctaViewState.value!!.isOnboardingCompleteInNewTabPage)
            assertTrue(testee.ctaViewState.value!!.isBrowserShowing)
        }

    @Test
    fun whenCtaRefreshedAndMaliciousSiteBlockedThenViewStateUpdated() =
        runTest {
            testee.browserViewState.value =
                browserViewState().copy(
                    browserShowing = false,
                    maliciousSiteBlocked = true,
                )

            testee.refreshCta()

            assertTrue(testee.ctaViewState.value!!.isErrorShowing)
        }

    @Test
    fun whenCtaRefreshedGetUserRefreshesCalled() =
        runTest {
            setBrowserShowing(true)
            val expectedRefreshPatterns = setOf(RefreshPattern.THRICE_IN_20_SECONDS)
            whenever(mockBrokenSitePrompt.getUserRefreshPatterns()).thenReturn(expectedRefreshPatterns)
            testee.refreshCta()
            verify(mockBrokenSitePrompt).getUserRefreshPatterns()
        }

    @Test
    fun whenRefreshPatternsBelongToPreviousNavigationThenCtaReceivesNoPatterns() =
        runTest {
            val previousUrl = "https://previous.example"
            val currentUrl = "https://current.example"
            val refreshPatterns = setOf(RefreshPattern.THRICE_IN_20_SECONDS)
            val staleSite = givenCurrentSite(previousUrl)
            whenever(ctaViewModelMockSettingsStore.hideTips).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(false, Disabled))
            whenever(mockBrokenSitePrompt.getUserRefreshPatterns()).thenReturn(refreshPatterns)
            whenever(mockBrokenSitePrompt.shouldShowBrokenSitePrompt(any(), any())).thenReturn(false)
            setBrowserShowing(true)

            testee.navigationStateChanged(
                buildWebNavigation(
                    originalUrl = currentUrl,
                    currentUrl = currentUrl,
                ),
            )
            advanceUntilIdle()
            testee.siteLiveData.value = staleSite

            testee.refreshCta()

            verify(refreshPixelSender).onRefreshPatternDetected(refreshPatterns)
            verify(mockBrokenSitePrompt, never()).shouldShowBrokenSitePrompt(any(), any())
        }

    @Test
    fun whenRefreshPatternsBelongToCurrentNavigationThenCtaReceivesPatterns() =
        runTest {
            val currentUrl = "https://current.example"
            val refreshPatterns = setOf(RefreshPattern.THRICE_IN_20_SECONDS)
            val currentSite = givenCurrentSite(currentUrl)
            whenever(ctaViewModelMockSettingsStore.hideTips).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(false, Disabled))
            whenever(mockBrokenSitePrompt.getUserRefreshPatterns()).thenReturn(refreshPatterns)
            whenever(mockBrokenSitePrompt.shouldShowBrokenSitePrompt(any(), any())).thenReturn(false)
            setBrowserShowing(true)

            testee.navigationStateChanged(
                buildWebNavigation(
                    originalUrl = currentUrl,
                    currentUrl = currentUrl,
                ),
            )
            advanceUntilIdle()
            testee.siteLiveData.value = currentSite

            testee.refreshCta()

            verify(mockBrokenSitePrompt).shouldShowBrokenSitePrompt(
                currentUrl,
                refreshPatterns,
            )
        }

    @Test
    fun whenCurrentNavigationUrlMissingThenCtaReceivesNoPatterns() =
        runTest {
            val siteUrl = "https://current.example"
            val refreshPatterns = setOf(RefreshPattern.THRICE_IN_20_SECONDS)
            givenCurrentSite(siteUrl)
            whenever(ctaViewModelMockSettingsStore.hideTips).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(false, Disabled))
            whenever(mockBrokenSitePrompt.getUserRefreshPatterns()).thenReturn(refreshPatterns)
            whenever(mockBrokenSitePrompt.shouldShowBrokenSitePrompt(any(), any())).thenReturn(false)
            setBrowserShowing(true)

            testee.refreshCta()

            verify(mockBrokenSitePrompt, never()).shouldShowBrokenSitePrompt(any(), any())
        }

    @Test
    fun whenRefreshCtaIfCtaAlreadyShownForCurrentPageThenReturnNull() =
        runTest {
            setBrowserShowing(isBrowsing = true)
            testee.hasCtaBeenShownForCurrentPage.set(true)

            assertNull(testee.refreshCta())
        }

    @Test
    fun whenUserClickedCtaButtonThenFirePixel() {
        val cta = DaxTryASearchBubbleCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        verify(mockPixel).fire(cta.okPixel!!, cta.pixelOkParameters())
    }

    @Test
    fun whenUserClickedDaxMainNetworkCtaOKButtonAndMaliciousSiteBlockedThenCtaIsNull() {
        val cta = DaxMainNetworkContextualCta(
            mockOnboardingStore,
            mockAppInstallStore,
            "",
            "",
            isLightTheme = true,
            deviceInfo = mockDeviceInfo,
        )
        setCta(cta)

        testee.onUserClickCtaOkButton(cta)

        assertNull(testee.ctaViewState.value?.cta)
    }

    @Test
    fun whenUserClickedDaxDuckAiEndBubbleCtaOkButtonThenCtaIsRefreshedAway() = runTest {
        val cta = DaxDuckAiEndBubbleCta(
            mockOnboardingStore,
            mockAppInstallStore,
            isLightTheme = true,
            deviceInfo = mockDeviceInfo,
            isCustomAiOnboardingFlow = false,
            segmentedPath = null,
        )
        setCta(cta)
        whenever(mockDismissedCtaDao.exists(CtaId.DAX_DUCK_AI_END)).thenReturn(true)

        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()

        assertNotEquals(cta, testee.ctaViewState.value?.cta)
    }

    @Test
    fun whenUserClickedDaxDuckAiEndBrandDesignBubbleCtaOkButtonThenCtaIsRefreshedAway() = runTest {
        val cta = DaxDuckAiEndBubbleCta(
            onboardingStore = mockOnboardingStore,
            appInstallStore = mockAppInstallStore,
            isLightTheme = true,
            deviceInfo = mockDeviceInfo,
            isCustomAiOnboardingFlow = false,
            segmentedPath = null,
        )
        setCta(cta)
        whenever(mockDismissedCtaDao.exists(CtaId.DAX_DUCK_AI_END)).thenReturn(true)

        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()

        assertNotEquals(cta, testee.ctaViewState.value?.cta)
    }

    @Test
    fun whenUserClickedSegmentedSearchEndCtaOkButtonThenBubbleHiddenAndInputOpensOnDuckAiTab() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(segmentedPath = DownloadReasonSelection.SEARCH)
        setCta(cta)

        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()

        assertNull(testee.ctaViewState.value?.cta)
        assertCommandIssued<HideOnboardingDaxBubbleCta>()
        verify(mockOnboardingInputScreenLaunchTarget).setOpenOnDuckAi()
        assertCommandIssued<ShowKeyboard>()
    }

    @Test
    fun whenPromptSubmittedAfterOnboardingCompletionPromoThenEntryAndReturnSessionUsePromoSource() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockDuckChat.getDuckChatUrl(eq("hello"), eq(true), any())).thenReturn(duckChatAutoPromptURL)
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatAutoPromptURL, null)).thenReturn(duckChatAutoPromptURL)
        val cta = daxEndBrandDesignUpdateBubbleCta(DownloadReasonSelection.SEARCH)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()

        testee.openDuckAiQuery("hello", true, DuckChatEntryPoint.ADDRESS_BAR_PROMPT)

        verify(mockDuckChat).reportDuckChatEntry(argThat { name == "ONBOARDING_COMPLETION_PROMO" }, eq(false), eq(true), eq(false))
        verify(plugin).onAiPromptSubmitted("onboarding_completion_promo")
    }

    @Test
    fun whenOnboardingCompletionPromoTabHiddenThenLaterInputUsesOrdinarySource() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(DownloadReasonSelection.SEARCH)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()
        assertEquals(DuckChatEntryPoint.ONBOARDING_COMPLETION_PROMO, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.ADDRESS_BAR_PROMPT))

        testee.onViewHidden()

        assertEquals(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.ADDRESS_BAR_PROMPT))
    }

    @Test
    fun whenOnboardingCompletionPromoAppStoppedThenLaterInputUsesOrdinarySource() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(DownloadReasonSelection.SEARCH)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()
        assertEquals(DuckChatEntryPoint.ONBOARDING_COMPLETION_PROMO, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.ADDRESS_BAR_PROMPT))

        testee.onViewStopped()

        assertEquals(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.ADDRESS_BAR_PROMPT))
    }

    @Test
    fun whenOnboardingCompletionPromoTabSwipedThenLaterInputUsesOrdinarySource() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(DownloadReasonSelection.SEARCH)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()
        assertEquals(DuckChatEntryPoint.ONBOARDING_COMPLETION_PROMO, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.ADDRESS_BAR_PROMPT))

        testee.onTabSwipedAway()

        assertEquals(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.ADDRESS_BAR_PROMPT))
    }

    @Test
    fun whenOnboardingCompletionPromoPageLoadedThenLaterInputUsesOrdinarySource() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(DownloadReasonSelection.SEARCH)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()
        assertEquals(DuckChatEntryPoint.ONBOARDING_COMPLETION_PROMO, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.ADDRESS_BAR_PROMPT))

        testee.onPageContentStart("https://example.com")

        assertEquals(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.ADDRESS_BAR_PROMPT))
    }

    @Test
    fun whenOnboardingCompletionPromoThenExplicitEntrySourcesArePreserved() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(DownloadReasonSelection.SEARCH)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()

        assertEquals(DuckChatEntryPoint.SUGGESTION_ASK_AI, testee.resolveDuckAiEntryPoint(DuckChatEntryPoint.SUGGESTION_ASK_AI))
    }

    @Test
    fun whenUserClickedEndCtaOkButtonOutsideSegmentedSearchPathThenCtaIsRefreshedAway() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(segmentedPath = null)
        setCta(cta)

        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()

        assertNotEquals(cta, testee.ctaViewState.value?.cta)
        verify(mockOnboardingInputScreenLaunchTarget, never()).setOpenOnDuckAi()
    }

    @Test
    fun whenUserClickedSegmentedSearchEndCtaSecondaryButtonThenCtaIsRefreshedAway() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(segmentedPath = DownloadReasonSelection.SEARCH)
        setCta(cta)

        testee.onUserClickCtaSecondaryButton(cta)
        advanceUntilIdle()

        assertNotEquals(cta, testee.ctaViewState.value?.cta)
        verify(mockOnboardingInputScreenLaunchTarget, never()).setOpenOnDuckAi()
    }

    private fun daxEndBrandDesignUpdateBubbleCta(segmentedPath: DownloadReasonSelection?) = DaxEndBubbleCta(
        onboardingStore = mockOnboardingStore,
        appInstallStore = mockAppInstallStore,
        isLightTheme = true,
        deviceInfo = mockDeviceInfo,
        isOmnibarBottom = false,
        segmentedPathWithAiInput = segmentedPath,
    )

    @Test
    fun whenUserClickedLearnMoreExperimentBubbleCtaButtonThenLaunchSubscription() {
        val cta =
            DaxSubscriptionBubbleCta(
                mockOnboardingStore,
                mockAppInstallStore,
                isLightTheme = true,
                deviceInfo = mockDeviceInfo,
                isCustomAiOnboardingFlow = false,
                isFreeTrialCopy = false,
                segmentedPath = null,
            )
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        assertCommandIssued<LaunchSubscription>()
    }

    @Test
    fun whenUserClickedDaxSubscriptionCtaCtaThenLaunchSubscriptionWithOnboardingOrigin() {
        val cta = DaxSubscriptionBubbleCta(
            mockOnboardingStore,
            mockAppInstallStore,
            isLightTheme = true,
            deviceInfo = mockDeviceInfo,
            isCustomAiOnboardingFlow = false,
            isFreeTrialCopy = false,
            segmentedPath = null,
        )
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        assertCommandIssued<LaunchSubscription> {
            assertEquals("funnel_onboarding_android", uri.getQueryParameter("origin"))
            assertNull(uri.getQueryParameter("featurePage"))
        }
    }

    @Test
    fun whenUserClickedDaxSubscriptionCtaInCustomAiOnboardingFlowThenLaunchSubscriptionWithFeaturePageDuckAi() = runTest {
        whenever(mockCustomAiOnboardingStore.isEnabled()).thenReturn(true)
        val cta = DaxSubscriptionBubbleCta(
            mockOnboardingStore,
            mockAppInstallStore,
            isLightTheme = true,
            deviceInfo = mockDeviceInfo,
            isCustomAiOnboardingFlow = true,
            isFreeTrialCopy = false,
            segmentedPath = null,
        )
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        assertCommandIssued<LaunchSubscription> {
            assertEquals("funnel_onboarding_android", uri.getQueryParameter("origin"))
            assertEquals("duckai", uri.getQueryParameter("featurePage"))
        }
    }

    @Test
    fun whenUserClickedDaxSubscriptionCtaOnSegmentedAiPathThenLaunchSubscriptionWithFeaturePageDuckAi() = runTest {
        whenever(mockOnboardingStore.getSegmentedPathWithAiInput()).thenReturn(DownloadReasonSelection.AI_CHAT)
        val cta = DaxSubscriptionBubbleCta(
            mockOnboardingStore,
            mockAppInstallStore,
            isLightTheme = true,
            deviceInfo = mockDeviceInfo,
            isCustomAiOnboardingFlow = false,
            isFreeTrialCopy = false,
            segmentedPath = DownloadReasonSelection.AI_CHAT,
        )
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        assertCommandIssued<LaunchSubscription> {
            assertEquals("funnel_onboarding_android", uri.getQueryParameter("origin"))
            assertEquals("duckai", uri.getQueryParameter("featurePage"))
        }
    }

    @Test
    fun whenUserClickedSegmentedAiEndCtaOkButtonThenCtaIsRefreshedAway() = runTest {
        val cta = daxEndBrandDesignUpdateBubbleCta(segmentedPath = DownloadReasonSelection.AI_CHAT)
        setCta(cta)

        testee.onUserClickCtaOkButton(cta)
        advanceUntilIdle()

        assertNotEquals(cta, testee.ctaViewState.value?.cta)
        verify(mockOnboardingInputScreenLaunchTarget, never()).setOpenOnDuckAi()
    }

    @Test
    fun whenUserClickedSubscriptionPromoModalCtaThenLaunchSubscriptionWithReinstallModalOrigin() {
        val cta = SubscriptionPromoModalCta(isFreeTrialCopy = false, flow = SubscriptionPromoFlow.SKIPPED_ONBOARDING)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        assertCommandIssued<LaunchSubscription> {
            assertEquals("funnel_modal_android__skippedonboardingupsell", uri.getQueryParameter("origin"))
        }
    }

    @Test
    fun whenUserClickedSubscriptionPromoModalCtaThenPromptCtaTappedMetricSent() {
        val cta = SubscriptionPromoModalCta(isFreeTrialCopy = false, flow = SubscriptionPromoFlow.NUDGE)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        appCoroutineTestScope.advanceUntilIdle()
        runBlocking { verify(mockYouTubeShortcutExperimentMetrics).onPromptCtaTapped() }
    }

    @Test
    fun whenUserClickedPromoModalSubscriptionPromoCtaThenLaunchSubscriptionWithPromoModalOrigin() {
        val cta = SubscriptionPromoModalCta(isFreeTrialCopy = false, flow = SubscriptionPromoFlow.NUDGE)
        setCta(cta)
        testee.onUserClickCtaOkButton(cta)
        assertCommandIssued<LaunchSubscription> {
            assertEquals("funnel_modal_android__subscriptionnudge", uri.getQueryParameter("origin"))
        }
    }

    @Test
    fun whenViewVisibleOnNewTabPageAndNoCtaThenModalTriggerNotified() =
        runTest {
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = true)
            testee.browserViewState.value = browserViewState().copy(browserShowing = false, maliciousSiteBlocked = false)

            testee.onViewVisible()

            verify(mockNewTabPageModalTrigger).onNewTabPageShown()
        }

    @Test
    fun whenViewVisibleWhileBrowsingThenModalTriggerNotNotified() =
        runTest {
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = false)
            testee.browserViewState.value = browserViewState().copy(browserShowing = true, maliciousSiteBlocked = false)

            testee.onViewVisible()

            verify(mockNewTabPageModalTrigger, never()).onNewTabPageShown()
        }

    @Test
    fun whenViewVisibleAndMaliciousSiteBlockedThenModalTriggerNotNotified() =
        runTest {
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = true)
            testee.browserViewState.value = browserViewState().copy(browserShowing = false, maliciousSiteBlocked = true)

            testee.onViewVisible()

            verify(mockNewTabPageModalTrigger, never()).onNewTabPageShown()
        }

    @Test
    fun whenShowSubscriptionPromoModalCtaAndOnDuckAiUrlThenNotShown() =
        runTest {
            whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
            loadUrl("https://duck.ai/", isBrowserShowing = true)
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = false)

            val shown = testee.showSubscriptionPromo(SubscriptionPromoFlow.NUDGE, isFreeTrialCopy = false)

            assertFalse(shown)
            assertFalse(testee.ctaViewState.value?.cta is SubscriptionPromoModalCta)
        }

    @Test
    fun whenShowSubscriptionPromoModalCtaAndOnNonDuckAiUrlThenShown() =
        runTest {
            whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
            loadUrl(exampleUrl, isBrowserShowing = true)
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = false)

            val shown = testee.showSubscriptionPromo(SubscriptionPromoFlow.NUDGE, isFreeTrialCopy = false)

            assertTrue(shown)
            assertTrue(testee.ctaViewState.value?.cta is SubscriptionPromoModalCta)
        }

    @Test
    fun whenShowSubscriptionPromoModalCtaOnNewTabPageAndSlotFreeThenShown() =
        runTest {
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = true)
            setBrowserShowing(false)

            val shown = testee.showSubscriptionPromo(SubscriptionPromoFlow.NUDGE, isFreeTrialCopy = false)

            assertTrue(shown)
            assertTrue(testee.ctaViewState.value?.cta is SubscriptionPromoModalCta)
        }

    @Test
    fun whenShowSubscriptionPromoModalCtaOnNewTabPageButCtaSlotOccupiedThenDeclined() =
        runTest {
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = true)
            setBrowserShowing(false)
            val onboardingCta = DaxSubscriptionBubbleCta(
                mockOnboardingStore,
                mockAppInstallStore,
                isLightTheme = true,
                deviceInfo = mockDeviceInfo,
                isCustomAiOnboardingFlow = false,
                isFreeTrialCopy = false,
                segmentedPath = null,
            )
            setCta(onboardingCta)

            val shown = testee.showSubscriptionPromo(SubscriptionPromoFlow.NUDGE, isFreeTrialCopy = false)

            assertFalse(shown)
            assertEquals(onboardingCta, testee.ctaViewState.value?.cta)
        }

    @Test
    fun whenShowSubscriptionPromoModalCtaAndMaliciousSiteWarningShowingThenNotShown() =
        runTest {
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = false)
            testee.browserViewState.value = browserViewState().copy(browserShowing = false, maliciousSiteBlocked = true)

            val shown = testee.showSubscriptionPromo(SubscriptionPromoFlow.NUDGE, isFreeTrialCopy = false)

            assertFalse(shown)
            assertFalse(testee.ctaViewState.value?.cta is SubscriptionPromoModalCta)
        }

    @Test
    fun whenShowSubscriptionPromoModalCtaWhileBrowsingAndCtaSlotOccupiedThenStillShown() =
        runTest {
            whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
            loadUrl(exampleUrl, isBrowserShowing = true)
            testee.globalLayoutState.value = GlobalLayoutViewState.Browser(isNewTabState = false)
            setCta(
                DaxSubscriptionBubbleCta(
                    mockOnboardingStore,
                    mockAppInstallStore,
                    isLightTheme = true,
                    deviceInfo = mockDeviceInfo,
                    isCustomAiOnboardingFlow = false,
                    isFreeTrialCopy = false,
                    segmentedPath = null,
                ),
            )

            val shown = testee.showSubscriptionPromo(SubscriptionPromoFlow.NUDGE, isFreeTrialCopy = false)

            assertTrue(shown)
            assertTrue(testee.ctaViewState.value?.cta is SubscriptionPromoModalCta)
        }

    @Test
    fun whenSurrogateDetectedThenSiteUpdated() {
        givenOneActiveTabSelected()
        val surrogate = SurrogateResponse()
        testee.surrogateDetected(surrogate)
        assertTrue(
            testee.siteLiveData.value
                ?.surrogates
                ?.size == 1,
        )
    }

    @Test
    fun whenUpgradedToHttpsThenSiteUpgradedHttpsReturnsTrue() {
        val url = "http://www.example.com"
        selectedTabLiveData.value = TabEntity("TAB_ID", url, "", skipHome = false, viewed = true, position = 0)
        testee.upgradedToHttps()
        loadUrl("https://www.example.com")
        assertTrue(testee.siteLiveData.value?.upgradedHttps!!)
    }

    @Test
    fun whenNotUpgradedToHttpsThenSiteUpgradedHttpsReturnsFalse() {
        givenOneActiveTabSelected()
        assertFalse(testee.siteLiveData.value?.upgradedHttps!!)
    }

    @Test
    fun whenOnBrokenSiteSelectedOpenBokenSiteFeedback() =
        runTest {
            testee.onBrokenSiteSelected()
            assertCommandIssued<Command.BrokenSiteFeedback>()
        }

    @Test
    fun whenHomeShowingByPressingBackThenFireproofWebsiteOptionMenuDisabled() {
        setupNavigation(isBrowsing = true)
        testee.onUserPressedBack()
        assertFalse(browserViewState().canFireproofSite)
    }

    @Test
    fun whenUserLoadsNotFireproofWebsiteThenFireproofWebsiteBrowserStateUpdated() {
        loadUrl("http://www.example.com/path", isBrowserShowing = true)
        assertTrue(browserViewState().canFireproofSite)
        assertFalse(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenUserLoadsWebsiteInRegularModeThenCanFireproofSite() {
        browserMode = BrowserMode.REGULAR
        resetChannels()
        initialiseViewModel()
        loadUrl("http://www.example.com/path", isBrowserShowing = true)
        assertTrue(browserViewState().canFireproofSite)
    }

    @Test
    fun whenUserLoadsWebsiteInFireModeThenCannotFireproofSite() {
        browserMode = BrowserMode.FIRE
        resetChannels()
        initialiseViewModel()
        loadUrl("http://www.example.com/path", isBrowserShowing = true)
        assertFalse(browserViewState().canFireproofSite)
    }

    @Test
    fun whenUserLoadsFireproofWebsiteThenFireproofWebsiteBrowserStateUpdated() {
        givenFireproofWebsiteDomain("www.example.com")
        loadUrl("http://www.example.com/path", isBrowserShowing = true)
        assertTrue(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenUserLoadsFireproofWebsiteSubDomainThenFireproofWebsiteBrowserStateUpdated() {
        givenFireproofWebsiteDomain("example.com")
        loadUrl("http://mobile.example.com/path", isBrowserShowing = true)
        assertTrue(browserViewState().canFireproofSite)
        assertFalse(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenUrlClearedThenFireproofWebsiteOptionMenuDisabled() {
        loadUrl("http://www.example.com/path")
        assertTrue(browserViewState().canFireproofSite)
        loadUrl(null)
        assertFalse(browserViewState().canFireproofSite)
    }

    @Test
    fun whenUrlIsUpdatedWithNonFireproofWebsiteThenFireproofWebsiteBrowserStateUpdated() {
        givenFireproofWebsiteDomain("www.example.com")
        loadUrl("http://www.example.com/", isBrowserShowing = true)
        updateUrl("http://www.example.com/", "http://twitter.com/explore", true)
        assertTrue(browserViewState().canFireproofSite)
        assertFalse(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenUrlIsUpdatedWithFireproofWebsiteThenFireproofWebsiteBrowserStateUpdated() {
        givenFireproofWebsiteDomain("twitter.com")
        loadUrl("http://example.com/", isBrowserShowing = true)
        updateUrl("http://example.com/", "http://twitter.com/explore", true)
        assertTrue(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenUserClicksFireproofWebsiteOptionMenuThenShowConfirmationIsIssued() {
        loadUrl("http://mobile.example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        assertCommandIssued<Command.ShowFireproofWebSiteConfirmation> {
            assertEquals("mobile.example.com", this.fireproofWebsiteEntity.domain)
        }
    }

    @Test
    fun whenUserClicksFireproofWebsiteOptionMenuThenFireproofWebsiteBrowserStateUpdated() {
        loadUrl("http://example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        assertTrue(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenFireproofWebsiteAddedThenPixelSent() {
        loadUrl("http://example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        verify(mockPixel).fire(AppPixelName.FIREPROOF_WEBSITE_ADDED)
    }

    @Test
    fun whenUserRemovesFireproofWebsiteFromOptionMenuThenFireproofWebsiteBrowserStateUpdated() {
        givenFireproofWebsiteDomain("mobile.example.com")
        loadUrl("http://mobile.example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        assertFalse(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenUserRemovesFireproofWebsiteFromOptionMenuThenPixelSent() {
        givenFireproofWebsiteDomain("mobile.example.com")
        loadUrl("http://mobile.example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        verify(mockPixel).fire(AppPixelName.FIREPROOF_WEBSITE_REMOVE)
    }

    @Test
    fun whenUserRemovesFireproofWebsiteFromOptionMenuThenShowConfirmationIsIssued() {
        givenFireproofWebsiteDomain("mobile.example.com")
        loadUrl("http://mobile.example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        assertCommandIssued<Command.DeleteFireproofConfirmation> {
            assertEquals("mobile.example.com", this.fireproofWebsiteEntity.domain)
        }
    }

    @Test
    fun whenUserClicksOnFireproofWebsiteSnackbarUndoActionThenFireproofWebsiteIsRemoved() {
        loadUrl("http://example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        assertCommandIssued<Command.ShowFireproofWebSiteConfirmation> {
            testee.onFireproofWebsiteSnackbarUndoClicked(this.fireproofWebsiteEntity)
        }
        assertTrue(browserViewState().canFireproofSite)
        assertFalse(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenUserClicksOnFireproofWebsiteSnackbarUndoActionThenPixelSent() {
        loadUrl("http://example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        assertCommandIssued<Command.ShowFireproofWebSiteConfirmation> {
            testee.onFireproofWebsiteSnackbarUndoClicked(this.fireproofWebsiteEntity)
        }
        verify(mockPixel).fire(AppPixelName.FIREPROOF_WEBSITE_UNDO)
    }

    @Test
    fun whenUserClicksOnRemoveFireproofingSnackbarUndoActionThenFireproofWebsiteIsAddedBack() {
        givenFireproofWebsiteDomain("example.com")
        loadUrl("http://example.com/", isBrowserShowing = true)
        testee.onFireproofWebsiteMenuClicked()
        assertCommandIssued<Command.DeleteFireproofConfirmation> {
            testee.onRemoveFireproofWebsiteSnackbarUndoClicked(this.fireproofWebsiteEntity)
        }
        assertTrue(browserViewState().canFireproofSite)
        assertTrue(browserViewState().isFireproofWebsite)
    }

    @Test
    fun whenUserClicksOnRemoveFireproofingSnackbarUndoActionThenPixelSent() =
        runTest {
            givenFireproofWebsiteDomain("example.com")
            loadUrl("http://example.com/", isBrowserShowing = true)
            testee.onFireproofWebsiteMenuClicked()
            assertCommandIssued<Command.DeleteFireproofConfirmation> {
                testee.onRemoveFireproofWebsiteSnackbarUndoClicked(this.fireproofWebsiteEntity)
            }
            verify(mockPixel).fire(AppPixelName.FIREPROOF_REMOVE_WEBSITE_UNDO)
        }

    @Test
    fun whenUserFireproofsWebsiteFromLoginDialogThenShowConfirmationIsIssuedWithExpectedDomain() =
        runTest {
            whenever(fireproofDialogsEventHandler.onUserConfirmedFireproofDialog(anyString())).doAnswer {
                val domain = it.arguments.first() as String
                fireproofDialogsEventHandlerLiveData.postValue(
                    FireproofDialogsEventHandler.Event.FireproofWebSiteSuccess(FireproofWebsiteEntity(domain)),
                )
            }

            testee.onUserConfirmedFireproofDialog("login.example.com")

            assertCommandIssued<Command.ShowFireproofWebSiteConfirmation> {
                assertEquals("login.example.com", this.fireproofWebsiteEntity.domain)
            }
        }

    @Test
    fun whenAskToDisableLoginDetectionEventReceivedThenAskUserToDisableLoginDetection() =
        runTest {
            whenever(fireproofDialogsEventHandler.onUserDismissedFireproofLoginDialog()).doAnswer {
                fireproofDialogsEventHandlerLiveData.postValue(FireproofDialogsEventHandler.Event.AskToDisableLoginDetection)
            }

            testee.onUserDismissedFireproofLoginDialog()

            assertCommandIssued<Command.AskToDisableLoginDetection>()
        }

    @Test
    fun whenLoginAttempDetectedThenNotifyNavigationAwareLoginDetector() {
        loadUrl("http://example.com/", isBrowserShowing = true)

        testee.loginDetected()

        verify(mockNavigationAwareLoginDetector).onEvent(LoginAttempt("http://example.com/"))
    }

    @Test
    fun whenLoginDetectedOnAFireproofedWebsiteThenDoNotAskToFireproofWebsite() {
        givenFireproofWebsiteDomain("example.com")
        loginEventLiveData.value = givenLoginDetected("example.com")
        assertCommandNotIssued<Command.AskToFireproofWebsite>()
    }

    @Test
    fun whenLoginDetectedAndAutomaticFireproofSettingIsAskEveryTimeThenAskToFireproofWebsite() {
        loginEventLiveData.value = givenLoginDetected("example.com")
        assertCommandIssued<Command.AskToFireproofWebsite> {
            assertEquals(FireproofWebsiteEntity("example.com"), this.fireproofWebsite)
        }
    }

    @Test
    fun whenLoginDetectedAndAutomaticFireproofSettingIsAlwaysThenDoNotAskToFireproofWebsite() {
        whenever(mockSettingsDataStore.automaticFireproofSetting).thenReturn(AutomaticFireproofSetting.ALWAYS)
        loginEventLiveData.value = givenLoginDetected("example.com")
        assertCommandNotIssued<Command.AskToFireproofWebsite>()
    }

    @Test
    fun whenLoginDetectedInFireModeThenNeverAskToFireproofWebsite() {
        // initialiseViewModel() detaches the previous VM's observer before registering the new one,
        // so no stale REGULAR-mode VM can emit AskToFireproofWebsite via mockCommandObserver.
        browserMode = BrowserMode.FIRE
        resetChannels()
        initialiseViewModel()
        loginEventLiveData.value = givenLoginDetected("example.com")
        assertCommandNotIssued<Command.AskToFireproofWebsite>()
        assertCommandNotIssued<Command.AskToAutomateFireproofWebsite>()
    }

    @Test
    fun whenUserBrowsingPressesBackThenCannotAddBookmark() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().canSaveSite)
    }

    @Test
    fun whenUserBrowsingPressesBackThenCannotSharePage() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().canSharePage)
    }

    @Test
    fun whenUserBrowsingPressesBackThenCannotReportSite() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().canReportSite)
    }

    @Test
    fun whenUserInDuckPlayerThenCannotReportSite() {
        setupNavigation(skipHome = false, isBrowsing = true)
        whenever(mockDuckPlayer.isDuckPlayerUri(anyString())).thenReturn(true)
        assertFalse(browserViewState().canReportSite)
    }

    @Test
    fun whenUserInDuckAiThenCannotReportSite() {
        val duckAiUrl = "https://duck.ai/"
        whenever(mockDuckChat.isDuckChatUrl(duckAiUrl.toUri())).thenReturn(true)

        loadUrl(duckAiUrl)

        assertFalse(browserViewState().canReportSite)
    }

    @Test
    fun whenUserInDuckPlayerThenCannotAllowList() {
        setupNavigation(skipHome = false, isBrowsing = true)
        whenever(mockDuckPlayer.isDuckPlayerUri(anyString())).thenReturn(true)
        assertFalse(browserViewState().canChangePrivacyProtection)
    }

    @Test
    fun whenUserBrowsingPressesBackThenCannotAddToHome() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().addToHomeEnabled)
    }

    @Test
    fun whenUserBrowsingPressesBackThenCannotAllowList() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().canChangePrivacyProtection)
    }

    @Test
    fun whenUserBrowsingPressesBackThenCannotNavigateBack() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().canGoBack)
    }

    @Test
    fun whenUserBrowsingPressesBackThenCannotFindInPage() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().canFindInPage)
    }

    @Test
    fun whenUserBrowsingPressesBackThenCannotPrintPage() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertFalse(browserViewState().canPrintPage)
    }

    @Test
    fun whenNavigateHomeWhilePdfShownThenCurrentPdfStateCleared() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )

        assertTrue(testee.onUserPressedBack())

        assertNull(browserViewState().currentPdfCachedUri)
        assertNull(browserViewState().currentPdfFileName)
        assertFalse(browserViewState().browserShowing)
    }

    @Test
    fun whenUserBrowsingPressesBackThenCanGoForward() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        assertTrue(testee.onUserPressedBack())
        assertTrue(browserViewState().canGoForward)
    }

    @Test
    fun whenUserBrowsingPressesBackAndForwardThenCanAddBookmark() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.onUserPressedBack()
        testee.onUserPressedForward()
        assertTrue(browserViewState().canSaveSite)
    }

    @Test
    fun whenUserBrowsingPressesBackAndForwardThenCanAllowList() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.onUserPressedBack()
        testee.onUserPressedForward()
        assertTrue(browserViewState().canChangePrivacyProtection)
    }

    @Test
    fun whenUserBrowsingPressesBackAndForwardThenCanShare() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.onUserPressedBack()
        testee.onUserPressedForward()
        assertTrue(browserViewState().canSharePage)
    }

    @Test
    fun whenUserBrowsingPressesBackAndForwardThenCanReportSite() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.onUserPressedBack()
        testee.onUserPressedForward()
        assertTrue(browserViewState().canReportSite)
    }

    @Test
    fun whenUserBrowsingPressesBackAndForwardThenCanAddToHome() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.onUserPressedBack()
        testee.onUserPressedForward()
        assertTrue(browserViewState().addToHomeEnabled)
    }

    @Test
    fun whenUserBrowsingPressesBackAndForwardThenCanFindInPage() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.onUserPressedBack()
        testee.onUserPressedForward()
        assertTrue(browserViewState().canFindInPage)
    }

    @Test
    fun whenUserBrowsingPressesBackAndForwardThenCanPrint() {
        setupNavigation(skipHome = false, isBrowsing = true, canGoBack = false)
        testee.onUserPressedBack()
        testee.onUserPressedForward()
        assertTrue(browserViewState().canPrintPage)
    }

    @Test
    fun whenQueryIsNotHierarchicalThenUnsupportedOperationExceptionIsHandled() {
        whenever(mockOmnibarConverter.convertQueryToUrl("about:blank", null)).thenReturn("about:blank")
        testee.onUserSubmittedQuery("about:blank")
    }

    @Test
    fun whenDosAttackDetectedThenErrorIsShown() {
        testee.dosAttackDetected()
        assertCommandIssued<Command.ShowErrorWithAction>()
    }

    @Test
    fun whenUserVisitsDomainWithPermanentLocationPermissionThenMessageIsShown() =
        runTest {
            val domain = "https://www.example.com/"

            whenever(mockSitePermissionsManager.hasSitePermanentPermission(domain, LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION))
                .thenReturn(true)

            givenCurrentSite(domain)

            loadUrl("https://www.example.com", isBrowserShowing = true)

            assertCommandIssued<Command.ShowDomainHasPermissionMessage>()
        }

    @Test
    fun whenUserVisitsDomainWithoutPermanentLocationPermissionThenMessageIsNotShown() =
        runTest {
            val domain = "https://www.example.com/"

            whenever(mockSitePermissionsManager.hasSitePermanentPermission(domain, LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION))
                .thenReturn(false)

            givenCurrentSite(domain)

            loadUrl("https://www.example.com", isBrowserShowing = true)

            assertCommandNotIssued<Command.ShowDomainHasPermissionMessage>()
        }

    @Test
    fun whenUserVisitsDomainWithoutLocationPermissionThenMessageIsNotShown() =
        runTest {
            val domain = "https://www.example.com"
            givenCurrentSite(domain)
            loadUrl("https://www.example.com", isBrowserShowing = true)

            assertCommandNotIssued<Command.ShowDomainHasPermissionMessage>()
        }

    @Test
    fun whenUserVisitsDomainAndLocationIsNotEnabledThenMessageIsNotShown() =
        runTest {
            val domain = "https://www.example.com"
            givenCurrentSite(domain)

            loadUrl("https://www.example.com", isBrowserShowing = true)

            assertCommandNotIssued<Command.ShowDomainHasPermissionMessage>()
        }

    @Test
    fun whenUserRefreshesASiteLocationMessageIsNotShownAgain() =
        runTest {
            val domain = "https://www.example.com/"

            whenever(mockSitePermissionsManager.hasSitePermanentPermission(domain, LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION))
                .thenReturn(true)

            givenCurrentSite(domain)

            loadUrl("https://www.example.com", isBrowserShowing = true)
            loadUrl("https://www.example.com", isBrowserShowing = true)
            assertCommandIssuedTimes<Command.ShowDomainHasPermissionMessage>(1)
        }

    @Test
    fun whenUserVisitsDuckDuckGoUrlWithPermanentLocationPermissionThenMessageIsNotShown() =
        runTest {
            val domain = "https://duckduckgo.com/"

            whenever(mockSitePermissionsManager.hasSitePermanentPermission(domain, LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION))
                .thenReturn(true)
            whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoUrl(domain)).thenReturn(true)

            givenCurrentSite(domain)

            loadUrl("https://duckduckgo.com", isBrowserShowing = true)

            assertCommandNotIssued<Command.ShowDomainHasPermissionMessage>()
        }

    @Test
    fun whenUserVisitsDuckChatUrlWithPermanentLocationPermissionThenMessageIsNotShown() =
        runTest {
            val domain = "https://duck.ai/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5"

            whenever(mockSitePermissionsManager.hasSitePermanentPermission(domain, LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION))
                .thenReturn(true)
            whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

            givenCurrentSite(domain)

            loadUrl("https://duck.ai/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5", isBrowserShowing = true)

            assertCommandNotIssued<Command.ShowDomainHasPermissionMessage>()
        }

    @Test
    fun whenUserVisitsSDDGUrlWithPermanentLocationPermissionThenMessageIsNotShown() =
        runTest {
            val domain = "https://duckduckgo.com/"

            whenever(mockSitePermissionsManager.hasSitePermanentPermission(domain, LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION))
                .thenReturn(true)
            whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

            givenCurrentSite(domain)

            loadUrl("https://duckduckgo.com/", isBrowserShowing = true)

            assertCommandNotIssued<Command.ShowDomainHasPermissionMessage>()
        }

    @Test
    fun whenPrefetchFaviconThenFetchFaviconForCurrentTab() =
        runTest {
            val url = "https://www.example.com/"
            givenCurrentSite(url)
            testee.prefetchFavicon(url)

            verify(mockFaviconManager).tryFetchFaviconForUrl("TAB_ID", url)
        }

    @Test
    fun whenPrefetchFaviconAndFaviconExistsThenUpdateTabFavicon() =
        runTest {
            val url = "https://www.example.com/"
            val file = File("test")
            givenCurrentSite(url)
            whenever(mockFaviconManager.tryFetchFaviconForUrl(any(), any())).thenReturn(file)

            testee.prefetchFavicon(url)

            verify(mockTabRepository).updateTabFavicon("TAB_ID", file.name)
        }

    @Test
    fun whenPrefetchFaviconAndFaviconDoesNotExistThenDoNotCallUpdateTabFavicon() =
        runTest {
            whenever(mockFaviconManager.tryFetchFaviconForUrl(any(), any())).thenReturn(null)

            testee.prefetchFavicon("url")

            verify(mockTabRepository, never()).updateTabFavicon(any(), any())
        }

    @Test
    fun whenIconReceivedThenStoreFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val bitmap: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)

            testee.iconReceived("https://example.com", bitmap)

            verify(mockFaviconManager).storeFavicon("TAB_ID", FaviconSource.ImageFavicon(bitmap, "https://example.com"))
        }

    @Test
    fun whenIconReceivedIfCorrectlySavedThenUpdateTabFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val bitmap: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)
            val file = File("test")
            whenever(mockFaviconManager.storeFavicon(any(), any())).thenReturn(file)

            testee.iconReceived("https://example.com", bitmap)

            verify(mockTabRepository).updateTabFavicon("TAB_ID", file.name)
        }

    @Test
    fun whenIconReceivedIfNotCorrectlySavedThenDoNotUpdateTabFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val bitmap: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)
            whenever(mockFaviconManager.storeFavicon(any(), any())).thenReturn(null)

            testee.iconReceived("https://example.com", bitmap)

            verify(mockTabRepository, never()).updateTabFavicon(any(), any())
        }

    @Test
    fun whenIconReceivedFromPreviousUrlThenDontUpdateTabFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val bitmap: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)
            val file = File("test")
            whenever(mockFaviconManager.storeFavicon(any(), any())).thenReturn(file)

            testee.iconReceived("https://notexample.com", bitmap)

            verify(mockTabRepository, never()).updateTabFavicon("TAB_ID", file.name)
        }

    @Test
    fun whenUrlIconReceivedThenStoreFavicon() =
        runTest {
            givenOneActiveTabSelected()

            testee.iconReceived("https://example.com", "https://example.com/favicon.png")

            verify(mockFaviconManager).storeFavicon("TAB_ID", FaviconSource.UrlFavicon("https://example.com/favicon.png", "https://example.com"))
        }

    @Test
    fun whenUrlIconReceivedIfCorrectlySavedThenUpdateTabFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val file = File("test")
            whenever(mockFaviconManager.storeFavicon(any(), any())).thenReturn(file)

            testee.iconReceived("https://example.com", "https://example.com/favicon.png")

            verify(mockTabRepository).updateTabFavicon("TAB_ID", file.name)
        }

    @Test
    fun whenUrlIconReceivedIfNotCorrectlySavedThenDoNotUpdateTabFavicon() =
        runTest {
            givenOneActiveTabSelected()
            whenever(mockFaviconManager.storeFavicon(any(), any())).thenReturn(null)

            testee.iconReceived("https://example.com", "https://example.com/favicon.png")

            verify(mockTabRepository, never()).updateTabFavicon(any(), any())
        }

    @Test
    fun whenUrlIconReceivedFromPreviousUrlThenDontUpdateTabFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val file = File("test")
            whenever(mockFaviconManager.storeFavicon(any(), any())).thenReturn(file)

            testee.iconReceived("https://notexample.com", "https://example.com/favicon.png")

            verify(mockFaviconManager, never()).storeFavicon(any(), any())
        }

    @Test
    fun whenPrefetchFaviconCalledTwiceForSameDomainThenFaviconFetchedOnce() =
        runTest {
            val url = "https://www.example.com/"
            givenCurrentSite(url)

            testee.prefetchFavicon(url)
            testee.prefetchFavicon(url)

            verify(mockFaviconManager, times(1)).tryFetchFaviconForUrl("TAB_ID", url)
        }

    @Test
    fun whenPrefetchFaviconCalledForDifferentDomainsThenFaviconFetchedForEach() =
        runTest {
            val url1 = "https://www.example.com/"
            val url2 = "https://www.other.com/"
            givenCurrentSite(url1)
            testee.prefetchFavicon(url1)
            givenCurrentSite(url2)
            testee.prefetchFavicon(url2)

            verify(mockFaviconManager).tryFetchFaviconForUrl("TAB_ID", url1)
            verify(mockFaviconManager).tryFetchFaviconForUrl("TAB_ID", url2)
        }

    @Test
    fun whenPrefetchFaviconCalledTwiceForSameDomainAndFixDisabledThenFaviconFetchedTwice() =
        runTest {
            fakeFaviconFetchingFixFeature.self().setRawStoredState(Toggle.State(enable = false))
            val url = "https://www.example.com/"
            givenCurrentSite(url)

            testee.prefetchFavicon(url)
            testee.prefetchFavicon(url)

            verify(mockFaviconManager, times(2)).tryFetchFaviconForUrl(any(), any())
        }

    @Test
    fun whenIconReceivedAndNoExistingFaviconThenStoreFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.RGB_565)
            whenever(mockFaviconManager.loadFromDisk(any(), any())).thenReturn(null)

            testee.iconReceived("https://example.com", bitmap)

            verify(mockFaviconManager).storeFavicon("TAB_ID", FaviconSource.ImageFavicon(bitmap, "https://example.com"))
        }

    @Test
    fun whenIconReceivedAndExistingFaviconHasBetterQualityThenSkipStoreFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val existingBitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.RGB_565)
            val newBitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.RGB_565)
            whenever(mockFaviconManager.loadFromDisk(any(), any())).thenReturn(existingBitmap)

            testee.iconReceived("https://example.com", newBitmap)

            verify(mockFaviconManager, never()).storeFavicon(any(), any())
        }

    @Test
    fun whenIconReceivedAndNewFaviconHasBetterQualityThenStoreFavicon() =
        runTest {
            givenOneActiveTabSelected()
            val existingBitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.RGB_565)
            val newBitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.RGB_565)
            whenever(mockFaviconManager.loadFromDisk(any(), any())).thenReturn(existingBitmap)

            testee.iconReceived("https://example.com", newBitmap)

            verify(mockFaviconManager).storeFavicon("TAB_ID", FaviconSource.ImageFavicon(newBitmap, "https://example.com"))
        }

    @Test
    fun whenIconReceivedAndFixDisabledThenSkipQualityCheckAndStoreFavicon() =
        runTest {
            fakeFaviconFetchingFixFeature.self().setRawStoredState(Toggle.State(enable = false))
            givenOneActiveTabSelected()
            val existingBitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.RGB_565)
            val newBitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.RGB_565)
            whenever(mockFaviconManager.loadFromDisk(any(), any())).thenReturn(existingBitmap)

            testee.iconReceived("https://example.com", newBitmap)

            verify(mockFaviconManager, never()).loadFromDisk(any(), any())
            verify(mockFaviconManager).storeFavicon("TAB_ID", FaviconSource.ImageFavicon(newBitmap, "https://example.com"))
        }

    @Test
    fun whenBookmarkAddedThenPersistFavicon() =
        runTest {
            val url = exampleUrl
            val title = "A title"
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    url = url,
                    parentId = UUID.randomUUID().toString(),
                    lastModified = "timestamp",
                )
            whenever(mockSavedSitesRepository.insertBookmark(title = anyString(), url = anyString())).thenReturn(bookmark)
            loadUrl(url = url, title = title)

            testee.onBookmarkMenuClicked()

            verify(mockFaviconManager).persistCachedFavicon(any(), eq(url))
        }

    @Test
    fun whenBookmarkAddedButUrlIsNullThenDoNotPersistFavicon() =
        runTest {
            loadUrl(null, "A title")

            testee.onBookmarkMenuClicked()

            verify(mockFaviconManager, never()).persistCachedFavicon(any(), any())
        }

    @Test
    fun whenFireproofWebsiteAddedThenPersistFavicon() =
        runTest {
            val url = exampleUrl
            loadUrl(url, isBrowserShowing = true)

            testee.onFireproofWebsiteMenuClicked()

            assertCommandIssued<Command.ShowFireproofWebSiteConfirmation> {
                verify(mockFaviconManager).persistCachedFavicon(any(), eq(this.fireproofWebsiteEntity.domain))
            }
        }

    @Test
    fun whenOnPinPageToHomeSelectedThenAddHomeShortcutCommandIssuedWithFavicon() =
        runTest {
            val url = exampleUrl
            val bitmap: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)
            whenever(mockFaviconManager.loadFromDisk(any(), any())).thenReturn(bitmap)
            loadUrl(url, "A title")

            testee.onPinPageToHomeSelected()

            assertCommandIssued<Command.AddHomeShortcut> {
                assertEquals(bitmap, this.icon)
                assertEquals(url, this.url)
                assertEquals("example.com", this.title)
            }
        }

    @Test
    fun whenOnPinPageToHomeSelectedAndFaviconDoesNotExistThenAddHomeShortcutCommandIssuedWithoutFavicon() =
        runTest {
            val url = exampleUrl
            whenever(mockFaviconManager.loadFromDisk(any(), any())).thenReturn(null)
            loadUrl(url, "A title")

            testee.onPinPageToHomeSelected()

            assertCommandIssued<Command.AddHomeShortcut> {
                assertNull(this.icon)
                assertEquals(url, this.url)
                assertEquals("example.com", this.title)
            }
        }

    @Test
    fun whenUserSubmittedQueryIfGpcIsEnabledAndUrlIsValidThenAddHeaderToUrl() {
        givenCustomHeadersProviderReturnsGpcHeader()
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val command = commandCaptor.lastValue as Navigate
        assertEquals(GPC_HEADER_VALUE, command.headers[GPC_HEADER])
    }

    @Test
    fun whenUserSubmittedQueryIfGpcReturnsNoHeaderThenDoNotAddHeaderToUrl() {
        val url = "foo.com"
        givenCustomHeadersProviderReturnsNoHeaders()
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn(url)

        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val command = commandCaptor.lastValue as Navigate
        assertTrue(command.headers.isEmpty())
    }

    @Test
    fun whenOnDesktopSiteModeToggledIfGpcReturnsHeaderThenAddHeaderToUrl() {
        givenCustomHeadersProviderReturnsGpcHeader()
        loadUrl("http://m.example.com")
        setDesktopBrowsingMode(false)
        testee.onChangeBrowserModeClicked()
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val command = commandCaptor.lastValue as Navigate
        assertEquals(GPC_HEADER_VALUE, command.headers[GPC_HEADER])
    }

    @Test
    fun whenExternalAppLinkClickedIfGpcReturnsHeaderThenAddHeaderToUrl() {
        givenCustomHeadersProviderReturnsGpcHeader()
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        val intentType = SpecialUrlDetector.UrlType.NonHttpAppLink("query", mock(), "fallback")

        testee.nonHttpAppLinkClicked(intentType)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val command = commandCaptor.lastValue as Command.HandleNonHttpAppLink
        assertEquals(GPC_HEADER_VALUE, command.headers[GPC_HEADER])
    }

    @Test
    fun whenExternalAppLinkClickedIfGpcReturnsNoHeaderThenDoNotAddHeaderToUrl() {
        givenCustomHeadersProviderReturnsNoHeaders()
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        val intentType = SpecialUrlDetector.UrlType.NonHttpAppLink("query", mock(), null)

        testee.nonHttpAppLinkClicked(intentType)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val command = commandCaptor.lastValue as Command.HandleNonHttpAppLink
        assertTrue(command.headers.isEmpty())
    }

    @Test
    fun whenUserSubmittedQueryIfAndroidFeaturesReturnsHeaderThenAddHeaderToUrl() {
        givenCustomHeadersProviderReturnsAndroidFeaturesHeader()
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val command = commandCaptor.lastValue as Navigate
        assertEquals("TEST_VALUE", command.headers[X_DUCKDUCKGO_ANDROID_HEADER])
    }

    @Test
    fun whenUserSubmittedQueryInRegularModeThenHeadersRequestedForRegularMode() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo")

        assertEquals(BrowserMode.REGULAR, fakeCustomHeadersPlugin.lastBrowserMode)
    }

    @Test
    fun whenUserSubmittedQueryInFireModeThenHeadersRequestedForFireMode() = runTest {
        browserMode = BrowserMode.FIRE
        resetChannels()
        initialiseViewModel()
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo")

        assertEquals(BrowserMode.FIRE, fakeCustomHeadersPlugin.lastBrowserMode)
    }

    @Test
    fun whenUserSubmittedQueryIfAndroidFeaturesReturnsNoHeaderThenDoNotAddHeaderToUrl() {
        givenCustomHeadersProviderReturnsNoHeaders()
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val command = commandCaptor.lastValue as Navigate
        assertTrue(command.headers.isEmpty())
    }

    @Test
    fun whenFirePulsingAnimationStartsThenItStopsAfterMoreThanOneHour() =
        runTest {
            givenFireButtonPulsing()
            val observer = ValueCaptorObserver<BrowserViewState>(false)
            testee.browserViewState.observeForever(observer)

            testee.onViewVisible()

            advanceTimeBy(4_600_000)
            verify(mockDismissedCtaDao).insert(DismissedCta(CtaId.DAX_FIRE_BUTTON))
            verify(mockDismissedCtaDao).insert(DismissedCta(CtaId.DAX_FIRE_BUTTON_PULSE))
        }

    @Test
    fun whenRedirectTriggeredByGpcThenGpcRedirectEventSent() {
        testee.redirectTriggeredByGpc()
        verify(mockNavigationAwareLoginDetector).onEvent(NavigationEvent.GpcRedirect)
    }

    @Test
    fun whenProgressIs100ThenRefreshUserAgentCommandSent() {
        loadUrl("http://duckduckgo.com")
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        assertCommandIssued<Command.RefreshUserAgent>()
    }

    @Test
    fun whenRequestFileDownloadAndUrlIsBlobAndBlobDownloadWebViewFeatureIsNotEnabledThenConvertBlobToDataUriCommandSent() {
        val blobUrl = "blob:https://example.com/283nasdho23jkasdAjd"
        val mime = "application/plain"
        val enabled = false

        testee.requestFileDownload(
            webView = mockWebView,
            url = blobUrl,
            contentDisposition = null,
            mimeType = mime,
            requestUserConfirmation = true,
            isBlobDownloadWebViewFeatureEnabled = enabled,
        )

        assertCommandIssued<Command.ConvertBlobToDataUri> {
            assertEquals(blobUrl, url)
            assertEquals(mime, mimeType)
        }
    }

    @Test
    fun whenRequestFileDownloadAndUrlIsBlobAndBlobDownloadWebViewFeatureIsEnabledThenConvertBlobToDataUriCommandNotSent() {
        val blobUrl = "blob:https://example.com/283nasdho23jkasdAjd"
        val mime = "application/plain"
        val enabled = true

        testee.requestFileDownload(
            webView = mockWebView,
            url = blobUrl,
            contentDisposition = null,
            mimeType = mime,
            requestUserConfirmation = true,
            isBlobDownloadWebViewFeatureEnabled = enabled,
        )

        assertCommandNotIssued<Command.ConvertBlobToDataUri>()
    }

    @Test
    fun whenRequestFileDownloadAndUrlIsNotBlobThenRequestFileDownloadCommandSent() {
        val normalUrl = "https://example.com/283nasdho23jkasdAjd"
        val mime = "application/plain"

        testee.requestFileDownload(
            webView = mockWebView,
            url = normalUrl,
            contentDisposition = null,
            mimeType = mime,
            requestUserConfirmation = true,
            isBlobDownloadWebViewFeatureEnabled = false,
        )

        assertCommandIssued<Command.RequestFileDownload> {
            assertEquals(normalUrl, url)
            assertEquals(mime, mimeType)
            assertNull(contentDisposition)
            assertTrue(requestUserConfirmation)
        }
    }

    @Test
    fun whenChildrenTabClosedIfViewModelIsParentThenChildTabClosedCommandSent() =
        runTest {
            givenOneActiveTabSelected()

            childClosedTabsSharedFlow.emit("TAB_ID")

            assertCommandIssued<Command.ChildTabClosed>()
        }

    @Test
    fun whenChildrenTabClosedIfViewModelIsNotParentThenChildTabClosedCommandNotSent() =
        runTest {
            givenOneActiveTabSelected()

            childClosedTabsSharedFlow.emit("other_tab")

            assertCommandNotIssued<Command.ChildTabClosed>()
        }

    @Test
    fun whenConsumeAliasAndCopyToClipboardThenCopyAliasToClipboardCommandSent() {
        whenever(mockEmailManager.getAlias()).thenReturn("alias")

        testee.consumeAliasAndCopyToClipboard()

        assertCommandIssued<Command.CopyAliasToClipboard>()
    }

    @Test
    fun whenConsumeAliasAndCopyToClipboardThenSetNewLastUsedDateCalled() {
        whenever(mockEmailManager.getAlias()).thenReturn("alias")

        testee.consumeAliasAndCopyToClipboard()

        verify(mockEmailManager).setNewLastUsedDate()
    }

    @Test
    fun whenConsumeAliasAndCopyToClipboardThenPixelSent() {
        whenever(mockEmailManager.getAlias()).thenReturn("alias")
        whenever(mockEmailManager.getCohort()).thenReturn("cohort")
        whenever(mockEmailManager.getLastUsedDate()).thenReturn("2021-01-01")

        testee.consumeAliasAndCopyToClipboard()

        verify(mockPixel).enqueueFire(
            AppPixelName.EMAIL_COPIED_TO_CLIPBOARD,
            mapOf(PixelParameter.COHORT to "cohort", PixelParameter.LAST_USED_DAY to "2021-01-01"),
        )
    }

    @Test
    fun whenEmailIsSignedOutThenIsEmailSignedInReturnsFalse() =
        runTest {
            emailStateFlow.emit(false)

            assertFalse(browserViewState().isEmailSignedIn)
        }

    @Test
    fun whenEmailIsSignedInThenIsEmailSignedInReturnsTrue() =
        runTest {
            emailStateFlow.emit(true)

            assertTrue(browserViewState().isEmailSignedIn)
        }

    @Test
    fun whenEmailSignOutEventThenEmailSignEventCommandSent() =
        runTest {
            emailStateFlow.emit(true)
            emailStateFlow.emit(false)

            assertCommandIssuedTimes<Command.EmailSignEvent>(2)
        }

    @Test
    fun whenEmailIsSignedInThenEmailSignEventCommandSent() =
        runTest {
            emailStateFlow.emit(true)

            assertCommandIssued<Command.EmailSignEvent>()
        }

    @Test
    fun whenConsumeAliasThenInjectAddressCommandSent() {
        whenever(mockEmailManager.getAlias()).thenReturn("alias")

        testee.usePrivateDuckAddress("", "alias")

        assertCommandIssued<Command.InjectEmailAddress> {
            assertEquals("alias", this.duckAddress)
        }
    }

    @Test
    fun whenUseAddressThenInjectAddressCommandSent() {
        whenever(mockEmailManager.getEmailAddress()).thenReturn("address")

        testee.usePersonalDuckAddress("", "address")

        assertCommandIssued<Command.InjectEmailAddress> {
            assertEquals("address", this.duckAddress)
        }
    }

    @Test
    fun whenShowEmailTooltipIfAddressExistsThenShowEmailTooltipCommandSent() {
        whenever(mockEmailManager.getEmailAddress()).thenReturn("address")

        testee.showEmailProtectionChooseEmailPrompt()

        assertCommandIssued<Command.ShowEmailProtectionChooseEmailPrompt> {
            assertEquals("address", this.address)
        }
    }

    @Test
    fun whenShowEmailTooltipIfAddressDoesNotExistThenCommandNotSent() {
        whenever(mockEmailManager.getEmailAddress()).thenReturn(null)

        testee.showEmailProtectionChooseEmailPrompt()

        assertCommandNotIssued<Command.ShowEmailProtectionChooseEmailPrompt>()
    }

    @Test
    fun whenHandleAppLinkCalledAndShowAppLinksPromptIsTrueThenShowAppLinkPromptAndUserQueryStateSetToFalse() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(true), eq(null), eq(false), eq(true), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.ShowAppLinkPrompt>()
        verify(mockAppLinksHandler).setUserQueryState(false)
    }

    @Test
    fun whenHandleAppLinkCalledAndShowAppLinksPromptIsFalseThenOpenAppLink() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(true), eq(null), eq(false), eq(true), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink>()
        verify(mockAppLinksHandler).setUserQueryState(false)
    }

    @Test
    fun whenAppLinkClickedInCustomTabAndTrustedCallerThenOpenAppLinkDirectlyEvenWhenPromptEnabled() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        whenever(mockAppLinksHandler.isTrustedCaller(eq(urlType), eq("com.example.app"))).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        verify(mockAppLinksHandler).handleAppLink(any(), eq(urlType), any(), any(), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenAppLinkClickedInCustomTabAndNotTrustedCallerAndPromptEnabledThenShowAppLinkPrompt() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        whenever(mockAppLinksHandler.isTrustedCaller(eq(urlType), eq("com.example.app"))).thenReturn(false)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        verify(mockAppLinksHandler).handleAppLink(any(), eq(urlType), any(), any(), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenAppLinkClickedInCustomTabWithNoSessionButMatchingReferrerThenOpenDirectlyWithoutPrompt() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        whenever(mockAppLinksHandler.isTrustedCaller(eq(urlType), eq("com.example.app"))).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        verify(mockAppLinksHandler).handleAppLink(any(), eq(urlType), any(), anyOrNull(), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenAppLinkClickedInCustomTabWithNoSessionAndNoReferrerThenHonorPromptSetting() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        whenever(mockAppLinksHandler.isTrustedCaller(eq(urlType), anyOrNull())).thenReturn(false)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = null)
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        verify(mockAppLinksHandler).handleAppLink(any(), eq(urlType), any(), anyOrNull(), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenCustomTabHasNoSessionAndAppLinkResolvesToDifferentAppThanReferrerThenAppLinkNotOpenedWithoutGesture() {
        delegateAppLinksHandlerToRealImplementation()
        val appLink = appLinkResolvingTo("com.example.other")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.origin")

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = false)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenCustomTabHasNoSessionAndAppLinkResolvesToReferrerAppWithoutGestureThenAppLinkNotOpened() {
        delegateAppLinksHandlerToRealImplementation()
        val appLink = appLinkResolvingTo("com.example.origin")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.origin")

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = false)

        assertCommandNotIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenNeverSettingAndTrustedCallerFlagsOnAndNoSessionAndAppLinkResolvesToReferrerAppWithoutGestureThenAppLinkNotOpened() {
        delegateAppLinksHandlerToRealImplementation(appLinksEnabled = false)
        setAppLinksSettingNever()
        setTrustedCallerFlags(enabled = true)
        val appLink = appLinkResolvingTo("com.example.origin")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.origin")

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = false)

        assertCommandNotIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenCustomTabHasNoSessionAndGesturedAppLinkResolvesToReferrerAppInAskModeThenAppLinkOpenedWithoutPrompt() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        val appLink = appLinkResolvingTo("com.example.origin")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.origin")

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenCustomTabHasSessionAndGesturedAppLinkResolvesToClientAppInAskModeThenAppLinkOpenedWithoutPrompt() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        val appLink = appLinkResolvingTo("com.example.origin")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.origin", referrerPackage = null)

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenNeverSettingAndTrustedCallerFlagsOnAndNoSessionAndGesturedAppLinkResolvesToReferrerAppThenAppLinkOpened() {
        delegateAppLinksHandlerToRealImplementation(appLinksEnabled = false)
        setAppLinksSettingNever()
        setTrustedCallerFlags(enabled = true)
        val appLink = appLinkResolvingTo("com.example.origin")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.origin")

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenNeverSettingAndTrustedCallerFlagsOffAndNoSessionAndGesturedAppLinkResolvesToReferrerAppThenAppLinkNotOpened() {
        delegateAppLinksHandlerToRealImplementation(appLinksEnabled = false)
        setAppLinksSettingNever()
        setTrustedCallerFlags(enabled = false)
        val appLink = appLinkResolvingTo("com.example.origin")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.origin")

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = true)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenCustomTabHasSessionAndAppLinkResolvesToClientAppThenAppLinkOpenedWithoutGesture() {
        delegateAppLinksHandlerToRealImplementation()
        val appLink = appLinkResolvingTo("com.example.origin")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.origin", referrerPackage = null)

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = false)

        assertCommandIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenCustomTabHasSessionAndAppLinkResolvesToDifferentAppThanClientThenAppLinkNotOpenedWithoutGesture() {
        delegateAppLinksHandlerToRealImplementation()
        val appLink = appLinkResolvingTo("com.example.other")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.origin", referrerPackage = null)

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = false)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenCustomTabAndAskSettingAndGesturedAppLinkResolvesToDifferentAppThanClientThenPromptShownAndAppNotOpened() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        val appLink = appLinkResolvingTo("com.google.android.youtube")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.origin", referrerPackage = null)

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.ShowAppLinkPrompt>()
        assertCommandNotIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenCustomTabAndNeverSettingAndGesturedAppLinkResolvesToDifferentAppThanClientThenAppLinkNotOpenedAndNoPrompt() {
        delegateAppLinksHandlerToRealImplementation(appLinksEnabled = false)
        setAppLinksSettingNever()
        val appLink = appLinkResolvingTo("com.google.android.youtube")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.origin", referrerPackage = null)

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = true)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenCustomTabAndAlwaysSettingAndGesturedAppLinkResolvesToDifferentAppThanClientThenAppLinkOpened() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        val appLink = appLinkResolvingTo("com.google.android.youtube")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.origin", referrerPackage = null)

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenCustomTabAndAskSettingAndAppLinkResolvesToDifferentAppThanClientWithoutGestureThenAppLinkNotOpenedAndNoPrompt() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        val appLink = appLinkResolvingTo("com.google.android.youtube")
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.origin", referrerPackage = null)

        testee.handleAppLink(appLink, isForMainFrame = true, hasGesture = false)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    private fun setPlainTabLaunchedBy(pkg: String, flagEnabled: Boolean = true) {
        fakeAppLinkFeature.plainTabTrustedCaller().setRawStoredState(State(enable = flagEnabled))
        testee.setIsCustomTab(isCustomTab = false)
        testee.setLaunchingAppPackage(pkg)
    }

    private fun packagelessNonHttp() =
        SpecialUrlDetector.UrlType.NonHttpAppLink("example://callback", Intent(Intent.ACTION_VIEW, Uri.parse("example://callback")), exampleUrl)

    private fun nonHttpTo(pkg: String) =
        SpecialUrlDetector.UrlType.NonHttpAppLink("example://callback", Intent().setPackage(pkg), exampleUrl)

    @Test
    fun whenPlainTabAndAskAndGesturedAppLinkTargetsReferrerThenOpenedWithoutPrompt() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndAlwaysAndGesturedAppLinkTargetsReferrerThenOpenedWithoutPrompt() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndNeverAndGesturedAppLinkTargetsReferrerThenOpenedWithoutPrompt() {
        delegateAppLinksHandlerToRealImplementation(appLinksEnabled = false)
        setAppLinksSettingNever()
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndAskAndGesturedNonHttpTargetsReferrerThenTrustedPackageSetWithoutFallbackOnly() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = true))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertTrue(showConfirmation)
            assertEquals("com.example.origin", trustedCallerPackage)
            assertFalse(trustedCallerOnly)
        }
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenPlainTabAndAlwaysAndGesturedNonHttpTargetsReferrerThenTrustedPackageSetWithoutConfirmation() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = true))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertFalse(showConfirmation)
            assertEquals("com.example.origin", trustedCallerPackage)
            assertFalse(trustedCallerOnly)
        }
    }

    @Test
    fun whenPlainTabAndNeverAndGesturedNonHttpTargetsReferrerThenLaunchedTrustedCallerOnly() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = true))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertFalse(showConfirmation)
            assertEquals("com.example.origin", trustedCallerPackage)
            assertTrue(trustedCallerOnly)
        }
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenPlainTabAndAskAndNonHttpTargetsReferrerWithoutGestureThenTrustedPackageSet() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = false))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertEquals("com.example.origin", trustedCallerPackage)
            assertFalse(trustedCallerOnly)
        }
    }

    @Test
    fun whenPlainTabAndAlwaysAndNonHttpTargetsReferrerWithoutGestureThenTrustedPackageSetWithoutConfirmation() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = false))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertFalse(showConfirmation)
            assertEquals("com.example.origin", trustedCallerPackage)
        }
    }

    @Test
    fun whenPlainTabAndNeverAndNonHttpTargetsReferrerWithoutGestureThenLaunchedTrustedCallerOnly() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = false))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertEquals("com.example.origin", trustedCallerPackage)
            assertTrue(trustedCallerOnly)
        }
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenPlainTabAndAskAndAppLinkTargetsDifferentAppThanReferrerThenPromptShown() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.google.android.youtube"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.ShowAppLinkPrompt>()
        assertCommandNotIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenPlainTabAndNeverAndAppLinkTargetsDifferentAppThanReferrerThenNotOpened() {
        delegateAppLinksHandlerToRealImplementation(appLinksEnabled = false)
        setAppLinksSettingNever()
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.google.android.youtube"), isForMainFrame = true, hasGesture = true)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndAskAndGesturedPackagelessNonHttpThenTrustedPackageSetToLaunchingApp() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(packagelessNonHttp(), hasGesture = true))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertTrue(showConfirmation)
            assertEquals("com.example.origin", trustedCallerPackage)
            assertFalse(trustedCallerOnly)
        }
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenPlainTabAndNeverAndGesturedPackagelessNonHttpThenLaunchedTrustedCallerOnly() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(packagelessNonHttp(), hasGesture = true))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertFalse(showConfirmation)
            assertEquals("com.example.origin", trustedCallerPackage)
            assertTrue(trustedCallerOnly)
        }
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenPlainTabAndAskAndPackagelessNonHttpWithoutGestureThenTrustedPackageSetToLaunchingApp() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(packagelessNonHttp(), hasGesture = false))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertEquals("com.example.origin", trustedCallerPackage)
        }
    }

    @Test
    fun whenPlainTabAndNeverAndPackagelessNonHttpWithoutGestureThenLaunchedTrustedCallerOnly() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        assertTrue(testee.handleNonHttpAppLink(packagelessNonHttp(), hasGesture = false))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertEquals("com.example.origin", trustedCallerPackage)
            assertTrue(trustedCallerOnly)
        }
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenPlainTabFlagOffAndGesturedPackagelessNonHttpThenNoTrustedPackage() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin", flagEnabled = false)

        assertTrue(testee.handleNonHttpAppLink(packagelessNonHttp(), hasGesture = true))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertTrue(showConfirmation)
            assertEquals(null, trustedCallerPackage)
        }
    }

    @Test
    fun whenPlainTabAndAskAndAppLinkTargetsReferrerWithoutGestureThenOpenedWithoutPrompt() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = false)

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndAppLinkTargetsReferrerWithoutGestureFromSameSiteThenLoadedInTab() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        val handled = testee.handleAppLink(
            appLinkResolvingTo("com.example.origin"),
            isForMainFrame = true,
            hasGesture = false,
            sourceUrl = "http://www.example.com/client/mobile?payload=abc",
        )

        assertFalse(handled)
        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndAppLinkTargetsReferrerWithGestureFromSameSiteThenOpenedWithoutPrompt() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(
            appLinkResolvingTo("com.example.origin"),
            isForMainFrame = true,
            hasGesture = true,
            sourceUrl = "http://www.example.com/client/mobile?payload=abc",
        )

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndAppLinkTargetsReferrerWithoutGestureFromOtherSiteThenOpenedWithoutPrompt() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(
            appLinkResolvingTo("com.example.origin"),
            isForMainFrame = true,
            hasGesture = false,
            sourceUrl = "https://login.idp.test/authorize?client_id=origin",
        )

        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndNeverAndAppLinkTargetsReferrerWithoutGestureThenOpened() {
        delegateAppLinksHandlerToRealImplementation(appLinksEnabled = false)
        setAppLinksSettingNever()
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = false)

        assertCommandIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenPlainTabAndAskAndAppLinkTargetsOtherAppWithoutGestureThenNotLaunched() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.google.android.youtube"), isForMainFrame = true, hasGesture = false)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabFlagOffAndAskAndAppLinkTargetsReferrerWithoutGestureThenNotLaunched() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin", flagEnabled = false)

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = false)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabAndTrustedAppLinkOpensThenTabClosedOnLaunch() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink> { assertTrue(leaveTabOnLaunch) }
    }

    @Test
    fun whenPlainTabFlagOffAndAppLinkOpensThenTabNotClosedOnLaunch() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin", flagEnabled = false)

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink> { assertFalse(leaveTabOnLaunch) }
    }

    @Test
    fun whenPlainTabAndAppLinkTargetsOtherAppThenTabNotClosedOnLaunch() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleAppLink(appLinkResolvingTo("com.google.android.youtube"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.OpenAppLink> { assertFalse(leaveTabOnLaunch) }
    }

    @Test
    fun whenPlainTabAndTrustedNonHttpThenTabClosedOnTrustedCallerLaunch() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = true)

        assertCommandIssued<Command.HandleNonHttpAppLink> { assertTrue(leaveTabOnTrustedCallerLaunch) }
    }

    @Test
    fun whenPlainTabAndTrustedNonHttpUnderNeverThenTabClosedOnTrustedCallerLaunch() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin")

        testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = true)

        assertCommandIssued<Command.HandleNonHttpAppLink> { assertTrue(leaveTabOnTrustedCallerLaunch) }
    }

    @Test
    fun whenPlainTabFlagOffAndNonHttpThenTabNotClosedOnLaunch() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin", flagEnabled = false)

        testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = true)

        assertCommandIssued<Command.HandleNonHttpAppLink> { assertFalse(leaveTabOnTrustedCallerLaunch) }
    }

    @Test
    fun whenPlainTabReferrerTrustAlreadyUsedForHandoffThenSecondHandoffFollowsSetting() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin")
        val firstLink = appLinkResolvingTo("com.example.origin")
        // A different domain avoids the same-domain loop suppression, which would hide the prompt regardless of trust.
        val secondLink = SpecialUrlDetector.UrlType.AppLink(
            uriString = "https://other.example.org",
            appIntent = Intent().setPackage("com.example.origin"),
        )

        testee.handleAppLink(firstLink, isForMainFrame = true, hasGesture = true)
        testee.handleAppLink(secondLink, isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenPlainTabReferrerTrustClearedByUserTypedNavigationThenAppLinkToReferrerFollowsSetting() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        whenever(mockOmnibarConverter.convertQueryToUrl("example.com", null)).thenReturn("example.com")
        setPlainTabLaunchedBy("com.example.origin")

        testee.onUserSubmittedQuery("example.com")
        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.ShowAppLinkPrompt>()
        assertCommandNotIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenCustomTabAndAskAndGesturedAppLinkTargetsDifferentAppThanClientThenPromptStillShownDespiteLaunchingPackage() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        fakeAppLinkFeature.plainTabTrustedCaller().setRawStoredState(State(enable = true))
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.origin", referrerPackage = null)
        testee.setLaunchingAppPackage("com.google.android.youtube")

        testee.handleAppLink(appLinkResolvingTo("com.google.android.youtube"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.ShowAppLinkPrompt>()
        assertCommandNotIssued<Command.OpenAppLink>()
    }

    private fun setAppLinksSettingNever() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
    }

    private fun setTrustedCallerFlags(enabled: Boolean) {
        val state = State(enable = enabled)
        fakeCustomTabsFeature.handleTrustedCallersNonHttpLinks().setRawStoredState(state)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(state)
    }

    private fun appLinkResolvingTo(packageName: String) =
        SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl, appIntent = Intent().setPackage(packageName))

    private fun delegateAppLinksHandlerToRealImplementation(appLinksEnabled: Boolean = true) {
        val appLinksFeature = FakeFeatureToggleFactory.create(AndroidBrowserConfigFeature::class.java)
        appLinksFeature.customTabEndlessLoopFix().setRawStoredState(State(enable = true))
        val real = DuckDuckGoAppLinksHandler(appLinksFeature, FakeFeatureToggleFactory.create(AppLinkFeature::class.java), mock())
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(appLinksEnabled)
        whenever(mockAppLinksHandler.isTrustedCaller(any(), anyOrNull())).thenAnswer {
            real.isTrustedCaller(it.arguments[0] as SpecialUrlDetector.UrlType.AppLink, it.arguments[1] as String?)
        }
        whenever(mockAppLinksHandler.handleAppLink(any(), any(), any(), anyOrNull(), any(), any(), any(), anyOrNull(), any())).thenAnswer {
            @Suppress("UNCHECKED_CAST")
            real.handleAppLink(
                it.arguments[0] as Boolean,
                it.arguments[1] as SpecialUrlDetector.UrlType.AppLink,
                it.arguments[2] as Boolean,
                it.arguments[3] as String?,
                it.arguments[4] as Boolean,
                it.arguments[5] as Boolean,
                it.arguments[6] as Boolean,
                it.arguments[7] as String?,
                it.arguments[8] as () -> Unit,
            )
        }
    }

    @Test
    fun whenPlainTabAndAskSettingAndGesturedAppLinkResolvesToOriginAppAndFlagOffThenPromptShown() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin", flagEnabled = false)

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.ShowAppLinkPrompt>()
        assertCommandNotIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenPlainTabAndAskSettingAndGesturedAppLinkResolvesToOriginAppAndNoReferrerThenPromptShown() {
        delegateAppLinksHandlerToRealImplementation()
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        fakeAppLinkFeature.plainTabTrustedCaller().setRawStoredState(State(enable = true))
        testee.setIsCustomTab(isCustomTab = false)

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandIssued<Command.ShowAppLinkPrompt>()
        assertCommandNotIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenPlainTabAndNeverSettingAndGesturedAppLinkResolvesToOriginAppAndFlagOffThenNotOpened() {
        delegateAppLinksHandlerToRealImplementation(appLinksEnabled = false)
        setAppLinksSettingNever()
        setPlainTabLaunchedBy("com.example.origin", flagEnabled = false)

        testee.handleAppLink(appLinkResolvingTo("com.example.origin"), isForMainFrame = true, hasGesture = true)

        assertCommandNotIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenHandleAppLinkCalledInCustomTabThenVerifiedClientPackageForwardedToHandlerNotReferrer() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = false)
        // The launch carve-out must receive only the verified (session) package, never the referrer fallback.
        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(false), eq(null), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
    }

    @Test
    fun whenAppLinkClickedInCustomTabAndTrustedCallerThenOpenAppLinkRequestsFinishOnLaunch() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(mockAppLinksHandler.isTrustedCaller(eq(urlType), eq("com.example.app"))).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        verify(mockAppLinksHandler).handleAppLink(any(), eq(urlType), any(), any(), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink> {
            assertTrue(leaveTabOnLaunch)
        }
    }

    @Test
    fun whenAppLinkClickedInCustomTabAndAlwaysTriggerDomainThenOpenAppLinkDoesNotRequestFinish() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(mockAppLinksHandler.isTrustedCaller(eq(urlType), eq("com.example.app"))).thenReturn(false)
        whenever(mockAppLinksHandler.isAlwaysTriggerDomain(eq(urlType))).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        verify(mockAppLinksHandler).handleAppLink(any(), eq(urlType), any(), any(), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink> {
            assertFalse(leaveTabOnLaunch)
        }
    }

    @Test
    fun whenAppLinkClickedInCustomTabAndAlwaysTriggerDomainThenOpenAppLinkDirectlyEvenWhenPromptEnabled() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        whenever(mockAppLinksHandler.isTrustedCaller(eq(urlType), eq("com.example.app"))).thenReturn(false)
        whenever(mockAppLinksHandler.isAlwaysTriggerDomain(eq(urlType))).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        verify(mockAppLinksHandler).handleAppLink(any(), eq(urlType), any(), any(), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenAppLinkClickedInCustomTabAndNotTrustedCallerAndPromptDisabledThenOpenAppLink() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        whenever(mockAppLinksHandler.isTrustedCaller(eq(urlType), eq("com.example.app"))).thenReturn(false)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)
        verify(mockAppLinksHandler).handleAppLink(any(), eq(urlType), any(), any(), any(), any(), any(), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenHandleAppLinkCalledThenGestureIsForwardedToHandler() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = false)
        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(false), eq(null), eq(false), eq(true), any(), anyOrNull(), appLinkCaptor.capture())
    }

    @Test
    fun whenHandleAppLinkCalledInCustomTabThenClientPackageIsForwardedToHandler() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = false)
        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(false), eq("com.example.app"), eq(false), eq(true), any(), anyOrNull(), appLinkCaptor.capture())
    }

    @Test
    fun whenHandleAppLinkCalledOutsideCustomTabThenNullClientPackageIsForwardedToHandler() {
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        testee.setIsCustomTab(isCustomTab = false)
        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = false)
        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(false), eq(null), eq(false), eq(true), any(), anyOrNull(), appLinkCaptor.capture())
    }

    @Test
    fun whenHandleAppLinkCalledInCustomTabWithNeverAndOverrideEnabledThenHandlerMayOverrideForTrustedCaller() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = true))
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(mockAppLinksHandler.isTrustedCaller(urlType, "com.example.app")).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")

        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)

        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(true), eq("com.example.app"), eq(false), any(), eq(true), anyOrNull(), any())
    }

    @Test
    fun whenHandleAppLinkCalledInCustomTabWithNeverAndLinkNotBackToCallerThenHandlerMayNotOverride() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = true))
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(mockAppLinksHandler.isTrustedCaller(urlType, "com.example.app")).thenReturn(false)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")

        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)

        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(true), eq("com.example.app"), eq(false), any(), eq(false), anyOrNull(), any())
    }

    @Test
    fun whenHandleAppLinkCalledInCustomTabWithNeverAndOverrideDisabledThenHandlerMayNotOverride() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = false))
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")

        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)

        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(true), eq("com.example.app"), eq(false), any(), eq(false), anyOrNull(), any())
    }

    @Test
    fun whenHandleAppLinkCalledOutsideCustomTabWithNeverThenHandlerMayNotOverride() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = true))
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        testee.setIsCustomTab(isCustomTab = false)

        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)

        verify(mockAppLinksHandler).handleAppLink(eq(true), eq(urlType), eq(true), eq(null), eq(false), any(), eq(false), anyOrNull(), any())
    }

    @Test
    fun whenHandleAppLinkCalledWithNeverAndOnlyReferrerThenHandlerMayOverrideButGetsOnlyVerifiedPackage() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = true))
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(mockAppLinksHandler.isTrustedCaller(urlType, "com.example.app")).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.app")

        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = true)

        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(true), eq(null), eq(false), any(), eq(true), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink>()
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenTrustedCallerAppLinkWithoutGestureUnderNeverIsLaunchedThenOpenAppLinkWithoutPrompt() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = true))
        val urlType = SpecialUrlDetector.UrlType.AppLink(uriString = exampleUrl)
        whenever(mockAppLinksHandler.isTrustedCaller(urlType, "com.example.app")).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")

        testee.handleAppLink(urlType, isForMainFrame = true, hasGesture = false)

        verify(
            mockAppLinksHandler,
        ).handleAppLink(eq(true), eq(urlType), eq(false), eq("com.example.app"), eq(false), any(), eq(true), anyOrNull(), appLinkCaptor.capture())
        appLinkCaptor.lastValue.invoke()
        assertCommandIssued<Command.OpenAppLink> { assertTrue(leaveTabOnLaunch) }
        assertCommandNotIssued<Command.ShowAppLinkPrompt>()
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledAndAskEveryTimeThenShowConfirmation() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("market://details?id=com.example", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertTrue(this.showConfirmation)
        }
    }

    @Test
    fun whenPlainTabAndAskSettingAndNonHttpLinkTargetsOriginAppAndFlagOffThenConfirmationShown() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        setPlainTabLaunchedBy("com.example.origin", flagEnabled = false)

        assertTrue(testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = true))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertTrue(showConfirmation)
            assertEquals(null, trustedCallerPackage)
        }
    }

    @Test
    fun whenPlainTabAndNeverSettingAndNonHttpLinkTargetsOriginAppAndFlagOffThenFallbackNavigated() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        setPlainTabLaunchedBy("com.example.origin", flagEnabled = false)

        assertTrue(testee.handleNonHttpAppLink(nonHttpTo("com.example.origin"), hasGesture = true))

        assertCommandNotIssued<Command.HandleNonHttpAppLink>()
        assertCommandIssued<NavigationCommand.Navigate> { assertEquals(exampleUrl, url) }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledAndAlwaysThenLaunchDirectly() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("market://details?id=com.example", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertFalse(this.showConfirmation)
        }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledAndNeverThenNavigateToFallbackUrl() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("market://details?id=com.example", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandNotIssued<Command.HandleNonHttpAppLink>()
        assertCommandIssued<NavigationCommand.Navigate> {
            assertEquals(exampleUrl, this.url)
        }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledAndNeverAndNoFallbackThenDoNothing() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("market://details?id=com.example", Intent(), null)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandNotIssued<Command.HandleNonHttpAppLink>()
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledInCustomTabWithNeverAndTrustedCallerOverrideThenHandleTrustedCallerOnly() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = true))
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)

        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertTrue(trustedCallerOnly)
            assertFalse(showConfirmation)
            assertEquals("com.example.app", trustedCallerPackage)
            assertTrue(leaveTabOnTrustedCallerLaunch)
        }
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledWithNeverAndOnlyReferrerThenReferrerHandledAsTrustedCallerOnly() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = true))
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)

        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertFalse(showConfirmation)
            assertEquals("com.example.app", trustedCallerPackage)
            assertTrue(trustedCallerOnly)
        }
        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledWithNeverAndNonHttpTrustedCallersDisabledThenNavigateToFallback() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = true))
        fakeCustomTabsFeature.handleTrustedCallersNonHttpLinks().setRawStoredState(State(enable = false))
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)

        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))

        assertCommandNotIssued<Command.HandleNonHttpAppLink>()
        assertCommandIssued<NavigationCommand.Navigate> { assertEquals(exampleUrl, url) }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledWithNeverAndOverrideDisabledThenNavigateToFallback() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(false)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = false))
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)

        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))

        assertCommandNotIssued<Command.HandleNonHttpAppLink>()
        assertCommandIssued<NavigationCommand.Navigate> { assertEquals(exampleUrl, url) }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledWithAskAndOverrideDisabledThenTrustedCallerStillSkipsPrompt() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        fakeCustomTabsFeature.handleTrustedCallersWhenAppLinksDisabled().setRawStoredState(State(enable = false))
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)

        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))

        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertFalse(trustedCallerOnly)
            assertEquals("com.example.app", trustedCallerPackage)
        }
    }

    @Test
    fun whenTrustedCallerLaunchUnavailableWithFallbackUrlThenNavigateToFallback() {
        testee.onTrustedCallerLaunchUnavailable(exampleUrl)

        assertCommandIssued<NavigationCommand.Navigate> { assertEquals(exampleUrl, url) }
    }

    @Test
    fun whenTrustedCallerLaunchUnavailableWithoutFallbackUrlThenDoNothing() {
        testee.onTrustedCallerLaunchUnavailable(null)

        assertCommandNotIssued<NavigationCommand.Navigate>()
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledWithUnpermittedIntentThenDoNotHandleNonHttpAppLink() {
        whenever(nonHttpAppLinkChecker.isPermitted(any())).thenReturn(false)
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("market://details?id=com.example", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandNotIssued<Command.HandleNonHttpAppLink>()
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledInCustomTabThenTrustedCallerPackageForwarded() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertEquals("com.example.app", this.trustedCallerPackage)
        }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledInCustomTabWithNoSessionThenReferrerForwardedAsTrustedCaller() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertEquals("com.example.app", this.trustedCallerPackage)
        }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledWithNeverAndOnlyReferrerAndAllTrustedCallerFlagsOffThenNavigateToFallback() {
        setAppLinksSettingNever()
        setTrustedCallerFlags(enabled = false)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = null, referrerPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)

        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))

        assertCommandNotIssued<Command.HandleNonHttpAppLink>()
        assertCommandIssued<NavigationCommand.Navigate> { assertEquals(exampleUrl, url) }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledOutsideCustomTabThenNoTrustedCallerPackageForwarded() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = false)
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertNull(this.trustedCallerPackage)
            assertTrue(this.showConfirmation)
        }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledInCustomTabAndNonHttpLinksDisabledThenNoTrustedCallerPackageForwarded() {
        fakeCustomTabsFeature.handleTrustedCallersNonHttpLinks().setRawStoredState(State(enable = false))
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertNull(this.trustedCallerPackage)
            assertFalse(leaveTabOnTrustedCallerLaunch)
        }
    }

    @Test
    fun whenHandleNonHttpAppLinkCalledInCustomTabThenFinishOnTrustedCallerLaunch() {
        whenever(ctaViewModelMockSettingsStore.appLinksEnabled).thenReturn(true)
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        testee.setIsCustomTab(isCustomTab = true, clientPackage = "com.example.app")
        val urlType = SpecialUrlDetector.UrlType.NonHttpAppLink("example://details", Intent(), exampleUrl)
        assertTrue(testee.handleNonHttpAppLink(urlType, hasGesture = false))
        assertCommandIssued<Command.HandleNonHttpAppLink> {
            assertTrue(this.leaveTabOnTrustedCallerLaunch)
        }
    }

    @Test
    fun whenUserSubmittedQueryIsAppLinkAndShouldShowPromptThenOpenAppLinkInBrowserAndSetPreviousUrlToNull() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.AppLink(uriString = "http://foo.com"))
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(true)
        testee.onUserSubmittedQuery("foo")
        verify(mockAppLinksHandler).updatePreviousUrl(null)
        assertCommandIssued<Navigate>()
    }

    @Test
    fun whenUserSubmittedQueryIsAppLinkAndShouldNotShowPromptThenOpenAppLinkInBrowserAndSetPreviousUrl() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.AppLink(uriString = "http://foo.com"))
        whenever(ctaViewModelMockSettingsStore.showAppLinksPrompt).thenReturn(false)
        testee.onUserSubmittedQuery("foo")
        verify(mockAppLinksHandler).updatePreviousUrl("foo.com")
        assertCommandIssued<Navigate>()
    }

    @Test
    fun whenUserSelectsToPrintPageAndCountryFromLetterFormatDefinedSetThenPrintLinkCommandSentWithLetter() {
        whenever(mockDeviceInfo.country).thenReturn("US")
        loadUrl("foo.com")
        testee.onPrintSelected()
        val command = captureCommands().lastValue as Command.PrintLink
        assertEquals("foo.com", command.documentName)
        assertEquals(PrintAttributes.MediaSize.NA_LETTER, command.mediaSize)
    }

    @Test
    fun whenUserSelectsToPrintPageAndCountryNotFromLetterFormatDefinedSetThenPrintLinkCommandSentWithA4() {
        whenever(mockDeviceInfo.country).thenReturn("FR")
        loadUrl("foo.com")
        testee.onPrintSelected()
        val command = captureCommands().lastValue as Command.PrintLink
        assertEquals("foo.com", command.documentName)
        assertEquals(PrintAttributes.MediaSize.ISO_A4, command.mediaSize)
    }

    @Test
    fun whenUserSelectsToPrintPageAndCountryIsEmptyThenPrintLinkCommandSentWithA4() {
        whenever(mockDeviceInfo.country).thenReturn("")
        loadUrl("foo.com")
        testee.onPrintSelected()
        val command = captureCommands().lastValue as Command.PrintLink
        assertEquals("foo.com", command.documentName)
        assertEquals(PrintAttributes.MediaSize.ISO_A4, command.mediaSize)
    }

    @Test
    fun whenUserSelectsToPrintPageThenPixelIsSent() {
        whenever(mockDeviceInfo.country).thenReturn("US")
        loadUrl("foo.com")
        testee.onPrintSelected()
        verify(mockPixel).fire(AppPixelName.MENU_ACTION_PRINT_PRESSED)
    }

    @Test
    fun whenUserSelectsToPrintPageAndUrlIsBlankAndNoPdfShownThenNoPrintLinkCommandOrPixelSent() {
        whenever(mockDeviceInfo.country).thenReturn("US")
        loadUrl("")
        testee.onPrintSelected()
        assertCommandNotIssued<Command.PrintLink>()
        verify(mockPixel, never()).fire(AppPixelName.MENU_ACTION_PRINT_PRESSED)
    }

    @Test
    fun whenUserSelectsToPrintPageAndUrlIsNullAndNoPdfShownThenNoPrintLinkCommandOrPixelSent() {
        whenever(mockDeviceInfo.country).thenReturn("US")
        loadUrl(null)
        testee.onPrintSelected()
        assertCommandNotIssued<Command.PrintLink>()
        verify(mockPixel, never()).fire(AppPixelName.MENU_ACTION_PRINT_PRESSED)
    }

    @Test
    fun whenUserSelectsToPrintPageAndUrlIsBlankButPdfShownThenPrintLinkCommandSentWithPdfNameAsJobName() {
        whenever(mockDeviceInfo.country).thenReturn("US")
        loadUrl("")
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        testee.onPrintSelected()
        val command = captureCommands().lastValue as Command.PrintLink
        assertEquals("doc.pdf", command.documentName)
        verify(mockPixel).fire(AppPixelName.MENU_ACTION_PRINT_PRESSED)
    }

    @Test
    fun whenLinkTextCopiedAndNoNotificationShownThenShowToastCommandIssued() {
        testee.onLinkTextCopied(wasNotificationShown = false)
        assertCommandIssued<Command.ShowToast> {
            assertEquals(R.string.linkTextCopied, textResId)
        }
    }

    @Test
    fun whenLinkTextCopiedAndNotificationAlreadyShownThenShowToastCommandNotIssued() {
        testee.onLinkTextCopied(wasNotificationShown = true)
        assertCommandNotIssued<Command.ShowToast>()
    }

    @Test
    fun whenUserClicksBookmarksMenuItemThenPixelIsSent() {
        testee.onBookmarksMenuItemClicked()
        verify(mockPixel).fire(AppPixelName.MENU_ACTION_BOOKMARKS_PRESSED)
    }

    @Test
    fun whenSubmittedQueryAndNavigationStateIsNullAndNeverPreviouslyLoadedSiteThenResetHistoryCommandNotSent() {
        whenever(mockOmnibarConverter.convertQueryToUrl("nytimes.com", null)).thenReturn("nytimes.com")
        testee.onUserSubmittedQuery("nytimes.com")
        assertCommandNotIssued<Command.ResetHistory>()
    }

    @Test
    fun whenSubmittedQueryAndNavigationStateIsNullAndPreviouslyLoadedSiteThenResetHistoryCommandSent() {
        whenever(mockOmnibarConverter.convertQueryToUrl("nytimes.com", null)).thenReturn("nytimes.com")
        setupNavigation(isBrowsing = true)
        testee.onUserPressedBack()
        testee.onUserSubmittedQuery("nytimes.com")
        assertCommandIssued<Command.ResetHistory>()
    }

    @Test
    fun whenSubmittedQueryAndNavigationStateIsNotNullThenResetHistoryCommandNotSent() {
        setupNavigation(isBrowsing = true)
        whenever(mockOmnibarConverter.convertQueryToUrl("nytimes.com", null)).thenReturn("nytimes.com")
        testee.onUserSubmittedQuery("nytimes.com")
        assertCommandNotIssued<Command.ResetHistory>()
    }

    @Test
    fun whenLoadUrlAndUrlIsInContentBlockingExceptionsListThenIsPrivacyProtectionDisabledIsTrue() {
        whenever(mockContentBlocking.isAnException("example.com")).thenReturn(true)
        loadUrl("https://example.com")
        assertTrue(browserViewState().isPrivacyProtectionDisabled)
    }

    @Test
    fun whenLoadUrlAndUrlIsInContentBlockingExceptionsListThenPrivacyOnIsFalse() {
        whenever(mockAddressBarTrackersAnimationManager.shouldShowAnimation(anyOrNull(), anyOrNull())).thenReturn(true)
        whenever(mockContentBlocking.isAnException("example.com")).thenReturn(true)
        loadUrl("https://example.com")
        assertFalse(loadingViewState().trackersAnimationEnabled)
    }

    @Test
    fun whenUserPreferenceDisabledThenTrackersAnimationDisabled() {
        whenever(mockAddressBarTrackersAnimationManager.shouldShowAnimation(anyOrNull(), anyOrNull())).thenReturn(true)
        whenever(mockSettingsDataStore.showTrackersCountInAddressBar).thenReturn(false)
        loadUrl("https://example.com")
        assertFalse(loadingViewState().trackersAnimationEnabled)
    }

    @Test
    fun whenUserPreferenceEnabledAndPrivacyProtectionActiveThenTrackersAnimationEnabled() {
        whenever(mockAddressBarTrackersAnimationManager.shouldShowAnimation(anyOrNull(), anyOrNull())).thenReturn(true)
        whenever(mockSettingsDataStore.showTrackersCountInAddressBar).thenReturn(true)
        whenever(mockContentBlocking.isAnException("example.com")).thenReturn(false)
        loadUrl("https://example.com")
        assertTrue(loadingViewState().trackersAnimationEnabled)
    }

    @Test
    fun whenUserPreferenceDisabledEvenWithPrivacyProtectionActiveThenTrackersAnimationDisabled() {
        whenever(mockAddressBarTrackersAnimationManager.shouldShowAnimation(anyOrNull(), anyOrNull())).thenReturn(true)
        whenever(mockSettingsDataStore.showTrackersCountInAddressBar).thenReturn(false)
        whenever(mockContentBlocking.isAnException("example.com")).thenReturn(false)
        loadUrl("https://example.com")
        assertFalse(loadingViewState().trackersAnimationEnabled)
    }

    @Test
    fun whenUserPreferenceEnabledButPrivacyProtectionDisabledThenTrackersAnimationDisabled() {
        whenever(mockAddressBarTrackersAnimationManager.shouldShowAnimation(anyOrNull(), anyOrNull())).thenReturn(true)
        whenever(mockSettingsDataStore.showTrackersCountInAddressBar).thenReturn(true)
        whenever(mockContentBlocking.isAnException("example.com")).thenReturn(true)
        loadUrl("https://example.com")
        assertFalse(loadingViewState().trackersAnimationEnabled)
    }

    @Test
    fun whenUserPreferenceDisabledAndPrivacyProtectionDisabledThenTrackersAnimationDisabled() {
        whenever(mockAddressBarTrackersAnimationManager.shouldShowAnimation(anyOrNull(), anyOrNull())).thenReturn(true)
        whenever(mockSettingsDataStore.showTrackersCountInAddressBar).thenReturn(false)
        whenever(mockContentBlocking.isAnException("example.com")).thenReturn(true)
        loadUrl("https://example.com")
        assertFalse(loadingViewState().trackersAnimationEnabled)
    }

    @Test
    fun whenEditBookmarkRequestedThenRepositoryIsNotUpdated() =
        runTest {
            val url = "http://www.example.com"
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = "",
                    url = url,
                    parentId = UUID.randomUUID().toString(),
                    lastModified = "timestamp",
                )
            whenever(mockSavedSitesRepository.getBookmark(url = url)).thenReturn(bookmark)
            bookmarksListFlow.send(listOf(bookmark))
            loadUrl(url = url, isBrowserShowing = true)
            testee.onBookmarkMenuClicked()
            verify(mockSavedSitesRepository, never()).insertBookmark(title = anyString(), url = anyString())
        }

    @Test
    fun whenEditBookmarkRequestedThenEditBookmarkPressedPixelIsFired() =
        runTest {
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = "title",
                    url = "www.example.com",
                    parentId = UUID.randomUUID().toString(),
                    lastModified = "timestamp",
                )
            whenever(mockSavedSitesRepository.getBookmark("www.example.com")).thenReturn(bookmark)
            bookmarksListFlow.send(listOf(bookmark))
            loadUrl("www.example.com", isBrowserShowing = true)
            testee.onBookmarkMenuClicked()
            verify(mockPixel).fire(AppPixelName.MENU_ACTION_EDIT_BOOKMARK_PRESSED.pixelName)
        }

    @Test
    fun whenEditBookmarkRequestedThenEditDialogIsShownWithCorrectUrlAndTitle() =
        runTest {
            val bookmark =
                Bookmark(
                    id = UUID.randomUUID().toString(),
                    title = "title",
                    url = "www.example.com",
                    parentId = UUID.randomUUID().toString(),
                    lastModified = "timestamp",
                )
            whenever(mockSavedSitesRepository.getBookmark("www.example.com")).thenReturn(bookmark)
            bookmarksListFlow.send(listOf(bookmark))
            loadUrl("www.example.com", isBrowserShowing = true)
            testee.onBookmarkMenuClicked()
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            assertTrue(commandCaptor.lastValue is Command.ShowEditSavedSiteDialog)
            val command = commandCaptor.lastValue as Command.ShowEditSavedSiteDialog
            assertEquals("www.example.com", command.savedSiteChangedViewState.savedSite.url)
            assertEquals("title", command.savedSiteChangedViewState.savedSite.title)
        }

    @Test
    fun whenRemoveFavoriteRequestedThenDaoInsertIsNotCalled() =
        runTest {
            val favoriteSite =
                Favorite(id = UUID.randomUUID().toString(), title = "", url = "www.example.com", position = 0, lastModified = "timestamp")
            favoriteListFlow.send(listOf(favoriteSite))
            loadUrl("www.example.com", isBrowserShowing = true)
            testee.onFavoriteMenuClicked()
            verify(mockSavedSitesRepository, never()).insert(any<Favorite>())
        }

    @Test
    fun whenRemoveFavoriteRequestedThenRemoveFavoritePressedPixelIsFired() =
        runTest {
            val favoriteSite =
                Favorite(id = UUID.randomUUID().toString(), title = "", url = "www.example.com", position = 0, lastModified = "timestamp")
            whenever(mockSavedSitesRepository.getFavorite("www.example.com")).thenReturn(favoriteSite)
            favoriteListFlow.send(listOf(favoriteSite))
            loadUrl("www.example.com", isBrowserShowing = true)
            testee.onFavoriteMenuClicked()
            verify(mockPixel).fire(
                AppPixelName.MENU_ACTION_REMOVE_FAVORITE_PRESSED.pixelName,
            )
        }

    @Test
    fun whenRemoveFavoriteRequestedThenViewStateUpdated() =
        runTest {
            val favoriteSite =
                Favorite(id = UUID.randomUUID().toString(), title = "", url = "www.example.com", position = 0, lastModified = "timestamp")
            whenever(mockSavedSitesRepository.getFavorite("www.example.com")).thenReturn(favoriteSite)
            favoriteListFlow.send(listOf(favoriteSite))
            loadUrl("www.example.com", isBrowserShowing = true)
            testee.onFavoriteMenuClicked()

            assertTrue(browserViewState().favorite == null)
        }

    @Test
    fun whenRemoveFavoriteRequestedThenDeleteConfirmationDialogIsShownWithCorrectUrlAndTitle() =
        runTest {
            val favoriteSite =
                Favorite(
                    id = UUID.randomUUID().toString(),
                    title = "title",
                    url = "www.example.com",
                    position = 0,
                    lastModified = "timestamp",
                )
            whenever(mockSavedSitesRepository.getFavorite("www.example.com")).thenReturn(favoriteSite)
            favoriteListFlow.send(listOf(favoriteSite))
            loadUrl("www.example.com", isBrowserShowing = true)
            testee.onFavoriteMenuClicked()
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            assertTrue(commandCaptor.lastValue is Command.DeleteFavoriteConfirmation)
            val command = commandCaptor.lastValue as Command.DeleteFavoriteConfirmation
            assertEquals("www.example.com", command.savedSite.url)
            assertEquals("title", command.savedSite.title)
        }

    @Test
    fun whenRemoveFavoriteUndoThenViewStateUpdated() =
        runTest {
            val favoriteSite =
                Favorite(id = UUID.randomUUID().toString(), title = "", url = "www.example.com", position = 0, lastModified = "timestamp")
            val quickAccessFavorites = listOf(QuickAccessFavorite(favoriteSite))

            whenever(mockSavedSitesRepository.getFavorite("www.example.com")).thenReturn(favoriteSite)
            favoriteListFlow.send(listOf(favoriteSite))
            loadUrl("www.example.com", isBrowserShowing = true)
            testee.onFavoriteMenuClicked()

            assertTrue(browserViewState().favorite == null)
            assertTrue(autoCompleteViewState().favorites.isEmpty())

            testee.undoDelete(favoriteSite)

            assertTrue(browserViewState().favorite == favoriteSite)
            assertTrue(autoCompleteViewState().favorites == quickAccessFavorites)
        }

    @Test
    fun whenDeleteBookmarkUndoThenViewStateUpdated() =
        runTest {
            val bookmark =
                Bookmark(id = UUID.randomUUID().toString(), title = "A title", url = "www.example.com", lastModified = "timestamp")

            bookmarksListFlow.send(listOf(bookmark))

            loadUrl(bookmark.url, isBrowserShowing = true)

            testee.onSavedSiteDeleted(bookmark)

            assertTrue(browserViewState().bookmark == null)
            assertTrue(browserViewState().favorite == null)

            testee.undoDelete(bookmark)

            assertTrue(browserViewState().bookmark == bookmark)
        }

    @Test
    fun whenDeleteFavouriteUndoThenViewStateUpdated() =
        runTest {
            val favourite =
                Favorite(id = UUID.randomUUID().toString(), title = "A title", url = "www.example.com", lastModified = "timestamp", 0)

            favoriteListFlow.send(listOf(favourite))

            loadUrl(favourite.url, isBrowserShowing = true)

            testee.onSavedSiteDeleted(favourite)

            assertTrue(browserViewState().bookmark == null)
            assertTrue(browserViewState().favorite == null)

            testee.undoDelete(favourite)

            assertTrue(browserViewState().favorite == favourite)
        }

    @Test
    fun whenPageChangedThenUpdatePreviousUrlAndUserQueryStateSetToFalse() {
        loadUrl(url = "www.example.com", isBrowserShowing = true)
        verify(mockAppLinksHandler).updatePreviousUrl("www.example.com")
        verify(mockAppLinksHandler).setUserQueryState(false)
    }

    @Test
    fun whenPageChangedThenSetCtaBeenShownForCurrentPageToFalse() {
        testee.hasCtaBeenShownForCurrentPage.set(true)
        loadUrl(url = "www.example.com", isBrowserShowing = true)
        assertFalse(testee.hasCtaBeenShownForCurrentPage.get())
    }

    @Test
    fun whenPageChangedAndIsAppLinkThenUpdatePreviousAppLink() {
        val appLink = SpecialUrlDetector.UrlType.AppLink(uriString = "www.example.com")
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(appLink)
        loadUrl(url = "www.example.com", isBrowserShowing = true)
        assertEquals(appLink, browserViewState().previousAppLink)
    }

    @Test
    fun whenPageChangedAndIsNotAppLinkThenSetPreviousAppLinkToNull() {
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.Web("www.example.com"))
        loadUrl(url = "www.example.com", isBrowserShowing = true)
        assertNull(browserViewState().previousAppLink)
    }

    @Test
    fun whenOpenAppLinkThenOpenPreviousAppLink() {
        testee.browserViewState.value = browserViewState().copy(previousAppLink = SpecialUrlDetector.UrlType.AppLink(uriString = "example.com"))
        testee.openAppLink()
        assertCommandIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenOpenAppLinkAndPreviousAppLinkIsNullThenDoNotOpenAppLink() {
        testee.openAppLink()
        assertCommandNotIssued<Command.OpenAppLink>()
    }

    @Test
    fun whenFontSizeChangedThenViewStateFontSizeUpdated() {
        accessibilitySettingsDataStore.overrideSystemFontSize = true
        accessibilitySettingsDataStore.appFontSize = 150f

        assertEquals(accessibilitySettingsDataStore.fontSize, accessibilityViewState().fontSize)
    }

    @Test
    fun whenDownloadIsCalledThenDownloadRequestedForUrl() =
        runTest {
            val pendingFileDownload = buildPendingDownload(url = "http://www.example.com/download.pdf", contentDisposition = null, mimeType = null)

            testee.download(pendingFileDownload)

            verify(mockFileDownloader).enqueueDownload(pendingFileDownload)
        }

    private fun buildPendingDownload(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
    ): PendingFileDownload =
        PendingFileDownload(
            url = url,
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            subfolder = "folder",
            browserMode = BrowserMode.REGULAR,
        )

    @Test
    fun whenHandleCloakedAmpLinkThenIssueExtractUrlFromCloakedAmpLinkCommand() {
        testee.handleCloakedAmpLink(initialUrl = "example.com")
        assertCommandIssued<Command.ExtractUrlFromCloakedAmpLink>()
    }

    @Test
    fun whenPageChangedThenUpdateAmpLinkInfo() {
        val ampLinkInfo = AmpLinkInfo("https://foo.com")
        whenever(mockAmpLinks.lastAmpLinkInfo).thenReturn(ampLinkInfo)
        updateUrl("http://www.example.com/", "http://twitter.com/explore", true)
        assertEquals("https://foo.com", ampLinkInfo.ampLink)
        assertEquals("http://twitter.com/explore", ampLinkInfo.destinationUrl)
    }

    @Test
    fun whenPageChangedAndAmpLinkInfoHasDestinationUrlThenDontUpdateAmpLinkInfo() {
        val ampLinkInfo = AmpLinkInfo("https://foo.com", "https://bar.com")
        whenever(mockAmpLinks.lastAmpLinkInfo).thenReturn(ampLinkInfo)
        updateUrl("http://www.example.com/", "http://twitter.com/explore", true)
        assertEquals("https://foo.com", ampLinkInfo.ampLink)
        assertEquals("https://bar.com", ampLinkInfo.destinationUrl)
    }

    @Test
    fun whenPageChangedAndAmpLinkInfoIsNullThenDontUpdateAmpLinkInfo() {
        val ampLinkInfo = null
        whenever(mockAmpLinks.lastAmpLinkInfo).thenReturn(ampLinkInfo)
        updateUrl("http://www.example.com/", "http://twitter.com/explore", true)
        assertNull(ampLinkInfo)
    }

    @Test
    fun whenUpdateLastAmpLinkThenUpdateAmpLinkInfo() {
        testee.updateLastAmpLink("https://foo.com")
        verify(mockAmpLinks).lastAmpLinkInfo = AmpLinkInfo("https://foo.com")
    }

    @Test
    fun whenUserSubmittedQueryIsCloakedAmpLinkThenHandleCloakedAmpLink() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        whenever(mockSpecialUrlDetector.determineType(anyString()))
            .thenReturn(SpecialUrlDetector.UrlType.CloakedAmpLink(ampUrl = "http://foo.com"))
        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val issuedCommand = commandCaptor.allValues.find { it is Command.ExtractUrlFromCloakedAmpLink }
        assertEquals("http://foo.com", (issuedCommand as Command.ExtractUrlFromCloakedAmpLink).initialUrl)
    }

    @Test
    fun whenUserSubmittedQueryIsExtractedAmpLinkThenNavigateToExtractedAmpLink() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        whenever(mockSpecialUrlDetector.determineType(anyString()))
            .thenReturn(SpecialUrlDetector.UrlType.ExtractedAmpLink(extractedUrl = "http://foo.com"))
        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val issuedCommand = commandCaptor.allValues.find { it is Navigate }
        assertEquals("http://foo.com", (issuedCommand as Navigate).url)
    }

    @Test
    fun whenUserSubmittedQueryIsTrackingParameterLinkThenNavigateToCleanedUrl() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        whenever(mockSpecialUrlDetector.determineType(anyString()))
            .thenReturn(SpecialUrlDetector.UrlType.TrackingParameterLink(cleanedUrl = "http://foo.com"))
        testee.onUserSubmittedQuery("foo")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val issuedCommand = commandCaptor.allValues.find { it is Navigate }
        assertEquals("http://foo.com", (issuedCommand as Navigate).url)
    }

    @Test
    fun whenUrlExtractionErrorThenIssueLoadExtractedUrlCommandWithInitialUrl() {
        testee.onUrlExtractionError("http://foo.com")
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val issuedCommand = commandCaptor.allValues.find { it is LoadExtractedUrl }
        assertEquals("http://foo.com", (issuedCommand as LoadExtractedUrl).extractedUrl)
    }

    @Test
    fun whenUrlExtractedThenIssueLoadExtractedUrlCommand() {
        whenever(mockAmpLinks.processDestinationUrl(anyString(), anyOrNull())).thenReturn(exampleUrl)
        testee.onUrlExtracted("http://foo.com", exampleUrl)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val issuedCommand = commandCaptor.allValues.find { it is LoadExtractedUrl }
        assertEquals(exampleUrl, (issuedCommand as LoadExtractedUrl).extractedUrl)
    }

    @Test
    fun whenPageChangedThenClearLastCleanedUrlAndUpdateSite() {
        whenever(mockTrackingParameters.lastCleanedUrl).thenReturn("https://foo.com")
        updateUrl("http://www.example.com/", "http://twitter.com/explore", true)
        verify(mockTrackingParameters).lastCleanedUrl = null
        assertTrue(testee.siteLiveData.value?.urlParametersRemoved!!)
    }

    @Test
    fun whenPageChangedAndLastCleanedUrlIsNullThenDoNothing() {
        whenever(mockTrackingParameters.lastCleanedUrl).thenReturn(null)
        updateUrl("http://www.example.com/", "http://twitter.com/explore", true)
        verify(mockTrackingParameters, times(0)).lastCleanedUrl = null
        assertFalse(testee.siteLiveData.value?.urlParametersRemoved!!)
    }

    @Test
    fun whenConfigurationChangesThenForceRenderingMenu() {
        val oldForceRenderingTicker = browserViewState().forceRenderingTicker

        testee.onConfigurationChanged()

        assertTrue(oldForceRenderingTicker != browserViewState().forceRenderingTicker)
    }

    @Test
    fun whenOnConfigurationChangedAndOrientationChangedThenReinflateCommandIsEmitted() = runTest {
        val mainDispatcher = StandardTestDispatcher()
        val dispatchers =
            object : DispatcherProvider by coroutineRule.testDispatcherProvider {
                override fun main(): CoroutineDispatcher = mainDispatcher
            }
        resetChannels()
        initialiseViewModel(viewModelDispatchers = dispatchers)
        clearInvocations(mockCommandObserver)

        testee.onConfigurationChanged(orientationChanged = true)

        verify(mockCommandObserver, never()).onChanged(Command.ReinflateBrandDesignContextualDialog)

        mainDispatcher.scheduler.runCurrent()

        verify(mockCommandObserver, times(1)).onChanged(Command.ReinflateBrandDesignContextualDialog)
    }

    @Test
    fun whenOnConfigurationChangedAndOrientationUnchangedThenNoReinflateCommandIsEmitted() = runTest {
        testee.onConfigurationChanged(orientationChanged = false)
        advanceUntilIdle()

        verify(mockCommandObserver, never()).onChanged(any<Command.ReinflateBrandDesignContextualDialog>())
    }

    @Test
    fun whenOnConfigurationChangedThenForceRenderingTickerUpdatedRegardlessOfOrientation() = runTest {
        val tickerBefore = testee.browserViewState.value?.forceRenderingTicker

        testee.onConfigurationChanged(orientationChanged = false)

        assertNotEquals(tickerBefore, testee.browserViewState.value?.forceRenderingTicker)
    }

    @Test
    fun whenInitializedAndVoiceSearchNotSupportedThenDontLogVoiceSearch() {
        verify(voiceSearchPixelLogger, never()).log()
    }

    @Test
    fun whenMessageReceivedThenSetLinkOpenedInNewTabToTrue() {
        assertFalse(testee.linkOpenedInNewTab())
        testee.onMessageReceived()
        assertTrue(testee.linkOpenedInNewTab())
    }

    @Test
    fun whenPageChangedThenSetLinkOpenedInNewTabToFalse() {
        testee.onMessageReceived()
        loadUrl(url = "www.example.com", isBrowserShowing = true)
        assertFalse(testee.linkOpenedInNewTab())
    }

    @Test
    fun whenHandleNewTabIfEmptyUrlAndNoNavigationStateThenSetOmnibarText() = runTest {
        resetChannels()
        initialiseViewModel()
        testee.handleNewTabIfEmptyUrl()
        assertEquals(omnibarViewState().omnibarText, "about:blank")
    }

    @Test
    fun whenHandleNewTabIfEmptyUrlAndNavigationStateChangedThenDoNotSetOmnibarText() = runTest {
        resetChannels()
        initialiseViewModel()
        loadUrl(null)
        testee.handleNewTabIfEmptyUrl()
        assertEquals(omnibarViewState().omnibarText, "")
    }

    @Test
    fun whenHandleNewTabIfEmptyUrlAndNoNavigationStateAndCustomTabEmitCommandForUpdateTitle() = runTest {
        resetChannels()
        initialiseViewModel()
        testee.setIsCustomTab(true)
        testee.handleNewTabIfEmptyUrl()

        val command = captureCommands().lastValue as Command.ShowWebPageTitle
        assertEquals("about:blank", command.title)
    }

    @Test
    fun whenHandleNewTabIfEmptyUrlAndNoNavigationStateAndNewCustomTabEmitCommandForUpdateTitle() = runTest {
        fakeAndroidConfigBrowserFeature.newCustomTab().setRawStoredState(State(enable = true))
        resetChannels()
        initialiseViewModel()
        testee.setIsCustomTab(true)
        testee.handleNewTabIfEmptyUrl()

        val command = captureCommands().lastValue as Command.ShowWebPageTitle
        assertEquals("about:blank", command.title)
    }

    @Test
    fun whenHandleDuckChatUrlInCustomTabWithQueryAndFeatureEnabledThenOpenDuckChatWithPrefillAndCloseCustomTabAndReturnTrue() = runTest {
        fakeAndroidConfigBrowserFeature.redirectDuckAiLinksFromCustomTab().setRawStoredState(State(enable = true))
        testee.setIsCustomTab(true)

        val handled = testee.handleDuckChatUrlInCustomTab("https://duck.ai/?q=hello".toUri())

        assertTrue(handled)
        verify(mockDuckChat).openDuckChatWithPrefill("hello", DuckChatEntryPoint.DIRECT_URL)
        assertTrue(captureCommands().allValues.contains(Command.FinishCustomTab))
    }

    @Test
    fun whenHandleDuckChatUrlInCustomTabWithoutQueryAndFeatureEnabledThenOpenDuckChatAndCloseCustomTabAndReturnTrue() = runTest {
        fakeAndroidConfigBrowserFeature.redirectDuckAiLinksFromCustomTab().setRawStoredState(State(enable = true))
        testee.setIsCustomTab(true)

        val handled = testee.handleDuckChatUrlInCustomTab("https://duck.ai/".toUri())

        assertTrue(handled)
        verify(mockDuckChat).openDuckChat(DuckChatEntryPoint.DIRECT_URL)
        assertTrue(captureCommands().allValues.contains(Command.FinishCustomTab))
    }

    @Test
    fun whenHandleDuckChatUrlInCustomTabButNotCustomTabThenReturnFalseAndDoNotOpenDuckChat() = runTest {
        fakeAndroidConfigBrowserFeature.redirectDuckAiLinksFromCustomTab().setRawStoredState(State(enable = true))
        testee.setIsCustomTab(false)

        val handled = testee.handleDuckChatUrlInCustomTab("https://duck.ai/?q=hello".toUri())

        assertFalse(handled)
        verify(mockDuckChat, never()).openDuckChat(any())
        verify(mockDuckChat, never()).openDuckChatWithPrefill(any(), any())
    }

    @Test
    fun whenHandleDuckChatUrlInCustomTabButFeatureDisabledThenReturnFalseAndDoNotOpenDuckChat() = runTest {
        fakeAndroidConfigBrowserFeature.redirectDuckAiLinksFromCustomTab().setRawStoredState(State(enable = false))
        testee.setIsCustomTab(true)

        val handled = testee.handleDuckChatUrlInCustomTab("https://duck.ai/?q=hello".toUri())

        assertFalse(handled)
        verify(mockDuckChat, never()).openDuckChat(any())
        verify(mockDuckChat, never()).openDuckChatWithPrefill(any(), any())
    }

    @Test
    fun whenHandleNewTabIfEmptyUrlAndNonNoNavigationStateThenThenDoNotSetOmnibarText() {
        loadUrl("url")
        testee.handleNewTabIfEmptyUrl()
        assertEquals(omnibarViewState().omnibarText, "url")
    }

    @Test
    fun whenHandleNewTabIfEmptyUrlWithEmptyUrlThenOmnibarAndUrlSetToAboutBlank() {
        resetChannels()
        initialiseViewModel()
        // Simulate a new tab with empty URL
        testee.loadData("tabId", null, false, false)
        testee.handleNewTabIfEmptyUrl()
        assertEquals("about:blank", omnibarViewState().omnibarText)
        assertEquals("", testee.url)
        assertEquals("about:blank", testee.title)
    }

    @Test
    fun whenHandleNewTabIfEmptyUrlWithNonEmptyUrlThenNoChangeToUrl() {
        resetChannels()
        initialiseViewModel()
        val url = "https://duckduckgo.com"
        testee.loadData("tabId", url, false, false)
        testee.navigationStateChanged(buildWebNavigation(url))
        testee.handleNewTabIfEmptyUrl()
        assertEquals(url, testee.url)
        assertNotEquals("about:blank", testee.title)
    }

    @Test
    fun whenUserLongPressedBackOnEmptyStackBrowserNotShowingThenShowHistoryCommandNotSent() {
        setBrowserShowing(false)
        testee.onUserLongPressedBack()
        assertCommandNotIssued<ShowBackNavigationHistory>()
    }

    @Test
    fun whenUserLongPressedBackOnEmptyStackBrowserShowingThenShowHistoryCommandNotSent() {
        buildNavigationHistoryStack(stackSize = 0)
        testee.onUserLongPressedBack()
        assertCommandNotIssued<ShowBackNavigationHistory>()
    }

    @Test
    fun whenUserLongPressedBackOnSingleStackEntryThenShowHistoryCommandNotSent() {
        buildNavigationHistoryStack(stackSize = 1)
        testee.onUserLongPressedBack()
        assertCommandNotIssued<ShowBackNavigationHistory>()
    }

    @Test
    fun whenUserLongPressedBackOnStackWithMultipleEntriesThenShowHistoryCommandSent() {
        buildNavigationHistoryStack(stackSize = 10)
        testee.onUserLongPressedBack()
        assertShowHistoryCommandSent(expectedStackSize = 9)
    }

    @Test
    fun whenUserLongPressedBackOnStackWithMoreThanTenEntriesThenTruncatedToMostRecentOnly() {
        buildNavigationHistoryStack(stackSize = 20)
        testee.onUserLongPressedBack()
        assertShowHistoryCommandSent(expectedStackSize = 10)
    }

    @Test
    fun whenReturnNoCredentialsWithPageThenEmitCancelIncomingAutofillRequestCommand() =
        runTest {
            val url = "originalurl.com"
            testee.returnNoCredentialsWithPage(url)

            assertCommandIssued<Command.CancelIncomingAutofillRequest> {
                assertEquals(url, this.url)
            }
        }

    @Test
    fun whenOnAutoconsentResultReceivedThenSiteUpdated() {
        updateUrl("http://www.example.com/", "http://twitter.com/explore", true)
        testee.onAutoconsentResultReceived(
            AutoconsentResult(
                consentManaged = true,
                optOutFailed = true,
                selfTestFailed = true,
                isCosmetic = true,
                consentRule = "someCMP",
                consentReloadLoop = true,
            ),
        )
        assertTrue(testee.siteLiveData.value?.consentManaged!!)
        assertTrue(testee.siteLiveData.value?.consentOptOutFailed!!)
        assertTrue(testee.siteLiveData.value?.consentSelfTestFailed!!)
        assertTrue(testee.siteLiveData.value?.consentCosmeticHide!!)
        assertEquals("someCMP", testee.siteLiveData.value?.consentRule)
        assertTrue(testee.siteLiveData.value?.consentReloadLoop!!)
    }

    @Test
    fun whenOnPageChangeThenAutoconsentReset() {
        updateUrl("http://www.example.com/", "http://twitter.com/explore", true)
        testee.onAutoconsentResultReceived(
            AutoconsentResult(
                consentManaged = true,
                optOutFailed = true,
                selfTestFailed = true,
                isCosmetic = true,
                consentRule = "someCMP",
                consentReloadLoop = true,
            ),
        )
        assertTrue(testee.siteLiveData.value?.consentManaged!!)
        assertTrue(testee.siteLiveData.value?.consentOptOutFailed!!)
        assertTrue(testee.siteLiveData.value?.consentSelfTestFailed!!)
        assertTrue(testee.siteLiveData.value?.consentCosmeticHide!!)
        assertEquals("someCMP", testee.siteLiveData.value?.consentRule)
        assertTrue(testee.siteLiveData.value?.consentReloadLoop!!)
        testee.onWebViewRefreshed()
        assertFalse(testee.siteLiveData.value?.consentManaged!!)
        assertFalse(testee.siteLiveData.value?.consentOptOutFailed!!)
        assertFalse(testee.siteLiveData.value?.consentSelfTestFailed!!)
        assertFalse(testee.siteLiveData.value?.consentCosmeticHide!!)
        assertNull(testee.siteLiveData.value?.consentRule)
        assertFalse(testee.siteLiveData.value?.consentReloadLoop!!)
    }

    @Test
    fun whenShowingUserCredentialsSavedConfirmationAndCanAccessCredentialManagementScreenThenShouldShowLinkToViewCredential() =
        runTest {
            autofillCapabilityChecker.enabled = true
            testee.onShowUserCredentialsSaved(aCredential())
            assertCommandIssued<Command.ShowUserCredentialSavedOrUpdatedConfirmation> {
                assertTrue(this.includeShortcutToViewCredential)
            }
        }

    @Test
    fun whenShowingUserCredentialsSavedConfirmationAndCannotAccessCredentialManagementScreenThenShouldNotShowLinkToViewCredential() =
        runTest {
            autofillCapabilityChecker.enabled = false
            testee.onShowUserCredentialsSaved(aCredential())
            assertCommandIssued<Command.ShowUserCredentialSavedOrUpdatedConfirmation> {
                assertFalse(this.includeShortcutToViewCredential)
            }
        }

    @Test
    fun whenShowingUserCredentialsUpdatedConfirmationAndCanAccessCredentialManagementScreenThenShouldShowLinkToViewCredential() =
        runTest {
            autofillCapabilityChecker.enabled = true
            testee.onShowUserCredentialsUpdated(aCredential())
            assertCommandIssued<Command.ShowUserCredentialSavedOrUpdatedConfirmation> {
                assertTrue(this.includeShortcutToViewCredential)
            }
        }

    @Test
    fun whenShowingUserCredentialsUpdatedConfirmationAndCannotAccessCredentialManagementScreenThenShouldNotShowLinkToViewCredential() =
        runTest {
            autofillCapabilityChecker.enabled = false
            testee.onShowUserCredentialsUpdated(aCredential())
            assertCommandIssued<Command.ShowUserCredentialSavedOrUpdatedConfirmation> {
                assertFalse(this.includeShortcutToViewCredential)
            }
        }

    @Test
    fun whenMultipleTabsAndViewModelIsForActiveTabThenActiveTabReturnsTrue() {
        val tabId = "abc123"
        selectedTabLiveData.value = aTabEntity(id = tabId)
        loadTabWithId("foo")
        loadTabWithId("bar")
        loadTabWithId(tabId)
        assertTrue(testee.isActiveTab())
    }

    @Test
    fun whenMultipleTabsAndViewModelIsForInactiveTabThenActiveTabReturnsFalse() {
        val tabId = "abc123"
        selectedTabLiveData.value = aTabEntity(id = tabId)
        loadTabWithId(tabId)
        loadTabWithId("foo")
        loadTabWithId("bar")
        assertFalse(testee.isActiveTab())
    }

    @Test
    fun whenSingleTabThenActiveTabReturnsTrue() {
        val tabId = "abc123"
        selectedTabLiveData.value = aTabEntity(id = tabId)
        loadTabWithId(tabId)
        assertTrue(testee.isActiveTab())
    }

    @Test
    fun whenNoTabsThenActiveTabReturnsFalse() {
        assertFalse(testee.isActiveTab())
    }

    @Test
    fun whenUrlIsUpdatedWithDifferentHostThenForceUpdateShouldBeTrue() {
        val originalUrl = "http://www.example.com/"
        loadUrl(originalUrl, isBrowserShowing = true)
        updateUrl(originalUrl, "http://twitter.com/explore", true)

        assertTrue(omnibarViewState().forceExpand)
    }

    @Test
    fun whenUrlIsUpdateButSameHostThenForceUpdateShouldBeFalse() =
        runTest {
            val originalUrl = "https://www.example.com/search/sss#search=1~grid~0~25"
            loadUrl(originalUrl, isBrowserShowing = true)
            updateUrl(
                originalUrl,
                "https://www.example.com/search/sss#search=1~grid~0~28",
                true,
            )

            assertFalse(omnibarViewState().forceExpand)
        }

    @Test
    fun whenOnSitePermissionRequestedThenSendCommand() =
        runTest {
            val request: PermissionRequest = mock()
            val sitePermissions =
                SitePermissions(
                    autoAccept = listOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE),
                    userHandled = listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
                )
            whenever(request.origin).thenReturn("https://example.com".toUri())
            testee.onSitePermissionRequested(request, sitePermissions)
            assertCommandIssued<Command.ShowSitePermissionsDialog> {
                assertEquals(request, this.request)
                assertEquals(sitePermissions, this.permissionsToRequest)
            }
        }

    @Test
    fun whenLocationRequestedByEmbeddedOriginThenDialogCommandIsStillIssued() =
        runTest {
            loadUrl("https://example.com/page", isBrowserShowing = true)
            val request = LocationPermissionRequest("https://embedded.other.com", mock())

            testee.onSitePermissionRequested(
                request,
                SitePermissions(emptyList(), listOf(LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION)),
            )

            assertCommandIssued<Command.ShowSitePermissionsDialog>()
        }

    @Test
    fun whenBasicAuthCredentialsInUrlThenStrippedSafely() {
        val testUrls =
            listOf(
                // Valid basic auth URLs
                "https://user:pass@example.com",
                "http://user:pass@example.com",
                "ftp://user:pass@example.com",
                "https://user@example.com",
                "https://user:pass@sub.example.com",
                "https://user:pass@sub.sub.example.com",
                "https://user:pass@sub.example.com/path",
                "https://user:pass@sub.example.com/path?param=value",
                "https://user:pass@sub.example.com/path#fragment",
                "https://user:pass@sub.example.com/path?param=value#fragment",
                "https://user:pass@sub.example.com:8080",
                "https://user:pass@sub.example.com:8080/path",
                "https://user:pass@sub.example.com:8080/path?param=value",
                "https://user:pass@sub.example.com:8080/path#fragment",
                "https://user:pass@sub.example.com:8080/path?param=value#fragment",
                "https://user:pass@192.0.2.0",
                "https://user:pass@[2001:db8::1]",
                "https://user:pass@[2001:db8::1]/path",
                "https://user:pass@[2001:db8::1]/path?param=value",
                "https://user:pass@[2001:db8::1]/path#fragment",
                "https://user:pass@[2001:db8::1]/path?param=value#fragment",
                "https://user:pass@[2001:db8::1]:8080",
                "https://user:pass@[2001:db8::1]:8080/path",
                "https://user:pass@[2001:db8::1]:8080/path?param=value",
                "https://user:pass@[2001:db8::1]:8080/path#fragment",
                "https://user:pass@[2001:db8::1]:8080/path?param=value#fragment",
            )

        val expectedUrls =
            listOf(
                "https://example.com",
                exampleUrl,
                "ftp://example.com",
                "https://example.com",
                "https://sub.example.com",
                "https://sub.sub.example.com",
                "https://sub.example.com/path",
                "https://sub.example.com/path?param=value",
                "https://sub.example.com/path#fragment",
                "https://sub.example.com/path?param=value#fragment",
                "https://sub.example.com:8080",
                "https://sub.example.com:8080/path",
                "https://sub.example.com:8080/path?param=value",
                "https://sub.example.com:8080/path#fragment",
                "https://sub.example.com:8080/path?param=value#fragment",
                "https://192.0.2.0",
                "https://[2001:db8::1]",
                "https://[2001:db8::1]/path",
                "https://[2001:db8::1]/path?param=value",
                "https://[2001:db8::1]/path#fragment",
                "https://[2001:db8::1]/path?param=value#fragment",
                "https://[2001:db8::1]:8080",
                "https://[2001:db8::1]:8080/path",
                "https://[2001:db8::1]:8080/path?param=value",
                "https://[2001:db8::1]:8080/path#fragment",
                "https://[2001:db8::1]:8080/path?param=value#fragment",
            )

        for (i in testUrls.indices) {
            val actual = testee.stripBasicAuthFromUrl(testUrls[i])
            assertEquals(expectedUrls[i], actual)
        }
    }

    @Test
    fun whenNoBasicAuthProvidedThenDoNotAffectAddressBar() {
        val testUrls =
            listOf(
                // No basic auth, should not be affected
                "https://example.com/@?param=value",
                "https://example.com/@path/to/resource?param=value",
                "https://example.com#@fragment",
                "https://example.com/path/to/@resource#fragment",
                "https://example.com?param=%E2%82%AC",
                "https://example.com/@notbasicAuth?q=none#f",
                "https://example.com:8080/foobar/",
                "https://sub.domain.example.com/foobar/",
                "https://sub.domain.example.com:8080/?q=none#f",
                // IP address/port combinations
                "https://192.0.2.0",
                "https://192.0.2.0:1337",
                "https://[2001:db8::1]",
                "https://[2001:db8::1]/path?param=value#fragment",
                "https://[2001:db8::1]:8080",
                "https://[2001:db8::1]:8080/path",
                "https://[2001:db8::1]:8080/path?param=value",
                // invalid URLs, should do nothing
                "https://user:pass%40example.com/%40urlencoded@symbol",
                "user:pass@https://example.com",
                "not a valid URI",
                "982.000.564.11:65666",
                "http://example.com/index[/].html",
                "http://example.com/</a/path>",
            )

        for (i in testUrls.indices) {
            val actual = testee.stripBasicAuthFromUrl(testUrls[i])
            assertEquals(testUrls[i], actual)
        }
    }

    @Test
    fun whenOnShowFileChooserWithImageWildcardedTypeThenImageOrCameraChooserCommandSent() {
        val params = buildFileChooserParams(arrayOf("image/*"))
        testee.showFileChooser(mockFileChooserCallback, params)
        assertCommandIssued<Command.ShowExistingImageOrCameraChooser>()
    }

    @Test
    fun whenOnShowFileChooserWithImageWildcardedTypeButCameraHardwareUnavailableThenFileChooserCommandSent() {
        whenever(cameraHardwareChecker.hasCameraHardware()).thenReturn(false)
        val params = buildFileChooserParams(arrayOf("image/*"))
        testee.showFileChooser(mockFileChooserCallback, params)
        assertCommandIssued<Command.ShowFileChooser>()
    }

    @Test
    fun whenOnShowFileChooserContainsImageWildcardedTypeThenImageOrCameraChooserCommandSent() {
        val params = buildFileChooserParams(arrayOf("image/*", "application/pdf"))
        testee.showFileChooser(mockFileChooserCallback, params)
        assertCommandIssued<Command.ShowExistingImageOrCameraChooser>()
    }

    @Test
    fun whenOnShowFileChooserWithImageSpecificTypeThenImageOrCameraChooserCommandSent() {
        val params = buildFileChooserParams(arrayOf("image/png"))
        testee.showFileChooser(mockFileChooserCallback, params)
        assertCommandIssued<Command.ShowExistingImageOrCameraChooser>()
    }

    @Test
    fun whenOnShowFileChooserWithNonImageTypeThenExistingFileChooserCommandSent() {
        val params = buildFileChooserParams(arrayOf("application/pdf"))
        testee.showFileChooser(mockFileChooserCallback, params)
        assertCommandIssued<Command.ShowFileChooser>()
    }

    @Test
    fun whenOnShowFileChooserWithFileExtensionTypesThenFileChooserCommandSentWithUpdatedValues() {
        val fileExtensionTypes = arrayOf(".doc", ".docx", ".pdf")
        val expectedMimeTypes =
            arrayOf("application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/pdf")
        val params = buildFileChooserParams(fileExtensionTypes)

        testee.showFileChooser(mockFileChooserCallback, params)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val issuedCommand = commandCaptor.allValues.find { it is Command.ShowFileChooser }
        assertNotNull(issuedCommand)
        assertArrayEquals(
            expectedMimeTypes,
            (issuedCommand as Command.ShowFileChooser).fileChooserParams.acceptMimeTypes.toTypedArray(),
        )
    }

    @Test
    fun whenOnShowFileChooserWithFileExtensionTypesAndImageMimeTypeThenImageOrCameraChooserCommandSentWithUpdatedValues() {
        val fileExtensionTypes = arrayOf("image/jpeg", "image/pjpeg", ".jpeg", ".jpg")
        val expectedMimeTypes = arrayOf("image/jpeg", "image/pjpeg")
        val params = buildFileChooserParams(fileExtensionTypes)

        testee.showFileChooser(mockFileChooserCallback, params)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val issuedCommand = commandCaptor.allValues.find { it is Command.ShowExistingImageOrCameraChooser }
        assertNotNull(issuedCommand)
        assertArrayEquals(
            expectedMimeTypes,
            (issuedCommand as Command.ShowExistingImageOrCameraChooser).fileChooserParams.acceptMimeTypes.toTypedArray(),
        )
    }

    @Test
    fun whenOnShowFileChooserWithImageWildcardedTypeOnlyAndCaptureEnabledThenShowImageCameraCommandSent() {
        val params = buildFileChooserParams(acceptTypes = arrayOf("image/*"), captureEnabled = true)

        testee.showFileChooser(mockFileChooserCallback, params)

        assertCommandIssued<Command.ShowImageCamera>()
    }

    @Test
    fun whenOnShowFileChooserWithVideoWildcardedTypeOnlyAndCaptureEnabledThenShowVideoCameraCommandSent() {
        val params = buildFileChooserParams(acceptTypes = arrayOf("video/*"), captureEnabled = true)

        testee.showFileChooser(mockFileChooserCallback, params)

        assertCommandIssued<Command.ShowVideoCamera>()
    }

    @Test
    fun whenOnShowFileChooserWithImageWildcardedTypeOnlyAndCaptureEnabledButCameraHardwareUnavailableThenShowFileChooserCommandSent() {
        whenever(cameraHardwareChecker.hasCameraHardware()).thenReturn(false)
        val params = buildFileChooserParams(acceptTypes = arrayOf("image/*"), captureEnabled = true)

        testee.showFileChooser(mockFileChooserCallback, params)

        assertCommandIssued<Command.ShowFileChooser>()
    }

    @Test
    fun whenOnShowFileChooserWithAudioWildcardedTypeOnlyAndCaptureEnabledThenShowSoundRecorderCommandSent() {
        val params = buildFileChooserParams(acceptTypes = arrayOf("audio/*"), captureEnabled = true)

        testee.showFileChooser(mockFileChooserCallback, params)

        assertCommandIssued<Command.ShowSoundRecorder>()
    }

    @Test
    fun whenWebViewRefreshedThenBrowserErrorStateIsOmitted() {
        testee.onWebViewRefreshed()

        assertEquals(OMITTED, browserViewState().browserError)
    }

    @Test
    fun whenWebViewRefreshedWithErrorThenBrowserErrorStateIsLoading() {
        testee.onReceivedError(BAD_URL, exampleUrl, "ERROR_HOST_LOOKUP")
        testee.onWebViewRefreshed()

        assertEquals(LOADING, browserViewState().browserError)
    }

    @Test
    fun whenResetBrowserErrorThenBrowserErrorStateIsLoading() {
        testee.onReceivedError(BAD_URL, exampleUrl, "ERROR_HOST_LOOKUP")
        assertEquals(BAD_URL, browserViewState().browserError)
        testee.resetBrowserError()
        assertEquals(OMITTED, browserViewState().browserError)
    }

    @Test
    fun whenProcessJsCallbackMessageWebShareSendCommand() =
        runTest {
            val url = "someUrl"
            loadUrl(url)
            testee.processJsCallbackMessage(
                "myFeature",
                "webShare",
                "myId",
                JSONObject("""{ "my":"object"}"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.WebShareRequest> {
                assertEquals("object", this.data.params.getString("my"))
                assertEquals("myFeature", this.data.featureName)
                assertEquals("webShare", this.data.method)
                assertEquals("myId", this.data.id)
            }
        }

    @Test
    fun whenProcessJsCallbackMessagePermissionsQuerySendCommand() =
        runTest {
            val url = "someUrl"
            loadUrl(url)
            whenever(mockSitePermissionsManager.getPermissionsQueryResponse(eq(url), any(), any())).thenReturn(SitePermissionQueryResponse.Granted)
            testee.processJsCallbackMessage(
                "myFeature",
                "permissionsQuery",
                "myId",
                JSONObject("""{ "name":"somePermission"}"""),
                false,
            ) { "someUrl" }
            assertCommandIssued<Command.SendResponseToJs> {
                assertEquals("granted", this.data.params.getString("state"))
                assertEquals("myFeature", this.data.featureName)
                assertEquals("permissionsQuery", this.data.method)
                assertEquals("myId", this.data.id)
            }
        }

    @Test
    fun whenProcessJsCallbackMessagePageContextThenSendCommand() =
        runTest {
            val serializedContext = """{"title":"Example"}"""
            val data = JSONObject().apply { put("serializedPageData", serializedContext) }
            whenever(
                mockPageContextJSHelper.processPageContext(
                    eq(PAGE_CONTEXT_FEATURE_NAME),
                    eq("collectionResult"),
                    anyOrNull(),
                    eq("abc"),
                ),
            ).thenReturn(serializedContext)

            testee.processJsCallbackMessage(
                PAGE_CONTEXT_FEATURE_NAME,
                "collectionResult",
                "contextId",
                data,
                false,
            ) { "someUrl" }

            assertCommandIssued<Command.PageContextReceived> {
                assertEquals("abc", tabId)
                assertEquals(serializedContext, pageContext)
            }
        }

    @Test
    fun whenProcessJsCallbackMessagePageContextWithoutDataThenDoNotSendCommand() =
        runTest {
            whenever(
                mockPageContextJSHelper.processPageContext(
                    eq(PAGE_CONTEXT_FEATURE_NAME),
                    eq("collectionResult"),
                    anyOrNull(),
                    eq("abc"),
                ),
            ).thenReturn(null)

            testee.processJsCallbackMessage(
                PAGE_CONTEXT_FEATURE_NAME,
                "collectionResult",
                "contextId",
                JSONObject("""{ }"""),
                false,
            ) { "someUrl" }

            assertCommandNotIssued<Command.PageContextReceived>()
        }

    @Test
    fun whenPageContextHasUrlAndFaviconExistsThenEnrichedContextIncludesFavicon() =
        runTest {
            val serializedContext = """{"title":"Example","url":"https://example.com"}"""
            val enrichedContext = """{"title":"Example","url":"https://example.com","favicon":[{"href":"data:image/png;base64,abc","rel":"icon"}]}"""
            val data = JSONObject().apply { put("serializedPageData", serializedContext) }

            whenever(
                mockPageContextJSHelper.processPageContext(
                    eq(PAGE_CONTEXT_FEATURE_NAME),
                    eq("collectionResult"),
                    anyOrNull(),
                    eq("abc"),
                ),
            ).thenReturn(serializedContext)
            whenever(mockDuckChatJSHelper.enrichPageContextIfPossible(any(), eq(serializedContext))).thenReturn(enrichedContext)

            testee.processJsCallbackMessage(
                PAGE_CONTEXT_FEATURE_NAME,
                "collectionResult",
                "contextId",
                data,
                false,
            ) { "someUrl" }

            assertCommandIssued<Command.PageContextReceived> {
                val json = JSONObject(pageContext)
                assertTrue(json.has("favicon"))
                val faviconArray = json.getJSONArray("favicon")
                assertEquals(1, faviconArray.length())
                val faviconObj = faviconArray.getJSONObject(0)
                assertEquals("icon", faviconObj.getString("rel"))
                assertTrue(faviconObj.getString("href").startsWith("data:image/png;base64,"))
            }
        }

    @Test
    fun whenPageContextHasUrlButNoFaviconThenContextNotEnriched() =
        runTest {
            val serializedContext = """{"title":"Example","url":"https://example.com"}"""
            val data = JSONObject().apply { put("serializedPageData", serializedContext) }

            whenever(
                mockPageContextJSHelper.processPageContext(
                    eq(PAGE_CONTEXT_FEATURE_NAME),
                    eq("collectionResult"),
                    anyOrNull(),
                    eq("abc"),
                ),
            ).thenReturn(serializedContext)
            whenever(mockFaviconManager.loadFromDisk(any(), eq("https://example.com"))).thenReturn(null)

            testee.processJsCallbackMessage(
                PAGE_CONTEXT_FEATURE_NAME,
                "collectionResult",
                "contextId",
                data,
                false,
            ) { "someUrl" }

            assertCommandIssued<Command.PageContextReceived> {
                val json = JSONObject(pageContext)
                assertFalse(json.has("favicon"))
            }
        }

    @Test
    fun whenPageContextReceivedAndStorePageContextEnabledThenCacheInRepository() =
        runTest {
            fakeAndroidConfigBrowserFeature.storePageContext().setRawStoredState(State(enable = true))
            val serializedContext = """{"title":"Example","url":"https://example.com"}"""
            val data = JSONObject().apply { put("serializedPageData", serializedContext) }
            whenever(
                mockPageContextJSHelper.processPageContext(
                    eq(PAGE_CONTEXT_FEATURE_NAME),
                    eq("collectionResult"),
                    anyOrNull(),
                    eq("abc"),
                ),
            ).thenReturn(serializedContext)

            testee.processJsCallbackMessage(
                PAGE_CONTEXT_FEATURE_NAME,
                "collectionResult",
                "contextId",
                data,
                false,
            ) { "someUrl" }

            verify(mockTabPageContextRepository).storePageContext(
                eq("abc"),
                eq("https://example.com"),
                eq(serializedContext),
            )
        }

    @Test
    fun whenPageContextReceivedAndStorePageContextDisabledThenDoNotCache() =
        runTest {
            fakeAndroidConfigBrowserFeature.storePageContext().setRawStoredState(State(enable = false))
            val serializedContext = """{"title":"Example"}"""
            val data = JSONObject().apply { put("serializedPageData", serializedContext) }
            whenever(
                mockPageContextJSHelper.processPageContext(
                    eq(PAGE_CONTEXT_FEATURE_NAME),
                    eq("collectionResult"),
                    anyOrNull(),
                    eq("abc"),
                ),
            ).thenReturn(serializedContext)

            testee.processJsCallbackMessage(
                PAGE_CONTEXT_FEATURE_NAME,
                "collectionResult",
                "contextId",
                data,
                false,
            ) { "someUrl" }

            verify(mockTabPageContextRepository, never()).storePageContext(anyString(), anyString(), anyString())
        }

    @Test
    fun whenPageFinishedAndYouTubeShortcutPromptClaimedThenShowYouTubeShortcutPromptCommandIssued() =
        runTest {
            givenCurrentSite("https://m.youtube.com")
            whenever(mockYouTubeShortcutPrompt.claimPromptFor("https://m.youtube.com")).thenReturn(true)

            testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "https://m.youtube.com")

            assertCommandIssued<Command.ShowYouTubeShortcutPrompt>()
            appCoroutineTestScope.advanceUntilIdle()
            verify(mockYouTubeShortcutExperimentMetrics).onPromptShown()
        }

    @Test
    fun whenPageFinishedAndYouTubeShortcutPromptNotClaimedThenShowYouTubeShortcutPromptCommandNotIssued() =
        runTest {
            givenCurrentSite("https://example.com")
            whenever(mockYouTubeShortcutPrompt.claimPromptFor(any())).thenReturn(false)

            testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "https://example.com")

            assertCommandNotIssued<Command.ShowYouTubeShortcutPrompt>()
            appCoroutineTestScope.advanceUntilIdle()
            verify(mockYouTubeShortcutExperimentMetrics, never()).onPromptShown()
        }

    @Test
    fun whenYouTubeShortcutAddClickedThenAddHomeShortcutCommandIssuedForYouTube() =
        runTest {
            val bitmap: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)
            whenever(mockFaviconManager.loadFromDisk(any(), any())).thenReturn(bitmap)
            loadUrl("https://m.youtube.com/watch?v=abc", "YouTube")

            testee.onYouTubeShortcutAddClicked()

            assertCommandIssued<Command.AddHomeShortcut> {
                assertEquals(bitmap, this.icon)
                assertEquals("https://m.youtube.com", this.url)
                assertEquals("YouTube", this.title)
            }
        }

    @Test
    fun whenYouTubeShortcutAddClickedThenPromptCtaTappedMetricSent() =
        runTest {
            loadUrl("https://m.youtube.com/watch?v=abc", "YouTube")

            testee.onYouTubeShortcutAddClicked()
            appCoroutineTestScope.advanceUntilIdle()

            verify(mockYouTubeShortcutExperimentMetrics).onPromptCtaTapped()
        }

    @Test
    fun whenPageFinishedAndStorePageContextEnabledThenCollectPageContext() =
        runTest {
            fakeAndroidConfigBrowserFeature.storePageContext().setRawStoredState(State(enable = true))
            givenCurrentSite("https://example.com")
            val webViewNavState = WebViewNavigationState(mockStack, 100)

            testee.pageFinished(mockWebView, webViewNavState, "https://example.com")

            verify(mockPageContextJSHelper).collectPageContext(any(), any(), anyOrNull(), any())
        }

    @Test
    fun whenPageFinishedWithContextualSheetHiddenThenCollectWithoutReportingOutcome() =
        runTest {
            fakeAndroidConfigBrowserFeature.storePageContext().setRawStoredState(State(enable = true))
            givenCurrentSite("https://example.com")
            testee.onMainFrameLoadStarted(navigationId = 7L)

            testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "https://example.com")

            verify(mockPageContextJSHelper).collectPageContext(any(), eq(Trigger.NAVIGATION), eq(7L), eq(false))
        }

    @Test
    fun whenPageFinishedWithContextualSheetVisibleThenCollectReportingNavigationOutcome() =
        runTest {
            fakeAndroidConfigBrowserFeature.storePageContext().setRawStoredState(State(enable = true))
            givenCurrentSite("https://example.com")
            testee.onMainFrameLoadStarted(navigationId = 7L)
            testee.onDuckAiContextualSheetVisibilityChanged(true)

            testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "https://example.com")

            verify(mockPageContextJSHelper).collectPageContext(any(), eq(Trigger.NAVIGATION), eq(7L), eq(true))
        }

    @Test
    fun whenPageFinishedAndStorePageContextDisabledThenDoNotCollectPageContext() =
        runTest {
            fakeAndroidConfigBrowserFeature.storePageContext().setRawStoredState(State(enable = false))
            val webViewNavState = WebViewNavigationState(mockStack, 100)

            testee.pageFinished(mockWebView, webViewNavState, "https://example.com")

            verify(mockPageContextJSHelper, never()).collectPageContext(any(), any(), anyOrNull(), any())
        }

    @Test
    fun whenProcessJsCallbackMessageScreenLockNotEnabledDoNotSendCommand() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(false)
            testee.processJsCallbackMessage(
                "myFeature",
                "screenLock",
                "myId",
                JSONObject("""{ "my":"object"}"""),
                false,
            ) { "someUrl" }
            assertCommandNotIssued<Command.ScreenLock>()
        }

    @Test
    fun whenProcessJsCallbackMessageScreenLockEnabledSendCommand() =
        runTest {
            fakeAndroidConfigBrowserFeature.screenLock().setRawStoredState(State(enable = true))
            testee.processJsCallbackMessage(
                "myFeature",
                "screenLock",
                "myId",
                JSONObject("""{ "my":"object"}"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.ScreenLock> {
                assertEquals("object", this.data.params.getString("my"))
                assertEquals("myFeature", this.data.featureName)
                assertEquals("screenLock", this.data.method)
                assertEquals("myId", this.data.id)
            }
        }

    @Test
    fun whenProcessJsCallbackMessageScreenUnlockNotEnabledDoNotSendCommand() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(false)
            testee.processJsCallbackMessage(
                "myFeature",
                "screenUnlock",
                "myId",
                JSONObject("""{ "my":"object"}"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandNotIssued<Command.ScreenUnlock>()
        }

    @Test
    fun whenProcessJsCallbackMessageScreenUnlockEnabledSendCommand() =
        runTest {
            fakeAndroidConfigBrowserFeature.screenLock().setRawStoredState(State(enable = true))
            testee.processJsCallbackMessage(
                "myFeature",
                "screenUnlock",
                "myId",
                JSONObject("""{ "my":"object"}"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.ScreenUnlock>()
        }

    @Test
    fun whenProcessJsCallbackMessageUiLockChangedAndFeatureEnabledThenSendCommand() =
        runTest {
            fakeBrowserUiLockFeature.self().setRawStoredState(State(enable = true))
            testee.processJsCallbackMessage(
                BROWSER_UI_LOCK_FEATURE_NAME,
                "uiLockChanged",
                null,
                JSONObject("""{ "locked": true }"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.UiLockChanged> {
                assertTrue(this.locked)
            }
        }

    @Test
    fun whenProcessJsCallbackMessageUiLockChangedUnlockedAndFeatureEnabledThenSendCommand() =
        runTest {
            fakeBrowserUiLockFeature.self().setRawStoredState(State(enable = true))
            testee.processJsCallbackMessage(
                BROWSER_UI_LOCK_FEATURE_NAME,
                "uiLockChanged",
                null,
                JSONObject("""{ "locked": false }"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.UiLockChanged> {
                assertFalse(this.locked)
            }
        }

    @Test
    fun whenProcessJsCallbackMessageUiLockChangedAndFeatureDisabledThenDoNotSendCommand() =
        runTest {
            fakeBrowserUiLockFeature.self().setRawStoredState(State(enable = false))
            testee.processJsCallbackMessage(
                BROWSER_UI_LOCK_FEATURE_NAME,
                "uiLockChanged",
                null,
                JSONObject("""{ "locked": true }"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandNotIssued<Command.UiLockChanged>()
        }

    @Test
    fun whenProcessJsCallbackMessageUiLockChangedWithNullDataThenDefaultsToUnlocked() =
        runTest {
            fakeBrowserUiLockFeature.self().setRawStoredState(State(enable = true))
            testee.processJsCallbackMessage(
                BROWSER_UI_LOCK_FEATURE_NAME,
                "uiLockChanged",
                null,
                null,
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.UiLockChanged> {
                assertFalse(this.locked)
            }
        }

    @Test
    fun whenProcessJsCallbackMessageUiLockChangedWithMissingLockedFieldThenDefaultsToUnlocked() =
        runTest {
            fakeBrowserUiLockFeature.self().setRawStoredState(State(enable = true))
            testee.processJsCallbackMessage(
                BROWSER_UI_LOCK_FEATURE_NAME,
                "uiLockChanged",
                null,
                JSONObject("""{ "other": "value" }"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.UiLockChanged> {
                assertFalse(this.locked)
            }
        }

    @Test
    fun whenProcessJsCallbackMessageWithUnknownMethodForUiLockThenDoNotSendCommand() =
        runTest {
            fakeBrowserUiLockFeature.self().setRawStoredState(State(enable = true))
            testee.processJsCallbackMessage(
                BROWSER_UI_LOCK_FEATURE_NAME,
                "unknownMethod",
                null,
                JSONObject("""{ "locked": true }"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandNotIssued<Command.UiLockChanged>()
        }

    @Test
    fun whenProcessJsCallbackMessageGetUserPreferencesFromOverlayThenSendCommand() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "getUserValues",
                "id",
                data = null,
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.SendResponseToJs>()
        }

    @Test
    fun whenProcessJsCallbackMessageSetUserPreferencesDisabledFromDuckPlayerOverlayThenSendCommand() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "setUserValues",
                "id",
                JSONObject("""{ overlayInteracted: "true", privatePlayerMode: {disabled: {} }}"""),
                false,
                null,
            ) { "someUrl" }
            assertCommandIssued<Command.SendResponseToJs>()
            verify(mockDuckPlayer).setUserPreferences(any(), any())
            verify(mockPixel).fire(DUCK_PLAYER_SETTING_NEVER_OVERLAY_YOUTUBE)
        }

    @Test
    fun whenProcessJsCallbackMessageSetUserPreferencesEnabledFromDuckPlayerOverlayThenSendCommand() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "setUserValues",
                "id",
                JSONObject("""{ overlayInteracted: "true", privatePlayerMode: {enabled: {} }}"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.SendResponseToJs>()
            verify(mockDuckPlayer).setUserPreferences(any(), any())
            verify(mockPixel).fire(DUCK_PLAYER_SETTING_ALWAYS_OVERLAY_YOUTUBE)
        }

    @Test
    fun whenProcessJsCallbackMessageSetUserPreferencesFromDuckPlayerPageThenSendCommand() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            testee.processJsCallbackMessage(
                DUCK_PLAYER_PAGE_FEATURE_NAME,
                "setUserValues",
                "id",
                JSONObject("""{ overlayInteracted: "true", privatePlayerMode: {enabled: {} }}"""),
                false,
                null,
            ) { "someUrl" }
            assertCommandIssued<Command.SendResponseToDuckPlayer>()
            verify(mockDuckPlayer).setUserPreferences(true, "enabled")
            verify(mockPixel).fire(DUCK_PLAYER_SETTING_ALWAYS_DUCK_PLAYER)
        }

    @Test
    fun whenProcessJsCallbackMessageSendDuckPlayerPixelThenSendPixel() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "sendDuckPlayerPixel",
                "id",
                JSONObject("""{ pixelName: "pixel", params: {}}"""),
                false,
                null,
            ) { "someUrl" }
            verify(mockDuckPlayer).sendDuckPlayerPixel("pixel", mapOf())
        }

    @Test
    fun whenProcessJsCallbackMessageOpenDuckPlayerWithUrlAndOpenInNewTabOffThenNavigate() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(Off)
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "openDuckPlayer",
                "id",
                JSONObject("""{ href: "duck://player/1234" }"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Navigate>()
        }

    @Test
    fun whenProcessJsCallbackMessageOpenDuckPlayerWithUrlAndOpenInNewTabThenSetOrigin() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(Off)
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "openDuckPlayer",
                "id",
                JSONObject("""{ href: "duck://player/1234" }"""),
                false,
                null,
                { "someUrl" },
            )
            verify(mockDuckPlayer).setDuckPlayerOrigin(OVERLAY)
        }

    @Test
    fun whenProcessJsCallbackMessageOpenDuckPlayerWithDuckPlayerAlwaysEnabledUrlAndOpenInNewTabThenSetOrigin() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = Enabled))
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(Off)
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "openDuckPlayer",
                "id",
                JSONObject("""{ href: "duck://player/1234" }"""),
                false,
                null,
                { "someUrl" },
            )
            verify(mockDuckPlayer).setDuckPlayerOrigin(AUTO)
        }

    @Test
    fun whenProcessJsCallbackMessageOpenDuckPlayerWithUrlAndOpenInNewTabUnavailableThenNavigate() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(Unavailable)
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "openDuckPlayer",
                "id",
                JSONObject("""{ href: "duck://player/1234" }"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Navigate>()
        }

    @Test
    fun whenProcessJsCallbackMessageOpenDuckPlayerWithUrlAndOpenInNewTabOnThenOpenInNewTab() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(On)
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "openDuckPlayer",
                "id",
                JSONObject("""{ href: "duck://player/1234" }"""),
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.OpenInNewTab>()
        }

    @Test
    fun whenProcessJsCallbackMessageOpenDuckPlayerWithUrlAndOpenInNewTabOnWithCustomTabThenNavigate() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(On)
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "openDuckPlayer",
                "id",
                JSONObject("""{ href: "duck://player/1234" }"""),
                true,
            ) { "someUrl" }
            assertCommandIssued<Navigate>()
        }

    @Test
    fun whenProcessJsCallbackMessageOpenDuckPlayerWithoutUrlThenDoNotNavigate() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.shouldOpenDuckPlayerInNewTab()).thenReturn(On)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "openDuckPlayer",
                "id",
                null,
                false,
            ) { "someUrl" }
            assertCommandNotIssued<Navigate>()
        }

    @Test
    fun whenJsCallbackMessageInitialSetupFromOverlayThenSendResponseToJs() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            testee.processJsCallbackMessage(
                DUCK_PLAYER_FEATURE_NAME,
                "initialSetup",
                "id",
                null,
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.SendResponseToJs>()
        }

    @Test
    fun whenJsCallbackMessageInitialSetupFromDuckPlayerPageThenSendResponseToDuckPlayer() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getUserPreferences()).thenReturn(UserPreferences(overlayInteracted = true, privatePlayerMode = AlwaysAsk))
            testee.processJsCallbackMessage(
                DUCK_PLAYER_PAGE_FEATURE_NAME,
                "initialSetup",
                "id",
                null,
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.SendResponseToDuckPlayer>()
        }

    @Test
    fun whenJsCallbackMessageOpenSettingsThenOpenSettings() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            testee.processJsCallbackMessage(
                DUCK_PLAYER_PAGE_FEATURE_NAME,
                "openSettings",
                "id",
                null,
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.OpenDuckPlayerSettings>()
        }

    @Test
    fun whenJsCallbackMessageOpenInfoThenOpenInfo() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(mockDuckPlayer.getDuckPlayerState()).thenReturn(ENABLED)

            testee.processJsCallbackMessage(
                DUCK_PLAYER_PAGE_FEATURE_NAME,
                "openInfo",
                "id",
                null,
                false,
                null,
                { "someUrl" },
            )
            assertCommandIssued<Command.OpenDuckPlayerPageInfo>()
        }

    @Test
    fun whenPageIsChangedWithHttpError400ThenUpdateCountPixelCalledForWebViewReceivedHttpError400Daily() =
        runTest {
            testee.recordHttpErrorCode(statusCode = 400, url = "example2.com")

            verify(mockHttpErrorPixels).updateCountPixel(HttpErrorPixelName.WEBVIEW_RECEIVED_HTTP_ERROR_400_DAILY)
        }

    @Test
    fun whenPageIsChangedWithHttpError4XXThenUpdateCountPixelCalledForWebViewReceivedHttpError4XXDaily() =
        runTest {
            testee.recordHttpErrorCode(statusCode = 403, url = "example2.com")

            verify(mockHttpErrorPixels).updateCountPixel(HttpErrorPixelName.WEBVIEW_RECEIVED_HTTP_ERROR_4XX_DAILY)
            verify(mockHttpErrorPixels, never()).updateCountPixel(HttpErrorPixelName.WEBVIEW_RECEIVED_HTTP_ERROR_400_DAILY)
        }

    @Test
    fun whenPageIsChangedWithHttpError5XXThenUpdate5xxCountPixelCalledForWebViewReceivedHttpError5XXDaily() =
        runTest {
            testee.recordHttpErrorCode(statusCode = 504, url = "example2.com")

            verify(mockHttpErrorPixels).update5xxCountPixel(HttpErrorPixelName.WEBVIEW_RECEIVED_HTTP_ERROR_5XX_DAILY, 504)
        }

    @Test
    fun whenRefreshIsTriggeredByUserThenIncrementRefreshCount() =
        runTest {
            val url = exampleUrl
            givenCurrentSite(url)

            testee.onRefreshRequested(triggeredByUser = false)
            verify(mockBrokenSitePrompt, never()).pageRefreshed(any())

            testee.onRefreshRequested(triggeredByUser = true)
            verify(mockBrokenSitePrompt).pageRefreshed(url.toUri())
        }

    @Test
    fun whenUserRefreshesAndNavigationUrlAvailableThenRecordNavigationUrl() =
        runTest {
            val siteUrl = "https://previous.example"
            val currentUrl = "https://current.example"
            givenCurrentSite(siteUrl)
            testee.navigationStateChanged(
                buildWebNavigation(
                    originalUrl = currentUrl,
                    currentUrl = currentUrl,
                ),
            )

            testee.onRefreshRequested(triggeredByUser = true)

            verify(mockBrokenSitePrompt).pageRefreshed(currentUrl.toUri())
        }

    @Test
    fun whenOnlyChangeInUrlIsHttpsUpgradeNakedDomainRedirectOrTrailingSlashThenConsiderSameForExternalLaunch() =
        runTest {
            val urlA = "https://example.com"
            val urlB = "http://www.example.com"
            val urlC = "https://www.example.com/"
            val urlD = "http://www.example.com/path/"

            assertTrue(testee.urlUnchangedForExternalLaunchPurposes(urlA, urlB))
            assertTrue(testee.urlUnchangedForExternalLaunchPurposes(urlB, urlC))
            assertTrue(testee.urlUnchangedForExternalLaunchPurposes(urlA, urlC))
            assertFalse(testee.urlUnchangedForExternalLaunchPurposes(urlC, urlD))
        }

    @Test
    fun whenPrivacyProtectionsAreToggledThenCorrectPixelsAreSent() =
        runTest {
            whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(false)
            loadUrl("http://www.example.com/home.html")
            testee.onPrivacyProtectionMenuClicked()
            whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(true)
            testee.onPrivacyProtectionMenuClicked()

            verify(mockPixel).fire(AppPixelName.BROWSER_MENU_ALLOWLIST_ADD, type = Count)
            verify(mockPixel).fire(AppPixelName.BROWSER_MENU_ALLOWLIST_REMOVE, type = Count)
            assertEquals(1, protectionTogglePlugin.toggleOff)
            assertEquals(1, protectionTogglePlugin.toggleOn)
        }

    @Test
    fun whenHomeShownAndFaviconPromptShouldShowAndFavouritesIsNotEmptyThenShowFaviconsPromptCommandSent() =
        runTest {
            whenever(mockFaviconFetchingPrompt.shouldShow()).thenReturn(true)
            whenever(mockSavedSitesRepository.hasFavorites()).thenReturn(true)

            testee.onHomeShown()

            assertCommandIssued<Command.ShowFaviconsPrompt>()
        }

    @Test
    fun whenHomeShownAndFaviconPromptShouldShowAndFavouritesIsEmptyThenShowFaviconsPromptCommandNotSent() =
        runTest {
            whenever(mockFaviconFetchingPrompt.shouldShow()).thenReturn(true)
            whenever(mockSavedSitesRepository.hasFavorites()).thenReturn(false)

            testee.onHomeShown()

            assertCommandNotIssued<Command.ShowFaviconsPrompt>()
        }

    @Test
    fun whenHomeShownAndFaviconPromptShouldNotShowAndFavouritesIsNotEmptyThenShowFaviconsPromptCommandNotSent() =
        runTest {
            whenever(mockFaviconFetchingPrompt.shouldShow()).thenReturn(false)
            whenever(mockSavedSitesRepository.hasFavorites()).thenReturn(true)

            testee.onHomeShown()

            assertCommandNotIssued<Command.ShowFaviconsPrompt>()
        }

    @Test
    fun whenHomeShownAndFaviconPromptShouldNotShowAndFavouritesEmptyThenShowFaviconsPromptCommandNotSent() =
        runTest {
            whenever(mockFaviconFetchingPrompt.shouldShow()).thenReturn(false)
            whenever(mockSavedSitesRepository.hasFavorites()).thenReturn(false)

            testee.onHomeShown()

            assertCommandNotIssued<Command.ShowFaviconsPrompt>()
        }

    @Test
    fun whenAllowBypassSSLCertificatesFeatureDisabledThenSSLCertificateErrorsAreIgnored() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(false)

        val url = exampleUrl
        givenCurrentSite(url)

        val certificate = aRSASslCertificate()
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, certificate, url), EXPIRED, url)
        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        assertCommandNotIssued<Command.ShowSSLError>()
    }

    @Test
    fun whenSslCertificateIssueReceivedForLoadingSiteThenShowSslWarningCommandSentAndViewStatesUpdated() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)

        val url = exampleUrl
        givenCurrentSite(url)

        val certificate = aRSASslCertificate()
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, certificate, url), EXPIRED, url)
        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        assertCommandIssued<Command.ShowSSLError>()

        assertEquals(EXPIRED, browserViewState().sslError)
        assertEquals(false, browserViewState().showPrivacyShield.isEnabled())
        assertEquals(false, loadingViewState().isLoading)
        assertFalse(browserViewState().isNewTabPageShowing)
    }

    @Test
    fun whenPageStartsLateUnderSslWarningThenWarningStays() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        val url = exampleUrl
        givenCurrentSite(url)
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, aRSASslCertificate(), url), EXPIRED, url)
        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        assertFalse(browserViewState().browserShowing)
        assertEquals(EXPIRED, browserViewState().sslError)
    }

    @Test
    fun whenSslWarningProceededAndPageStartsThenBrowserShows() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        val url = exampleUrl
        givenCurrentSite(url)
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, aRSASslCertificate(), url), EXPIRED, url)
        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        testee.onSSLCertificateWarningAction(Action.Proceed, url, false)
        testee.pageStarted(WebViewNavigationState(mockStack), emptyList())

        assertTrue(browserViewState().browserShowing)
        assertEquals(NONE, browserViewState().sslError)
    }

    @Test
    fun whenSslCertificateIssueReceivedForAnotherSiteThenShowSslWarningCommandNotSentAndViewStatesNotUpdated() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        val url = exampleUrl
        givenCurrentSite(url)

        val certificate = aRSASslCertificate()
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, certificate, url), EXPIRED, "another.com")
        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        assertCommandNotIssued<Command.ShowSSLError>()

        assertEquals(NONE, browserViewState().sslError)
    }

    @Test
    fun whenInFreshStartAndSslCertificateIssueReceivedThenShowSslWarningCommandSentAndViewStatesUpdated() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            val url = exampleUrl
            val site: Site = mock()
            whenever(site.url).thenReturn(url)
            whenever(site.nextUrl).thenReturn(null)
            val siteLiveData = MutableLiveData<Site>()
            siteLiveData.value = site

            val certificate = aRSASslCertificate()
            val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, certificate, url), EXPIRED, url)
            testee.onReceivedSslError(aHandler(), sslErrorResponse)

            assertCommandIssued<Command.ShowSSLError>()

            assertEquals(EXPIRED, browserViewState().sslError)
            assertEquals(false, browserViewState().showPrivacyShield.isEnabled())
            assertEquals(false, loadingViewState().isLoading)
        }

    @Test
    fun whenSslCertificateBypassedThenUrlAddedToRepository() {
        val url = exampleUrl

        testee.onSSLCertificateWarningAction(Action.Proceed, url, false)

        verify(mockBypassedSSLCertificatesRepository).add(url)

        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_PROCEED_PRESSED)
    }

    @Test
    fun whenSslCertificateActionShownThenPixelsFired() {
        val url = exampleUrl

        testee.onSSLCertificateWarningAction(Action.Shown(EXPIRED), url, false)
        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_EXPIRED_SHOWN)

        testee.onSSLCertificateWarningAction(Action.Shown(WRONG_HOST), url, false)
        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_WRONG_HOST_SHOWN)

        testee.onSSLCertificateWarningAction(Action.Shown(UNTRUSTED_HOST), url, false)
        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_UNTRUSTED_SHOWN)

        testee.onSSLCertificateWarningAction(Action.Shown(GENERIC), url, false)
        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_GENERIC_SHOWN)
    }

    @Test
    fun whenSslCertificateActionAdvanceThenPixelsFired() {
        val url = exampleUrl
        testee.onSSLCertificateWarningAction(Action.Advance, url, false)

        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_ADVANCED_PRESSED)
    }

    @Test
    fun whenSslCertificateActionLeaveSiteThenPixelsFiredAndViewStatesUpdated() {
        val url = exampleUrl
        testee.onSSLCertificateWarningAction(Action.LeaveSite, url, false)

        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_CLOSE_PRESSED)
        assertEquals(NONE, browserViewState().sslError)
    }

    @Test
    fun whenSslCertificateActionLeaveSiteAndCustomTabThenClose() {
        val url = exampleUrl
        testee.onSSLCertificateWarningAction(Action.LeaveSite, url, true)

        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_CLOSE_PRESSED)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it is Command.CloseCustomTab })
    }

    @Test
    fun whenSslCertificateActionLeaveSiteAndCustomTabFalseThenHideSSLError() {
        val url = exampleUrl
        testee.onSSLCertificateWarningAction(Action.LeaveSite, url, false)

        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_CLOSE_PRESSED)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it is Command.HideSSLError })
    }

    @Test
    fun whenMaliciousSiteActionLeaveSiteAndCustomTabThenClose() {
        val url = exampleUrl.toUri()
        testee.onMaliciousSiteUserAction(LeaveSite, url, MALWARE, true)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it is Command.CloseCustomTab })
    }

    @Test
    fun whenMaliciousSiteActionLeaveSiteAndCustomTabFalseThenHideSSLError() {
        val url = exampleUrl.toUri()
        testee.onMaliciousSiteUserAction(LeaveSite, url, MALWARE, false)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it is Command.EscapeMaliciousSite })
    }

    @Test
    fun whenSslCertificateActionProceedThenPixelsFiredAndViewStatesUpdated() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        val url = exampleUrl
        val certificate = aRSASslCertificate()
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, certificate, url), EXPIRED, url)

        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        testee.onSSLCertificateWarningAction(Action.Proceed, url, false)

        assertCommandNotIssued<Command.HideSSLError>()
        verify(mockPixel).fire(AppPixelName.SSL_CERTIFICATE_WARNING_PROCEED_PRESSED)
        verify(mockBypassedSSLCertificatesRepository).add(url)
        assertEquals(NONE, browserViewState().sslError)
        assertEquals(true, browserViewState().browserShowing)
    }

    @Test
    fun whenWebViewRefreshedThenSSLErrorStateIsNone() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        val url = exampleUrl
        val certificate = aRSASslCertificate()
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, certificate, url), EXPIRED, url)

        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        testee.onWebViewRefreshed()

        assertEquals(NONE, browserViewState().sslError)
    }

    @Test
    fun whenNewPageForSameOriginThenCertificateIsPreserved() = runTest {
        fakeAndroidConfigBrowserFeature.preserveCertificateOnSameOrigin().setRawStoredState(State(enable = true))
        val certificate = aRSASslCertificate()
        loadUrl("https://m.youtube.com/gaming")
        testee.onCertificateReceived(certificate)

        // In-page navigation that WebView reports as a new page (originalUrl changed) on the same origin
        testee.navigationStateChanged(
            buildWebNavigation(originalUrl = "https://m.youtube.com/", currentUrl = "https://m.youtube.com/"),
        )

        assertEquals(certificate, testee.siteLiveData.value?.certificate)
    }

    @Test
    fun whenNewPageForDifferentOriginThenCertificateIsNotPreserved() = runTest {
        fakeAndroidConfigBrowserFeature.preserveCertificateOnSameOrigin().setRawStoredState(State(enable = true))
        val certificate = aRSASslCertificate()
        loadUrl("https://m.youtube.com/gaming")
        testee.onCertificateReceived(certificate)

        testee.navigationStateChanged(
            buildWebNavigation(originalUrl = "https://www.example.com/", currentUrl = "https://www.example.com/"),
        )

        assertNull(testee.siteLiveData.value?.certificate)
    }

    @Test
    fun whenNewPageForSameOriginAndFeatureDisabledThenCertificateIsNotPreserved() = runTest {
        fakeAndroidConfigBrowserFeature.preserveCertificateOnSameOrigin().setRawStoredState(State(enable = false))
        val certificate = aRSASslCertificate()
        loadUrl("https://m.youtube.com/gaming")
        testee.onCertificateReceived(certificate)

        testee.navigationStateChanged(
            buildWebNavigation(originalUrl = "https://m.youtube.com/", currentUrl = "https://m.youtube.com/"),
        )

        assertNull(testee.siteLiveData.value?.certificate)
    }

    @Test
    fun whenResetSSLErrorThenBrowserErrorStateIsLoading() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        val url = exampleUrl
        val certificate = aRSASslCertificate()
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, certificate, url), EXPIRED, url)

        testee.onReceivedSslError(aHandler(), sslErrorResponse)
        assertEquals(EXPIRED, browserViewState().sslError)

        testee.refreshBrowserError()
        assertEquals(NONE, browserViewState().sslError)
    }

    @Test
    fun whenRecoveringFromWarningPageAndBrowserShouldShowThenViewStatesUpdated() {
        testee.recoverFromWarningPage(true)

        assertEquals(NONE, browserViewState().sslError)
        assertEquals(true, browserViewState().browserShowing)
    }

    @Test
    fun whenRecoveringFromWarningPageAndBrowserShouldNotShowThenViewStatesUpdated() =
        runTest {
            testee.recoverFromWarningPage(false)

            assertEquals(NONE, browserViewState().sslError)
            assertEquals(false, browserViewState().browserShowing)
            assertEquals(false, browserViewState().showPrivacyShield.isEnabled())

            assertEquals(false, loadingViewState().isLoading)

            assertEquals("", omnibarViewState().omnibarText)
            assertEquals(true, omnibarViewState().forceExpand)
        }

    fun aHandler(): SslErrorHandler {
        val handler =
            mock<SslErrorHandler>().apply {
            }
        return handler
    }

    private fun aRSASslCertificate(): SslCertificate {
        val certificate =
            mock<X509Certificate>().apply {
                val key =
                    mock<RSAPublicKey>().apply {
                        whenever(this.algorithm).thenReturn("rsa")
                        whenever(this.modulus).thenReturn(BigInteger("1"))
                    }
                whenever(this.publicKey).thenReturn(key)
            }
        return mock<SslCertificate>().apply {
            whenever(x509Certificate).thenReturn(certificate)
        }
    }

    @Test
    fun whenTrackersBlockedCtaShownWithBrowserShowingThenPrivacyShieldIsHighlighted() =
        runTest {
            val cta =
                DaxTrackersBlockedContextualCta(
                    onboardingStore = mockOnboardingStore,
                    appInstallStore = mockAppInstallStore,
                    trackers = emptyList(),
                    settingsDataStore = mockSettingsDataStore,
                    isLightTheme = true,
                    deviceInfo = mockDeviceInfo,
                )
            testee.ctaViewState.value = ctaViewState().copy(cta = cta)
            testee.browserViewState.value = browserViewState().copy(browserShowing = true, maliciousSiteBlocked = false)

            testee.onOnboardingDaxTypingAnimationFinished()

            assertTrue(browserViewState().showPrivacyShield.isHighlighted())
        }

    @Test
    fun whenTrackersBlockedCtaShownWithMaliciousSiteBlockedThenPrivacyShieldIsNotHighlighted() =
        runTest {
            val cta =
                DaxTrackersBlockedContextualCta(
                    onboardingStore = mockOnboardingStore,
                    appInstallStore = mockAppInstallStore,
                    trackers = emptyList(),
                    settingsDataStore = mockSettingsDataStore,
                    isLightTheme = true,
                    deviceInfo = mockDeviceInfo,
                )
            testee.ctaViewState.value = ctaViewState().copy(cta = cta)
            testee.browserViewState.value = browserViewState().copy(browserShowing = false, maliciousSiteBlocked = true)

            testee.onOnboardingDaxTypingAnimationFinished()

            assertFalse(browserViewState().showPrivacyShield.isHighlighted())
        }

    @Test
    fun givenTrackersBlockedCtaShownWhenLaunchingTabSwitcherThenCtaIsDismissed() =
        runTest {
            val cta =
                DaxTrackersBlockedContextualCta(
                    onboardingStore = mockOnboardingStore,
                    appInstallStore = mockAppInstallStore,
                    trackers = emptyList(),
                    settingsDataStore = mockSettingsDataStore,
                    isLightTheme = true,
                    deviceInfo = mockDeviceInfo,
                )
            testee.ctaViewState.value = ctaViewState().copy(cta = cta)

            testee.userLaunchingTabSwitcher(Omnibar.ViewMode.Browser(exampleUrl), false)

            verify(mockDismissedCtaDao).insert(DismissedCta(cta.ctaId))
        }

    @Test
    fun givenTrackersBlockedCtaShownWhenUserRequestOpeningNewTabThenCtaIsDismissed() =
        runTest {
            val cta =
                DaxTrackersBlockedContextualCta(
                    onboardingStore = mockOnboardingStore,
                    appInstallStore = mockAppInstallStore,
                    trackers = emptyList(),
                    settingsDataStore = mockSettingsDataStore,
                    isLightTheme = true,
                    deviceInfo = mockDeviceInfo,
                )
            testee.ctaViewState.value = ctaViewState().copy(cta = cta)

            testee.onNewTabMenuItemClicked()

            verify(mockDismissedCtaDao).insert(DismissedCta(cta.ctaId))
        }

    @Test
    fun whenUserDismissDaxTrackersBlockedDialogThenFinishPrivacyShieldPulse() {
        val cta =
            DaxTrackersBlockedContextualCta(
                onboardingStore = mockOnboardingStore,
                appInstallStore = mockAppInstallStore,
                trackers = emptyList(),
                settingsDataStore = mockSettingsDataStore,
                isLightTheme = true,
                deviceInfo = mockDeviceInfo,
            )
        setCta(cta)

        testee.onUserDismissedCta(cta)
        assertFalse(browserViewState().showPrivacyShield.isHighlighted())
    }

    @Test
    fun givenOnboardingCtaShownWhenUserSubmittedQueryThenDismissCta() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        val cta = DaxSerpContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = CtaViewState(cta = cta)

        testee.onUserSubmittedQuery("foo")

        assertCommandIssued<HideOnboardingDaxDialog> {
            assertEquals(cta, this.onboardingCta)
        }
    }

    @Test
    fun givenRequestSubmittedFromBookmarkThenCorrectQueryOriginSetInBrowserViewState() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null, FromBookmark)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo", queryOrigin = FromBookmark)

        assertEquals(testee.browserViewState.value?.lastQueryOrigin, FromBookmark)
    }

    @Test
    fun givenRequestSubmittedFromUserThenCorrectQueryOriginSetInBrowserViewState() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")

        testee.onUserSubmittedQuery("foo")

        assertEquals(testee.browserViewState.value?.lastQueryOrigin, FromUser)
    }

    @Test
    fun whenTypedDuckAiUrlSubmittedFromUserAndDuckAiEnabledThenDirectNavigationPixelsFireWithEnabledTrue() {
        whenever(mockOmnibarConverter.convertQueryToUrl("duck.ai", null, FromUser)).thenReturn("https://duck.ai/")
        whenever(mockDuckChat.isEnabled()).thenReturn(true)

        testee.onUserSubmittedQuery("duck.ai", queryOrigin = FromUser)

        verify(mockPixel).fire(
            AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_COUNT,
            parameters = mapOf("duck_ai_enabled" to "true", "input_screen_enabled" to "false"),
        )
        verify(mockPixel).fire(
            AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_DAILY,
            parameters = mapOf("duck_ai_enabled" to "true", "input_screen_enabled" to "false"),
            type = Daily(),
        )
        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.DIRECT_URL, opensNewTab = false, hasPrompt = false)
    }

    @Test
    fun whenTypedDuckAiUrlWithNonBlankQueryAndPromptSubmittedThenReportsDirectUrlEntryWithPrompt() {
        val typedUrl = "https://duck.ai/chat?duckai=5&q=Hello&prompt=1"
        whenever(mockOmnibarConverter.convertQueryToUrl(typedUrl, null, FromUser)).thenReturn(typedUrl)

        testee.onUserSubmittedQuery(typedUrl, queryOrigin = FromUser)

        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.DIRECT_URL, opensNewTab = false, hasPrompt = true)
    }

    @Test
    fun whenTypedDuckAiUrlWithPromptButNoQuerySubmittedThenReportsDirectUrlEntryWithoutPrompt() {
        val typedUrl = "https://duck.ai/chat?duckai=5&prompt=1"
        whenever(mockOmnibarConverter.convertQueryToUrl(typedUrl, null, FromUser)).thenReturn(typedUrl)

        testee.onUserSubmittedQuery(typedUrl, queryOrigin = FromUser)

        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.DIRECT_URL, opensNewTab = false, hasPrompt = false)
    }

    @Test
    fun whenTypedDuckAiUrlWithQueryButNoPromptParameterSubmittedThenReportsDirectUrlEntryWithoutPrompt() {
        val typedUrl = "https://duck.ai/chat?duckai=5&q=Hello"
        whenever(mockOmnibarConverter.convertQueryToUrl(typedUrl, null, FromUser)).thenReturn(typedUrl)

        testee.onUserSubmittedQuery(typedUrl, queryOrigin = FromUser)

        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.DIRECT_URL, opensNewTab = false, hasPrompt = false)
    }

    @Test
    fun whenTypedDuckAiUrlSubmittedWithInputScreenEnabledThenDirectNavigationPixelCarriesCapability() {
        mockInputModeCapability.value = NativeInputState.InputMode.SEARCH_AND_DUCK_AI
        whenever(mockOmnibarConverter.convertQueryToUrl("duck.ai", null, FromUser)).thenReturn("https://duck.ai/")
        whenever(mockDuckChat.isEnabled()).thenReturn(true)

        testee.onUserSubmittedQuery("duck.ai", queryOrigin = FromUser)

        verify(mockPixel).fire(
            AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_COUNT,
            parameters = mapOf("duck_ai_enabled" to "true", "input_screen_enabled" to "true"),
        )
    }

    @Test
    fun whenTypedDuckAiUrlWithUppercaseHostThenDirectNavigationPixelsFire() {
        whenever(mockOmnibarConverter.convertQueryToUrl("Duck.ai", null, FromUser)).thenReturn("https://Duck.ai/")
        whenever(mockDuckChat.isEnabled()).thenReturn(true)

        testee.onUserSubmittedQuery("Duck.ai", queryOrigin = FromUser)

        verify(mockPixel).fire(
            AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_COUNT,
            parameters = mapOf("duck_ai_enabled" to "true", "input_screen_enabled" to "false"),
        )
    }

    @Test
    fun whenTypedDuckAiUrlSubmittedFromUserAndDuckAiDisabledThenDirectNavigationPixelsFireWithEnabledFalse() {
        whenever(mockOmnibarConverter.convertQueryToUrl("duck.ai", null, FromUser)).thenReturn("https://duck.ai/")
        whenever(mockDuckChat.isEnabled()).thenReturn(false)

        testee.onUserSubmittedQuery("duck.ai", queryOrigin = FromUser)

        verify(mockPixel).fire(
            AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_COUNT,
            parameters = mapOf("duck_ai_enabled" to "false", "input_screen_enabled" to "false"),
        )
        verify(mockPixel).fire(
            AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_DAILY,
            parameters = mapOf("duck_ai_enabled" to "false", "input_screen_enabled" to "false"),
            type = Daily(),
        )
    }

    @Test
    fun whenTypedNonDuckAiUrlSubmittedFromUserThenDirectNavigationPixelsDoNotFire() {
        whenever(mockOmnibarConverter.convertQueryToUrl("example.com", null, FromUser)).thenReturn("https://example.com/")

        testee.onUserSubmittedQuery("example.com", queryOrigin = FromUser)

        verify(mockPixel, never()).fire(eq(AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_COUNT), any(), any(), any())
        verify(mockPixel, never()).fire(eq(AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_DAILY), any(), any(), any())
    }

    @Test
    fun whenDuckAiUrlSubmittedFromBookmarkThenDirectNavigationPixelsDoNotFire() {
        whenever(mockOmnibarConverter.convertQueryToUrl("duck.ai", null, FromBookmark)).thenReturn("https://duck.ai/")

        testee.onUserSubmittedQuery("duck.ai", queryOrigin = FromBookmark)

        verify(mockPixel, never()).fire(eq(AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_COUNT), any(), any(), any())
        verify(mockPixel, never()).fire(eq(AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_DAILY), any(), any(), any())
    }

    @Test
    fun whenTypedDuckComPairingUrlThenSyncPairingLaunchesInsteadOfNavigating() {
        whenever(mockOmnibarConverter.convertQueryToUrl("duck.com/pair", null, FromUser)).thenReturn("https://duck.com/pair")
        whenever(mockSyncUrlIdentifier.shouldOpenSyncPairing("https://duck.com/pair")).thenReturn(true)

        testee.onUserSubmittedQuery("duck.com/pair", queryOrigin = FromUser)

        assertCommandIssued<Command.LaunchSyncPairing> { assertEquals("typed_url_duck_com", launchSource) }
        assertCommandNotIssued<Navigate>()
    }

    @Test
    fun whenTypedDuckAiPairingUrlThenSyncPairingLaunchesInsteadOfDuckAi() {
        whenever(mockOmnibarConverter.convertQueryToUrl("duck.ai/pair", null, FromUser)).thenReturn("https://duck.ai/pair")
        whenever(mockSyncUrlIdentifier.shouldOpenSyncPairing("https://duck.ai/pair")).thenReturn(true)
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink)

        testee.onUserSubmittedQuery("duck.ai/pair", queryOrigin = FromUser)

        assertCommandIssued<Command.LaunchSyncPairing> { assertEquals("typed_url_duck_ai", launchSource) }
        verify(mockDuckChat, never()).openDuckChat(any())
        verify(mockPixel, never()).fire(eq(AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_COUNT), any(), any(), any())
    }

    @Test
    fun whenUrlSubmittedFromBookmarkThenSyncPairingIsNotChecked() {
        whenever(mockOmnibarConverter.convertQueryToUrl("duck.com/pair", null, FromBookmark)).thenReturn("https://duck.com/pair")

        testee.onUserSubmittedQuery("duck.com/pair", queryOrigin = FromBookmark)

        verify(mockSyncUrlIdentifier, never()).shouldOpenSyncPairing(any())
        assertCommandNotIssued<Command.LaunchSyncPairing>()
    }

    @Test
    fun whenUrlSubmittedFromAutocompleteThenSyncPairingIsNotChecked() {
        val autocomplete = FromAutocomplete(isNav = true)
        whenever(mockOmnibarConverter.convertQueryToUrl("duck.com/pair", null, autocomplete)).thenReturn("https://duck.com/pair")

        testee.onUserSubmittedQuery("duck.com/pair", queryOrigin = autocomplete)

        verify(mockSyncUrlIdentifier, never()).shouldOpenSyncPairing(any())
        assertCommandNotIssued<Command.LaunchSyncPairing>()
    }

    @Test
    fun givenSuggestedSearchesDialogShownWhenUserSubmittedQueryThenCustomSearchPixelIsSent() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        val cta = DaxTryASearchBubbleCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = CtaViewState(cta = cta)

        testee.onUserSubmittedQuery("foo")

        verify(mockPixel).fire(ONBOARDING_SEARCH_CUSTOM, type = Unique())
    }

    @Test
    fun givenBrandDesignUpdateSearchDialogShownWhenUserSubmittedQueryThenCustomSearchPixelIsSent() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        val cta = DaxTryASearchBubbleCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = CtaViewState(cta = cta)

        testee.onUserSubmittedQuery("foo")

        verify(mockPixel).fire(ONBOARDING_SEARCH_CUSTOM, type = Unique())
    }

    @Test
    fun givenSuggestedSitesDialogShownWhenUserSubmittedQueryThenCustomSitePixelIsSent() {
        whenever(mockOmnibarConverter.convertQueryToUrl("foo", null)).thenReturn("foo.com")
        val cta = DaxVisitSiteOptionsBubbleCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = CtaViewState(cta = cta)

        testee.onUserSubmittedQuery("foo")

        verify(mockPixel).fire(ONBOARDING_VISIT_SITE_CUSTOM, type = Unique())
    }

    @Test
    fun whenOnStartPrintThenIsPrintingTrue() {
        testee.onStartPrint()
        assertTrue(browserViewState().isPrinting)
        assertTrue(testee.isPrinting())
    }

    @Test
    fun whenOnFinishPrintThenIsPrintingFalse() {
        testee.onFinishPrint()
        assertFalse(browserViewState().isPrinting)
        assertFalse(testee.isPrinting())
    }

    @Test
    fun whenOnFavoriteAddedThePixelFired() {
        testee.onFavoriteAdded()

        verify(mockPixel).fire(SavedSitesPixelName.EDIT_BOOKMARK_ADD_FAVORITE_TOGGLED)
    }

    @Test
    fun whenOnFavoriteRemovedThePixelFired() {
        testee.onFavoriteRemoved()

        verify(mockPixel).fire(SavedSitesPixelName.EDIT_BOOKMARK_REMOVE_FAVORITE_TOGGLED)
    }

    @Test
    fun whenOnSavedSiteDeleteCancelledThenPixelFired() {
        testee.onSavedSiteDeleteCancelled()

        verify(mockPixel).fire(SavedSitesPixelName.EDIT_BOOKMARK_DELETE_BOOKMARK_CANCELLED)
    }

    @Test
    fun whenOnSavedSiteDeleteRequestedThenPixelFired() {
        testee.onSavedSiteDeleteRequested()

        verify(mockPixel).fire(SavedSitesPixelName.EDIT_BOOKMARK_DELETE_BOOKMARK_CLICKED)
    }

    @Test
    fun whenUserLaunchingTabSwitcherThenLaunchTabSwitcherCommandSentAndPixelFired() =
        runTest {
            val tabCount = "61-80"
            val active7d = "21+"
            val inactive1w = "11-20"
            val inactive2w = "6-10"
            val inactive3w = "0"

            whenever(mockTabStatsBucketing.getNumberOfOpenTabs()).thenReturn(tabCount)
            whenever(mockTabStatsBucketing.getTabsActiveLastWeek()).thenReturn(active7d)
            whenever(mockTabStatsBucketing.getTabsActiveOneWeekAgo()).thenReturn(inactive1w)
            whenever(mockTabStatsBucketing.getTabsActiveTwoWeeksAgo()).thenReturn(inactive2w)
            whenever(mockTabStatsBucketing.getTabsActiveMoreThanThreeWeeksAgo()).thenReturn(inactive3w)

            val params =
                mapOf(
                    PixelParameter.TAB_COUNT to tabCount,
                    PixelParameter.TAB_ACTIVE_7D to active7d,
                    PixelParameter.TAB_INACTIVE_1W to inactive1w,
                    PixelParameter.TAB_INACTIVE_2W to inactive2w,
                    PixelParameter.TAB_INACTIVE_3W to inactive3w,
                    PixelParameter.BROWSER_MODE to "regular",
                )

            testee.userLaunchingTabSwitcher(Omnibar.ViewMode.Browser(exampleUrl), false)

            assertCommandIssued<Command.LaunchTabSwitcher>()
            verify(mockPixel).fire(AppPixelName.TAB_MANAGER_CLICKED, mapOf(PixelParameter.BROWSER_MODE to "regular"))
            verify(mockPixel).fire(AppPixelName.TAB_MANAGER_CLICKED_DAILY, params, emptyMap(), Daily())
            verify(mockPixel).fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_TAB_MANAGER_CLICKED)
            verify(mockPixel).fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_TAB_MANAGER_CLICKED_DAILY, type = Daily())
        }

    @Test
    fun whenUserLaunchingTabSwitcherInDuckAIThenLaunchTabSwitcherCommandSentAndPixelsFired() =
        runTest {
            val tabCount = "61-80"
            val active7d = "21+"
            val inactive1w = "11-20"
            val inactive2w = "6-10"
            val inactive3w = "0"

            whenever(mockTabStatsBucketing.getNumberOfOpenTabs()).thenReturn(tabCount)
            whenever(mockTabStatsBucketing.getTabsActiveLastWeek()).thenReturn(active7d)
            whenever(mockTabStatsBucketing.getTabsActiveOneWeekAgo()).thenReturn(inactive1w)
            whenever(mockTabStatsBucketing.getTabsActiveTwoWeeksAgo()).thenReturn(inactive2w)
            whenever(mockTabStatsBucketing.getTabsActiveMoreThanThreeWeeksAgo()).thenReturn(inactive3w)

            val params =
                mapOf(
                    PixelParameter.TAB_COUNT to tabCount,
                    PixelParameter.TAB_ACTIVE_7D to active7d,
                    PixelParameter.TAB_INACTIVE_1W to inactive1w,
                    PixelParameter.TAB_INACTIVE_2W to inactive2w,
                    PixelParameter.TAB_INACTIVE_3W to inactive3w,
                    PixelParameter.BROWSER_MODE to "regular",
                )

            testee.userLaunchingTabSwitcher(Omnibar.ViewMode.DuckAI, false)

            assertCommandIssued<Command.LaunchTabSwitcher>()
            verify(mockPixel).fire(AppPixelName.TAB_MANAGER_CLICKED, mapOf(PixelParameter.BROWSER_MODE to "regular"))
            verify(mockPixel).fire(AppPixelName.TAB_MANAGER_CLICKED_DAILY, params, emptyMap(), Daily())
            verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_OPENED)
            verify(mockPixel).fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_TAB_MANAGER_CLICKED)
            verify(mockPixel).fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_TAB_MANAGER_CLICKED_DAILY, type = Daily())
        }

    @Test
    fun whenNewTabShownThenPixelIsFired() {
        testee.onNewTabShown()

        verify(mockNewTabPixels).fireNewTabDisplayed()
    }

    @Test
    fun whenDeleteButtonEnabledAndUserDeletesHistorySuggestionThenRemovedImmediatelyWithoutDialog() =
        runBlocking {
            val suggestion = AutoCompleteHistorySuggestion(phrase = "phrase", title = "title", url = "url", isAllowedInTopHits = false)

            testee.onUserRequestedToDeleteAutocompleteItem(suggestion)

            verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED)
            verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED_DAILY, type = Daily())
            verify(mockNavigationHistory).removeHistoryEntryByUrl(suggestion.url)
            assertCommandIssued<Command.AutocompleteItemRemoved>()
            assertCommandNotIssued<Command.ShowRemoveSearchSuggestionDialog>()
        }

    @Test
    fun whenDeleteButtonEnabledAndUserDeletesHistorySearchSuggestionThenRemovedImmediatelyWithoutDialog() =
        runBlocking {
            val suggestion = AutoCompleteHistorySearchSuggestion(phrase = "phrase", isAllowedInTopHits = false)

            testee.onUserRequestedToDeleteAutocompleteItem(suggestion)

            verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED)
            verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED_DAILY, type = Daily())
            verify(mockNavigationHistory).removeHistoryEntryByQuery(suggestion.phrase)
            assertCommandIssued<Command.AutocompleteItemRemoved>()
            assertCommandNotIssued<Command.ShowRemoveSearchSuggestionDialog>()
        }

    @Test
    fun whenUserClickedDeleteOnOtherSuggestionThenDoNothing() {
        val suggestion = AutoCompleteDefaultSuggestion(phrase = "phrase")

        testee.onUserRequestedToDeleteAutocompleteItem(suggestion)

        assertCommandNotIssued<Command.ShowRemoveSearchSuggestionDialog>()
        verify(mockPixel, never()).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED)
        verify(mockPixel, never()).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED_DAILY, type = Daily())
    }

    @Test
    fun whenDuckChatReportsSuggestionHighlightEnabledThenItIsEnabled() = runTest {
        whenever(mockDuckChat.isAskDuckAiSuggestionHighlightEnabled()).thenReturn(true)

        assertTrue(testee.isAskDuckAiSuggestionHighlightEnabled())
    }

    @Test
    fun whenDeleteButtonDisabledAndUserDeletesHistorySuggestionThenDialogShownButNoDeleteButtonPixelFired() {
        fakeAutocompleteHistoryDeleteFeature.self().setRawStoredState(State(enable = false))
        val suggestion = AutoCompleteHistorySuggestion(phrase = "phrase", title = "title", url = "url", isAllowedInTopHits = false)

        testee.onUserRequestedToDeleteAutocompleteItem(suggestion)

        verify(mockPixel, never()).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED)
        verify(mockPixel, never()).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED_DAILY, type = Daily())
        assertCommandIssued<Command.ShowRemoveSearchSuggestionDialog>()
    }

    @Test
    fun whenOnRemoveSearchSuggestionConfirmedForHistorySuggestionThenPixelsFiredAndHistoryEntryRemoved() =
        runBlocking {
            val suggestion = AutoCompleteHistorySuggestion(phrase = "phrase", title = "title", url = "url", isAllowedInTopHits = false)
            val omnibarText = "foo"

            testee.onRemoveSearchSuggestionConfirmed(suggestion, omnibarText)

            verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETED)
            verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETED_DAILY, type = Daily())
            verify(mockNavigationHistory).removeHistoryEntryByUrl(suggestion.url)
            assertCommandIssued<Command.AutocompleteItemRemoved>()
        }

    @Test
    fun whenOnRemoveSearchSuggestionConfirmedForHistorySearchSuggestionThenPixelsFiredAndHistoryEntryRemoved() =
        runBlocking {
            val suggestion = AutoCompleteHistorySearchSuggestion(phrase = "phrase", isAllowedInTopHits = false)
            val omnibarText = "foo"

            testee.onRemoveSearchSuggestionConfirmed(suggestion, omnibarText)

            verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETED)
            verify(mockPixel).fire(AppPixelName.AUTOCOMPLETE_RESULT_DELETED_DAILY, type = Daily())
            verify(mockNavigationHistory).removeHistoryEntryByQuery(suggestion.phrase)
            assertCommandIssued<Command.AutocompleteItemRemoved>()
        }

    @Test
    fun whenOnRemoveSearchSuggestionConfirmedWithBlankOmnibarTextThenLiveAutocompleteQueryIsPreserved() =
        runBlocking {
            // With the native-input widget the live query lives in autoCompleteStateFlow while the
            // legacy omnibar text is blank; the blank text must not overwrite the query and blank the list.
            testee.autoCompleteStateFlow.value = "query"
            val suggestion = AutoCompleteHistorySuggestion(phrase = "phrase", title = "title", url = "url", isAllowedInTopHits = false)

            testee.onRemoveSearchSuggestionConfirmed(suggestion, omnibarText = "")

            assertEquals("query", testee.autoCompleteStateFlow.value)
        }

    @Test
    fun whenOnRemoveSearchSuggestionConfirmedWithOmnibarTextThenAutocompleteQueryRestoredFromOmnibar() =
        runBlocking {
            testee.autoCompleteStateFlow.value = "stale"
            val suggestion = AutoCompleteHistorySuggestion(phrase = "phrase", title = "title", url = "url", isAllowedInTopHits = false)

            testee.onRemoveSearchSuggestionConfirmed(suggestion, omnibarText = "fresh")

            assertEquals("fresh", testee.autoCompleteStateFlow.value)
        }

    @Test
    fun whenNewPageWithUrlYouTubeNoCookieThenReplaceUrlWithDuckPlayer() =
        runTest {
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie("https://youtube-nocookie.com/?videoID=1234".toUri())).thenReturn(true)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie("duck://player/1234".toUri())).thenReturn(false)
            whenever(mockDuckPlayer.createDuckPlayerUriFromYoutubeNoCookie("https://youtube-nocookie.com/?videoID=1234".toUri())).thenReturn(
                "duck://player/1234",
            )
            whenever(mockDuckPlayer.getDuckPlayerState()).thenReturn(ENABLED)
            testee.browserViewState.value = browserViewState().copy(browserShowing = true)

            testee.navigationStateChanged(buildWebNavigation("https://youtube-nocookie.com/?videoID=1234"))

            assertEquals("duck://player/1234", omnibarViewState().omnibarText)
        }

    @Test
    fun whenNewPageWithUrlYouTubeNoCookieAndFullUrlDisabledThenReplaceUrlWithDuckPlayer() =
        runTest {
            isFullSiteAddressEnabledFlow.emit(false)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie("https://youtube-nocookie.com/?videoID=1234".toUri())).thenReturn(true)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie("duck://player/1234".toUri())).thenReturn(false)
            whenever(mockDuckPlayer.createDuckPlayerUriFromYoutubeNoCookie("https://youtube-nocookie.com/?videoID=1234".toUri())).thenReturn(
                "duck://player/1234",
            )
            whenever(mockDuckPlayer.getDuckPlayerState()).thenReturn(ENABLED)
            testee.browserViewState.value = browserViewState().copy(browserShowing = true)

            testee.navigationStateChanged(buildWebNavigation("https://youtube-nocookie.com/?videoID=1234"))

            assertEquals("Duck Player", omnibarViewState().omnibarText)
        }

    @Test
    fun whenNewPageAndBrokenSitePromptVisibleThenHideCta() =
        runTest {
            setCta(BrokenSitePromptDialogCta())

            testee.browserViewState.value = browserViewState().copy(browserShowing = true)
            testee.navigationStateChanged(buildWebNavigation("https://example.com"))

            assertCommandIssued<HideBrokenSitePromptCta>()
        }

    @Test
    fun whenUrlUpdatedWithUrlYouTubeNoCookieThenReplaceUrlWithDuckPlayer() =
        runTest {
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie("https://youtube-nocookie.com/?videoID=1234".toUri())).thenReturn(true)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie("duck://player/1234".toUri())).thenReturn(false)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie(exampleUrl.toUri())).thenReturn(false)
            whenever(mockDuckPlayer.createDuckPlayerUriFromYoutubeNoCookie("https://youtube-nocookie.com/?videoID=1234".toUri())).thenReturn(
                "duck://player/1234",
            )
            whenever(mockDuckPlayer.getDuckPlayerState()).thenReturn(ENABLED)

            testee.browserViewState.value = browserViewState().copy(browserShowing = true)

            testee.navigationStateChanged(buildWebNavigation(exampleUrl))
            testee.navigationStateChanged(buildWebNavigation("https://youtube-nocookie.com/?videoID=1234"))

            assertEquals("duck://player/1234", omnibarViewState().omnibarText)
        }

    @Test
    fun whenUrlUpdatedWithUrlYouTubeNoCookieAndFullUrlDisabledThenReplaceUrlWithDuckPlayerString() =
        runTest {
            isFullSiteAddressEnabledFlow.emit(false)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie("https://youtube-nocookie.com/?videoID=1234".toUri())).thenReturn(true)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie("duck://player/1234".toUri())).thenReturn(false)
            whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie(exampleUrl.toUri())).thenReturn(false)
            whenever(mockDuckPlayer.createDuckPlayerUriFromYoutubeNoCookie("https://youtube-nocookie.com/?videoID=1234".toUri())).thenReturn(
                "duck://player/1234",
            )
            whenever(mockDuckPlayer.getDuckPlayerState()).thenReturn(ENABLED)

            testee.browserViewState.value = browserViewState().copy(browserShowing = true)

            testee.navigationStateChanged(buildWebNavigation(exampleUrl))
            testee.navigationStateChanged(buildWebNavigation("https://youtube-nocookie.com/?videoID=1234"))

            assertEquals("Duck Player", omnibarViewState().omnibarText)
        }

    @Test
    fun whenSharingDuckPlayerUrlThenReplaceWithYouTubeUrl() =
        runTest {
            givenCurrentSite("duck://player/1234")
            whenever(mockDuckPlayer.isDuckPlayerUri("duck://player/1234")).thenReturn(true)
            whenever(mockDuckPlayer.createYoutubeWatchUrlFromDuckPlayer(any())).thenReturn("https://youtube.com/watch?v=1234")

            testee.onShareSelected()

            assertCommandIssued<ShareLink> {
                assertEquals("https://youtube.com/watch?v=1234", this.url)
            }
        }

    @Test
    fun whenHandleMenuRefreshActionThenSendMenuRefreshPixels() {
        testee.handleMenuRefreshAction()

        verify(refreshPixelSender).sendMenuRefreshPixels()
    }

    @Test
    fun whenHandlePullToRefreshActionThenSendPullToRefreshPixels() {
        testee.handlePullToRefreshAction()

        verify(refreshPixelSender).sendPullToRefreshPixels()
    }

    @Test
    fun whenFireCustomTabRefreshPixelThenSendCustomTabRefreshPixel() {
        testee.fireCustomTabRefreshPixel()

        verify(refreshPixelSender).sendCustomTabRefreshPixel()
    }

    @Test
    fun whenRefreshCtaAndPatternsDetectedThenSendBreakageRefreshPixels() =
        runTest {
            setBrowserShowing(true)
            val refreshPatterns = setOf(RefreshPattern.TWICE_IN_12_SECONDS, RefreshPattern.THRICE_IN_20_SECONDS)
            whenever(mockBrokenSitePrompt.getUserRefreshPatterns()).thenReturn(refreshPatterns)
            testee.refreshCta()

            verify(refreshPixelSender).onRefreshPatternDetected(refreshPatterns)
        }

    @Test
    fun whenPageIsChangedWithWebViewErrorResponseThenPixelIsFired() =
        runTest {
            testee.onReceivedError(BAD_URL, "example2.com", "ERROR_HOST_LOOKUP")

            updateUrl(
                originalUrl = "example.com",
                currentUrl = "example2.com",
                isBrowserShowing = true,
            )

            verify(mockPixel).enqueueFire(AppPixelName.ERROR_PAGE_SHOWN)
        }

    @Test
    fun givenErrorPageFeatureDisabledWhenPageIsChangedWithWebViewErrorResponseThenPixelIsNotFired() =
        runTest {
            fakeAndroidConfigBrowserFeature.errorPagePixel().setRawStoredState(State(enable = false))
            testee.onReceivedError(BAD_URL, "example2.com", "ERROR_HOST_LOOKUP")

            updateUrl(
                originalUrl = "example.com",
                currentUrl = "example2.com",
                isBrowserShowing = true,
            )

            verify(mockPixel, never()).enqueueFire(AppPixelName.ERROR_PAGE_SHOWN)
        }

    @Test
    fun givenErrorCodePixelEnabledWhenErrorReceivedThenErrorCodePixelFiredWithCorrectCode() =
        runTest {
            fakeAndroidConfigBrowserFeature.errorCodePixel().setRawStoredState(State(enable = true))

            testee.onReceivedError(BAD_URL, "example.com", "ERROR_HOST_LOOKUP")

            verify(mockPixel).enqueueFire(AppPixelName.ERROR_CODE_PIXEL, mapOf("error_code" to "ERROR_HOST_LOOKUP"))
        }

    @Test
    fun givenErrorCodePixelDisabledWhenErrorReceivedThenErrorCodePixelNotFired() =
        runTest {
            fakeAndroidConfigBrowserFeature.errorCodePixel().setRawStoredState(State(enable = false))

            testee.onReceivedError(BAD_URL, "example.com", "ERROR_HOST_LOOKUP")

            verify(mockPixel, never()).enqueueFire(eq(AppPixelName.ERROR_CODE_PIXEL), any(), any(), any())
        }

    @Test
    fun givenOmittedErrorAndErrorCodePixelEnabledWhenErrorReceivedThenPixelFiredButNoErrorPageShown() =
        runTest {
            fakeAndroidConfigBrowserFeature.errorCodePixel().setRawStoredState(State(enable = true))

            testee.onReceivedError(OMITTED, "example.com", "ERROR_UNKNOWN")

            verify(mockPixel).enqueueFire(AppPixelName.ERROR_CODE_PIXEL, mapOf("error_code" to "ERROR_UNKNOWN"))
            assertCommandNotIssued<Command.WebViewError>()
        }

    @Test
    fun givenErrorReceivedThenBrowserErrorStateAndCommandUpdated() =
        runTest {
            testee.onReceivedError(BAD_URL, "example.com", "ERROR_HOST_LOOKUP")

            assertEquals(BAD_URL, browserViewState().browserError)
            assertCommandIssued<Command.WebViewError>()
        }

    // region Page load timeout
    @Test
    fun whenPageLoadTimesOutThenTimeoutErrorIsShownAndLoadIsNotStopped() = runTest {
        loadUrl("https://example.com")
        clearInvocations(mockCommandObserver)

        testee.onPageLoadTimeout()

        assertEquals(TIMEOUT, browserViewState().browserError)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertEquals(listOf(Command.WebViewError::class), commandCaptor.allValues.map { it::class })
        assertEquals(TIMEOUT, (commandCaptor.lastValue as Command.WebViewError).errorType)
    }

    @Test
    fun whenPageLoadTimesOutWhileBrowserIsNotShowingThenNoErrorIsShown() = runTest {
        loadUrl("https://example.com", isBrowserShowing = false)

        testee.onPageLoadTimeout()

        assertEquals(OMITTED, browserViewState().browserError)
        assertCommandNotIssued<Command.WebViewError>()
    }

    @Test
    fun whenHiddenWebViewTimesOutWhilePdfIsVisibleAndDuckAiPdfContextDisabledThenPdfRemainsAvailable() = runTest {
        loadUrl("https://example.com/document.pdf")
        testee.browserViewState.value = browserViewState().copy(currentPdfCachedUri = Uri.parse("file:///cache/document.pdf"))
        clearInvocations(mockCommandObserver)

        testee.onPageLoadTimeout()

        assertEquals(OMITTED, browserViewState().browserError)
        assertCommandNotIssued<Command.WebViewError>()
    }

    @Test
    fun whenPageLoadTimesOutWhileAnotherErrorIsShownThenItIsKept() = runTest {
        givenErrorPageShowingForSite(BAD_URL, FAILED_SITE)

        testee.onPageLoadTimeout()

        assertEquals(BAD_URL, browserViewState().browserError)
    }

    @Test
    fun whenPageLoadTimesOutWhileReloadingAnErrorPageThenTimeoutErrorIsShown() = runTest {
        givenErrorPageShowingForSite(BAD_URL, FAILED_SITE)
        testee.onWebViewRefreshed()
        assertEquals(LOADING, browserViewState().browserError)

        testee.onPageLoadTimeout()

        assertEquals(TIMEOUT, browserViewState().browserError)
    }

    @Test
    fun whenPageLoadTimesOutThenTimeoutErrorDoesNotFireErrorPixels() = runTest {
        fakeAndroidConfigBrowserFeature.errorPagePixel().setRawStoredState(State(enable = true))
        loadUrl("https://example.com")

        testee.onPageLoadTimeout()

        verify(mockPixel, never()).enqueueFire(eq(AppPixelName.ERROR_PAGE_SHOWN), any(), any(), any())
    }
    // endregion

    // region Custom error page is kept until the next page starts loading
    @Test
    fun whenUserSubmitsQueryWhileErrorPageShowingThenErrorPageIsKeptUntilNextPageBecomesVisible() = runTest {
        whenever(mockOmnibarConverter.convertQueryToUrl(NEW_SITE, null))
            .thenReturn(NEW_SITE)

        listOf(BAD_URL, CONNECTION, SSL_PROTOCOL_ERROR).forEach { error ->
            givenErrorPageShowingForSite(error, FAILED_SITE)

            testee.onUserSubmittedQuery(NEW_SITE)
            testee.onMainFrameLoadStarted(navigationId = 1L)

            assertEquals(error, browserViewState().browserError)

            testee.onPageCommitVisible(WebViewNavigationState(mockStack, 50), NEW_SITE)

            assertEquals(OMITTED, browserViewState().browserError)
        }
    }

    @Test
    fun whenPageCommitVisibleThenPageCommitVisibleCommandIsIssued() {
        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 50), NEW_SITE)

        assertCommandIssued<Command.PageCommitVisible>()
    }

    @Test
    fun whenPageCommitVisibleOnAboutBlankThenNoPageCommitVisibleCommand() {
        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 50), "about:blank")

        assertCommandNotIssued<Command.PageCommitVisible>()
    }

    @Test
    fun whenUserSubmitsQueryWhileBadUrlErrorPageShowingThenRedirectSuggestionIsKeptUntilNextPageBecomesVisible() = runTest {
        whenever(mockOmnibarConverter.convertQueryToUrl(NEW_SITE, null))
            .thenReturn(NEW_SITE)
        val suggestion = RedirectSuggestion(domain = "www.nope.invalid", url = "http://www.nope.invalid")
        givenErrorPageShowingForSite(BAD_URL, FAILED_SITE, redirectSuggestion = suggestion)

        testee.onUserSubmittedQuery(NEW_SITE)
        testee.onMainFrameLoadStarted(navigationId = 1L)

        assertEquals(suggestion, browserViewState().redirectSuggestion)

        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 50), NEW_SITE)

        assertNull(browserViewState().redirectSuggestion)
    }

    @Test
    fun whenBrowserErrorRefreshedWhileErrorPageShowingThenLoadingStateIsKeptUntilNextPageBecomesVisible() = runTest {
        givenErrorPageShowingForSite(BAD_URL, FAILED_SITE)

        testee.refreshBrowserError() // Called when the user triggers a back/forward navigation or performs a pull-to-refresh
        testee.onMainFrameLoadStarted(navigationId = 1L)

        assertEquals(LOADING, browserViewState().browserError)

        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 50), NEW_SITE)

        assertEquals(OMITTED, browserViewState().browserError)
    }

    @Test
    fun whenRedirectSuggestionTappedThenErrorPageAndRedirectSuggestionAreKeptUntilNextPageBecomesVisible() = runTest {
        val suggestion = RedirectSuggestion(domain = "www.nope.invalid", url = "http://www.nope.invalid")
        givenErrorPageShowingForSite(BAD_URL, FAILED_SITE, redirectSuggestion = suggestion)

        testee.onRedirectSuggestionClicked(NEW_SITE)
        testee.onMainFrameLoadStarted(navigationId = 1L)

        assertEquals(BAD_URL, browserViewState().browserError)
        assertEquals(suggestion, browserViewState().redirectSuggestion)

        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 50), NEW_SITE)

        assertEquals(OMITTED, browserViewState().browserError)
        assertNull(browserViewState().redirectSuggestion)
    }

    @Test
    fun whenNextPageFinishesWithoutBecomingVisibleThenKeptErrorPageIsStillDismissed() = runTest {
        whenever(mockOmnibarConverter.convertQueryToUrl(NEW_SITE, null))
            .thenReturn(NEW_SITE)
        givenErrorPageShowingForSite(BAD_URL, FAILED_SITE)

        testee.onUserSubmittedQuery(NEW_SITE)
        testee.onMainFrameLoadStarted(navigationId = 1L)

        assertEquals(BAD_URL, browserViewState().browserError)

        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), NEW_SITE)

        assertEquals(OMITTED, browserViewState().browserError)
    }

    @Test
    fun whenNextPageFailsDifferentCustomErrorThenErrorPageIsReplacedWhenPageBecomesVisible() = runTest {
        whenever(mockOmnibarConverter.convertQueryToUrl(NEW_SITE, null))
            .thenReturn(NEW_SITE)
        val suggestion = RedirectSuggestion(domain = "www.nope.invalid", url = "http://www.nope.invalid")
        givenErrorPageShowingForSite(BAD_URL, FAILED_SITE, redirectSuggestion = suggestion)

        testee.onUserSubmittedQuery(NEW_SITE)
        testee.onMainFrameLoadStarted(navigationId = 1L)

        assertEquals(BAD_URL, browserViewState().browserError)
        assertEquals(suggestion, browserViewState().redirectSuggestion)

        testee.onReceivedError(CONNECTION, NEW_SITE, "ERROR_HOST_LOOKUP")
        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 50), NEW_SITE)

        assertEquals(CONNECTION, browserViewState().browserError)
    }

    @Test
    fun whenConnectionRefusedErrorReceivedThenErrorPageIsShown() {
        testee.onReceivedError(CONNECTION_REFUSED, NEW_SITE, "ERROR_CONNECT")

        assertEquals(CONNECTION_REFUSED, browserViewState().browserError)
        assertCommandIssued<Command.WebViewError> {
            assertEquals(CONNECTION_REFUSED, errorType)
        }
    }

    @Test
    fun whenNextPageFailsWithAnOmittedErrorThenErrorPageIsDismissedWhenPageBecomesVisible() = runTest {
        whenever(mockOmnibarConverter.convertQueryToUrl(NEW_SITE, null))
            .thenReturn(NEW_SITE)
        val suggestion = RedirectSuggestion(domain = "www.nope.invalid", url = "http://www.nope.invalid")
        givenErrorPageShowingForSite(BAD_URL, FAILED_SITE, redirectSuggestion = suggestion)

        testee.onUserSubmittedQuery(NEW_SITE)
        testee.onMainFrameLoadStarted(navigationId = 1L)

        assertEquals(BAD_URL, browserViewState().browserError)
        assertEquals(suggestion, browserViewState().redirectSuggestion)

        testee.onReceivedError(OMITTED, NEW_SITE, "ERROR_CONNECT")
        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 50), NEW_SITE)

        assertEquals(OMITTED, browserViewState().browserError)
    }

    private fun givenErrorPageShowingForSite(
        error: WebViewErrorResponse,
        site: String,
        redirectSuggestion: RedirectSuggestion? = null,
    ) {
        loadUrl(site)
        testee.onReceivedError(error, site, "ERROR_HOST_LOOKUP")
        redirectSuggestion?.let { testee.browserViewState.value = browserViewState().copy(redirectSuggestion = it) }
    }
    //endregion

    @Test
    fun whenRedirectSuggestionClickedThenNavigateCommandIsIssuedWithSuggestedUrl() =
        runTest {
            testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")

            testee.onRedirectSuggestionClicked("http://www.example.com")

            assertCommandIssued<Navigate> {
                assertEquals("http://www.example.com", url)
            }
        }

    @Test
    fun whenRedirectSuggestionClickedThenSearchCountNotIncremented() =
        runTest {
            testee.onRedirectSuggestionClicked("http://www.example.com")

            verify(mockSearchCountDao, never()).incrementSearchCount()
        }

    @Test
    fun whenBadUrlErrorReceivedAndRedirectShouldBeSuggestedThenRedirectSuggestionSetInViewState() = runTest {
        val redirectSuggestion = RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com/path?q=1")
        whenever(mockSuggestRedirectEvaluator.suggestRedirect("http://example.com/path?q=1"))
            .thenReturn(redirectSuggestion)

        testee.onReceivedError(BAD_URL, "http://example.com/path?q=1", "ERROR_HOST_LOOKUP")

        assertEquals(redirectSuggestion, browserViewState().redirectSuggestion)
    }

    @Test
    fun whenBadUrlErrorReceivedAndRedirectShouldNotBeSuggestedThenRedirectSuggestionNotSetInViewState() = runTest {
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any()))
            .thenReturn(null)

        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")

        assertNull(browserViewState().redirectSuggestion)
    }

    @Test
    fun whenNonBadUrlErrorReceivedThenRedirectSuggestionNotSetInViewState() = runTest {
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any()))
            .thenReturn(RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com"))

        testee.onReceivedError(CONNECTION, "http://example.com", "ERROR_CONNECT")

        assertNull(browserViewState().redirectSuggestion)
    }

    @Test
    fun givenSuggestRedirectEvaluationInFlightWhenBrowserErrorResetThenRedirectSuggestionNotSetInViewState() = runTest {
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any()))
            .doSuspendableAnswer {
                delay(1.seconds)
                RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com")
            }

        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
        testee.resetBrowserError()
        @OptIn(ExperimentalCoroutinesApi::class)
        advanceUntilIdle()

        assertNull(browserViewState().redirectSuggestion)
    }

    @Test
    fun givenSuggestRedirectEvaluationInFlightWhenNewErrorReceivedThenPreviousRedirectSuggestionNotSetInViewState() = runTest {
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any()))
            .doSuspendableAnswer {
                delay(1.seconds)
                RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com")
            }

        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
        testee.onReceivedError(CONNECTION, "http://example.com", "ERROR_CONNECT")
        @OptIn(ExperimentalCoroutinesApi::class)
        advanceUntilIdle()

        assertNull(browserViewState().redirectSuggestion)
    }

    @Test
    fun givenSuggestRedirectEvaluationInFlightWhenBrowserErrorRefreshedThenRedirectSuggestionNotSetInViewState() = runTest {
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any())).doSuspendableAnswer {
            delay(1.seconds)
            RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com")
        }

        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
        testee.refreshBrowserError()
        @OptIn(ExperimentalCoroutinesApi::class)
        advanceUntilIdle()

        assertNull(browserViewState().redirectSuggestion)
    }

    @Test
    fun givenSuggestRedirectEvaluationInFlightWhenUserSubmittedQueryThenRedirectSuggestionNotSetInViewState() = runTest {
        whenever(mockOmnibarConverter.convertQueryToUrl("http://another-site.com", null)).thenReturn("http://another-site.com")
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any())).doSuspendableAnswer {
            delay(1.seconds)
            RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com")
        }

        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
        testee.onUserSubmittedQuery("http://another-site.com")
        @OptIn(ExperimentalCoroutinesApi::class)
        advanceUntilIdle()

        assertNull(browserViewState().redirectSuggestion)
    }

    @Test
    fun givenSuggestRedirectEvaluationInFlightWhenUserNavigatesHomeThenRedirectSuggestionNotSetInViewState() =
        runTest {
            whenever(mockSuggestRedirectEvaluator.suggestRedirect(any())).doSuspendableAnswer {
                delay(1.seconds)
                RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com")
            }
            setupNavigation(isBrowsing = true)

            testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
            testee.onUserPressedBack()
            @OptIn(ExperimentalCoroutinesApi::class)
            advanceUntilIdle()

            assertNull(browserViewState().redirectSuggestion)
        }

    @Test
    fun givenSuggestRedirectEvaluationInFlightWhenOmittedErrorReceivedThenRedirectSuggestionStillSetInViewState() = runTest {
        val redirectSuggestion = RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com")
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any())).doSuspendableAnswer {
            delay(1.seconds)
            redirectSuggestion
        }

        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
        testee.onReceivedError(OMITTED, "http://example.com", "ERROR_UNKNOWN")
        @OptIn(ExperimentalCoroutinesApi::class)
        advanceUntilIdle()

        assertEquals(redirectSuggestion, browserViewState().redirectSuggestion)
    }

    @Test
    fun whenBadUrlErrorReceivedAndNoRedirectSuggestionFoundThenWideEventErrorPageDisplayedWithoutSuggestion() = runTest {
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any()))
            .thenReturn(null)

        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")

        // redirect_suggested must mean a suggestion was shown to the user, not that the check ran
        verify(mockBadUrlErrorPageWideEvent).onBadUrlErrorPageDisplayed("abc")
        verify(mockBadUrlErrorPageWideEvent, never()).onRedirectSuggested(any())
    }

    @Test
    fun whenBadUrlErrorReceivedAndRedirectSuggestionFoundThenWideEventRedirectSuggested() = runTest {
        whenever(mockSuggestRedirectEvaluator.suggestRedirect(any()))
            .thenReturn(RedirectSuggestion(domain = "www.example.com", url = "http://www.example.com"))

        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")

        verify(mockBadUrlErrorPageWideEvent).onRedirectSuggested("abc")
    }

    @Test
    fun whenRedirectSuggestionClickedThenWideEventRedirectClickedAndNoExitReported() = runTest {
        testee.onRedirectSuggestionClicked("http://www.example.com")

        // The flow must stay open awaiting the redirect outcome, so no exit is reported here.
        verify(mockBadUrlErrorPageWideEvent).onRedirectClicked("abc")
        verify(mockBadUrlErrorPageWideEvent, never()).onBadUrlErrorPageExited(any())
    }

    @Test
    fun whenPageFinishedThenWideEventPageLoadFinished() = runTest {
        loadUrl("http://www.example.com")

        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "http://www.example.com")

        verify(mockBadUrlErrorPageWideEvent).onPageLoadFinished("abc")
    }

    @Test
    fun whenPageFinishedWhileErrorPageShowingThenWideEventPageLoadFinishedNotCalled() = runTest {
        loadUrl("http://example.com")
        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")

        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "http://example.com")

        verify(mockBadUrlErrorPageWideEvent, never()).onPageLoadFinished(any())
    }

    @Test
    fun whenProgressReaches100ThenWideEventPageLoadFinishedNotCalled() = runTest {
        loadUrl("http://www.example.com")

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        verify(mockBadUrlErrorPageWideEvent, never()).onPageLoadFinished(any())
    }

    @Test
    fun whenWebViewRefreshedWhileErrorPageShowingThenWideEventErrorPageRefreshed() = runTest {
        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")

        testee.onWebViewRefreshed()

        verify(mockBadUrlErrorPageWideEvent).onErrorPageRefreshed("abc")
    }

    @Test
    fun whenWebViewRefreshedWithoutErrorPageThenWideEventErrorPageRefreshedNotCalled() = runTest {
        testee.onWebViewRefreshed()

        verify(mockBadUrlErrorPageWideEvent, never()).onErrorPageRefreshed(any())
    }

    @Test
    fun whenOmittedErrorReceivedThenWideEventOmittedErrorReceived() = runTest {
        testee.onReceivedError(OMITTED, "http://example.com", "ERROR_CONNECT")

        verify(mockBadUrlErrorPageWideEvent).onOmittedErrorReceived("abc")
    }

    @Test
    fun whenPageFinishedWhileErrorPageRefreshingThenWideEventPageLoadFinished() = runTest {
        loadUrl("http://example.com")
        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
        testee.onWebViewRefreshed()

        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "http://example.com")

        verify(mockBadUrlErrorPageWideEvent).onPageLoadFinished("abc")
    }

    @Test
    fun whenTransientErrorPrecedesBadUrlErrorThenWideEventPageLoadFinishedNotCalled() = runTest {
        loadUrl("http://example.com")
        testee.onReceivedError(OMITTED, "http://www.example.com", "ERROR_UNKNOWN")
        testee.onReceivedError(BAD_URL, "http://www.example.com", "ERROR_HOST_LOOKUP")

        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "http://www.example.com")

        verify(mockBadUrlErrorPageWideEvent).onBadUrlErrorPageDisplayed("abc")
        verify(mockBadUrlErrorPageWideEvent, never()).onPageLoadFinished(any())
    }

    @Test
    fun whenProgressReaches100BeforeRepeatBadUrlErrorDuringRefreshThenWideEventPageLoadFinishedNotCalled() = runTest {
        // Reproduces the reload race: Chromium can report full progress before dispatching the
        // main-frame error, which must not settle the refresh as recovered.
        loadUrl("http://example.com")
        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
        testee.onWebViewRefreshed()

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        testee.onReceivedError(BAD_URL, "http://example.com", "ERROR_HOST_LOOKUP")
        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "http://example.com")

        verify(mockBadUrlErrorPageWideEvent, never()).onPageLoadFinished(any())
        verify(mockBadUrlErrorPageWideEvent, times(2)).onBadUrlErrorPageDisplayed("abc")
        verify(mockBadUrlErrorPageWideEvent).onErrorPageRefreshed("abc")
    }

    @Test
    fun whenUserSubmittedQueryWithNewUrlThenWideEventBadUrlErrorPageExited() = runTest {
        loadUrl("http://example.com")
        whenever(mockOmnibarConverter.convertQueryToUrl("http://another-site.com", null))
            .thenReturn("http://another-site.com")

        testee.onUserSubmittedQuery("http://another-site.com")

        verify(mockBadUrlErrorPageWideEvent).onBadUrlErrorPageExited("abc")
        verify(mockBadUrlErrorPageWideEvent, never()).onErrorPageRefreshed(any())
    }

    @Test
    fun whenUserSubmittedQueryWithCurrentUrlThenWideEventErrorPageRefreshedAndNoExitReported() = runTest {
        loadUrl("http://example.com")
        whenever(mockOmnibarConverter.convertQueryToUrl("http://example.com", null))
            .thenReturn("http://example.com")

        testee.onUserSubmittedQuery("http://example.com")

        // Re-submitting the failing URL is a retry of the same journey, not an exit.
        verify(mockBadUrlErrorPageWideEvent).onErrorPageRefreshed("abc")
        verify(mockBadUrlErrorPageWideEvent, never()).onBadUrlErrorPageExited(any())
    }

    @Test
    fun whenUserSubmittedQueryRetypesFailedHostnameThenWideEventErrorPageRefreshedAndNoExitReported() = runTest {
        loadUrl("http://example.com")
        whenever(mockOmnibarConverter.convertQueryToUrl("example.com", null))
            .thenReturn("http://example.com")

        testee.onUserSubmittedQuery("example.com")

        // The raw input differs from the tab's URL only by normalization, so it's a retry, not an exit.
        verify(mockBadUrlErrorPageWideEvent).onErrorPageRefreshed("abc")
        verify(mockBadUrlErrorPageWideEvent, never()).onBadUrlErrorPageExited(any())
    }

    @Test
    fun whenConnectionErrorReceivedThenWideEventConnectionErrorPageDisplayed() = runTest {
        testee.onReceivedError(CONNECTION, "http://example.com", "ERROR_CONNECT")

        verify(mockBadUrlErrorPageWideEvent).onConnectionErrorPageDisplayed("abc")
        verify(mockBadUrlErrorPageWideEvent, never()).onOtherErrorPageDisplayed(any())
    }

    @Test
    fun whenSslProtocolErrorReceivedThenWideEventOtherErrorPageDisplayed() = runTest {
        testee.onReceivedError(SSL_PROTOCOL_ERROR, "http://example.com", "ERROR_FAILED_SSL_HANDSHAKE")

        verify(mockBadUrlErrorPageWideEvent).onOtherErrorPageDisplayed("abc")
        verify(mockBadUrlErrorPageWideEvent, never()).onConnectionErrorPageDisplayed(any())
    }

    @Test
    fun whenSslWarningShownThenWideEventOtherErrorPageDisplayed() {
        whenever(mockEnabledToggle.isEnabled())
            .thenReturn(true)
        val url = exampleUrl
        givenCurrentSite(url)
        val certificate = aRSASslCertificate()
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, certificate, url), EXPIRED, url)

        testee.onReceivedSslError(aHandler(), sslErrorResponse)

        // givenCurrentSite reloads the ViewModel under the "TAB_ID" tab
        verify(mockBadUrlErrorPageWideEvent).onOtherErrorPageDisplayed("TAB_ID")
    }

    @Test
    fun whenMaliciousSiteWarningShownThenWideEventOtherErrorPageDisplayed() = runTest {
        testee.onReceivedMaliciousSiteWarning(
            "https://www.malicious.com".toUri(),
            Feed.PHISHING,
            exempted = false,
            clientSideHit = false,
            isMainframe = true,
        )

        verify(mockBadUrlErrorPageWideEvent).onOtherErrorPageDisplayed("abc")
    }

    @Test
    fun whenMaliciousSiteWarningExemptedThenWideEventOtherErrorPageDisplayedNotCalled() = runTest {
        testee.onReceivedMaliciousSiteWarning(
            "https://www.malicious.com".toUri(),
            Feed.PHISHING,
            exempted = true,
            clientSideHit = false,
            isMainframe = true,
        )

        verify(mockBadUrlErrorPageWideEvent, never()).onOtherErrorPageDisplayed(any())
    }

    @Test
    fun whenUserPressedBackAndCanGoBackThenWideEventBadUrlErrorPageExited() = runTest {
        setupNavigation(isBrowsing = true, canGoBack = true)

        testee.onUserPressedBack()

        verify(mockBadUrlErrorPageWideEvent).onBadUrlErrorPageExited("abc")
    }

    @Test
    fun whenUserPressedBackAndNavigatesHomeThenWideEventBadUrlErrorPageExited() = runTest {
        setupNavigation(isBrowsing = true, canGoBack = false)

        testee.onUserPressedBack()

        verify(mockBadUrlErrorPageWideEvent).onBadUrlErrorPageExited("abc")
    }

    @Test
    fun whenUserPressedBackAndCanGoBackThenPendingBackOrCloseExitRecorded() = runTest {
        setupNavigation(isBrowsing = true, canGoBack = true)

        testee.onUserPressedBack()

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.BACK_OR_CLOSE)
    }

    @Test
    fun whenUserPressedBackWithSourceTabThenPendingBackOrCloseExitRecorded() = runTest {
        selectedTabLiveData.value = TabEntity(tabId = "abc", sourceTabId = "source-tab")
        setupNavigation(isBrowsing = true, canGoBack = false)

        testee.onUserPressedBack()

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.BACK_OR_CLOSE)
    }

    @Test
    fun whenUserPressedBackNavigatesHomeThenPendingBackOrCloseExitRecorded() = runTest {
        setupNavigation(isBrowsing = true, canGoBack = false, skipHome = false)

        testee.onUserPressedBack()

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.BACK_OR_CLOSE)
    }

    @Test
    fun whenUserPressedBackWithNothingLeftToHandleThenPendingBackOrCloseExitRecorded() = runTest {
        setupNavigation(isBrowsing = true, canGoBack = false, skipHome = true)

        testee.onUserPressedBack()

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.BACK_OR_CLOSE)
    }

    @Test
    fun whenRecordPendingNewTabOpenedExitCalledThenPendingNewTabOpenedExitRecorded() = runTest {
        testee.recordPendingNewTabOpenedExit()

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
    }

    @Test
    fun whenRecordPendingFireTabOpenedExitCalledThenPendingFireTabOpenedExitRecorded() = runTest {
        testee.recordPendingFireTabOpenedExit()

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.FIRE_TAB_OPENED)
    }

    @Test
    fun whenUserPressedForwardThenWideEventBadUrlErrorPageExited() = runTest {
        setBrowserShowing(true)

        testee.onUserPressedForward()

        verify(mockBadUrlErrorPageWideEvent).onBadUrlErrorPageExited("abc")
    }

    @Test
    fun whenUserOnErrorPagePressesForwardThenWideEventExitNotReported() = runTest {
        // Forward from an error page reloads the failing page rather than navigating away
        setBrowserShowing(false)

        testee.onUserPressedForward()

        verify(mockBadUrlErrorPageWideEvent, never()).onBadUrlErrorPageExited(any())
    }

    @Test
    fun whenHistoricalPageSelectedThenWideEventBadUrlErrorPageExited() = runTest {
        testee.historicalPageSelected(stackIndex = 1)

        verify(mockBadUrlErrorPageWideEvent).onBadUrlErrorPageExited("abc")
    }

    @Test
    fun whenBrowserModeChangedThenWideEventBadUrlErrorPageExited() = runTest {
        loadUrl("http://example.com")

        testee.onChangeBrowserModeClicked()

        verify(mockBadUrlErrorPageWideEvent).onBadUrlErrorPageExited("abc")
    }

    @Test
    fun whenUserSelectedAutocompleteWithAutoCompleteSwitchToTabSuggestionThenSwitchToTabCommandSentWithTabId() =
        runTest {
            val tabId = "tabId"
            val suggestion = AutoCompleteSwitchToTabSuggestion(phrase = "phrase", title = "title", url = "https://www.example.com", tabId = tabId)

            whenever(mockDuckChat.wasOpenedBefore()).thenReturn(true)
            whenever(mockSavedSitesRepository.hasBookmarks()).thenReturn(false)
            whenever(mockSavedSitesRepository.hasFavorites()).thenReturn(false)
            whenever(mockNavigationHistory.hasHistory()).thenReturn(false)

            testee.userSelectedAutocomplete(suggestion)

            assertCommandIssued<Command.SwitchToTab> {
                assertEquals(tabId, this.tabId)
            }
        }

    @Test
    fun whenUserSelectedAutocompleteDuckAiPromptOnBrowserTabThenOpensInNewTab() =
        runTest {
            setBrowserShowing(true)
            whenever(mockDuckChat.wasOpenedBefore()).thenReturn(true)
            whenever(mockSavedSitesRepository.hasBookmarks()).thenReturn(false)
            whenever(mockSavedSitesRepository.hasFavorites()).thenReturn(false)
            whenever(mockNavigationHistory.hasHistory()).thenReturn(false)

            val duckPrompt = AutoComplete.AutoCompleteSuggestion.AutoCompleteDuckAIPrompt("title")
            testee.userSelectedAutocomplete(duckPrompt)

            assertCommandIssued<Command.OpenInNewTab> {
                assertEquals(duckChatURL, query)
            }
            verify(mockDuckChat, never()).openDuckChatWithAutoPrompt(any(), any(), any())
        }

    @Test
    fun whenOpenDuckAiQueryOnBrowserTabThenOpensInNewTab() = runTest {
        setBrowserShowing(true)
        whenever(mockDuckChat.getDuckChatUrl(eq("hello"), eq(true), any())).thenReturn(duckChatAutoPromptURL)

        testee.openDuckAiQuery(query = "hello", autoPrompt = true, entryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT)

        assertCommandIssued<Command.OpenInNewTab> {
            assertEquals(duckChatAutoPromptURL, query)
        }
        verify(mockDuckChat).getDuckChatUrl(eq("hello"), eq(true), any())
        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, opensNewTab = true, hasPrompt = true)
        verify(mockDuckChat, never()).openDuckChatWithAutoPrompt(any(), any(), any())
    }

    @Test
    fun whenOpenDuckAiQueryOnNtpThenStaysInTab() = runTest {
        setBrowserShowing(false)
        whenever(mockDuckChat.getDuckChatUrl(eq("hello"), eq(true), any())).thenReturn(duckChatAutoPromptURL)
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatAutoPromptURL, null)).thenReturn(duckChatAutoPromptURL)

        testee.openDuckAiQuery(query = "hello", autoPrompt = true, entryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT)

        assertCommandNotIssued<Command.OpenInNewTab>()
        verify(mockDuckChat).getDuckChatUrl(eq("hello"), eq(true), any())
        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, opensNewTab = false, hasPrompt = true)
    }

    @Test
    fun whenOpenDuckAiQueryWithBangOnlyThenReportsNoPrompt() = runTest {
        setBrowserShowing(true)
        val bangOnlyUrl = "https://duck.ai/chat"
        whenever(mockDuckChat.getDuckChatUrl(eq("!ai"), eq(true), any())).thenReturn(bangOnlyUrl)

        testee.openDuckAiQuery(query = "!ai", autoPrompt = true, entryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT)

        verify(mockDuckChat).reportDuckChatEntry(
            DuckChatEntryPoint.ADDRESS_BAR_PROMPT,
            opensNewTab = true,
            hasPrompt = false,
        )
    }

    @Test
    fun whenOpenDuckAiChatByIdOnBrowserTabThenOpensInNewTab() = runTest {
        setBrowserShowing(true)
        val chatUrl = "https://duck.ai/chat?chatId=abc"

        testee.openDuckAiChatById(chatUrl)

        assertCommandIssued<Command.OpenInNewTab> {
            assertEquals(chatUrl, query)
        }
        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.CHAT_HISTORY_OPEN_CHAT, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun whenOpenDuckAiChatByIdOnNtpThenStaysInTab() = runTest {
        setBrowserShowing(false)
        val chatUrl = "https://duck.ai/chat?chatId=abc"
        whenever(mockOmnibarConverter.convertQueryToUrl(chatUrl, null)).thenReturn(chatUrl)

        testee.openDuckAiChatById(chatUrl)

        assertCommandNotIssued<Command.OpenInNewTab>()
    }

    @Test
    fun whenDictatedPromptOpensDuckAiThenEntryRetainsSourceAndVoiceFlag() = runTest {
        setBrowserShowing(true)
        whenever(mockDuckChat.getDuckChatUrl(eq("hello"), eq(true), any())).thenReturn(duckChatAutoPromptURL)

        testee.openDuckAiQuery("hello", true, DuckChatEntryPoint.ADDRESS_BAR_PROMPT, voice = true)

        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.ADDRESS_BAR_PROMPT, opensNewTab = true, hasPrompt = true, voice = true)
    }

    @Test
    fun whenOpenDuckAiQueryThenFiresOnInputSubmittedOnBrowserInteractionsPlugins() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockDuckChat.getDuckChatUrl(eq("hello"), eq(true), any())).thenReturn(duckChatAutoPromptURL)
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatAutoPromptURL, null)).thenReturn(duckChatAutoPromptURL)

        testee.openDuckAiQuery(query = "hello", autoPrompt = true, entryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT)

        // Preserve the pre-return-session behavior: one callback is explicit and one comes from
        // reusing the NTP tab. The new AI classifier must still fire exactly once without a URL.
        verify(plugin, times(2)).onInputSubmitted()
        verify(plugin, times(1)).onAiPromptSubmitted(source = "address_bar_prompt")
        verify(plugin, never()).onUrlSubmitted()
        verify(plugin, never()).onSearchSubmitted()
    }

    @Test
    fun whenOpenDuckAiWithoutQueryThenDoesNotFireOnAiPromptSubmitted() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        setBrowserShowing(true)

        testee.openDuckAiQuery(query = "", autoPrompt = false, entryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT)

        verify(plugin).onInputSubmitted()
        verify(plugin, never()).onAiPromptSubmitted()
    }

    @Test
    fun whenOpenDuckAiWithPrefillThenDoesNotFireOnAiPromptSubmitted() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        setBrowserShowing(true)

        testee.openDuckAiQuery(query = "prefill", autoPrompt = false, entryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT)

        verify(plugin).onInputSubmitted()
        verify(plugin, never()).onAiPromptSubmitted()
    }

    @Test
    fun whenOpenDuckAiWithAutoPromptThenFiresOnAiPromptSubmitted() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        setBrowserShowing(true)
        whenever(mockDuckChat.getDuckChatUrl(eq("hello"), eq(true), any())).thenReturn(duckChatAutoPromptURL)

        testee.openDuckAiQuery(query = "hello", autoPrompt = true, entryPoint = DuckChatEntryPoint.ADDRESS_BAR_PROMPT)

        verify(plugin).onInputSubmitted()
        verify(plugin).onAiPromptSubmitted(source = "address_bar_prompt")
    }

    @Test
    fun whenOpenDuckAiChatByIdThenFiresOnChatSelectedOnBrowserInteractionsPlugins() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        setBrowserShowing(true)

        testee.openDuckAiChatById("https://duck.ai/chat?chatId=abc")

        verify(plugin).onChatSelected()
    }

    @Test
    fun whenOpenDuckAiChatByIdReusesNtpTabThenPreservesGenericCallbackWithoutUrlClassification() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        setBrowserShowing(false)
        whenever(mockOmnibarConverter.convertQueryToUrl("https://duck.ai/chat?chatId=abc", null))
            .thenReturn("https://duck.ai/chat?chatId=abc")

        testee.openDuckAiChatById("https://duck.ai/chat?chatId=abc")

        verify(plugin, times(1)).onChatSelected()
        verify(plugin, times(1)).onInputSubmitted()
        verify(plugin, never()).onSearchSubmitted()
        verify(plugin, never()).onUrlSubmitted()
    }

    @Test
    fun whenDuckAiChatPromptSubmittedThenFiresOnInputSubmittedAndOnAiPromptSubmitted() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockDuckAiTabSessionRepository.getEntryPointSource("abc")).thenReturn(null)

        testee.onDuckAiChatPromptSubmitted()
        advanceUntilIdle()

        verify(plugin).onInputSubmitted()
        verify(plugin).onAiPromptSubmitted(source = null)
    }

    @Test
    fun whenDuckAiChatPromptSubmittedThenSourceIsTheTabsRecordedEntryPoint() = runTest {
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))
        whenever(mockDuckAiTabSessionRepository.getEntryPointSource("abc")).thenReturn("address_bar_prompt")

        testee.onDuckAiChatPromptSubmitted()
        advanceUntilIdle()

        verify(plugin).onAiPromptSubmitted(source = "address_bar_prompt")
    }

    @Test
    fun whenBrowserRefreshTriggerPluginEmitsThenNavigationRefreshCommandIssued() = runTest {
        browserRefreshTriggerFlow.emit(Unit)
        advanceUntilIdle()

        assertCommandIssued<NavigationCommand.Refresh>()
    }

    @Test
    fun whenBrowserRefreshTriggerPluginEmitsWhileTabHiddenThenNoRefreshUntilVisible() = runTest {
        testee.onViewHidden()
        advanceUntilIdle()

        browserRefreshTriggerFlow.emit(Unit)
        advanceUntilIdle()

        assertCommandNotIssued<NavigationCommand.Refresh>()

        testee.onViewVisible()
        advanceUntilIdle()

        assertCommandIssued<NavigationCommand.Refresh>()
    }

    @Test
    fun whenNavigationStateChangedCalledThenHandleResolvedUrlIsChecked() =
        runTest {
            testee.navigationStateChanged(buildWebNavigation("https://example.com"))

            verify(mockShowOnAppLaunchHandler).handleResolvedUrlStorage(eq("https://example.com"), any(), any())
        }

    @Test
    fun whenTabSwitcherPressedAndUserOnSiteThenPixelIsSent() =
        runTest {
            givenTabManagerData()
            setBrowserShowing(true)
            val domain = "https://www.example.com"
            givenCurrentSite(domain)

            testee.userLaunchingTabSwitcher(Omnibar.ViewMode.Browser(domain), false)

            verify(mockPixel).fire(AppPixelName.TAB_MANAGER_OPENED_FROM_SITE, mapOf(PixelParameter.BROWSER_MODE to "regular"))
        }

    @Test
    fun whenTabSwitcherPressedAndUserOnNtpThenPixelIsSent() =
        runTest {
            givenTabManagerData()
            setBrowserShowing(false)

            testee.userLaunchingTabSwitcher(Omnibar.ViewMode.NewTab, false)

            verify(mockPixel).fire(
                AppPixelName.TAB_MANAGER_OPENED_FROM_NEW_TAB,
                mapOf(PixelParameter.FROM_FOCUSED_NTP to "false", PixelParameter.BROWSER_MODE to "regular"),
            )
        }

    @Test
    fun whenTabSwitcherPressedInFocusModeAndUserOnNtpThenPixelIsSent() =
        runTest {
            givenTabManagerData()
            setBrowserShowing(false)

            testee.userLaunchingTabSwitcher(Omnibar.ViewMode.NewTab, true)

            verify(mockPixel).fire(
                AppPixelName.TAB_MANAGER_OPENED_FROM_NEW_TAB,
                mapOf(PixelParameter.FROM_FOCUSED_NTP to "true", PixelParameter.BROWSER_MODE to "regular"),
            )
        }

    @Test
    fun whenTabSwitcherPressedAndUserOnSerpThenPixelIsSent() =
        runTest {
            givenTabManagerData()
            setBrowserShowing(true)
            whenever(mockDuckDuckGoUrlDetector.isDuckDuckGoUrl(any())).thenReturn(true)
            val domain = "https://duckduckgo.com/?q=test&atb=v395-1-wb&ia=web"
            givenCurrentSite(domain)

            testee.userLaunchingTabSwitcher(Omnibar.ViewMode.Browser(domain), false)

            verify(mockPixel).fire(AppPixelName.TAB_MANAGER_OPENED_FROM_SERP, mapOf(PixelParameter.BROWSER_MODE to "regular"))
        }

    @Test
    fun whenInitialisedThenDefaultBrowserMenuButtonIsNotShown() {
        assertFalse(browserViewState().showSelectDefaultBrowserMenuItem)
    }

    @Test
    fun whenDefaultBrowserMenuButtonVisibilityChangesThenShowIt() =
        runTest {
            defaultBrowserPromptsExperimentShowPopupMenuItemFlow.value = true
            assertTrue(browserViewState().showSelectDefaultBrowserMenuItem)
        }

    @Test
    fun whenDefaultBrowserMenuButtonClickedThenNotifyExperiment() =
        runTest {
            testee.onSetDefaultBrowserSelected()
            verify(mockAdditionalDefaultBrowserPrompts).onSetAsDefaultPopupMenuItemSelected()
        }

    @Test
    fun whenBrowserMenuLaunchedThenNotifyDefaultBrowserPromptsExperiment() =
        runTest {
            testee.onBrowserMenuLaunched(ViewMode.Browser("https://example.com"))
            verify(mockAdditionalDefaultBrowserPrompts).onBrowserMenuLaunched()
        }

    @Test
    fun whenBrowserMenuLaunchedThenBrowserMenuAcknowledgementIsNotified() =
        runTest {
            testee.onBrowserMenuLaunched(ViewMode.Browser("https://example.com"))
            verify(mockBrowserMenuAcknowledgement).onBrowserMenuViewed(BrowserViewMode.Browser)
        }

    @Test
    fun whenBrowserMenuLaunchedInCustomTabThenBrowserMenuAcknowledgementStillReceivesTheMode() =
        runTest {
            testee.onBrowserMenuLaunched(ViewMode.CustomTab(0, "example.com", null))
            verify(mockBrowserMenuAcknowledgement).onBrowserMenuViewed(BrowserViewMode.CustomTab)
        }

    @Test
    fun whenBrowserMenuLaunchedInNonBrowserModeThenDoNotClearHighlight() =
        runTest {
            testee.onBrowserMenuLaunched(ViewMode.NewTab)
            verify(mockAdditionalDefaultBrowserPrompts, never()).onBrowserMenuLaunched()
        }

    private fun givenTabManagerData() =
        runTest {
            val tabCount = "61-80"
            val active7d = "21+"
            val inactive1w = "11-20"
            val inactive2w = "6-10"
            val inactive3w = "0"

            whenever(mockTabStatsBucketing.getNumberOfOpenTabs()).thenReturn(tabCount)
            whenever(mockTabStatsBucketing.getTabsActiveLastWeek()).thenReturn(active7d)
            whenever(mockTabStatsBucketing.getTabsActiveOneWeekAgo()).thenReturn(inactive1w)
            whenever(mockTabStatsBucketing.getTabsActiveTwoWeeksAgo()).thenReturn(inactive2w)
            whenever(mockTabStatsBucketing.getTabsActiveMoreThanThreeWeeksAgo()).thenReturn(inactive3w)
        }

    @Test
    fun whenSubmittedQueryIsDuckChatLinkThenOpenDuckChat() {
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink)
        whenever(mockOmnibarConverter.convertQueryToUrl("https://duckduckgo.com/?q=example&ia=chat&duckai=5", null)).thenReturn(
            "https://duckduckgo.com/?q=example&ia=chat&duckai=5",
        )
        testee.onUserSubmittedQuery("https://duckduckgo.com/?q=example&ia=chat&duckai=5")
        mockDuckChat.openDuckChatWithPrefill("example", DuckChatEntryPoint.DIRECT_URL)
    }

    @Test
    fun whenSubmittedQueryIsDuckChatLinkWithoutQueryThenOpenDuckChatWithoutQuery() {
        whenever(mockSpecialUrlDetector.determineType(anyString())).thenReturn(SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink)
        whenever(mockOmnibarConverter.convertQueryToUrl("https://duckduckgo.com/?ia=chat", null)).thenReturn("https://duckduckgo.com/?ia=chat")
        testee.onUserSubmittedQuery("https://duckduckgo.com/?ia=chat")
        mockDuckChat.openDuckChat(DuckChatEntryPoint.DIRECT_URL)
    }

    @Test
    fun whenProcessJsCallbackMessageForDuckChatThenEmitResponse() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            val jsCallbackData = JsCallbackData(JSONObject(), "", "", "")
            whenever(
                mockDuckChatJSHelper.processJsCallbackMessage(
                    anyString(),
                    anyString(),
                    anyOrNull(),
                    anyOrNull(),
                    any(),
                    anyOrNull(),
                    any(),
                    any(),
                    anyOrNull(),
                    eq(true),
                ),
            ).thenReturn(jsCallbackData)
            testee.processJsCallbackMessage(
                DUCK_CHAT_FEATURE_NAME,
                "method",
                "id",
                data = null,
                false,
            ) { "someUrl" }
            verify(mockDuckChatJSHelper).processJsCallbackMessage(
                eq(DUCK_CHAT_FEATURE_NAME),
                eq("method"),
                eq("id"),
                anyOrNull(),
                any(),
                anyOrNull(),
                any(),
                any(),
                anyOrNull(),
                eq(true),
            )
            testee.contentScopeJsResponseFlow.test {
                assertEquals(jsCallbackData, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            assertCommandNotIssued<Command.SendResponseToJs>()
        }

    @Test
    fun whenProcessJsCallbackMessageForDuckChatThenPassTabUrlAsPageUrl() =
        runTest {
            val serpUrl = "https://duckduckgo.com/?q=test"
            loadUrl(serpUrl)

            testee.processJsCallbackMessage(
                DUCK_CHAT_FEATURE_NAME,
                "openAIChat",
                "id",
                data = null,
                false,
            ) { "someUrl" }

            verify(mockDuckChatJSHelper).processJsCallbackMessage(
                eq(DUCK_CHAT_FEATURE_NAME),
                eq("openAIChat"),
                eq("id"),
                anyOrNull(),
                any(),
                anyOrNull(),
                any(),
                any(),
                eq(serpUrl),
                eq(true),
            )
        }

    @Test
    fun whenProcessJsCallbackMessageForDuckChatAndResponseIsNullThenNoResponseEmitted() =
        runTest {
            whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
            whenever(
                mockDuckChatJSHelper.processJsCallbackMessage(
                    anyString(),
                    anyString(),
                    anyOrNull(),
                    anyOrNull(),
                    any(),
                    anyOrNull(),
                    any(),
                    any(),
                    anyOrNull(),
                    eq(true),
                ),
            ).thenReturn(null)
            testee.processJsCallbackMessage(
                DUCK_CHAT_FEATURE_NAME,
                "method",
                "id",
                data = null,
                false,
            ) { "someUrl" }
            verify(mockDuckChatJSHelper).processJsCallbackMessage(
                eq(DUCK_CHAT_FEATURE_NAME),
                eq("method"),
                eq("id"),
                anyOrNull(),
                any(),
                anyOrNull(),
                any(),
                any(),
                anyOrNull(),
                eq(true),
            )
            testee.contentScopeJsResponseFlow.test {
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            assertCommandNotIssued<Command.SendResponseToJs>()
        }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedWithoutFocusThenGetsDuckChatUrl() {
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatURL, null)).thenReturn(duckChatURL)
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        val plugin: BrowserInteractionsPlugin = mock()
        whenever(mockBrowserInteractionsPlugins.getPlugins()).thenReturn(listOf(plugin))

        testee.onDuckChatOmnibarButtonClicked(query = "example", isNtp = false)

        verify(mockDuckChat).getDuckChatUrl(eq("example"), eq(false), any())
        verify(plugin).onInputSubmitted()
        verify(plugin, never()).onAiPromptSubmitted()
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedWithNullQueryWithoutFocusThenGetsDuckChatUrl() {
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatURL, null)).thenReturn(duckChatURL)
        testee.onDuckChatOmnibarButtonClicked(query = null, isNtp = false)
        verify(mockDuckChat).getDuckChatUrl(eq(""), eq(false), any())
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedWhenOnNtpWithNullQueryThenGetsDuckChatUrl() {
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatURL, null)).thenReturn(duckChatURL)
        testee.onDuckChatOmnibarButtonClicked(query = null, isNtp = true)
        verify(mockDuckChat).getDuckChatUrl(eq(""), eq(false), any())
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedWhenOnNtpWithBlankQueryThenGetsDuckChatUrl() {
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatURL, null)).thenReturn(duckChatURL)
        testee.onDuckChatOmnibarButtonClicked(query = " ", isNtp = true)
        verify(mockDuckChat).getDuckChatUrl(eq(" "), eq(false), any())
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedUnfocusedWithContextualModeThenShowsContextualSheet() {
        mockDuckAiContextualModeFlow.value = true

        testee.onDuckChatOmnibarButtonClicked(query = "example", isNtp = false)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it is Command.ShowDuckAIContextualMode })
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedOnNtpWithBlankQueryThenShowsContextualMenu() {
        mockDuckAiContextualModeFlow.value = true

        testee.onDuckChatOmnibarButtonClicked(query = null, isNtp = true)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.allValues.any { it is Command.ShowDuckAIContextualMode })
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedOnNtpWithTypedQueryThenOpensDuckChatNotMenu() {
        mockDuckAiContextualModeFlow.value = true
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatURL, null)).thenReturn(duckChatURL)

        testee.onDuckChatOmnibarButtonClicked(query = "example", isNtp = true)

        verify(mockDuckChat).getDuckChatUrl(eq("example"), eq(false), any())
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertFalse(commandCaptor.allValues.any { it is Command.ShowDuckAIContextualMode })
    }

    @Test
    fun whenOpenDuckChatFromOmnibarOnNtpThenOpensDuckChatWithoutPrompt() {
        whenever(mockOmnibarConverter.convertQueryToUrl(duckChatURL, null)).thenReturn(duckChatURL)

        testee.openDuckChatFromOmnibar(query = null)

        verify(mockDuckChat).getDuckChatUrl(eq(""), eq(false), any())
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedOnNtpUnfocusedThenNavigatesToDuckChatUrl() = runTest {
        val duckAIUrl = "https://duckduckgo.com/?q=test"
        whenever(mockDuckChat.getDuckChatUrl(any(), any(), any())).thenReturn(duckAIUrl)
        whenever(mockOmnibarConverter.convertQueryToUrl(duckAIUrl, null)).thenReturn(duckAIUrl)

        testee.onDuckChatOmnibarButtonClicked(query = "example", isNtp = true)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val command = commandCaptor.lastValue as Navigate
        assertEquals(duckAIUrl, command.url)
    }

    @Test
    fun whenPageFinishedWithMaliciousSiteBlockedThenDoNotUpdateSite() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
                maliciousSiteStatus = PHISHING,
            )
        val site: Site = mock()
        whenever(site.url).thenReturn("http://malicious.com")
        whenever(site.maliciousSiteStatus).thenReturn(PHISHING)
        testee.siteLiveData.value = site

        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), exampleUrl)

        assertEquals("http://malicious.com", testee.siteLiveData.value?.url)
        assertEquals(PHISHING, testee.siteLiveData.value?.maliciousSiteStatus)
    }

    @Test
    fun whenPageCommitVisibleWithMaliciousSiteBlockedThenDoNotUpdateSite() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
                maliciousSiteStatus = PHISHING,
            )
        val site: Site = mock()
        whenever(site.url).thenReturn("http://malicious.com")
        whenever(site.maliciousSiteStatus).thenReturn(PHISHING)
        testee.siteLiveData.value = site

        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 100), exampleUrl)

        assertEquals("http://malicious.com", testee.siteLiveData.value?.url)
        assertEquals(PHISHING, testee.siteLiveData.value?.maliciousSiteStatus)
    }

    @Test
    fun whenProgressChangedWithMaliciousSiteBlockedThenDoNotUpdateSite() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
                maliciousSiteStatus = PHISHING,
            )
        val site: Site = mock()
        whenever(site.url).thenReturn("http://malicious.com")
        whenever(site.maliciousSiteStatus).thenReturn(PHISHING)
        testee.siteLiveData.value = site

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        assertEquals("http://malicious.com", testee.siteLiveData.value?.url)
        assertEquals(PHISHING, testee.siteLiveData.value?.maliciousSiteStatus)
    }

    @Test
    fun whenPageFinishedWithNullSiteThenDoNotUpdateState() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = false,
                maliciousSiteBlocked = false,
            )

        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), exampleUrl)

        assertNull(testee.siteLiveData.value)
        assertFalse(browserViewState().browserShowing)
    }

    @Test
    fun whenPageCommitVisibleWithNullSiteThenDoNotUpdateState() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = false,
                maliciousSiteBlocked = false,
            )

        testee.onPageCommitVisible(WebViewNavigationState(mockStack, 100), exampleUrl)

        assertNull(testee.siteLiveData.value)
        assertFalse(browserViewState().browserShowing)
    }

    @Test
    fun whenAutoConsentPopupHandledWithNullSiteThenDoNotPostCommand() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = false,
            )

        testee.onAutoConsentPopUpHandled(true)

        assertCommandNotIssued<ShowAutoconsentAnimation>()
        assertCommandNotIssued<EnqueueCookiesAnimation>()
    }

    @Test
    fun whenAutoConsentPopupHandledWithMaliciousSiteBlockedThenDoNotPostCommand() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
                maliciousSiteStatus = PHISHING,
            )

        testee.onAutoConsentPopUpHandled(true)

        assertCommandNotIssued<ShowAutoconsentAnimation>()
    }

    @Test
    fun whenAutoConsentPopupHandledWithNotMaliciousSiteBlockedThenPostCommand() {
        givenCurrentSite("https://example.com")
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = false,
                maliciousSiteStatus = null,
            )

        testee.onAutoConsentPopUpHandled(true)

        assertCommandIssued<ShowAutoconsentAnimation>()
    }

    @Test
    fun whenAutoConsentPopupHandledOffMainThreadThenPostCommandOnMainThread() = runTest(
        StandardTestDispatcher(coroutineRule.testDispatcher.scheduler),
    ) {
        givenCurrentSite("https://example.com")
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = false,
                maliciousSiteStatus = null,
            )
        // Autoconsent reports from its JS bridge thread; restore LiveData's main-thread check and a queuing Main
        // dispatcher so posting a command from that thread fails instead of passing silently.
        val mainThread = Thread.currentThread()
        ArchTaskExecutor.getInstance().setDelegate(
            object : TaskExecutor() {
                override fun executeOnDiskIO(runnable: Runnable) = runnable.run()
                override fun postToMainThread(runnable: Runnable) = runnable.run()
                override fun isMainThread() = Thread.currentThread() == mainThread
            },
        )
        coroutineRule.setMainDispatcher(StandardTestDispatcher(testScheduler))

        var backgroundFailure: Throwable? = null
        val jsBridgeThread = Thread {
            try {
                testee.onAutoConsentPopUpHandled(false)
            } catch (e: Throwable) {
                backgroundFailure = e
            }
        }
        jsBridgeThread.start()
        jsBridgeThread.join()
        advanceUntilIdle()

        assertNull(backgroundFailure)
        assertCommandIssued<ShowAutoconsentAnimation>()
    }

    @Test
    fun whenAutoConsentPopupHandledWithTrackersBlockedThenEnqueueCookiesAnimation() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = false,
                maliciousSiteStatus = null,
            )

        val site = givenCurrentSite("https://example.com")
        whenever(site.trackerCount).thenReturn(5)
        testee.siteLiveData.value = site

        testee.onAutoConsentPopUpHandled(true)

        assertCommandIssued<EnqueueCookiesAnimation> {
            assertTrue(isCosmetic)
        }
    }

    @Test
    fun whenAutoConsentPopupHandledWithNoTrackersBlockedThenShowAutoconsentAnimation() {
        givenCurrentSite("https://example.com")
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = false,
                maliciousSiteStatus = null,
            )

        testee.onAutoConsentPopUpHandled(true)

        assertCommandIssued<ShowAutoconsentAnimation>()
    }

    @Test
    fun whenAutoConsentPopupHandledWithNoTrackersThenShowAutoconsentAnimation() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = false,
                maliciousSiteStatus = null,
            )

        val site = givenCurrentSite("https://example.com")
        whenever(site.trackerCount).thenReturn(0)
        testee.siteLiveData.value = site

        testee.onAutoConsentPopUpHandled(true)

        assertCommandIssued<ShowAutoconsentAnimation>()
    }

    @Test
    fun whenAutoConsentPopupHandledAndCosmeticTrueThenFireAnimationShownCosmeticPixel() {
        givenCurrentSite("https://example.com")
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = false,
                maliciousSiteStatus = null,
            )

        testee.onAutoConsentPopUpHandled(true)

        verify(mockAutoconsentPixelManager).fireDailyPixel(AutoConsentPixel.AUTOCONSENT_ANIMATION_SHOWN_COSMETIC_DAILY)
    }

    @Test
    fun whenAutoConsentPopupHandledAndCosmeticFalseThenFireAnimationShownPixel() {
        givenCurrentSite("https://example.com")
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = false,
                maliciousSiteStatus = null,
            )

        testee.onAutoConsentPopUpHandled(false)

        verify(mockAutoconsentPixelManager).fireDailyPixel(AutoConsentPixel.AUTOCONSENT_ANIMATION_SHOWN_DAILY)
    }

    @Test
    fun whenAutoConsentPopupHandledAndMaliciousSiteBlockedThenNoPixelFired() {
        testee.browserViewState.value =
            testee.browserViewState.value?.copy(
                browserShowing = true,
                maliciousSiteBlocked = true,
                maliciousSiteStatus = PHISHING,
            )

        testee.onAutoConsentPopUpHandled(true)

        verify(mockAutoconsentPixelManager, never()).fireDailyPixel(any())
    }

    @Test
    fun whenLoadingUrlWithTrackersAnimationEnabledThenLastAnimatedUrlIsUpdatedImmediately() = runTest {
        whenever(mockAddressBarTrackersAnimationManager.shouldShowAnimation(anyOrNull(), anyOrNull())).thenReturn(true)

        loadUrl("https://www.example.com")

        // Verify shouldShowAnimation is called with updated lastAnimatedUrl on second navigation
        // The second call should pass the first URL as lastAnimatedUrl
        loadUrl("https://www.example.com/page2")

        // Verify that by the second load, the manager received the first URL as lastAnimatedUrl
        verify(mockAddressBarTrackersAnimationManager, times(2)).shouldShowAnimation(anyOrNull(), anyOrNull())

        // The first call should have null as lastAnimatedUrl
        // The second call should have the first URL as lastAnimatedUrl (immediate update)
        val captor = argumentCaptor<String>()
        verify(mockAddressBarTrackersAnimationManager, times(2)).shouldShowAnimation(anyOrNull(), captor.capture())

        // First navigation: lastAnimatedUrl was null
        assertNull(captor.firstValue)
        // Second navigation: lastAnimatedUrl should be the first URL (updated immediately)
        assertEquals("https://www.example.com", captor.secondValue)
    }

    @Test
    fun whenVisitSiteThenUpdateLoadingViewStateAndOmnibarViewState() {
        testee.browserViewState.value =
            browserViewState().copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
                showPrivacyShield = HighlightableButton.Gone,
                fireButton = HighlightableButton.Gone,
            )
        testee.loadingViewState.value = loadingViewState().copy(isLoading = false)

        testee.onMaliciousSiteUserAction(VisitSite, exampleUrl.toUri(), Feed.PHISHING, false)

        assertEquals(
            loadingViewState().copy(
                isLoading = true,
                trackersAnimationEnabled = true,
                progress = 20,
                url = exampleUrl,
            ),
            loadingViewState(),
        )
        assertEquals(
            omnibarViewState().copy(
                omnibarText = exampleUrl,
                navigationChange = true,
            ),
            omnibarViewState(),
        )
    }

    @Test
    fun whenVisitSiteThenUpdateLoadingViewStateAndOmnibarViewStateAndFullUrlDisabled() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)

        testee.browserViewState.value =
            browserViewState().copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
                showPrivacyShield = HighlightableButton.Gone,
                fireButton = HighlightableButton.Gone,
            )
        testee.loadingViewState.value = loadingViewState().copy(isLoading = false)

        testee.onMaliciousSiteUserAction(VisitSite, exampleUrl.toUri(), Feed.PHISHING, false)

        assertEquals(
            loadingViewState().copy(
                isLoading = true,
                trackersAnimationEnabled = true,
                progress = 20,
                url = exampleUrl,
            ),
            loadingViewState(),
        )
        assertEquals(
            omnibarViewState().copy(
                omnibarText = shortExampleUrl,
                navigationChange = true,
            ),
            omnibarViewState(),
        )
    }

    @Test
    fun whenLeaveSiteAndCustomTabThenEmitCloseCustomTab() {
        testee.onMaliciousSiteUserAction(LeaveSite, exampleUrl.toUri(), Feed.PHISHING, true)
        assertCommandIssued<CloseCustomTab>()
    }

    @Test
    fun whenLeaveSiteAndNotCustomTabThenEmitEscapeMaliciousSite() =
        runTest {
            val mockLiveSelectedTab = mock<LiveData<TabEntity>>()
            whenever(mockLiveSelectedTab.value).thenReturn(TabEntity("ID"))
            whenever(mockTabRepository.liveSelectedTab).thenReturn(mockLiveSelectedTab)

            testee.onMaliciousSiteUserAction(LeaveSite, exampleUrl.toUri(), Feed.PHISHING, false)

            assertCommandIssued<EscapeMaliciousSite>()
            assertCommandIssued<LaunchNewTab>()
            verify(mockTabRepository).deleteTabAndSelectSource("ID")
        }

    @Test
    fun whenLearnMoreThenEmitOpenBrokenSiteLearnMore() {
        testee.onMaliciousSiteUserAction(LearnMore, exampleUrl.toUri(), Feed.PHISHING, false)
        assertCommandIssued<OpenBrokenSiteLearnMore>()
    }

    @Test
    fun whenReportErrorThenEmitOpenBrokenSiteLearnMore() {
        testee.onMaliciousSiteUserAction(ReportError, exampleUrl.toUri(), Feed.PHISHING, false)
        assertCommandIssued<ReportBrokenSiteError>()
    }

    @Test
    fun whenUserClicksDaxTryASearchBubbleCtaDismissButtonThenHideOnboardingDaxBubbleCtaCommandIssuedAndPixelFired() =
        runTest {
            val cta = DaxTryASearchBubbleCta(
                mockOnboardingStore,
                mockAppInstallStore,
                isLightTheme = true,
                deviceInfo = mockDeviceInfo,
            )

            testee.onUserClickCtaDismissButton(cta)

            assertCommandIssued<HideOnboardingDaxBubbleCta> {
                assertEquals(cta, this.daxBubbleCta)
            }
            verify(mockPixel).fire(ONBOARDING_DAX_CTA_DISMISS_BUTTON, mapOf(PixelParameter.CTA_SHOWN to DAX_INITIAL_CTA))
        }

    @Test
    fun whenUserClicksDaxSerpCtaDismissButtonThenHideOnboardingDaxDialogCommandIssuedAndPixelFired() =
        runTest {
            val cta = DaxSerpContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)

            testee.onUserClickCtaDismissButton(cta)

            assertCommandIssued<HideOnboardingDaxDialog> {
                assertEquals(cta, this.onboardingCta)
            }
            verify(mockPixel).fire(ONBOARDING_DAX_CTA_DISMISS_BUTTON, mapOf(PixelParameter.CTA_SHOWN to DAX_SERP_CTA))
        }

    @Test
    fun whenRecordErrorCodeThenProvideValueToErrorHandler() {
        val site = givenCurrentSite("some.domain")
        val siteCaptor = argumentCaptor<Site>()
        val errorUrl = "some.domain"
        val errorValue = "error value"

        testee.recordErrorCode(url = errorUrl, error = errorValue)

        verify(mockSiteErrorHandler).handleError(currentSite = siteCaptor.capture(), urlWithError = eq(errorUrl), error = eq(errorValue))
        assertEquals(site.url, siteCaptor.lastValue.url)
    }

    @Test
    fun whenRecordHttpErrorCodeThenProvideValueToErrorHandler() {
        val site = givenCurrentSite("some.domain")
        val siteCaptor = argumentCaptor<Site>()
        val errorUrl = "some.domain"
        val errorValue = -1

        testee.recordHttpErrorCode(url = errorUrl, statusCode = errorValue)

        verify(mockSiteHttpErrorHandler).handleError(currentSite = siteCaptor.capture(), urlWithError = eq(errorUrl), error = eq(errorValue))
        assertEquals(site.url, siteCaptor.lastValue.url)
    }

    @Test
    fun whenRecordErrorCodeNotMatchingCurrentSiteThenProvideValueToErrorHandler() {
        val site = givenCurrentSite("some.domain")
        val siteCaptor = argumentCaptor<Site>()
        val errorUrl = "error.com"
        val errorValue = "error value"

        testee.recordErrorCode(url = errorUrl, error = errorValue)

        verify(mockSiteErrorHandler).handleError(currentSite = siteCaptor.capture(), urlWithError = eq(errorUrl), error = eq(errorValue))
        assertEquals(site.url, siteCaptor.lastValue.url)
    }

    @Test
    fun whenRecordHttpErrorCodeNotMatchingCurrentSiteThenProvideValueToErrorHandler() {
        val site = givenCurrentSite("some.domain")
        val siteCaptor = argumentCaptor<Site>()
        val errorUrl = "error.com"
        val errorValue = -1

        testee.recordHttpErrorCode(url = errorUrl, statusCode = errorValue)

        verify(mockSiteHttpErrorHandler).handleError(currentSite = siteCaptor.capture(), urlWithError = eq(errorUrl), error = eq(errorValue))
        assertEquals(site.url, siteCaptor.lastValue.url)
    }

    @Test
    fun whenSiteLoadedThenAssignCachedErrors() {
        val site = givenCurrentSite("some.domain")

        verify(mockSiteErrorHandler).assignErrorsAndClearCache(site)
        verify(mockSiteHttpErrorHandler).assignErrorsAndClearCache(site)
    }

    @Test
    fun whenProcessJsCallbackMessageForSubscriptionsThenEmitResponse() =
        runTest {
            fakeBufferedSubscriptionBridgeRepliesFeature.self().setRawStoredState(State(enable = true))
            val response = JsCallbackData(
                params = JSONObject().put("platform", "android"),
                featureName = SUBSCRIPTIONS_FEATURE_NAME,
                method = "handshake",
                id = "id",
            )
            whenever(mockSubscriptionsJSHelper.processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, "handshake", "id", null, null))
                .thenReturn(response)
            testee.processJsCallbackMessage(
                featureName = SUBSCRIPTIONS_FEATURE_NAME,
                method = "handshake",
                id = "id",
                data = null,
            ) { "someUrl" }
            testee.contentScopeJsResponseFlow.test {
                assertEquals(response, awaitItem())
                expectNoEvents()
            }
            assertCommandNotIssued<Command.SendResponseToJs>()
        }

    @Test
    fun whenProcessJsCallbackMessageForSubscriptionsWithDefaultFlagThenSendResponseCommand() = runTest {
        val response = JsCallbackData(
            params = JSONObject().put("platform", "android"),
            featureName = SUBSCRIPTIONS_FEATURE_NAME,
            method = "handshake",
            id = "id",
        )
        whenever(mockSubscriptionsJSHelper.processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, "handshake", "id", null, null))
            .thenReturn(response)

        testee.contentScopeJsResponseFlow.test {
            testee.processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, "handshake", "id", null) { "someUrl" }
            testScheduler.runCurrent()
            expectNoEvents()
        }
        assertCommandIssued<Command.SendResponseToJs> {
            assertEquals(response, data)
        }
    }

    @Test
    fun whenSubscriptionHandshakeRepliesBecomeReadyWhileViewStoppedThenDeliverBothInOrder() = runTest {
        fakeBufferedSubscriptionBridgeRepliesFeature.self().setRawStoredState(State(enable = true))
        val firstReply = CompletableDeferred<JsCallbackData>()
        val secondReply = CompletableDeferred<JsCallbackData>()
        whenever(mockSubscriptionsJSHelper.processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, "handshake", "first", null, null))
            .doSuspendableAnswer { firstReply.await() }
        whenever(mockSubscriptionsJSHelper.processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, "handshake", "second", null, null))
            .doSuspendableAnswer { secondReply.await() }
        val viewLifecycleOwner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.STARTED }
        }
        testee.command.removeObserver(mockCommandObserver)
        testee.command.observe(viewLifecycleOwner, mockCommandObserver)

        try {
            testee.contentScopeJsResponseFlow.test {
                testee.processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, "handshake", "first", null) { "someUrl" }
                testee.processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, "handshake", "second", null) { "someUrl" }
                testScheduler.runCurrent()
                expectNoEvents()
                viewLifecycleOwner.lifecycle.currentState = Lifecycle.State.CREATED

                secondReply.complete(JsCallbackData(JSONObject(), SUBSCRIPTIONS_FEATURE_NAME, "handshake", "second"))
                testScheduler.runCurrent()
                firstReply.complete(JsCallbackData(JSONObject(), SUBSCRIPTIONS_FEATURE_NAME, "handshake", "first"))
                testScheduler.runCurrent()

                assertEquals("second", awaitItem().id)
                assertEquals("first", awaitItem().id)
                expectNoEvents()
            }
        } finally {
            viewLifecycleOwner.lifecycle.currentState = Lifecycle.State.DESTROYED
        }
    }

    @Test
    fun whenProcessJsCallbackMessageForSubscriptionsAndResponseIsNullThenNoResponseEmitted() =
        runTest {
            fakeBufferedSubscriptionBridgeRepliesFeature.self().setRawStoredState(State(enable = true))
            val method = "openSubscriptionPurchase"
            whenever(mockSubscriptionsJSHelper.processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, method, "id", null, null)).thenReturn(null)
            testee.processJsCallbackMessage(
                featureName = SUBSCRIPTIONS_FEATURE_NAME,
                method = method,
                id = "id",
                data = null,
            ) { "someUrl" }
            verify(mockSubscriptionsJSHelper).processJsCallbackMessage(SUBSCRIPTIONS_FEATURE_NAME, method, "id", null, null)
            testee.contentScopeJsResponseFlow.test {
                expectNoEvents()
            }
            assertCommandNotIssued<Command.SendResponseToJs>()
        }

    @Test
    fun whenShowFullSiteAddressSettingDisabledThenOmnibarIsRefreshed() =
        runTest {
            // Because it is flow-based implementation, we just need to update the flow
            // to call the refresh omnibar command
            isFullSiteAddressEnabledFlow.emit(false)

            assertCommandIssued<Command.RefreshOmnibar>()
        }

    @Test
    fun whenShowFullSiteAddressSettingEnabledThenOmnibarIsRefreshed() =
        runTest {
            isFullSiteAddressEnabledFlow.emit(false)

            testee.onViewResumed()

            isFullSiteAddressEnabledFlow.emit(true)

            testee.onViewResumed()

            assertCommandIssued<Command.RefreshOmnibar>()
        }

    @Test
    fun whenSetBrowserBackgroundWithBuckOnboardingDisabledAndLightModeEnabledThenSetBrowserBackgroundCommandIssuedWithCorrectColor() {
        testee.setBrowserBackground(lightModeEnabled = true)

        assertCommandIssued<Command.SetBrowserBackground> {
            assertEquals(CommonR.drawable.onboarding_background_bitmap_light, this.backgroundRes)
        }
    }

    @Test
    fun whenSetBrowserBackgroundWithBuckOnboardingDisabledAndDarkModeEnabledThenSetBrowserBackgroundCommandIssuedWithCorrectColor() {
        testee.setBrowserBackground(lightModeEnabled = false)

        assertCommandIssued<Command.SetBrowserBackground> {
            assertEquals(CommonR.drawable.onboarding_background_bitmap_dark, this.backgroundRes)
        }
    }

    @Test
    fun whenInitializedThenQueryOrFullUrlIsEmptyString() {
        assertEquals("", omnibarViewState().queryOrFullUrl)
    }

    @Test
    fun whenLoadingUrlThenQueryOrFullUrlIsUpdated() =
        runTest {
            testee.omnibarViewState.value = omnibarViewState().copy(omnibarText = "foo", queryOrFullUrl = "foo")
            loadUrl("https://example.com")

            assertEquals("https://example.com", omnibarViewState().queryOrFullUrl)
        }

    @Test
    fun whenPageChangesToNewUrlThenViewStatesAreUpdatedCorrectly() =
        runTest {
            // Setup initial state
            val initialUrl = "https://example.com"
            val newUrl = "https://example.org"
            val title = "Example Page"

            // First load initial URL
            loadUrl(initialUrl)

            // Then navigate to a new URL with title
            testee.navigationStateChanged(buildWebNavigation(originalUrl = initialUrl, currentUrl = newUrl, title = title))

            // Verify browser view state is updated
            assertTrue(browserViewState().browserShowing)

            // Verify omnibar state is updated with the new URL
            assertEquals(newUrl, omnibarViewState().omnibarText)
            assertEquals(newUrl, omnibarViewState().queryOrFullUrl)

            // Verify loading state reflects the completed navigation
            assertFalse(loadingViewState().isLoading)
        }

    @Test
    fun whenPageChangesToNewUrlAndFullUrlDisabledThenViewStatesAreUpdatedCorrectly() =
        runTest {
            // Setup initial state
            val initialUrl = "https://example.org"
            val title = "Example Page"
            isFullSiteAddressEnabledFlow.emit(false)

            // First load initial URL
            loadUrl(initialUrl)

            // Then navigate to a new URL with title
            testee.navigationStateChanged(buildWebNavigation(originalUrl = initialUrl, currentUrl = exampleUrl, title = title))

            // Verify browser view state is updated
            assertTrue(browserViewState().browserShowing)

            // Verify omnibar state is updated with the new URL
            assertEquals(shortExampleUrl, omnibarViewState().omnibarText)
            assertEquals(exampleUrl, omnibarViewState().queryOrFullUrl)

            // Verify loading state reflects the completed navigation
            assertFalse(loadingViewState().isLoading)
        }

    @Test
    fun whenNavigatingThenQueryOrFullUrlIsPreserved() =
        runTest {
            loadUrl(exampleUrl)

            testee.navigationStateChanged(buildWebNavigation(exampleUrl))

            assertEquals(exampleUrl, omnibarViewState().queryOrFullUrl)
        }

    @Test
    fun whenNavigatingAndFullUrlDisabledThenQueryOrFullUrlIsPreserved() =
        runTest {
            isFullSiteAddressEnabledFlow.emit(false)

            loadUrl(exampleUrl)

            testee.navigationStateChanged(buildWebNavigation(exampleUrl))

            assertEquals(exampleUrl, omnibarViewState().queryOrFullUrl)
        }

    @Test
    fun whenRecoveringFromWarningPageThenQueryOrFullUrlIsEmptied() =
        runTest {
            loadUrl("https://example.com")

            testee.recoverFromWarningPage(false)

            assertEquals("", omnibarViewState().omnibarText)
            assertEquals("", omnibarViewState().queryOrFullUrl)
        }

    @Test
    fun whenMaliciousSiteVisitedThenQueryOrFullUrlUpdates() {
        testee.browserViewState.value =
            browserViewState().copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
            )
        testee.loadingViewState.value = loadingViewState().copy(isLoading = false)

        testee.onMaliciousSiteUserAction(VisitSite, exampleUrl.toUri(), Feed.PHISHING, false)

        assertEquals(exampleUrl, omnibarViewState().queryOrFullUrl)
    }

    @Test
    fun whenMaliciousSiteVisitedAndFullUrlDisabledThenQueryOrFullUrlUpdates() = runTest {
        isFullSiteAddressEnabledFlow.emit(false)

        testee.browserViewState.value =
            browserViewState().copy(
                browserShowing = false,
                maliciousSiteBlocked = true,
            )
        testee.loadingViewState.value = loadingViewState().copy(isLoading = false)

        testee.onMaliciousSiteUserAction(VisitSite, exampleUrl.toUri(), Feed.PHISHING, false)

        assertEquals(exampleUrl, omnibarViewState().queryOrFullUrl)
    }

    @Test
    fun whenFireMenuSelectedAndFireButtonHighlightedThenHighlightIsCleared() = runTest {
        testee.browserViewState.value = browserViewState().copy(fireButton = HighlightableButton.Visible(highlighted = true))

        testee.onFireMenuSelected(Omnibar.ViewMode.Browser(exampleUrl))

        val viewState = testee.browserViewState.value
        assertNotNull(viewState)
        assertFalse((viewState!!.fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenFireMenuSelectedAndFireButtonNotHighlightedThenStateUnchanged() = runTest {
        testee.browserViewState.value = browserViewState().copy(fireButton = HighlightableButton.Visible(highlighted = false))

        testee.onFireMenuSelected(Omnibar.ViewMode.Browser(exampleUrl))

        val viewState = testee.browserViewState.value
        assertNotNull(viewState)
        assertFalse((viewState!!.fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenFireMenuSelectedAndDuckAIModeThenPixelFired() = runTest {
        testee.browserViewState.value = browserViewState()

        testee.onFireMenuSelected(Omnibar.ViewMode.DuckAI)

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_FIRE_BUTTON_TAPPED)
    }

    @Test
    fun whenCustomQuerySubmittedWithBrandDesignSearchBubbleThenSuggestionCustomFired() = runTest {
        whenever(mockOnboardingStore.getSearchOptions()).thenReturn(emptyList())
        whenever(mockOmnibarConverter.convertQueryToUrl("my own search", null)).thenReturn("https://duckduckgo.com/?q=my+own+search")
        val cta = DaxTryASearchBubbleCta(mockOnboardingStore, mockAppInstallStore, true, mockDeviceInfo)
        setCta(cta)

        testee.onUserSubmittedQuery("my own search")

        verify(mockOnboardingPixelSender).fireContextual(ONBOARDING_SEARCH, OnboardingPixelAction.SuggestionClicked(fromSuggestion = false))
    }

    @Test
    fun whenFireMenuSelectedWithBrandDesignFireCtaThenFireButtonEngageFired() = runTest {
        val cta =
            DaxFireButtonContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        setCta(cta)

        testee.onFireMenuSelected(Omnibar.ViewMode.Browser(exampleUrl))

        verify(mockOnboardingPixelSender).fireContextual(ONBOARDING_FIRE_BUTTON, OnboardingPixelAction.Clicked(engaged = true))
    }

    @Test
    fun whenBrandDesignSerpOkClickedThenEngageFiredButNotDismiss() = runTest {
        val cta = DaxSerpContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        setCta(cta)

        testee.onUserClickCtaOkButton(cta)

        verify(mockOnboardingPixelSender).fireContextual(ONBOARDING_SEARCH_RESULTS, OnboardingPixelAction.Clicked(engaged = true))
        verify(mockOnboardingPixelSender, never()).fireContextual(ONBOARDING_SEARCH_RESULTS, OnboardingPixelAction.Clicked(engaged = false))
    }

    @Test
    fun whenShouldOverrideWithSiteSuggestionsContextualCtaThenSuggestionClickedCustomFired() = runTest {
        val cta =
            DaxSiteSuggestionsContextualCta(
                mockOnboardingStore,
                mockAppInstallStore,
                isLightTheme = true,
                deviceInfo = mockDeviceInfo,
            )
        setCta(cta)

        testee.onShouldOverride()

        verify(mockOnboardingPixelSender).fireContextual(ONBOARDING_VISIT_SITE, OnboardingPixelAction.SuggestionClicked(fromSuggestion = false))
    }

    @Test
    fun whenPrivacyShieldSelectedWithBrandDesignTrackersBlockedCtaThenClickedEngageFired() = runTest {
        val cta = DaxTrackersBlockedContextualCta(
            mockOnboardingStore,
            mockAppInstallStore,
            emptyList(),
            mockSettingsDataStore,
            isLightTheme = true,
            deviceInfo = mockDeviceInfo,
        )
        setCta(cta)

        testee.onPrivacyShieldSelected()

        verify(mockOnboardingPixelSender).fireContextual(ONBOARDING_TRACKERS_BLOCKED, OnboardingPixelAction.Clicked(engaged = true))
    }

    @Test
    fun whenPrivacyShieldSelectedWithUnrelatedCtaThenNoPixelFired() = runTest {
        val cta = DaxSerpContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        setCta(cta)

        testee.onPrivacyShieldSelected()

        verifyNoInteractions(mockOnboardingPixelSender)
    }

    @Test
    fun whenEvaluateSerpLogoStateCalledWithDuckDuckGoUrlThenExtractSerpLogoCommandIssued() {
        givenCurrentSite("https://duckduckgo.com/?q=test")
        val ddgUrl = "https://duckduckgo.com/?q=test"
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, ddgUrl)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val commands = commandCaptor.allValues
        assertTrue(
            "ExtractSerpLogo command should be issued when SERP logos feature is enabled and URL is DuckDuckGo query",
            commands.any { it is Command.ExtractSerpLogo && it.currentUrl == ddgUrl },
        )
    }

    @Test
    fun whenEvaluateSerpLogoStateCalledWithNonDuckDuckGoUrlThenExtractSerpLogoCommandNotIssued() {
        val nonDdgUrl = "https://example.com/search?q=test"
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, nonDdgUrl)

        val commands = commandCaptor.allValues
        assertFalse(
            "ExtractSerpLogo command should NOT be issued for non-DuckDuckGo URLs even when feature is enabled",
            commands.any { it is Command.ExtractSerpLogo },
        )
    }

    @Test
    fun whenEvaluateSerpLogoStateCalledWithNonDuckDuckGoUrlThenSerpLogoIsCleared() {
        givenCurrentSite("https://example.com/search?q=test")
        val nonDdgUrl = "https://example.com/search?q=test"
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.omnibarViewState.value = omnibarViewState().copy(serpLogo = SerpLogo.EasterEgg(logoUrl = "some-logo-url", isFavourite = false))
        testee.pageFinished(mockWebView, webViewNavState, nonDdgUrl)

        assertNull("SERP logo should be cleared when navigating to non-DuckDuckGo URL", omnibarViewState().serpLogo)
    }

    @Test
    fun whenOnStartTrackersAnimationCalledThenStartAddressBarTrackersAnimationCommandIssued() = runTest {
        loadUrl("https://www.example.com")

        testee.onStartTrackersAnimation()

        assertCommandIssued<Command.StartAddressBarTrackersAnimation>()
    }

    @Test
    fun whenSpaNavigationAndOmnibarNotFocusedThenAdBlockingBadgeShown() = runTest {
        loadUrl("https://www.youtube.com")
        givenAdBlockingBadgeWillShow()

        testee.onHistoryUrlChanged("https://www.youtube.com/watch?v=abc")
        advanceUntilIdle() // let the launched decision coroutine run

        assertCommandIssued<Command.StartAdBlockingAnimation>()
    }

    @Test
    fun whenAdBlockingAnimationSuppressedThenClaimReleasedAndTrackersCanAnimate() = runTest {
        loadUrl("https://www.youtube.com")
        givenAdBlockingBadgeWillShow()

        // Ad-blocking claims exclusivity for the page...
        testee.onHistoryUrlChanged("https://www.youtube.com/watch?v=abc")
        advanceUntilIdle() // let the launched decision coroutine run
        testee.onStartTrackersAnimation()
        assertCommandNotIssued<Command.StartAddressBarTrackersAnimation>()

        // ...but if the omnibar reports the badge was suppressed (focused), the claim is released.
        testee.onAdBlockingAnimationSuppressed()
        testee.onStartTrackersAnimation()
        assertCommandIssued<Command.StartAddressBarTrackersAnimation>()
    }

    @Test
    fun whenSameVideoRepeatEventReturnsRetainThenClaimKeptAndTrackersStaySuppressed() = runTest {
        loadUrl("https://www.youtube.com")
        givenAdBlockingBadgeWillShow()

        testee.onHistoryUrlChanged("https://www.youtube.com/watch?v=abc")
        advanceUntilIdle()

        mockAdBlockingOmnibarAnimationProvider.stub {
            onBlocking { getAnimation(any(), any()) } doReturn AdBlockingAnimation.Retain
        }
        testee.onHistoryUrlChanged("https://www.youtube.com/watch?v=abc")
        advanceUntilIdle()

        testee.onStartTrackersAnimation()
        assertCommandNotIssued<Command.StartAddressBarTrackersAnimation>()
    }

    @Test
    fun whenSpaNavigationsFireRapidlyThenBadgeStillShown() = runTest {
        loadUrl("https://www.youtube.com")
        givenAdBlockingBadgeWillShow()

        testee.onHistoryUrlChanged("https://www.youtube.com/watch?v=a")
        testee.onHistoryUrlChanged("https://www.youtube.com/watch?v=b")
        advanceTimeBy(1L)

        assertCommandIssued<Command.StartAdBlockingAnimation>()
    }

    @Test
    fun whenNavigatingAwayBeforeDeferredBadgeShownThenStaleBadgeNotShownOnNewPage() = runTest {
        val video = "https://www.youtube.com/watch?v=abc"
        val nonVideo = "https://www.youtube.com/results?search_query=cats"
        mockAdBlockingOmnibarAnimationProvider.stub {
            onBlocking { getAnimation(any(), any()) } doReturn AdBlockingAnimation.Skip
            onBlocking { getAnimation(eq(video), any()) } doReturn AdBlockingAnimation.Show(icon = 1, text = 2)
        }

        testee.loadingViewState.value = LoadingViewState(isLoading = true)
        loadUrl(video)
        assertCommandNotIssued<Command.StartAdBlockingAnimation>()

        // Navigate to a non-video page (NewPage); its load completing must not flush the stale video badge.
        testee.navigationStateChanged(buildWebNavigation(currentUrl = nonVideo, originalUrl = nonVideo))
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))

        assertCommandNotIssued<Command.StartAdBlockingAnimation>()
    }

    @Test
    fun whenDeferredVideoBadgeAndSameVideoRepeatEventThenBadgeStillShownAndTrackersSuppressed() = runTest {
        val video = "https://www.youtube.com/watch?v=abc"
        mockAdBlockingOmnibarAnimationProvider.stub {
            onBlocking { getAnimation(any(), any()) } doReturn AdBlockingAnimation.Skip
            onBlocking { getAnimation(eq(video), any()) } doReturn AdBlockingAnimation.Show(icon = 1, text = 2)
        }
        testee.loadingViewState.value = LoadingViewState(isLoading = true)
        loadUrl(video) // NewPage while loading: badge deferred
        assertCommandNotIssued<Command.StartAdBlockingAnimation>()

        // YouTube fires a repeat same-video url event during the same load (returns Retain); it must not
        // drop the deferred badge.
        mockAdBlockingOmnibarAnimationProvider.stub {
            onBlocking { getAnimation(any(), any()) } doReturn AdBlockingAnimation.Retain
        }
        testee.onHistoryUrlChanged(video)
        advanceUntilIdle()

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertCommandIssued<Command.StartAdBlockingAnimation>()

        // Claim is held for the shown badge, so trackers stay suppressed.
        testee.onStartTrackersAnimation()
        assertCommandNotIssued<Command.StartAddressBarTrackersAnimation>()
    }

    @Test
    fun whenDeferredVideoBadgeAndNewNonVideoPageThenBadgeNotShownAndTrackersCanAnimate() = runTest {
        val video = "https://www.youtube.com/watch?v=abc"
        val nonVideo = "https://www.youtube.com/results?search_query=cats"
        mockAdBlockingOmnibarAnimationProvider.stub {
            onBlocking { getAnimation(any(), any()) } doReturn AdBlockingAnimation.Skip
            onBlocking { getAnimation(eq(video), any()) } doReturn AdBlockingAnimation.Show(icon = 1, text = 2)
        }
        testee.loadingViewState.value = LoadingViewState(isLoading = true)
        loadUrl(video) // NewPage while loading: badge deferred
        assertCommandNotIssued<Command.StartAdBlockingAnimation>()

        // A new (non-video) page load supersedes the deferred badge; its completion must not flush it.
        loadUrl(nonVideo)
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertCommandNotIssued<Command.StartAdBlockingAnimation>()

        // The new page returned Skip, so the claim is released and trackers can animate.
        testee.onStartTrackersAnimation()
        assertCommandIssued<Command.StartAddressBarTrackersAnimation>()
    }

    @Test
    fun whenDeferredVideoBadgeAndSpaNavigationAwayThenBadgeNotShownAndClaimReleased() = runTest {
        val video = "https://www.youtube.com/watch?v=abc"
        val search = "https://www.youtube.com/results?search_query=cats"
        mockAdBlockingOmnibarAnimationProvider.stub {
            onBlocking { getAnimation(any(), any()) } doReturn AdBlockingAnimation.Skip
            onBlocking { getAnimation(eq(video), any()) } doReturn AdBlockingAnimation.Show(icon = 1, text = 2)
        }
        testee.loadingViewState.value = LoadingViewState(isLoading = true)
        loadUrl(video) // NewPage while loading: badge deferred
        assertCommandNotIssued<Command.StartAdBlockingAnimation>()

        // SPA away to a non-video url (returns Skip): the deferred badge is dropped and the claim released.
        testee.onHistoryUrlChanged(search)
        advanceUntilIdle()

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertCommandNotIssued<Command.StartAdBlockingAnimation>()

        testee.onStartTrackersAnimation()
        assertCommandIssued<Command.StartAddressBarTrackersAnimation>()
    }

    @Test
    fun whenPageLoadInProgressAndOmnibarNotFocusedThenAdBlockingBadgeDeferredUntilProgressReaches100() = runTest {
        givenAdBlockingBadgeWillShow()
        testee.loadingViewState.value = LoadingViewState(isLoading = true)
        loadUrl("https://www.youtube.com/watch?v=abc")

        assertCommandNotIssued<Command.StartAdBlockingAnimation>()

        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        assertCommandIssued<Command.StartAdBlockingAnimation>()
    }

    @Test
    fun whenPageLoadNavigationButNotLoadingThenAdBlockingBadgeShownImmediately() = runTest {
        givenAdBlockingBadgeWillShow()
        testee.loadingViewState.value = LoadingViewState(isLoading = false)
        loadUrl("https://www.youtube.com/watch?v=abc")

        assertCommandIssued<Command.StartAdBlockingAnimation>()
    }

    @Test
    fun whenPageLoadCompletesBeforePageChangedThenAdBlockingBadgeStillShown() = runTest {
        givenAdBlockingBadgeWillShow()
        setBrowserShowing(true)

        // Simulate the race: progress reaches 100 before the (async) pageChanged runs.
        testee.progressChanged(100, WebViewNavigationState(mockStack, 100))
        loadUrl("https://www.youtube.com/watch?v=abc")

        assertCommandIssued<Command.StartAdBlockingAnimation>()
    }

    @Test
    fun whenFavouriteLogoSetThenExtractSerpLogoNotIssued() = runTest {
        favouriteLogoFlow.value = "https://example.com/favourite-logo.png"

        val ddgUrl = "https://duckduckgo.com/?q=test"
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, ddgUrl)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val commands = commandCaptor.allValues
        assertFalse(
            "ExtractSerpLogo command should NOT be issued when a favourite is set",
            commands.any { it is Command.ExtractSerpLogo },
        )
    }

    @Test
    fun whenFavouriteLogoSetThenSerpLogoIsSetToFavourite() = runTest {
        val favouriteUrl = "https://example.com/favourite-logo.png"
        favouriteLogoFlow.value = favouriteUrl

        givenCurrentSite("https://duckduckgo.com/?q=test")
        val ddgUrl = "https://duckduckgo.com/?q=test"
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, ddgUrl)

        assertEquals(
            "serpLogo should be set to the favourite EasterEgg when a favourite is set",
            SerpLogo.EasterEgg(logoUrl = favouriteUrl, isFavourite = true),
            omnibarViewState().serpLogo,
        )
    }

    @Test
    fun whenSearchResultsPageLoadedThenOnSearchResultsPage() {
        loadUrl("https://duckduckgo.com/?q=test")

        assertTrue(testee.isOnSearchResultsPage())
    }

    @Test
    fun whenNonSearchPageLoadedThenNotOnSearchResultsPage() {
        loadUrl("duck://player/abc123")

        assertFalse(testee.isOnSearchResultsPage())
    }

    @Test
    fun whenFavouriteLogoSetAndSerpLoadsAfterNonSerpPageThenFavouriteShownBeforePageFinishes() = runTest {
        val favouriteUrl = "https://example.com/favourite-logo.png"
        favouriteLogoFlow.value = favouriteUrl
        loadUrl("https://example.com/page")

        loadUrl("https://duckduckgo.com/?q=test")

        assertEquals(SerpLogo.EasterEgg(logoUrl = favouriteUrl, isFavourite = true), omnibarViewState().serpLogo)
    }

    @Test
    fun whenNoFavouriteLogoSetThenExtractSerpLogoIssued() = runTest {
        favouriteLogoFlow.value = null

        givenCurrentSite("https://duckduckgo.com/?q=test")
        val ddgUrl = "https://duckduckgo.com/?q=test"
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, ddgUrl)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val commands = commandCaptor.allValues
        assertTrue(
            "ExtractSerpLogo command should be issued when no favourite is set",
            commands.any { it is Command.ExtractSerpLogo && it.currentUrl == ddgUrl },
        )
    }

    @Test
    fun whenFavouriteLogoClearedOnSerpPageThenSerpLogoSetToNormal() = runTest {
        val ddgUrl = "https://duckduckgo.com/?q=test"
        loadUrl(ddgUrl)

        val favouriteUrl = "https://example.com/favourite-logo.png"
        favouriteLogoFlow.value = favouriteUrl

        advanceUntilIdle()

        // Verify favourite logo is set
        assertEquals(
            "serpLogo should be set to favourite EasterEgg initially",
            SerpLogo.EasterEgg(logoUrl = favouriteUrl, isFavourite = true),
            omnibarViewState().serpLogo,
        )

        // Clear the favourite
        favouriteLogoFlow.value = null
        // Advance scheduler to process the state change
        advanceUntilIdle()

        // serpLogo should now be Normal (showing Dax)
        assertEquals(
            "serpLogo should be Normal when favourite is cleared on SERP page",
            SerpLogo.Normal,
            omnibarViewState().serpLogo,
        )
    }

    @Test
    fun whenFavouriteLogoClearedOnNonSerpPageThenSerpLogoUnchanged() = runTest {
        val favouriteUrl = "https://example.com/favourite-logo.png"
        favouriteLogoFlow.value = favouriteUrl

        val nonDdgUrl = "https://example.com/page"

        // Load non-SERP page - use loadUrl to properly set up site/url
        loadUrl(nonDdgUrl)

        // serpLogo should be null for non-SERP pages
        assertNull(
            "serpLogo should be null on non-SERP page",
            omnibarViewState().serpLogo,
        )

        // Clear the favourite
        favouriteLogoFlow.value = null

        // Wait for flow to emit
        advanceUntilIdle()

        // serpLogo should still be null (no change for non-SERP pages)
        assertNull(
            "serpLogo should remain null when favourite is cleared on non-SERP page",
            omnibarViewState().serpLogo,
        )
    }

    private fun aCredential(): LoginCredentials = LoginCredentials(domain = null, username = null, password = null)

    private fun assertShowHistoryCommandSent(expectedStackSize: Int) {
        assertCommandIssued<ShowBackNavigationHistory> {
            assertEquals(expectedStackSize, history.size)
        }
    }

    private fun buildNavigationHistoryStack(stackSize: Int) {
        val history = mutableListOf<NavigationHistoryEntry>()
        for (i in 0 until stackSize) {
            history.add(NavigationHistoryEntry(url = "$i.example.com"))
        }

        testee.navigationStateChanged(buildWebNavigation(navigationHistory = history))
    }

    private fun givenCustomHeadersProviderReturnsGpcHeader() {
        fakeCustomHeadersPlugin.headers = mapOf(GPC_HEADER to GPC_HEADER_VALUE)
    }

    private fun givenCustomHeadersProviderReturnsNoHeaders() {
        fakeCustomHeadersPlugin.headers = emptyMap()
    }

    private fun givenCustomHeadersProviderReturnsAndroidFeaturesHeader() {
        fakeCustomHeadersPlugin.headers = mapOf(X_DUCKDUCKGO_ANDROID_HEADER to "TEST_VALUE")
    }

    private suspend fun givenFireButtonPulsing(dismissedCta: CtaId = DAX_DIALOG_TRACKERS_FOUND) {
        whenever(mockUserStageStore.getUserAppStage()).thenReturn(AppStage.DAX_ONBOARDING)
        dismissedCtaDaoChannel.send(listOf(DismissedCta(dismissedCta)))
    }

    private inline fun <reified T : Command> assertCommandIssued(instanceAssertions: T.() -> Unit = {}) {
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val issuedCommand = commandCaptor.allValues.find { it is T }
        assertNotNull(issuedCommand)
        (issuedCommand as T).apply { instanceAssertions() }
    }

    private inline fun <reified T : Command> assertCommandNotIssued() {
        val defaultMockingDetails = DefaultMockingDetails(mockCommandObserver)
        if (defaultMockingDetails.invocations.isNotEmpty()) {
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val issuedCommand = commandCaptor.allValues.find { it is T }
            assertNull(issuedCommand)
        }
    }

    private inline fun <reified T : Command> assertCommandIssuedTimes(times: Int) {
        if (times == 0) {
            assertCommandNotIssued<T>()
        } else {
            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
            val timesIssued = commandCaptor.allValues.count { it is T }
            assertEquals(times, timesIssued)
        }
    }

    private fun givenInvalidatedGlobalLayout() {
        testee.globalLayoutState.value = GlobalLayoutViewState.Invalidated
    }

    private fun givenOneActiveTabSelected() {
        selectedTabLiveData.value = TabEntity("TAB_ID", "https://example.com", "", skipHome = false, viewed = true, position = 0)
        testee.loadData("TAB_ID", "https://example.com", false, false)
    }

    private fun givenFireproofWebsiteDomain(vararg fireproofWebsitesDomain: String) {
        fireproofWebsitesDomain.forEach {
            fireproofWebsiteDao.insert(FireproofWebsiteEntity(domain = it))
        }
    }

    private fun givenLoginDetected(domain: String) = LoginDetected(authLoginDomain = "", forwardedToDomain = domain)

    private fun givenCurrentSite(domain: String): Site {
        val site: Site = mock()
        whenever(site.url).thenReturn(domain)
        whenever(site.nextUrl).thenReturn(domain)
        whenever(site.uri).thenReturn(Uri.parse(domain))
        whenever(site.realBrokenSiteContext).thenReturn(mockBrokenSiteContext)
        val siteLiveData = MutableLiveData<Site>()
        siteLiveData.value = site
        whenever(mockTabRepository.retrieveSiteData("TAB_ID")).thenReturn(siteLiveData)
        testee.loadData("TAB_ID", domain, false, false)

        return site
    }

    private fun setBrowserShowing(isBrowsing: Boolean) {
        testee.browserViewState.value = browserViewState().copy(browserShowing = isBrowsing)
    }

    private fun setDesktopBrowsingMode(desktopBrowsingMode: Boolean) {
        testee.browserViewState.value = browserViewState().copy(isDesktopBrowsingMode = desktopBrowsingMode)
    }

    private fun setCta(cta: Cta) {
        testee.ctaViewState.value = ctaViewState().copy(cta = cta)
    }

    private fun aTabEntity(id: String): TabEntity = TabEntity(tabId = id, position = 0)

    private fun givenDisableTrackerAnimationOnRestartFeature(enabled: Boolean) {
        fakeAndroidConfigBrowserFeature.disableTrackerAnimationOnRestart().setRawStoredState(State(enable = enabled))
    }

    private fun loadTabWithId(tabId: String) {
        testee.loadData(tabId, initialUrl = null, skipHome = false, isExternal = false)
    }

    private fun loadUrl(
        url: String?,
        title: String? = null,
        isBrowserShowing: Boolean = true,
    ) = runTest {
        whenever(mockDuckPlayer.observeUserPreferences()).thenReturn(flowOf(UserPreferences(false, Disabled)))

        setBrowserShowing(isBrowserShowing)
        testee.navigationStateChanged(buildWebNavigation(originalUrl = url, currentUrl = url, title = title))
    }

    @Suppress("SameParameterValue")
    private fun updateUrl(
        originalUrl: String?,
        currentUrl: String?,
        isBrowserShowing: Boolean,
    ) = runTest {
        whenever(mockDuckPlayer.isSimulatedYoutubeNoCookie(anyUri())).thenReturn(false)
        setBrowserShowing(isBrowserShowing)
        testee.navigationStateChanged(buildWebNavigation(originalUrl = originalUrl, currentUrl = currentUrl))
    }

    @Suppress("SameParameterValue")
    private fun onProgressChanged(
        url: String?,
        newProgress: Int,
    ) {
        testee.navigationStateChanged(buildWebNavigation(originalUrl = url, currentUrl = url, progress = newProgress))
    }

    private fun overrideUrl(
        url: String,
        isBrowserShowing: Boolean = true,
    ) {
        setBrowserShowing(isBrowserShowing)
        testee.willOverrideUrl(newUrl = url)
    }

    private fun setupNavigation(
        skipHome: Boolean = false,
        isBrowsing: Boolean,
        isMaliciousSiteBlocked: Boolean = false,
        canGoForward: Boolean = false,
        canGoBack: Boolean = false,
        stepsToPreviousPage: Int = 0,
    ) {
        testee.skipHome = skipHome
        setBrowserShowing(isBrowsing)
        setMaliciousSiteBlocked(isMaliciousSiteBlocked)
        val nav = buildWebNavigation(canGoForward = canGoForward, canGoBack = canGoBack, stepsToPreviousPage = stepsToPreviousPage)
        testee.navigationStateChanged(nav)
    }

    private fun setMaliciousSiteBlocked(isMaliciousSiteBlocked: Boolean) {
        testee.browserViewState.value = browserViewState().copy(maliciousSiteBlocked = isMaliciousSiteBlocked)
    }

    private fun captureCommands(): KArgumentCaptor<Command> {
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        return commandCaptor
    }

    private fun clearAccessibilitySettings() {
        context
            .getSharedPreferences(AccessibilitySettingsSharedPreferences.FILENAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun buildWebNavigation(
        currentUrl: String? = null,
        originalUrl: String? = null,
        title: String? = null,
        canGoForward: Boolean = false,
        canGoBack: Boolean = false,
        stepsToPreviousPage: Int = 0,
        progress: Int? = null,
        navigationHistory: List<NavigationHistoryEntry> = emptyList(),
    ): WebNavigationState {
        val nav: WebNavigationState = mock()
        whenever(nav.originalUrl).thenReturn(originalUrl)
        whenever(nav.currentUrl).thenReturn(currentUrl)
        whenever(nav.title).thenReturn(title)
        whenever(nav.canGoForward).thenReturn(canGoForward)
        whenever(nav.canGoBack).thenReturn(canGoBack)
        whenever(nav.stepsToPreviousPage).thenReturn(stepsToPreviousPage)
        whenever(nav.progress).thenReturn(progress)
        whenever(nav.navigationHistory).thenReturn(navigationHistory)
        return nav
    }

    private fun buildFileChooserParams(
        acceptTypes: Array<String>,
        captureEnabled: Boolean = false,
    ): FileChooserParams =
        object : FileChooserParams() {
            override fun getAcceptTypes(): Array<String> = acceptTypes

            override fun getMode(): Int = 0

            override fun isCaptureEnabled(): Boolean = captureEnabled

            override fun getTitle(): CharSequence? = null

            override fun getFilenameHint(): String? = null

            override fun createIntent(): Intent = Intent()
        }

    private fun privacyShieldState() = testee.privacyShieldViewState.value!!

    private fun ctaViewState() = testee.ctaViewState.value!!

    private fun browserViewState() = testee.browserViewState.value!!

    private fun brandDesignDuckAiFireButtonCta() = DaxDuckAiFireButtonContextualCta(
        onboardingStore = mockOnboardingStore,
        appInstallStore = mockAppInstallStore,
        isLightTheme = true,
        deviceInfo = mockDeviceInfo,
    )

    private fun brandDesignTrackersBlockedCta() = DaxTrackersBlockedContextualCta(
        onboardingStore = mockOnboardingStore,
        appInstallStore = mockAppInstallStore,
        trackers = emptyList(),
        settingsDataStore = mockSettingsDataStore,
        isLightTheme = true,
        deviceInfo = mockDeviceInfo,
    )

    @Test
    fun whenAmazonLikeChallengeThenSingleBarThatNeverDecreasesAndCompletesOnRealPage() = runTest {
        enableHoldProgressOnChallenge()
        val url = "https://www.amazon.com/"
        givenQueryConvertsTo(url)
        val states = recordLoadingStates()

        testee.onUserSubmittedQuery(url)
        commitMainFrame(202)
        reportProgress(70)
        reportProgress(100)
        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), url)
        assertEquals(true, loadingViewState().isLoading)
        assertTrue(loadingViewState().progress < 100)

        advanceTimeBy(220)
        testee.willOverrideUrl(url)
        testee.onMainFrameNavigationDecided(true)
        commitMainFrame(200)
        listOf(10, 21, 60, 100).forEach { reportProgress(it) }

        assertEquals(1, states.loadingStarts())
        assertEquals(0, states.progressDecreasesWhileLoading())
        assertEquals(1, states.zipWithNext().count { (previous, current) -> previous.isLoading && !current.isLoading })
        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenChallengeHeldAndNoFollowUpNavigationThenBarCompletesAfterCutoff() = runTest {
        enableHoldProgressOnChallenge()
        givenHeldChallengePage()

        advanceTimeBy(2900)
        assertEquals(true, loadingViewState().isLoading)
        advanceTimeBy(200)

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenCutoffReleasedBarThenNextPageStartsNormally() = runTest {
        enableHoldProgressOnChallenge()
        givenHeldChallengePage()
        advanceTimeBy(3100)

        testee.willOverrideUrl("https://www.amazon.com/next")
        testee.onMainFrameNavigationDecided(true)
        commitMainFrame(200)
        reportProgress(30)

        assertEquals(true, loadingViewState().isLoading)
        assertEquals(30, loadingViewState().progress)
    }

    @Test
    fun whenAcceptedStatusThenHeld() {
        enableHoldProgressOnChallenge()
        testee.onMainFrameNavigationDecided(true)
        commitMainFrame(202)
        reportProgress(100)

        assertEquals(true, loadingViewState().isLoading)
        assertTrue(loadingViewState().progress < 100)
    }

    @Test
    fun whenForbiddenThenNotHeld() = assertErrorStatusNotHeld(403)

    @Test
    fun whenNotFoundThenNotHeld() = assertErrorStatusNotHeld(404)

    @Test
    fun whenServerErrorThenNotHeld() = assertErrorStatusNotHeld(500)

    private fun assertErrorStatusNotHeld(status: Int) {
        enableHoldProgressOnChallenge()
        testee.onMainFrameNavigationDecided(true)
        commitMainFrame(status)
        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenUserSubmitsDuringHoldThenNewBarProgressIsNotSwallowed() = runTest {
        enableHoldProgressOnChallenge()
        givenHeldChallengePage()
        givenQueryConvertsTo("https://example.com/other")

        testee.onUserSubmittedQuery("https://example.com/other")
        commitMainFrame(200)
        reportProgress(10)

        assertEquals(10, loadingViewState().progress)
        reportProgress(100)
        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenHeldAndFollowUpLeavesTabThenBarCompletes() = runTest {
        enableHoldProgressOnChallenge()
        givenHeldChallengePage()

        testee.willOverrideUrl("mailto:a@b.c")
        testee.onMainFrameNavigationDecided(false)

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenHeldAndErrorReceivedThenBarCompletes() = runTest {
        enableHoldProgressOnChallenge()
        givenHeldChallengePage()

        testee.onReceivedError(BAD_URL, "https://www.amazon.com/", "ERROR_UNKNOWN")

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenHoldFlagOffThenChallengeCompletesBarImmediately() {
        enableStartProgressAtIntent()
        testee.onMainFrameNavigationDecided(true)
        commitMainFrame(202)
        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenStartProgressAtIntentOffThenHoldHasNoEffect() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = false))
        fakeProgressBarUpgradeFeature.holdProgressOnChallengePage().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
        commitMainFrame(202)
        reportProgress(100)

        assertEquals(false, loadingViewState().isLoading)
    }

    @Test
    fun whenNormalPageRenavigatesBeforeItFinishedThenProgressMayDrop() {
        enableHoldProgressOnChallenge()
        val states = recordLoadingStates()

        testee.onMainFrameNavigationDecided(true)
        commitMainFrame(200)
        reportProgress(70)
        testee.onMainFrameNavigationDecided(true)
        commitMainFrame(200)
        reportProgress(33)

        assertEquals(1, states.progressDecreasesWhileLoading())
        assertEquals(33, loadingViewState().progress)
    }

    private fun enableHoldProgressOnChallenge() {
        enableStartProgressAtIntent()
        fakeProgressBarUpgradeFeature.holdProgressOnChallengePage().setRawStoredState(State(enable = true))
    }

    private fun commitMainFrame(statusCode: Int) {
        testee.onMainFrameNavigationCommitted()
        testee.onMainFrameCommitted(statusCode)
    }

    private fun givenHeldChallengePage() {
        testee.onMainFrameNavigationDecided(true)
        commitMainFrame(202)
        reportProgress(70)
        reportProgress(100)
        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), "https://www.amazon.com/")
    }

    private fun omnibarViewState() = testee.omnibarViewState.value!!

    private fun givenAdBlockingBadgeWillShow() {
        mockAdBlockingOmnibarAnimationProvider.stub {
            onBlocking { getAnimation(any(), any()) } doReturn AdBlockingAnimation.Show(icon = 1, text = 2)
        }
    }

    private fun loadingViewState() = testee.loadingViewState.value!!

    private fun enableStartProgressAtIntent() {
        fakeProgressBarUpgradeFeature.behaviourUpdate().setRawStoredState(State(enable = true))
        fakeProgressBarUpgradeFeature.startProgressAtIntent().setRawStoredState(State(enable = true))
        setBrowserShowing(true)
    }

    private fun reportProgress(progress: Int) = testee.progressChanged(progress, WebViewNavigationState(mockStack, progress))

    private fun completeLoadedPage() {
        reportProgress(50)
        reportProgress(100)
    }

    private fun givenCompletedPageThenSubmit(
        currentUrl: String,
        submittedUrl: String,
    ): List<LoadingViewState> {
        enableStartProgressAtIntent()
        completeLoadedPage()
        loadUrl(currentUrl)
        givenQueryConvertsTo(submittedUrl)
        val states = recordLoadingStates()

        testee.onUserSubmittedQuery(submittedUrl)

        return states
    }

    private fun recordLoadingStates(): List<LoadingViewState> {
        val states = mutableListOf<LoadingViewState>()
        testee.loadingViewState.observeForever { states.add(it) }
        return states
    }

    private fun recordLoadingAtNavigate(): List<Boolean> {
        val loadingAtNavigate = mutableListOf<Boolean>()
        testee.command.observeForever { if (it is Navigate) loadingAtNavigate.add(loadingViewState().isLoading) }
        return loadingAtNavigate
    }

    private fun List<LoadingViewState>.loadingStarts() = zipWithNext().count { (previous, current) -> !previous.isLoading && current.isLoading }

    private fun List<LoadingViewState>.progressDecreasesWhileLoading() =
        zipWithNext().count { (previous, current) -> previous.isLoading && current.isLoading && current.progress < previous.progress }

    private fun givenQueryConvertsTo(url: String) {
        whenever(mockOmnibarConverter.convertQueryToUrl(any(), anyOrNull(), any(), any())).thenReturn(url)
    }

    private fun givenNavigationRequestedThenSslError() {
        whenever(mockEnabledToggle.isEnabled()).thenReturn(true)
        givenCurrentSite(exampleUrl)
        enableStartProgressAtIntent()
        completeLoadedPage()
        testee.willOverrideUrl(exampleUrl)
        testee.onMainFrameNavigationDecided(true)
        val sslErrorResponse = SslErrorResponse(SslError(SslError.SSL_EXPIRED, aRSASslCertificate(), exampleUrl), EXPIRED, exampleUrl)
        testee.onReceivedSslError(aHandler(), sslErrorResponse)
    }

    private fun autoCompleteViewState() = testee.autoCompleteViewState.value!!

    private fun findInPageViewState() = testee.findInPageViewState.value!!

    private fun globalLayoutViewState() = testee.globalLayoutState.value!!

    private fun browserGlobalLayoutViewState() = testee.globalLayoutState.value!! as GlobalLayoutViewState.Browser

    private fun accessibilityViewState() = testee.accessibilityViewState.value!!

    fun anyUri(): Uri = any()

    class FakeCapabilityChecker(
        var enabled: Boolean,
    ) : AutofillCapabilityChecker {
        override suspend fun isAutofillEnabledByConfiguration(url: String) = enabled

        override suspend fun canInjectCredentialsToWebView(url: String) = enabled

        override suspend fun canSaveCredentialsFromWebView(url: String) = enabled

        override suspend fun canGeneratePasswordFromWebView(url: String) = enabled

        override suspend fun canAccessCredentialManagementScreen() = enabled
    }

    class FakePluginPoint(
        val plugin: FakePrivacyProtectionTogglePlugin,
    ) : PluginPoint<PrivacyProtectionTogglePlugin> {
        override fun getPlugins(): Collection<PrivacyProtectionTogglePlugin> = listOf(plugin)
    }

    class FakePrivacyProtectionTogglePlugin : PrivacyProtectionTogglePlugin {
        var toggleOff = 0
        var toggleOn = 0

        override suspend fun onToggleOff(origin: PrivacyToggleOrigin) {
            toggleOff++
        }

        override suspend fun onToggleOn(origin: PrivacyToggleOrigin) {
            toggleOn++
        }
    }

    class FakeCustomHeadersProvider(
        var headers: Map<String, String>,
    ) : CustomHeadersProvider {
        var lastBrowserMode: BrowserMode? = null

        override fun getCustomHeaders(url: String, browserMode: BrowserMode): Map<String, String> {
            lastBrowserMode = browserMode
            return headers
        }
    }

    class FakeContentScopeScriptsSubscriptionEventPlugin(
        private val eventData: SubscriptionEventData,
    ) : ContentScopeScriptsSubscriptionEventPlugin {
        override fun getSubscriptionEventData(): SubscriptionEventData = eventData
    }

    class FakeContentScopeScriptsSubscriptionEventPluginPoint : PluginPoint<ContentScopeScriptsSubscriptionEventPlugin> {

        private val plugins: MutableList<ContentScopeScriptsSubscriptionEventPlugin> = mutableListOf()

        fun addPlugins(plugins: List<ContentScopeScriptsSubscriptionEventPlugin>) {
            this.plugins.addAll(plugins)
        }

        override fun getPlugins(): Collection<ContentScopeScriptsSubscriptionEventPlugin> = plugins
    }

    @Test
    fun whenOnViewResumedWithNoPluginsThenNoSubscriptionEventsSent() = runTest {
        testee.onViewResumed()

        testee.subscriptionEventDataFlow.test {
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnViewResumedWithPluginsThenSubscriptionEventsSent() = runTest {
        val events = mutableListOf<SubscriptionEventData>().apply {
            add(
                SubscriptionEventData(
                    featureName = "event1",
                    subscriptionName = "subscription1",
                    params = JSONObject().put("param1", "value1"),
                ),
            )
            add(
                SubscriptionEventData(
                    featureName = "event2",
                    subscriptionName = "subscription2",
                    params = JSONObject().put("param2", "value2"),
                ),
            )
        }

        fakeContentScopeScriptsSubscriptionEventPluginPoint.addPlugins(
            events.map { FakeContentScopeScriptsSubscriptionEventPlugin(it) },
        )

        testee.onViewResumed()

        testee.subscriptionEventDataFlow.test {
            for (expectedEvent in events) {
                val emittedEvent = awaitItem()
                assertEquals(expectedEvent.featureName, emittedEvent.featureName)
                assertEquals(expectedEvent.subscriptionName, emittedEvent.subscriptionName)
                assertEquals(expectedEvent.params.toString(), emittedEvent.params.toString())
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenVpnMenuClickedWithNotSubscribedStateThenPixelFiredWithPillStatus() {
        testee.browserViewState.value = browserViewState().copy(
            vpnMenuState = VpnMenuState.NotSubscribed,
        )

        testee.onVpnMenuClicked(ViewMode.Browser(null))

        verify(mockPixel).fire(
            AppPixelName.MENU_ACTION_VPN_PRESSED,
            mapOf(PixelParameter.STATUS to VpnMenuState.NotSubscribed.pixelParam),
        )
    }

    @Test
    fun whenVpnMenuClickedWithNotSubscribedNoPillStateThenPixelFiredWithNoPillStatus() {
        testee.browserViewState.value = browserViewState().copy(
            vpnMenuState = VpnMenuState.NotSubscribedNoPill,
        )

        testee.onVpnMenuClicked(ViewMode.Browser(null))

        verify(mockPixel).fire(
            AppPixelName.MENU_ACTION_VPN_PRESSED,
            mapOf(PixelParameter.STATUS to VpnMenuState.NotSubscribedNoPill.pixelParam),
        )
    }

    @Test
    fun whenVpnMenuClickedWithSubscribedStateThenPixelFiredWithSubscribedStatus() {
        testee.browserViewState.value = browserViewState().copy(
            vpnMenuState = VpnMenuState.Subscribed(isVpnEnabled = true),
        )

        testee.onVpnMenuClicked(ViewMode.Browser(null))

        verify(mockPixel).fire(
            AppPixelName.MENU_ACTION_VPN_PRESSED,
            mapOf(PixelParameter.STATUS to VpnMenuState.Subscribed(isVpnEnabled = true).pixelParam),
        )
    }

    @Test
    fun whenVpnMenuClickedWithNotSubscribedStateThenLaunchSubscriptionWithAppMenuOrigin() {
        testee.browserViewState.value = browserViewState().copy(
            vpnMenuState = VpnMenuState.NotSubscribed,
        )

        testee.onVpnMenuClicked(ViewMode.Browser(null))

        assertCommandIssued<LaunchSubscription> {
            assertEquals("funnel_appmenu_android", uri.getQueryParameter("origin"))
        }
    }

    @Test
    fun whenVpnMenuClickedWithNotSubscribedStateInDuckAiModeThenLaunchSubscriptionWithAppMenuChatOrigin() {
        testee.browserViewState.value = browserViewState().copy(
            vpnMenuState = VpnMenuState.NotSubscribed,
        )

        testee.onVpnMenuClicked(ViewMode.DuckAI)

        assertCommandIssued<LaunchSubscription> {
            assertEquals("funnel_appmenu_android__chat", uri.getQueryParameter("origin"))
        }
    }

    @Test
    fun whenNewChatRequestedAndEmptyChatExistsThenSwitchToIt() = runTest {
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("empty", url = "https://duck.ai/")))
        whenever(mockDuckChat.isDuckChatUrl("https://duck.ai/".toUri())).thenReturn(true)

        testee.openNewDuckChatFromChatMenu()

        assertCommandIssued<Command.FocusEmptyDuckAiChat> { assertEquals("empty", tabId) }
        verify(mockDuckChat, never()).reportDuckChatEntry(any(), any(), any(), any())
        verify(mockDuckAiSessionCallback, never()).onNewChatCreated(any())
        verify(mockDuckAiSessionCallback, never()).onExitIntent(any(), any())
    }

    @Test
    fun whenBrowsingMenuNewChatRequestedAndBlankChatIdExistsThenSwitchToIt() = runTest {
        val url = "https://duck.ai/?chatID="
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("empty", url = url)))
        whenever(mockDuckChat.isDuckChatUrl(url.toUri())).thenReturn(true)

        testee.openNewDuckChat(ViewMode.Browser("https://example.com"))

        assertCommandIssued<Command.FocusEmptyDuckAiChat> { assertEquals("empty", tabId) }
    }

    @Test
    fun whenCurrentChatIsEmptyThenFocusItInsteadOfAnotherEmptyChat() = runTest {
        whenever(mockTabRepository.getTabs()).thenReturn(
            listOf(TabEntity("other", url = "https://duck.ai/"), TabEntity("abc", url = "https://duck.ai/")),
        )
        whenever(mockDuckChat.isDuckChatUrl("https://duck.ai/".toUri())).thenReturn(true)

        testee.openNewDuckChatFromChatMenu()

        verify(mockDuckAiSessionCallback, never()).onNewChatCreated(any())
        verify(mockDuckChat, never()).reportDuckChatEntry(any(), any(), any(), any())
        assertCommandNotIssued<Command.OpenInNewTab>()
        assertCommandIssued<Command.FocusEmptyDuckAiChat> { assertEquals("abc", tabId) }
    }

    @Test
    fun whenOnlyExistingConversationAndWebTabsExistThenCreateNewChat() = runTest {
        val url = "https://duck.ai/?chatID=conversation"
        whenever(mockTabRepository.getTabs()).thenReturn(
            listOf(TabEntity("web", url = "https://example.com"), TabEntity("chat", url = url)),
        )
        whenever(mockDuckChat.isDuckChatUrl(url.toUri())).thenReturn(true)

        testee.openNewDuckChatFromChatMenu()

        assertCommandIssued<Command.OpenInNewTab> { assertEquals(duckChatURL, query) }
    }

    @Test
    fun whenOnlySharedConversationExistsThenCreateNewChat() = runTest {
        val url = "https://duck.ai/share/shared-id"
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("shared", url = url)))
        whenever(mockDuckChat.isDuckChatUrl(url.toUri())).thenReturn(true)

        testee.openNewDuckChatFromChatMenu()

        assertCommandNotIssued<Command.FocusEmptyDuckAiChat>()
        assertCommandIssued<Command.OpenInNewTab> { assertEquals(duckChatURL, query) }
    }

    @Test
    fun whenNewChatRequestedBySwipingUpThenOpensNewTabWithEmptyChat() = runTest {
        testee.openNewDuckChatFromSwipeUp()

        assertCommandIssued<Command.OpenInNewTab> {
            assertEquals(duckChatURL, query)
            assertEquals("abc", sourceTabId)
        }
        verify(mockDuckAiSessionCallback).onNewChatCreated("abc")
        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.SWIPE_UP_NEW_CHAT, opensNewTab = true, hasPrompt = false)
    }

    @Test
    fun whenNewChatRequestedBySwipingUpAndCurrentChatIsEmptyThenItIsFocused() = runTest {
        whenever(mockTabRepository.getTabs()).thenReturn(listOf(TabEntity("abc", url = "https://duck.ai/")))
        whenever(mockDuckChat.isDuckChatUrl("https://duck.ai/".toUri())).thenReturn(true)

        testee.openNewDuckChatFromSwipeUp()

        assertCommandNotIssued<Command.OpenInNewTab>()
        assertCommandIssued<Command.FocusEmptyDuckAiChat> { assertEquals("abc", tabId) }
    }

    @Test
    fun whenNewChatRequestedFromChatMenuThenOpensNewTabWithEmptyChat() = runTest {
        testee.openNewDuckChatFromChatMenu()

        assertCommandIssued<Command.OpenInNewTab> {
            assertEquals(duckChatURL, query)
            assertEquals("abc", sourceTabId)
        }
        verify(mockDuckChatJSHelper, never()).onNativeAction(NativeAction.NEW_CHAT)
        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.DUCK_AI_NEW_CHAT, opensNewTab = true, hasPrompt = false)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_NEW_CHAT_TAPPED)
        verify(mockDuckAiSessionCallback).onNewChatCreated("abc")
        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
    }

    @Test
    fun whenNewChatRequestedFromBrowsingMenuOnDuckAiTabThenOpensNewTabWithDuckAiEntryPoint() = runTest {
        testee.openNewDuckChat(ViewMode.DuckAI)

        assertCommandIssued<Command.OpenInNewTab> {
            assertEquals(duckChatURL, query)
            assertEquals("abc", sourceTabId)
        }
        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.BROWSING_MENU_DUCKAI, opensNewTab = true, hasPrompt = false)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_SETTINGS_NEW_CHAT_TAB_TAPPED)
        verify(mockDuckAiSessionCallback).onNewChatCreated("abc")
        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
    }

    @Test
    fun whenNewChatRequestedFromBrowsingMenuOnWebpageThenNoNewChatRecordedForTheSession() = runTest {
        testee.openNewDuckChat(ViewMode.Browser("https://example.com"))

        verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.BROWSING_MENU_WEBPAGE, opensNewTab = true, hasPrompt = false)
        verify(mockDuckAiSessionCallback, never()).onNewChatCreated(any())
        verify(mockDuckAiSessionCallback, never()).onExitIntent(any(), any())
    }

    @Test
    fun whenNewVoiceChatRequestedFromBrowsingMenuThenSourceMatchesViewMode() = runTest {
        testee.openNewVoiceChat(ViewMode.NewTab)
        testee.openNewVoiceChat(ViewMode.Browser("https://example.com"))
        testee.openNewVoiceChat(ViewMode.DuckAI)

        verify(mockDuckChat).openVoiceDuckChat(DuckChatEntryPoint.BROWSING_MENU_NTP)
        verify(mockDuckChat).openVoiceDuckChat(DuckChatEntryPoint.BROWSING_MENU_WEBPAGE)
        verify(mockDuckChat).openVoiceDuckChat(DuckChatEntryPoint.BROWSING_MENU_DUCKAI)
    }

    @Test
    fun whenNewVoiceChatRequestedFromChatMenuThenOpensVoiceChatAndFiresPixels() = runTest {
        testee.openNewVoiceChatFromChatMenu()

        verify(mockDuckChat).openVoiceDuckChat(DuckChatEntryPoint.DUCK_AI_NEW_CHAT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_VOICE_CHAT_TAPPED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_VOICE_CHAT_TAPPED_DAILY, type = Daily())
    }

    @Test
    fun whenNewImageRequestedFromChatMenuThenOpensImageGenerationAndFiresPixels() = runTest {
        testee.openNewImageDuckChatFromChatMenu()

        verify(mockDuckChat).openDuckChatImageGeneration(DuckChatEntryPoint.DUCK_AI_NEW_CHAT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_IMAGE_TAPPED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_IMAGE_TAPPED_DAILY, type = Daily())
    }

    @Test
    fun whenNewTabSelectedFromChatMenuThenRecordsSessionExitAndFiresPixels() = runTest {
        testee.onNewTabFromChatMenuSelected()

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.NEW_TAB_OPENED)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_TAB_TAPPED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_TAB_TAPPED_DAILY, type = Daily())
    }

    @Test
    fun whenNewFireTabSelectedFromChatMenuThenRecordsSessionExitAndFiresPixels() = runTest {
        testee.onNewFireTabFromChatMenuSelected()

        verify(mockDuckAiSessionCallback).onExitIntent("abc", DuckAiSessionExitTrigger.FIRE_TAB_OPENED)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_FIRE_TAB_TAPPED_COUNT)
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_FIRE_TAB_TAPPED_DAILY, type = Daily())
    }

    @Test
    fun whenDuckChatMenuItemClickedThenOpenNewDuckChatTab() =
        runTest {
            whenever(mockDuckChat.wasOpenedBefore()).thenReturn(false)
            whenever(mockOmnibarConverter.convertQueryToUrl(duckChatURL, null)).thenReturn(duckChatURL)

            testee.openNewDuckChat(ViewMode.NewTab)

            verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

            val command = commandCaptor.lastValue as Command.OpenInNewTab
            assertTrue(command.query == duckChatURL)

            verify(mockDuckChat, never()).openDuckChat(any())
            verify(mockDuckChat).reportDuckChatEntry(DuckChatEntryPoint.BROWSING_MENU_NTP, opensNewTab = true, hasPrompt = false)
            verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_SETTINGS_NEW_CHAT_TAB_TAPPED)
        }

    @Test
    fun whenDefaultModelSettingsRequestedThenModelSelectionSettingsEventEmittedWithoutPixel() = runTest {
        val expectedEvent = SubscriptionEventData(
            featureName = "aiChat",
            subscriptionName = "submitOpenSettingsAction",
            params = JSONObject(),
        )
        whenever(mockDuckChatJSHelper.onNativeAction(NativeAction.DUCK_AI_MODEL_SELECTION_SETTINGS)).thenReturn(expectedEvent)

        testee.onDefaultModelSettingsRequested()

        testee.subscriptionEventDataFlow.test {
            assertEquals("submitOpenSettingsAction", awaitItem().subscriptionName)
            cancelAndIgnoreRemainingEvents()
        }
        verify(mockPixel, never()).fire(DuckChatPixelName.DUCK_CHAT_DUCK_AI_SETTINGS_TAPPED)
    }

    @Test
    fun whenCustomizeResponsesClickedThenSubscriptionEventEmitted() = runTest {
        val expectedEvent = SubscriptionEventData(
            featureName = "aiChat",
            subscriptionName = "submitCustomizeResponsesAction",
            params = JSONObject(),
        )
        whenever(mockDuckChatJSHelper.onNativeAction(NativeAction.CUSTOMIZE_RESPONSES)).thenReturn(expectedEvent)

        testee.onCustomizeResponsesClicked()

        testee.subscriptionEventDataFlow.test {
            val emittedEvent = awaitItem()
            assertEquals(expectedEvent.featureName, emittedEvent.featureName)
            assertEquals(expectedEvent.subscriptionName, emittedEvent.subscriptionName)
            assertEquals(expectedEvent.params.toString(), emittedEvent.params.toString())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOpenDuckChatHistoryAndAvailableThenLaunchDuckChatHistoryCommandEmitted() = runTest {
        testee.browserViewState.value = browserViewState().copy(showDuckChatHistoryOption = true)

        testee.openDuckChatHistory(DuckChatHistorySource.BROWSER_MENU)

        assertCommandIssued<Command.LaunchDuckChatHistory> { assertEquals(DuckChatHistorySource.BROWSER_MENU, source) }
        verify(mockDuckChatJSHelper, never()).onNativeAction(NativeAction.SIDEBAR)
    }

    @Test
    fun whenOpenDuckChatHistoryAndUnavailableThenSidebarFallbackEmitted() = runTest {
        val expectedEvent = SubscriptionEventData(
            featureName = "event1",
            subscriptionName = "subscription1",
            params = JSONObject(),
        )
        testee.browserViewState.value = browserViewState().copy(showDuckChatHistoryOption = false)
        whenever(mockDuckChatJSHelper.onNativeAction(NativeAction.SIDEBAR)).thenReturn(expectedEvent)

        testee.openDuckChatHistory(DuckChatHistorySource.BROWSER_MENU)

        assertCommandNotIssued<Command.LaunchDuckChatHistory>()
        testee.subscriptionEventDataFlow.test {
            val emittedEvent = awaitItem()
            assertEquals(expectedEvent.featureName, emittedEvent.featureName)
            assertEquals(expectedEvent.subscriptionName, emittedEvent.subscriptionName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDuckChatSidebarButtonPressedAndNativeSidebarEnabledThenHistoryLaunched() = runTest {
        whenever(mockDuckAiFeatureState.nativeDuckAiSidebar).thenReturn(MutableStateFlow(true))
        testee.browserViewState.value = browserViewState().copy(showDuckChatHistoryOption = true)

        testee.onDuckChatSidebarButtonPressed()

        assertCommandIssued<Command.LaunchDuckChatHistory> { assertEquals(DuckChatHistorySource.SIDEBAR, source) }
        verify(mockDuckChatJSHelper, never()).onNativeAction(NativeAction.SIDEBAR)
    }

    @Test
    fun whenDuckChatSidebarButtonPressedAndNativeSidebarDisabledThenLegacySidebarEventEmitted() = runTest {
        val expectedEvent = SubscriptionEventData(
            featureName = "event1",
            subscriptionName = "subscription1",
            params = JSONObject(),
        )
        whenever(mockDuckAiFeatureState.nativeDuckAiSidebar).thenReturn(MutableStateFlow(false))
        whenever(mockDuckChatJSHelper.onNativeAction(NativeAction.SIDEBAR)).thenReturn(expectedEvent)

        testee.onDuckChatSidebarButtonPressed()

        assertCommandNotIssued<Command.LaunchDuckChatHistory>()
        testee.subscriptionEventDataFlow.test {
            val emittedEvent = awaitItem()
            assertEquals(expectedEvent.featureName, emittedEvent.featureName)
            assertEquals(expectedEvent.subscriptionName, emittedEvent.subscriptionName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOpenDuckChatSidebarThenSidebarSubscriptionEventEmitted() = runTest {
        val expectedEvent = SubscriptionEventData(
            featureName = "event1",
            subscriptionName = "subscription1",
            params = JSONObject(),
        )
        whenever(mockDuckChatJSHelper.onNativeAction(NativeAction.SIDEBAR)).thenReturn(expectedEvent)

        testee.openDuckChatSidebar()

        testee.subscriptionEventDataFlow.test {
            val emittedEvent = awaitItem()
            assertEquals(expectedEvent.featureName, emittedEvent.featureName)
            assertEquals(expectedEvent.subscriptionName, emittedEvent.subscriptionName)
            assertEquals(expectedEvent.params.toString(), emittedEvent.params.toString())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenDuckChatNativeSettingsRequested() = runTest {
        val expectedEvent = SubscriptionEventData(
            featureName = "event1",
            subscriptionName = "subscription1",
            params = JSONObject(),
        )
        whenever(mockDuckChatJSHelper.onNativeAction(NativeAction.DUCK_AI_SETTINGS)).thenReturn(expectedEvent)

        testee.openDuckChatSettings(ViewMode.DuckAI)

        testee.subscriptionEventDataFlow.test {
            val emittedEvent = awaitItem()
            assertEquals(expectedEvent.featureName, emittedEvent.featureName)
            assertEquals(expectedEvent.subscriptionName, emittedEvent.subscriptionName)
            assertEquals(expectedEvent.params.toString(), emittedEvent.params.toString())
            cancelAndIgnoreRemainingEvents()
        }

        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_DUCK_AI_SETTINGS_TAPPED)
    }

    @Test
    fun whenInternalFeedbackSelectedThenFormOpenedInNewTab() {
        testee.onInternalFeedbackSelected()

        assertCommandIssued<Command.OpenInNewTab> {
            assertEquals("https://internalapps.duckduckgo.com/internal-feedback/", query)
        }
    }

    @Test
    fun whenDuckChatSettingsRequestedOutsideDuckAiThenSettingsUrlOpenedInNewTab() = runTest {
        val settingsUrl = "https://duck.ai?settings=open"
        whenever(mockDuckChat.getDuckChatSettingsUrl()).thenReturn(settingsUrl)

        testee.openDuckChatSettings(ViewMode.Browser("https://example.com"))

        assertCommandIssued<Command.OpenInNewTab> {
            assertEquals(settingsUrl, query)
        }
        verify(mockPixel).fire(DuckChatPixelName.DUCK_CHAT_DUCK_AI_SETTINGS_TAPPED)
    }

    @Test
    fun whenObserveTriggerVoiceSessionEndEmitsMatchingTabIdThenEndVoiceSessionEventDispatched() = runTest {
        val expectedEvent = SubscriptionEventData(
            featureName = "aiChat",
            subscriptionName = "endVoiceSession",
            params = JSONObject(),
        )
        whenever(mockDuckChatJSHelper.onNativeAction(NativeAction.END_VOICE_SESSION)).thenReturn(expectedEvent)

        testee.subscriptionEventDataFlow.test {
            voiceSessionEndTriggerFlow.emit("abc")

            val emittedEvent = awaitItem()
            assertEquals(expectedEvent.featureName, emittedEvent.featureName)
            assertEquals(expectedEvent.subscriptionName, emittedEvent.subscriptionName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenTabIsSetUpThenItHandlesOpenChatRequestsForItsTabId() = runTest {
        verify(mockDuckChatJSHelper).handleOpenChatRequests(eq("abc"), any(), any())
    }

    @Test
    fun whenOpenChatHelperPushesEventThenItIsSentToThisTabsPage() = runTest {
        val push = argumentCaptor<suspend (SubscriptionEventData) -> Unit>()
        verify(mockDuckChatJSHelper).handleOpenChatRequests(eq("abc"), push.capture(), any())
        val event = SubscriptionEventData(DUCK_CHAT_FEATURE_NAME, "submitOpenChatAction", JSONObject().put("chatId", "chat-1"))

        testee.subscriptionEventDataFlow.test {
            push.firstValue(event)

            assertEquals(event, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOpenChatHelperAsksToLoadUrlThenUrlLoadsInThisTab() = runTest {
        val loadUrl = argumentCaptor<(String) -> Unit>()
        verify(mockDuckChatJSHelper).handleOpenChatRequests(eq("abc"), any(), loadUrl.capture())

        loadUrl.firstValue("https://duck.ai/?chatID=chat-1")

        assertCommandIssued<Navigate> { assertEquals("https://duck.ai/?chatID=chat-1", url) }
    }

    @Test
    fun whenObserveTriggerVoiceSessionEndEmitsDifferentTabIdThenNoEventDispatched() = runTest {
        testee.subscriptionEventDataFlow.test {
            voiceSessionEndTriggerFlow.emit("some-other-tab")

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        verify(mockDuckChatJSHelper, never()).onNativeAction(NativeAction.END_VOICE_SESSION)
    }

    @Test
    fun whenNonDuckAiPageFinishedThenDisabledDuckAiModeCommandSent() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)

        givenCurrentSite("https://example.com/search?q=test")
        val nonDdgUrl = "https://example.com/search?q=test"
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, nonDdgUrl)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val commands = commandCaptor.allValues
        assertFalse(commands.any { it is Command.EnableDuckAIFullScreen })
        assertTrue(commands.any { it is Command.DuckAIFullScreenDisabled })
    }

    @Test
    fun whenDuckAiPageFinishedThenEnableDuckAiModeCommandSent() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        givenCurrentSite("https://duckduckgo.com/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5")
        val nonDdgUrl = "https://duckduckgo.com/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5"
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, nonDdgUrl)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val commands = commandCaptor.allValues
        assertFalse(commands.any { it is Command.DuckAIFullScreenDisabled })
        assertTrue(commands.any { it is Command.EnableDuckAIFullScreen })
    }

    @Test
    fun whenDuckAiPageFinishedOnTheActiveTabThenFullTabVisibleReported() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        // givenCurrentSite reloads the ViewModel for tabId "TAB_ID"; matching it here is what makes
        // isActiveTab() true.
        val url = "https://duckduckgo.com/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5&chatID=chat-a"
        givenCurrentSite(url)
        selectedTabLiveData.value = TabEntity(tabId = "TAB_ID", url = url)
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, url)

        verify(mockDuckAiSessionCallback).onDuckAiPageVisible("TAB_ID", url)
    }

    @Test
    fun whenDuckAiPageFinishedOnABackgroundTabThenFullTabVisibleNotReported() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        givenCurrentSite("https://duckduckgo.com/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5")
        // A different tab is selected: this ViewModel's tab ("TAB_ID") is not the one on screen.
        selectedTabLiveData.value = TabEntity(tabId = "some-other-tab", url = "https://example.com")
        val webViewNavState = WebViewNavigationState(mockStack, 100)

        testee.pageFinished(mockWebView, webViewNavState, "https://duckduckgo.com/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5")

        verify(mockDuckAiSessionCallback, never()).onDuckAiPageVisible(any(), any())
    }

    @Test
    fun whenNewPageWithDuckAIUrlThenEnableDuckAiModeCommandSent() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        testee.browserViewState.value = browserViewState().copy(browserShowing = true)

        testee.navigationStateChanged(
            buildWebNavigation(
                currentUrl = "https://duckduckgo.com/?q=DuckDuckGo+AI+Chat&ia=chat&duckai=5",
                originalUrl = "https://www.example.com",
            ),
        )

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val commands = commandCaptor.allValues
        assertFalse(commands.any { it is Command.DuckAIFullScreenDisabled })
        assertTrue(commands.any { it is Command.EnableDuckAIFullScreen })
    }

    @Test
    fun whenNewPageWithNonDuckAIUrlThenDisableDuckAiModeCommandSent() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
        testee.browserViewState.value = browserViewState().copy(browserShowing = true)

        testee.navigationStateChanged(
            buildWebNavigation(
                currentUrl = "https://test.com",
                originalUrl = "https://www.example.com",
            ),
        )

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())

        val commands = commandCaptor.allValues
        assertTrue(commands.any { it is Command.DuckAIFullScreenDisabled })
        assertFalse(commands.any { it is Command.EnableDuckAIFullScreen })
    }

    @Test
    fun whenSendKeyboardFocusedPixelThenFireBothKeyboardUsagePixels() = runTest {
        testee.sendKeyboardFocusedPixel()

        verify(mockPixel).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_KEYBOARD_USAGE)
        verify(mockPixel).fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_KEYBOARD_USAGE_DAILY, type = Daily())
    }

    @Test
    fun whenNavigatingToSameOriginThenBlobProxyIsRetained() = runTest {
        val originUrl = "https://example.com"
        val blobUrl = "blob:https://example.com/some-blob-id"
        val mockReplyProxy: JavaScriptReplyProxy = mock()

        testee.saveReplyProxyForBlobDownload(originUrl, mockReplyProxy)

        // Navigate to the same origin (proxy should be retained)
        loadUrl("https://example.com/another-page")

        testee.requestFileDownload(
            webView = mockWebView,
            url = blobUrl,
            contentDisposition = null,
            mimeType = "application/octet-stream",
            requestUserConfirmation = true,
            isBlobDownloadWebViewFeatureEnabled = true,
        )

        verify(mockWebViewCompatWrapper).postMessage(eq(mockWebView), eq(mockReplyProxy), eq(blobUrl))
    }

    @Test
    fun whenNavigatingToDifferentOriginThenBlobProxyIsRemoved() = runTest {
        val originUrl = "https://example.com"
        val blobUrl = "blob:https://example.com/some-blob-id"
        val mockReplyProxy: JavaScriptReplyProxy = mock()

        testee.saveReplyProxyForBlobDownload(originUrl, mockReplyProxy)

        // Navigate to a different origin (proxy should be removed)
        loadUrl("https://different-site.com/page")

        testee.requestFileDownload(
            webView = mockWebView,
            url = blobUrl,
            contentDisposition = null,
            mimeType = "application/octet-stream",
            requestUserConfirmation = true,
            isBlobDownloadWebViewFeatureEnabled = true,
        )

        verify(mockWebViewCompatWrapper, never()).postMessage(any(), any(), any())
    }

    @Test
    fun whenSavingMultipleProxiesForSameOriginThenAllAreRetainedOnSameOriginNavigation() = runTest {
        val originUrl = "https://example.com"
        val locationHref1 = "https://example.com/frame1"
        val locationHref2 = "https://example.com/frame2"
        val blobUrl = "blob:https://example.com/some-blob-id"
        val mockReplyProxy1: JavaScriptReplyProxy = mock()
        val mockReplyProxy2: JavaScriptReplyProxy = mock()

        testee.saveReplyProxyForBlobDownload(originUrl, mockReplyProxy1, locationHref1)
        testee.saveReplyProxyForBlobDownload(originUrl, mockReplyProxy2, locationHref2)

        // Navigate to the same origin (all proxies should be retained)
        loadUrl("https://example.com/another-page")

        testee.requestFileDownload(
            webView = mockWebView,
            url = blobUrl,
            contentDisposition = null,
            mimeType = "application/octet-stream",
            requestUserConfirmation = true,
            isBlobDownloadWebViewFeatureEnabled = true,
        )

        verify(mockWebViewCompatWrapper).postMessage(eq(mockWebView), eq(mockReplyProxy1), eq(blobUrl))
        verify(mockWebViewCompatWrapper).postMessage(eq(mockWebView), eq(mockReplyProxy2), eq(blobUrl))
    }

    @Test
    fun whenSavingProxiesForDifferentOriginsThenOnlyMatchingOriginIsRetained() = runTest {
        val originUrl1 = "https://example.com"
        val originUrl2 = "https://other-site.com"
        val blobUrl = "blob:https://example.com/some-blob-id"
        val mockReplyProxy1: JavaScriptReplyProxy = mock()
        val mockReplyProxy2: JavaScriptReplyProxy = mock()

        testee.saveReplyProxyForBlobDownload(originUrl1, mockReplyProxy1)
        testee.saveReplyProxyForBlobDownload(originUrl2, mockReplyProxy2)

        // Navigate to first origin (only first proxy should be retained)
        loadUrl("https://example.com/page")

        testee.requestFileDownload(
            webView = mockWebView,
            url = blobUrl,
            contentDisposition = null,
            mimeType = "application/octet-stream",
            requestUserConfirmation = true,
            isBlobDownloadWebViewFeatureEnabled = true,
        )

        verify(mockWebViewCompatWrapper).postMessage(eq(mockWebView), eq(mockReplyProxy1), eq(blobUrl))
        verify(mockWebViewCompatWrapper, never()).postMessage(eq(mockWebView), eq(mockReplyProxy2), eq(blobUrl))
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedAndContextualModeEnabledAndNotNTPThenCommandSent() = runTest {
        mockDuckAiContextualModeFlow.emit(true)

        testee.onDuckChatOmnibarButtonClicked(query = "example", isNtp = false)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        assertTrue(commandCaptor.lastValue is Command.ShowDuckAIContextualMode)
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedAndContextualModeEnabledAndNTPThenContextualNotCalled() = runTest {
        val duckAIUrl = "https://duckduckgo.com/?q=test"

        mockDuckAiContextualModeFlow.emit(true)

        whenever(mockDuckChat.getDuckChatUrl(any(), any(), any())).thenReturn(duckAIUrl)
        whenever(mockOmnibarConverter.convertQueryToUrl(duckAIUrl, null)).thenReturn(duckAIUrl)

        testee.onDuckChatOmnibarButtonClicked(query = "example", isNtp = true)

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val command = commandCaptor.lastValue as Navigate
        assertEquals(duckAIUrl, command.url)

        verify(mockDuckChat, never()).openDuckChat(any())
    }

    @Test
    fun whenCollectPageContextHasPdfMetadataThenEmitMetadataWithoutCollectingWebPage() = runTest {
        val metadata = DuckAiPdfMetadata("document.pdf", "https://example.com/document.pdf", DuckAiPdfMetadata.Availability.AVAILABLE)
        whenever(pdfPageContextResolver.getMetadata(any())).thenReturn(metadata)

        testee.collectPageContext()

        assertCommandIssued<Command.PdfPageContextReceived> {
            assertEquals(metadata, this.metadata)
        }
        verify(mockPageContextJSHelper, never()).collectPageContext(any(), any(), anyOrNull(), any())
    }

    @Test
    fun whenCollectPageContextHasNoPdfMetadataThenCollectWebPage() = runTest {
        whenever(pdfPageContextResolver.getMetadata(any())).thenReturn(null)
        whenever(mockPageContextJSHelper.collectPageContext(any(), any(), anyOrNull(), any())).thenReturn(
            SubscriptionEventData(PAGE_CONTEXT_FEATURE_NAME, "collect", JSONObject()),
        )

        testee.collectPageContext()

        verify(mockPageContextJSHelper).collectPageContext(any(), any(), anyOrNull(), any())
        assertCommandNotIssued<Command.PageContextReceived>()
    }

    @Test
    fun whenCollectPageContextThenPageContextSubscriptionEventSent() = runTest {
        val expectedEvent = SubscriptionEventData(
            featureName = PAGE_CONTEXT_FEATURE_NAME,
            subscriptionName = "collect",
            params = JSONObject(),
        )
        whenever(mockPageContextJSHelper.collectPageContext(any(), any(), anyOrNull(), any())).thenReturn(expectedEvent)

        testee.collectPageContext()

        testee.subscriptionEventDataFlow.test {
            val emittedEvent = awaitItem()
            assertEquals(PAGE_CONTEXT_FEATURE_NAME, emittedEvent.featureName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenPromoRecordChangedEventEmittedWhileOnDuckAiThenEventSent() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        givenCurrentSite("https://duck.ai/chat")
        val event = SubscriptionEventData(DUCK_CHAT_FEATURE_NAME, "submitAIChatBonusRecord", JSONObject())

        testee.subscriptionEventDataFlow.test {
            promoRecordChangedEventsFlow.emit(event)

            assertEquals(event, awaitItem())
        }
    }

    @Test
    fun whenPromoRecordChangedEventEmittedWhileNotOnDuckAiThenNoEventSent() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
        givenCurrentSite("https://example.com")

        testee.subscriptionEventDataFlow.test {
            promoRecordChangedEventsFlow.emit(SubscriptionEventData(DUCK_CHAT_FEATURE_NAME, "submitAIChatBonusRecord", JSONObject()))

            expectNoEvents()
        }
    }

    @Test
    fun whenOnDuckChatOmnibarButtonClickedWithContextualModeThenNoPageContextSubscriptionEventSent() = runTest {
        mockDuckAiContextualModeFlow.emit(true)

        testee.subscriptionEventDataFlow.test {
            testee.onDuckChatOmnibarButtonClicked(query = "example", isNtp = false)

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSubscriptionChangesWhileOnDuckAiThenAuthUpdateEventSent() = runTest {
        val duckAiUrl = "https://duck.ai/chat"
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        loadUrl(duckAiUrl, title = "Duck.ai")

        testee.subscriptionEventDataFlow.test {
            subscriptionStatusFlow.emit(SubscriptionStatus.AUTO_RENEWABLE)

            val event = awaitItem()
            assertEquals(SUBSCRIPTIONS_FEATURE_NAME, event.featureName)
            assertEquals("authUpdate", event.subscriptionName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSubscriptionChangesWhileNotOnDuckAiThenNoAuthUpdateEventSent() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(false)
        loadUrl(exampleUrl, title = "Example")

        testee.subscriptionEventDataFlow.test {
            subscriptionStatusFlow.emit(SubscriptionStatus.AUTO_RENEWABLE)

            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenOnViewVisibleWithPendingAuthUpdateOnDuckAiThenAuthUpdateEventSent() = runTest {
        val duckAiUrl = "https://duck.ai/chat"
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        loadUrl(duckAiUrl, title = "Duck.ai")

        // Trigger subscription change to set pending flag
        subscriptionStatusFlow.emit(SubscriptionStatus.AUTO_RENEWABLE)

        testee.subscriptionEventDataFlow.test {
            // Simulate returning to the view (e.g., after purchase flow)
            testee.onViewVisible()

            val event = awaitItem()
            assertEquals(SUBSCRIPTIONS_FEATURE_NAME, event.featureName)
            assertEquals("authUpdate", event.subscriptionName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenSubscriptionStatusSameButAccessTokenChangesOnDuckAiThenAuthUpdateEventSent() = runTest {
        val duckAiUrl = "https://duck.ai/chat"
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)
        loadUrl(duckAiUrl, title = "Duck.ai")

        whenever(subscriptions.getAccessToken()).thenReturn("token_plus")
        testee.subscriptionEventDataFlow.test {
            subscriptionStatusFlow.emit(SubscriptionStatus.AUTO_RENEWABLE)
            val firstEvent = awaitItem()
            assertEquals("authUpdate", firstEvent.subscriptionName)

            whenever(subscriptions.getAccessToken()).thenReturn("token_pro")
            subscriptionStatusFlow.emit(SubscriptionStatus.AUTO_RENEWABLE)
            val secondEvent = awaitItem()
            assertEquals("authUpdate", secondEvent.subscriptionName)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun whenLoadDataWithInitialUrlThenPreviousUrlIsSetToSkipFirstTrackerAnimation() {
        givenDisableTrackerAnimationOnRestartFeature(true)
        val initialUrl = "https://example.com"
        testee.loadData(tabId = "test-tab", initialUrl = initialUrl, skipHome = false, isExternal = false)

        assertEquals(initialUrl, testee.previousUrl)
    }

    @Test
    fun whenLoadDataWithNullInitialUrlThenPreviousUrlRemainsNull() {
        testee.loadData(tabId = "test-tab", initialUrl = null, skipHome = false, isExternal = false)

        assertNull(testee.previousUrl)
    }

    @Test
    fun whenLoadDataWithInitialUrlAndIsExternalTrueThenPreviousUrlIsNotSet() {
        val initialUrl = "https://example.com"
        testee.loadData(tabId = "test-tab", initialUrl = initialUrl, skipHome = false, isExternal = true)

        assertNull(testee.previousUrl)
    }

    @Test
    fun whenLoadDataWithFeatureFlagDisabledThenPreviousUrlIsNotSet() {
        givenDisableTrackerAnimationOnRestartFeature(false)
        val initialUrl = "https://example.com"
        testee.loadData(tabId = "test-tab", initialUrl = initialUrl, skipHome = false, isExternal = false)

        assertNull(testee.previousUrl)
    }

    @Test
    fun whenLoadDataWithFeatureFlagEnabledAndNotExternalThenPreviousUrlIsSet() {
        givenDisableTrackerAnimationOnRestartFeature(true)
        val initialUrl = "https://example.com"
        testee.loadData(tabId = "test-tab", initialUrl = initialUrl, skipHome = false, isExternal = false)

        assertEquals(initialUrl, testee.previousUrl)
    }

    @Test
    fun whenLoadDataWithFeatureFlagEnabledButIsExternalThenPreviousUrlIsNotSet() {
        givenDisableTrackerAnimationOnRestartFeature(true)
        val initialUrl = "https://example.com"
        testee.loadData(tabId = "test-tab", initialUrl = initialUrl, skipHome = false, isExternal = true)

        assertNull(testee.previousUrl)
    }

    @Test
    fun whenOnSiteVisitedThenDomainRecorded() = runTest {
        testee.onSiteVisited("https://sub.example.com/path", null)

        verify(mockTabVisitedSitesRepository).recordVisitedSite("abc", "example.com")
    }

    @Test
    fun whenOnSiteVisitedWithNoHostThenNothingRecorded() = runTest {
        testee.onSiteVisited("about:blank", null)

        verify(mockTabVisitedSitesRepository, never()).recordVisitedSite(any(), any())
    }

    @Test
    fun whenOnSiteVisitedInRegularModeThenSavedToHistory() = runTest {
        browserMode = BrowserMode.REGULAR
        resetChannels()
        initialiseViewModel()

        testee.onSiteVisited("https://sub.example.com/path", null)

        verify(mockNavigationHistory).saveToHistory("https://sub.example.com/path", null, "abc")
    }

    @Test
    fun whenOnSiteVisitedInFireModeThenNotSavedToHistory() = runTest {
        browserMode = BrowserMode.FIRE
        resetChannels()
        initialiseViewModel()

        testee.onSiteVisited("https://sub.example.com/path", null)

        verify(mockNavigationHistory, never()).saveToHistory(any(), anyOrNull(), any())
    }

    @Test
    fun whenOnSiteVisitedInFireModeThenVisitedSiteStillRecordedForBurnScope() = runTest {
        browserMode = BrowserMode.FIRE
        resetChannels()
        initialiseViewModel()

        testee.onSiteVisited("https://sub.example.com/path", null)

        verify(mockTabVisitedSitesRepository).recordVisitedSite("abc", "example.com")
    }

    @Test
    fun whenProgressExceedsFixedProgressFirstTimeThenManagerOnProgressChangedCalled() {
        val testUrl = "https://example.com"
        val mockWebHistoryItem: WebHistoryItem = mock()
        whenever(mockWebHistoryItem.url).thenReturn(testUrl)
        whenever(mockStack.currentItem).thenReturn(mockWebHistoryItem)
        setBrowserShowing(true)
        loadUrl(testUrl)
        testee.onMainFrameLoadStarted(11L)

        testee.progressChanged(60, WebViewNavigationState(mockStack, 60))

        val tabIdCaptor = argumentCaptor<String>()
        val navigationIdCaptor = argumentCaptor<Long>()

        verify(mockPageLoadWideEvent).onProgressChanged(
            tabIdCaptor.capture(),
            navigationIdCaptor.capture(),
        )

        assertNotNull(tabIdCaptor.firstValue)
        assertEquals(11L, navigationIdCaptor.firstValue)
    }

    @Test
    fun whenProgressExceedsFixedProgressBeforeAPageLoadStartedThenManagerNotCalled() {
        val testUrl = "https://example.com"
        val mockWebHistoryItem: WebHistoryItem = mock()
        whenever(mockWebHistoryItem.url).thenReturn(testUrl)
        whenever(mockStack.currentItem).thenReturn(mockWebHistoryItem)
        setBrowserShowing(true)
        loadUrl(testUrl)

        testee.progressChanged(60, WebViewNavigationState(mockStack, 60))

        verify(mockPageLoadWideEvent, never()).onProgressChanged(any(), any())
    }

    @Test
    fun whenProgressExceedsFixedProgressAgainThenManagerNotCalledAgain() {
        val testUrl = "https://example.com"
        val mockWebHistoryItem: WebHistoryItem = mock()
        whenever(mockWebHistoryItem.url).thenReturn(testUrl)
        whenever(mockStack.currentItem).thenReturn(mockWebHistoryItem)
        setBrowserShowing(true)
        loadUrl(testUrl)
        testee.onMainFrameLoadStarted(11L)

        // First time - should trigger call
        testee.progressChanged(60, WebViewNavigationState(mockStack, 60))

        // Reset mock to verify second call doesn't happen
        reset(mockPageLoadWideEvent)

        // Second time - should NOT trigger call
        testee.progressChanged(75, WebViewNavigationState(mockStack, 75))

        verify(mockPageLoadWideEvent, never()).onProgressChanged(any(), any())
    }

    @Test
    fun whenProgressBelowFixedProgressThenManagerNotCalled() {
        val testUrl = "https://example.com"
        val mockWebHistoryItem: WebHistoryItem = mock()
        whenever(mockWebHistoryItem.url).thenReturn(testUrl)
        whenever(mockStack.currentItem).thenReturn(mockWebHistoryItem)
        setBrowserShowing(true)
        loadUrl(testUrl)
        testee.onMainFrameLoadStarted(11L)

        // Progress below FIXED_PROGRESS (50) - should NOT call manager
        testee.progressChanged(30, WebViewNavigationState(mockStack, 30))

        verify(mockPageLoadWideEvent, never()).onProgressChanged(any(), any())
    }

    @Test
    fun whenNewPageLoadedThenProgressTrackerResetsAndCallsManagerAgain() {
        val firstUrl = "https://example.com"
        val secondUrl = "https://another.com"
        val mockWebHistoryItem1: WebHistoryItem = mock()
        val mockWebHistoryItem2: WebHistoryItem = mock()
        whenever(mockWebHistoryItem1.url).thenReturn(firstUrl)
        whenever(mockWebHistoryItem2.url).thenReturn(secondUrl)
        setBrowserShowing(true)

        // First page load
        whenever(mockStack.currentItem).thenReturn(mockWebHistoryItem1)
        loadUrl(firstUrl)
        testee.onMainFrameLoadStarted(11L)
        testee.progressChanged(60, WebViewNavigationState(mockStack, 60))
        verify(mockPageLoadWideEvent).onProgressChanged(any(), eq(11L))

        // New page load
        whenever(mockStack.currentItem).thenReturn(mockWebHistoryItem2)
        loadUrl(secondUrl)
        testee.onMainFrameLoadStarted(12L)
        testee.progressChanged(70, WebViewNavigationState(mockStack, 70))

        // Verify the second load is reported against its own navigation, not the one before it
        verify(mockPageLoadWideEvent).onProgressChanged(any(), eq(12L))
    }

    @Test
    fun whenProgressExceedsFixedProgressAfterSameHostRedirectThenReportedAgainstTheNewLoad() {
        val firstUrl = "https://example.com/first"
        val redirectedUrl = "https://example.com/second"
        val mockWebHistoryItem: WebHistoryItem = mock()
        whenever(mockWebHistoryItem.url).thenReturn(firstUrl)
        whenever(mockStack.currentItem).thenReturn(mockWebHistoryItem)
        setBrowserShowing(true)
        loadUrl(firstUrl)

        testee.onMainFrameLoadStarted(11L)
        testee.progressChanged(60, WebViewNavigationState(mockStack, 60))
        verify(mockPageLoadWideEvent).onProgressChanged(any(), eq(11L))

        // A redirect within the same host compares as UrlUpdated rather than NewPage, so nothing url-driven runs
        // between the two loads: the page start is the only signal that a new flow is being measured.
        whenever(mockWebHistoryItem.url).thenReturn(redirectedUrl)
        testee.onMainFrameLoadStarted(12L)
        testee.progressChanged(70, WebViewNavigationState(mockStack, 70))

        verify(mockPageLoadWideEvent).onProgressChanged(any(), eq(12L))
    }

    @Test
    fun whenProgressReachesExactlyFixedProgressThenManagerNotCalled() {
        val testUrl = "https://example.com"
        val mockWebHistoryItem: WebHistoryItem = mock()
        whenever(mockWebHistoryItem.url).thenReturn(testUrl)
        whenever(mockStack.currentItem).thenReturn(mockWebHistoryItem)
        setBrowserShowing(true)
        loadUrl(testUrl)
        testee.onMainFrameLoadStarted(11L)

        testee.progressChanged(50, WebViewNavigationState(mockStack, 50))

        // Manager is NOT called at exactly FIXED_PROGRESS (50) - only when progress > 50
        verify(mockPageLoadWideEvent, never()).onProgressChanged(any(), any())
    }

    @Test
    fun whenRestoredPdfCacheExistsAndDuckAiPdfContextDisabledThenCachedDocumentCanBeShown() = runTest {
        val uri = Uri.parse("file:///cache/restored.pdf")
        val url = "https://example.com/restored.pdf"
        whenever(pdfPageContextProvider.getMetadata(any())).thenReturn(
            PdfPageContext("restored.pdf", url, PdfPageContext.Status.AVAILABLE, mock()),
        )

        assertTrue(testee.restorePdfPageContext(uri, "restored.pdf", url))

        assertEquals(uri, browserViewState().currentPdfCachedUri)
        verify(pdfPageContextRegistry).show(any(), eq(uri), eq("restored.pdf"), eq(url))
        verify(mockInlinePdfHandler, never()).downloadToCache(any(), any(), any(), any())
    }

    @Test
    fun whenRestoredPdfCacheIsOversizedThenItRemainsViewableWithoutDownloadingAgain() = runTest {
        val uri = Uri.parse("file:///cache/large.pdf")
        val url = "https://example.com/large.pdf"
        whenever(pdfPageContextProvider.getMetadata(any())).thenReturn(
            PdfPageContext("large.pdf", url, PdfPageContext.Status.TOO_LARGE, mock()),
        )

        assertTrue(testee.restorePdfPageContext(uri, "large.pdf", url))

        assertEquals(uri, browserViewState().currentPdfCachedUri)
        verify(mockInlinePdfHandler, never()).downloadToCache(any(), any(), any(), any())
    }

    @Test
    fun whenRestoredPdfCacheIsMissingThenOnlyDownloadedReplacementIsShown() = runTest {
        val missingUri = Uri.parse("file:///cache/missing.pdf")
        val replacementUri = Uri.parse("file:///cache/replacement.pdf")
        val url = "https://example.com/restored.pdf"
        whenever(pdfPageContextProvider.getMetadata(any())).thenReturn(
            PdfPageContext("restored.pdf", url, PdfPageContext.Status.UNAVAILABLE, mock()),
        )
        whenever(mockInlinePdfHandler.downloadToCache(url, forceRefresh = true, browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Success(replacementUri))
        clearInvocations(mockCommandObserver)

        assertFalse(testee.restorePdfPageContext(missingUri, "restored.pdf", url))

        verify(mockInlinePdfHandler).downloadToCache(url, forceRefresh = true, browserMode = BrowserMode.REGULAR, isDesktop = false)
        assertCommandIssued<Command.ShowPdfInTab> {
            assertEquals(replacementUri, cachedFileUri)
        }
        assertEquals(replacementUri, browserViewState().currentPdfCachedUri)
    }

    @Test
    fun whenRestoredPdfCannotBeDownloadedThenMissingFileIsNotShownOrUnregistered() = runTest {
        val missingUri = Uri.parse("file:///cache/missing.pdf")
        val url = "https://example.com/restored.pdf"
        whenever(pdfPageContextProvider.getMetadata(any())).thenReturn(
            PdfPageContext("restored.pdf", url, PdfPageContext.Status.UNAVAILABLE, mock()),
        )
        whenever(mockInlinePdfHandler.downloadToCache(url, forceRefresh = true, browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Failure(PdfErrorType.IO_ERROR))
        clearInvocations(mockCommandObserver, pdfPageContextRegistry)

        assertFalse(testee.restorePdfPageContext(missingUri, "restored.pdf", url))

        assertCommandNotIssued<Command.ShowPdfInTab>()
        assertNull(browserViewState().currentPdfCachedUri)
        verify(pdfPageContextRegistry, never()).hide(any())
    }

    @Test
    fun whenRestoredPdfBecomesStaleThenOldDocumentIsNotShownOrDownloaded() = runTest {
        val uri = Uri.parse("file:///cache/stale.pdf")
        val url = "https://example.com/stale.pdf"
        whenever(pdfPageContextProvider.getMetadata(any())).thenReturn(
            PdfPageContext("stale.pdf", url, PdfPageContext.Status.STALE, mock()),
        )
        clearInvocations(mockCommandObserver)

        assertFalse(testee.restorePdfPageContext(uri, "stale.pdf", url))

        assertCommandNotIssued<Command.ShowPdfInTab>()
        verify(mockInlinePdfHandler, never()).downloadToCache(any(), any(), any(), any())
    }

    @Test
    fun whenRestoredLocalPdfCacheIsMissingThenNoNetworkDownloadIsAttempted() = runTest {
        val uri = Uri.parse("file:///cache/missing.pdf")
        val url = "content://documents/local.pdf"
        whenever(pdfPageContextProvider.getMetadata(any())).thenReturn(
            PdfPageContext("local.pdf", url, PdfPageContext.Status.UNAVAILABLE, mock()),
        )
        clearInvocations(mockCommandObserver)

        assertFalse(testee.restorePdfPageContext(uri, "local.pdf", url))

        assertCommandNotIssued<Command.ShowPdfInTab>()
        verify(mockInlinePdfHandler, never()).downloadToCache(any(), any(), any(), any())
        verify(pdfPageContextRegistry, never()).hide(any())
    }

    // region PDF viewer tests

    @Test
    fun whenShouldNotRenderPdfInlineThenDownloadFile() {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.NotApplicable)
        val webView: WebView = mock()
        testee.requestFileDownload(webView, "https://example.com/doc.pdf", null, "application/pdf", true, false)
        assertCommandIssued<Command.RequestFileDownload>()
    }

    @Test
    fun whenPdfEnabledAndApi31ThenDownloadToCacheAndEmitShowPdfCommand() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val testUri = Uri.parse("file:///cache/test.pdf")
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(testUri))
        val webView: WebView = mock()

        testee.requestFileDownload(webView, "https://example.com/doc.pdf", null, "application/pdf", true, false)

        assertCommandIssued<Command.ShowPdfInTab> {
            assertEquals("https://example.com/doc.pdf", this.url)
            assertEquals(testUri, this.cachedFileUri)
        }
    }

    @Test
    fun whenPdfDownloadToCacheFailsThenFallbackToStandardDownload() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Failure(PdfErrorType.UNKNOWN))
        val webView: WebView = mock()

        testee.requestFileDownload(webView, "https://example.com/doc.pdf", null, "application/pdf", true, false)

        assertCommandIssued<Command.RequestFileDownload>()
    }

    @Test
    fun whenPdfInlineThenExpandOmnibarCommandIsEmitted() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val testUri = Uri.parse("file:///cache/test.pdf")
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(testUri))
        val webView: WebView = mock()

        testee.requestFileDownload(webView, "https://example.com/doc.pdf", null, "application/pdf", true, false)

        assertCommandIssued<Command.ExpandOmnibar>()
    }

    @Test
    fun whenPdfDownloadStartsThenLoadingStateShowsProgress() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val testUri = Uri.parse("file:///cache/test.pdf")
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(testUri))
        val webView: WebView = mock()

        testee.requestFileDownload(webView, "https://example.com/doc.pdf", null, "application/pdf", true, false)

        assertFalse(loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenPdfDownloadFailsThenLoadingStateIsReset() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Failure(PdfErrorType.UNKNOWN))
        val webView: WebView = mock()

        testee.requestFileDownload(webView, "https://example.com/doc.pdf", null, "application/pdf", true, false)

        assertFalse(loadingViewState().isLoading)
        assertEquals(100, loadingViewState().progress)
    }

    @Test
    fun whenShouldNotRenderPdfInlineThenExpandOmnibarNotEmitted() {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.NotApplicable)
        val webView: WebView = mock()
        testee.requestFileDownload(webView, "https://example.com/doc.pdf", null, "application/pdf", true, false)
        assertCommandNotIssued<Command.ExpandOmnibar>()
    }

    @Test
    fun whenBlobUrlThenPdfHandlerNotCalled() {
        val webView: WebView = mock()
        testee.requestFileDownload(webView, "blob:https://example.com/abc", null, "application/pdf", true, false)
        verify(mockInlinePdfHandler, never()).classifyPdfRequest(any(), anyOrNull(), any())
    }

    @Test
    fun whenPdfWithContentDispositionInlineThenShowPdf() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val testUri = Uri.parse("file:///cache/test.pdf")
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(testUri))
        val webView: WebView = mock()

        testee.requestFileDownload(webView, "https://example.com/doc.pdf", "inline", "application/pdf", true, false)

        assertCommandIssued<Command.ShowPdfInTab>()
    }

    @Test
    fun whenPdfNotInlineThenFallbackToDownloadWhenContentDispositionIsAttachment() {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.NotApplicable)
        val webView: WebView = mock()

        testee.requestFileDownload(webView, "https://example.com/doc.pdf", "attachment", "application/pdf", true, false)

        assertCommandIssued<Command.RequestFileDownload>()
        assertCommandNotIssued<Command.ExpandOmnibar>()
    }

    @Test
    fun whenPdfDownloadInProgressAndUserNavigatesAwayThenShowPdfNotEmitted() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        // Return COROUTINE_SUSPENDED to simulate a long-running download that never completes
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenAnswer {
            COROUTINE_SUSPENDED
        }
        val webView: WebView = mock()

        testee.requestFileDownload(webView, "https://example.com/doc.pdf", null, "application/pdf", true, false)

        // Simulate user navigating away before download completes
        setBrowserShowing(true)
        testee.navigationStateChanged(buildWebNavigation(currentUrl = "https://other.com"))

        advanceUntilIdle()

        assertCommandNotIssued<Command.ShowPdfInTab>()
    }

    @Test
    fun whenSecondPdfRequestedDuringFirstThenSecondShows() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val urlA = "https://example.com/a.pdf"
        val urlB = "https://example.com/b.pdf"
        val uriB = Uri.parse("file:///cache/b.pdf")

        // First download hangs forever; second resolves immediately. ConflatedJob should
        // ensure only the second one's command is emitted.
        whenever(mockInlinePdfHandler.downloadToCache(urlA, browserMode = BrowserMode.REGULAR, isDesktop = false)).thenAnswer {
            COROUTINE_SUSPENDED
        }
        whenever(
            mockInlinePdfHandler.downloadToCache(urlB, browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(uriB))
        val webView: WebView = mock()

        testee.requestFileDownload(webView, urlA, null, "application/pdf", true, false)
        testee.requestFileDownload(webView, urlB, null, "application/pdf", true, false)
        advanceUntilIdle()

        assertCommandIssued<Command.ShowPdfInTab> {
            assertEquals(urlB, this.url)
            assertEquals(uriB, this.cachedFileUri)
        }
    }

    @Test
    fun whenPdfShownThenCurrentPdfStatePopulated() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val url = "https://example.com/doc.pdf"
        val cachedUri = Uri.parse("file:///cache/doc.pdf")
        whenever(
            mockInlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(cachedUri))
        whenever(mockInlinePdfHandler.extractFileName(url)).thenReturn("doc.pdf")
        val webView: WebView = mock()

        testee.requestFileDownload(webView, url, null, "application/pdf", true, false)

        assertEquals(cachedUri, browserViewState().currentPdfCachedUri)
        assertEquals("doc.pdf", browserViewState().currentPdfFileName)
    }

    @Test
    fun whenPdfShownAfterFreshViewModelThenPerPageMenuFlagsArePopulated() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val url = "https://example.com/doc.pdf"
        whenever(
            mockInlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(Uri.parse("file:///cache/doc.pdf")))
        whenever(mockInlinePdfHandler.extractFileName(url)).thenReturn("doc.pdf")
        testee.browserViewState.value = browserViewState().copy(
            canSaveSite = false,
            canSharePage = false,
            canFireproofSite = false,
            canFindInPage = false,
            canChangeBrowsingMode = false,
            canPrintPage = false,
            canChangePrivacyProtection = false,
            canReportSite = false,
        )

        testee.requestFileDownload(mock(), url, null, "application/pdf", true, false)

        assertTrue(browserViewState().canSaveSite)
        assertTrue(browserViewState().canSharePage)
        assertTrue(browserViewState().canFireproofSite)
        assertTrue(browserViewState().canFindInPage)
        assertTrue(browserViewState().canChangeBrowsingMode)
        assertTrue(browserViewState().canPrintPage)
        assertTrue(browserViewState().canChangePrivacyProtection)
        assertTrue(browserViewState().canReportSite)
    }

    @Test
    fun whenPdfShownThenPrivacyShieldEnabled() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val url = "https://example.com/doc.pdf"
        whenever(
            mockInlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(Uri.parse("file:///cache/doc.pdf")))
        whenever(mockInlinePdfHandler.extractFileName(url)).thenReturn("doc.pdf")
        testee.browserViewState.value = browserViewState().copy(
            showPrivacyShield = HighlightableButton.Visible(enabled = false),
        )

        testee.requestFileDownload(mock(), url, null, "application/pdf", true, false)

        assertTrue(browserViewState().showPrivacyShield.isEnabled())
    }

    @Test
    fun whenPdfDownloadCarriesCertificateThenSiteCertificateIsPopulated() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val url = "https://example.com/doc.pdf"
        val certificate: SslCertificate = mock()
        whenever(mockInlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Success(Uri.parse("file:///cache/doc.pdf"), certificate))
        whenever(mockInlinePdfHandler.extractFileName(url)).thenReturn("doc.pdf")

        testee.requestFileDownload(mock(), url, null, "application/pdf", true, false)

        assertEquals(certificate, testee.siteLiveData.value?.certificate)
    }

    @Test
    fun whenPdfDownloadHasNoCertificateThenSiteCertificateRemainsNull() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val url = "https://example.com/doc.pdf"
        whenever(mockInlinePdfHandler.downloadToCache(url, browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Success(Uri.parse("file:///cache/doc.pdf"), certificate = null))
        whenever(mockInlinePdfHandler.extractFileName(url)).thenReturn("doc.pdf")

        testee.requestFileDownload(mock(), url, null, "application/pdf", true, false)

        assertNull(testee.siteLiveData.value?.certificate)
    }

    @Test
    fun whenOnPrivacyProtectionToggledForPdfThenPrivacyShieldReflectsAllowListChange() = runTest {
        whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(false)
        loadUrl("https://www.example.com/doc.pdf")

        // Simulate the user adding the domain to the allow list (menu or dashboard toggle).
        whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(true)
        testee.onPrivacyProtectionToggledForPdf()

        assertEquals(UNPROTECTED, privacyShieldState().privacyShield)
    }

    @Test
    fun whenPdfReopenedAfterUserAllowListedThenShieldShowsUnprotected() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val pdfUrl = "https://www.example.com/doc.pdf"
        whenever(mockInlinePdfHandler.downloadToCache(pdfUrl, browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Success(Uri.parse("file:///cache/doc.pdf")))
        whenever(mockInlinePdfHandler.extractFileName(pdfUrl)).thenReturn("doc.pdf")
        // Domain is already in the user allow list (user disabled protection in a previous session).
        whenever(mockUserAllowListRepository.isDomainInUserAllowList("www.example.com")).thenReturn(true)

        // First open: PDF should land with UNPROTECTED shield.
        testee.requestFileDownload(mock(), pdfUrl, null, "application/pdf", true, false)
        assertEquals(UNPROTECTED, privacyShieldState().privacyShield)

        // User backs out of the PDF onto a different page.
        testee.onPdfHidden(currentWebViewUrl = "https://other.com/", currentWebViewTitle = "other")

        // Re-open the same PDF — site cache may evict, allow list state must still propagate.
        testee.requestFileDownload(mock(), pdfUrl, null, "application/pdf", true, false)
        assertEquals(UNPROTECTED, privacyShieldState().privacyShield)
    }

    @Test
    fun whenOnPdfHiddenThenCurrentPdfStateClears() {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )

        testee.onPdfHidden(currentWebViewUrl = null, currentWebViewTitle = null)

        assertNull(browserViewState().currentPdfCachedUri)
        assertNull(browserViewState().currentPdfFileName)
    }

    @Test
    fun whenRefreshRequestedWhilePdfShownThenForceRefreshDownloadAndEmitNewShowPdfCommand() = runTest {
        val pdfUrl = "https://example.com/doc.pdf"
        val refreshedUri = Uri.parse("file:///cache/doc-refreshed.pdf")
        loadUrl(pdfUrl)
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        whenever(
            mockInlinePdfHandler.downloadToCache(pdfUrl, forceRefresh = true, browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(refreshedUri))

        testee.onRefreshRequested(triggeredByUser = true)
        advanceUntilIdle()

        verify(mockInlinePdfHandler).downloadToCache(pdfUrl, forceRefresh = true, browserMode = BrowserMode.REGULAR, isDesktop = false)
        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val lastShowPdf = commandCaptor.allValues.filterIsInstance<Command.ShowPdfInTab>().last()
        assertEquals(pdfUrl, lastShowPdf.url)
        assertEquals(refreshedUri, lastShowPdf.cachedFileUri)
        assertEquals(refreshedUri, browserViewState().currentPdfCachedUri)
    }

    @Test
    fun whenRefreshRequestedAndNoPdfShownThenNavigationRefreshEmittedAndPdfHandlerNotCalled() = runTest {
        setBrowserShowing(true)
        loadUrl("https://example.com")

        testee.onRefreshRequested(triggeredByUser = true)
        advanceUntilIdle()

        assertCommandIssued<NavigationCommand.Refresh>()
        verify(mockInlinePdfHandler, never()).downloadToCache(any(), eq(true), any(), any())
    }

    @Test
    fun whenPdfRefreshFailsThenDownloadFailurePixelFiresAndStandardDownloadCommandEmitted() = runTest {
        val pdfUrl = "https://example.com/doc.pdf"
        val originalUri = Uri.parse("file:///cache/doc.pdf")
        loadUrl(pdfUrl)
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = originalUri,
            currentPdfFileName = "doc.pdf",
        )
        whenever(
            mockInlinePdfHandler.downloadToCache(pdfUrl, forceRefresh = true, browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Failure(PdfErrorType.IO_ERROR))

        testee.onRefreshRequested(triggeredByUser = true)
        advanceUntilIdle()

        verify(mockPixel).fire(PdfPixelName.PDF_DOWNLOAD_FAILURE, parameters = mapOf("error_type" to "io_error"))
        assertEquals(originalUri, browserViewState().currentPdfCachedUri)
        assertCommandIssued<Command.RequestFileDownload> {
            assertEquals(pdfUrl, this.url)
            assertEquals("application/pdf", this.mimeType)
        }
    }

    @Test
    fun whenOnPdfHiddenWithUnderlyingPageCertificateThenSiteCertificatePopulated() {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        val certificate: SslCertificate = mock()

        testee.onPdfHidden(
            currentWebViewUrl = "https://www.example.com/",
            currentWebViewTitle = "Example",
            currentWebViewCertificate = certificate,
        )

        assertEquals(certificate, testee.siteLiveData.value?.certificate)
    }

    @Test
    fun whenDownloadPdfClickedAndPdfShownThenCachedFileDownloaderInvoked() = runTest {
        val cachedUri = Uri.parse("file:///cache/doc.pdf")
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = cachedUri,
            currentPdfFileName = "doc.pdf",
        )
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(
            "/storage/emulated/0/Download/doc.pdf",
        )

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()

        verify(mockCachedFileDownloader).saveToDownloads(cachedUri, "doc.pdf", "application/pdf")
    }

    @Test
    fun whenDownloadPdfClickedWithoutPdfShownThenNoOp() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = null,
            currentPdfFileName = null,
        )

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()

        verify(mockCachedFileDownloader, never()).saveToDownloads(any(), any(), any())
        verify(mockNewDownloadState, never()).onDownloadComplete()
    }

    @Test
    fun whenPdfDownloadSucceedsThenOnDownloadCompleteCalled() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(
            "/storage/emulated/0/Download/doc.pdf",
        )

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()

        verify(mockNewDownloadState).onDownloadComplete()
    }

    @Test
    fun whenPdfDownloadFailsThenOnDownloadCompleteNotCalled() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(null)

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()

        verify(mockNewDownloadState, never()).onDownloadComplete()
    }

    @Test
    fun whenPdfDownloadStartsThenStartedCommandEmittedFirst() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(
            "/storage/emulated/0/Download/doc.pdf",
        )
        val emitted = mutableListOf<DownloadCommand>()
        val collectJob = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            testee.pdfDownloadCommands().toList(emitted)
        }

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()
        collectJob.cancel()

        assertTrue("first emission should be Started", emitted.first() is DownloadCommand.ShowDownloadStartedMessage)
        assertEquals("doc.pdf", (emitted.first() as DownloadCommand.ShowDownloadStartedMessage).fileName)
    }

    @Test
    fun whenPdfDownloadSucceedsThenSuccessCommandEmitted() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        val savedFilePath = "/storage/emulated/0/Download/doc.pdf"
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(savedFilePath)
        val emitted = mutableListOf<DownloadCommand>()
        val collectJob = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            testee.pdfDownloadCommands().toList(emitted)
        }

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()
        collectJob.cancel()

        val success = emitted.filterIsInstance<DownloadCommand.ShowDownloadSuccessMessage>().single()
        assertEquals("doc.pdf", success.fileName)
        assertEquals(savedFilePath, success.filePath)
        assertEquals("application/pdf", success.mimeType)
    }

    @Test
    fun whenPdfDownloadSucceedsThenDownloadItemInsertedInRepository() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        val savedFilePath = "/storage/emulated/0/Download/doc.pdf"
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(savedFilePath)

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()

        val captor = argumentCaptor<DownloadItem>()
        verify(mockDownloadsRepository).insert(captor.capture())
        val item = captor.firstValue
        assertEquals("doc.pdf", item.fileName)
        assertEquals(DownloadStatus.FINISHED, item.downloadStatus)
        assertEquals(savedFilePath, item.filePath)
    }

    @Test
    fun whenSavedFileNameDiffersFromInputThenDownloadItemAndSnackbarUseSavedName() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/protected.pdf"),
            currentPdfFileName = "protected.pdf",
        )
        val dedupedPath = "/storage/emulated/0/Download/protected-1.pdf"
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(dedupedPath)
        val emitted = mutableListOf<DownloadCommand>()
        val collectJob = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            testee.pdfDownloadCommands().toList(emitted)
        }

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()
        collectJob.cancel()

        val success = emitted.filterIsInstance<DownloadCommand.ShowDownloadSuccessMessage>().single()
        assertEquals("protected-1.pdf", success.fileName)
        assertEquals(dedupedPath, success.filePath)

        val captor = argumentCaptor<DownloadItem>()
        verify(mockDownloadsRepository).insert(captor.capture())
        assertEquals("protected-1.pdf", captor.firstValue.fileName)
        assertEquals(dedupedPath, captor.firstValue.filePath)
    }

    @Test
    fun whenPdfDownloadSucceedsThenInsertedFilePathIsFileSystemPathNotContentUri() = runTest {
        // Regression: storing a content:// uri caused DownloadsViewModel.syncDownloads to
        // delete the row on each open because File("content://...").exists() returns false.
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        val savedFilePath = "/storage/emulated/0/Download/doc.pdf"
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(savedFilePath)

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()

        val captor = argumentCaptor<DownloadItem>()
        verify(mockDownloadsRepository).insert(captor.capture())
        val storedPath = captor.firstValue.filePath
        assertFalse(
            "filePath must NOT be a content:// uri — Downloads screen scrub deletes those",
            storedPath.startsWith("content://"),
        )
        assertEquals(savedFilePath, storedPath)
    }

    @Test
    fun whenPdfDownloadFailsThenDownloadItemNotInsertedInRepository() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(null)

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()

        verify(mockDownloadsRepository, never()).insert(any())
    }

    @Test
    fun whenPdfDownloadFailsThenFailedCommandEmitted() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            currentPdfCachedUri = Uri.parse("file:///cache/doc.pdf"),
            currentPdfFileName = "doc.pdf",
        )
        whenever(mockCachedFileDownloader.saveToDownloads(any(), any(), any())).thenReturn(null)
        val emitted = mutableListOf<DownloadCommand>()
        val collectJob = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            testee.pdfDownloadCommands().toList(emitted)
        }

        testee.onDownloadPdfMenuItemClicked()
        advanceUntilIdle()
        collectJob.cancel()

        assertTrue(emitted.any { it is DownloadCommand.ShowDownloadFailedMessage })
        assertFalse(emitted.any { it is DownloadCommand.ShowDownloadSuccessMessage })
    }

    @Test
    fun whenPdfRenderedInlineThenAllThreeOpenedPixelsFire() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val testUri = Uri.parse("file:///cache/doc.pdf")
        whenever(mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Success(testUri))

        testee.requestFileDownload(mock(), "https://example.com/doc.pdf", null, "application/pdf", true, false)

        verify(mockPixel).fire(PdfPixelName.PDF_VIEWER_OPENED)
        verify(mockPixel).fire(PdfPixelName.PDF_VIEWER_OPENED_DAILY, type = Daily())
        verify(mockPixel).fire(PdfPixelName.PDF_VIEWER_OPENED_UNIQUE, type = Unique())
    }

    @Test
    fun whenPdfDownloadFailsWithIoErrorThenDownloadFailurePixelFiresWithErrorType() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        whenever(mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Failure(PdfErrorType.IO_ERROR))

        testee.requestFileDownload(mock(), "https://example.com/doc.pdf", null, "application/pdf", true, false)

        verify(mockPixel).fire(PdfPixelName.PDF_DOWNLOAD_FAILURE, parameters = mapOf("error_type" to "io_error"))
    }

    @Test
    fun whenPdfDownloadFailsWithSecurityErrorThenDownloadFailurePixelFiresWithSecurityErrorType() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        whenever(mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Failure(PdfErrorType.SECURITY_ERROR))

        testee.requestFileDownload(mock(), "https://example.com/doc.pdf", null, "application/pdf", true, false)

        verify(mockPixel).fire(PdfPixelName.PDF_DOWNLOAD_FAILURE, parameters = mapOf("error_type" to "security_error"))
    }

    @Test
    fun whenPdfDownloadFailsWithUnknownThenDownloadFailurePixelFiresWithUnknownErrorType() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        whenever(mockInlinePdfHandler.downloadToCache("https://example.com/doc.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Failure(PdfErrorType.UNKNOWN))

        testee.requestFileDownload(mock(), "https://example.com/doc.pdf", null, "application/pdf", true, false)

        verify(mockPixel).fire(PdfPixelName.PDF_DOWNLOAD_FAILURE, parameters = mapOf("error_type" to "unknown"))
    }

    @Test
    fun whenDecisionIsFallbackThenFallbackPixelFiresAndStandardDownloadCommandIssued() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Fallback)

        testee.requestFileDownload(mock(), "https://example.com/doc.pdf", null, "application/pdf", true, false)

        verify(mockPixel).fire(PdfPixelName.PDF_FALLBACK)
        assertCommandIssued<Command.RequestFileDownload>()
    }

    @Test
    fun whenDecisionIsNotApplicableThenNoFallbackPixelFires() {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.NotApplicable)

        testee.requestFileDownload(mock(), "https://example.com/doc.pdf", "attachment", "application/pdf", true, false)

        verify(mockPixel, never()).fire(PdfPixelName.PDF_FALLBACK)
    }

    @Test
    fun whenInlinePdfRendersSuccessfullyAndCanShowReturnsTrueThenTooltipCommandIsEmittedAndStoreIsIncremented() = runTest {
        whenever(mockPdfDownloadTooltipDataStore.canShow()).thenReturn(true)
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val testUri = Uri.parse("file:///cache/test.pdf")
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/test.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(testUri))
        whenever(mockInlinePdfHandler.extractFileName("https://example.com/test.pdf")).thenReturn("test.pdf")

        testee.requestFileDownload(mock(), "https://example.com/test.pdf", null, "application/pdf", true, false)

        assertCommandIssued<Command.ShowPdfDownloadTooltip>()
        verify(mockPdfDownloadTooltipDataStore).incrementShownCount()
    }

    @Test
    fun whenInlinePdfRendersSuccessfullyAndCanShowReturnsFalseThenTooltipCommandIsNotEmitted() = runTest {
        whenever(mockPdfDownloadTooltipDataStore.canShow()).thenReturn(false)
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val testUri = Uri.parse("file:///cache/test.pdf")
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/test.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(testUri))
        whenever(mockInlinePdfHandler.extractFileName("https://example.com/test.pdf")).thenReturn("test.pdf")

        testee.requestFileDownload(mock(), "https://example.com/test.pdf", null, "application/pdf", true, false)

        assertCommandNotIssued<Command.ShowPdfDownloadTooltip>()
        verify(mockPdfDownloadTooltipDataStore, never()).incrementShownCount()
    }

    @Test
    fun whenInlinePdfDownloadFailsThenTooltipCommandIsNotEmittedAndStoreIsNotIncremented() = runTest {
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/test.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Failure(PdfErrorType.IO_ERROR))

        testee.requestFileDownload(mock(), "https://example.com/test.pdf", null, "application/pdf", true, false)

        assertCommandNotIssued<Command.ShowPdfDownloadTooltip>()
        verify(mockPdfDownloadTooltipDataStore, never()).incrementShownCount()
    }

    @Test
    fun whenInCustomTabModeAndInlinePdfRendersSuccessfullyThenTooltipCommandIsNotEmittedAndStoreIsNotIncremented() = runTest {
        testee.setIsCustomTab(true)
        whenever(mockPdfDownloadTooltipDataStore.canShow()).thenReturn(true)
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val testUri = Uri.parse("file:///cache/test.pdf")
        whenever(
            mockInlinePdfHandler.downloadToCache("https://example.com/test.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false),
        ).thenReturn(PdfDownloadResult.Success(testUri))
        whenever(mockInlinePdfHandler.extractFileName("https://example.com/test.pdf")).thenReturn("test.pdf")

        testee.requestFileDownload(mock(), "https://example.com/test.pdf", null, "application/pdf", true, false)

        assertCommandNotIssued<Command.ShowPdfDownloadTooltip>()
        verify(mockPdfDownloadTooltipDataStore, never()).incrementShownCount()
    }

    // endregion

    @Test
    fun whenDaxDuckAiFireButtonCtaShownThenFireButtonHighlighted() = runTest {
        val observer = ValueCaptorObserver<BrowserViewState>(false)
        testee.browserViewState.observeForever(observer)
        dismissedCtaDaoChannel.send(emptyList())

        testee.ctaViewState.value = ctaViewState().copy(
            cta = DaxDuckAiFireButtonContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo),
        )

        advanceUntilIdle()

        assertTrue((browserViewState().fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenDaxDuckAiFireButtonBrandDesignUpdateCtaShownThenFireButtonHighlighted() = runTest {
        val observer = ValueCaptorObserver<BrowserViewState>(false)
        testee.browserViewState.observeForever(observer)
        dismissedCtaDaoChannel.send(emptyList())

        testee.ctaViewState.value = ctaViewState().copy(cta = brandDesignDuckAiFireButtonCta())

        advanceUntilIdle()

        assertTrue((browserViewState().fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenDaxDuckAiFireButtonCtaDismissedThenFireButtonNotHighlighted() = runTest {
        val observer = ValueCaptorObserver<BrowserViewState>(false)
        testee.browserViewState.observeForever(observer)
        dismissedCtaDaoChannel.send(emptyList())

        testee.ctaViewState.value = ctaViewState().copy(
            cta = DaxDuckAiFireButtonContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo),
        )
        advanceUntilIdle()

        testee.ctaViewState.value = ctaViewState().copy(cta = null)
        advanceUntilIdle()

        assertFalse((browserViewState().fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenDaxDuckAiFireButtonBrandDesignUpdateCtaDismissedThenFireButtonNotHighlighted() = runTest {
        val observer = ValueCaptorObserver<BrowserViewState>(false)
        testee.browserViewState.observeForever(observer)
        dismissedCtaDaoChannel.send(emptyList())

        testee.ctaViewState.value = ctaViewState().copy(cta = brandDesignDuckAiFireButtonCta())
        advanceUntilIdle()

        testee.ctaViewState.value = ctaViewState().copy(cta = null)
        advanceUntilIdle()

        assertFalse((browserViewState().fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenNonFireButtonCtaShownAndPulseAnimationInactiveThenFireButtonNotHighlighted() = runTest {
        val observer = ValueCaptorObserver<BrowserViewState>(false)
        testee.browserViewState.observeForever(observer)
        dismissedCtaDaoChannel.send(emptyList())

        val serpCta = DaxSerpContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = ctaViewState().copy(cta = serpCta)

        advanceUntilIdle()

        assertFalse((browserViewState().fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenBrandDesignTrackersBlockedCtaShownAndPulseActiveThenFireButtonNotHighlighted() = runTest {
        val observer = ValueCaptorObserver<BrowserViewState>(false)
        testee.browserViewState.observeForever(observer)
        givenFireButtonPulsing(DAX_DIALOG_NETWORK)

        testee.ctaViewState.value = ctaViewState().copy(cta = brandDesignTrackersBlockedCta())
        advanceUntilIdle()

        assertFalse((browserViewState().fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenTrackersBlockedCtaDismissedAndPulseActiveThenFireButtonHighlightRestored() = runTest {
        val observer = ValueCaptorObserver<BrowserViewState>(false)
        testee.browserViewState.observeForever(observer)
        givenFireButtonPulsing(DAX_DIALOG_NETWORK)

        testee.ctaViewState.value = ctaViewState().copy(cta = brandDesignTrackersBlockedCta())
        advanceUntilIdle()
        assertFalse((browserViewState().fireButton as HighlightableButton.Visible).highlighted)

        testee.ctaViewState.value = ctaViewState().copy(cta = null)
        advanceUntilIdle()

        assertTrue((browserViewState().fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenNavigatingToDuckAiUrlWithoutOnboardingParamThenOmnibarNotLocked() = runTest {
        val regularDuckAiUrl = "https://duck.ai/chat"
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        loadUrl(regularDuckAiUrl)

        assertFalse(browserViewState().isOmnibarLockedForOnboarding)
    }

    @Test
    fun whenFireMenuSelectedAndOmnibarLockedThenLockIsPreserved() = runTest {
        testee.browserViewState.value = browserViewState().copy(isOmnibarLockedForOnboarding = true)

        testee.onFireMenuSelected(Omnibar.ViewMode.Browser(exampleUrl))

        assertTrue(browserViewState().isOmnibarLockedForOnboarding)
    }

    @Test
    fun whenFireMenuSelectedWithHighlightAndLockThenBothArePreserved() = runTest {
        dismissedCtaDaoChannel.send(emptyList())

        // Set the CTA so showPulseAnimation keeps emitting true and sustains the highlight
        testee.ctaViewState.value = ctaViewState().copy(
            cta = DaxDuckAiFireButtonContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo),
        )
        testee.browserViewState.value = browserViewState().copy(
            isOmnibarLockedForOnboarding = true,
        )
        advanceUntilIdle()

        // Highlight should be set by the pulse animation observer
        assertTrue((browserViewState().fireButton as HighlightableButton.Visible).highlighted)

        testee.onFireMenuSelected(Omnibar.ViewMode.DuckAI)
        advanceUntilIdle()

        val viewState = browserViewState()
        assertTrue((viewState.fireButton as HighlightableButton.Visible).highlighted)
        assertTrue(viewState.isOmnibarLockedForOnboarding)
    }

    @Test
    fun whenFireMenuSelectedWithHighlightButNoLockThenHighlightIsCleared() = runTest {
        testee.browserViewState.value = browserViewState().copy(
            fireButton = HighlightableButton.Visible(highlighted = true),
            isOmnibarLockedForOnboarding = false,
        )

        testee.onFireMenuSelected(Omnibar.ViewMode.Browser(exampleUrl))

        assertFalse((browserViewState().fireButton as HighlightableButton.Visible).highlighted)
    }

    @Test
    fun whenBrandDesignDuckAiFireButtonCtaOkClickedThenFireDialogLaunchedAndCtaNotDismissed() = runTest {
        dismissedCtaDaoChannel.send(emptyList())

        testee.onUserClickCtaOkButton(brandDesignDuckAiFireButtonCta())
        advanceUntilIdle()

        assertCommandIssued<Command.LaunchDuckAiOnboardingFireDialog>()
        verify(mockDismissedCtaDao, never()).insert(DismissedCta(CtaId.DAX_DUCK_AI_FIRE_BUTTON))
    }

    @Test
    fun whenDismissDuckAiFireOnboardingCtaCalledWithDuckAiFireCtaThenCtaDismissed() = runTest {
        dismissedCtaDaoChannel.send(emptyList())
        val cta = DaxDuckAiFireButtonContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = ctaViewState().copy(cta = cta)

        testee.dismissDuckAiFireOnboardingCta()
        advanceUntilIdle()

        verify(mockDismissedCtaDao).insert(DismissedCta(CtaId.DAX_DUCK_AI_FIRE_BUTTON))
    }

    @Test
    fun whenDismissDuckAiFireOnboardingCtaCalledWithBrandDesignUpdateCtaThenCtaDismissed() = runTest {
        dismissedCtaDaoChannel.send(emptyList())
        testee.ctaViewState.value = ctaViewState().copy(cta = brandDesignDuckAiFireButtonCta())

        testee.dismissDuckAiFireOnboardingCta()
        advanceUntilIdle()

        verify(mockDismissedCtaDao).insert(DismissedCta(CtaId.DAX_DUCK_AI_FIRE_BUTTON))
    }

    @Test
    fun whenDismissDuckAiFireOnboardingCtaCalledWithDifferentCtaThenNoop() = runTest {
        dismissedCtaDaoChannel.send(emptyList())
        val cta = DaxSerpContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = ctaViewState().copy(cta = cta)

        testee.dismissDuckAiFireOnboardingCta()
        advanceUntilIdle()

        verify(mockDismissedCtaDao, never()).insert(any())
    }

    @Test
    fun whenDismissDuckAiFireOnboardingCtaInCustomAiOnboardingFlowThenCtaNotDismissed() = runTest {
        // The legacy custom AI plan defers dismissal to the end of the orchestrator run, so the CTA must survive here.
        whenever(mockCustomAiOnboardingStore.isEnabled()).thenReturn(true)
        whenever(mockCustomAiOnboardingStore.isSegmentedAiPath()).thenReturn(false)
        dismissedCtaDaoChannel.send(emptyList())
        val cta = DaxDuckAiFireButtonContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = ctaViewState().copy(cta = cta)

        testee.dismissDuckAiFireOnboardingCta()
        advanceUntilIdle()

        verify(mockDismissedCtaDao, never()).insert(DismissedCta(CtaId.DAX_DUCK_AI_FIRE_BUTTON))
    }

    @Test
    fun whenDismissDuckAiFireOnboardingCtaInCustomAiOnboardingFlowOnSegmentedAiPathThenCtaDismissed() = runTest {
        whenever(mockCustomAiOnboardingStore.isEnabled()).thenReturn(true)
        whenever(mockCustomAiOnboardingStore.isSegmentedAiPath()).thenReturn(true)
        dismissedCtaDaoChannel.send(emptyList())
        val cta = DaxDuckAiFireButtonContextualCta(mockOnboardingStore, mockAppInstallStore, isLightTheme = true, deviceInfo = mockDeviceInfo)
        testee.ctaViewState.value = ctaViewState().copy(cta = cta)

        testee.dismissDuckAiFireOnboardingCta()
        advanceUntilIdle()

        verify(mockDismissedCtaDao).insert(DismissedCta(CtaId.DAX_DUCK_AI_FIRE_BUTTON))
    }

    @Test
    fun whenLoadDataCalledWithDuckAiOnboardingUrlThenOmnibarIsLockedImmediately() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee.loadData(tabId = "abc", initialUrl = ONBOARDING_URL, skipHome = true, isExternal = false)

        assertTrue(testee.suppressDuckAiOnboardingCta)
        assertTrue(browserViewState().isOmnibarLockedForOnboarding)
    }

    @Test
    fun whenLoadDataCalledWithNonOnboardingUrlThenOmnibarIsNotLocked() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        testee.loadData(tabId = "abc", initialUrl = "https://duck.ai/chat", skipHome = true, isExternal = false)

        assertFalse(testee.suppressDuckAiOnboardingCta)
        assertFalse(browserViewState().isOmnibarLockedForOnboarding)
    }

    @Test
    fun whenDuckAiOnboardingUrlLoadedAndTimeoutElapsesThenSuppressDuckAiOnboardingCtaIsCleared() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        finishPageLoad()
        assertTrue(testee.suppressDuckAiOnboardingCta)

        advanceTimeBy(2_001)

        assertFalse(testee.suppressDuckAiOnboardingCta)
    }

    @Test
    fun whenDuckAiOnboardingUrlLoadedAndTimeoutHasNotElapsedThenSuppressDuckAiOnboardingCtaStillTrue() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        finishPageLoad()
        advanceTimeBy(1_900)

        assertTrue(testee.suppressDuckAiOnboardingCta)
    }

    @Test
    fun whenResponseReceivedBeforeTimeoutThenSuppressDuckAiOnboardingCtaIsCleared() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        finishPageLoad()
        assertTrue(testee.suppressDuckAiOnboardingCta)

        testee.processJsCallbackMessage(
            featureName = "aiChat",
            method = "responseReceived",
            id = "id",
            data = JSONObject("{}"),
            isActiveCustomTab = false,
            getWebViewUrl = { ONBOARDING_URL },
        )
        advanceUntilIdle()

        assertFalse(testee.suppressDuckAiOnboardingCta)
    }

    @Test
    fun whenDuckAiOnboardingUrlErrorsAndPageFinishesThenFallbackTimerIsNotArmed() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        testee.onReceivedError(BAD_URL, ONBOARDING_URL, "ERROR_HOST_LOOKUP")
        finishPageLoad()

        advanceTimeBy(2_001)

        assertTrue(testee.suppressDuckAiOnboardingCta)
    }

    @Test
    fun whenDuckAiOnboardingFailsThenRefreshesSuccessfullyThenSuppressDuckAiOnboardingCtaIsCleared() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        testee.onReceivedError(BAD_URL, ONBOARDING_URL, "ERROR_HOST_LOOKUP")
        finishPageLoad()
        advanceTimeBy(2_001)
        assertTrue(testee.suppressDuckAiOnboardingCta)

        testee.onWebViewRefreshed()
        testee.resetBrowserError()
        finishPageLoad()
        advanceTimeBy(2_001)

        assertFalse(testee.suppressDuckAiOnboardingCta)
    }

    @Test
    fun whenDuckAiOnboardingPageInErrorAndResponseReceivedFiresThenSuppressDuckAiOnboardingCtaStaysTrue() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        testee.onReceivedError(BAD_URL, ONBOARDING_URL, "ERROR_HOST_LOOKUP")

        testee.processJsCallbackMessage(
            featureName = "aiChat",
            method = "responseReceived",
            id = "id",
            data = JSONObject("{}"),
            isActiveCustomTab = false,
            getWebViewUrl = { ONBOARDING_URL },
        )
        advanceUntilIdle()

        assertTrue(testee.suppressDuckAiOnboardingCta)
    }

    @Test
    fun whenDuckAiOnboardingPageFinishesSuccessfullyThenSwipeToRefreshIsDisabled() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        finishPageLoad()

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val swipeCommand = commandCaptor.allValues.filterIsInstance<Command.SetContentAllowsSwipeToRefresh>().lastOrNull()
        assertNotNull(swipeCommand)
        assertFalse(swipeCommand!!.allowed)
    }

    @Test
    fun whenDuckAiOnboardingPageFinishesInErrorThenSwipeToRefreshIsNotDisabled() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        testee.onReceivedError(BAD_URL, ONBOARDING_URL, "ERROR_HOST_LOOKUP")
        finishPageLoad()

        verify(mockCommandObserver, atLeastOnce()).onChanged(commandCaptor.capture())
        val swipeCommand = commandCaptor.allValues.filterIsInstance<Command.SetContentAllowsSwipeToRefresh>().lastOrNull()
        assertNull(swipeCommand)
    }

    @Test
    fun whenDuckAiOnboardingResponseReceivedDuringLoadingStateThenSuppressDuckAiOnboardingCtaStaysTrue() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        testee.onReceivedError(BAD_URL, ONBOARDING_URL, "ERROR_HOST_LOOKUP")
        testee.refreshBrowserError()

        testee.processJsCallbackMessage(
            featureName = "aiChat",
            method = "responseReceived",
            id = "id",
            data = JSONObject("{}"),
            isActiveCustomTab = false,
            getWebViewUrl = { ONBOARDING_URL },
        )
        advanceUntilIdle()

        assertTrue(testee.suppressDuckAiOnboardingCta)
    }

    @Test
    fun whenDuckAiOnboardingPageFinishesDuringLoadingThenResetBrowserErrorArmsTheUnblockTimer() = runTest {
        whenever(mockDuckChat.isDuckChatUrl(any())).thenReturn(true)

        navigateToOnboardingUrl()
        testee.onReceivedError(BAD_URL, ONBOARDING_URL, "ERROR_HOST_LOOKUP")
        testee.refreshBrowserError()
        finishPageLoad()
        advanceTimeBy(2_001)
        assertTrue(testee.suppressDuckAiOnboardingCta)

        testee.resetBrowserError()
        advanceTimeBy(2_001)

        assertFalse(testee.suppressDuckAiOnboardingCta)
    }

    private fun navigateToOnboardingUrl() {
        setBrowserShowing(true)
        testee.loadData(tabId = "abc", initialUrl = ONBOARDING_URL, skipHome = true, isExternal = false)
    }

    private fun finishPageLoad() {
        testee.pageFinished(mockWebView, WebViewNavigationState(mockStack, 100), ONBOARDING_URL)
    }

    companion object {
        private const val ONBOARDING_URL = "https://duck.ai/chat?flow=mobile-app-onboarding"
        private const val FAILED_SITE = "http://nope.invalid"
        private const val NEW_SITE = "http://another-site.com"
        private const val REQUEST_SITE = "https://example.com"
        private const val OTHER_REQUEST_SITE = "http://other.example"
    }

    @Test
    fun whenPdfMetadataStaleThenDoNotCollectHiddenPage() = runTest {
        whenever(pdfPageContextResolver.getMetadata(any())).thenReturn(
            DuckAiPdfMetadata("private.pdf", "https://private.example", DuckAiPdfMetadata.Availability.STALE),
        )
        testee.collectPageContext()
        verify(mockPageContextJSHelper, never()).collectPageContext(any(), any(), anyOrNull(), any())
        assertCommandNotIssued<Command.PdfPageContextReceived>()
        assertCommandNotIssued<Command.PageContextReceived>()
    }

    @Test
    fun whenPdfLoadsAndDuckAiPdfContextDisabledThenDoNotCollectHiddenPage() = runTest {
        whenever(pdfPageContextResolver.getMetadata(any())).thenReturn(null)
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        val uri = Uri.parse("file:///cache/document.pdf")
        whenever(mockInlinePdfHandler.downloadToCache("https://example.com/document.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Success(uri))

        testee.requestFileDownload(mock(), "https://example.com/document.pdf", null, "application/pdf", true, false)

        assertEquals(uri, browserViewState().currentPdfCachedUri)
        assertCommandIssued<Command.ShowPdfInTab>()
        assertCommandNotIssued<Command.PdfPageContextReceived>()
        verify(mockPageContextJSHelper, never()).collectPageContext(any(), any(), anyOrNull(), any())
    }

    @Test
    fun whenPdfLoadsWithDuckAiMetadataThenEmitPdfContext() = runTest {
        val metadata = DuckAiPdfMetadata("document.pdf", "https://example.com/document.pdf", DuckAiPdfMetadata.Availability.AVAILABLE)
        whenever(pdfPageContextResolver.getMetadata(any())).thenReturn(metadata)
        whenever(mockInlinePdfHandler.classifyPdfRequest(any(), anyOrNull(), any())).thenReturn(PdfRenderDecision.Inline)
        whenever(mockInlinePdfHandler.downloadToCache("https://example.com/document.pdf", browserMode = BrowserMode.REGULAR, isDesktop = false))
            .thenReturn(PdfDownloadResult.Success(Uri.parse("file:///cache/document.pdf")))

        testee.requestFileDownload(mock(), "https://example.com/document.pdf", null, "application/pdf", true, false)

        assertCommandIssued<Command.PdfPageContextReceived> { assertEquals(metadata, this.metadata) }
        verify(mockPageContextJSHelper, never()).collectPageContext(any(), any(), anyOrNull(), any())
    }

    @Test
    fun whenMarkdownCallbackArrivesWithStalePdfMetadataThenIgnoreHiddenPage() = runTest {
        whenever(pdfPageContextResolver.getMetadata(any())).thenReturn(
            DuckAiPdfMetadata("document.pdf", "https://example.com/document.pdf", DuckAiPdfMetadata.Availability.STALE),
        )

        testee.processJsCallbackMessage(PAGE_CONTEXT_FEATURE_NAME, "collectionResult", "contextId", JSONObject(), false) { "someUrl" }

        verify(mockPageContextJSHelper, never()).processPageContext(any(), any(), anyOrNull(), any())
        assertCommandNotIssued<Command.PageContextReceived>()
    }

    @Test
    fun whenMarkdownCallbackArrivesAndDuckAiPdfContextDisabledThenProcessMarkdown() = runTest {
        whenever(pdfPageContextResolver.getMetadata(any())).thenReturn(null)
        whenever(pdfPageContextProvider.getMetadata(any())).thenReturn(
            PdfPageContext("document.pdf", "https://example.com/document.pdf", PdfPageContext.Status.AVAILABLE, mock()),
        )
        whenever(mockPageContextJSHelper.processPageContext(any(), any(), anyOrNull(), any())).thenReturn("markdown")

        testee.processJsCallbackMessage(PAGE_CONTEXT_FEATURE_NAME, "collectionResult", "contextId", JSONObject(), false) { "someUrl" }

        assertCommandIssued<Command.PageContextReceived> { assertEquals("markdown", pageContext) }
    }

    @Test
    fun whenBatchingIsOffThenEachReportPublishesAndWritesTheTab() = runTest {
        val updates = openRequestSite(batchRequestSiteUpdates = false)

        reportEachRequestKind()

        assertEquals(List(3) { REQUEST_SITE to 1 }, updates.sites)
        assertEquals(List(3) { PrivacyShieldViewState(PROTECTED, trackersBlocked = 1) }, updates.shields)
        verify(mockTabRepository, times(3)).update("abc", testee.siteLiveData.value)
    }

    @Test
    fun whenBatchingThenReportsDoNotWriteTheTabAfterThePageLoadDid() = runTest {
        setBatchRequestSiteUpdates(true)
        navigateTo(REQUEST_SITE)
        verify(mockTabRepository, atLeastOnce()).update("abc", testee.siteLiveData.value)
        val updates = recordRequestSiteUpdates()
        clearInvocations(mockTabRepository)

        reportEachRequestKind { advanceRequestSiteUpdateTimeBy(16) }
        repeat(3) { testee.trackerDetected(blockedTracker()) }
        advanceRequestSiteUpdateTimeBy(16)

        assertEquals(List(3) { REQUEST_SITE to 1 } + listOf(REQUEST_SITE to 2, REQUEST_SITE to 4), updates.sites)
        verify(mockTabRepository, never()).update(any(), anyOrNull())
    }

    @Test
    fun whenBatchingAndReportArrivesAfterPublicationThenItIsPublishedWhenTheIntervalEnds() {
        val updates = openRequestSite()

        testee.trackerDetected(blockedTracker())
        advanceRequestSiteUpdateTimeBy(15)
        testee.trackerDetected(blockedTracker())
        assertEquals(listOf(REQUEST_SITE to 1), updates.sites)

        advanceRequestSiteUpdateTimeBy(1)

        assertEquals(listOf(REQUEST_SITE to 1, REQUEST_SITE to 2), updates.sites)
        assertEquals(listOf(1, 2), updates.shields.map { it.trackersBlocked })
    }

    @Test
    fun whenBatchingAndReportArrivesWhileThePublicationIsDeliveredThenItIsPublishedWhenTheIntervalEnds() {
        val updates = openRequestSite()
        testee.privacyShieldViewState.onNextValue { testee.trackerDetected(blockedTracker()) }

        testee.trackerDetected(blockedTracker())
        assertEquals(listOf(REQUEST_SITE to 1), updates.sites)
        advanceRequestSiteUpdateTimeBy(16)

        assertEquals(listOf(REQUEST_SITE to 1, REQUEST_SITE to 2), updates.sites)
        assertEquals(listOf(1, 2), updates.shields.map { it.trackersBlocked })
    }

    @Test
    fun whenBatchingAndBurstReportedWithinOneIntervalThenOnlyLeadingAndTrailingPublicationsAreMade() {
        val updates = openRequestSite()

        repeat(5) { testee.trackerDetected(blockedTracker()) }
        advanceRequestSiteUpdateTimeBy(8)
        repeat(5) { testee.trackerDetected(blockedTracker()) }
        advanceRequestSiteUpdateTimeBy(100)

        assertEquals(listOf(REQUEST_SITE to 1, REQUEST_SITE to 10), updates.sites)
        assertEquals(listOf(1, 10).map { PrivacyShieldViewState(PROTECTED, trackersBlocked = it) }, updates.shields)
    }

    @Test
    fun whenBatchingAndReportsKeepArrivingThenPublicationContinuesEveryInterval() {
        val updates = openRequestSite()

        repeat(16) {
            testee.trackerDetected(blockedTracker())
            advanceRequestSiteUpdateTimeBy(4)
        }

        assertEquals(listOf(0L to 1, 16L to 4, 32L to 8, 48L to 12, 64L to 16), updates.times.zip(updates.shields.map { it.trackersBlocked }))
    }

    @Test
    fun whenBatchingAndReportArrivesBeforeTheCollectorStartsThenItIsPublished() {
        setBatchRequestSiteUpdates(true)
        navigateTo(REQUEST_SITE)
        recreateViewModelWithQueuedMain(queueViewModelScope = false)
        val updates = recordRequestSiteUpdates()

        testee.trackerDetected(blockedTracker())
        assertTrue(updates.sites.isEmpty())
        coroutineRule.testDispatcher.scheduler.runCurrent()

        assertEquals(listOf(REQUEST_SITE to 1), updates.sites)
        assertEquals(listOf(PrivacyShieldViewState(PROTECTED, trackersBlocked = 1)), updates.shields)
    }

    @Test
    fun whenBatchingAndReportComesFromWorkerThreadThenItIsPublishedOnMain() {
        val scheduler = coroutineRule.testDispatcher.scheduler
        recreateViewModelWithQueuedMain()
        setBatchRequestSiteUpdates(true)
        navigateTo(REQUEST_SITE)
        scheduler.runCurrent()
        val updates = recordRequestSiteUpdates()
        // A queuing Main and LiveData's real main-thread check, so a publication from the worker fails instead of passing silently.
        val mainThread = Thread.currentThread()
        ArchTaskExecutor.getInstance().setDelegate(
            object : TaskExecutor() {
                override fun executeOnDiskIO(runnable: Runnable) = runnable.run()
                override fun postToMainThread(runnable: Runnable) = runnable.run()
                override fun isMainThread() = Thread.currentThread() == mainThread
            },
        )

        var workerFailure: Throwable? = null
        Thread { workerFailure = runCatching { testee.trackerDetected(blockedTracker()) }.exceptionOrNull() }.apply { start() }.join()

        assertNull(workerFailure)
        assertTrue(updates.threads.isEmpty())

        scheduler.runCurrent()

        assertEquals(listOf(mainThread, mainThread), updates.threads)
        assertEquals(listOf(PrivacyShieldViewState(PROTECTED, trackersBlocked = 1)), updates.shields)
    }

    @Test
    fun whenBatchingAndSignalIsLeftOverFromPreviousPageThenNewPageStateIsPublished() {
        val newPage = "https://other.example"
        val updates = openRequestSite()
        repeat(2) { testee.trackerDetected(blockedTracker()) }
        assertEquals(listOf(PrivacyShieldViewState(PROTECTED, trackersBlocked = 1)), updates.shields)

        testee.onMainFrameNavigationCommitted()
        advanceRequestSiteUpdateTimeBy(8)
        navigateTo(newPage)
        assertEquals(PrivacyShieldViewState(PROTECTED, trackersBlocked = 0), updates.shields.last())
        whenever(mockUserAllowListRepository.isDomainInUserAllowList("other.example")).thenReturn(true)
        updates.clear()
        advanceRequestSiteUpdateTimeBy(100)

        assertEquals(listOf(newPage to 0), updates.sites)
        assertEquals(listOf(PrivacyShieldViewState(UNPROTECTED, trackersBlocked = 0)), updates.shields)
    }

    @Test
    fun whenBatchingAndSiteIsReplacedWhileTheShieldIsComputedThenTheDisplacedSiteIsNotPublished() {
        val updates = openRequestSite()
        var replaceSite = true
        whenever(mockUserAllowListRepository.isDomainInUserAllowList(anyString())).then {
            if (replaceSite) {
                replaceSite = false
                replaceRequestSite()
                updates.clear()
            }
            false
        }

        testee.trackerDetected(blockedTracker())
        advanceRequestSiteUpdateTimeBy(100)

        assertEquals(listOf(OTHER_REQUEST_SITE to 0), updates.sites.distinct())
        assertEquals(listOf(PrivacyShieldViewState(MALICIOUS, trackersBlocked = 0)), updates.shields.distinct())
    }

    @Test
    fun whenBatchingThenTheShieldIsComputedOnTheIoDispatcher() {
        val scheduler = coroutineRule.testDispatcher.scheduler
        val queuedIo = StandardTestDispatcher(scheduler)
        testee.onCleared()
        resetChannels()
        initialiseViewModel(
            viewModelDispatchers = object : DispatcherProvider by coroutineRule.testDispatcherProvider {
                override fun io(): CoroutineDispatcher = queuedIo
            },
        )
        setBatchRequestSiteUpdates(true)
        navigateTo(REQUEST_SITE)
        scheduler.runCurrent()
        val updates = recordRequestSiteUpdates()
        clearInvocations(mockUserAllowListRepository)

        testee.trackerDetected(blockedTracker())

        verify(mockUserAllowListRepository, never()).isDomainInUserAllowList(anyString())
        assertTrue(updates.sites.isEmpty())

        scheduler.runCurrent()

        verify(mockUserAllowListRepository, atLeastOnce()).isDomainInUserAllowList(anyString())
        assertEquals(listOf(REQUEST_SITE to 1), updates.sites)
        assertEquals(listOf(PrivacyShieldViewState(PROTECTED, trackersBlocked = 1)), updates.shields)
    }

    @Test
    fun whenBatchingThenShieldInputsAreComputedBeforeTheSiteIsDelivered() {
        val updates = openRequestSite()
        whenever(mockStandardizedLeadingIconToggle.self().isEnabled()).thenReturn(true)
        whenever(mockContentBlocking.isAnException("example.com")).thenReturn(true)
        whenever(mockBypassedSSLCertificatesRepository.contains(REQUEST_SITE)).thenReturn(true)

        testee.trackerDetected(blockedTracker())

        assertEquals(listOf(true to true), updates.allowListedAndSslError)
        assertEquals(listOf(PrivacyShieldViewState(UNPROTECTED, trackersBlocked = 1)), updates.shields)
    }

    @Test
    fun whenBatchingToggleChangesThenLaterReportsFollowIt() = runTest {
        val updates = openRequestSite()

        repeat(2) { testee.trackerDetected(blockedTracker()) }
        assertEquals(listOf(1), updates.shields.map { it.trackersBlocked })
        advanceRequestSiteUpdateTimeBy(16)
        assertEquals(listOf(1, 2), updates.shields.map { it.trackersBlocked })
        verify(mockTabRepository, never()).update(any(), anyOrNull())

        setBatchRequestSiteUpdates(false)
        advanceRequestSiteUpdateTimeBy(16)
        repeat(2) { testee.trackerDetected(blockedTracker()) }
        assertEquals(listOf(1, 2, 3, 4), updates.shields.map { it.trackersBlocked })
        verify(mockTabRepository, times(2)).update("abc", testee.siteLiveData.value)

        setBatchRequestSiteUpdates(true)
        repeat(2) { testee.trackerDetected(blockedTracker()) }
        assertEquals(listOf(1, 2, 3, 4, 5), updates.shields.map { it.trackersBlocked })
        advanceRequestSiteUpdateTimeBy(16)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), updates.shields.map { it.trackersBlocked })
        verify(mockTabRepository, times(2)).update("abc", testee.siteLiveData.value)
    }

    @Test
    fun whenBatchingThenOnlyReportsForTheCurrentSiteAreRecordedAndPublished() {
        val updates = openRequestSite()
        val site = testee.siteLiveData.value!!

        testee.trackerDetected(blockedTracker(OTHER_REQUEST_SITE, TestingEntity("Network1", "Network1", 10.0)))
        testee.pageHasHttpResources(OTHER_REQUEST_SITE)
        testee.pageHasHttpResources(OTHER_REQUEST_SITE.toUri())
        advanceRequestSiteUpdateTimeBy(100)

        assertEquals(0, site.trackerCount)
        assertFalse(site.hasHttpResources)
        assertTrue(updates.sites.isEmpty())
        assertTrue(updates.shields.isEmpty())
        verify(mockTrackerStatsWriter).incrementNetworkCount("Network1")
    }

    @Test
    fun whenBatchingThenEachReportKindAloneUpdatesTheSiteAndResetsTheHttpsUpgradeBeforeItIsPublished() {
        openRequestSite()
        testee.trackerDetected(blockedTracker())
        requestReportKinds.zip(listOf(1 to false, 0 to true, 0 to true)).forEach { (report, recorded) ->
            navigateTo(OTHER_REQUEST_SITE)
            navigateTo(REQUEST_SITE)
            val site = testee.siteLiveData.value!!
            testee.upgradedToHttps()

            report()

            assertEquals(recorded, site.trackerCount to site.hasHttpResources)
            navigateTo(OTHER_REQUEST_SITE)
            assertFalse(testee.siteLiveData.value!!.upgradedHttps)
        }
    }

    @Test
    fun whenBatchingAndHttpsIsUpgradedAfterTheReportThenItsPublicationKeepsTheUpgradeForTheNextSite() {
        val updates = openRequestSite()
        repeat(2) { testee.trackerDetected(blockedTracker()) }
        testee.upgradedToHttps()
        advanceRequestSiteUpdateTimeBy(16)
        assertEquals(listOf(REQUEST_SITE to 1, REQUEST_SITE to 2), updates.sites)

        navigateTo(OTHER_REQUEST_SITE)

        assertTrue(testee.siteLiveData.value!!.upgradedHttps)
    }

    private inner class RequestSiteUpdates {
        private val scheduler = coroutineRule.testDispatcher.scheduler
        private val start = scheduler.currentTime
        val sites = mutableListOf<Pair<String, Int>>()
        val shields = mutableListOf<PrivacyShieldViewState>()
        val times = mutableListOf<Long>()
        val threads = mutableListOf<Thread>()
        val allowListedAndSslError = mutableListOf<Pair<Boolean, Boolean>>()

        fun onSite(site: Site) {
            sites += site.url to site.trackerCount
            threads += Thread.currentThread()
            allowListedAndSslError += site.userAllowList to site.sslError
        }

        fun onShield(shield: PrivacyShieldViewState) {
            shields += shield
            times += scheduler.currentTime - start
            threads += Thread.currentThread()
        }

        fun clear() = listOf(sites, shields, times, threads, allowListedAndSslError).forEach { it.clear() }
    }

    private fun openRequestSite(batchRequestSiteUpdates: Boolean = true): RequestSiteUpdates {
        setBatchRequestSiteUpdates(batchRequestSiteUpdates)
        navigateTo(REQUEST_SITE)
        return recordRequestSiteUpdates().also { clearInvocations(mockTabRepository) }
    }

    private fun setBatchRequestSiteUpdates(enabled: Boolean) =
        fakePageLoadFeature.batchRequestSiteUpdates().setRawStoredState(State(enable = enabled))

    private fun navigateTo(url: String) {
        setBrowserShowing(true)
        testee.navigationStateChanged(buildWebNavigation(originalUrl = url, currentUrl = url))
    }

    private fun recordRequestSiteUpdates(): RequestSiteUpdates {
        val updates = RequestSiteUpdates()
        testee.siteLiveData.observeForever(updates::onSite)
        testee.privacyShieldViewState.observeForever(updates::onShield)
        updates.clear()
        return updates
    }

    private fun replaceRequestSite() =
        testee.onReceivedMaliciousSiteWarning(OTHER_REQUEST_SITE.toUri(), Feed.PHISHING, exempted = true, clientSideHit = false, isMainframe = true)

    private fun recreateViewModelWithQueuedMain(queueViewModelScope: Boolean = true) {
        val queuedMain = StandardTestDispatcher(coroutineRule.testDispatcher.scheduler)
        if (queueViewModelScope) coroutineRule.setMainDispatcher(queuedMain)
        testee.onCleared()
        resetChannels()
        initialiseViewModel(
            viewModelDispatchers = object : DispatcherProvider by coroutineRule.testDispatcherProvider {
                override fun main(): CoroutineDispatcher = queuedMain
            },
        )
    }

    private fun <T> LiveData<T>.onNextValue(action: () -> Unit) {
        var pending = false
        observeForever {
            if (pending) {
                pending = false
                action()
            }
        }
        pending = true
    }

    private val requestReportKinds = listOf<() -> Unit>(
        { testee.trackerDetected(blockedTracker()) },
        { testee.pageHasHttpResources(REQUEST_SITE) },
        { testee.pageHasHttpResources(REQUEST_SITE.toUri()) },
    )

    private fun reportEachRequestKind(afterEach: () -> Unit = {}) = requestReportKinds.forEach { report ->
        report()
        afterEach()
    }

    private fun blockedTracker(
        documentUrl: String = REQUEST_SITE,
        entity: TestingEntity? = null,
    ) = TrackingEvent(
        documentUrl = documentUrl,
        trackerUrl = "https://tracker.example/pixel.js",
        categories = null,
        entity = entity,
        surrogateId = null,
        status = TrackerStatus.BLOCKED,
        type = TrackerType.OTHER,
    )

    private fun advanceRequestSiteUpdateTimeBy(millis: Long) {
        coroutineRule.testDispatcher.scheduler.apply {
            advanceTimeBy(millis)
            runCurrent()
        }
    }
}
