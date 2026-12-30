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
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslCertificate
import android.os.Message
import android.print.PrintAttributes
import android.provider.MediaStore
import android.util.Patterns
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.webkit.WebView
import androidx.annotation.AnyThread
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asFlow
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import androidx.webkit.JavaScriptReplyProxy
import com.duckduckgo.adblocking.api.AdBlockingAnimation
import com.duckduckgo.adblocking.api.AdBlockingOmnibarAnimationProvider
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.DuckPlayerState.ENABLED
import com.duckduckgo.adclick.api.AdClickManager
import com.duckduckgo.app.accessibility.data.AccessibilitySettingsDataStore
import com.duckduckgo.app.autocomplete.SuggestQueryTiming
import com.duckduckgo.app.autocomplete.SuggestQueryTimingProvider
import com.duckduckgo.app.browser.LongPressHandler.RequiredAction
import com.duckduckgo.app.browser.SSLErrorType.EXPIRED
import com.duckduckgo.app.browser.SSLErrorType.GENERIC
import com.duckduckgo.app.browser.SSLErrorType.NONE
import com.duckduckgo.app.browser.SSLErrorType.UNTRUSTED_HOST
import com.duckduckgo.app.browser.SSLErrorType.WRONG_HOST
import com.duckduckgo.app.browser.SpecialUrlDetector.UrlType.AppLink
import com.duckduckgo.app.browser.SpecialUrlDetector.UrlType.NonHttpAppLink
import com.duckduckgo.app.browser.SpecialUrlDetector.UrlType.ShouldLaunchDuckChatLink
import com.duckduckgo.app.browser.SpecialUrlDetector.UrlType.ShouldLaunchSubscriptionLink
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
import com.duckduckgo.app.browser.camera.CameraHardwareChecker
import com.duckduckgo.app.browser.certificates.BypassedSSLCertificatesRepository
import com.duckduckgo.app.browser.certificates.remoteconfig.SSLCertificatesFeature
import com.duckduckgo.app.browser.commands.Command
import com.duckduckgo.app.browser.commands.Command.AddHomeShortcut
import com.duckduckgo.app.browser.commands.Command.AskToAutomateFireproofWebsite
import com.duckduckgo.app.browser.commands.Command.AskToDisableLoginDetection
import com.duckduckgo.app.browser.commands.Command.AskToFireproofWebsite
import com.duckduckgo.app.browser.commands.Command.AutocompleteItemRemoved
import com.duckduckgo.app.browser.commands.Command.BrokenSiteFeedback
import com.duckduckgo.app.browser.commands.Command.BypassMaliciousSiteWarning
import com.duckduckgo.app.browser.commands.Command.CancelIncomingAutofillRequest
import com.duckduckgo.app.browser.commands.Command.ChildTabClosed
import com.duckduckgo.app.browser.commands.Command.CloseCustomTab
import com.duckduckgo.app.browser.commands.Command.ConvertBlobToDataUri
import com.duckduckgo.app.browser.commands.Command.CopyAliasToClipboard
import com.duckduckgo.app.browser.commands.Command.CopyLink
import com.duckduckgo.app.browser.commands.Command.DeleteFavoriteConfirmation
import com.duckduckgo.app.browser.commands.Command.DeleteFireproofConfirmation
import com.duckduckgo.app.browser.commands.Command.DeleteSavedSiteConfirmation
import com.duckduckgo.app.browser.commands.Command.DialNumber
import com.duckduckgo.app.browser.commands.Command.DismissFindInPage
import com.duckduckgo.app.browser.commands.Command.DownloadImage
import com.duckduckgo.app.browser.commands.Command.EditWithSelectedQuery
import com.duckduckgo.app.browser.commands.Command.EmailSignEvent
import com.duckduckgo.app.browser.commands.Command.EscapeMaliciousSite
import com.duckduckgo.app.browser.commands.Command.ExtractSerpLogo
import com.duckduckgo.app.browser.commands.Command.ExtractUrlFromCloakedAmpLink
import com.duckduckgo.app.browser.commands.Command.FindInPageCommand
import com.duckduckgo.app.browser.commands.Command.FinishCustomTab
import com.duckduckgo.app.browser.commands.Command.GenerateWebViewPreviewImage
import com.duckduckgo.app.browser.commands.Command.HandleNonHttpAppLink
import com.duckduckgo.app.browser.commands.Command.HideBrokenSitePromptCta
import com.duckduckgo.app.browser.commands.Command.HideKeyboard
import com.duckduckgo.app.browser.commands.Command.HideKeyboardForChat
import com.duckduckgo.app.browser.commands.Command.HideOnboardingDaxBubbleCta
import com.duckduckgo.app.browser.commands.Command.HideOnboardingDaxDialog
import com.duckduckgo.app.browser.commands.Command.HideSSLError
import com.duckduckgo.app.browser.commands.Command.HideWarningMaliciousSite
import com.duckduckgo.app.browser.commands.Command.HideWebContent
import com.duckduckgo.app.browser.commands.Command.InjectEmailAddress
import com.duckduckgo.app.browser.commands.Command.LaunchAutofillSettings
import com.duckduckgo.app.browser.commands.Command.LaunchBookmarksActivity
import com.duckduckgo.app.browser.commands.Command.LaunchDuckAiOnboardingFireDialog
import com.duckduckgo.app.browser.commands.Command.LaunchFireDialogFromOnboardingDialog
import com.duckduckgo.app.browser.commands.Command.LaunchNewTab
import com.duckduckgo.app.browser.commands.Command.LaunchPopupMenu
import com.duckduckgo.app.browser.commands.Command.LaunchSubscription
import com.duckduckgo.app.browser.commands.Command.LaunchSyncPairing
import com.duckduckgo.app.browser.commands.Command.LaunchSyncSetup
import com.duckduckgo.app.browser.commands.Command.LaunchTabSwitcher
import com.duckduckgo.app.browser.commands.Command.LaunchVpnManagement
import com.duckduckgo.app.browser.commands.Command.LoadExtractedUrl
import com.duckduckgo.app.browser.commands.Command.OpenAppLink
import com.duckduckgo.app.browser.commands.Command.OpenBrokenSiteLearnMore
import com.duckduckgo.app.browser.commands.Command.OpenInFireTab
import com.duckduckgo.app.browser.commands.Command.OpenInNewBackgroundTab
import com.duckduckgo.app.browser.commands.Command.OpenInNewTab
import com.duckduckgo.app.browser.commands.Command.OpenMessageInNewTab
import com.duckduckgo.app.browser.commands.Command.PrintLink
import com.duckduckgo.app.browser.commands.Command.RefreshAndShowPrivacyProtectionDisabledConfirmation
import com.duckduckgo.app.browser.commands.Command.RefreshAndShowPrivacyProtectionEnabledConfirmation
import com.duckduckgo.app.browser.commands.Command.RefreshUserAgent
import com.duckduckgo.app.browser.commands.Command.ReportBrokenSiteError
import com.duckduckgo.app.browser.commands.Command.RequestFileDownload
import com.duckduckgo.app.browser.commands.Command.RequiresAuthentication
import com.duckduckgo.app.browser.commands.Command.ResetHistory
import com.duckduckgo.app.browser.commands.Command.SaveCredentials
import com.duckduckgo.app.browser.commands.Command.ScreenLock
import com.duckduckgo.app.browser.commands.Command.ScreenUnlock
import com.duckduckgo.app.browser.commands.Command.SendEmail
import com.duckduckgo.app.browser.commands.Command.SendResponseToJs
import com.duckduckgo.app.browser.commands.Command.SendSms
import com.duckduckgo.app.browser.commands.Command.SetBrowserBackground
import com.duckduckgo.app.browser.commands.Command.SetContentAllowsSwipeToRefresh
import com.duckduckgo.app.browser.commands.Command.ShareLink
import com.duckduckgo.app.browser.commands.Command.ShowAppLinkPrompt
import com.duckduckgo.app.browser.commands.Command.ShowAutoconsentAnimation
import com.duckduckgo.app.browser.commands.Command.ShowBackNavigationHistory
import com.duckduckgo.app.browser.commands.Command.ShowDomainHasPermissionMessage
import com.duckduckgo.app.browser.commands.Command.ShowEditSavedSiteDialog
import com.duckduckgo.app.browser.commands.Command.ShowEmailProtectionChooseEmailPrompt
import com.duckduckgo.app.browser.commands.Command.ShowErrorWithAction
import com.duckduckgo.app.browser.commands.Command.ShowExistingImageOrCameraChooser
import com.duckduckgo.app.browser.commands.Command.ShowFaviconsPrompt
import com.duckduckgo.app.browser.commands.Command.ShowFileChooser
import com.duckduckgo.app.browser.commands.Command.ShowFireproofWebSiteConfirmation
import com.duckduckgo.app.browser.commands.Command.ShowFullScreen
import com.duckduckgo.app.browser.commands.Command.ShowImageCamera
import com.duckduckgo.app.browser.commands.Command.ShowKeyboard
import com.duckduckgo.app.browser.commands.Command.ShowPdfInTab
import com.duckduckgo.app.browser.commands.Command.ShowRemoveSearchSuggestionDialog
import com.duckduckgo.app.browser.commands.Command.ShowSSLError
import com.duckduckgo.app.browser.commands.Command.ShowSavedSiteAddedConfirmation
import com.duckduckgo.app.browser.commands.Command.ShowSitePermissionsDialog
import com.duckduckgo.app.browser.commands.Command.ShowSoundRecorder
import com.duckduckgo.app.browser.commands.Command.ShowUserCredentialSavedOrUpdatedConfirmation
import com.duckduckgo.app.browser.commands.Command.ShowVideoCamera
import com.duckduckgo.app.browser.commands.Command.ShowWarningMaliciousSite
import com.duckduckgo.app.browser.commands.Command.ShowWebContent
import com.duckduckgo.app.browser.commands.Command.ShowWebPageTitle
import com.duckduckgo.app.browser.commands.Command.ShowYouTubeShortcutPrompt
import com.duckduckgo.app.browser.commands.Command.ToggleReportFeedback
import com.duckduckgo.app.browser.commands.Command.UiLockChanged
import com.duckduckgo.app.browser.commands.Command.WebShareRequest
import com.duckduckgo.app.browser.commands.Command.WebViewCompatScreenLock
import com.duckduckgo.app.browser.commands.Command.WebViewCompatWebShareRequest
import com.duckduckgo.app.browser.commands.Command.WebViewError
import com.duckduckgo.app.browser.commands.NavigationCommand
import com.duckduckgo.app.browser.customtabs.CustomTabPixelNames
import com.duckduckgo.app.browser.customtabs.CustomTabsFeature
import com.duckduckgo.app.browser.defaultbrowsing.prompts.AdditionalDefaultBrowserPrompts
import com.duckduckgo.app.browser.duckchat.isEmptyDuckAiChat
import com.duckduckgo.app.browser.duckplayer.DUCK_PLAYER_FEATURE_NAME
import com.duckduckgo.app.browser.duckplayer.DUCK_PLAYER_PAGE_FEATURE_NAME
import com.duckduckgo.app.browser.duckplayer.DuckPlayerJSHelper
import com.duckduckgo.app.browser.errorpage.BadUrlErrorPageWideEvent
import com.duckduckgo.app.browser.favicon.FaviconFetchingFixFeature
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.favicon.FaviconSource.ImageFavicon
import com.duckduckgo.app.browser.favicon.FaviconSource.UrlFavicon
import com.duckduckgo.app.browser.history.NavigationHistoryAdapter.NavigationHistoryListener
import com.duckduckgo.app.browser.httperrors.HttpCodeSiteErrorHandler
import com.duckduckgo.app.browser.httperrors.HttpErrorPixelName
import com.duckduckgo.app.browser.httperrors.HttpErrorPixels
import com.duckduckgo.app.browser.httperrors.StringSiteErrorHandler
import com.duckduckgo.app.browser.logindetection.FireproofDialogsEventHandler
import com.duckduckgo.app.browser.logindetection.FireproofDialogsEventHandler.Event
import com.duckduckgo.app.browser.logindetection.LoginDetected
import com.duckduckgo.app.browser.logindetection.NavigationAwareLoginDetector
import com.duckduckgo.app.browser.logindetection.NavigationEvent
import com.duckduckgo.app.browser.menu.BrowserMenuAcknowledgement
import com.duckduckgo.app.browser.menu.BrowserMenuHighlight
import com.duckduckgo.app.browser.menu.BrowserViewMode
import com.duckduckgo.app.browser.menu.VpnMenuStateProvider
import com.duckduckgo.app.browser.modals.NewTabPageModalPresenter
import com.duckduckgo.app.browser.modals.NewTabPageModalPresenterRegistry
import com.duckduckgo.app.browser.model.BasicAuthenticationCredentials
import com.duckduckgo.app.browser.model.BasicAuthenticationRequest
import com.duckduckgo.app.browser.model.LongPressTarget
import com.duckduckgo.app.browser.newtab.FavoritesQuickAccessAdapter
import com.duckduckgo.app.browser.omnibar.Omnibar
import com.duckduckgo.app.browser.omnibar.Omnibar.ViewMode
import com.duckduckgo.app.browser.omnibar.OmnibarEntryConverter
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.omnibar.QueryOrigin
import com.duckduckgo.app.browser.omnibar.QueryOrigin.FromAutocomplete
import com.duckduckgo.app.browser.omnibar.QueryUrlPredictor
import com.duckduckgo.app.browser.omnibar.toBrowserViewMode
import com.duckduckgo.app.browser.pageload.PageLoadFeature
import com.duckduckgo.app.browser.pageload.PageLoadWideEvent
import com.duckduckgo.app.browser.pdf.CachedFileDownloader
import com.duckduckgo.app.browser.pdf.InlinePdfHandler
import com.duckduckgo.app.browser.pdf.PdfDownloadResult
import com.duckduckgo.app.browser.pdf.PdfDownloadTooltipDataStore
import com.duckduckgo.app.browser.pdf.PdfPageContextRegistry
import com.duckduckgo.app.browser.pdf.PdfPixelName
import com.duckduckgo.app.browser.pdf.PdfRenderDecision
import com.duckduckgo.app.browser.progressbar.NavigationProgressState
import com.duckduckgo.app.browser.progressbar.ProgressBarUpgradeFeature
import com.duckduckgo.app.browser.refreshpixels.RefreshPixelSender
import com.duckduckgo.app.browser.returnsession.ReturnSessionLandingListener
import com.duckduckgo.app.browser.santize.NonHttpAppLinkChecker
import com.duckduckgo.app.browser.session.WebViewSessionStorage
import com.duckduckgo.app.browser.suggestredirect.SuggestRedirectEvaluator
import com.duckduckgo.app.browser.tabs.TabManager
import com.duckduckgo.app.browser.uilock.BROWSER_UI_LOCK_FEATURE_NAME
import com.duckduckgo.app.browser.uilock.BrowserUiLockFeature
import com.duckduckgo.app.browser.urlextraction.UrlExtractionListener
import com.duckduckgo.app.browser.viewstate.AccessibilityViewState
import com.duckduckgo.app.browser.viewstate.AutoCompleteViewState
import com.duckduckgo.app.browser.viewstate.BrowserViewState
import com.duckduckgo.app.browser.viewstate.CtaViewState
import com.duckduckgo.app.browser.viewstate.FindInPageViewState
import com.duckduckgo.app.browser.viewstate.GlobalLayoutViewState
import com.duckduckgo.app.browser.viewstate.GlobalLayoutViewState.Browser
import com.duckduckgo.app.browser.viewstate.GlobalLayoutViewState.Invalidated
import com.duckduckgo.app.browser.viewstate.HighlightableButton
import com.duckduckgo.app.browser.viewstate.LoadingViewState
import com.duckduckgo.app.browser.viewstate.OmnibarViewState
import com.duckduckgo.app.browser.viewstate.PrivacyShieldViewState
import com.duckduckgo.app.browser.viewstate.SavedSiteChangedViewState
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout.Action.LearnMore
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout.Action.LeaveSite
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout.Action.ReportError
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout.Action.VisitSite
import com.duckduckgo.app.browser.webview.SCAM_PROTECTION_LEARN_MORE_URL
import com.duckduckgo.app.browser.webview.SslWarningLayout.Action
import com.duckduckgo.app.cta.ui.BrokenSitePromptDialogCta
import com.duckduckgo.app.cta.ui.ContextualDaxDialogCta
import com.duckduckgo.app.cta.ui.Cta
import com.duckduckgo.app.cta.ui.CtaViewModel
import com.duckduckgo.app.cta.ui.DaxBubbleCta
import com.duckduckgo.app.cta.ui.DaxDuckAiEndBubbleCta
import com.duckduckgo.app.cta.ui.DaxDuckAiFireButtonContextualCta
import com.duckduckgo.app.cta.ui.DaxEndBubbleCta
import com.duckduckgo.app.cta.ui.DaxFireButtonContextualCta
import com.duckduckgo.app.cta.ui.DaxMainNetworkContextualCta
import com.duckduckgo.app.cta.ui.DaxNoTrackersContextualCta
import com.duckduckgo.app.cta.ui.DaxSerpContextualCta
import com.duckduckgo.app.cta.ui.DaxSiteSuggestionsContextualCta
import com.duckduckgo.app.cta.ui.DaxSubscriptionBubbleCta
import com.duckduckgo.app.cta.ui.DaxTrackersBlockedContextualCta
import com.duckduckgo.app.cta.ui.DaxTryASearchBubbleCta
import com.duckduckgo.app.cta.ui.DaxVisitSiteOptionsBubbleCta
import com.duckduckgo.app.cta.ui.SubscriptionPromoFlow
import com.duckduckgo.app.cta.ui.SubscriptionPromoModalCta
import com.duckduckgo.app.cta.ui.SyncAfterDeviceTransferBubbleCta
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.fire.fireproofwebsite.data.FireproofWebsiteEntity
import com.duckduckgo.app.fire.fireproofwebsite.data.FireproofWebsiteRepository
import com.duckduckgo.app.fire.fireproofwebsite.ui.AutomaticFireproofSetting.ALWAYS
import com.duckduckgo.app.fire.fireproofwebsite.ui.AutomaticFireproofSetting.ASK_EVERY_TIME
import com.duckduckgo.app.fire.store.TabVisitedSitesRepository
import com.duckduckgo.app.generalsettings.showonapplaunch.ShowOnAppLaunchOptionHandler
import com.duckduckgo.app.global.events.db.UserEventKey
import com.duckduckgo.app.global.events.db.UserEventsStore
import com.duckduckgo.app.global.model.MaliciousSiteStatus
import com.duckduckgo.app.global.model.PrivacyShield
import com.duckduckgo.app.global.model.Site
import com.duckduckgo.app.global.model.SiteFactory
import com.duckduckgo.app.global.model.domain
import com.duckduckgo.app.global.model.domainMatchesUrl
import com.duckduckgo.app.global.model.orderedTrackerBlockedEntities
import com.duckduckgo.app.location.data.LocationPermissionType
import com.duckduckgo.app.onboarding.CustomAiOnboardingStore
import com.duckduckgo.app.onboarding.OnboardingInputScreenLaunchTarget
import com.duckduckgo.app.onboarding.store.OnboardingStore
import com.duckduckgo.app.onboarding.ui.page.welcome.DownloadReasonSelection
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.pixels.AppPixelName.AUTOCOMPLETE_RESULT_DELETED
import com.duckduckgo.app.pixels.AppPixelName.AUTOCOMPLETE_RESULT_DELETED_DAILY
import com.duckduckgo.app.pixels.AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED
import com.duckduckgo.app.pixels.AppPixelName.AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED_DAILY
import com.duckduckgo.app.pixels.AppPixelName.ONBOARDING_SEARCH_CUSTOM
import com.duckduckgo.app.pixels.AppPixelName.ONBOARDING_VISIT_SITE_CUSTOM
import com.duckduckgo.app.pixels.AppPixelName.TAB_MANAGER_CLICKED_DAILY
import com.duckduckgo.app.pixels.duckchat.createWasUsedBeforePixelParams
import com.duckduckgo.app.privacy.db.NetworkLeaderboardDao
import com.duckduckgo.app.privacy.db.TrackerStatsWriter
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.statistics.api.StatisticsUpdater
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.surrogates.SurrogateResponse
import com.duckduckgo.app.tabs.model.DuckAiTabSessionRepository
import com.duckduckgo.app.tabs.model.TabAtomicOperations
import com.duckduckgo.app.tabs.model.TabEntity
import com.duckduckgo.app.tabs.model.TabPageContextRepository
import com.duckduckgo.app.tabs.model.TabRepository
import com.duckduckgo.app.tabs.store.TabStatsBucketing
import com.duckduckgo.app.trackerdetection.model.TrackingEvent
import com.duckduckgo.app.usage.search.SearchCountDao
import com.duckduckgo.app.youtubeshortcut.RealYouTubeShortcutPrompt.Companion.SHORTCUT_TITLE
import com.duckduckgo.app.youtubeshortcut.RealYouTubeShortcutPrompt.Companion.SHORTCUT_URL
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutExperimentMetrics
import com.duckduckgo.app.youtubeshortcut.YouTubeShortcutPrompt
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
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteDefaultSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteHistoryRelatedSuggestion.AutoCompleteHistorySuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteSearchSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteBookmarkSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion.AutoCompleteUrlSuggestion.AutoCompleteSwitchToTabSuggestion
import com.duckduckgo.browser.api.autocomplete.AutoCompleteSettings
import com.duckduckgo.browser.api.brokensite.BrokenSiteData
import com.duckduckgo.browser.api.brokensite.BrokenSiteData.ReportFlow.MENU
import com.duckduckgo.browser.api.brokensite.BrokenSiteData.ReportFlow.RELOAD_THREE_TIMES_WITHIN_20_SECONDS
import com.duckduckgo.browser.api.brokensite.BrokenSiteReportTriggerPlugin
import com.duckduckgo.browser.api.pdf.PdfPageContext
import com.duckduckgo.browser.api.pdf.PdfPageContextProvider
import com.duckduckgo.browser.api.webviewcompat.WebViewCompatWrapper
import com.duckduckgo.browser.api.wideevents.BrowserInteractionsPlugin
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.browser.ui.autocomplete.AutocompleteHistoryDeleteFeature
import com.duckduckgo.browser.ui.browsermenu.VpnMenuState
import com.duckduckgo.browser.ui.newtab.hatch.NewTabReturnHatchFeature
import com.duckduckgo.browser.ui.tabs.withoutInactive
import com.duckduckgo.browser.ui.urldisplay.AddressDisplayFormatter
import com.duckduckgo.browser.ui.urldisplay.UrlDisplayRepository
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.ui.tabs.SwipingTabsFeatureProvider
import com.duckduckgo.common.utils.AppUrl
import com.duckduckgo.common.utils.AppUrl.ParamKey.QUERY
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.CurrentTimeProvider
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.SingleLiveEvent
import com.duckduckgo.common.utils.baseHost
import com.duckduckgo.common.utils.device.DeviceInfo
import com.duckduckgo.common.utils.device.isTablet
import com.duckduckgo.common.utils.extensions.asLocationPermissionOrigin
import com.duckduckgo.common.utils.extensions.toTldPlusOneOrSelf
import com.duckduckgo.common.utils.formatters.time.DatabaseDateFormatter
import com.duckduckgo.common.utils.isMobileSite
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.common.utils.plugins.headers.CustomHeadersProvider
import com.duckduckgo.common.utils.toDesktopUri
import com.duckduckgo.contentscopescripts.api.ContentScopeScriptsSubscriptionEventPlugin
import com.duckduckgo.di.scopes.FragmentScope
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
import com.duckduckgo.duckchat.api.DuckAiPdfPageContext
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
import com.duckduckgo.feature.toggles.api.Toggle
import com.duckduckgo.history.api.NavigationHistory
import com.duckduckgo.inactivetabs.api.InactiveTabs
import com.duckduckgo.js.messaging.api.JsCallbackData
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.MALWARE
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.PHISHING
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed.SCAM
import com.duckduckgo.newtabpage.api.NtpAfterIdleManager
import com.duckduckgo.newtabpage.impl.pixels.NewTabPixels
import com.duckduckgo.privacy.config.api.AmpLinkInfo
import com.duckduckgo.privacy.config.api.AmpLinks
import com.duckduckgo.privacy.config.api.ContentBlocking
import com.duckduckgo.privacy.config.api.TrackingParameters
import com.duckduckgo.privacy.dashboard.api.PrivacyProtectionTogglePlugin
import com.duckduckgo.privacy.dashboard.api.PrivacyToggleOrigin
import com.duckduckgo.privacy.dashboard.api.ui.DashboardOpener
import com.duckduckgo.privacy.dashboard.api.ui.ToggleReports
import com.duckduckgo.promptscoordinator.api.NewTabPageModalTrigger
import com.duckduckgo.savedsites.api.SavedSitesRepository
import com.duckduckgo.savedsites.api.models.BookmarkFolder
import com.duckduckgo.savedsites.api.models.SavedSite
import com.duckduckgo.savedsites.api.models.SavedSite.Bookmark
import com.duckduckgo.savedsites.api.models.SavedSite.Favorite
import com.duckduckgo.savedsites.impl.SavedSitesPixelName
import com.duckduckgo.savedsites.impl.dialogs.EditSavedSiteDialogFragment.DeleteBookmarkListener
import com.duckduckgo.savedsites.impl.dialogs.EditSavedSiteDialogFragment.EditSavedSiteListener
import com.duckduckgo.serp.logos.api.SerpLogo
import com.duckduckgo.serp.logos.api.SerpLogos
import com.duckduckgo.site.permissions.api.SitePermissionsManager
import com.duckduckgo.site.permissions.api.SitePermissionsManager.LocationPermissionRequest
import com.duckduckgo.site.permissions.api.SitePermissionsManager.SitePermissionQueryResponse
import com.duckduckgo.site.permissions.api.SitePermissionsManager.SitePermissions
import com.duckduckgo.site.preferences.api.DesktopModeSettings
import com.duckduckgo.site.preferences.impl.RememberDesktopModeFeature
import com.duckduckgo.subscriptions.api.SUBSCRIPTIONS_FEATURE_NAME
import com.duckduckgo.subscriptions.api.Subscriptions
import com.duckduckgo.subscriptions.api.SubscriptionsJSHelper
import com.duckduckgo.sync.api.favicons.FaviconsFetchingPrompt
import com.duckduckgo.sync.api.setup.SyncUrlIdentifier
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.LogPriority.INFO
import logcat.LogPriority.VERBOSE
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import com.duckduckgo.duckchat.api.PageContextTrigger as Trigger
import com.duckduckgo.mobile.android.R as CommonR

private const val SCAM_PROTECTION_REPORT_ERROR_URL = "https://duckduckgo.com/malicious-site-protection/report-error?url="

@OptIn(ExperimentalCoroutinesApi::class)
@ContributesViewModel(FragmentScope::class)
class BrowserTabViewModel @Inject constructor(
    private val statisticsUpdater: StatisticsUpdater,
    private val queryUrlConverter: OmnibarEntryConverter,
    private val duckDuckGoUrlDetector: DuckDuckGoUrlDetector,
    private val siteFactory: SiteFactory,
    private val tabRepository: TabRepository,
    private val tabAtomicOperations: TabAtomicOperations,
    private val newTabReturnHatchFeature: NewTabReturnHatchFeature,
    private val userAllowListRepository: UserAllowListRepository,
    private val contentBlocking: ContentBlocking,
    private val networkLeaderboardDao: NetworkLeaderboardDao,
    private val savedSitesRepository: SavedSitesRepository,
    private val fireproofWebsiteRepository: FireproofWebsiteRepository,
    private val navigationAwareLoginDetector: NavigationAwareLoginDetector,
    private val autoComplete: AutoComplete,
    private val appSettingsPreferencesStore: SettingsDataStore,
    private val autoCompleteSettings: AutoCompleteSettings,
    private val longPressHandler: LongPressHandler,
    private val webViewSessionStorage: WebViewSessionStorage,
    private val specialUrlDetector: SpecialUrlDetector,
    private val faviconManager: FaviconManager,
    private val addToHomeCapabilityDetector: AddToHomeCapabilityDetector,
    private val ctaViewModel: CtaViewModel,
    private val searchCountDao: SearchCountDao,
    private val pixel: Pixel,
    private val dispatchers: DispatcherProvider,
    private val userEventsStore: UserEventsStore,
    private val fileDownloader: FileDownloader,
    private val fireproofDialogsEventHandler: FireproofDialogsEventHandler,
    private val emailManager: EmailManager,
    private val accessibilitySettingsDataStore: AccessibilitySettingsDataStore,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val appLinksHandler: AppLinksHandler,
    private val ampLinks: AmpLinks,
    private val trackingParameters: TrackingParameters,
    private val downloadCallback: DownloadStateListener,
    private val settingsDataStore: SettingsDataStore,
    private val urlDisplayRepository: UrlDisplayRepository,
    private val autofillCapabilityChecker: AutofillCapabilityChecker,
    private val adClickManager: AdClickManager,
    private val autofillFireproofDialogSuppressor: AutofillFireproofDialogSuppressor,
    private val automaticSavedLoginsMonitor: AutomaticSavedLoginsMonitor,
    private val device: DeviceInfo,
    private val sitePermissionsManager: SitePermissionsManager,
    private val cameraHardwareChecker: CameraHardwareChecker,
    private val androidBrowserConfig: AndroidBrowserConfigFeature,
    private val customTabsFeature: CustomTabsFeature,
    private val appLinkFeature: AppLinkFeature,
    private val faviconsFetchingPrompt: FaviconsFetchingPrompt,
    private val subscriptions: Subscriptions,
    private val sslCertificatesFeature: SSLCertificatesFeature,
    private val bypassedSSLCertificatesRepository: BypassedSSLCertificatesRepository,
    private val userBrowserProperties: UserBrowserProperties,
    private val history: NavigationHistory,
    private val newTabPixels: Lazy<NewTabPixels>, // Lazy to construct the instance and deps only when actually sending the pixel
    private val httpErrorPixels: Lazy<HttpErrorPixels>,
    private val duckPlayer: DuckPlayer,
    private val duckChat: DuckChat,
    private val duckAiHostProvider: DuckAiHostProvider,
    private val syncUrlIdentifier: SyncUrlIdentifier,
    private val duckAiFeatureState: DuckAiFeatureState,
    private val duckChatInputModeState: DuckChatInputModeState,
    private val duckPlayerJSHelper: DuckPlayerJSHelper,
    private val refreshPixelSender: RefreshPixelSender,
    private val privacyProtectionTogglePlugin: PluginPoint<PrivacyProtectionTogglePlugin>,
    private val showOnAppLaunchOptionHandler: ShowOnAppLaunchOptionHandler,
    private val customHeadersProvider: CustomHeadersProvider,
    private val toggleReports: ToggleReports,
    private val brokenSitePrompt: BrokenSitePrompt,
    private val tabStatsBucketing: TabStatsBucketing,
    private val additionalDefaultBrowserPrompts: AdditionalDefaultBrowserPrompts,
    private val swipingTabsFeature: SwipingTabsFeatureProvider,
    private val siteErrorHandler: StringSiteErrorHandler,
    private val siteHttpErrorHandler: HttpCodeSiteErrorHandler,
    private val subscriptionsJSHelper: SubscriptionsJSHelper,
    private val duckChatJSHelper: DuckChatJSHelper,
    private val tabManager: TabManager,
    private val addressDisplayFormatter: AddressDisplayFormatter,
    private val nonHttpAppLinkChecker: NonHttpAppLinkChecker,
    private val vpnMenuStateProvider: VpnMenuStateProvider,
    private val webViewCompatWrapper: WebViewCompatWrapper,
    private val addressBarTrackersAnimationManager: AddressBarTrackersAnimationManager,
    private val autoconsentPixelManager: AutoconsentPixelManager,
    private val omnibarRepository: OmnibarRepository,
    private val contentScopeScriptsSubscriptionEventPluginPoint: PluginPoint<ContentScopeScriptsSubscriptionEventPlugin>,
    private val pageContextJSHelper: PageContextJSHelper,
    private val tabPageContextRepository: TabPageContextRepository,
    private val syncStatusChangedObserver: SyncStatusChangedObserver,
    private val promoRecordObserver: PromoRecordObserver,
    private val serpLogos: SerpLogos,
    private val tabVisitedSitesRepository: TabVisitedSitesRepository,
    private val pageLoadWideEvent: PageLoadWideEvent,
    private val queryUrlPredictor: QueryUrlPredictor,
    private val browserUiLockFeature: BrowserUiLockFeature,
    private val progressBarUpgradeFeature: ProgressBarUpgradeFeature,
    private val faviconFetchingFixFeature: FaviconFetchingFixFeature,
    private val ntpAfterIdleManager: NtpAfterIdleManager,
    private val returnSessionLandingListener: ReturnSessionLandingListener,
    private val browserInteractionsPlugins: PluginPoint<BrowserInteractionsPlugin>,
    private val duckAiTabSessionRepository: DuckAiTabSessionRepository,
    private val browserRefreshTriggerPlugins: PluginPoint<BrowserRefreshTriggerPlugin>,
    private val brokenSiteReportTriggerPlugins: PluginPoint<BrokenSiteReportTriggerPlugin>,
    private val inlinePdfHandler: InlinePdfHandler,
    private val pdfPageContextProvider: PdfPageContextProvider,
    private val pdfPageContextRegistry: PdfPageContextRegistry,
    private val pdfPageContextResolver: DuckAiPdfPageContext,
    private val pdfDownloadTooltipDataStore: PdfDownloadTooltipDataStore,
    private val cachedFileDownloader: CachedFileDownloader,
    private val newDownloadState: NewDownloadState,
    private val downloadsRepository: DownloadsRepository,
    private val onboardingStore: OnboardingStore,
    private val autocompleteHistoryDeleteFeature: AutocompleteHistoryDeleteFeature,
    private val customAiOnboardingStore: CustomAiOnboardingStore,
    private val onboardingInputScreenLaunchTarget: OnboardingInputScreenLaunchTarget,
    private val browserMode: BrowserMode,
    private val desktopModeSettings: DesktopModeSettings,
    private val rememberDesktopModeFeature: RememberDesktopModeFeature,
    private val adBlockingOmnibarAnimationProvider: AdBlockingOmnibarAnimationProvider,
    private val newTabPageModalPresenterRegistry: NewTabPageModalPresenterRegistry,
    private val newTabPageModalTrigger: NewTabPageModalTrigger,
    private val suggestRedirectEvaluator: SuggestRedirectEvaluator,
    private val badUrlErrorPageWideEvent: BadUrlErrorPageWideEvent,
    private val duckAiSessionCallback: DuckAiSessionCallback,
    private val duckAiEntryCallback: Lazy<DuckAiEntryCallback>,
    private val browserMenuAcknowledgement: BrowserMenuAcknowledgement,
    private val browserMenuHighlight: BrowserMenuHighlight,
    private val currentTimeProvider: CurrentTimeProvider,
    private val trackerStatsWriter: TrackerStatsWriter,
    private val suggestQueryTimingProvider: SuggestQueryTimingProvider,
    private val youTubeShortcutPrompt: YouTubeShortcutPrompt,
    private val youTubeShortcutExperimentMetrics: YouTubeShortcutExperimentMetrics,
    private val duckAiAskActions: DuckAiAskActions,
    private val warningPageCallbackGuardFeature: WarningPageCallbackGuardFeature,
    private val pageLoadFeature: PageLoadFeature,
    private val inactiveTabs: InactiveTabs,
) : ViewModel(),
    WebViewClientListener,
    EditSavedSiteListener,
    DeleteBookmarkListener,
    UrlExtractionListener,
    NavigationHistoryListener,
    NewTabPageModalPresenter {
    private var buildingSiteFactoryJob: Job? = null
    private var pendingVoiceSessionEndJob: Job? = null
    private var openChatRequestsJob: Job? = null
    private var localModelEventsJob: Job? = null
    private var browserMenuHighlightJob: Job? = null
    private val browserMenuViewMode = MutableStateFlow(BrowserViewMode.Browser)
    private var lastAutoCompleteState: AutoCompleteViewState? = null

    // Map<String, Map<String, JavaScriptReplyProxy>>() = Map<Origin, Map<location.href, JavaScriptReplyProxy>>()
    private val fixedReplyProxyMap = mutableMapOf<String, Map<String, JavaScriptReplyProxy>>()

    data class FileChooserRequestedParams(
        val filePickingMode: Int,
        val acceptMimeTypes: List<String>,
    )

    val autoCompleteViewState: MutableLiveData<AutoCompleteViewState> = MutableLiveData()
    val browserViewState: MutableLiveData<BrowserViewState> = MutableLiveData()
    val globalLayoutState: MutableLiveData<GlobalLayoutViewState> = MutableLiveData()
    val loadingViewState: MutableLiveData<LoadingViewState> = MutableLiveData()
    val omnibarViewState: MutableLiveData<OmnibarViewState> = MutableLiveData()
    val findInPageViewState: MutableLiveData<FindInPageViewState> = MutableLiveData()
    val accessibilityViewState: MutableLiveData<AccessibilityViewState> = MutableLiveData()
    val ctaViewState: MutableLiveData<CtaViewState> = MutableLiveData()
    var siteLiveData: MutableLiveData<Site> = MutableLiveData()
    val privacyShieldViewState: MutableLiveData<PrivacyShieldViewState> = MutableLiveData()
    val areFavoritesDisplayed =
        savedSitesRepository
            .getFavorites()
            .map { it.isNotEmpty() }
            .stateIn(viewModelScope, SharingStarted.Lazily, false)

    // if navigating from home, want to know if a site was loaded previously to decide whether to reset WebView
    private var returnedHomeAfterSiteLoaded = false

    // The page behind a malicious site warning may only show after the user picks Visit Site; a late onPageStarted must not reveal it
    private var maliciousSiteVisitAccepted = false

    private var onboardingCompletionPromoPending = false
    var skipHome = false
    var hasCtaBeenShownForCurrentPage: AtomicBoolean = AtomicBoolean(false)

    @VisibleForTesting
    internal var suppressDuckAiOnboardingCta = false
    private var duckAiOnboardingCtaUnblockJob: Job? = null
    val tabs: LiveData<List<TabEntity>> = tabRepository.liveTabs

    // Started eagerly so that the count is already known when the native input opens.
    val activeTabCount: StateFlow<Int> = tabRepository.flowTabs.withoutInactive(inactiveTabs)
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = 0)
    val liveSelectedTab: LiveData<TabEntity> = tabRepository.liveSelectedTab
    val command: SingleLiveEvent<Command> = SingleLiveEvent()
    private var refreshOnViewVisible = MutableStateFlow(true)
    val hiddenIds = MutableStateFlow(HiddenBookmarksIds())

    private var activeExperiments: List<Toggle>? = null

    private val _subscriptionEventDataChannel = Channel<SubscriptionEventData>(capacity = Channel.BUFFERED)
    val subscriptionEventDataFlow: Flow<SubscriptionEventData> = _subscriptionEventDataChannel.receiveAsFlow()

    // DuckChat replies can be held open for a long time (the edit screen suspends this reply until the
    // user submits or cancels) while the fragment is stopped, so this can't share the single-slot
    // command LiveData: a command set while stopped would overwrite the pending reply and lose it.
    private val _duckChatJsResponseChannel = Channel<JsCallbackData>(capacity = Channel.BUFFERED)
    val duckChatJsResponseFlow: Flow<JsCallbackData> = _duckChatJsResponseChannel.receiveAsFlow()

    data class HiddenBookmarksIds(
        val favorites: List<String> = emptyList(),
        val bookmarks: List<String> = emptyList(),
    )

    /*
      Used to prevent autofill credential picker from automatically showing
      Useful if user has done something that would result in a strange UX to then show the picker
      This only prevents against automatically showing; if the user taps on an autofill field directly, the dialog can still show
     */

    val url: String?
        get() = site?.url

    fun isOnSearchResultsPage(): Boolean = url?.let { duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(it) } == true

    val title: String?
        get() = site?.title

    private var locationPermissionRequest: LocationPermissionRequest? = null
    private val locationPermissionMessages: MutableMap<String, Boolean> = mutableMapOf()
    private val locationPermissionSession: MutableMap<String, LocationPermissionType> = mutableMapOf()

    @VisibleForTesting
    internal val autoCompleteStateFlow = MutableStateFlow("")

    /**
     * Always-on autocomplete pipeline tied to the omnibar's text. Kept in sync with the
     * omnibar via [onOmnibarTextRendered] so the native-input widget can restore the
     * omnibar's autocomplete results when it closes — even if in-widget typing temporarily
     * overwrote [autoCompleteStateFlow].
     */
    private val omnibarTextStateFlow = MutableStateFlow("")

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    internal val omnibarAutocompleteCache: StateFlow<AutoCompleteResult> =
        omnibarTextStateFlow
            .debounce(300)
            .distinctUntilChanged()
            .flatMapLatest { query ->
                // Skip page URLs — omnibarViewState emits on every navigation, and
                // running the fetch against full URLs would be both wasteful and
                // wrong (the autocomplete API expects user-typed queries).
                val isQueryLike = query.isNotBlank() &&
                    !UriString.isWebUrl(query) &&
                    !duckPlayer.isDuckPlayerUri(query)
                if (!isQueryLike || !autoCompleteSettings.autoCompleteSuggestionsEnabled) {
                    flowOf(AutoCompleteResult(query, emptyList()))
                } else {
                    // Catch inside flatMapLatest so a failed fetch only drops this query's
                    // result — without it, .catch + stateIn(Eagerly) would terminate the
                    // pipeline for the ViewModel's lifetime (no equivalent of the existing
                    // pipeline's ConflatedJob restart).
                    autoComplete.autoComplete(query)
                        .catch { t ->
                            logcat(WARN) { "Failed to get omnibar autocomplete: ${t.asLog()}" }
                            emit(AutoCompleteResult(query, emptyList()))
                        }
                }
            }
            .flowOn(dispatchers.io())
            .stateIn(viewModelScope, SharingStarted.Eagerly, AutoCompleteResult("", emptyList()))

    private val fireproofWebsiteState: LiveData<List<FireproofWebsiteEntity>> = fireproofWebsiteRepository.getFireproofWebsites()

    private enum class PulseCtaEffect { FORCE, SUPPRESS, DEFAULT }

    @ExperimentalCoroutinesApi
    @FlowPreview
    private val showPulseAnimation: LiveData<Boolean> =
        combine(
            ctaViewState.asFlow().map { state ->
                when {
                    // The trackers dialog points at the privacy shield; a fire pulse would compete.
                    state.cta is DaxTrackersBlockedContextualCta -> PulseCtaEffect.SUPPRESS
                    state.cta is DaxDuckAiFireButtonContextualCta -> PulseCtaEffect.FORCE
                    else -> PulseCtaEffect.DEFAULT
                }
            }.distinctUntilChanged(),
            ctaViewModel.showFireButtonPulseAnimation,
        ) { ctaEffect, showPulseAnimation ->
            when (ctaEffect) {
                PulseCtaEffect.SUPPRESS -> false
                PulseCtaEffect.FORCE -> true
                PulseCtaEffect.DEFAULT -> showPulseAnimation
            }
        }.asLiveData(context = viewModelScope.coroutineContext)

    private var autoCompleteJob = ConflatedJob()

    private val suggestQueryTiming: SuggestQueryTiming? by lazy { suggestQueryTimingProvider.timing() }

    // Set by the first keystroke after the search input opens or is cleared; phase 1 of [suggestQueryTiming] counts from it.
    @Volatile
    private var autoCompleteSessionStartedAtMillis: Long? = null

    // Text the search input opened with: setting it is not the user typing, so it doesn't start a session.
    private var autoCompleteSessionPrefill: String = ""

    private var serpLogoJob = ConflatedJob()
    private var favouriteSerpLogoUrl: String? = null
    private var pdfDownloadJob = ConflatedJob()
    private var suggestRedirectJob = ConflatedJob()
    private val askDuckAiJob = ConflatedJob()

    private var site: Site? = null
        set(value) {
            field = value
            viewModelScope.launch(dispatchers.io()) {
                siteErrorHandler.assignErrorsAndClearCache(value)
                siteHttpErrorHandler.assignErrorsAndClearCache(value)
            }
        }

    @Volatile
    private var batchRequestSiteUpdates = false
    private val siteUpdateSignal = Channel<Unit>(Channel.CONFLATED)

    @VisibleForTesting
    internal var previousUrl: String? = null
    private lateinit var tabId: String

    private var inputModeTarget: InputMode? = null
    private var webNavigationState: WebNavigationState? = null
    private var httpsUpgraded = false
    private var adBlockingAnimationClaimed = false
    private var pendingAdBlockingAnimation: PendingAdBlockingBadge? = null
    private var adBlockingAnimationJob: Job? = null

    private var adBlockingNavToken = 0
    private val browserStateModifier = BrowserStateModifier()
    private var faviconPrefetchJob: Job? = null
    private var faviconRequestedForDomain: String? = null
    private var deferredBlankSite: Job? = null
    private var accessibilityObserver: Job? = null
    private var isProcessingTrackingLink = false
    private var isLinkOpenedInNewTab = false

    // Needed for PageLoadWideEvent: it identifies which page load the progress events belong to.
    private var pageLoadNavigationId: Long? = null
    private var isDuckAiContextualSheetVisible = false
    private var hasExitedFixedProgress = false
    private var navigationState = NavigationProgressState()

    private var allowlistRefreshTriggerJob: Job? = null
    private var refreshTriggerJob: Job? = null
    private var challengeHoldCutoffJob: Job? = null
    private var brokenSiteReportTriggerJob: Job? = null

    /** Non-null while this tab is displayed inside a Custom Tab. [clientPackage] is the verified
     * calling package (when known), used by [handleAppLink]'s trusted-caller launch carve-out.
     * [referrerPackage] is the best-effort, non-verified android-app:// referrer, used only for links back to the
     * caller (skipping confirmation prompts, or overriding "Never" in Open Links in Apps), never the launch carve-out. */
    private data class CustomTabContext(val clientPackage: String?, val referrerPackage: String?)
    private var customTab: CustomTabContext? = null

    /**
     * Package of the app that opened this regular tab through a VIEW intent; cleared once a handoff back to it happens.
     */
    private var plainTabLaunchingApp: String? = null

    private var alreadyShownKeyboard: Boolean = false
    private var pendingDuckChatAuthUpdate: Boolean = false

    private val pdfDownloadCommandFlow = MutableSharedFlow<DownloadCommand>(extraBufferCapacity = 1)

    private val isFullUrlEnabled = urlDisplayRepository.isFullUrlEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true,
        )

    private val fireproofWebsitesObserver =
        Observer<List<FireproofWebsiteEntity>> {
            browserViewState.value = currentBrowserViewState().copy(isFireproofWebsite = isFireproofWebsite())
        }

    private val fireproofDialogEventObserver =
        Observer<Event> { event ->
            command.value =
                when (event) {
                    is Event.AskToDisableLoginDetection -> AskToDisableLoginDetection
                    is Event.FireproofWebSiteSuccess -> ShowFireproofWebSiteConfirmation(event.fireproofWebsiteEntity)
                }
        }

    @ExperimentalCoroutinesApi
    private val fireButtonAnimation =
        Observer<Boolean> { shouldShowAnimation ->
            logcat(INFO) { "shouldShowAnimation $shouldShowAnimation" }
            if (currentBrowserViewState().fireButton is HighlightableButton.Visible) {
                browserViewState.value = currentBrowserViewState().copy(fireButton = HighlightableButton.Visible(highlighted = shouldShowAnimation))
            }

            if (shouldShowAnimation) {
                registerAndScheduleDismissAction()
            }
        }

    private var errorPagePendingDismissal = false

    private fun registerAndScheduleDismissAction() {
        viewModelScope.launch(dispatchers.io()) {
            val fireButtonHighlightedEvent = userEventsStore.getUserEvent(UserEventKey.FIRE_BUTTON_HIGHLIGHTED)
            if (fireButtonHighlightedEvent == null) {
                userEventsStore.registerUserEvent(UserEventKey.FIRE_BUTTON_HIGHLIGHTED)
            }
            val pulseElapsedTime = System.currentTimeMillis() - (fireButtonHighlightedEvent?.timestamp ?: System.currentTimeMillis())
            val pulsePendingTime = ONE_HOUR_IN_MS - pulseElapsedTime
            delay(pulsePendingTime)
            ctaViewModel.dismissPulseAnimation()
        }
    }

    private val loginDetectionObserver =
        Observer<LoginDetected> { loginEvent ->
            logcat(INFO) { "LoginDetection for $loginEvent" }

            // Fireproofing is not applicable in Fire mode, so never offer to fireproof on login.
            if (browserMode == BrowserMode.FIRE) return@Observer

            viewModelScope.launch(dispatchers.io()) {
                val canPromptAboutFireproofing = !autofillFireproofDialogSuppressor.isAutofillPreventingFireproofPrompts()

                if (!isFireproofWebsite(loginEvent.forwardedToDomain)) {
                    withContext(dispatchers.main()) {
                        val showAutomaticFireproofDialog =
                            settingsDataStore.automaticFireproofSetting == ASK_EVERY_TIME && settingsDataStore.showAutomaticFireproofDialog
                        when {
                            showAutomaticFireproofDialog -> {
                                if (canPromptAboutFireproofing) {
                                    command.value = AskToAutomateFireproofWebsite(FireproofWebsiteEntity(loginEvent.forwardedToDomain))
                                }
                            }

                            settingsDataStore.automaticFireproofSetting == ALWAYS ->
                                fireproofDialogsEventHandler.onUserConfirmedFireproofDialog(loginEvent.forwardedToDomain)

                            else -> {
                                if (canPromptAboutFireproofing) {
                                    command.value = AskToFireproofWebsite(FireproofWebsiteEntity(loginEvent.forwardedToDomain))
                                }
                            }
                        }
                    }
                }
            }
        }

    init {
        initializeViewStates()

        fireproofWebsiteState.observeForever(fireproofWebsitesObserver)
        fireproofDialogsEventHandler.event.observeForever(fireproofDialogEventObserver)
        navigationAwareLoginDetector.loginEventLiveData.observeForever(loginDetectionObserver)
        showPulseAnimation.observeForever(fireButtonAnimation)

        observeSyncStatusChangesForDuckChat()
        observeSubscriptionChangesForDuckChat()
        observePromoRecordChangesForDuckChat()

        tabRepository.childClosedTabs
            .onEach { closedTab ->
                if (this@BrowserTabViewModel::tabId.isInitialized && tabId == closedTab) {
                    command.value = ChildTabClosed
                }
            }.launchIn(viewModelScope)

        emailManager
            .signedInFlow()
            .onEach { isSignedIn ->
                browserViewState.value = currentBrowserViewState().copy(isEmailSignedIn = isSignedIn)
                command.value = EmailSignEvent
            }.launchIn(viewModelScope)

        observeAccessibilitySettings()
        observeRefreshTriggers()
        observeBrokenSiteReportTriggers()

        savedSitesRepository
            .getFavorites()
            .combine(hiddenIds) { favorites, hiddenIds ->
                favorites.filter { it.id !in hiddenIds.favorites }
            }.flowOn(dispatchers.io())
            .onEach { filteredFavourites ->
                withContext(dispatchers.main()) {
                    val favorites = filteredFavourites.map { FavoritesQuickAccessAdapter.QuickAccessFavorite(it) }
                    autoCompleteViewState.value = currentAutoCompleteViewState().copy(favorites = favorites)
                    val favorite = filteredFavourites.firstOrNull { it.url == url }
                    browserViewState.value = currentBrowserViewState().copy(favorite = favorite)
                }
            }.launchIn(viewModelScope)

        savedSitesRepository
            .getBookmarks()
            .flowOn(dispatchers.io())
            .combine(hiddenIds) { bookmarks, hiddenIds ->
                bookmarks.filter { it.id !in hiddenIds.bookmarks }
            }.map { bookmarks ->
                val bookmark = bookmarks.firstOrNull { it.url == url }
                val isFavorite = currentBrowserViewState().favorite != null
                browserViewState.value = currentBrowserViewState().copy(bookmark = bookmark?.copy(isFavorite = isFavorite))
            }.flowOn(dispatchers.main())
            .launchIn(viewModelScope)

        duckPlayer
            .observeUserPreferences()
            .onEach { preferences ->
                command.value = duckPlayerJSHelper.userPreferencesUpdated(preferences)
            }.flowOn(dispatchers.main())
            .launchIn(viewModelScope)

        vpnMenuStateProvider
            .getVpnMenuState()
            .onEach { vpnMenuState ->
                browserViewState.value = currentBrowserViewState().copy(vpnMenuState = vpnMenuState)
            }.flowOn(dispatchers.main())
            .launchIn(viewModelScope)

        serpLogos.favouriteSerpEasterEggLogoUrlFlow
            .flowOn(dispatchers.io())
            .onEach { favouriteUrl ->
                favouriteSerpLogoUrl = favouriteUrl
                val currentUrl = url
                if (currentUrl != null && duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(currentUrl)) {
                    if (favouriteUrl != null) {
                        // Favourite is set - show it
                        omnibarViewState.value =
                            currentOmnibarViewState().copy(serpLogo = SerpLogo.EasterEgg(logoUrl = favouriteUrl, isFavourite = true))
                    } else {
                        // Favourite was cleared - show Dax (Normal logo)
                        omnibarViewState.value = currentOmnibarViewState().copy(serpLogo = SerpLogo.Normal)
                    }
                }
            }
            .launchIn(viewModelScope)

        additionalDefaultBrowserPrompts.showSetAsDefaultPopupMenuItem
            .onEach {
                browserViewState.value = currentBrowserViewState().copy(showSelectDefaultBrowserMenuItem = it)
            }.launchIn(viewModelScope)

        isFullUrlEnabled
            .onEach {
                command.value = Command.RefreshOmnibar
            }
            .launchIn(viewModelScope)

        pageLoadFeature.batchRequestSiteUpdates().enabled()
            .onEach { batchRequestSiteUpdates = it }
            .launchIn(viewModelScope)

        // Reports arriving during a publication or its delay collapse into one trailing publication.
        viewModelScope.launch(dispatchers.main()) {
            for (signal in siteUpdateSignal) {
                publishSiteUpdate()
                delay(SITE_UPDATE_INTERVAL)
            }
        }
    }

    fun loadData(
        tabId: String,
        initialUrl: String?,
        skipHome: Boolean,
        isExternal: Boolean,
        inputModeTarget: InputMode? = null,
    ) {
        this.tabId = tabId
        this.skipHome = skipHome
        this.inputModeTarget = inputModeTarget
        siteLiveData = tabRepository.retrieveSiteData(tabId)
        site = siteLiveData.value

        observePendingVoiceSessionEnd(tabId)
        observeOpenChatRequests(tabId)
        observeBrowserMenuHighlight(tabId)
        observeLocalModelEvents(tabId)

        initialUrl?.let {
            // initialUrl is the previousUrl from previous session unless it's launched from an external app
            if (androidBrowserConfig.disableTrackerAnimationOnRestart().isEnabled() && !isExternal) {
                previousUrl = it
            }
            buildSiteFactory(it, stillExternal = isExternal)
            // Detect the duck.ai onboarding flow as early as possible so the omnibar is locked
            enterDuckAiOnboardingFlowIfApplicable(it.toUri())
        }
    }

    private fun enterDuckAiOnboardingFlowIfApplicable(uri: Uri?) {
        if (uri == null) return
        if (currentBrowserViewState().isOmnibarLockedForOnboarding) return
        if (!duckChat.isDuckChatUrl(uri)) return
        if (uri.getQueryParameter("flow") != "mobile-app-onboarding") return

        // Delay showing onboarding CTA until FE finishes generating response to initial prompt.
        // Fallback timer is armed from pageFinished once duck.ai actually loads.
        suppressDuckAiOnboardingCta = true
        browserViewState.value = currentBrowserViewState().copy(isOmnibarLockedForOnboarding = true)
    }

    fun onBrowserMenuViewModeChanged(mode: BrowserViewMode) {
        browserMenuViewMode.value = mode
    }

    private fun observeBrowserMenuHighlight(tabId: String) {
        browserMenuHighlightJob?.cancel()
        browserMenuHighlightJob = browserMenuViewMode
            .flatMapLatest { mode -> browserMenuHighlight.shouldShowHighlight(tabId, mode) }
            .distinctUntilChanged()
            .onEach { highlight ->
                browserViewState.value = currentBrowserViewState().copy(showBrowserMenuHighlight = highlight)
            }
            .launchIn(viewModelScope)
    }

    private fun observePendingVoiceSessionEnd(tabId: String) {
        pendingVoiceSessionEndJob?.cancel()
        pendingVoiceSessionEndJob = viewModelScope.launch {
            duckChat.observeTriggerVoiceChatSessionEnd()
                .filter { it == tabId }
                .collect {
                    val event = duckChatJSHelper.onNativeAction(NativeAction.END_VOICE_SESSION)
                    _subscriptionEventDataChannel.send(event)
                }
        }
    }

    private fun observeOpenChatRequests(tabId: String) {
        openChatRequestsJob?.cancel()
        openChatRequestsJob = viewModelScope.launch {
            duckChatJSHelper.handleOpenChatRequests(
                tabId = tabId,
                push = { _subscriptionEventDataChannel.send(it) },
                loadUrl = { url -> command.value = NavigationCommand.Navigate(url, getUrlHeaders(url)) },
            )
        }
    }

    private fun observeLocalModelEvents(tabId: String) {
        localModelEventsJob?.cancel()
        localModelEventsJob = duckChatJSHelper.localModelEvents(tabId, contextual = false)
            .onEach { _subscriptionEventDataChannel.send(it) }
            .launchIn(viewModelScope)
    }

    fun setIsCustomTab(isCustomTab: Boolean, clientPackage: String? = null, referrerPackage: String? = null) {
        this.customTab = if (isCustomTab) CustomTabContext(clientPackage, referrerPackage) else null
    }

    fun setLaunchingAppPackage(packageName: String?) {
        plainTabLaunchingApp = packageName
    }

    private fun plainTabTrustedCaller(): String? =
        plainTabLaunchingApp.takeIf { customTab == null && appLinkFeature.plainTabTrustedCaller().isEnabled() }

    fun onViewReady() {
        // Navigation is handled by restoreWebViewState in onViewStateRestored: it either
        // restores the persisted WebView session or falls back to navigating to TabEntity.url.
    }

    fun onViewRecreated() {
        observeAccessibilitySettings()
        observeRefreshTriggers()
        observeBrokenSiteReportTriggers()
    }

    fun observeAccessibilitySettings() {
        // Applies the current text size to the WebView. Reloading on a change is handled separately by
        // AccessibilityRefreshTriggerPlugin via observeRefreshTriggers().
        accessibilityObserver?.cancel()
        accessibilityObserver =
            accessibilitySettingsDataStore
                .settingsFlow()
                .onEach { settings ->
                    accessibilityViewState.value = currentAccessibilityViewState().copy(fontSize = settings.fontSize)
                }.launchIn(viewModelScope)
    }

    fun observeRefreshTriggers() {
        refreshTriggerJob?.cancel()
        refreshTriggerJob = browserRefreshTriggerPlugins.getPlugins()
            .map { plugin ->
                plugin.observeRefreshRequests()
                    .catch { logcat(WARN) { "Refresh trigger failed: ${it.asLog()}" } }
            }
            .merge()
            .debounce(REFRESH_TRIGGER_DEBOUNCE_MILLIS)
            .flatMapLatest { refreshOnViewVisible.asStateFlow().filter { it }.take(1) }
            .onEach { command.value = NavigationCommand.Refresh }
            .launchIn(viewModelScope)
    }

    fun observeBrokenSiteReportTriggers() {
        brokenSiteReportTriggerJob?.cancel()
        brokenSiteReportTriggerJob = brokenSiteReportTriggerPlugins.getPlugins()
            .map { plugin ->
                plugin.observeReportRequests()
                    .catch { logcat(WARN) { "Broken site report trigger failed: ${it.asLog()}" } }
            }
            .merge()
            // The trigger flow fires in every tab's ViewModel; only the visible tab should report.
            .filter { refreshOnViewVisible.value }
            .onEach { reportFlow -> onBrokenSiteSelected(reportFlow) }
            .launchIn(viewModelScope)
    }

    private fun observeSyncStatusChangesForDuckChat() {
        syncStatusChangedObserver.syncStatusChangedEvents
            .onEach { payload ->
                // Only send sync status events when viewing duck.ai
                val currentUrl = url
                if (currentUrl != null && duckChat.isDuckChatUrl(currentUrl.toUri())) {
                    withContext(dispatchers.main()) {
                        val event = SubscriptionEventData(
                            featureName = DUCK_CHAT_FEATURE_NAME,
                            subscriptionName = "submitSyncStatusChanged",
                            params = payload,
                        )
                        _subscriptionEventDataChannel.trySend(event)
                        logcat { "DuckChat-Sync: sent sync status event from BrowserTabViewModel $payload" }
                    }
                }
            }
            .flowOn(dispatchers.io())
            .launchIn(viewModelScope)
    }

    private fun observeSubscriptionChangesForDuckChat() {
        subscriptions.getSubscriptionStatusFlow()
            .map { status -> Pair(status, subscriptions.getAccessToken()) }
            .distinctUntilChanged()
            .onEach { _ ->
                if (!androidBrowserConfig.refreshDuckAiOnSubscriptionChanges().isEnabled()) return@onEach

                // Only send subscription auth events when viewing duck.ai
                val currentUrl = url
                if (currentUrl != null && duckChat.isDuckChatUrl(currentUrl.toUri())) {
                    // Mark pending in case WebView is paused (e.g., during purchase flow)
                    pendingDuckChatAuthUpdate = true
                    // Try to send immediately (will work if WebView is active)
                    withContext(dispatchers.main()) {
                        sendDuckChatAuthUpdate()
                    }
                }
            }
            .flowOn(dispatchers.io())
            .launchIn(viewModelScope)
    }

    private fun observePromoRecordChangesForDuckChat() {
        promoRecordObserver.promoRecordChangedEvents
            .onEach { event ->
                val currentUrl = url
                if (currentUrl != null && duckChat.isDuckChatUrl(currentUrl.toUri())) {
                    _subscriptionEventDataChannel.trySend(event)
                }
            }
            .launchIn(viewModelScope)
    }

    private fun sendDuckChatAuthUpdate() {
        val authUpdateEvent = SubscriptionEventData(
            featureName = SUBSCRIPTIONS_FEATURE_NAME,
            subscriptionName = "authUpdate",
            params = JSONObject(),
        )
        _subscriptionEventDataChannel.trySend(authUpdateEvent)
        logcat { "DuckChat-Subscription: sent authUpdate event from BrowserTabViewModel" }
    }

    override fun getCurrentTabId(): String = tabId

    override fun onSiteVisited(url: String, title: String?) {
        viewModelScope.launch(dispatchers.io()) {
            val uri = url.toUri()

            // Fire mode must leave no trace in the shared browsing history.
            if (browserMode != BrowserMode.FIRE) {
                if (duckPlayer.getDuckPlayerState() == ENABLED && duckPlayer.isSimulatedYoutubeNoCookie(uri)) {
                    val duckPlayerUrl = duckPlayer.createDuckPlayerUriFromYoutubeNoCookie(uri)
                    if (duckPlayerUrl != null) {
                        history.saveToHistory(duckPlayerUrl, title, tabId)
                    }
                } else {
                    history.saveToHistory(url, title, tabId)
                }
            }

            val domain = uri.host?.toTldPlusOneOrSelf()
            if (domain != null) {
                tabVisitedSitesRepository.recordVisitedSite(tabId, domain)
            }
        }
    }

    fun onMessageProcessed() {
        showBrowser()
    }

    fun downloadCommands(): Flow<DownloadCommand> = downloadCallback.commands()

    // updateMaliciousSiteStatus should be false, unless you know the site is safe or malicious
    private fun buildSiteFactory(
        url: String,
        title: String? = null,
        stillExternal: Boolean? = false,
        updateMaliciousSiteStatus: Boolean = false,
        maliciousSiteStatus: MaliciousSiteStatus? = null,
    ) {
        logcat(VERBOSE) {
            """
            buildSiteFactory for url=$url,
            updateMaliciousSiteStatus=$updateMaliciousSiteStatus,
            maliciousSiteStatus=$maliciousSiteStatus
            """.trimIndent()
        }
        if (buildingSiteFactoryJob?.isCompleted == false) {
            logcat(INFO) { "Cancelling existing work to build SiteMonitor for $url" }
            buildingSiteFactoryJob?.cancel()
        }
        val externalLaunch = stillExternal ?: false
        val previousUrl = site?.uri
        val previousCertificate = site?.certificate
        site = siteFactory.buildSite(url, tabId, title, httpsUpgraded, externalLaunch)
        if (androidBrowserConfig.preserveCertificateOnSameOrigin().isEnabled() &&
            previousUrl != null &&
            sameOrigin(previousUrl, url)
        ) {
            /* An in-page (same-origin) navigation can be reported by WebView as a new page, rebuilding the
            Site with a null certificate. Unlike a real load, no progress callback follows to re-capture it,
            so the Privacy Dashboard would wrongly report an invalid certificate. Seed the new Site with the
            previous certificate as a fallback; if a certificate callback does arrive it overwrites this value.
             */
            site?.certificate = previousCertificate
        }
        if (updateMaliciousSiteStatus) {
            site?.maliciousSiteStatus = maliciousSiteStatus
        }
        site?.activeContentScopeExperiments = activeExperiments
        onSiteChanged()
        buildingSiteFactoryJob =
            viewModelScope.launch {
                site?.let {
                    withContext(dispatchers.io()) {
                        siteFactory.loadFullSiteDetails(it)
                        onSiteChanged()
                    }
                }
            }
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    @SuppressLint("CheckResult")
    private fun configureAutoComplete() {
        autoCompleteJob +=
            autoCompleteStateFlow
                .debounce { autoCompleteQueryDelayMillis() }
                .distinctUntilChanged()
                .flatMapLatest { autoComplete.autoComplete(it) }
                .flowOn(dispatchers.io())
                .onEach { result -> onAutoCompleteResultReceived(result) }
                .flowOn(dispatchers.main())
                .catch { t: Throwable? -> logcat(WARN) { "Failed to get search results: ${t?.asLog()}" } }
                .launchIn(viewModelScope)
    }

    private fun autoCompleteQueryDelayMillis(): Long =
        suggestQueryTiming?.delayMillis(autoCompleteSessionStartedAtMillis, currentTimeProvider.elapsedRealtime())
            ?: AUTOCOMPLETE_DEBOUNCE_MILLIS

    private fun onAutoCompleteResultReceived(result: AutoCompleteResult) {
        logcat { "Autocomplete: ${result.suggestions}" }
        val currentViewState = currentAutoCompleteViewState()
        currentViewState.copy(searchResults = AutoCompleteResult(result.query, result.suggestions)).also {
            lastAutoCompleteState = it
            autoCompleteViewState.value = it
            fireAutoCompleteDisplayedPixels(previous = currentViewState, updated = it)
        }
    }

    private fun fireAutoCompleteDisplayedPixels(
        previous: AutoCompleteViewState,
        updated: AutoCompleteViewState,
    ) {
        if (updated.suggestionsDisplayed() && !previous.suggestionsDisplayed()) {
            pixel.fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED)
            pixel.fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_AUTOCOMPLETE_DISPLAYED_DAILY, type = Daily())
        }
    }

    private fun AutoCompleteViewState.suggestionsDisplayed(): Boolean = showSuggestions && searchResults.suggestions.isNotEmpty()

    @VisibleForTesting
    public override fun onCleared() {
        if (::tabId.isInitialized) {
            duckChatJSHelper.onChatPageGone(tabId, contextual = false)
            pageContextJSHelper.cancelCollection(tabId)
            pdfPageContextRegistry.hide(tabId)
        }
        newTabPageModalPresenterRegistry.unregister(this)
        buildingSiteFactoryJob?.cancel()
        autoCompleteJob.cancel()
        fireproofWebsiteState.removeObserver(fireproofWebsitesObserver)
        navigationAwareLoginDetector.loginEventLiveData.removeObserver(loginDetectionObserver)
        fireproofDialogsEventHandler.event.removeObserver(fireproofDialogEventObserver)
        showPulseAnimation.removeObserver(fireButtonAnimation)
        super.onCleared()
    }

    fun registerWebViewListener(
        browserWebViewClient: BrowserWebViewClient,
        browserChromeClient: BrowserChromeClient,
    ) {
        browserWebViewClient.webViewClientListener = this
        browserChromeClient.webViewClientListener = this
    }

    fun onViewResumed() {
        if (currentGlobalLayoutState() is Invalidated && currentBrowserViewState().browserShowing) {
            showErrorWithAction()
        }

        viewModelScope.launch {
            contentScopeScriptsSubscriptionEventPluginPoint.getPlugins().forEach { plugin ->
                _subscriptionEventDataChannel.send(plugin.getSubscriptionEventData())
            }
        }
    }

    fun onViewVisible(reportLandingFocus: Boolean = true) {
        newTabPageModalPresenterRegistry.register(this)
        setAdClickActiveTabData(url)

        // we expect refreshCta to be called when a site is fully loaded if browsingShowing -trackers data available-.
        if (!currentBrowserViewState().browserShowing && !currentBrowserViewState().maliciousSiteBlocked) {
            viewModelScope.launch {
                val cta = refreshCta()
                showOrHideKeyboard(cta, reportLandingFocus)
                if (cta == null) {
                    newTabPageModalTrigger.onNewTabPageShown()
                }
            }
        } else {
            command.value = HideKeyboard
        }

        browserViewState.value =
            currentBrowserViewState().copy(
                showDuckChatOption = duckAiFeatureState.showPopupMenuShortcut.value,
            )

        viewModelScope.launch {
            refreshOnViewVisible.emit(true)
        }

        refreshShowDuckChatHistoryOption()

        // Send pending auth update if returning to duck.ai after subscription change (e.g., after purchase flow)
        // ensures we emit the event even if the WebView was paused
        if (pendingDuckChatAuthUpdate) {
            val currentUrl = url
            if (currentUrl != null && duckChat.isDuckChatUrl(currentUrl.toUri())) {
                sendDuckChatAuthUpdate()
                pendingDuckChatAuthUpdate = false
            }
        }
    }

    fun onViewStopped() {
        onboardingCompletionPromoPending = false
    }

    fun onViewHidden() {
        onboardingCompletionPromoPending = false
        newTabPageModalPresenterRegistry.unregister(this)
        ctaViewState.value?.cta.let {
            if (it is BrokenSitePromptDialogCta) {
                command.value = HideBrokenSitePromptCta(it)
            }
        }
        skipHome = false
        viewModelScope.launch {
            downloadCallback
            refreshOnViewVisible.emit(false)
        }
    }

    fun userSelectedAutocomplete(
        suggestion: AutoCompleteSuggestion,
        firePixel: Boolean = true,
    ) {
        // send pixel before submitting the query and changing the autocomplete state to empty; otherwise will send the wrong params
        appCoroutineScope.launch(dispatchers.io()) {
            val autoCompleteViewState = currentAutoCompleteViewState()
            withContext(dispatchers.main()) {
                when (suggestion) {
                    is AutoCompleteDefaultSuggestion -> onUserSubmittedQuery(suggestion.phrase, FromAutocomplete(isNav = false))
                    is AutoCompleteBookmarkSuggestion -> onUserSubmittedQuery(suggestion.url, FromAutocomplete(isNav = true))
                    is AutoCompleteSearchSuggestion -> onUserSubmittedQuery(suggestion.phrase, FromAutocomplete(isNav = suggestion.isUrl))
                    is AutoCompleteHistorySuggestion -> onUserSubmittedQuery(suggestion.url, FromAutocomplete(isNav = true))
                    is AutoCompleteHistorySearchSuggestion -> onUserSubmittedQuery(suggestion.phrase, FromAutocomplete(isNav = false))
                    is AutoCompleteSwitchToTabSuggestion -> onUserSwitchedToTab(suggestion.tabId)
                    is AutoCompleteSuggestion.AutoCompleteDuckAIPrompt -> onUserTappedDuckAiPromptAutocomplete(suggestion.phrase)
                    is AutoCompleteSuggestion.AutoCompleteDeviceAppSuggestion -> {
                        // no-op, installed apps search is disabled in tabs
                    }
                }
            }
            if (firePixel) {
                autoComplete.fireAutocompletePixel(autoCompleteViewState.searchResults.suggestions, suggestion)
            }
        }
    }

    suspend fun isAutocompleteHistoryDeleteButtonEnabled(): Boolean =
        withContext(dispatchers.io()) { autocompleteHistoryDeleteFeature.self().isEnabled() }

    suspend fun isAskDuckAiSuggestionHighlightEnabled(): Boolean = duckChat.isAskDuckAiSuggestionHighlightEnabled()

    fun onUserRequestedToDeleteAutocompleteItem(suggestion: AutoCompleteSuggestion) {
        when (suggestion) {
            is AutoCompleteHistorySuggestion, is AutoCompleteHistorySearchSuggestion -> {
                appCoroutineScope.launch(dispatchers.io()) {
                    if (autocompleteHistoryDeleteFeature.self().isEnabled()) {
                        // Explicit delete button: remove immediately, no confirmation dialog.
                        pixel.fire(AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED)
                        pixel.fire(AUTOCOMPLETE_RESULT_DELETE_BUTTON_CLICKED_DAILY, type = Daily())
                        withContext(dispatchers.main()) {
                            onRemoveSearchSuggestionConfirmed(suggestion, autoCompleteStateFlow.value)
                        }
                    } else {
                        // Legacy hidden long-press: confirm before removing.
                        showRemoveSearchSuggestionDialog(suggestion)
                    }
                }
            }
            else -> return
        }
    }

    private fun showRemoveSearchSuggestionDialog(suggestion: AutoCompleteSuggestion) {
        appCoroutineScope.launch(dispatchers.main()) {
            command.value = ShowRemoveSearchSuggestionDialog(suggestion)
        }
    }

    fun onRemoveSearchSuggestionConfirmed(
        suggestion: AutoCompleteSuggestion,
        omnibarText: String,
    ) {
        configureAutoComplete()

        appCoroutineScope.launch(dispatchers.io()) {
            pixel.fire(AUTOCOMPLETE_RESULT_DELETED)
            pixel.fire(AUTOCOMPLETE_RESULT_DELETED_DAILY, type = Daily())

            when (suggestion) {
                is AutoCompleteHistorySuggestion -> {
                    history.removeHistoryEntryByUrl(suggestion.url)
                }

                is AutoCompleteHistorySearchSuggestion -> {
                    history.removeHistoryEntryByQuery(suggestion.phrase)
                }

                else -> {}
            }
            withContext(dispatchers.main()) {
                if (omnibarText.isNotBlank()) {
                    autoCompleteStateFlow.value = omnibarText
                }
                command.value = AutocompleteItemRemoved
            }
        }
    }

    fun onUserLongPressedBack() {
        val navigationHistory = webNavigationState?.navigationHistory ?: return

        // we don't want the current page, so drop the first entry. Also don't want too many, so take only most recent ones.
        val stack =
            navigationHistory
                .drop(1)
                .take(10)

        if (stack.isNotEmpty()) {
            command.value = ShowBackNavigationHistory(stack)
        }
    }

    fun onUserSubmittedQuery(
        query: String,
        queryOrigin: QueryOrigin = QueryOrigin.FromUser,
    ) {
        plainTabLaunchingApp = null
        submitQuery(query, queryOrigin, QuerySubmissionSource.USER)
    }

    private fun submitQuery(
        query: String,
        queryOrigin: QueryOrigin,
        submissionSource: QuerySubmissionSource,
    ) {
        logcat { "onUserSubmittedQuery $query" }
        navigationAwareLoginDetector.onEvent(NavigationEvent.UserAction.NewQuerySubmitted)

        if (query.isBlank()) {
            return
        }

        onboardingCompletionPromoPending = false
        if (submissionSource == QuerySubmissionSource.USER) {
            notifySpecificSubmission(query, queryOrigin)
        }

        val layoutState = currentGlobalLayoutState()
        if (layoutState is Invalidated) {
            recoverTabWithQuery(query)
            return
        }

        // url == null guards against restoration paths (onViewReady / restoreWebViewState)
        // calling onUserSubmittedQuery while globalLayoutState is still the default
        // Browser(isNewTabState = true) from ViewModel init, which would otherwise misfire the
        // NTP search-submitted pixel even though the user never typed into the NTP omnibar.
        if (androidBrowserConfig.showNTPAfterIdleReturn().isEnabled() &&
            layoutState is Browser &&
            layoutState.isNewTabState &&
            url == null
        ) {
            ntpAfterIdleManager.onNtpSearchSubmitted()
        }
        // Skip restoration paths that re-submit the tab's current URL.
        if (query != url) {
            browserInteractionsPlugins.getPlugins().forEach { it.onInputSubmitted() }
        }

        val cta = currentCtaViewState().cta

        if (cta is ContextualDaxDialogCta) {
            onDismissOnboardingDaxDialog(cta)
        }

        when (cta) {
            is DaxTryASearchBubbleCta,
            -> {
                if (!ctaViewModel.isSuggestedSearchOption(query)) {
                    pixel.fire(ONBOARDING_SEARCH_CUSTOM, type = Unique())
                }
            }

            is DaxVisitSiteOptionsBubbleCta,
            is DaxSiteSuggestionsContextualCta,
            -> {
                if (!ctaViewModel.isSuggestedSiteOption(query)) {
                    pixel.fire(ONBOARDING_VISIT_SITE_CUSTOM, type = Unique())
                }
            }

            is BrokenSitePromptDialogCta -> {
                viewModelScope.launch(dispatchers.main()) {
                    command.value = HideBrokenSitePromptCta(cta)
                }
            }
        }

        if (cta != null) {
            ctaViewModel.onContextualSearchSubmitted(cta, query)
        }

        command.value = HideKeyboard
        val trimmedInput = query.trim()

        viewModelScope.launch(dispatchers.io()) {
            searchCountDao.incrementSearchCount()
        }

        val verticalParameter = extractVerticalParameter(url)
        var urlToNavigate = queryUrlConverter.convertQueryToUrl(trimmedInput, verticalParameter, queryOrigin)

        val isTyped = submissionSource == QuerySubmissionSource.USER && queryOrigin is QueryOrigin.FromUser
        // We check before determineType(), which would otherwise route a typed duck.ai/pair into Duck.ai.
        if (isTyped && syncUrlIdentifier.shouldOpenSyncPairing(urlToNavigate)) {
            command.value = LaunchSyncPairing(syncPairingLaunchSource(urlToNavigate))
            return
        }

        val isDuckAiDirectNavigation = isTyped && isTypedDuckAiUrl(urlToNavigate)
        if (isDuckAiDirectNavigation) {
            fireDuckAiDirectNavigationPixel()
        }

        when (val type = specialUrlDetector.determineType(trimmedInput)) {
            is ShouldLaunchDuckChatLink -> {
                runCatching {
                    logcat { "Duck.ai: ShouldLaunchDuckChatLink $urlToNavigate" }
                    openDuckChatForUrl(urlToNavigate.toUri())
                    return
                }
            }

            is ShouldLaunchSubscriptionLink -> {
                if (webNavigationState == null || webNavigationState?.hasNavigationHistory == false) {
                    closeCurrentTab()
                }
                command.value = LaunchSubscription(urlToNavigate.toUri())
                return
            }

            is NonHttpAppLink -> {
                nonHttpAppLinkClicked(type)
            }

            is SpecialUrlDetector.UrlType.CloakedAmpLink -> {
                handleCloakedAmpLink(type.ampUrl)
            }

            else -> {
                if (isDuckAiDirectNavigation) {
                    duckChat.reportDuckChatEntry(
                        DuckChatEntryPoint.DIRECT_URL,
                        opensNewTab = false,
                        hasPrompt = hasAutoSubmittedPrompt(urlToNavigate),
                    )
                }
                if (type is SpecialUrlDetector.UrlType.ExtractedAmpLink) {
                    logcat { "AMP link detection: Using extracted URL: ${type.extractedUrl}" }
                    urlToNavigate = type.extractedUrl
                } else if (type is SpecialUrlDetector.UrlType.TrackingParameterLink) {
                    logcat { "Loading parameter cleaned URL: ${type.cleanedUrl}" }
                    urlToNavigate = type.cleanedUrl
                }

                if (shouldClearHistoryOnNewQuery()) {
                    returnedHomeAfterSiteLoaded = false
                    command.value = ResetHistory
                }

                fireQueryChangedPixel(trimmedInput)

                if (!appSettingsPreferencesStore.showAppLinksPrompt) {
                    appLinksHandler.updatePreviousUrl(urlToNavigate)
                    appLinksHandler.setUserQueryState(true)
                } else {
                    clearPreviousUrl()
                }

                site?.nextUrl = urlToNavigate
                // Submitted query/URL loads bypass WebView, open the gate here
                onNavigationIntent(urlToNavigate)
                command.value = NavigationCommand.Navigate(urlToNavigate, getUrlHeaders(urlToNavigate))
            }
        }

        globalLayoutState.value = Browser(isNewTabState = false)
        findInPageViewState.value = FindInPageViewState(visible = false)
        // A submitted Duck.ai URL opens in full-screen Duck.ai mode (empty address bar), so never
        // paint its URL into the omnibar — otherwise it flashes for the brief window between submit
        // and full-screen mode engaging, and lingers if the user navigates back during that window.
        val isDuckChatUrl = duckChat.isDuckChatUrl(trimmedInput.toUri())
        omnibarViewState.value =
            currentOmnibarViewState().copy(
                omnibarText = when {
                    isDuckChatUrl -> ""
                    isFullUrlEnabled.value -> trimmedInput
                    else -> addressDisplayFormatter.getShortUrl(trimmedInput)
                },
                queryOrFullUrl = if (isDuckChatUrl) "" else trimmedInput,
                forceExpand = true,
            )
        suggestRedirectJob.cancel()
        // We compare the newly submitted URL and the current URL, stripping the ending slash from both. before comparing them.
        // This lets us classify re-submission of a same URL as a refresh instead of a user exiting from the BAD_URL error page.
        // This also covers session restoration or crash recovery.
        if (urlToNavigate.trimEnd('/') != url?.trimEnd('/')) {
            badUrlErrorPageWideEvent.onBadUrlErrorPageExited(tabId)
        } else {
            badUrlErrorPageWideEvent.onErrorPageRefreshed(tabId)
        }
        browserViewState.value = currentBrowserViewState().copy(
            browserShowing = true,
            sslError = NONE,
            maliciousSiteBlocked = false,
            maliciousSiteStatus = null,
            lastQueryOrigin = queryOrigin,
        )
        autoCompleteViewState.value =
            currentAutoCompleteViewState().copy(showSuggestions = false, showFocusedView = false, searchResults = AutoCompleteResult("", emptyList()))
    }

    private fun notifySpecificSubmission(
        query: String,
        queryOrigin: QueryOrigin,
    ) {
        val isUrlSubmission = when (queryOrigin) {
            QueryOrigin.FromBookmark -> true
            is FromAutocomplete -> queryOrigin.isNav ?: queryUrlPredictor.isUrl(query.trim())
            QueryOrigin.FromUser -> queryUrlPredictor.isUrl(query.trim())
        }
        if (isUrlSubmission) {
            browserInteractionsPlugins.getPlugins().forEach { it.onUrlSubmitted() }
        } else {
            if (url?.let { duckChat.isDuckChatUrl(it.toUri()) } == true) {
                duckAiEntryCallback.value.onSearchStarted(tabId)
            }
            browserInteractionsPlugins.getPlugins().forEach { it.onSearchSubmitted() }
        }
    }

    private enum class QuerySubmissionSource {
        USER,
        INTERNAL_NAVIGATION,
    }

    private fun isTypedDuckAiUrl(url: String): Boolean {
        val host = runCatching { url.toUri().host }.getOrNull()?.lowercase() ?: return false
        val duckAiHost = duckAiHostProvider.getHost().lowercase()
        return host == duckAiHost || host == "www.$duckAiHost"
    }

    private fun syncPairingLaunchSource(pairingUrl: String): String? {
        return when (pairingUrl.toUri().host?.lowercase()?.removePrefix("www.")) {
            "duck.com" -> "typed_url_duck_com"
            "duck.ai" -> "typed_url_duck_ai"
            else -> null
        }
    }

    private fun hasAutoSubmittedPrompt(url: String): Boolean = runCatching {
        val uri = url.toUri()
        uri.getQueryParameter("prompt") == "1" && !uri.getQueryParameter(QUERY).isNullOrBlank()
    }.getOrDefault(false)

    private fun fireDuckAiDirectNavigationPixel() {
        val inputScreenEnabled = duckChatInputModeState.inputModeCapability.value == NativeInputState.InputMode.SEARCH_AND_DUCK_AI
        val params = mapOf(
            "duck_ai_enabled" to duckChat.isEnabled().toString(),
            "input_screen_enabled" to inputScreenEnabled.toString(),
        )
        pixel.fire(AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_COUNT, parameters = params)
        pixel.fire(AppPixelName.AI_CHAT_DUCK_AI_DIRECT_NAVIGATION_DAILY, parameters = params, type = Daily())
    }

    private fun getUrlHeaders(url: String?): Map<String, String> = url?.let { customHeadersProvider.getCustomHeaders(it, browserMode) } ?: emptyMap()

    private fun extractVerticalParameter(currentUrl: String?): String? {
        val url = currentUrl ?: return null

        return if (duckDuckGoUrlDetector.isDuckDuckGoVerticalUrl(url)) {
            duckDuckGoUrlDetector.extractVertical(url)
        } else {
            null
        }
    }

    private fun fireQueryChangedPixel(omnibarText: String) {
        val oldQuery = currentOmnibarViewState().queryOrFullUrl.toUri()
        val newQuery = omnibarText.toUri()

        if (Patterns.WEB_URL.matcher(oldQuery.toString()).matches()) return

        if (oldQuery == newQuery) {
            pixel.fire(String.format(Locale.US, AppPixelName.SERP_REQUERY.pixelName, PixelParameter.SERP_QUERY_NOT_CHANGED))
        } else if (oldQuery.toString().isNotBlank()) { // blank means no previous search, don't send pixel
            pixel.fire(String.format(Locale.US, AppPixelName.SERP_REQUERY.pixelName, PixelParameter.SERP_QUERY_CHANGED))
        }
    }

    private fun shouldClearHistoryOnNewQuery(): Boolean {
        val navigation = webNavigationState ?: return returnedHomeAfterSiteLoaded
        return !currentBrowserViewState().browserShowing && navigation.hasNavigationHistory
    }

    private suspend fun removeCurrentTabFromRepository() {
        val currentTab = tabRepository.liveSelectedTab.value
        currentTab?.let {
            adClickManager.clearTabId(it.tabId)
            tabRepository.deleteTabAndSelectSource(it.tabId)
        }
    }

    override fun willOverrideUrl(newUrl: String) {
        site?.nextUrl = newUrl
        // Link tap: shouldOverrideUrlLoading fires here, well before pageStarted, open the gate now
        navigationState = navigationState.onNavigationRequested(isStartProgressAtIntentEnabled())
        logcat { "SSLError: willOverride is $newUrl" }
        navigationAwareLoginDetector.onEvent(NavigationEvent.Redirect(newUrl))
        val previousSiteStillLoading = currentLoadingViewState().isLoading && !isAwaitingCommitAtIntent()
        if (previousSiteStillLoading) {
            showBlankContentfNewContentDelayed()
        }
    }

    override fun prefetchFavicon(url: String) {
        if (faviconFetchingFixFeature.self().isEnabled()) {
            val domain = url.toUri().baseHost ?: return
            if (faviconRequestedForDomain == domain) return
            faviconRequestedForDomain = domain
        }
        faviconPrefetchJob?.cancel()
        faviconPrefetchJob =
            viewModelScope.launch {
                val faviconFile = faviconManager.tryFetchFaviconForUrl(tabId = tabId, url = url)
                if (faviconFile != null) {
                    tabRepository.updateTabFavicon(tabId, faviconFile.name)
                }
            }
    }

    override fun iconReceived(
        url: String,
        icon: Bitmap,
    ) {
        val currentTab = tabRepository.liveSelectedTab.value ?: return
        val currentUrl = currentTab.url ?: return
        if (currentUrl != url) {
            logcat { "Favicon received for a url $url, different than the current one $currentUrl" }
            return
        }
        viewModelScope.launch(dispatchers.io()) {
            if (faviconFetchingFixFeature.self().isEnabled()) {
                val existing = faviconManager.loadFromDisk(currentTab.tabId, url)
                if (existing != null && existing.width >= icon.width) return@launch
            }
            val faviconFile = faviconManager.storeFavicon(currentTab.tabId, ImageFavicon(icon, url))
            faviconFile?.let {
                tabRepository.updateTabFavicon(tabId, faviconFile.name)
            }
        }
    }

    override fun iconReceived(
        visitedUrl: String,
        iconUrl: String,
    ) {
        val currentTab = tabRepository.liveSelectedTab.value ?: return
        val currentUrl = currentTab.url ?: return
        if (currentUrl.toUri().host != visitedUrl.toUri().host) {
            logcat { "Favicon received for a url $visitedUrl, different than the current one $currentUrl" }
            return
        }
        viewModelScope.launch {
            val faviconFile = faviconManager.storeFavicon(currentTab.tabId, UrlFavicon(iconUrl, visitedUrl))
            faviconFile?.let {
                tabRepository.updateTabFavicon(tabId, faviconFile.name)
            }
        }
    }

    override suspend fun isDesktopSiteEnabled(url: String): Boolean =
        if (rememberDesktopModeFeature.self().isEnabled()) {
            desktopModeSettings.isDesktopModeRemembered(url)
        } else {
            currentBrowserViewState().isDesktopBrowsingMode
        }

    // Synchronous, main-thread variant for pageChanged() (see isDesktopSiteEnabled for the load path).
    private fun isDesktopModeRememberedForUrl(url: String): Boolean =
        desktopModeSettings.isDesktopModeRememberedSync(url)

    override fun isTabInForeground(): Boolean =
        if (swipingTabsFeature.isEnabled) {
            tabId == tabManager.getSelectedTabId()
        } else {
            true
        }

    override fun closeCurrentTab() {
        if (customTab != null) {
            command.value = Command.NavigateBackInCustomTab
        } else {
            viewModelScope.launch {
                removeCurrentTabFromRepository()
            }
        }
    }

    private fun openNewTab() {
        command.value = GenerateWebViewPreviewImage

        if (swipingTabsFeature.isEnabled) {
            viewModelScope.launch {
                val emptyTab = tabRepository.getTabs().withoutInactive(inactiveTabs.state.first()).firstOrNull {
                    it.url.isNullOrBlank() && it.sourceTabId.isNullOrBlank()
                }?.tabId
                if (emptyTab != null) {
                    tabRepository.select(tabId = emptyTab)
                    command.value = ShowKeyboard
                } else {
                    command.value = LaunchNewTab
                }
            }
        } else {
            command.value = LaunchNewTab
        }

        onUserDismissedCta(ctaViewState.value?.cta)
    }

    override fun closeAndReturnToSourceIfBlankTab() {
        if (url == null) {
            closeAndSelectSourceTab()
        }
    }

    override fun closeAndSelectSourceTab() {
        viewModelScope.launch {
            removeAndSelectTabFromRepository()
        }
    }

    private suspend fun removeAndSelectTabFromRepository() {
        removeCurrentTabFromRepository()
    }

    fun onUserPressedForward() {
        navigationAwareLoginDetector.onEvent(NavigationEvent.UserAction.NavigateForward)
        if (!currentBrowserViewState().browserShowing) {
            browserViewState.value = browserStateModifier.copyForBrowserShowing(currentBrowserViewState())
            command.value = NavigationCommand.Refresh
        } else {
            badUrlErrorPageWideEvent.onBadUrlErrorPageExited(tabId)
            command.value = NavigationCommand.NavigateForward
        }
    }

    fun onRefreshRequested(triggeredByUser: Boolean) {
        if (currentBrowserViewState().currentPdfCachedUri != null) {
            url?.let {
                handlePdfUrl(
                    it,
                    contentDisposition = null,
                    mimeType = "application/pdf",
                    requestUserConfirmation = false,
                    forceRefresh = true,
                )
            }
            return
        }
        val omnibarContent = currentOmnibarViewState().queryOrFullUrl
        if (!Patterns.WEB_URL.matcher(omnibarContent).matches()) {
            fireQueryChangedPixel(omnibarContent)
        }
        navigationAwareLoginDetector.onEvent(NavigationEvent.UserAction.Refresh)
        if (currentGlobalLayoutState() is Invalidated) {
            recoverTabWithQuery(url.orEmpty())
        } else {
            // Reframe via full reload if the site's mode changed since load (e.g. in another tab); else normal reload.
            val reframed = triggeredByUser && reframeIfDesktopModeChanged()
            if (!reframed) {
                command.value = NavigationCommand.Refresh
            }
        }

        if (triggeredByUser) {
            site?.realBrokenSiteContext?.onUserTriggeredRefresh()
            val refreshedUrl = webNavigationState?.currentUrl?.toUri() ?: site?.uri
            refreshedUrl?.let {
                brokenSitePrompt.pageRefreshed(it)
            }
        }
    }

    // Full-reloads (reframing to fit) and returns true when the site's remembered desktop/mobile preference
    // differs from the displayed mode (e.g. changed in another tab); otherwise does nothing and returns false.
    private fun reframeIfDesktopModeChanged(): Boolean {
        if (!rememberDesktopModeFeature.self().isEnabled()) return false
        val uri = site?.uri ?: return false
        val remembered = desktopModeSettings.isDesktopModeRememberedSync(uri.toString())
        if (remembered == (site?.isDesktopMode == true)) return false
        reloadInMode(remembered)
        return true
    }

    fun handleExternalLaunch(isExternal: Boolean) {
        if (isExternal) {
            site?.isExternalLaunch = isExternal
        }
    }

    fun urlUnchangedForExternalLaunchPurposes(
        oldUrl: String?,
        newUrl: String,
    ): Boolean {
        if (oldUrl == null) return false

        fun normalizeUrl(url: String): String {
            val regex = Regex("^(https?://)?(www\\.)?")
            var normalizedUrl = url.replace(regex, "")

            if (normalizedUrl.endsWith("/")) {
                normalizedUrl = normalizedUrl.dropLast(1)
            }

            return normalizedUrl
        }

        val normalizedOldUrl = normalizeUrl(oldUrl)
        val normalizedNewUrl = normalizeUrl(newUrl)
        return normalizedOldUrl == normalizedNewUrl
    }

    fun isOmnibarLockedForOnboarding(): Boolean = currentBrowserViewState().isOmnibarLockedForOnboarding

    fun onBackInteraction() {
        browserInteractionsPlugins.getPlugins().forEach { it.onBackPressed() }
    }

    /**
     * Handles back navigation. Returns false if navigation could not be
     * handled at this level, giving system an opportunity to handle it
     *
     * @return true if navigation handled, otherwise false
     */
    fun onUserPressedBack(isCustomTab: Boolean = false): Boolean {
        navigationAwareLoginDetector.onEvent(NavigationEvent.UserAction.NavigateBack)
        browserInteractionsPlugins.getPlugins().forEach { it.onBackPressed() }
        val hasSourceTab = tabRepository.liveSelectedTab.value?.sourceTabId != null

        if (isNavigationToEmptyUrlFromParent(hasSourceTab, isCustomTab)) {
            recordPendingDuckAiBackExit()
            viewModelScope.launch {
                removeCurrentTabFromRepository()
            }
            return true
        }

        val navigation = webNavigationState ?: run {
            recordPendingDuckAiBackExit()
            return false
        }

        if (currentFindInPageViewState().visible) {
            dismissFindInView()
            return true
        }

        if (currentBrowserViewState().sslError != NONE) {
            command.value = HideSSLError
            return true
        }

        if (currentBrowserViewState().maliciousSiteBlocked) {
            command.value = HideWarningMaliciousSite(navigation.canGoBack)
            return true
        }

        if (!currentBrowserViewState().browserShowing) {
            recordPendingDuckAiBackExit()
            return false
        }

        if (navigation.canGoBack) {
            badUrlErrorPageWideEvent.onBadUrlErrorPageExited(tabId)
            recordPendingDuckAiBackExit()
            command.value = NavigationCommand.NavigateBack(navigation.stepsToPreviousPage)
            return true
        } else if (hasSourceTab && !isCustomTab) {
            recordPendingDuckAiBackExit()
            viewModelScope.launch {
                removeCurrentTabFromRepository()
            }
            return true
        } else if (!skipHome && !isCustomTab) {
            recordPendingDuckAiBackExit()
            navigateHome()
            return true
        }

        if (!isCustomTab) {
            logcat { "User pressed back and tab is set to skip home; need to generate WebView preview now" }
            command.value = GenerateWebViewPreviewImage
        }
        recordPendingDuckAiBackExit()
        return false
    }

    private fun recordPendingDuckAiBackExit() {
        duckAiSessionCallback.onExitIntent(tabId, DuckAiSessionExitTrigger.BACK_OR_CLOSE)
    }

    fun recordPendingNewTabOpenedExit() {
        duckAiSessionCallback.onExitIntent(tabId, DuckAiSessionExitTrigger.NEW_TAB_OPENED)
    }

    fun recordPendingFireTabOpenedExit() {
        duckAiSessionCallback.onExitIntent(tabId, DuckAiSessionExitTrigger.FIRE_TAB_OPENED)
    }

    private fun isNavigationToEmptyUrlFromParent(
        hasSourceTab: Boolean,
        isCustomTab: Boolean,
    ): Boolean =
        isLinkOpenedInNewTab && hasSourceTab && !isCustomTab && site?.url.isNullOrEmpty()

    private fun navigateHome() {
        // Going home reuses this tab, so an active Duck.ai voice session would keep
        // running with the mic open. End it here so the frontend cleans it up.
        if (duckChat.isVoiceChatSessionActive(tabId)) {
            duckChat.endVoiceChatSession(tabId)
        }
        pageContextJSHelper.cancelCollection(tabId)
        pdfPageContextRegistry.hide(tabId)
        pdfDownloadJob.cancel()
        suggestRedirectJob.cancel()
        badUrlErrorPageWideEvent.onBadUrlErrorPageExited(tabId)
        onNavigationAbandoned()
        site = null
        onSiteChanged()
        webNavigationState = null
        returnedHomeAfterSiteLoaded = true
        val browserState =
            browserStateModifier.copyForHomeShowing(currentBrowserViewState()).copy(
                canGoForward = currentGlobalLayoutState() !is Invalidated,
                currentPdfCachedUri = null,
                currentPdfFileName = null,
            )
        browserViewState.value = browserState

        findInPageViewState.value = FindInPageViewState()
        omnibarViewState.value =
            currentOmnibarViewState().copy(
                omnibarText = "",
                queryOrFullUrl = "",
                forceExpand = true,
            )
        finishLoading()

        deleteTabPreview(tabId)
    }

    override fun goFullScreen(view: View) {
        command.value = ShowFullScreen(view)

        val currentState = currentBrowserViewState()
        browserViewState.value = currentState.copy(isFullScreen = true)
    }

    override fun exitFullScreen() {
        val currentState = currentBrowserViewState()
        browserViewState.value = currentState.copy(isFullScreen = false)
    }

    /*
     * This method shouldn't be called from outside the ViewModel.
     * Calling this method when an error page is shown might cause unexpected issues, if said error page is a consequence
     * of an error that prevents the page load from starting altogether. This currently only happens with malicious site protection
     * when the WebView is stopped before the page load starts (local blocks)
     * In such cases, by stopping the WebView, we're effectively stopping the load for the previously loaded
     * page, which then triggers onProgressChanged/onPageFinished/etc. If we allow those to trigger an unfiltered navigationStateChanged,
     * we will end up in a situation where we receive NewPage events for the previous page while the error is shown.
     */
    fun navigationStateChanged(newWebNavigationState: WebNavigationState) {
        val stateChange = newWebNavigationState.compare(webNavigationState)
        pdfDownloadJob.cancel()

        viewModelScope.launch {
            showOnAppLaunchOptionHandler.handleResolvedUrlStorage(
                currentUrl = newWebNavigationState.currentUrl,
                isRootOfTab = !newWebNavigationState.canGoBack,
                tabId = tabId,
            )
        }

        webNavigationState = newWebNavigationState

        if (!currentBrowserViewState().browserShowing) return

        browserViewState.value =
            currentBrowserViewState().copy(
                canGoBack = newWebNavigationState.canGoBack || !skipHome,
                canGoForward = newWebNavigationState.canGoForward,
            )

        when (stateChange) {
            is WebNavigationStateChange.NewPage -> {
                logcat { "WebNavigationStateChange.NewPage ${stateChange.url.toUri()}" }
                adBlockingNavToken++
                val uri = stateChange.url.toUri()
                viewModelScope.launch(dispatchers.io()) {
                    if (duckPlayer.getDuckPlayerState() == ENABLED && duckPlayer.isSimulatedYoutubeNoCookie(uri)) {
                        duckPlayer.createDuckPlayerUriFromYoutubeNoCookie(uri)?.let {
                            withContext(dispatchers.main()) {
                                pageChanged(it, stateChange.title)
                            }
                        }
                    } else {
                        withContext(dispatchers.main()) {
                            evaluateDuckAIPage(stateChange.url)
                            pageChanged(stateChange.url, stateChange.title)
                        }
                    }
                    ctaViewState.value?.cta?.let { cta ->
                        if (cta is BrokenSitePromptDialogCta) {
                            withContext(dispatchers.main()) {
                                command.value = HideBrokenSitePromptCta(cta)
                            }
                        }
                    }
                }
            }

            is WebNavigationStateChange.PageCleared -> pageCleared()
            is WebNavigationStateChange.UrlUpdated -> {
                val uri = stateChange.url.toUri()
                viewModelScope.launch(dispatchers.io()) {
                    if (duckPlayer.getDuckPlayerState() == ENABLED && duckPlayer.isSimulatedYoutubeNoCookie(uri)) {
                        duckPlayer.createDuckPlayerUriFromYoutubeNoCookie(uri)?.let {
                            withContext(dispatchers.main()) {
                                urlUpdated(it)
                            }
                        }
                    } else {
                        withContext(dispatchers.main()) {
                            urlUpdated(stateChange.url)
                        }
                    }
                }
                ctaViewState.value?.cta?.let { cta ->
                    if (cta is BrokenSitePromptDialogCta) {
                        command.value = HideBrokenSitePromptCta(cta)
                    }
                }
            }

            is WebNavigationStateChange.TitleUpdated -> titleUpdated(stateChange.title)

            is WebNavigationStateChange.PageNavigationCleared -> disableUserNavigation()
            else -> {}
        }

        if ((newWebNavigationState.progress ?: 0) >= SHOW_CONTENT_MIN_PROGRESS) {
            showWebContent()
        }
        navigationAwareLoginDetector.onEvent(NavigationEvent.WebNavigationEvent(stateChange))
    }

    override fun onPageContentStart(url: String) {
        onboardingCompletionPromoPending = false
        navigationState = navigationState.onNavigationCommitted()
        showWebContent()
    }

    override fun onMainFrameNavigationDecided(loadsInThisTab: Boolean) {
        if (!isStartProgressAtIntentEnabled()) return
        if (loadsInThisTab) {
            challengeHoldCutoffJob?.cancel()
            forgetChallengePage()
            onNavigationPendingCommit()
        } else {
            onNavigationAbandoned()
        }
    }

    fun onMainFrameCommitted(statusCode: Int) {
        if (!isHoldProgressOnChallengeEnabled()) return
        navigationState = navigationState.onMainFrameCommitted(statusCode)
    }

    // Without the commit callback a stale flag would hold a normal page; the next commit's response decides again
    private fun forgetChallengePage() {
        navigationState = navigationState.forgetChallengePage()
    }

    private fun isHoldProgressOnChallengeEnabled() =
        isStartProgressAtIntentEnabled() && progressBarUpgradeFeature.holdProgressOnChallengePage().isEnabled()

    // A held bar has no page left to complete it, so every path that ends the held page's story must come through here
    private fun releaseHeldBar() {
        challengeHoldCutoffJob?.cancel()
        val wasHeld = navigationState.isHeld
        navigationState = navigationState.releaseHold()
        if (wasHeld && currentLoadingViewState().isLoading) finishLoading(finalProgress = 100)
    }

    private fun scheduleChallengeHoldCutoff() {
        challengeHoldCutoffJob?.cancel()
        challengeHoldCutoffJob = viewModelScope.launch {
            delay(CHALLENGE_HOLD_CUTOFF_MS)
            releaseHeldBar()
        }
    }

    // Released here, not in pageStarted: it is posted and can land after the next navigation became pending.
    override fun onMainFrameNavigationCommitted() {
        navigationState = navigationState.releasePendingNavigation()
    }

    override fun onNavigationFinishedWithoutCommit() {
        if (navigationState.isHttpsUpgradeInFlight) return
        onNavigationAbandoned()
    }

    private fun isStartProgressAtIntentEnabled() =
        progressBarUpgradeFeature.behaviourUpdate().isEnabled() && progressBarUpgradeFeature.startProgressAtIntent().isEnabled()

    // Pending state is only meaningful with the flag on, so every read goes through here
    private fun isAwaitingCommitAtIntent() = navigationState.isAwaitingCommitAtIntent(isStartProgressAtIntentEnabled())

    // User tapped a link or submitted a URL that will load in this tab
    private fun onNavigationIntent(url: String) {
        if (!isStartProgressAtIntentEnabled()) return
        if (!isSameDocumentNavigation(url)) {
            challengeHoldCutoffJob?.cancel()
            forgetChallengePage()
            navigationState = navigationState.releaseHold()
            navigationState = navigationState.onNavigationRequested(isStartProgressAtIntentEnabled())
            onNavigationPendingCommit()
        }
    }

    // The navigation is confirmed to load in this tab: show the bar until it commits
    private fun onNavigationPendingCommit() {
        val startAtIntent = isStartProgressAtIntentEnabled()
        navigationState = navigationState.onNavigationPendingCommit(startAtIntent)
        if (!startAtIntent) return
        currentLoadingViewState().onIntentStart()?.let { loadingViewState.value = it }
    }

    // The navigation won't commit in this tab (external app, download, SSL warning, timeout, home), so end the bar we started
    private fun onNavigationAbandoned() {
        releaseHeldBar()
        val awaitingCommit = isAwaitingCommitAtIntent()
        navigationState = navigationState.onNavigationAbandoned()
        if (!awaitingCommit) return
        val loading = currentLoadingViewState()
        val ended = loading.onNavigationAbandoned()
        when {
            ended != null -> loadingViewState.value = ended
            // The outgoing page finished while its progress was held back, so nothing else will end its bar
            loading.isLoading && navigationState.hasCompletedPageLoad -> finishLoading(finalProgress = 100)
        }
    }

    private fun startLoading(
        initialProgress: Int,
        url: String = currentLoadingViewState().url,
        trackersAnimationEnabled: Boolean = currentLoadingViewState().trackersAnimationEnabled,
    ) {
        loadingViewState.value = currentLoadingViewState().copy(
            isLoading = true,
            progress = initialProgress,
            url = url,
            trackersAnimationEnabled = trackersAnimationEnabled,
        )
    }

    // Leaves progress untouched unless finalProgress is given
    private fun finishLoading(
        finalProgress: Int = currentLoadingViewState().progress,
        url: String = currentLoadingViewState().url,
        trackersAnimationEnabled: Boolean = currentLoadingViewState().trackersAnimationEnabled,
    ) {
        loadingViewState.value = currentLoadingViewState().copy(
            isLoading = false,
            progress = finalProgress,
            url = url,
            trackersAnimationEnabled = trackersAnimationEnabled,
        )
    }

    private fun resetLoading() {
        loadingViewState.value = LoadingViewState()
    }

    private fun updateLoadingProgress(
        isLoading: Boolean,
        progress: Int,
    ) {
        // Before the commit these events belong to the outgoing page, so they must not move or complete the bar started at intent
        if (isAwaitingCommitAtIntent()) return
        loadingViewState.value = currentLoadingViewState().copy(isLoading = isLoading, progress = progress, url = site?.url ?: "")
    }

    // Stale progress=100 from the previous page would trigger tracker animations before the new page's progress events arrive
    private fun resetCompletedProgress() {
        if (progressBarUpgradeFeature.behaviourUpdate().isEnabled() && currentLoadingViewState().progress == 100) {
            loadingViewState.value = currentLoadingViewState().copy(progress = 0)
        }
    }

    // A fragment-only change is same-document: no commit follows, so a bar started for it would never end
    private fun isSameDocumentNavigation(target: String): Boolean {
        val current = url ?: return false
        // The converter can return a scheme-less URL, which the WebView loads as http
        val absoluteTarget = if (target.contains("://")) target else "http://$target"
        return absoluteTarget.contains('#') && absoluteTarget.substringBefore('#') == current.substringBefore('#')
    }

    private fun showBlankContentfNewContentDelayed() {
        logcat(INFO) { "Blank: cancel job $deferredBlankSite" }
        deferredBlankSite?.cancel()
        deferredBlankSite =
            viewModelScope.launch(dispatchers.io()) {
                withContext(dispatchers.main()) {
                    command.value = HideWebContent
                }
            }
        logcat(INFO) { "Blank: schedule new blank $deferredBlankSite" }
    }

    private fun showWebContent() {
        logcat(INFO) { "Blank: onsite changed cancel $deferredBlankSite" }
        deferredBlankSite?.cancel()
        command.value = ShowWebContent
    }

    private data class PendingAdBlockingBadge(
        val command: Command.StartAdBlockingAnimation,
        val token: Int,
    )

    private fun handleAdBlockingAnimation(
        animation: AdBlockingAnimation,
        isPageLoad: Boolean,
    ) {
        when (animation) {
            is AdBlockingAnimation.Show -> {
                adBlockingAnimationClaimed = true
                val badge = Command.StartAdBlockingAnimation(animation.icon, animation.text)
                if (isPageLoad && currentLoadingViewState().isLoading) {
                    pendingAdBlockingAnimation = PendingAdBlockingBadge(badge, adBlockingNavToken)
                } else {
                    command.value = badge
                    pendingAdBlockingAnimation = null
                }
            }
            is AdBlockingAnimation.Skip -> {
                adBlockingAnimationClaimed = false
                pendingAdBlockingAnimation = null
            }
            is AdBlockingAnimation.Retain -> Unit
        }
    }

    private fun resetAdBlockingAnimationState() {
        adBlockingAnimationJob?.cancel()
    }

    private fun flushPendingAdBlockingAnimation() {
        pendingAdBlockingAnimation?.let {
            if (it.token == adBlockingNavToken) {
                command.value = it.command
            }
        }
        pendingAdBlockingAnimation = null
    }

    fun onAdBlockingAnimationSuppressed() {
        adBlockingAnimationClaimed = false
    }

    private fun pageChanged(
        url: String,
        title: String?,
    ) {
        logcat(VERBOSE) { "Page changed: $url" }
        resetAdBlockingAnimationState()
        adBlockingAnimationJob = viewModelScope.launch {
            handleAdBlockingAnimation(
                adBlockingOmnibarAnimationProvider.getAnimation(url, pageChanged = true),
                isPageLoad = true,
            )
        }
        cleanupBlobDownloadReplyProxyMaps(url)

        hasCtaBeenShownForCurrentPage.set(false)

        if (rememberDesktopModeFeature.self().isEnabled()) {
            browserViewState.value = currentBrowserViewState().copy(
                isDesktopBrowsingMode = isDesktopModeRememberedForUrl(url),
            )
        }

        buildSiteFactory(url, title, urlUnchangedForExternalLaunchPurposes(site?.url, url))
        setAdClickActiveTabData(url)

        val currentOmnibarViewState = currentOmnibarViewState()
        omnibarViewState.value =
            currentOmnibarViewState.copy(
                queryOrFullUrl = omnibarTextForUrl(url, true),
                omnibarText = omnibarTextForUrl(url, isFullUrlEnabled.value),
                forceExpand = true,
                serpLogo = favouriteSerpLogoUrl
                    ?.takeIf { duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(url) }
                    ?.let { SerpLogo.EasterEgg(logoUrl = it, isFavourite = true) },
            )
        val currentBrowserViewState = currentBrowserViewState()
        val domain = site?.domain

        findInPageViewState.value = FindInPageViewState(visible = false)

        browserViewState.value =
            currentBrowserViewState.copy(
                browserShowing = true,
                canSaveSite = domain != null,
                addToHomeEnabled = domain != null,
                canSharePage = domain != null,
                showPrivacyShield = HighlightableButton.Visible(enabled = true),
                // Duck.ai issues aren't site breakage, they go through the feedback flow instead
                canReportSite = domain != null && !duckPlayer.isDuckPlayerUri(url) && !duckChat.isDuckChatUrl(url.toUri()),
                canChangePrivacyProtection = domain != null && !duckPlayer.isDuckPlayerUri(url),
                isPrivacyProtectionDisabled = false,
                canFindInPage = true,
                canChangeBrowsingMode = true,
                canFireproofSite = domain != null && browserMode != BrowserMode.FIRE,
                isFireproofWebsite = isFireproofWebsite(),
                canPrintPage = domain != null,
                maliciousSiteBlocked = false,
                maliciousSiteStatus = null,
            )

        if (duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(url)) {
            statisticsUpdater.refreshSearchRetentionAtb()
        }

        domain?.let { viewModelScope.launch { updateLoadingStatePrivacy(domain) } }
        domain?.let { viewModelScope.launch { updatePrivacyProtectionState(domain) } }

        allowlistRefreshTriggerJob?.cancel()
        if (domain != null) {
            allowlistRefreshTriggerJob =
                isDomainInUserAllowlist(domain)
                    .drop(count = 1) // skip current state - we're only interested in change events
                    .onEach { isInAllowList ->
                        if (isInAllowList) {
                            command.value = RefreshAndShowPrivacyProtectionDisabledConfirmation(domain)
                        } else {
                            command.value = RefreshAndShowPrivacyProtectionEnabledConfirmation(domain)
                        }
                    }.launchIn(viewModelScope)
        }

        viewModelScope.launch { updateBookmarkAndFavoriteState(url) }

        val permissionOrigin = site?.uri?.host?.asLocationPermissionOrigin()
        permissionOrigin?.let { notifyPermanentLocationPermission(permissionOrigin) }

        registerSiteVisit()

        cacheAppLink(url)

        appLinksHandler.setUserQueryState(false)
        appLinksHandler.updatePreviousUrl(url)

        ampLinks.lastAmpLinkInfo?.let { lastAmpLinkInfo ->
            if (lastAmpLinkInfo.destinationUrl == null) {
                lastAmpLinkInfo.destinationUrl = url
            }
        }

        trackingParameters.lastCleanedUrl?.let {
            trackingParameters.lastCleanedUrl = null
            enableUrlParametersRemovedFlag()
        }

        isProcessingTrackingLink = false
        isLinkOpenedInNewTab = false
        navigationState = navigationState.onPageChanged()

        automaticSavedLoginsMonitor.clearAutoSavedLoginId(tabId)
    }

    private fun cleanupBlobDownloadReplyProxyMaps(url: String) {
        fixedReplyProxyMap.keys.retainAll { sameOrigin(it, url) }
    }

    private fun setAdClickActiveTabData(url: String?) {
        val sourceTabId = tabRepository.liveSelectedTab.value?.sourceTabId
        val sourceTabUrl =
            tabRepository.liveTabs.value
                ?.firstOrNull { it.tabId == sourceTabId }
                ?.url
        adClickManager.setActiveTabId(tabId, url, sourceTabId, sourceTabUrl)
    }

    private fun cacheAppLink(url: String?) {
        val urlType = specialUrlDetector.determineType(url)
        if (urlType is AppLink) {
            updatePreviousAppLink(urlType)
        } else {
            clearPreviousAppLink()
        }
    }

    private suspend fun updateLoadingStatePrivacy(domain: String) {
        val privacyProtectionDisabled = isPrivacyProtectionDisabled(domain)
        withContext(dispatchers.main()) {
            val site = site
            val isTrackersAnimationEnabled = isTrackersAnimationEnabled(
                privacyProtectionDisabled = privacyProtectionDisabled,
                maliciousSiteBlocked = currentBrowserViewState().maliciousSiteBlocked,
                site = site,
                previousUrl = previousUrl,
            )

            previousUrl = site?.url

            loadingViewState.value = currentLoadingViewState().copy(
                trackersAnimationEnabled = isTrackersAnimationEnabled,
                url = site?.url ?: "",
            )
        }
    }

    private fun isTrackersAnimationEnabled(
        privacyProtectionDisabled: Boolean,
        maliciousSiteBlocked: Boolean,
        site: Site?,
        previousUrl: String?,
    ): Boolean {
        if (!settingsDataStore.showTrackersCountInAddressBar) {
            return false
        }
        val canShowTrackerAnimation = !(privacyProtectionDisabled || maliciousSiteBlocked) &&
            site?.privacyProtection() ?: PrivacyShield.UNKNOWN != PrivacyShield.UNPROTECTED

        val shouldAnimate = addressBarTrackersAnimationManager
            .shouldShowAnimation(currentUrl = site?.url, lastAnimatedUrl = previousUrl)

        return shouldAnimate && canShowTrackerAnimation
    }

    private suspend fun updatePrivacyProtectionState(domain: String) {
        val privacyProtectionDisabled = isPrivacyProtectionDisabled(domain)
        withContext(dispatchers.main()) {
            browserViewState.value = currentBrowserViewState().copy(isPrivacyProtectionDisabled = privacyProtectionDisabled)
        }
    }

    private suspend fun isPrivacyProtectionDisabled(domain: String): Boolean =
        withContext(dispatchers.io()) {
            userAllowListRepository.isDomainInUserAllowList(domain) || contentBlocking.isAnException(domain)
        }

    private fun isDomainInUserAllowlist(domain: String): Flow<Boolean> =
        userAllowListRepository
            .domainsInUserAllowListFlow()
            .map { allowlistedDomains -> domain in allowlistedDomains }
            .distinctUntilChanged()

    private suspend fun updateBookmarkAndFavoriteState(url: String) {
        val bookmark = getBookmark(url)
        val favorite = getFavorite(url)
        withContext(dispatchers.main()) {
            browserViewState.value =
                currentBrowserViewState().copy(
                    bookmark = bookmark?.copy(isFavorite = favorite != null),
                    favorite = favorite,
                )
        }
    }

    private suspend fun getBookmark(url: String): Bookmark? =
        withContext(dispatchers.io()) {
            savedSitesRepository.getBookmark(url)
        }

    private suspend fun getBookmarkFolder(bookmark: Bookmark?): BookmarkFolder? {
        if (bookmark == null) return null
        return withContext(dispatchers.io()) {
            savedSitesRepository.getFolder(bookmark.parentId)
        }
    }

    private suspend fun getFavorite(url: String): Favorite? =
        withContext(dispatchers.io()) {
            savedSitesRepository.getFavorite(url)
        }

    private fun notifyPermanentLocationPermission(domain: String) {
        viewModelScope.launch(dispatchers.io()) {
            if (sitePermissionsManager.hasSitePermanentPermission(domain, LocationPermissionRequest.RESOURCE_LOCATION_PERMISSION)) {
                logcat { "Location Permission: domain $domain site url ${site?.url} has location permission" }
                if (!locationPermissionMessages.containsKey(domain)) {
                    logcat { "Location Permission: We haven't shown message for $domain this session" }
                    setDomainHasLocationPermissionShown(domain)
                    if (shouldShowLocationPermissionMessage(domain)) {
                        logcat { "Location Permission: Show location permission for $domain" }
                        withContext(dispatchers.main()) {
                            command.value = ShowDomainHasPermissionMessage(domain)
                        }
                    }
                }
            }
        }
    }

    private fun setDomainHasLocationPermissionShown(domain: String) {
        locationPermissionMessages[domain] = true
    }

    private fun shouldShowLocationPermissionMessage(domain: String): Boolean {
        return !duckChat.isDuckChatUrl(domain.toUri()) && !duckDuckGoUrlDetector.isDuckDuckGoUrl(domain)
    }

    override fun onHistoryUrlChanged(url: String) {
        urlUpdated(url)
    }

    private fun urlUpdated(url: String) {
        logcat(VERBOSE) { "Page url updated: $url" }
        // SPA url change: the page is already loaded, so decide and show immediately
        resetAdBlockingAnimationState()
        adBlockingAnimationJob = viewModelScope.launch {
            handleAdBlockingAnimation(
                adBlockingOmnibarAnimationProvider.getAnimation(url, pageChanged = false),
                isPageLoad = false,
            )
        }
        site?.url = url
        onSiteChanged()
        val currentOmnibarViewState = currentOmnibarViewState()
        omnibarViewState.postValue(
            currentOmnibarViewState.copy(
                queryOrFullUrl = omnibarTextForUrl(url, true),
                omnibarText = omnibarTextForUrl(url, isFullUrlEnabled.value),
                forceExpand = false,
            ),
        )
        viewModelScope.launch { updateBookmarkAndFavoriteState(url) }
    }

    private fun titleUpdated(title: String?) {
        if (title != null) {
            logcat(VERBOSE) { "Page title updated: $title" }
            viewModelScope.launch(dispatchers.main()) {
                updateTabTitle(tabId, newTitle = title)
            }
        }
    }

    @VisibleForTesting
    fun stripBasicAuthFromUrl(url: String): String {
        try {
            val uri = URI(url)
            val userInfo = uri.userInfo

            if (userInfo != null) {
                val queryStr = uri.rawQuery?.let { "?$it" } ?: ""
                val uriFragment = uri.fragment?.let { "#$it" } ?: ""
                val portStr = if (uri.port != -1) ":${uri.port}" else ""
                return "${uri.scheme}://${uri.host}$portStr${uri.path}$queryStr$uriFragment"
            }
        } catch (e: URISyntaxException) {
            logcat(ERROR) { "Failed to parse url for auth stripping: ${e.asLog()}" }
            return url
        }
        return url
    }

    private fun omnibarTextForUrl(
        url: String?,
        showFullUrl: Boolean,
    ): String {
        if (url == null) return ""
        if (duckChat.isDuckChatUrl(url.toUri())) return ""

        return if (duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(url)) {
            duckDuckGoUrlDetector.extractQuery(url) ?: url
        } else {
            val strippedAuthUrl = stripBasicAuthFromUrl(url)
            if (showFullUrl) {
                strippedAuthUrl
            } else {
                addressDisplayFormatter.getShortUrl(strippedAuthUrl)
            }
        }
    }

    private fun pageCleared() {
        pageContextJSHelper.cancelCollection(tabId)
        pdfPageContextRegistry.hide(tabId)
        logcat(VERBOSE) { "Page cleared: $url" }
        site = null
        onSiteChanged()

        val currentBrowserViewState = currentBrowserViewState()
        browserViewState.value =
            currentBrowserViewState.copy(
                canSaveSite = false,
                addToHomeEnabled = false,
                canSharePage = false,
                showPrivacyShield = HighlightableButton.Visible(enabled = false),
                canReportSite = false,
                canFireproofSite = false,
                canPrintPage = false,
                currentPdfCachedUri = null,
                currentPdfFileName = null,
            )
        logcat { "showPrivacyShield=false, showSearchIcon=true, showClearButton=true" }
    }

    override fun onMainFrameLoadStarted(navigationId: Long) {
        pageContextJSHelper.cancelCollection(tabId)
        pageLoadNavigationId = navigationId
        hasExitedFixedProgress = false
        errorPagePendingDismissal = currentBrowserViewState().browserError != OMITTED
    }

    override fun onPageLoadTimeout() {
        val state = currentBrowserViewState()
        if (state.currentPdfCachedUri != null) return
        val canShowError = state.browserShowing &&
            state.sslError == NONE &&
            !state.maliciousSiteBlocked &&
            (state.browserError == OMITTED || state.browserError == LOADING)
        if (!canShowError) return

        onNavigationAbandoned()
        errorPagePendingDismissal = false
        browserViewState.value = state.copy(
            browserError = TIMEOUT,
            redirectSuggestion = null,
            showPrivacyShield = HighlightableButton.Visible(enabled = false),
        )
        command.value = WebViewError(TIMEOUT, url.orEmpty())
        suggestRedirectJob.cancel()
    }

    override fun pageRefreshed(refreshedUrl: String) {
        logcat { "pageRefreshed URL: $url refreshedUrl $refreshedUrl" }
        if (url == null || refreshedUrl == url) {
            logcat(VERBOSE) { "Page refreshed: $refreshedUrl" }
            pageChanged(refreshedUrl, title)
        }
    }

    override fun progressChanged(
        newProgress: Int,
        webViewNavigationState: WebViewNavigationState,
    ) {
        logcat(VERBOSE) { "Loading in progress $newProgress, url: ${webViewNavigationState.currentUrl}" }

        // Always run navigation-state bookkeeping: this updates webNavigationState (consulted by
        // onUserPressedBack) and persists the resolved URL. Skipping it leaves canGoBack stale and
        // back press exits the browser instead of returning to the previous page.
        if (!currentBrowserViewState().maliciousSiteBlocked) {
            navigationStateChanged(webViewNavigationState)
        }

        if (!currentBrowserViewState().browserShowing) return

        if (newProgress == 100) {
            flushPendingAdBlockingAnimation()
        }

        // Once a page load completes, ignore subsequent progress events (iframes, subresources)
        // until a new navigation starts (pageStarted/onPageContentStart resets hasCompletedPageLoad)
        if (navigationState.ignoresProgress(progressBarUpgradeFeature.behaviourUpdate().isEnabled())) return

        var isLoading = newProgress < 100 || isProcessingTrackingLink
        val progress = currentLoadingViewState()
        if (progress.progress == newProgress) return

        var reportedProgress = if (progressBarUpgradeFeature.behaviourUpdate().isEnabled()) {
            newProgress
        } else {
            if (newProgress < FIXED_PROGRESS || isProcessingTrackingLink) FIXED_PROGRESS else newProgress
        }

        if (isHoldProgressOnChallengeEnabled()) {
            // Never emit below the held value: the bar view restarts when progress goes backwards
            if (navigationState.swallows(newProgress)) return
            if (navigationState.isChallengePage) {
                reportedProgress = minOf(reportedProgress, HELD_PROGRESS)
                if (newProgress == 100) {
                    isLoading = true
                    navigationState = navigationState.hold()
                    scheduleChallengeHoldCutoff()
                }
            } else if (navigationState.isHeld) {
                navigationState = navigationState.releaseHold()
            }
        }

        // Track the first time we escape from max progress threshold for Wide Events
        val progressThreshold = if (progressBarUpgradeFeature.behaviourUpdate().isEnabled()) UPGRADED_PROGRESS_THRESHOLD else FIXED_PROGRESS
        if (!hasExitedFixedProgress && newProgress > progressThreshold) {
            hasExitedFixedProgress = true
            pageLoadNavigationId?.let { pageLoadWideEvent.onProgressChanged(tabId, it) }
        }

        updateLoadingProgress(isLoading, reportedProgress)

        if (newProgress == 100) {
            navigationState = navigationState.onPageLoadCompleted()
            command.value = RefreshUserAgent(url, currentBrowserViewState().isDesktopBrowsingMode)
            navigationAwareLoginDetector.onEvent(NavigationEvent.PageFinished)
        }
    }

    override fun pageFinished(
        webView: WebView,
        webViewNavigationState: WebViewNavigationState,
        url: String?,
    ) {
        // Fallback in case onPageCommitVisible is not called
        if (errorPagePendingDismissal) {
            resetBrowserError()
        }
        when (currentBrowserViewState().browserError) {
            OMITTED, LOADING -> badUrlErrorPageWideEvent.onPageLoadFinished(tabId)
            BAD_URL, CONNECTION, CONNECTION_REFUSED, SSL_PROTOCOL_ERROR, TIMEOUT -> Unit
        }
        if (navigationState.isHeld) scheduleChallengeHoldCutoff()
        if (!currentBrowserViewState().maliciousSiteBlocked && site != null) {
            navigationStateChanged(webViewNavigationState)
            url?.let { prefetchFavicon(url) }

            evaluateDuckAIPage(url)
            evaluateYouTubeShortcutPrompt(url)
            serpLogoJob += viewModelScope.launch {
                evaluateSerpLogoState(url)
            }

            onDuckAiOnboardingPageFinishedIfApplicable()

            if (androidBrowserConfig.storePageContext().isEnabled()) {
                collectPageContext(Trigger.NAVIGATION, pageLoadNavigationId, isDuckAiContextualSheetVisible)
            }
        }
    }

    private suspend fun evaluateSerpLogoState(url: String?) {
        if (url != null && duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(url)) {
            val favouriteLogoUrl = serpLogos.favouriteSerpEasterEggLogoUrlFlow.firstOrNull()

            if (favouriteLogoUrl != null) {
                omnibarViewState.value = currentOmnibarViewState().copy(
                    serpLogo = SerpLogo.EasterEgg(
                        logoUrl = favouriteLogoUrl,
                        isFavourite = true,
                    ),
                )
            } else {
                command.value = ExtractSerpLogo(url)
            }
        } else {
            omnibarViewState.value = currentOmnibarViewState().copy(serpLogo = null)
        }
    }

    private fun evaluateDuckAIPage(url: String?) {
        url?.let {
            if (duckChat.isDuckChatUrl(Uri.parse(it))) {
                command.value = Command.EnableDuckAIFullScreen(currentBrowserViewState())
                if (isActiveTab()) {
                    duckAiSessionCallback.onDuckAiPageVisible(tabId, it)
                }
            } else {
                command.value = Command.DuckAIFullScreenDisabled(url)
            }
        }
    }

    override fun onPageCommitVisible(
        webViewNavigationState: WebViewNavigationState,
        url: String,
    ) {
        if (url != ABOUT_BLANK) command.value = Command.PageCommitVisible
        if (errorPagePendingDismissal) {
            resetBrowserError()
        }
        if (!currentBrowserViewState().maliciousSiteBlocked && site != null) {
            navigationStateChanged(webViewNavigationState)
            onPageContentStart(url)
        }
    }

    fun isNewTabPageShowing(viewState: BrowserViewState): Boolean =
        if (warningPageCallbackGuardFeature.self().isEnabled()) viewState.isNewTabPageShowing else !viewState.browserShowing

    override fun pageStarted(
        webViewNavigationState: WebViewNavigationState,
        activeExperiments: List<Toggle>,
    ) {
        // A reload or a new page ends a Duck.ai chat in this tab, so its waiting tool calls must not run.
        duckChatJSHelper.onChatPageGone(tabId, contextual = false)
        val viewState = currentBrowserViewState()
        if (isNewTabPageShowing(viewState)) return
        if (viewState.maliciousSiteBlocked && !maliciousSiteVisitAccepted) return
        if (viewState.sslError != NONE) return

        this.activeExperiments = activeExperiments

        browserViewState.value =
            currentBrowserViewState().copy(
                browserShowing = true,
                showPrivacyShield = HighlightableButton.Visible(enabled = false),
                fireButton = HighlightableButton.Visible(enabled = false),
                maliciousSiteBlocked = false,
            )
        navigationStateChanged(webViewNavigationState)
        navigationState = navigationState.onNavigationCommitted()
        resetCompletedProgress()

        command.value = Command.PageStarted
    }

    override fun onSitePermissionRequested(
        request: PermissionRequest,
        sitePermissionsAllowedToAsk: SitePermissions,
    ) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = ShowSitePermissionsDialog(sitePermissionsAllowedToAsk, request)
        }
    }

    private fun registerSiteVisit() {
        Schedulers.io().scheduleDirect {
            networkLeaderboardDao.incrementSitesVisited()
        }
    }

    override fun dosAttackDetected() {
        invalidateBrowsingActions()
        showErrorWithAction(R.string.dosErrorMessage)
    }

    override fun titleReceived(newTitle: String) {
        site?.title = newTitle
        command.value = ShowWebPageTitle(newTitle)
        onSiteChanged()
    }

    @AnyThread
    override fun sendEmailRequested(emailAddress: String) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = SendEmail(emailAddress)
        }
    }

    @AnyThread
    override fun dialTelephoneNumberRequested(telephoneNumber: String) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = DialNumber(telephoneNumber)
        }
    }

    @AnyThread
    override fun sendSmsRequested(telephoneNumber: String) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = SendSms(telephoneNumber)
        }
    }

    override fun surrogateDetected(surrogate: SurrogateResponse) {
        site?.surrogateDetected(surrogate)
    }

    // This is called when interceptor upgrades to https
    override fun upgradedToHttps() {
        httpsUpgraded = true
        navigationState = navigationState.onHttpsUpgraded(isStartProgressAtIntentEnabled())
    }

    override fun trackerDetected(event: TrackingEvent) {
        logcat { "Tracker detected while on $url and the document was ${event.documentUrl}" }
        if (site?.domainMatchesUrl(event.documentUrl) == true) {
            site?.trackerDetected(event)
            if (batchRequestSiteUpdates) {
                scheduleSiteUpdate()
            } else {
                onSiteChanged()
            }
        }
        updateNetworkLeaderboard(event)
    }

    private fun updateNetworkLeaderboard(event: TrackingEvent) {
        val networkName = event.entity?.name ?: return
        trackerStatsWriter.incrementNetworkCount(networkName)
    }

    override fun pageHasHttpResources(page: String) {
        if (site?.domainMatchesUrl(page) == true) {
            site?.hasHttpResources = true
            if (batchRequestSiteUpdates) {
                scheduleSiteUpdate()
            } else {
                onSiteChanged()
            }
        }
    }

    override fun pageHasHttpResources(page: Uri) {
        if (site?.domainMatchesUrl(page) == true) {
            site?.hasHttpResources = true
            if (batchRequestSiteUpdates) {
                scheduleSiteUpdate()
            } else {
                onSiteChanged()
            }
        }
    }

    // Batched counterpart of onSiteChanged() for request-triggered reports: publication is coalesced by the collector in init.
    private fun scheduleSiteUpdate() {
        httpsUpgraded = false // parity with onSiteChanged()
        siteUpdateSignal.trySend(Unit)
    }

    // A request-interception worker can replace the site while this runs; the replacement's own onSiteChanged() publishes it.
    private suspend fun publishSiteUpdate() {
        val site = site ?: return
        val privacyShield = withContext(dispatchers.io()) { site.privacyProtection() }
        withContext(dispatchers.main()) {
            if (site !== this@BrowserTabViewModel.site) return@withContext
            siteLiveData.value = site
            privacyShieldViewState.value =
                currentPrivacyShieldState().copy(privacyShield = privacyShield, trackersBlocked = site.trackerCount)
        }
    }

    override fun onCertificateReceived(certificate: SslCertificate?) {
        site?.certificate = certificate
    }

    private fun enableUrlParametersRemovedFlag() {
        site?.urlParametersRemoved = true
        onSiteChanged()
    }

    fun onAutoconsentResultReceived(result: AutoconsentResult) {
        site?.consentManaged = result.consentManaged
        site?.consentOptOutFailed = result.optOutFailed
        site?.consentSelfTestFailed = result.selfTestFailed
        site?.consentCosmeticHide = result.isCosmetic
        site?.consentRule = result.consentRule
        site?.consentReloadLoop = result.consentReloadLoop
    }

    fun onMaliciousSiteUserAction(
        action: MaliciousSiteBlockedWarningLayout.Action,
        siteUrl: Uri,
        feed: Feed,
        activeCustomTab: Boolean,
    ) {
        when (action) {
            LeaveSite -> {
                if (activeCustomTab) {
                    command.value = CloseCustomTab
                } else {
                    command.value = EscapeMaliciousSite
                    openNewTab()
                    closeCurrentTab()
                }
            }

            VisitSite -> {
                val params = mapOf(CATEGORY_KEY to feed.name.lowercase())
                pixel.fire(AppPixelName.MALICIOUS_SITE_PROTECTION_VISIT_SITE, params)
                maliciousSiteVisitAccepted = true
                command.value = BypassMaliciousSiteWarning(siteUrl, feed)
                val documentUrlString = siteUrl.toString()
                startLoading(
                    /*We set the progress to 20 so the omnibar starts animating and the user knows we are loading the page.
                     * We don't show the browser until the page actually starts loading, to prevent previous sites from briefly
                     * showing in case the URL was blocked locally and therefore never started to show*/
                    initialProgress = 20,
                    url = documentUrlString,
                    trackersAnimationEnabled = true,
                )
                omnibarViewState.value =
                    currentOmnibarViewState().copy(
                        omnibarText = if (isFullUrlEnabled.value) {
                            documentUrlString
                        } else {
                            addressDisplayFormatter.getShortUrl(
                                documentUrlString,
                            )
                        },
                        queryOrFullUrl = documentUrlString,
                        navigationChange = true,
                    )
            }

            LearnMore -> command.value = OpenBrokenSiteLearnMore(SCAM_PROTECTION_LEARN_MORE_URL)
            ReportError -> command.value = ReportBrokenSiteError("$SCAM_PROTECTION_REPORT_ERROR_URL$siteUrl")
        }
    }

    private fun onSiteChanged() {
        httpsUpgraded = false
        site?.isDesktopMode = currentBrowserViewState().isDesktopBrowsingMode
        viewModelScope.launch {
            val privacyProtection: PrivacyShield =
                withContext(dispatchers.io()) {
                    site?.privacyProtection() ?: PrivacyShield.UNKNOWN
                }
            withContext(dispatchers.main()) {
                siteLiveData.value = site
                val previousPrivacyShieldState = currentPrivacyShieldState()
                privacyShieldViewState.value =
                    previousPrivacyShieldState.copy(
                        privacyShield = privacyProtection,
                        trackersBlocked = site?.trackerCount ?: 0,
                    )
            }
            withContext(dispatchers.io()) {
                tabRepository.update(tabId, site)
            }
        }
    }

    private fun resetAutoConsent() {
        site?.consentCosmeticHide = false
        site?.consentManaged = false
        site?.consentOptOutFailed = false
        site?.consentSelfTestFailed = false
        site?.consentRule = null
        site?.consentReloadLoop = false
    }

    override fun getSite(): Site? = site

    override fun onReceivedSslError(
        handler: SslErrorHandler,
        errorResponse: SslErrorResponse,
    ) {
        if (sslCertificatesFeature.allowBypass().isEnabled()) {
            logcat { "SSLError: error received for ${errorResponse.url} and nextUrl is ${site?.nextUrl} and currentUrl is ${site?.url}" }
            if (site?.nextUrl != null && errorResponse.url != site?.nextUrl) {
                logcat { "SSLError: received ssl error for a page we are not loading, cancelling request" }
                handler.cancel()
            } else {
                badUrlErrorPageWideEvent.onOtherErrorPageDisplayed(tabId)
                onNavigationAbandoned()
                browserViewState.value =
                    currentBrowserViewState().copy(
                        browserShowing = false,
                        showPrivacyShield = HighlightableButton.Visible(enabled = false),
                        sslError = errorResponse.errorType,
                    )
                command.value = ShowSSLError(handler, errorResponse)
            }
        } else {
            logcat { "SSLError: allow bypass certificates feature disabled, cancelling request" }
            handler.cancel()
        }
    }

    override fun showFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams,
    ) {
        val mimeTypes = convertAcceptTypesToMimeTypes(fileChooserParams.acceptTypes)
        val fileChooserRequestedParams = FileChooserRequestedParams(fileChooserParams.mode, mimeTypes)
        val cameraHardwareAvailable = cameraHardwareChecker.hasCameraHardware()

        command.value =
            when {
                fileChooserParams.isCaptureEnabled -> {
                    when {
                        acceptsOnly("image/", fileChooserParams.acceptTypes) && cameraHardwareAvailable ->
                            ShowImageCamera(filePathCallback, fileChooserRequestedParams)

                        acceptsOnly("video/", fileChooserParams.acceptTypes) && cameraHardwareAvailable ->
                            ShowVideoCamera(filePathCallback, fileChooserRequestedParams)

                        acceptsOnly("audio/", fileChooserParams.acceptTypes) ->
                            ShowSoundRecorder(filePathCallback, fileChooserRequestedParams)

                        else ->
                            ShowFileChooser(filePathCallback, fileChooserRequestedParams)
                    }
                }

                fileChooserParams.acceptTypes.any { it.startsWith("image/") && cameraHardwareAvailable } ->
                    ShowExistingImageOrCameraChooser(filePathCallback, fileChooserRequestedParams, MediaStore.ACTION_IMAGE_CAPTURE)

                fileChooserParams.acceptTypes.any { it.startsWith("video/") && cameraHardwareAvailable } ->
                    ShowExistingImageOrCameraChooser(filePathCallback, fileChooserRequestedParams, MediaStore.ACTION_VIDEO_CAPTURE)

                else ->
                    ShowFileChooser(filePathCallback, fileChooserRequestedParams)
            }
    }

    private fun acceptsOnly(
        type: String,
        acceptTypes: Array<String>,
    ): Boolean = acceptTypes.filter { it.startsWith(type) }.size == acceptTypes.size

    private fun convertAcceptTypesToMimeTypes(acceptTypes: Array<String>): List<String> {
        val mimeTypeMap = MimeTypeMap.getSingleton()
        val mimeTypes = mutableSetOf<String>()
        acceptTypes.forEach { type ->
            // Attempt to convert any identified file extensions into corresponding MIME types.
            val fileExtension = MimeTypeMap.getFileExtensionFromUrl(type)
            if (fileExtension.isNotEmpty()) {
                mimeTypeMap.getMimeTypeFromExtension(type.substring(1))?.let {
                    mimeTypes.add(it)
                }
            } else {
                mimeTypes.add(type)
            }
        }
        return mimeTypes.toList()
    }

    private fun currentGlobalLayoutState(): GlobalLayoutViewState = globalLayoutState.value!!

    private fun currentAutoCompleteViewState(): AutoCompleteViewState = autoCompleteViewState.value!!

    private fun currentBrowserViewState(): BrowserViewState = browserViewState.value!!

    private fun currentFindInPageViewState(): FindInPageViewState = findInPageViewState.value!!

    private fun currentAccessibilityViewState(): AccessibilityViewState = accessibilityViewState.value!!

    private fun currentOmnibarViewState(): OmnibarViewState = omnibarViewState.value!!

    private fun currentLoadingViewState(): LoadingViewState = loadingViewState.value!!

    private fun currentCtaViewState(): CtaViewState = ctaViewState.value!!

    private fun currentPrivacyShieldState(): PrivacyShieldViewState = privacyShieldViewState.value!!

    fun triggerAutocomplete(
        query: String,
        hasFocus: Boolean,
        hasQueryChanged: Boolean,
    ) {
        val autoCompleteSuggestionsEnabled = autoCompleteSettings.autoCompleteSuggestionsEnabled

        // With two-phase timing the pipeline keeps running while the user types, so a query sent at a phase 1 mark still
        // delivers its suggestions after the next keystroke. Otherwise every keystroke restarts it.
        val keepAutoCompleteRunning = suggestQueryTiming != null &&
            hasFocus &&
            query.isNotBlank() &&
            autoCompleteSuggestionsEnabled &&
            autoCompleteJob.isActive
        if (!keepAutoCompleteRunning) autoCompleteJob.cancel()

        // When the omnibar gains focus on a non-SERP page, it programmatically expands the shortened URL
        // to the full URL. That isn't a user-initiated change, so treat the text as unchanged when it
        // matches the page URL.
        val currentUrl = url
        val onSerp = currentUrl != null && duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(currentUrl)
        val prefilledFromPage = if (currentUrl != null && !onSerp) {
            currentUrl
        } else {
            null
        }
        val effectiveHasQueryChanged = hasQueryChanged && query != prefilledFromPage

        // determine if empty list to be shown, or existing search results
        val autoCompleteSearchResults =
            if (query.isBlank() || !hasFocus) {
                AutoCompleteResult(query, emptyList())
            } else {
                currentAutoCompleteViewState().searchResults
            }

        // On SERP, autocomplete should appear immediately on focus — the user almost always wants to
        // refine the pre-filled query, so suggestions are useful even before any text change.
        val showAutoCompleteSuggestions =
            hasFocus && query.isNotBlank() && (effectiveHasQueryChanged || onSerp) && autoCompleteSuggestionsEnabled
        val showFocusedView =
            if (!showAutoCompleteSuggestions) {
                val urlFocused =
                    hasFocus && query.isNotBlank() && !effectiveHasQueryChanged &&
                        (UriString.isWebUrl(query) || duckPlayer.isDuckPlayerUri(query))
                val emptyQueryBrowsing = query.isBlank() && currentBrowserViewState().browserShowing
                hasFocus && (urlFocused || emptyQueryBrowsing)
            } else {
                false
            }

        autoCompleteViewState.value =
            currentAutoCompleteViewState()
                .copy(
                    showSuggestions = showAutoCompleteSuggestions,
                    showFocusedView = showFocusedView,
                    searchResults = autoCompleteSearchResults,
                )

        if (!hasFocus || query.isBlank()) {
            autoCompleteSessionStartedAtMillis = null
        } else if (autoCompleteSessionStartedAtMillis == null && effectiveHasQueryChanged && query.trim() != autoCompleteSessionPrefill) {
            autoCompleteSessionStartedAtMillis = currentTimeProvider.elapsedRealtime()
        }

        if (hasFocus && autoCompleteSuggestionsEnabled) {
            autoCompleteStateFlow.value = query.trim()
        }

        // Started after the query update so the new pipeline's first value is this query, not the previous one: with
        // throttling, that first value is the one sent without delay.
        if (!keepAutoCompleteRunning) configureAutoComplete()
    }

    fun onSearchInputOpened(prefill: String) {
        autoCompleteSessionStartedAtMillis = null
        autoCompleteSessionPrefill = prefill.trim()
    }

    /**
     * Notify the viewmodel that the omnibar finished rendering [text]. Feeds the
     * [omnibarAutocompleteCache] so the native-input widget can restore the omnibar's
     * autocomplete state on close. Distinct from [Omnibar.OmnibarTextListener.onOmnibarTextChanged],
     * which is the user-typing callback.
     */
    fun onOmnibarTextRendered(text: String) {
        omnibarTextStateFlow.value = text
    }

    /**
     * Restore the autocomplete view state from [omnibarAutocompleteCache] for [forQuery].
     * Returns the cached result when it matched and was applied (null otherwise); callers
     * should also refresh any adapter holding the suggestions since the renderer's
     * `renderIfChanged` may skip a re-render for an equal view state.
     *
     * `showSuggestions` and `showFocusedView` are forced to false — the caller decides
     * whether to surface the list.
     */
    fun restoreOmnibarAutocomplete(forQuery: String): AutoCompleteResult? {
        val cached = omnibarAutocompleteCache.value
        val current = autoCompleteViewState.value ?: return null
        val restored = current.copy(
            searchResults = cached,
            showSuggestions = false,
            showFocusedView = false,
        )
        autoCompleteViewState.value = restored
        lastAutoCompleteState = restored
        return if (cached.query != forQuery || cached.suggestions.isEmpty()) {
            null
        } else {
            cached
        }
    }

    fun onBookmarkMenuClicked() {
        val url = url ?: return
        viewModelScope.launch {
            val bookmark = currentBrowserViewState().bookmark
            if (bookmark != null) {
                pixel.fire(AppPixelName.MENU_ACTION_EDIT_BOOKMARK_PRESSED.pixelName)
                onEditSavedSiteRequested(bookmark)
            } else {
                pixel.fire(AppPixelName.MENU_ACTION_ADD_BOOKMARK_PRESSED.pixelName)
                saveSiteBookmark(url, title ?: "")
            }
        }
    }

    fun onFavoriteMenuClicked() {
        val url = url ?: return
        viewModelScope.launch {
            val favorite = currentBrowserViewState().favorite
            if (favorite != null) {
                pixel.fire(AppPixelName.MENU_ACTION_REMOVE_FAVORITE_PRESSED.pixelName)
                onDeleteFavoriteRequested(favorite)
            } else {
                pixel.fire(AppPixelName.MENU_ACTION_ADD_FAVORITE_PRESSED.pixelName)
                pixel.fire(SavedSitesPixelName.MENU_ACTION_ADD_FAVORITE_PRESSED_DAILY.pixelName, type = Daily())
                saveFavoriteSite(url, title ?: "")
            }
        }
    }

    private suspend fun saveSiteBookmark(
        url: String,
        title: String,
    ) {
        val savedBookmark =
            withContext(dispatchers.io()) {
                if (url.isNotBlank()) {
                    faviconManager.persistCachedFavicon(tabId, url)
                }
                savedSitesRepository.insertBookmark(url, title)
            }
        val bookmarkFolder = getBookmarkFolder(savedBookmark)
        withContext(dispatchers.main()) {
            command.value = ShowSavedSiteAddedConfirmation(SavedSiteChangedViewState(savedBookmark, bookmarkFolder))
        }
    }

    private fun saveFavoriteSite(
        url: String,
        title: String,
    ) {
        viewModelScope.launch {
            val favorite =
                withContext(dispatchers.io()) {
                    if (url.isNotBlank()) {
                        faviconManager.persistCachedFavicon(tabId, url)
                        savedSitesRepository.insertFavorite(title = title, url = url)
                    } else {
                        null
                    }
                }
            favorite?.let {
                withContext(dispatchers.io()) {
                    hiddenIds.emit(
                        hiddenIds.value.copy(
                            favorites = hiddenIds.value.favorites - favorite.id,
                        ),
                    )
                }
            }
        }
    }

    fun onFireproofWebsiteMenuClicked() {
        val domain = site?.domain ?: return
        viewModelScope.launch {
            if (currentBrowserViewState().isFireproofWebsite) {
                val fireproofWebsiteEntity = FireproofWebsiteEntity(domain)
                fireproofWebsiteRepository.removeFireproofWebsite(fireproofWebsiteEntity)
                command.value = DeleteFireproofConfirmation(fireproofWebsiteEntity = fireproofWebsiteEntity)
                pixel.fire(AppPixelName.FIREPROOF_WEBSITE_REMOVE)
            } else {
                fireproofWebsiteRepository.fireproofWebsite(domain)?.let {
                    pixel.fire(AppPixelName.FIREPROOF_WEBSITE_ADDED)
                    command.value = ShowFireproofWebSiteConfirmation(fireproofWebsiteEntity = it)
                    faviconManager.persistCachedFavicon(tabId, url = domain)
                }
            }
        }
    }

    fun onFireproofLoginDialogShown() {
        viewModelScope.launch {
            fireproofDialogsEventHandler.onFireproofLoginDialogShown()
        }
    }

    fun onUserConfirmedFireproofDialog(domain: String) {
        viewModelScope.launch {
            fireproofDialogsEventHandler.onUserConfirmedFireproofDialog(domain)
        }
    }

    fun onUserDismissedFireproofLoginDialog() {
        viewModelScope.launch {
            fireproofDialogsEventHandler.onUserDismissedFireproofLoginDialog()
        }
    }

    fun onDisableLoginDetectionDialogShown() {
        viewModelScope.launch(dispatchers.io()) {
            fireproofDialogsEventHandler.onDisableLoginDetectionDialogShown()
        }
    }

    fun onUserConfirmedDisableLoginDetectionDialog() {
        viewModelScope.launch(dispatchers.io()) {
            fireproofDialogsEventHandler.onUserConfirmedDisableLoginDetectionDialog()
        }
    }

    fun onUserDismissedDisableLoginDetectionDialog() {
        viewModelScope.launch(dispatchers.io()) {
            fireproofDialogsEventHandler.onUserDismissedDisableLoginDetectionDialog()
        }
    }

    fun onFireproofWebsiteSnackbarUndoClicked(fireproofWebsiteEntity: FireproofWebsiteEntity) {
        viewModelScope.launch(dispatchers.io()) {
            fireproofWebsiteRepository.removeFireproofWebsite(fireproofWebsiteEntity)
            pixel.fire(AppPixelName.FIREPROOF_WEBSITE_UNDO)
        }
    }

    fun onUserDismissedAutomaticFireproofLoginDialog() {
        viewModelScope.launch {
            fireproofDialogsEventHandler.onUserDismissedAutomaticFireproofLoginDialog()
        }
    }

    fun onUserFireproofSiteInAutomaticFireproofLoginDialog(domain: String) {
        viewModelScope.launch(dispatchers.io()) {
            fireproofDialogsEventHandler.onUserRequestedAskEveryTime(domain)
        }
    }

    fun onUserEnabledAutomaticFireproofLoginDialog(domain: String) {
        viewModelScope.launch(dispatchers.io()) {
            fireproofDialogsEventHandler.onUserEnabledAutomaticFireproofing(domain)
        }
    }

    fun onRemoveFireproofWebsiteSnackbarUndoClicked(fireproofWebsiteEntity: FireproofWebsiteEntity) {
        viewModelScope.launch(dispatchers.io()) {
            fireproofWebsiteRepository.fireproofWebsite(fireproofWebsiteEntity.domain)
            pixel.fire(AppPixelName.FIREPROOF_REMOVE_WEBSITE_UNDO)
        }
    }

    override fun onFavouriteEdited(favorite: Favorite) {
        viewModelScope.launch(dispatchers.io()) {
            savedSitesRepository.updateFavourite(favorite)
        }
    }

    override fun onBookmarkEdited(
        bookmark: Bookmark,
        oldFolderId: String,
        updateFavorite: Boolean,
    ) {
        viewModelScope.launch(dispatchers.io()) {
            savedSitesRepository.updateBookmark(bookmark, oldFolderId, updateFavorite)
        }
    }

    override fun onFavoriteAdded() {
        pixel.fire(SavedSitesPixelName.EDIT_BOOKMARK_ADD_FAVORITE_TOGGLED)
        pixel.fire(SavedSitesPixelName.EDIT_BOOKMARK_ADD_FAVORITE_TOGGLED_DAILY)
    }

    override fun onFavoriteRemoved() {
        pixel.fire(SavedSitesPixelName.EDIT_BOOKMARK_REMOVE_FAVORITE_TOGGLED)
    }

    override fun onSavedSiteDeleted(savedSite: SavedSite) {
        onDeleteSavedSiteRequested(savedSite)
    }

    override fun onSavedSiteDeleteCancelled() {
        pixel.fire(SavedSitesPixelName.EDIT_BOOKMARK_DELETE_BOOKMARK_CANCELLED)
    }

    override fun onSavedSiteDeleteRequested() {
        pixel.fire(SavedSitesPixelName.EDIT_BOOKMARK_DELETE_BOOKMARK_CLICKED)
    }

    fun onEditSavedSiteRequested(savedSite: SavedSite) {
        viewModelScope.launch(dispatchers.io()) {
            val bookmarkFolder =
                if (savedSite is Bookmark) {
                    getBookmarkFolder(savedSite)
                } else {
                    null
                }

            withContext(dispatchers.main()) {
                command.value =
                    ShowEditSavedSiteDialog(
                        SavedSiteChangedViewState(
                            savedSite,
                            bookmarkFolder,
                        ),
                    )
            }
        }
    }

    fun onBrokenSiteSelected(reportFlow: BrokenSiteData.ReportFlow = MENU) {
        command.value = BrokenSiteFeedback(BrokenSiteData.fromSite(site, reportFlow = reportFlow))
    }

    fun onInternalFeedbackSelected() {
        command.value = OpenInNewTab(INTERNAL_FEEDBACK_URL, tabId)
    }

    fun onPrivacyProtectionMenuClicked(clickedFromCustomTab: Boolean = false) {
        val domain = site?.domain ?: return
        appCoroutineScope.launch(dispatchers.io()) {
            if (isPrivacyProtectionDisabled(domain)) {
                removeFromAllowList(domain, clickedFromCustomTab)
            } else {
                performToggleReportCheck()
                addToAllowList(domain, clickedFromCustomTab)
            }
        }
    }

    private suspend fun performToggleReportCheck() {
        if (toggleReports.shouldPrompt()) {
            withContext(dispatchers.main()) {
                command.value = ToggleReportFeedback(opener = DashboardOpener.MENU)
            }
        }
    }

    private suspend fun addToAllowList(
        domain: String,
        clickedFromCustomTab: Boolean,
    ) {
        if (clickedFromCustomTab) {
            pixel.fire(CustomTabPixelNames.CUSTOM_TABS_MENU_DISABLE_PROTECTIONS_ALLOW_LIST_ADD)
        } else {
            pixel.fire(AppPixelName.BROWSER_MENU_ALLOWLIST_ADD, type = Count)
        }
        userAllowListRepository.addDomainToUserAllowList(domain)
        privacyProtectionTogglePlugin.getPlugins().forEach {
            it.onToggleOff(PrivacyToggleOrigin.MENU)
        }
        withContext(dispatchers.main()) {
            browserViewState.value = currentBrowserViewState().copy(isPrivacyProtectionDisabled = true)
        }
    }

    private suspend fun removeFromAllowList(
        domain: String,
        clickedFromCustomTab: Boolean,
    ) {
        if (clickedFromCustomTab) {
            pixel.fire(CustomTabPixelNames.CUSTOM_TABS_MENU_DISABLE_PROTECTIONS_ALLOW_LIST_REMOVE)
        } else {
            pixel.fire(AppPixelName.BROWSER_MENU_ALLOWLIST_REMOVE, type = Count)
        }
        userAllowListRepository.removeDomainFromUserAllowList(domain)
        privacyProtectionTogglePlugin.getPlugins().forEach {
            it.onToggleOn(PrivacyToggleOrigin.MENU)
        }
        withContext(dispatchers.main()) {
            browserViewState.value = currentBrowserViewState().copy(isPrivacyProtectionDisabled = false)
        }
    }

    fun onUserSelectedToEditQuery(query: String) {
        command.value = EditWithSelectedQuery(query)
    }

    fun userLongPressedInWebView(
        target: LongPressTarget,
        menu: ContextMenu,
    ) {
        logcat(INFO) { "Long pressed on ${target.type}, (url=${target.url}), (image url = ${target.imageUrl})" }
        longPressHandler.handleLongPress(target.type, target.url, menu, target.imageUrl)
    }

    fun userSelectedItemFromLongPressMenu(
        longPressTarget: LongPressTarget,
        item: MenuItem,
    ): Boolean {
        val requiredAction = longPressHandler.userSelectedMenuItem(longPressTarget, item)
        logcat { "Required action from long press is $requiredAction" }
        return onLongPressRequiredAction(longPressTarget, requiredAction)
    }

    fun onLongPressRequiredAction(
        longPressTarget: LongPressTarget,
        requiredAction: RequiredAction,
    ): Boolean {
        return when (requiredAction) {
            is RequiredAction.OpenInNewTab -> {
                if (subscriptions.shouldLaunchSubscriptionForUrl(requiredAction.url)) {
                    command.value = LaunchSubscription(requiredAction.url.toUri())
                    return true
                }
                duckAiSessionCallback.onExitIntent(tabId, DuckAiSessionExitTrigger.NEW_TAB_OPENED)
                command.value = GenerateWebViewPreviewImage
                command.value = OpenInNewTab(query = requiredAction.url, sourceTabId = tabId)
                true
            }

            is RequiredAction.OpenInFireTab -> {
                if (subscriptions.shouldLaunchSubscriptionForUrl(requiredAction.url)) {
                    command.value = LaunchSubscription(requiredAction.url.toUri())
                    return true
                }
                duckAiSessionCallback.onExitIntent(tabId, DuckAiSessionExitTrigger.FIRE_TAB_OPENED)
                command.value = GenerateWebViewPreviewImage
                command.value = OpenInFireTab(
                    query = requiredAction.url,
                    sourceTabId = if (browserMode == BrowserMode.FIRE) tabId else null,
                )
                true
            }

            is RequiredAction.OpenInNewBackgroundTab -> {
                if (subscriptions.shouldLaunchSubscriptionForUrl(requiredAction.url)) {
                    command.value = LaunchSubscription(requiredAction.url.toUri())
                    return true
                }
                command.value = GenerateWebViewPreviewImage
                viewModelScope.launch { openInNewBackgroundTab(requiredAction.url) }
                true
            }

            is RequiredAction.DownloadFile -> {
                command.value = DownloadImage(requiredAction.url, false)
                true
            }

            is RequiredAction.ShareLink -> {
                command.value = ShareLink(requiredAction.url)
                true
            }

            is RequiredAction.CopyLink -> {
                command.value = CopyLink(requiredAction.url)
                true
            }

            is RequiredAction.AskDuckAiAboutImage -> {
                askDuckAiJob += viewModelScope.launch {
                    when (duckAiAskActions.askAboutImage(requiredAction.url, currentBrowserViewState().isDesktopBrowsingMode, tabId)) {
                        AskAboutImageResult.NotAsked -> command.value = Command.ShowSnackbar(R.string.askDuckAiAboutImageFailed)
                        AskAboutImageResult.AttachedToContextualChat -> command.value = Command.LaunchDuckAIContextualSheet
                        AskAboutImageResult.OpenedNewChat -> Unit
                    }
                }
                true
            }

            RequiredAction.None -> {
                false
            }
        }
    }

    suspend fun openInNewBackgroundTab(url: String) {
        tabRepository.addNewTabAfterExistingTab(url, tabId)
        command.value = OpenInNewBackgroundTab(url)
    }

    suspend fun returnToHatch(
        currentTabId: String,
        targetMode: BrowserMode,
        targetTabId: String,
        navigateFallback: (BrowserMode, String) -> Unit,
    ) {
        val selectedTargetAtomically =
            targetMode == BrowserMode.REGULAR &&
                newTabReturnHatchFeature.closeNewTabOnReturn().isEnabled() &&
                tabAtomicOperations.deleteSelectedBlankTabAndSelectTarget(currentTabId, targetTabId)

        if (!selectedTargetAtomically) {
            navigateFallback(targetMode, targetTabId)
        }
    }

    fun onFindInPageSelected() {
        findInPageViewState.value = FindInPageViewState(visible = true)
    }

    fun userFindingInPage(searchTerm: String) {
        val currentViewState = currentFindInPageViewState()
        if (!currentViewState.visible && searchTerm.isEmpty()) {
            return
        }

        var findInPage = currentViewState.copy(visible = true, searchTerm = searchTerm)
        if (searchTerm.isEmpty()) {
            findInPage = findInPage.copy(showNumberMatches = false)
        }
        findInPageViewState.value = findInPage
        command.value = FindInPageCommand(searchTerm)
    }

    fun dismissFindInView() {
        findInPageViewState.value = currentFindInPageViewState().copy(visible = false, searchTerm = "")
        command.value = DismissFindInPage
    }

    fun onFindResultsReceived(
        activeMatchOrdinal: Int,
        numberOfMatches: Int,
    ) {
        val activeIndex = if (numberOfMatches == 0) 0 else activeMatchOrdinal + 1
        val currentViewState = currentFindInPageViewState()
        findInPageViewState.value =
            currentViewState.copy(
                showNumberMatches = true,
                activeMatchIndex = activeIndex,
                numberMatches = numberOfMatches,
            )
    }

    fun onWebSessionRestored() {
        globalLayoutState.value = Browser(isNewTabState = false)
    }

    fun onChangeBrowserModeClicked() {
        val uri = site?.uri ?: return
        val desktopSiteRequested = !currentBrowserViewState().isDesktopBrowsingMode

        if (rememberDesktopModeFeature.self().isEnabled()) {
            if (desktopSiteRequested) {
                desktopModeSettings.rememberDesktopMode(uri.toString())
            } else {
                desktopModeSettings.forgetDesktopMode(uri.toString())
            }
        }

        pixel.fire(
            if (desktopSiteRequested) {
                AppPixelName.MENU_ACTION_DESKTOP_SITE_ENABLE_PRESSED
            } else {
                AppPixelName.MENU_ACTION_DESKTOP_SITE_DISABLE_PRESSED
            },
        )

        reloadInMode(desktopSiteRequested)
    }

    // Applies [desktop] and re-loads via Navigate (loadUrl), not Refresh (reload), so the WebView does a
    // fresh layout that re-applies overview mode and reframes the page to fit (reload() keeps the old zoom).
    private fun reloadInMode(desktop: Boolean) {
        val uri = site?.uri ?: return
        browserViewState.value = currentBrowserViewState().copy(isDesktopBrowsingMode = desktop)
        command.value = RefreshUserAgent(uri.toString(), desktop)
        site?.isDesktopMode = desktop

        val targetUrl = if (desktop && uri.isMobileSite) uri.toDesktopUri().toString() else uri.toString()
        logcat(INFO) { "Reloading $targetUrl in ${if (desktop) "desktop" else "mobile"} mode" }
        badUrlErrorPageWideEvent.onBadUrlErrorPageExited(tabId)
        command.value = NavigationCommand.Navigate(targetUrl, getUrlHeaders(targetUrl))
    }

    private fun initializeViewStates() {
        initializeDefaultViewStates()
        viewModelScope.launch {
            initializeViewStatesFromPersistedData()
        }
    }

    private fun initializeDefaultViewStates() {
        globalLayoutState.value = Browser()
        browserViewState.value = BrowserViewState()
        resetLoading()
        autoCompleteViewState.value = AutoCompleteViewState()
        omnibarViewState.value = OmnibarViewState()
        findInPageViewState.value = FindInPageViewState()
        ctaViewState.value = CtaViewState()
        privacyShieldViewState.value = PrivacyShieldViewState()
        accessibilityViewState.value = AccessibilityViewState()
    }

    private suspend fun initializeViewStatesFromPersistedData() {
        withContext(dispatchers.io()) {
            val addToHomeSupported = addToHomeCapabilityDetector.isAddToHomeSupported()
            val showAutofill = autofillCapabilityChecker.canAccessCredentialManagementScreen()
            val showDuckChat = duckAiFeatureState.showPopupMenuShortcut.value
            val showDuckChatHistory = duckChat.isChatHistoryAvailable()

            withContext(dispatchers.main()) {
                browserViewState.value =
                    currentBrowserViewState().copy(
                        addToHomeVisible = addToHomeSupported,
                        showAutofill = showAutofill,
                        showDuckChatOption = showDuckChat,
                        showDuckChatHistoryOption = showDuckChatHistory,
                    )
            }
        }
    }

    fun onSetDefaultBrowserSelected() {
        additionalDefaultBrowserPrompts.onSetAsDefaultPopupMenuItemSelected()
    }

    fun onShareSelected() {
        url?.let {
            viewModelScope.launch(dispatchers.io()) {
                transformUrlToShare(it).let {
                    withContext(dispatchers.main()) {
                        command.value = ShareLink(it, title.orEmpty())
                    }
                }
            }
        }
    }

    fun determineShowBrowser() {
        val showBrowser = currentBrowserViewState().browserShowing || !url.isNullOrBlank()
        browserViewState.value = currentBrowserViewState().copy(browserShowing = showBrowser)
    }

    private fun showBrowser() {
        browserViewState.value = currentBrowserViewState().copy(browserShowing = true)
        globalLayoutState.value = Browser(isNewTabState = false)
    }

    override fun historicalPageSelected(stackIndex: Int) {
        badUrlErrorPageWideEvent.onBadUrlErrorPageExited(tabId)
        command.value = NavigationCommand.NavigateToHistory(stackIndex)
    }

    private suspend fun transformUrlToShare(url: String): String =
        if (duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(url)) {
            removeAtbAndSourceParamsFromSearch(url)
        } else if (duckPlayer.isDuckPlayerUri(url)) {
            transformDuckPlayerUrl(url)
        } else {
            url
        }

    private fun removeAtbAndSourceParamsFromSearch(url: String): String {
        if (!duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(url)) {
            return url
        }

        val uri = Uri.parse(url)
        val paramsToRemove = arrayOf(AppUrl.ParamKey.ATB, AppUrl.ParamKey.SOURCE)
        val parameterNames = uri.queryParameterNames.filterNot { paramsToRemove.contains(it) }
        val builder = uri.buildUpon()
        builder.clearQuery()

        for (paramName in parameterNames) {
            builder.appendQueryParameter(paramName, uri.getQueryParameter(paramName))
        }

        return builder.build().toString()
    }

    private suspend fun transformDuckPlayerUrl(url: String): String =
        if (duckPlayer.isDuckPlayerUri(url)) {
            duckPlayer.createYoutubeWatchUrlFromDuckPlayer(url.toUri()) ?: url
        } else {
            url
        }

    fun saveWebViewState(
        webView: WebView?,
        tabId: String,
    ) {
        webViewSessionStorage.saveSession(webView, tabId)
    }

    suspend fun restoreWebViewState(
        webView: WebView?,
        lastUrl: String,
    ) {
        val sessionRestored = webViewSessionStorage.restoreSession(webView, tabId)
        if (sessionRestored) {
            logcat(VERBOSE) { "Successfully restored session" }
            onWebSessionRestored()
        } else {
            val fallbackUrl = lastUrl.ifBlank { url ?: "" }
            if (fallbackUrl.isNotBlank()) {
                logcat(WARN) { "Restoring last url but page history has been lost - url=[$fallbackUrl]" }
                submitQuery(fallbackUrl, QueryOrigin.FromUser, QuerySubmissionSource.INTERNAL_NAVIGATION)
            }
        }
    }

    @SuppressLint("CheckResult")
    private fun evaluateYouTubeShortcutPrompt(url: String?) {
        if (url == null) return
        viewModelScope.launch {
            if (youTubeShortcutPrompt.claimPromptFor(url)) {
                command.value = ShowYouTubeShortcutPrompt
                appCoroutineScope.launch { youTubeShortcutExperimentMetrics.onPromptShown() }
            }
        }
    }

    fun onYouTubeShortcutAddClicked() {
        appCoroutineScope.launch { youTubeShortcutExperimentMetrics.onPromptCtaTapped() }
        viewModelScope.launch {
            val favicon = url?.let { faviconManager.loadFromDisk(tabId = tabId, url = it) }
            command.value = AddHomeShortcut(SHORTCUT_TITLE, SHORTCUT_URL, favicon)
        }
    }

    fun onPinPageToHomeSelected() {
        val currentPage = url ?: return
        val title =
            if (duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(currentPage)) {
                duckDuckGoUrlDetector.extractQuery(currentPage) ?: currentPage
            } else {
                currentPage.toUri().baseHost ?: currentPage
            }

        viewModelScope.launch {
            val favicon: Bitmap? = faviconManager.loadFromDisk(tabId = tabId, url = currentPage)
            command.value = AddHomeShortcut(title, currentPage, favicon)
        }
    }

    fun onBrowserMenuClicked(isCustomTab: Boolean) {
        command.value = LaunchPopupMenu(anchorToNavigationBar = !isCustomTab && omnibarRepository.omnibarType == OmnibarType.SPLIT)
    }

    fun onBrowserMenuLaunched(viewMode: ViewMode) {
        if (viewMode is ViewMode.Browser) {
            additionalDefaultBrowserPrompts.onBrowserMenuLaunched()
        }
        browserMenuAcknowledgement.onBrowserMenuViewed(viewMode.toBrowserViewMode())
    }

    fun onNewTabMenuItemClicked(longPress: Boolean = false): Boolean {
        val state = currentBrowserViewState()
        val isOnNewTabPage = !state.browserShowing && !state.maliciousSiteBlocked && state.sslError == NONE
        if (longPress && isOnNewTabPage) {
            return false
        }

        openNewTab()

        val browserModeParams = mapOf(PixelParameter.BROWSER_MODE to browserMode.name.lowercase())
        if (longPress) {
            pixel.fire(AppPixelName.TAB_MANAGER_NEW_TAB_LONG_PRESSED, browserModeParams)
        } else {
            val url = site?.url
            if (url != null) {
                if (duckDuckGoUrlDetector.isDuckDuckGoUrl(url)) {
                    pixel.fire(AppPixelName.MENU_ACTION_NEW_TAB_PRESSED_FROM_SERP, browserModeParams)
                } else {
                    pixel.fire(AppPixelName.MENU_ACTION_NEW_TAB_PRESSED_FROM_SITE, browserModeParams)
                }
            }
        }

        return true
    }

    fun onNavigationBarNewTabButtonClicked() {
        openNewTab()
    }

    fun onCtaShown() {
        val cta = ctaViewState.value?.cta ?: return
        viewModelScope.launch(dispatchers.io()) {
            ctaViewModel.onCtaShown(cta)
        }
    }

    private fun onDuckAiOnboardingPageFinishedIfApplicable() {
        with(currentBrowserViewState()) {
            if (!isOmnibarLockedForOnboarding || browserError != OMITTED) return
        }

        command.value = SetContentAllowsSwipeToRefresh(allowed = false)

        if (suppressDuckAiOnboardingCta) {
            duckAiOnboardingCtaUnblockJob?.cancel()
            duckAiOnboardingCtaUnblockJob = viewModelScope.launch {
                delay(2.seconds)
                unblockDuckAiOnboardingCta()
            }
        }
    }

    private suspend fun unblockDuckAiOnboardingCta() {
        if (!suppressDuckAiOnboardingCta || currentBrowserViewState().browserError != OMITTED) return
        suppressDuckAiOnboardingCta = false
        refreshCta()
    }

    suspend fun refreshCta(): Cta? {
        if (currentGlobalLayoutState() is Browser) {
            val isBrowserShowing = currentBrowserViewState().browserShowing
            val isErrorShowing = currentBrowserViewState().maliciousSiteBlocked
            if (hasCtaBeenShownForCurrentPage.get() && isBrowserShowing) return null
            val detectedRefreshPatterns = brokenSitePrompt.getUserRefreshPatterns()
            handleBreakageRefreshPatterns(detectedRefreshPatterns)
            val currentSite = siteLiveData.value
            val currentNavigationUrl = webNavigationState?.currentUrl
            val cta =
                withContext(dispatchers.io()) {
                    ctaViewModel.refreshCta(
                        dispatchers.io(),
                        isBrowserShowing && !isErrorShowing,
                        currentSite,
                        detectedRefreshPatterns,
                        suppressDuckAiOnboardingCta,
                        brokenSitePromptUrl = currentNavigationUrl,
                    )
                }
            val contextDaxDialogsShown =
                withContext(dispatchers.io()) {
                    ctaViewModel.areBubbleDaxDialogsCompleted()
                }
            if (isBrowserShowing && cta != null) hasCtaBeenShownForCurrentPage.set(true)
            val previousCta = currentCtaViewState().cta
            ctaViewState.value =
                currentCtaViewState().copy(
                    cta = cta,
                    isOnboardingCompleteInNewTabPage = contextDaxDialogsShown,
                    isBrowserShowing = isBrowserShowing,
                    isErrorShowing = isErrorShowing,
                )
            // The renderer only brings the new tab page back when onboarding counts as complete there, so a Sync suggestion
            // that stopped being due (Sync turned on, or dismissed elsewhere) is hidden explicitly.
            if (cta == null && !isBrowserShowing && previousCta is SyncAfterDeviceTransferBubbleCta) {
                command.value = HideOnboardingDaxBubbleCta(previousCta)
            }
            return cta
        }
        return null
    }

    override suspend fun showSubscriptionPromo(
        flow: SubscriptionPromoFlow,
        isFreeTrialCopy: Boolean,
    ): Boolean = withContext(dispatchers.main()) {
        if (!canShowPromo()) return@withContext false
        val currentUrl = url
        if (currentUrl != null && duckChat.isDuckChatUrl(currentUrl.toUri())) return@withContext false
        if (!currentBrowserViewState().browserShowing && currentCtaViewState().cta != null) return@withContext false
        ctaViewState.value = currentCtaViewState().copy(
            cta = SubscriptionPromoModalCta(isFreeTrialCopy = isFreeTrialCopy, flow = flow),
            isBrowserShowing = currentBrowserViewState().browserShowing,
            isErrorShowing = false,
        )
        true
    }

    private fun canShowPromo(): Boolean =
        currentGlobalLayoutState() is Browser && !currentBrowserViewState().maliciousSiteBlocked

    private fun showOrHideKeyboard(cta: Cta?, reportLandingFocus: Boolean = true) {
        val shouldHideKeyboard = cta?.shouldDropAddressBarFocusWhenShown() == true ||
            currentBrowserViewState().lastQueryOrigin == QueryOrigin.FromBookmark ||
            // A pending input mode target asks for the input, so it beats Split's show-once rule.
            (settingsDataStore.omnibarType == OmnibarType.SPLIT && alreadyShownKeyboard && inputModeTarget == null)

        logcat { "shouldHideKeyboard: $shouldHideKeyboard" }

        val focused = !shouldHideKeyboard
        command.value = if (focused) {
            alreadyShownKeyboard = true
            ShowKeyboard
        } else {
            Command.DropAddressBarFocus
        }
        if (reportLandingFocus) {
            returnSessionLandingListener.onLandingFocusCaptured(focused)
        }
    }

    fun armInputModeTarget(target: InputMode) {
        inputModeTarget = target
    }

    /**
     * The input-screen mode the next auto-launched input screen on this tab should open in, cleared as
     * it is read. Prefers this tab's own launch target (e.g. "New Tab" → Search) and falls back to
     * the post-onboarding signal (→ Duck.ai). Returns `null` when neither is armed.
     */
    fun consumeInputModeTarget(): InputMode? = inputModeTarget?.also { inputModeTarget = null }

    fun consumeInitialInputMode(): InputMode? =
        consumeInputModeTarget()
            ?: if (onboardingInputScreenLaunchTarget.consumeOpenOnDuckAi()) InputMode.DUCK_AI else null

    fun onUserClickCtaOkButton(cta: Cta) {
        viewModelScope.launch {
            ctaViewModel.onUserClickCtaOkButton(cta)
        }
        val onboardingCommand =
            when (cta) {
                is ContextualDaxDialogCta -> onOnboardingCtaOkButtonClicked(cta)
                // Stays due if the user backs out of setup; the next refresh drops it once Sync is on.
                is SyncAfterDeviceTransferBubbleCta -> LaunchSyncSetup
                is DaxBubbleCta -> {
                    onDaxBubbleCtaOkButtonClicked(cta)
                    null
                }
                is SubscriptionPromoModalCta -> {
                    appCoroutineScope.launch { youTubeShortcutExperimentMetrics.onPromptCtaTapped() }
                    viewModelScope.launch {
                        command.value = LaunchSubscription("https://duckduckgo.com/pro?origin=${cta.flow.origin}".toUri())
                    }
                    null
                }
                is BrokenSitePromptDialogCta -> onBrokenSiteCtaOkButtonClicked(cta)
                else -> null
            }
        onboardingCommand?.let {
            command.value = it
        }
    }

    fun onUserClickCtaSecondaryButton(cta: Cta) {
        viewModelScope.launch {
            ctaViewModel.onUserDismissedCta(cta, viaSkipBtn = true)
            if (cta is BrokenSitePromptDialogCta) {
                onBrokenSiteCtaDismissButtonClicked(cta)
            }

            if (cta is DaxEndBubbleCta) {
                val updatedCta = refreshCta()
                if (updatedCta != null) {
                    showOrHideKeyboard(updatedCta)
                } else {
                    command.value = HideOnboardingDaxBubbleCta(cta)
                }
            }
        }
    }

    fun onUserClickCtaDismissButton(cta: Cta) {
        viewModelScope.launch {
            ctaViewModel.onUserDismissedCta(cta, viaCloseBtn = true)
            if (cta is DaxBubbleCta) {
                command.value = HideOnboardingDaxBubbleCta(cta)
            } else if (cta is ContextualDaxDialogCta) {
                command.value = HideOnboardingDaxDialog(cta)
                if (cta is DaxTrackersBlockedContextualCta) {
                    if (currentBrowserViewState().showPrivacyShield.isHighlighted()) {
                        browserViewState.value =
                            currentBrowserViewState().copy(showPrivacyShield = HighlightableButton.Visible(highlighted = false))
                        ctaViewModel.dismissPulseAnimation()
                    }
                }
            }
        }
    }

    fun onUserDismissedCta(cta: Cta?) {
        cta?.let {
            viewModelScope.launch {
                ctaViewModel.onUserDismissedCta(it)
            }
            if (cta is DaxTrackersBlockedContextualCta &&
                currentBrowserViewState().showPrivacyShield.isHighlighted()
            ) {
                browserViewState.value = currentBrowserViewState().copy(showPrivacyShield = HighlightableButton.Visible(highlighted = false))
            }
        }
    }

    fun updateTabPreview(
        tabId: String,
        fileName: String,
    ) {
        tabRepository.updateTabPreviewImage(tabId, fileName)
    }

    fun deleteTabPreview(tabId: String) {
        tabRepository.updateTabPreviewImage(tabId, null)
        tabRepository.updateTabFavicon(tabId, null)
    }

    override fun handleAppLink(
        appLink: AppLink,
        isForMainFrame: Boolean,
        hasGesture: Boolean,
        sourceUrl: String?,
    ): Boolean {
        val appLinksEnabled = appSettingsPreferencesStore.appLinksEnabled
        val trustedCallerOverridesDisabledAppLinks = !appLinksEnabled &&
            appLinksHandler.isTrustedCaller(appLink, trustedCallerPackage(nonHttpLink = false, overridingDisabledAppLinks = true))
        return appLinksHandler.handleAppLink(
            isForMainFrame,
            appLink,
            hasGesture,
            customTab?.clientPackage ?: plainTabTrustedCaller(),
            appLinksEnabled,
            !appSettingsPreferencesStore.showAppLinksPrompt,
            trustedCallerOverridesDisabledAppLinks,
            sourceUrl,
        ) { appLinkClicked(appLink, hasGesture) }
    }

    fun openAppLink() {
        browserViewState.value?.previousAppLink?.let { appLink ->
            command.value = OpenAppLink(appLink)
        }
    }

    fun clearPreviousUrl() {
        appLinksHandler.updatePreviousUrl(null)
    }

    private fun clearPreviousAppLink() {
        browserViewState.value =
            currentBrowserViewState().copy(
                previousAppLink = null,
            )
    }

    private fun updatePreviousAppLink(appLink: AppLink) {
        browserViewState.value =
            currentBrowserViewState().copy(
                previousAppLink = appLink,
            )
    }

    private fun appLinkClicked(appLink: AppLink, hasGesture: Boolean) {
        val inCustomTab = customTab != null
        when {
            appLinksHandler.isTrustedCaller(appLink, trustedCallerPackage(nonHttpLink = false, overridingDisabledAppLinks = false)) -> {
                consumePlainTabTrust()
                // The handoff opens another app, leaving a stale tab behind; leave it, but only once
                // the app has actually launched, so a failed launch doesn't strand the user on a closed tab.
                command.value = OpenAppLink(appLink, leaveTabOnLaunch = true)
            }
            inCustomTab && appLinksHandler.isAlwaysTriggerDomain(appLink) -> command.value = OpenAppLink(appLink)
            appSettingsPreferencesStore.showAppLinksPrompt -> command.value = ShowAppLinkPrompt(appLink)
            else -> command.value = OpenAppLink(appLink)
        }
        appLinksHandler.setUserQueryState(false)
    }

    private fun trustedCallerPackage(
        nonHttpLink: Boolean,
        overridingDisabledAppLinks: Boolean,
    ): String? {
        val customTab = customTab ?: return plainTabTrustedCaller()
        val enabled = (!nonHttpLink || customTabsFeature.handleTrustedCallersNonHttpLinks().isEnabled()) &&
            (!overridingDisabledAppLinks || customTabsFeature.handleTrustedCallersWhenAppLinksDisabled().isEnabled())
        return if (enabled) customTab.clientPackage ?: customTab.referrerPackage else null
    }

    // A plain tab trusts its launching app once; a custom tab keeps its caller for the whole session.
    private fun consumePlainTabTrust() {
        if (customTab == null) plainTabLaunchingApp = null
    }

    override fun handleNonHttpAppLink(
        nonHttpAppLink: NonHttpAppLink,
        hasGesture: Boolean,
    ): Boolean {
        nonHttpAppLinkClicked(nonHttpAppLink, hasGesture)
        return true
    }

    fun nonHttpAppLinkClicked(
        appLink: NonHttpAppLink,
        hasGesture: Boolean = false,
    ) {
        if (!nonHttpAppLinkChecker.isPermitted(appLink.intent)) return
        val appLinksEnabled = appSettingsPreferencesStore.appLinksEnabled
        val trustedCaller = trustedCallerPackage(nonHttpLink = true, overridingDisabledAppLinks = !appLinksEnabled)
        if (!appLinksEnabled && trustedCaller == null) {
            navigateToFallbackUrl(appLink.fallbackUrl)
            return
        }
        if (trustedCaller != null) consumePlainTabTrust()
        command.value = HandleNonHttpAppLink(
            nonHttpAppLink = appLink,
            headers = getUrlHeaders(appLink.fallbackUrl),
            showConfirmation = appLinksEnabled && appSettingsPreferencesStore.showAppLinksPrompt,
            trustedCallerPackage = trustedCaller,
            trustedCallerOnly = !appLinksEnabled,
            leaveTabOnTrustedCallerLaunch = trustedCaller != null,
        )
    }

    fun onTrustedCallerLaunchUnavailable(fallbackUrl: String?) {
        navigateToFallbackUrl(fallbackUrl)
    }

    private fun navigateToFallbackUrl(fallbackUrl: String?) {
        fallbackUrl?.let { command.value = NavigationCommand.Navigate(it, getUrlHeaders(it)) }
    }

    fun onPrintSelected() {
        val documentName = url?.let { removeAtbAndSourceParamsFromSearch(it) }?.takeIf { it.isNotBlank() }
            ?: currentBrowserViewState().currentPdfFileName?.takeIf { it.isNotBlank() }
            ?: return
        pixel.fire(AppPixelName.MENU_ACTION_PRINT_PRESSED)
        command.value = PrintLink(documentName, defaultMediaSize())
    }

    fun printFromWebView() {
        viewModelScope.launch {
            onPrintSelected()
        }
    }

    override fun openMessageInNewTab(message: Message) {
        command.value = GenerateWebViewPreviewImage
        command.value = OpenMessageInNewTab(message, tabId)
    }

    override fun openLinkInNewTab(uri: Uri) {
        command.value = OpenInNewTab(uri.toString(), tabId)
    }

    override fun handleDuckChatUrlInCustomTab(uri: Uri): Boolean {
        if (customTab == null) return false
        if (!androidBrowserConfig.redirectDuckAiLinksFromCustomTab().isEnabled()) return false

        openDuckChatForUrl(uri)
        // Finish only the custom tab activity (not the whole task) so we don't tear down the Duck Chat
        // host activity, which the singleTask BrowserActivity may launch into the same task.
        command.value = FinishCustomTab
        return true
    }

    private fun openDuckChatForUrl(uri: Uri) {
        val queryParameter = uri.getQueryParameter(QUERY)
        if (queryParameter != null) {
            duckChat.openDuckChatWithPrefill(queryParameter, DuckChatEntryPoint.DIRECT_URL)
        } else {
            duckChat.openDuckChat(DuckChatEntryPoint.DIRECT_URL)
        }
    }

    override fun recoverFromRenderProcessGone() {
        webNavigationState?.let {
            navigationStateChanged(EmptyNavigationState(it))
        }
        invalidateBrowsingActions()
        showErrorWithAction()
    }

    override fun requiresAuthentication(request: BasicAuthenticationRequest) {
        if (request.host != site?.uri?.host) {
            omnibarViewState.value =
                currentOmnibarViewState().copy(
                    omnibarText = if (isFullUrlEnabled.value) request.site else addressDisplayFormatter.getShortUrl(request.site),
                    queryOrFullUrl = request.site,
                    forceExpand = true,
                )
            command.value = HideWebContent
        }
        command.value = RequiresAuthentication(request)
    }

    fun handleAuthentication(
        request: BasicAuthenticationRequest,
        credentials: BasicAuthenticationCredentials,
    ) {
        request.handler.proceed(credentials.username, credentials.password)
        command.value = ShowWebContent

        // Fire mode authenticates this session but never offers to save the credentials.
        if (browserMode != BrowserMode.FIRE) {
            command.value = SaveCredentials(request, credentials)
        }
    }

    fun cancelAuthentication(request: BasicAuthenticationRequest) {
        request.handler.cancel()
        command.value = ShowWebContent
    }

    fun userLaunchingTabSwitcher(
        viewMode: Omnibar.ViewMode,
        hasFocus: Boolean,
    ) {
        command.value = LaunchTabSwitcher
        browserInteractionsPlugins.getPlugins().forEach { it.onTabSwitcherSelected() }

        val browserModeParams = mapOf(PixelParameter.BROWSER_MODE to browserMode.name.lowercase())
        pixel.fire(AppPixelName.TAB_MANAGER_CLICKED, browserModeParams)
        pixel.fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_TAB_MANAGER_CLICKED)
        pixel.fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_TAB_MANAGER_CLICKED_DAILY, type = Daily())
        fireDailyLaunchPixel()

        when (viewMode) {
            is Omnibar.ViewMode.DuckAI -> {
                pixel.fire(DuckChatPixelName.DUCK_CHAT_TAB_SWITCHER_OPENED)
            }

            is Omnibar.ViewMode.NewTab -> {
                val params = mapOf(PixelParameter.FROM_FOCUSED_NTP to hasFocus.toString()) + browserModeParams
                pixel.fire(AppPixelName.TAB_MANAGER_OPENED_FROM_NEW_TAB, parameters = params)
            }

            else -> {
                val url = site?.url
                if (url != null) {
                    if (duckDuckGoUrlDetector.isDuckDuckGoUrl(url)) {
                        pixel.fire(AppPixelName.TAB_MANAGER_OPENED_FROM_SERP, browserModeParams)
                    } else {
                        pixel.fire(AppPixelName.TAB_MANAGER_OPENED_FROM_SITE, browserModeParams)
                    }
                }
            }
        }

        onUserDismissedCta(ctaViewState.value?.cta)
    }

    fun onLaunchTabSwitcherAfterTabsUndeletedRequest() {
        command.value = LaunchTabSwitcher
    }

    private fun fireDailyLaunchPixel() {
        val tabCount = viewModelScope.async(dispatchers.io()) { tabStatsBucketing.getNumberOfOpenTabs() }
        val activeTabCount = viewModelScope.async(dispatchers.io()) { tabStatsBucketing.getTabsActiveLastWeek() }
        val inactive1w = viewModelScope.async(dispatchers.io()) { tabStatsBucketing.getTabsActiveOneWeekAgo() }
        val inactive2w = viewModelScope.async(dispatchers.io()) { tabStatsBucketing.getTabsActiveTwoWeeksAgo() }
        val inactive3w = viewModelScope.async(dispatchers.io()) { tabStatsBucketing.getTabsActiveMoreThanThreeWeeksAgo() }

        viewModelScope.launch(dispatchers.io()) {
            val params =
                mapOf(
                    PixelParameter.TAB_COUNT to tabCount.await(),
                    PixelParameter.TAB_ACTIVE_7D to activeTabCount.await(),
                    PixelParameter.TAB_INACTIVE_1W to inactive1w.await(),
                    PixelParameter.TAB_INACTIVE_2W to inactive2w.await(),
                    PixelParameter.TAB_INACTIVE_3W to inactive3w.await(),
                    PixelParameter.BROWSER_MODE to browserMode.name.lowercase(),
                )
            pixel.fire(TAB_MANAGER_CLICKED_DAILY, params, emptyMap(), Daily())
        }
    }

    private fun isFireproofWebsite(domain: String? = site?.domain): Boolean {
        if (domain == null) return false
        val fireproofWebsites = fireproofWebsiteState.value
        return fireproofWebsites?.any { it.domain == domain } ?: false
    }

    private fun invalidateBrowsingActions() {
        globalLayoutState.value = Invalidated
        resetLoading()
        findInPageViewState.value = FindInPageViewState()
    }

    private fun disableUserNavigation() {
        browserViewState.value =
            currentBrowserViewState().copy(
                canGoBack = false,
                canGoForward = false,
                canReportSite = false,
                canChangeBrowsingMode = false,
                canFireproofSite = false,
            )
    }

    private fun showErrorWithAction(errorMessage: Int = R.string.crashedWebViewErrorMessage) {
        command.value =
            ShowErrorWithAction(errorMessage) {
                submitQuery(url.orEmpty(), QueryOrigin.FromUser, QuerySubmissionSource.INTERNAL_NAVIGATION)
            }
    }

    private fun recoverTabWithQuery(query: String) {
        closeCurrentTab()
        command.value = OpenInNewTab(query)
    }

    override fun redirectTriggeredByGpc() {
        navigationAwareLoginDetector.onEvent(NavigationEvent.GpcRedirect)
    }

    override fun loginDetected() {
        val currentUrl = site?.url ?: return
        navigationAwareLoginDetector.onEvent(NavigationEvent.LoginAttempt(currentUrl))
    }

    fun requestFileDownload(
        webView: WebView,
        url: String,
        contentDisposition: String?,
        mimeType: String,
        requestUserConfirmation: Boolean,
        isBlobDownloadWebViewFeatureEnabled: Boolean,
    ) {
        onNavigationAbandoned()
        if (url.startsWith("blob:")) {
            if (isBlobDownloadWebViewFeatureEnabled) {
                postMessageToConvertBlobToDataUri(webView, url)
            } else {
                command.value = ConvertBlobToDataUri(url, mimeType)
            }
            return
        }
        when (inlinePdfHandler.classifyPdfRequest(url, contentDisposition, mimeType)) {
            PdfRenderDecision.Inline -> handlePdfUrl(url, contentDisposition, mimeType, requestUserConfirmation)
            PdfRenderDecision.Fallback -> {
                pixel.fire(PdfPixelName.PDF_FALLBACK)
                sendRequestFileDownloadCommand(url, contentDisposition, mimeType, requestUserConfirmation)
            }
            PdfRenderDecision.NotApplicable -> sendRequestFileDownloadCommand(url, contentDisposition, mimeType, requestUserConfirmation)
        }
    }

    private fun handlePdfUrl(
        url: String,
        contentDisposition: String?,
        mimeType: String,
        requestUserConfirmation: Boolean,
        forceRefresh: Boolean = false,
    ) {
        if (!forceRefresh) command.value = Command.ExpandOmnibar
        startLoading(initialProgress = FIXED_PROGRESS)
        pdfDownloadJob += viewModelScope.launch {
            // downloadToCache wraps its own work in withContext(io); viewModelScope.launch
            // defaults to Main, so we stay on Main for the LiveData updates below.
            val result = inlinePdfHandler.downloadToCache(
                url,
                forceRefresh = forceRefresh,
                browserMode = browserMode,
                isDesktop = currentBrowserViewState().isDesktopBrowsingMode,
            )
            finishLoading(finalProgress = 100)
            when (result) {
                is PdfDownloadResult.Success -> {
                    val pdfTitle = inlinePdfHandler.extractFileName(url)
                    if (!forceRefresh) {
                        pixel.fire(PdfPixelName.PDF_VIEWER_OPENED)
                        pixel.fire(PdfPixelName.PDF_VIEWER_OPENED_DAILY, type = Daily())
                        pixel.fire(PdfPixelName.PDF_VIEWER_OPENED_UNIQUE, type = Unique())
                        pageChanged(url, pdfTitle)
                    }
                    onCertificateReceived(result.certificate)
                    onSiteChanged()
                    browserViewState.value = currentBrowserViewState().copy(
                        currentPdfCachedUri = result.uri,
                        currentPdfFileName = pdfTitle,
                    )
                    pageContextJSHelper.cancelCollection(tabId)
                    pdfPageContextRegistry.show(tabId, result.uri, pdfTitle, url)
                    command.value = ShowPdfInTab(url, result.uri)
                    pdfPageContextResolver.getMetadata(tabId)?.let { metadata ->
                        if (metadata.availability != DuckAiPdfMetadata.Availability.STALE) {
                            command.value = Command.PdfPageContextReceived(tabId, metadata)
                        }
                    }
                    if (customTab == null && pdfDownloadTooltipDataStore.canShow()) {
                        pdfDownloadTooltipDataStore.incrementShownCount()
                        command.value = Command.ShowPdfDownloadTooltip
                    }
                }
                is PdfDownloadResult.Failure -> {
                    pixel.fire(
                        PdfPixelName.PDF_DOWNLOAD_FAILURE,
                        parameters = mapOf("error_type" to result.errorType.paramValue),
                    )
                    sendRequestFileDownloadCommand(url, contentDisposition, mimeType, requestUserConfirmation)
                }
            }
        }
    }

    fun pdfDownloadCommands(): Flow<DownloadCommand> = pdfDownloadCommandFlow.asSharedFlow()

    /**
     * Re-publishes the current site's privacy state when the user toggles protections
     * while a PDF is showing. The WebView path relies on `webView.reload()` re-firing
     * `pageChanged`, which doesn't work for PDFs (the WebView is hidden + paused and
     * the cached PDF doesn't need to be re-fetched). [Site.privacyProtection] re-reads
     * the user allow list on every call, so [onSiteChanged] alone is enough to refresh
     * the shield variant.
     */
    fun onPrivacyProtectionToggledForPdf() {
        onSiteChanged()
    }

    /**
     * Called by the fragment when the inline PDF is hidden (back press, navigation).
     * Clears the cached PDF state so the "Download PDF" menu item disappears, and
     * re-runs [pageChanged] for the WebView's actual URL/title so the omnibar,
     * page header, and tab title revert from the PDF entry to the underlying page —
     * the same path that fires when the WebView itself navigates back.
     */
    fun onPdfHidden(
        currentWebViewUrl: String?,
        currentWebViewTitle: String?,
        currentWebViewCertificate: SslCertificate? = null,
    ) {
        pageContextJSHelper.cancelCollection(tabId)
        pdfPageContextRegistry.hide(tabId)
        if (currentBrowserViewState().currentPdfCachedUri == null) return
        browserViewState.value = currentBrowserViewState().copy(
            currentPdfCachedUri = null,
            currentPdfFileName = null,
        )
        if (!currentWebViewUrl.isNullOrBlank() && currentWebViewUrl != ABOUT_BLANK) {
            pageChanged(currentWebViewUrl, currentWebViewTitle)
            onCertificateReceived(currentWebViewCertificate)
        }
    }

    fun onDownloadPdfMenuItemClicked() {
        val state = currentBrowserViewState()
        val cachedUri = state.currentPdfCachedUri ?: return
        val fileName = state.currentPdfFileName ?: return

        viewModelScope.launch(dispatchers.io()) {
            pdfDownloadCommandFlow.emit(
                DownloadCommand.ShowDownloadStartedMessage(
                    messageId = com.duckduckgo.downloads.impl.R.string.downloadsDownloadStartedMessage,
                    fileName = fileName,
                ),
            )
            val savedFilePath = cachedFileDownloader.saveToDownloads(cachedUri, fileName, "application/pdf")
            if (savedFilePath != null) {
                val savedFileName = File(savedFilePath).name
                val contentLength = cachedUri.path?.let { File(it) }?.takeIf { it.exists() }?.length() ?: 0L
                downloadsRepository.insert(
                    DownloadItem(
                        downloadId = Random.nextLong(),
                        downloadStatus = DownloadStatus.FINISHED,
                        fileName = savedFileName,
                        contentLength = contentLength,
                        createdAt = DatabaseDateFormatter.timestamp(),
                        filePath = savedFilePath,
                    ),
                )
                newDownloadState.onDownloadComplete()
                pdfDownloadCommandFlow.emit(
                    DownloadCommand.ShowDownloadSuccessMessage(
                        messageId = com.duckduckgo.downloads.impl.R.string.downloadsDownloadFinishedMessage,
                        fileName = savedFileName,
                        filePath = savedFilePath,
                        mimeType = "application/pdf",
                    ),
                )
            } else {
                pdfDownloadCommandFlow.emit(
                    DownloadCommand.ShowDownloadFailedMessage(
                        messageId = com.duckduckgo.downloads.impl.R.string.downloadsDownloadGenericErrorMessage,
                    ),
                )
            }
        }
    }

    private fun sendRequestFileDownloadCommand(
        url: String,
        contentDisposition: String?,
        mimeType: String,
        requestUserConfirmation: Boolean,
    ) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = RequestFileDownload(url, contentDisposition, mimeType, requestUserConfirmation)
        }
    }

    @SuppressLint("RequiresFeature", "PostMessageUsage") // it's already checked in isBlobDownloadWebViewFeatureEnabled
    private fun postMessageToConvertBlobToDataUri(
        webView: WebView,
        url: String,
    ) {
        viewModelScope.launch(dispatchers.main()) {
            // main because postMessage is not always safe in another thread
            for ((key, proxies) in fixedReplyProxyMap) {
                if (sameOrigin(url.removePrefix("blob:"), key)) {
                    for (replyProxy in proxies.values) {
                        webViewCompatWrapper.postMessage(webView, replyProxy, url)
                    }
                    return@launch
                }
            }
        }
    }

    private fun sameOrigin(
        firstUrl: String,
        secondUrl: String,
    ): Boolean {
        return runCatching {
            sameOrigin(Uri.parse(firstUrl), secondUrl)
        }.getOrNull() ?: return false
    }

    private fun sameOrigin(
        firstUri: Uri,
        secondUrl: String,
    ): Boolean {
        return kotlin
            .runCatching {
                val secondUri = Uri.parse(secondUrl)

                firstUri.host == secondUri.host && firstUri.scheme == secondUri.scheme && firstUri.port == secondUri.port
            }.getOrNull() ?: return false
    }

    fun showEmailProtectionChooseEmailPrompt() {
        viewModelScope.launch(dispatchers.main()) {
            emailManager.getEmailAddress()?.let {
                command.value = ShowEmailProtectionChooseEmailPrompt(it)
            }
        }
    }

    fun consumeAliasAndCopyToClipboard() {
        emailManager.getAlias()?.let {
            command.value = CopyAliasToClipboard(it)
            pixel.enqueueFire(
                AppPixelName.EMAIL_COPIED_TO_CLIPBOARD,
                mapOf(
                    PixelParameter.COHORT to emailManager.getCohort(),
                    PixelParameter.LAST_USED_DAY to emailManager.getLastUsedDate(),
                ),
            )
            emailManager.setNewLastUsedDate()
        }
    }

    /**
     * API called after user selected to autofill a private alias into a form
     */
    fun usePrivateDuckAddress(
        originalUrl: String,
        duckAddress: String,
    ) {
        command.value = InjectEmailAddress(duckAddress = duckAddress, originalUrl = originalUrl, autoSaveLogin = true)
    }

    fun usePersonalDuckAddress(
        originalUrl: String,
        duckAddress: String,
    ) {
        command.value = InjectEmailAddress(duckAddress = duckAddress, originalUrl = originalUrl, autoSaveLogin = false)
    }

    fun download(pendingFileDownload: PendingFileDownload) {
        fileDownloader.enqueueDownload(pendingFileDownload)
    }

    fun onDeleteFavoriteSnackbarDismissed(savedSite: SavedSite) {
        delete(savedSite)
    }

    fun onDeleteSavedSiteSnackbarDismissed(savedSite: SavedSite) {
        delete(savedSite, true)
    }

    private fun delete(
        savedSite: SavedSite,
        deleteBookmark: Boolean = false,
    ) {
        appCoroutineScope.launch(dispatchers.io()) {
            if (savedSite is Bookmark || deleteBookmark) {
                faviconManager.deletePersistedFavicon(savedSite.url)
            }
            savedSitesRepository.delete(savedSite, deleteBookmark)
        }
    }

    fun onDeleteFavoriteRequested(savedSite: SavedSite) {
        hide(savedSite, DeleteFavoriteConfirmation(savedSite))
    }

    fun onDeleteSavedSiteRequested(savedSite: SavedSite) {
        hide(savedSite, DeleteSavedSiteConfirmation(savedSite))
    }

    private fun hide(
        savedSite: SavedSite,
        deleteCommand: Command,
    ) {
        viewModelScope.launch(dispatchers.io()) {
            when (savedSite) {
                is Bookmark -> {
                    hiddenIds.emit(
                        hiddenIds.value.copy(
                            bookmarks = hiddenIds.value.bookmarks + savedSite.id,
                            favorites = hiddenIds.value.favorites + savedSite.id,
                        ),
                    )
                }

                is Favorite -> {
                    hiddenIds.emit(hiddenIds.value.copy(favorites = hiddenIds.value.favorites + savedSite.id))
                }
            }
            withContext(dispatchers.main()) {
                command.value = deleteCommand
            }
        }
    }

    fun undoDelete(savedSite: SavedSite) {
        viewModelScope.launch(dispatchers.io()) {
            hiddenIds.emit(
                hiddenIds.value.copy(
                    favorites = hiddenIds.value.favorites - savedSite.id,
                    bookmarks = hiddenIds.value.bookmarks - savedSite.id,
                ),
            )
        }
    }

    fun onQuickAccessListChanged(newList: List<FavoritesQuickAccessAdapter.QuickAccessFavorite>) {
        viewModelScope.launch(dispatchers.io()) {
            savedSitesRepository.updateWithPosition(newList.map { it.favorite })
        }
    }

    fun resetErrors() {
        site?.resetErrors()
    }

    fun resetBrowserError() {
        suggestRedirectJob.cancel()
        errorPagePendingDismissal = false
        browserViewState.value = currentBrowserViewState().copy(browserError = OMITTED, redirectSuggestion = null)
        // Catches the race where pageFinished fired while browserError was still LOADING.
        onDuckAiOnboardingPageFinishedIfApplicable()
    }

    fun refreshBrowserError() {
        suggestRedirectJob.cancel()
        if (currentBrowserViewState().browserError != OMITTED && currentBrowserViewState().browserError != LOADING) {
            badUrlErrorPageWideEvent.onErrorPageRefreshed(tabId)
            browserViewState.value = currentBrowserViewState().copy(browserError = LOADING, redirectSuggestion = null)
        }
        if (currentBrowserViewState().sslError != NONE) {
            browserViewState.value = currentBrowserViewState().copy(browserShowing = true, sslError = NONE)
        }
        if (currentBrowserViewState().maliciousSiteBlocked) {
            browserViewState.value = currentBrowserViewState().copy(browserShowing = true, maliciousSiteBlocked = false, maliciousSiteStatus = null)
        }
    }

    fun onWebViewRefreshed() {
        resetTrackersCount()
        refreshBrowserError()
        resetAutoConsent()
    }

    override fun handleCloakedAmpLink(initialUrl: String) {
        isProcessingTrackingLink = true
        command.value = ExtractUrlFromCloakedAmpLink(initialUrl)
    }

    override fun startProcessingTrackingLink() {
        isProcessingTrackingLink = true
    }

    fun updateLastAmpLink(url: String) {
        ampLinks.lastAmpLinkInfo = AmpLinkInfo(ampLink = url)
    }

    override fun onUrlExtractionError(initialUrl: String) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = LoadExtractedUrl(extractedUrl = initialUrl)
        }
    }

    override fun onUrlExtracted(
        initialUrl: String,
        extractedUrl: String?,
    ) {
        val destinationUrl = ampLinks.processDestinationUrl(initialUrl, extractedUrl)
        viewModelScope.launch(dispatchers.main()) {
            command.value = LoadExtractedUrl(extractedUrl = destinationUrl)
        }
    }

    fun returnNoCredentialsWithPage(originalUrl: String) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = CancelIncomingAutofillRequest(originalUrl)
        }
    }

    fun onConfigurationChanged(orientationChanged: Boolean = false) {
        browserViewState.value =
            currentBrowserViewState().copy(
                forceRenderingTicker = System.currentTimeMillis(),
            )
        if (!orientationChanged) return
        viewModelScope.launch(dispatchers.main()) {
            command.value = Command.ReinflateBrandDesignContextualDialog
        }
    }

    fun onMessageReceived() {
        isLinkOpenedInNewTab = true
    }

    override fun linkOpenedInNewTab(): Boolean = isLinkOpenedInNewTab

    override fun isActiveTab(): Boolean {
        liveSelectedTab.value?.let {
            return it.tabId == tabId
        }

        return false
    }

    override fun onReceivedError(
        errorType: WebViewErrorResponse,
        url: String,
        errorCode: String,
    ) {
        // An error page replaces the load: reopen the gate and end the pending navigation
        releaseHeldBar()
        navigationState = navigationState.onErrorReceived(isStartProgressAtIntentEnabled())
        if (errorType != OMITTED) {
            errorPagePendingDismissal = false
            browserViewState.value =
                currentBrowserViewState().copy(
                    browserError = errorType,
                    redirectSuggestion = null,
                    showPrivacyShield = HighlightableButton.Visible(enabled = false),
                )
            if (androidBrowserConfig.errorPagePixel().isEnabled()) {
                pixel.enqueueFire(AppPixelName.ERROR_PAGE_SHOWN)
            }
            command.value = WebViewError(errorType, url)
            suggestRedirectJob.cancel() // Cancel previous in-flight job as the new errorType might not be BAD_URL
        }
        when (errorType) {
            BAD_URL -> badUrlErrorPageWideEvent.onBadUrlErrorPageDisplayed(tabId)
            CONNECTION -> badUrlErrorPageWideEvent.onConnectionErrorPageDisplayed(tabId)
            CONNECTION_REFUSED, SSL_PROTOCOL_ERROR -> badUrlErrorPageWideEvent.onOtherErrorPageDisplayed(tabId)
            OMITTED -> badUrlErrorPageWideEvent.onOmittedErrorReceived(tabId)
            LOADING, TIMEOUT -> Unit
        }
        if (errorType == BAD_URL) {
            suggestRedirectJob += viewModelScope.launch {
                suggestRedirectEvaluator.suggestRedirect(url)?.let { suggestion ->
                    badUrlErrorPageWideEvent.onRedirectSuggested(tabId)
                    browserViewState.value = currentBrowserViewState().copy(redirectSuggestion = suggestion)
                }
            }
        }
        if (androidBrowserConfig.errorCodePixel().isEnabled()) {
            pixel.enqueueFire(AppPixelName.ERROR_CODE_PIXEL, mapOf("error_code" to errorCode))
        }
    }

    override fun onReceivedMaliciousSiteWarning(
        siteUrl: Uri,
        feed: Feed,
        exempted: Boolean,
        clientSideHit: Boolean,
        isMainframe: Boolean,
    ) {
        val previousSite = site

        val siteUrlString = siteUrl.toString()

        val maliciousSiteStatus =
            when (feed) {
                MALWARE -> MaliciousSiteStatus.MALWARE
                PHISHING -> MaliciousSiteStatus.PHISHING
                SCAM -> MaliciousSiteStatus.SCAM
            }

        buildSiteFactory(
            url = siteUrlString,
            updateMaliciousSiteStatus = true,
            maliciousSiteStatus = maliciousSiteStatus,
        )

        if (!exempted) {
            badUrlErrorPageWideEvent.onOtherErrorPageDisplayed(tabId)
            if (currentBrowserViewState().maliciousSiteBlocked && previousSite?.url == url.toString()) {
                logcat { "maliciousSiteBlocked already shown for $url, previousSite: ${previousSite.url}" }
            } else {
                val params = mapOf(CATEGORY_KEY to feed.name.lowercase(), CLIENT_SIDE_HIT_KEY to clientSideHit.toString())
                pixel.fire(AppPixelName.MALICIOUS_SITE_PROTECTION_ERROR_SHOWN, params)
            }
            logcat { "Received MaliciousSiteWarning for $url, feed: $feed, exempted: false, clientSideHit: $clientSideHit" }

            viewModelScope.launch(dispatchers.main()) {
                finishLoading(finalProgress = 100, url = siteUrlString, trackersAnimationEnabled = false)

                maliciousSiteVisitAccepted = false
                browserViewState.value =
                    browserStateModifier.copyForMaliciousSiteWarningShowing(currentBrowserViewState(), maliciousSiteStatus)

                omnibarViewState.value =
                    currentOmnibarViewState().copy(
                        omnibarText = if (isFullUrlEnabled.value) siteUrlString else addressDisplayFormatter.getShortUrl(siteUrlString),
                        queryOrFullUrl = siteUrlString,
                    )

                command.value =
                    ShowWarningMaliciousSite(siteUrl, feed, clientSideHit, isMainframe) { navigationStateChanged(it) }
            }
        } else {
            viewModelScope.launch(dispatchers.main()) {
                browserViewState.value = currentBrowserViewState().copy(maliciousSiteStatus = maliciousSiteStatus)
                omnibarViewState.value =
                    currentOmnibarViewState().copy(
                        omnibarText = if (isFullUrlEnabled.value) siteUrlString else addressDisplayFormatter.getShortUrl(siteUrlString),
                        queryOrFullUrl = siteUrlString,
                    )
                loadingViewState.value =
                    currentLoadingViewState().copy(
                        url = siteUrlString,
                    )
            }
        }
    }

    override fun onReceivedMaliciousSiteSafe(
        url: Uri,
        isForMainFrame: Boolean,
    ) {
        if (isForMainFrame && currentBrowserViewState().maliciousSiteBlocked) {
            viewModelScope.launch(dispatchers.main()) {
                browserViewState.value =
                    browserStateModifier.copyForBrowserShowing(currentBrowserViewState())
            }

            buildSiteFactory(url = url.toString(), updateMaliciousSiteStatus = true, maliciousSiteStatus = null)
        }
    }

    suspend fun updateTabTitle(
        tabId: String,
        newTitle: String,
    ) {
        getSite()?.let { site ->
            site.title = newTitle
            tabRepository.update(tabId, site)
        }
    }

    override fun recordErrorCode(
        error: String,
        url: String,
    ) {
        siteErrorHandler.handleError(currentSite = site, urlWithError = url, error = error)
        logcat { "recordErrorCode $error in ${site?.url}" }
    }

    override fun recordHttpErrorCode(
        statusCode: Int,
        url: String,
    ) {
        siteHttpErrorHandler.handleError(currentSite = site, urlWithError = url, error = statusCode)
        logcat { "recordHttpErrorCode $statusCode in ${site?.url}" }
        updateHttpErrorCount(statusCode)
    }

    fun onAutofillMenuSelected() {
        launchAutofillSettings()
    }

    fun onNavigationBarAutofillButtonClicked() {
        launchAutofillSettings()
    }

    private fun launchAutofillSettings() {
        command.value = LaunchAutofillSettings(privacyProtectionEnabled = !currentBrowserViewState().isPrivacyProtectionDisabled)
    }

    fun onShowUserCredentialsSaved(it: LoginCredentials) {
        viewModelScope.launch(dispatchers.main()) {
            command.value =
                ShowUserCredentialSavedOrUpdatedConfirmation(
                    credentials = it,
                    includeShortcutToViewCredential = autofillCapabilityChecker.canAccessCredentialManagementScreen(),
                    messageResourceId = R.string.autofillLoginSavedSnackbarMessage,
                )
        }
    }

    fun onShowUserCredentialsUpdated(it: LoginCredentials) {
        viewModelScope.launch(dispatchers.main()) {
            command.value =
                ShowUserCredentialSavedOrUpdatedConfirmation(
                    credentials = it,
                    includeShortcutToViewCredential = autofillCapabilityChecker.canAccessCredentialManagementScreen(),
                    messageResourceId = R.string.autofillLoginUpdatedSnackbarMessage,
                )
        }
    }

    private fun updateHttpErrorCount(statusCode: Int) {
        viewModelScope.launch(dispatchers.io()) {
            when {
                // 400 errors
                statusCode == HTTP_STATUS_CODE_BAD_REQUEST_ERROR ->
                    httpErrorPixels.value.updateCountPixel(
                        HttpErrorPixelName.WEBVIEW_RECEIVED_HTTP_ERROR_400_DAILY,
                    )
                // all 4xx errors apart from 400
                statusCode / 100 == HTTP_STATUS_CODE_CLIENT_ERROR_PREFIX ->
                    httpErrorPixels.value.updateCountPixel(
                        HttpErrorPixelName.WEBVIEW_RECEIVED_HTTP_ERROR_4XX_DAILY,
                    )
                // all 5xx errors
                statusCode / 100 == HTTP_STATUS_CODE_SERVER_ERROR_PREFIX ->
                    httpErrorPixels.value.update5xxCountPixel(
                        HttpErrorPixelName.WEBVIEW_RECEIVED_HTTP_ERROR_5XX_DAILY,
                        statusCode,
                    )
            }
        }
    }

    private fun defaultMediaSize(): PrintAttributes.MediaSize {
        val country = device.country.uppercase(Locale.getDefault())
        return if (PRINT_LETTER_FORMAT_COUNTRIES_ISO3166_2.contains(country)) {
            PrintAttributes.MediaSize.NA_LETTER
        } else {
            PrintAttributes.MediaSize.ISO_A4
        }
    }

    private fun getDataForPermissionState(
        featureName: String,
        method: String,
        id: String,
        permissionState: SitePermissionQueryResponse,
    ): JsCallbackData {
        val strPermissionState =
            when (permissionState) {
                SitePermissionQueryResponse.Granted -> "granted"
                SitePermissionQueryResponse.Prompt -> "prompt"
                SitePermissionQueryResponse.Denied -> "denied"
            }

        return JsCallbackData(
            JSONObject("""{ "state":"$strPermissionState"}"""),
            featureName,
            method,
            id,
        )
    }

    fun webViewCompatProcessJsCallbackMessage(
        context: String,
        featureName: String,
        method: String,
        id: String?,
        data: JSONObject?,
        onResponse: suspend (JSONObject) -> Unit,
    ) {
        processGlobalMessages(
            featureName = featureName,
            method = method,
            id = id,
            data = data,
            onResponse = onResponse,
        )

        when (context) {
            "contentScopeScripts" ->
                processContentScopeMessages(
                    featureName = featureName,
                    method = method,
                    id = id,
                    data = data,
                    onResponse = onResponse,
                )
        }
    }

    fun handleNewTabIfEmptyUrl() {
        val shouldDisplayAboutBlank = webNavigationState == null
        if (shouldDisplayAboutBlank) {
            if (customTab != null) {
                handleNewTabForEmptyUrlOnCustomTab()
            }
            omnibarViewState.value = currentOmnibarViewState().copy(
                omnibarText = ABOUT_BLANK,
            )
            site = siteFactory.buildSite(
                url = "",
                tabId = tabId,
                title = ABOUT_BLANK,
                httpUpgraded = httpsUpgraded,
            )
            viewModelScope.launch(dispatchers.io()) {
                tabRepository.update(tabId, site)
            }
        }
    }

    private fun handleNewTabForEmptyUrlOnCustomTab() {
        command.value = ShowWebPageTitle(
            title = ABOUT_BLANK,
        )
    }

    private fun processGlobalMessages(
        featureName: String,
        method: String,
        id: String?,
        data: JSONObject?,
        onResponse: suspend (JSONObject) -> Unit,
    ) {
        when (method) {
            "addDebugFlag" -> {
                site?.debugFlags =
                    (site?.debugFlags ?: listOf())
                        .toMutableList()
                        .plus(featureName)
                        .distinct()
            }
        }
    }

    private fun processContentScopeMessages(
        featureName: String,
        method: String,
        id: String?,
        data: JSONObject?,
        onResponse: suspend (JSONObject) -> Unit,
    ) {
        when (featureName) {
            "webCompat" -> {
                when (method) {
                    "webShare" ->
                        if (id != null && data != null) {
                            webViewCompatWebShare(featureName, method, id, data, onResponse)
                        }

                    "permissionsQuery" ->
                        if (id != null && data != null) {
                            webViewCompatPermissionsQuery(featureName, method, id, data, onResponse)
                        }

                    "screenLock" ->
                        if (id != null && data != null) {
                            webViewCompatScreenLock(featureName, method, id, data, onResponse)
                        }

                    "screenUnlock" -> screenUnlock()
                }
            }

            "breakageReporting" ->
                if (data != null) {
                    when (method) {
                        "breakageReportResult" -> {
                            breakageReportResult(data)
                        }
                    }
                }

            "messaging" ->
                when (method) {
                    "initialPing" -> {
                        // TODO: Eventually, we might want plugins here
                        val response =
                            JSONObject(
                                mapOf(
                                    "desktopModeEnabled" to (getSite()?.isDesktopMode ?: false),
                                    "forcedZoomEnabled" to accessibilitySettingsDataStore.forceZoom,
                                ),
                            )
                        viewModelScope.launch {
                            onResponse(response)
                        }
                    }
                }
        }
    }

    fun processJsCallbackMessage(
        featureName: String,
        method: String,
        id: String?,
        data: JSONObject?,
        isActiveCustomTab: Boolean = false,
        context: Context? = null,
        getWebViewUrl: () -> String?,
    ) {
        logcat { "jsCallback $featureName $method" }

        when (method) {
            "webShare" ->
                if (id != null && data != null) {
                    webShare(featureName, method, id, data)
                }

            "permissionsQuery" ->
                if (id != null && data != null) {
                    permissionsQuery(featureName, method, id, data)
                }

            "screenLock" ->
                if (id != null && data != null) {
                    screenLock(featureName, method, id, data)
                }

            "screenUnlock" -> screenUnlock()

            "breakageReportResult" ->
                if (data != null) {
                    breakageReportResult(data)
                }

            "addDebugFlag" -> {
                site?.debugFlags = (site?.debugFlags ?: listOf()).toMutableList().plus(featureName)?.toList()
            }

            "initialPing" -> {
                if (id != null) {
                    command.value = SendResponseToJs(
                        JsCallbackData(
                            params = JSONObject(
                                mapOf(
                                    "desktopModeEnabled" to (getSite()?.isDesktopMode ?: false),
                                    "forcedZoomEnabled" to accessibilitySettingsDataStore.forceZoom,
                                ),
                            ),
                            featureName = featureName,
                            method = method,
                            id = id,
                        ),
                    )
                }
            }

            else -> {
                // NOOP
            }
        }

        when (featureName) {
            BROWSER_UI_LOCK_FEATURE_NAME -> {
                when (method) {
                    "uiLockChanged" -> {
                        val locked = data?.optBoolean("locked", false) ?: false
                        uiLockChanged(locked)
                    }
                }
            }

            DUCK_PLAYER_FEATURE_NAME, DUCK_PLAYER_PAGE_FEATURE_NAME -> {
                viewModelScope.launch(dispatchers.io()) {
                    val webViewUrl = withContext(dispatchers.main()) { getWebViewUrl() }
                    val response = duckPlayerJSHelper.processJsCallbackMessage(featureName, method, id, data, webViewUrl, tabId, isActiveCustomTab)
                    withContext(dispatchers.main()) {
                        response?.let {
                            command.value = it
                        }
                    }
                }
            }

            DUCK_CHAT_FEATURE_NAME -> {
                val pageUrl = url
                viewModelScope.launch(dispatchers.io()) {
                    val response = duckChatJSHelper.processJsCallbackMessage(
                        featureName,
                        method,
                        id,
                        data,
                        tabId = tabId,
                        browserMode = browserMode,
                        pageUrl = pageUrl,
                    )
                    withContext(dispatchers.main()) {
                        response?.let {
                            // Not command.value: this reply can be held open for minutes (the edit
                            // screen) while the fragment is stopped, and the single-slot LiveData
                            // would drop it if any other command is set in the meantime.
                            _duckChatJsResponseChannel.send(it)
                        }
                        if (method == "responseReceived") {
                            unblockDuckAiOnboardingCta()
                        }
                    }
                    duckChatJSHelper.consumeTabContextPromptOnHandoff(method, browserMode)?.let { event ->
                        // There is a pending tab context prompt waiting to be sent
                        withContext(dispatchers.main()) {
                            _subscriptionEventDataChannel.send(event)
                        }
                    }
                }
            }

            SUBSCRIPTIONS_FEATURE_NAME -> {
                viewModelScope.launch(dispatchers.io()) {
                    val response = subscriptionsJSHelper.processJsCallbackMessage(featureName, method, id, data, context)
                    withContext(dispatchers.main()) {
                        response?.let {
                            command.value = SendResponseToJs(it)
                        }
                    }
                }
            }

            PAGE_CONTEXT_FEATURE_NAME -> {
                viewModelScope.launch(dispatchers.io()) {
                    if (pdfPageContextResolver.getMetadata(tabId) != null) return@launch
                    val pageContext = pageContextJSHelper.processPageContext(featureName, method, data, tabId)
                    if (pageContext != null) {
                        val enrichedContext = duckChatJSHelper.enrichPageContextIfPossible(tabId, pageContext)
                        withContext(dispatchers.main()) {
                            command.value = Command.PageContextReceived(tabId, enrichedContext)
                        }

                        if (androidBrowserConfig.storePageContext().isEnabled()) {
                            runCatching {
                                val pageContextUrl = JSONObject(pageContext).optString("url", "")
                                tabPageContextRepository.storePageContext(
                                    tabId = tabId,
                                    url = pageContextUrl,
                                    serializedPageContext = pageContext,
                                )
                            }.onFailure {
                                ensureActive()
                                logcat(WARN) { "Failed to store page context: ${it.asLog()}" }
                            }
                        }
                    }
                }
            }

            else -> {}
        }
    }

    private fun webShare(
        featureName: String,
        method: String,
        id: String,
        data: JSONObject,
    ) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = WebShareRequest(JsCallbackData(data, featureName, method, id))
        }
    }

    private fun webViewCompatWebShare(
        featureName: String,
        method: String,
        id: String,
        data: JSONObject,
        onResponse: suspend (JSONObject) -> Unit,
    ) {
        viewModelScope.launch(dispatchers.main()) {
            command.value = WebViewCompatWebShareRequest(JsCallbackData(data, featureName, method, id), onResponse)
        }
    }

    private fun permissionsQuery(
        featureName: String,
        method: String,
        id: String,
        data: JSONObject,
    ) {
        viewModelScope.launch(dispatchers.io()) {
            val response =
                if (url == null) {
                    getDataForPermissionState(featureName, method, id, SitePermissionQueryResponse.Denied)
                } else {
                    val permissionState = sitePermissionsManager.getPermissionsQueryResponse(url!!, tabId, data.optString("name"))
                    getDataForPermissionState(featureName, method, id, permissionState)
                }

            withContext(dispatchers.main()) {
                command.value = SendResponseToJs(response)
            }
        }
    }

    private fun webViewCompatPermissionsQuery(
        featureName: String,
        method: String,
        id: String,
        data: JSONObject,
        onResponse: suspend (JSONObject) -> Unit,
    ) {
        viewModelScope.launch(dispatchers.io()) {
            val response =
                if (url == null) {
                    getDataForPermissionState(featureName, method, id, SitePermissionQueryResponse.Denied)
                } else {
                    val permissionState = sitePermissionsManager.getPermissionsQueryResponse(url!!, tabId, data.optString("name"))
                    getDataForPermissionState(featureName, method, id, permissionState)
                }

            withContext(dispatchers.main()) {
                onResponse(response.params)
            }
        }
    }

    private fun screenLock(
        featureName: String,
        method: String,
        id: String,
        data: JSONObject,
    ) {
        viewModelScope.launch(dispatchers.main()) {
            if (androidBrowserConfig.screenLock().isEnabled()) {
                withContext(dispatchers.main()) {
                    command.value = ScreenLock(JsCallbackData(data, featureName, method, id))
                }
            }
        }
    }

    private fun webViewCompatScreenLock(
        featureName: String,
        method: String,
        id: String,
        data: JSONObject,
        onResponse: suspend (JSONObject) -> Unit,
    ) {
        viewModelScope.launch(dispatchers.io()) {
            if (androidBrowserConfig.screenLock().isEnabled()) {
                withContext(dispatchers.main()) {
                    command.value = WebViewCompatScreenLock(JsCallbackData(data, featureName, method, id), onResponse)
                }
            }
        }
    }

    private fun screenUnlock() {
        viewModelScope.launch(dispatchers.io()) {
            if (androidBrowserConfig.screenLock().isEnabled()) {
                withContext(dispatchers.main()) {
                    command.value = ScreenUnlock
                }
            }
        }
    }

    private fun uiLockChanged(locked: Boolean) {
        if (browserUiLockFeature.self().isEnabled()) {
            viewModelScope.launch(dispatchers.main()) {
                command.value = UiLockChanged(locked)
            }
        }
    }

    fun breakageReportResult(data: JSONObject) {
        val jsPerformanceData = data.get("jsPerformance") as JSONArray
        val referrer = data.get("referrer") as? String
        val sanitizedReferrer = referrer?.removeSurrounding("\"")
        val isExternalLaunch = site?.isExternalLaunch ?: false
        // breakageData is pre-encoded by content-scope-scripts, pass as-is without re-encoding
        val breakageData = data.optString("breakageData").takeIf { it.isNotEmpty() }

        site?.realBrokenSiteContext?.recordJsPerformance(jsPerformanceData)
        site?.realBrokenSiteContext?.inferOpenerContext(sanitizedReferrer, isExternalLaunch)
        site?.realBrokenSiteContext?.recordBreakageData(breakageData)
    }

    fun onHomeShown() {
        clearPreviousAppLink()
        viewModelScope.launch(dispatchers.io()) {
            if (faviconsFetchingPrompt.shouldShow() && savedSitesRepository.hasFavorites()) {
                withContext(dispatchers.main()) {
                    command.value = ShowFaviconsPrompt
                }
            }
        }
    }

    fun onFaviconsFetchingEnabled(fetchingEnabled: Boolean) {
        viewModelScope.launch(dispatchers.io()) {
            faviconsFetchingPrompt.onPromptAnswered(fetchingEnabled)
        }
    }

    fun onSSLCertificateWarningAction(
        action: Action,
        url: String,
        activeCustomTab: Boolean,
    ) {
        when (action) {
            is Action.Shown -> {
                when (action.errorType) {
                    EXPIRED -> pixel.fire(AppPixelName.SSL_CERTIFICATE_WARNING_EXPIRED_SHOWN)
                    WRONG_HOST -> pixel.fire(AppPixelName.SSL_CERTIFICATE_WARNING_WRONG_HOST_SHOWN)
                    UNTRUSTED_HOST -> pixel.fire(AppPixelName.SSL_CERTIFICATE_WARNING_UNTRUSTED_SHOWN)
                    GENERIC -> pixel.fire(AppPixelName.SSL_CERTIFICATE_WARNING_GENERIC_SHOWN)
                    else -> {} // nothing to report
                }
            }

            Action.Advance -> {
                pixel.fire(AppPixelName.SSL_CERTIFICATE_WARNING_ADVANCED_PRESSED)
            }

            Action.LeaveSite -> {
                pixel.fire(AppPixelName.SSL_CERTIFICATE_WARNING_CLOSE_PRESSED)
                if (activeCustomTab) {
                    command.value = CloseCustomTab
                } else {
                    command.value = HideSSLError
                }
            }

            Action.Proceed -> {
                refreshBrowserError()
                bypassedSSLCertificatesRepository.add(url)
                site?.sslError = true
                pixel.fire(AppPixelName.SSL_CERTIFICATE_WARNING_PROCEED_PRESSED)
            }
        }
    }

    fun recoverFromWarningPage(showBrowser: Boolean) {
        site?.maliciousSiteStatus = null
        if (showBrowser) {
            browserViewState.value =
                currentBrowserViewState().copy(
                    browserShowing = true,
                    sslError = NONE,
                    maliciousSiteBlocked = false,
                    maliciousSiteStatus = null,
                )
        } else {
            omnibarViewState.value =
                currentOmnibarViewState().copy(
                    omnibarText = "",
                    queryOrFullUrl = "",
                    forceExpand = true,
                )
            finishLoading()
            browserViewState.value =
                currentBrowserViewState().copy(
                    showPrivacyShield = HighlightableButton.Visible(enabled = false),
                    browserShowing = showBrowser,
                    sslError = NONE,
                    maliciousSiteBlocked = false,
                    maliciousSiteStatus = null,
                )
        }
    }

    private fun onBrokenSiteCtaDismissButtonClicked(cta: BrokenSitePromptDialogCta): Command? {
        viewModelScope.launch {
            command.value = HideBrokenSitePromptCta(cta)
        }
        return null
    }

    private fun onBrokenSiteCtaOkButtonClicked(cta: BrokenSitePromptDialogCta): Command? {
        viewModelScope.launch {
            command.value = BrokenSiteFeedback(BrokenSiteData.fromSite(site, reportFlow = RELOAD_THREE_TIMES_WITHIN_20_SECONDS))
            command.value = HideBrokenSitePromptCta(cta)
        }
        return null
    }

    private fun onOnboardingCtaOkButtonClicked(onboardingCta: ContextualDaxDialogCta): Command? {
        val shouldDismiss = when (onboardingCta) {
            is DaxDuckAiFireButtonContextualCta -> false
            else -> true
        }
        if (shouldDismiss) {
            onUserDismissedCta(onboardingCta)
        }

        return when (onboardingCta) {
            is DaxSerpContextualCta,
            -> {
                viewModelScope.launch {
                    val cta =
                        withContext(dispatchers.io()) {
                            ctaViewModel.getSiteSuggestionsDialogCta()
                        }
                    ctaViewState.value = currentCtaViewState().copy(cta = cta)
                    if (cta == null) {
                        command.value = HideOnboardingDaxDialog(onboardingCta)
                    }
                }
                null
            }

            is DaxTrackersBlockedContextualCta,
            is DaxNoTrackersContextualCta,
            is DaxMainNetworkContextualCta,
            -> {
                viewModelScope.launch {
                    val cta =
                        withContext(dispatchers.io()) {
                            if (currentBrowserViewState().maliciousSiteBlocked) null else ctaViewModel.getFireDialogCta()
                        }
                    ctaViewState.value = currentCtaViewState().copy(cta = cta)
                    if (cta == null) {
                        command.value = HideOnboardingDaxDialog(onboardingCta)
                    }
                }
                null
            }

            is DaxFireButtonContextualCta,
            -> LaunchFireDialogFromOnboardingDialog(onboardingCta)
            is DaxDuckAiFireButtonContextualCta,
            -> LaunchDuckAiOnboardingFireDialog

            else -> HideOnboardingDaxDialog(onboardingCta)
        }
    }

    private fun onDaxBubbleCtaOkButtonClicked(cta: DaxBubbleCta) {
        onUserDismissedCta(cta)
        val refresh: () -> Unit = {
            viewModelScope.launch {
                val updatedCta = refreshCta()
                showOrHideKeyboard(updatedCta)
            }
        }
        when (cta) {
            is DaxSubscriptionBubbleCta,
            -> {
                viewModelScope.launch {
                    val uri = "https://duckduckgo.com/pro".toUri().buildUpon()
                        .appendQueryParameter("origin", "funnel_onboarding_android")
                        .apply {
                            val isSegmentedAiPath = onboardingStore.getSegmentedPathWithAiInput() == DownloadReasonSelection.AI_CHAT
                            if (customAiOnboardingStore.isEnabled() || isSegmentedAiPath) {
                                appendQueryParameter("featurePage", "duckai")
                            }
                        }
                        .build()
                    command.value = LaunchSubscription(uri)
                }
            }
            is DaxDuckAiEndBubbleCta,
            -> {
                refresh()
            }
            is DaxEndBubbleCta -> {
                if (cta.segmentedPathWithAiInput == DownloadReasonSelection.SEARCH) {
                    onboardingCompletionPromoPending = !currentBrowserViewState().browserShowing &&
                        url.isNullOrBlank() && omnibarTextStateFlow.value.isBlank()
                    viewModelScope.launch {
                        ctaViewState.value = currentCtaViewState().copy(cta = null)
                        command.value = HideOnboardingDaxBubbleCta(cta)
                        onboardingInputScreenLaunchTarget.setOpenOnDuckAi()
                        command.value = ShowKeyboard
                    }
                } else {
                    refresh()
                }
            }
            else -> { }
        }
    }

    private fun onDismissOnboardingDaxDialog(cta: ContextualDaxDialogCta) {
        onUserDismissedCta(cta)
        command.value = HideOnboardingDaxDialog(cta)
    }

    fun onFireMenuSelected(viewMode: Omnibar.ViewMode) {
        if (viewMode == ViewMode.DuckAI) {
            pixel.fire(DuckChatPixelName.DUCK_CHAT_FIRE_BUTTON_TAPPED)
        }
        val cta = currentCtaViewState().cta

        if (cta != null) {
            ctaViewModel.onContextualFireButtonEngaged(cta)
        }

        // Defer cleanup (CTA dismiss, highlight removal) until the fire action actually completes.
        if (cta is DaxDuckAiFireButtonContextualCta) {
            return
        }

        if (cta is DaxFireButtonContextualCta) {
            onUserDismissedCta(cta)
            command.value = HideOnboardingDaxDialog(cta as ContextualDaxDialogCta)
        }

        if (currentBrowserViewState().fireButton.isHighlighted()) {
            browserViewState.value = currentBrowserViewState().copy(fireButton = HighlightableButton.Visible(highlighted = false))
            viewModelScope.launch {
                ctaViewModel.dismissPulseAnimation()
            }
        }
    }

    fun onOnboardingDaxTypingAnimationFinished() {
        if (currentBrowserViewState().browserShowing && currentBrowserViewState().maliciousSiteBlocked.not()) {
            browserViewState.value = currentBrowserViewState().copy(showPrivacyShield = HighlightableButton.Visible(highlighted = true))
        }
    }

    fun onPrivacyShieldSelected() {
        currentCtaViewState().cta?.let { ctaViewModel.onContextualTrackersBlockedShieldEngaged(it) }
    }

    override fun onShouldOverride() {
        val cta = currentCtaViewState().cta
        if (cta != null) {
            ctaViewModel.onContextualSiteLinkTapped(cta)
        }
        if (cta is ContextualDaxDialogCta) {
            onDismissOnboardingDaxDialog(cta)
        }
    }

    fun autoCompleteSuggestionsGone() {
        viewModelScope.launch(dispatchers.io()) {
            lastAutoCompleteState?.searchResults?.suggestions?.let { suggestions ->
                if (suggestions.any { it is AutoCompleteBookmarkSuggestion && it.isFavorite }) {
                    pixel.fire(AppPixelName.AUTOCOMPLETE_DISPLAYED_LOCAL_FAVORITE)
                }
                if (suggestions.any { it is AutoCompleteBookmarkSuggestion && !it.isFavorite }) {
                    pixel.fire(AppPixelName.AUTOCOMPLETE_DISPLAYED_LOCAL_BOOKMARK)
                }
                if (suggestions.any { it is AutoCompleteHistorySuggestion }) {
                    pixel.fire(AppPixelName.AUTOCOMPLETE_DISPLAYED_LOCAL_HISTORY)
                }
                if (suggestions.any { it is AutoCompleteHistorySearchSuggestion }) {
                    pixel.fire(AppPixelName.AUTOCOMPLETE_DISPLAYED_LOCAL_HISTORY_SEARCH)
                }
                if (suggestions.any { it is AutoCompleteSearchSuggestion && it.isUrl }) {
                    pixel.fire(AppPixelName.AUTOCOMPLETE_DISPLAYED_LOCAL_WEBSITE)
                }
                if (suggestions.any { it is AutoCompleteSwitchToTabSuggestion }) {
                    pixel.fire(AppPixelName.AUTOCOMPLETE_DISPLAYED_LOCAL_SWITCH_TO_TAB)
                }
            }
            lastAutoCompleteState = null
            autoCompleteJob.cancel()
        }
    }

    fun saveReplyProxyForBlobDownload(
        originUrl: String,
        replyProxy: JavaScriptReplyProxy,
        locationHref: String? = null,
    ) {
        val frameProxies = fixedReplyProxyMap[originUrl]?.toMutableMap() ?: mutableMapOf()
        // if location.href is not passed, we fall back to origin
        val safeLocationHref = locationHref ?: originUrl
        frameProxies[safeLocationHref] = replyProxy
        fixedReplyProxyMap[originUrl] = frameProxies
    }

    fun onStartPrint() {
        logcat { "Print started" }
        browserViewState.value = currentBrowserViewState().copy(isPrinting = true)
    }

    fun onFinishPrint() {
        logcat { "Print finished" }
        browserViewState.value = currentBrowserViewState().copy(isPrinting = false)
    }

    fun isPrinting(): Boolean = currentBrowserViewState().isPrinting

    fun hasOmnibarTypeChanged(omnibarType: OmnibarType): Boolean = settingsDataStore.omnibarType != omnibarType

    private fun firePixelBasedOnCurrentUrl(
        emptyUrlPixel: AppPixelName,
        duckDuckGoQueryUrlPixel: AppPixelName,
        websiteUrlPixel: AppPixelName,
    ) {
        val text = url.orEmpty()
        if (text.isEmpty()) {
            pixel.fire(emptyUrlPixel)
        } else if (duckDuckGoUrlDetector.isDuckDuckGoQueryUrl(text)) {
            pixel.fire(duckDuckGoQueryUrlPixel)
        } else if (isUrl(text)) {
            pixel.fire(websiteUrlPixel)
        }
    }

    private fun isUrl(text: String): Boolean =
        URLUtil.isNetworkUrl(text) || URLUtil.isAssetUrl(text) || URLUtil.isFileUrl(text) || URLUtil.isContentUrl(text)

    fun onNewTabShown() {
        newTabPixels.value.fireNewTabDisplayed()
    }

    fun handleMenuRefreshAction() {
        refreshPixelSender.sendMenuRefreshPixels()
    }

    fun handlePullToRefreshAction() {
        refreshPixelSender.sendPullToRefreshPixels()
    }

    fun fireCustomTabRefreshPixel() {
        refreshPixelSender.sendCustomTabRefreshPixel()
    }

    private fun handleBreakageRefreshPatterns(refreshPatterns: Set<RefreshPattern>) {
        refreshPixelSender.onRefreshPatternDetected(refreshPatterns)
    }

    fun setBrowserBackground(lightModeEnabled: Boolean) {
        val cta = ctaViewState.value?.cta
        if (cta is DaxBubbleCta) {
            command.value = SetBrowserBackground(
                cta.backgroundRes,
                useRebrandBackground = true,
                backgroundColorAttr = com.duckduckgo.mobile.android.R.attr.onboardingSurfaceBackdrop,
                fillHeightDp = cta.backgroundFillSpec?.heightDpFor(cta.deviceInfo.isTablet()) ?: 0f,
                fillMaxHeightFraction = cta.backgroundFillSpec?.maxHeightFraction ?: 1f,
            )
        } else {
            command.value = SetBrowserBackground(getBackgroundResource(lightModeEnabled))
        }
    }

    private fun getBackgroundResource(lightModeEnabled: Boolean): Int =
        if (lightModeEnabled) {
            CommonR.drawable.onboarding_background_bitmap_light
        } else {
            CommonR.drawable.onboarding_background_bitmap_dark
        }

    private fun onUserSwitchedToTab(tabId: String) {
        command.value = Command.SwitchToTab(tabId)
    }

    private fun onUserTappedDuckAiPromptAutocomplete(prompt: String) {
        openDuckAiQuery(prompt, autoPrompt = true, entryPoint = DuckChatEntryPoint.SUGGESTION_ASK_AI)

        viewModelScope.launch {
            val params = duckChat.createWasUsedBeforePixelParams()
            pixel.fire(DuckChatPixelName.DUCK_CHAT_OPEN_AUTOCOMPLETE_LEGACY, parameters = params)
        }
    }

    fun resolveDuckAiEntryPoint(entryPoint: DuckChatEntryPoint): DuckChatEntryPoint =
        if (onboardingCompletionPromoPending && entryPoint == DuckChatEntryPoint.ADDRESS_BAR_PROMPT &&
            !currentBrowserViewState().browserShowing && url.isNullOrBlank()
        ) {
            DuckChatEntryPoint.ONBOARDING_COMPLETION_PROMO
        } else {
            entryPoint
        }

    /**
     * Entry point for "open Duck.ai with a query" from the unified input — the Search/Duck.ai
     * toggle when Duck.ai is selected, and the "Ask Duck.ai" autocomplete row when Search is
     * selected. The query opens in a new tab so the current tab is preserved; on the NTP we
     * reuse the empty tab instead of spawning another.
     */
    fun openDuckAiQuery(
        query: String,
        autoPrompt: Boolean,
        entryPoint: DuckChatEntryPoint,
        voice: Boolean = false,
    ) {
        val duckAiUrl = duckChat.getDuckChatUrl(query, autoPrompt)
        val hasPrompt = hasAutoSubmittedPrompt(duckAiUrl)
        val resolvedEntryPoint = if (hasPrompt) resolveDuckAiEntryPoint(entryPoint) else entryPoint
        browserInteractionsPlugins.getPlugins().forEach { it.onInputSubmitted() }
        if (hasPrompt) {
            browserInteractionsPlugins.getPlugins().forEach { it.onAiPromptSubmitted(source = resolvedEntryPoint.name.lowercase()) }
        }
        navigateToDuckAi(
            url = duckAiUrl,
            entryPoint = resolvedEntryPoint,
            hasPrompt = hasPrompt,
            voice = voice,
        )
    }

    /**
     * Entry point for "open an existing Duck.ai chat" from the unified input — taps on a
     * chat-history suggestion which already carries a Duck.ai URL with the chatId. Same
     * new-tab-or-stay-on-NTP rule as [openDuckAiQuery].
     */
    fun openDuckAiChatById(chatUrl: String) {
        browserInteractionsPlugins.getPlugins().forEach { it.onChatSelected() }
        navigateToDuckAi(chatUrl, DuckChatEntryPoint.CHAT_SUGGESTION_INPUT, hasPrompt = false)
    }

    /**
     * Entry point for a prompt submitted from within an already-open Duck.ai chat (a follow-up
     * message, not the initial one that opened the chat).
     */
    fun onDuckAiChatPromptSubmitted() {
        // onInputSubmitted() too: an in-chat follow-up is still "the bar was used" for the old
        // post-idle-session event, which only listens for that generic signal.
        browserInteractionsPlugins.getPlugins().forEach { it.onInputSubmitted() }
        duckAiSessionCallback.onPromptSubmitted(tabId)
        viewModelScope.launch(dispatchers.io()) {
            // The chat was already open, so its entry point was recorded when it was first navigated to.
            val source = duckAiTabSessionRepository.getEntryPointSource(tabId)
            browserInteractionsPlugins.getPlugins().forEach { it.onAiPromptSubmitted(source = source) }
        }
    }

    private fun navigateToDuckAi(
        url: String,
        entryPoint: DuckChatEntryPoint,
        hasPrompt: Boolean,
        voice: Boolean = false,
    ) {
        val opensNewTab = currentBrowserViewState().browserShowing
        duckChat.reportDuckChatEntry(entryPoint, opensNewTab = opensNewTab, hasPrompt = hasPrompt, voice = voice)
        if (!opensNewTab) {
            submitQuery(url, QueryOrigin.FromUser, QuerySubmissionSource.INTERNAL_NAVIGATION)
        } else {
            command.value = OpenInNewTab(query = url, sourceTabId = tabId)
        }
    }

    fun openNewVoiceChat(viewMode: ViewMode) {
        duckChat.openVoiceDuckChat(browsingMenuDuckChatEntryPoint(viewMode))
    }

    fun openNewVoiceChatFromChatMenu() {
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_VOICE_CHAT_TAPPED_COUNT)
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_VOICE_CHAT_TAPPED_DAILY, type = Daily())
        duckChat.openVoiceDuckChat(DuckChatEntryPoint.DUCK_AI_NEW_CHAT)
    }

    fun openNewImageDuckChatFromChatMenu() {
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_IMAGE_TAPPED_COUNT)
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_IMAGE_TAPPED_DAILY, type = Daily())
        duckChat.openDuckChatImageGeneration(DuckChatEntryPoint.DUCK_AI_NEW_CHAT)
    }

    fun onNewTabFromChatMenuSelected() {
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_TAB_TAPPED_COUNT)
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_TAB_TAPPED_DAILY, type = Daily())
        recordPendingNewTabOpenedExit()
    }

    fun onNewFireTabFromChatMenuSelected() {
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_FIRE_TAB_TAPPED_COUNT)
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_MENU_NEW_FIRE_TAB_TAPPED_DAILY, type = Daily())
        recordPendingFireTabOpenedExit()
    }

    /** New Chat from the Duck.ai omnibar "+" menu, which is only ever shown in a Duck.ai chat. */
    fun openNewDuckChatFromChatMenu() {
        pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_NEW_CHAT_TAPPED)
        openNewDuckChatTab(DuckChatEntryPoint.DUCK_AI_NEW_CHAT, fromDuckAiChat = true)
    }

    fun openNewDuckChatFromSwipeUp() {
        openNewDuckChatTab(DuckChatEntryPoint.SWIPE_UP_NEW_CHAT, fromDuckAiChat = true)
    }

    /** New Chat from the browsing menu, which is reachable from any view mode. */
    fun openNewDuckChat(viewMode: ViewMode) {
        val entryPoint = browsingMenuDuckChatEntryPoint(viewMode)
        pixel.fire(DuckChatPixelName.DUCK_CHAT_SETTINGS_NEW_CHAT_TAB_TAPPED)
        openNewDuckChatTab(entryPoint, fromDuckAiChat = viewMode == ViewMode.DuckAI)
    }

    private fun browsingMenuDuckChatEntryPoint(viewMode: ViewMode): DuckChatEntryPoint = when (viewMode) {
        ViewMode.NewTab -> DuckChatEntryPoint.BROWSING_MENU_NTP
        ViewMode.DuckAI -> DuckChatEntryPoint.BROWSING_MENU_DUCKAI
        else -> DuckChatEntryPoint.BROWSING_MENU_WEBPAGE
    }

    private fun openNewDuckChatTab(
        entryPoint: DuckChatEntryPoint,
        fromDuckAiChat: Boolean,
    ) {
        viewModelScope.launch {
            val emptyChats = tabRepository.getTabs().filter { duckChat.isEmptyDuckAiChat(it.url) }
            val emptyChat = emptyChats.firstOrNull { it.tabId == tabId } ?: emptyChats.firstOrNull()
            if (emptyChat != null) {
                command.value = Command.FocusEmptyDuckAiChat(emptyChat.tabId)
                return@launch
            }
            if (fromDuckAiChat) {
                duckAiSessionCallback.onNewChatCreated(tabId)
                recordPendingNewTabOpenedExit()
            }
            duckChat.reportDuckChatEntry(entryPoint, opensNewTab = true, hasPrompt = false)
            command.value = OpenInNewTab(duckChat.getDuckChatUrl("", false), tabId)
        }
    }

    fun onDefaultModelSettingsRequested() {
        viewModelScope.launch {
            _subscriptionEventDataChannel.send(duckChatJSHelper.onNativeAction(NativeAction.DUCK_AI_MODEL_SELECTION_SETTINGS))
        }
    }

    fun onCustomizeResponsesClicked() {
        viewModelScope.launch {
            val subscriptionEvent = duckChatJSHelper.onNativeAction(NativeAction.CUSTOMIZE_RESPONSES)
            _subscriptionEventDataChannel.send(subscriptionEvent)
        }
    }

    fun onDuckChatSidebarButtonPressed() {
        if (duckAiFeatureState.nativeDuckAiSidebar.value) {
            openDuckChatHistory(DuckChatHistorySource.SIDEBAR)
        } else {
            openDuckChatSidebar()
        }
    }

    fun openDuckChatSidebar() {
        viewModelScope.launch {
            val subscriptionEvent = duckChatJSHelper.onNativeAction(NativeAction.SIDEBAR)
            _subscriptionEventDataChannel.send(subscriptionEvent)
        }
    }

    fun openDuckChatHistory(source: DuckChatHistorySource) {
        if (currentBrowserViewState().showDuckChatHistoryOption) {
            command.value = Command.LaunchDuckChatHistory(source)
        } else {
            viewModelScope.launch {
                val subscriptionEvent = duckChatJSHelper.onNativeAction(NativeAction.SIDEBAR)
                _subscriptionEventDataChannel.send(subscriptionEvent)
            }
        }
    }

    private fun refreshShowDuckChatHistoryOption() {
        viewModelScope.launch {
            val available = duckChat.isChatHistoryAvailable()
            withContext(dispatchers.main()) {
                browserViewState.value = currentBrowserViewState().copy(showDuckChatHistoryOption = available)
            }
        }
    }

    fun openDuckChatSettings(viewMode: ViewMode) {
        pixel.fire(DuckChatPixelName.DUCK_CHAT_DUCK_AI_SETTINGS_TAPPED)
        if (viewMode == ViewMode.DuckAI) {
            viewModelScope.launch {
                val subscriptionEvent = duckChatJSHelper.onNativeAction(NativeAction.DUCK_AI_SETTINGS)
                _subscriptionEventDataChannel.send(subscriptionEvent)
            }
        } else {
            command.value = OpenInNewTab(duckChat.getDuckChatSettingsUrl(), tabId)
        }
    }

    suspend fun restorePdfPageContext(uri: Uri?, title: String, url: String): Boolean {
        pageContextJSHelper.cancelCollection(tabId)
        pdfPageContextRegistry.show(tabId, uri, title, url)
        return when (pdfPageContextProvider.getMetadata(tabId)?.status) {
            PdfPageContext.Status.AVAILABLE, PdfPageContext.Status.TOO_LARGE -> {
                browserViewState.value = currentBrowserViewState().copy(currentPdfCachedUri = uri, currentPdfFileName = title)
                true
            }
            PdfPageContext.Status.UNAVAILABLE -> {
                browserViewState.value = currentBrowserViewState().copy(currentPdfCachedUri = null, currentPdfFileName = null)
                if (Uri.parse(url).scheme?.lowercase() in listOf("http", "https")) {
                    handlePdfUrl(url, null, "application/pdf", requestUserConfirmation = false, forceRefresh = true)
                }
                false
            }
            PdfPageContext.Status.STALE, null -> false
        }
    }

    fun collectPageContext() {
        collectPageContext(Trigger.TAB_CONTENT, navigationId = null, isDuckAiVisible = true)
    }

    private fun collectPageContext(
        trigger: Trigger,
        navigationId: Long?,
        isDuckAiVisible: Boolean,
    ) {
        viewModelScope.launch {
            val context = pdfPageContextResolver.getMetadata(tabId)
            if (context != null) {
                if (context.availability != DuckAiPdfMetadata.Availability.STALE) {
                    command.value = Command.PdfPageContextReceived(tabId, context)
                }
                return@launch
            }
            val subscriptionEvent = pageContextJSHelper.collectPageContext(tabId, trigger, navigationId, isDuckAiVisible)
            _subscriptionEventDataChannel.send(subscriptionEvent)
        }
    }

    fun onDuckAiContextualSheetVisibilityChanged(visible: Boolean) {
        isDuckAiContextualSheetVisible = visible
    }

    fun onDuckChatOmnibarButtonClicked(
        query: String?,
        isNtp: Boolean,
    ) {
        viewModelScope.launch {
            command.value = HideKeyboardForChat
        }

        pixel.fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_LEGACY_OMNIBAR_AICHAT_BUTTON_PRESSED)
        pixel.fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_LEGACY_OMNIBAR_AICHAT_BUTTON_PRESSED_DAILY, type = Daily())

        // On the NTP the menu hangs off an empty query, and only when it carries the Chats entry
        // alongside New Chat.
        if (duckAiFeatureState.showContextualMode.value && (!isNtp || query.isNullOrBlank())) {
            command.value = Command.ShowDuckAIContextualMode(tabId, url)
        } else {
            openDuckChatFromOmnibar(query)
        }
    }

    /**
     * Opens Duck.ai straight from the address bar icon. Also the fallback when the NTP menu declines
     * to show, so that path keeps behaving exactly as it did before the menu existed.
     */
    fun openDuckChatFromOmnibar(query: String?) {
        duckChat.reportDuckChatEntry(
            DuckChatEntryPoint.ADDRESS_BAR_ICON,
            opensNewTab = false,
            hasPrompt = false,
        )
        submitQuery(duckChat.getDuckChatUrl(query ?: "", false), QueryOrigin.FromUser, QuerySubmissionSource.INTERNAL_NAVIGATION)
    }

    fun onVpnMenuClicked(omnibarViewMode: ViewMode) {
        val state = currentBrowserViewState().vpnMenuState
        when (state) {
            VpnMenuState.NotSubscribed, VpnMenuState.NotSubscribedNoPill -> {
                val origin = if (omnibarViewMode is ViewMode.DuckAI) "funnel_appmenu_android__chat" else "funnel_appmenu_android"
                command.value = LaunchSubscription("https://duckduckgo.com/pro?origin=$origin".toUri())
            }
            is VpnMenuState.Subscribed -> command.value = LaunchVpnManagement
            VpnMenuState.Hidden -> {} // Menu item not visible
        }
        if (state != VpnMenuState.Hidden) {
            pixel.fire(AppPixelName.MENU_ACTION_VPN_PRESSED, mapOf(PixelParameter.STATUS to state.pixelParam))
        }
    }

    fun onAutoConsentPopUpHandled(isCosmetic: Boolean) {
        if (!currentBrowserViewState().maliciousSiteBlocked && site != null) {
            if (isCosmetic) {
                autoconsentPixelManager.fireDailyPixel(AutoConsentPixel.AUTOCONSENT_ANIMATION_SHOWN_COSMETIC_DAILY)
            } else {
                autoconsentPixelManager.fireDailyPixel(AutoConsentPixel.AUTOCONSENT_ANIMATION_SHOWN_DAILY)
            }
            if (adBlockingAnimationClaimed) return // ad-blocking badge is exclusive: suppress the animation, but the pixel above still fires
            viewModelScope.launch {
                if (trackersCount().isNotEmpty()) {
                    command.value = Command.EnqueueCookiesAnimation(isCosmetic)
                } else {
                    command.value = ShowAutoconsentAnimation(isCosmetic)
                }
            }
        }
    }

    fun onTabSwipedAway() {
        onboardingCompletionPromoPending = false
        command.value = GenerateWebViewPreviewImage
    }

    fun onLinkTextCopied(wasNotificationShown: Boolean) {
        if (!wasNotificationShown) {
            command.value = Command.ShowToast(R.string.linkTextCopied)
        }
    }

    fun onLinkTextCopyFailed() {
        command.value = Command.ShowToast(R.string.linkTextCopyFailed)
    }

    fun onBookmarksMenuItemClicked() {
        pixel.fire(AppPixelName.MENU_ACTION_BOOKMARKS_PRESSED)
        launchBookmarksActivity()
    }

    fun onNavigationBarBookmarksButtonClicked() {
        launchBookmarksActivity()
    }

    private fun launchBookmarksActivity() {
        command.value = LaunchBookmarksActivity
    }

    fun resetTrackersCount() {
        site?.resetTrackingEvents()
    }

    fun onOmnibarPrivacyShieldButtonPressed() {
        // No-op: experiment pixel tracking removed
    }

    fun onLogoReceived(serpLogo: SerpLogo) {
        omnibarViewState.value = currentOmnibarViewState().copy(serpLogo = serpLogo)
    }

    fun onDynamicLogoClicked(url: String) {
        command.value = Command.ShowSerpEasterEggLogo(url)
    }

    fun sendKeyboardFocusedPixel() {
        pixel.fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_KEYBOARD_USAGE)
        pixel.fire(DuckChatPixelName.PRODUCT_TELEMETRY_SURFACE_KEYBOARD_USAGE_DAILY, type = Daily())
    }

    fun onStartTrackersAnimation() {
        if (adBlockingAnimationClaimed) return // ad-blocking badge is exclusive for this page
        val site = siteLiveData.value
        val trackerEvents = site?.orderedTrackerBlockedEntities()
        command.value = Command.StartAddressBarTrackersAnimation(trackerEvents)
    }

    fun dismissDuckAiFireOnboardingCta() {
        viewModelScope.launch {
            // Legacy custom AI onboarding defers dismissal to the end of the linear orchestrator
            // run, so the CTA survives if the app is killed mid-onboarding and the flow
            // has to re-run on next launch.
            if (customAiOnboardingStore.isEnabled() && !customAiOnboardingStore.isSegmentedAiPath()) return@launch

            val cta = ctaViewState.value?.cta ?: return@launch
            if (cta is DaxDuckAiFireButtonContextualCta) {
                ctaViewModel.onUserDismissedCta(cta = cta)
            }
        }
    }

    fun onRedirectSuggestionClicked(url: String) {
        badUrlErrorPageWideEvent.onRedirectClicked(tabId)
        command.value = NavigationCommand.Navigate(url, getUrlHeaders(url))
    }

    private fun trackersCount(): String =
        siteLiveData.value?.trackerCount?.takeIf { it > 0 }?.toString() ?: ""

    companion object {
        private const val FIXED_PROGRESS = 50
        private const val UPGRADED_PROGRESS_THRESHOLD = 95
        private const val HELD_PROGRESS = NavigationProgressState.HELD_PROGRESS

        // Safety release for a held challenge page that never navigates again, which nothing else would end.
        // Normal pages are never delayed.
        private const val CHALLENGE_HOLD_CUTOFF_MS = 3000L

        private const val REFRESH_TRIGGER_DEBOUNCE_MILLIS = 200L
        private val SITE_UPDATE_INTERVAL = 16.milliseconds
        private const val AUTOCOMPLETE_DEBOUNCE_MILLIS = 300L

        // Minimum progress to show web content again after decided to hide web content (possible spoofing attack).
        // We think that progress is enough to assume next site has already loaded new content.
        private const val SHOW_CONTENT_MIN_PROGRESS = 50
        private const val NEW_CONTENT_MAX_DELAY_MS = 1000L
        private const val ONE_HOUR_IN_MS = 3_600_000

        private const val HTTP_STATUS_CODE_BAD_REQUEST_ERROR = 400
        private const val HTTP_STATUS_CODE_CLIENT_ERROR_PREFIX = 4 // 4xx, client error status code prefix
        private const val HTTP_STATUS_CODE_SERVER_ERROR_PREFIX = 5 // 5xx, server error status code prefix

        private const val CATEGORY_KEY = "category"
        private const val CLIENT_SIDE_HIT_KEY = "clientSideHit"

        private const val ABOUT_BLANK = "about:blank"

        private const val INTERNAL_FEEDBACK_URL = "https://internalapps.duckduckgo.com/internal-feedback/"

        // https://www.iso.org/iso-3166-country-codes.html
        private val PRINT_LETTER_FORMAT_COUNTRIES_ISO3166_2 =
            setOf(
                Locale.US.country,
                Locale.CANADA.country,
                "MX", // Mexico
            )
    }
}
