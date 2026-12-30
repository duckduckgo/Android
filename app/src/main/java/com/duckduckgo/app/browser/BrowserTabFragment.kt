/*
 * Copyright (c) 2018 DuckDuckGo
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

import android.Manifest
import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity.RESULT_OK
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintManager
import android.provider.MediaStore
import android.text.Spanned
import android.text.SpannedString
import android.text.TextUtils
import android.view.ContextMenu
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams
import android.view.ViewTreeObserver
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebView.FindListener
import android.webkit.WebView.HitTestResult
import android.webkit.WebView.HitTestResult.IMAGE_TYPE
import android.webkit.WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
import android.webkit.WebView.HitTestResult.UNKNOWN_TYPE
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.annotation.AnyThread
import androidx.annotation.AttrRes
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY
import androidx.core.text.toSpannable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import androidx.core.view.doOnPreDraw
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.postDelayed
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.commitNow
import androidx.fragment.app.setFragmentResultListener
import androidx.fragment.app.transaction
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.asFlow
import androidx.lifecycle.distinctUntilChanged
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayerSettingsNoParams
import com.duckduckgo.app.accessibility.data.AccessibilitySettingsDataStore
import com.duckduckgo.app.bookmarks.dialog.BookmarkAddedConfirmationDialog
import com.duckduckgo.app.bookmarks.dialog.BookmarkAddedConfirmationDialogFactory
import com.duckduckgo.app.browser.BrowserTabViewModel.FileChooserRequestedParams
import com.duckduckgo.app.browser.LongPressHandler.RequiredAction
import com.duckduckgo.app.browser.R.string
import com.duckduckgo.app.browser.SSLErrorType.NONE
import com.duckduckgo.app.browser.WebViewErrorResponse.LOADING
import com.duckduckgo.app.browser.WebViewErrorResponse.OMITTED
import com.duckduckgo.app.browser.api.OmnibarRepository
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker.WebViewCapability
import com.duckduckgo.app.browser.applinks.AppLinksHandler
import com.duckduckgo.app.browser.applinks.AppLinksLauncher
import com.duckduckgo.app.browser.applinks.AppLinksSnackBarConfigurator
import com.duckduckgo.app.browser.applinks.planExternalAppLaunch
import com.duckduckgo.app.browser.autofill.SystemAutofillEngagement
import com.duckduckgo.app.browser.commands.Command
import com.duckduckgo.app.browser.commands.Command.OpenBrokenSiteLearnMore
import com.duckduckgo.app.browser.commands.Command.ReportBrokenSiteError
import com.duckduckgo.app.browser.commands.Command.ShowBackNavigationHistory
import com.duckduckgo.app.browser.commands.NavigationCommand
import com.duckduckgo.app.browser.contextmenu.AskDuckAiTarget
import com.duckduckgo.app.browser.contextmenu.LongPressPopupMenu
import com.duckduckgo.app.browser.contextmenu.canAskDuckAiAboutImageAt
import com.duckduckgo.app.browser.contextmenu.longPressMenuConfigFor
import com.duckduckgo.app.browser.cookies.ThirdPartyCookieManager
import com.duckduckgo.app.browser.customtabs.CustomTabActivity
import com.duckduckgo.app.browser.customtabs.CustomTabPixelNames
import com.duckduckgo.app.browser.customtabs.CustomTabViewModel.Companion.CUSTOM_TAB_NAME_PREFIX
import com.duckduckgo.app.browser.databinding.FragmentBrowserTabBinding
import com.duckduckgo.app.browser.databinding.HttpAuthenticationBinding
import com.duckduckgo.app.browser.downloader.BlobConverterInjector
import com.duckduckgo.app.browser.duckchat.SwipeUpNewChatFeature
import com.duckduckgo.app.browser.duckchat.SwipeUpNewChatIndicator
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.browser.filechooser.FileChooserIntentBuilder
import com.duckduckgo.app.browser.filechooser.capture.launcher.UploadFromExternalMediaAppLauncher
import com.duckduckgo.app.browser.filechooser.capture.launcher.UploadFromExternalMediaAppLauncher.MediaCaptureResult.CouldNotCapturePermissionDenied
import com.duckduckgo.app.browser.filechooser.capture.launcher.UploadFromExternalMediaAppLauncher.MediaCaptureResult.ErrorAccessingMediaApp
import com.duckduckgo.app.browser.filechooser.capture.launcher.UploadFromExternalMediaAppLauncher.MediaCaptureResult.MediaCaptured
import com.duckduckgo.app.browser.filechooser.capture.launcher.UploadFromExternalMediaAppLauncher.MediaCaptureResult.NoMediaCaptured
import com.duckduckgo.app.browser.history.NavigationHistorySheet
import com.duckduckgo.app.browser.history.NavigationHistorySheet.NavigationHistorySheetListener
import com.duckduckgo.app.browser.httpauth.WebViewHttpAuthStore
import com.duckduckgo.app.browser.logindetection.DOMLoginDetector
import com.duckduckgo.app.browser.menu.BrowserMenuViewStateFactory
import com.duckduckgo.app.browser.menu.BrowserViewMode
import com.duckduckgo.app.browser.menu.TopInContextSection
import com.duckduckgo.app.browser.menu.VpnMenuStore
import com.duckduckgo.app.browser.model.BasicAuthenticationCredentials
import com.duckduckgo.app.browser.model.BasicAuthenticationRequest
import com.duckduckgo.app.browser.model.LongPressTarget
import com.duckduckgo.app.browser.nativeinput.NativeInputCallbacks
import com.duckduckgo.app.browser.nativeinput.NativeInputLaunch
import com.duckduckgo.app.browser.nativeinput.NativeInputManager
import com.duckduckgo.app.browser.navigation.bar.BrowserNavigationBarViewIntegration
import com.duckduckgo.app.browser.navigation.bar.view.BrowserNavigationBarObserver
import com.duckduckgo.app.browser.navigation.bar.view.BrowserNavigationBarView
import com.duckduckgo.app.browser.newtab.TabNextStepsState
import com.duckduckgo.app.browser.omnibar.Omnibar
import com.duckduckgo.app.browser.omnibar.Omnibar.FindInPageListener
import com.duckduckgo.app.browser.omnibar.Omnibar.ItemPressedListener
import com.duckduckgo.app.browser.omnibar.Omnibar.LogoClickListener
import com.duckduckgo.app.browser.omnibar.Omnibar.TextListener
import com.duckduckgo.app.browser.omnibar.Omnibar.ViewMode
import com.duckduckgo.app.browser.omnibar.Omnibar.ViewMode.*
import com.duckduckgo.app.browser.omnibar.OmnibarType
import com.duckduckgo.app.browser.omnibar.QueryOrigin
import com.duckduckgo.app.browser.omnibar.toBrowserViewMode
import com.duckduckgo.app.browser.pdf.BubbleTooltipDrawable
import com.duckduckgo.app.browser.pdf.PdfDownloadTooltipPopup
import com.duckduckgo.app.browser.pdf.PdfPixelName
import com.duckduckgo.app.browser.pdf.PdfPreviewGenerator
import com.duckduckgo.app.browser.print.CachedPdfPrintDocumentAdapter
import com.duckduckgo.app.browser.print.PrintDocumentAdapterFactory
import com.duckduckgo.app.browser.print.PrintInjector
import com.duckduckgo.app.browser.progressbar.MainFrameCommitNavigationClient
import com.duckduckgo.app.browser.shortcut.ShortcutBuilder
import com.duckduckgo.app.browser.suggestredirect.RedirectSuggestion
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewGenerator
import com.duckduckgo.app.browser.tabpreview.WebViewPreviewPersister
import com.duckduckgo.app.browser.tabs.transition.NewTabTransitionConfigProvider
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenCapturer
import com.duckduckgo.app.browser.tabs.transition.SwitcherOpenMotion
import com.duckduckgo.app.browser.ui.dialogs.AutomaticFireproofDialogOptions
import com.duckduckgo.app.browser.ui.dialogs.LaunchInExternalAppOptions
import com.duckduckgo.app.browser.urlextraction.DOMUrlExtractor
import com.duckduckgo.app.browser.urlextraction.UrlExtractingWebView
import com.duckduckgo.app.browser.urlextraction.UrlExtractingWebViewClient
import com.duckduckgo.app.browser.viewstate.AccessibilityViewState
import com.duckduckgo.app.browser.viewstate.AutoCompleteViewState
import com.duckduckgo.app.browser.viewstate.BrowserViewState
import com.duckduckgo.app.browser.viewstate.CtaViewState
import com.duckduckgo.app.browser.viewstate.FindInPageViewState
import com.duckduckgo.app.browser.viewstate.GlobalLayoutViewState
import com.duckduckgo.app.browser.viewstate.LoadingViewState
import com.duckduckgo.app.browser.viewstate.OmnibarViewState
import com.duckduckgo.app.browser.viewstate.PrivacyShieldViewState
import com.duckduckgo.app.browser.viewstate.SavedSiteChangedViewState
import com.duckduckgo.app.browser.webauthn.WebViewPasskeyInitializer
import com.duckduckgo.app.browser.webshare.WebShareChooser
import com.duckduckgo.app.browser.webshare.WebViewCompatWebShareChooser
import com.duckduckgo.app.browser.webview.ClipboardImageInjector
import com.duckduckgo.app.browser.webview.MaliciousSiteBlockedWarningLayout
import com.duckduckgo.app.browser.webview.SslWarningLayout
import com.duckduckgo.app.browser.webview.WebContentDebugging
import com.duckduckgo.app.browser.webview.WebViewBlobDownloadFeature
import com.duckduckgo.app.clipboard.ClipboardInteractor
import com.duckduckgo.app.cta.ui.BrokenSitePromptDialogCta
import com.duckduckgo.app.cta.ui.ContextualDaxDialogCta
import com.duckduckgo.app.cta.ui.Cta
import com.duckduckgo.app.cta.ui.CtaViewModel
import com.duckduckgo.app.cta.ui.DaxBubbleCta
import com.duckduckgo.app.cta.ui.DaxBubbleCta.DaxDialogIntroOption
import com.duckduckgo.app.cta.ui.DaxDuckAiFireButtonContextualCta
import com.duckduckgo.app.cta.ui.KeyboardFollowingCallback
import com.duckduckgo.app.cta.ui.PrivacyProSkippedOnboardingBottomSheetDialog
import com.duckduckgo.app.cta.ui.SubscriptionPromoModalCta
import com.duckduckgo.app.di.AppCoroutineScope
import com.duckduckgo.app.fire.fireproofwebsite.data.FireproofWebsiteEntity
import com.duckduckgo.app.fire.fireproofwebsite.data.website
import com.duckduckgo.app.generalsettings.showonapplaunch.ShowOnAppLaunchScreenNoParams
import com.duckduckgo.app.global.model.PrivacyShield.UNKNOWN
import com.duckduckgo.app.global.view.NonDismissibleBehavior
import com.duckduckgo.app.global.view.launchDefaultAppActivity
import com.duckduckgo.app.global.view.renderIfChanged
import com.duckduckgo.app.internalfeedback.InternalFeedbackScreenshotCapturer
import com.duckduckgo.app.pixels.AppPixelName
import com.duckduckgo.app.pixels.BrowserModeSwitchSource
import com.duckduckgo.app.settings.db.SettingsDataStore
import com.duckduckgo.app.statistics.pixels.Pixel
import com.duckduckgo.app.statistics.pixels.Pixel.PixelParameter
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Count
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Daily
import com.duckduckgo.app.statistics.pixels.Pixel.PixelType.Unique
import com.duckduckgo.app.tabs.DuckChatLaunch
import com.duckduckgo.app.tabs.TabManagerFeatureFlags
import com.duckduckgo.app.tabs.ui.GridViewColumnCalculator
import com.duckduckgo.app.tabs.ui.TabSwitcherActivity
import com.duckduckgo.app.youtubeshortcut.ui.YouTubeShortcutBottomSheetDialog
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.autoconsent.api.Autoconsent
import com.duckduckgo.autoconsent.api.AutoconsentCallback
import com.duckduckgo.autoconsent.api.AutoconsentResult
import com.duckduckgo.autofill.api.AutofillCapabilityChecker
import com.duckduckgo.autofill.api.AutofillEventListener
import com.duckduckgo.autofill.api.AutofillFragmentResultsPlugin
import com.duckduckgo.autofill.api.AutofillImportLaunchSource.InBrowserPromo
import com.duckduckgo.autofill.api.AutofillScreenLaunchSource
import com.duckduckgo.autofill.api.AutofillScreens.AutofillPasswordsManagementScreenWithSuggestions
import com.duckduckgo.autofill.api.AutofillScreens.AutofillPasswordsManagementViewCredential
import com.duckduckgo.autofill.api.BrowserAutofill
import com.duckduckgo.autofill.api.Callback
import com.duckduckgo.autofill.api.CredentialAutofillDialogFactory
import com.duckduckgo.autofill.api.CredentialAutofillPickerDialog
import com.duckduckgo.autofill.api.CredentialSavePickerDialog
import com.duckduckgo.autofill.api.CredentialUpdateExistingCredentialsDialog
import com.duckduckgo.autofill.api.EmailProtectionChooseEmailDialog
import com.duckduckgo.autofill.api.EmailProtectionInContextSignUpDialog
import com.duckduckgo.autofill.api.EmailProtectionInContextSignUpHandleVerificationLink
import com.duckduckgo.autofill.api.EmailProtectionInContextSignUpScreenNoParams
import com.duckduckgo.autofill.api.EmailProtectionInContextSignUpScreenResult
import com.duckduckgo.autofill.api.EmailProtectionUserPromptListener
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector.ContainsCredentialsResult.ExactMatch
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector.ContainsCredentialsResult.NoMatch
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector.ContainsCredentialsResult.UrlOnlyMatch
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector.ContainsCredentialsResult.UsernameMatchDifferentPassword
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector.ContainsCredentialsResult.UsernameMatchMissingPassword
import com.duckduckgo.autofill.api.ExistingCredentialMatchDetector.ContainsCredentialsResult.UsernameMissing
import com.duckduckgo.autofill.api.UseGeneratedPasswordDialog
import com.duckduckgo.autofill.api.credential.saving.DuckAddressLoginCreator
import com.duckduckgo.autofill.api.domain.app.LoginCredentials
import com.duckduckgo.autofill.api.domain.app.LoginTriggerType
import com.duckduckgo.autofill.api.emailprotection.EmailInjector
import com.duckduckgo.browser.api.WebViewVersionProvider
import com.duckduckgo.browser.api.autocomplete.AutoComplete.AutoCompleteSuggestion
import com.duckduckgo.browser.api.brokensite.BrokenSiteData
import com.duckduckgo.browser.api.brokensite.BrokenSiteData.ReportFlow.RELOAD_THREE_TIMES_WITHIN_20_SECONDS
import com.duckduckgo.browser.api.ui.BrowserScreens.WebViewActivityWithParams
import com.duckduckgo.browser.api.webviewcompat.WebViewCompatWrapper
import com.duckduckgo.browser.api.wideevents.BrowserInteractionsPlugin
import com.duckduckgo.browser.feature.toggles.AndroidBrowserConfigFeature
import com.duckduckgo.browser.ui.autocomplete.BrowserAutoCompleteSuggestionsAdapter
import com.duckduckgo.browser.ui.browsermenu.BrowserMenuBottomSheet
import com.duckduckgo.browser.ui.browsermenu.VpnMenuState
import com.duckduckgo.browser.ui.newtab.hatch.NewTabReturnHatchView
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.browsermode.api.FireModeAvailability
import com.duckduckgo.browsermode.api.WebViewModeInitializer
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.DuckDuckGoFragment
import com.duckduckgo.common.ui.isRebrandAreaEnabled
import com.duckduckgo.common.ui.menu.PopupMenu
import com.duckduckgo.common.ui.store.BrowserAppTheme
import com.duckduckgo.common.ui.tabs.SwipingTabsFeatureProvider
import com.duckduckgo.common.ui.view.DaxDialog
import com.duckduckgo.common.ui.view.PopupMenuItemView
import com.duckduckgo.common.ui.view.addClickableLink
import com.duckduckgo.common.ui.view.button.ButtonType.SECONDARY
import com.duckduckgo.common.ui.view.dialog.ActionBottomSheetDialog
import com.duckduckgo.common.ui.view.dialog.CustomAlertDialogBuilder
import com.duckduckgo.common.ui.view.dialog.DaxAlertDialog
import com.duckduckgo.common.ui.view.dialog.StackedAlertDialogBuilder
import com.duckduckgo.common.ui.view.dialog.StackedButton
import com.duckduckgo.common.ui.view.dialog.TextAlertDialogBuilder
import com.duckduckgo.common.ui.view.fadeTransitionConfig
import com.duckduckgo.common.ui.view.getColorFromAttr
import com.duckduckgo.common.ui.view.gone
import com.duckduckgo.common.ui.view.hide
import com.duckduckgo.common.ui.view.hideKeyboard
import com.duckduckgo.common.ui.view.isFullScreen
import com.duckduckgo.common.ui.view.isImmersiveModeEnabled
import com.duckduckgo.common.ui.view.makeSnackbarWithNoBottomInset
import com.duckduckgo.common.ui.view.show
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.ConflatedJob
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.common.utils.FragmentViewModelFactory
import com.duckduckgo.common.utils.KeyboardVisibilityUtil
import com.duckduckgo.common.utils.device.isTablet
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.common.utils.extensions.hideKeyboard
import com.duckduckgo.common.utils.extensions.html
import com.duckduckgo.common.utils.extensions.showKeyboard
import com.duckduckgo.common.utils.extensions.websiteFromGeoLocationsApiOrigin
import com.duckduckgo.common.utils.keyboardVisibilityFlow
import com.duckduckgo.common.utils.playstore.PlayStoreUtils
import com.duckduckgo.common.utils.plugins.PluginPoint
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider
import com.duckduckgo.dataclearing.api.fire.FireDialogProvider.FireDialogOrigin
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.downloads.api.DOWNLOAD_SNACKBAR_DELAY
import com.duckduckgo.downloads.api.DOWNLOAD_SNACKBAR_LENGTH
import com.duckduckgo.downloads.api.DownloadCommand
import com.duckduckgo.downloads.api.DownloadConfirmation
import com.duckduckgo.downloads.api.DownloadConfirmationDialogListener
import com.duckduckgo.downloads.api.DownloadsFileActions
import com.duckduckgo.downloads.api.FileDownloader
import com.duckduckgo.downloads.api.FileDownloader.PendingFileDownload
import com.duckduckgo.duckchat.api.DuckAiAskActions
import com.duckduckgo.duckchat.api.DuckAiFeatureState
import com.duckduckgo.duckchat.api.DuckAiTermsConsent
import com.duckduckgo.duckchat.api.DuckAiToolPermissionPrompts
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.duckchat.api.DuckChatContextual
import com.duckduckgo.duckchat.api.DuckChatEntryPoint
import com.duckduckgo.duckchat.api.DuckChatHistoryParams
import com.duckduckgo.duckchat.api.DuckChatHistorySource
import com.duckduckgo.duckchat.api.InputMode
import com.duckduckgo.duckchat.api.isDuckAiConversation
import com.duckduckgo.duckchat.api.nativeinput.NativeInputState.InteractionLock
import com.duckduckgo.duckchat.api.nativeinput.NativeInputStateProvider
import com.duckduckgo.duckchat.impl.contextual.DuckChatContextualSharedViewModel
import com.duckduckgo.duckchat.impl.pixel.DuckChatPixelName
import com.duckduckgo.js.messaging.api.JsCallbackData
import com.duckduckgo.js.messaging.api.JsMessageCallback
import com.duckduckgo.js.messaging.api.JsMessaging
import com.duckduckgo.js.messaging.api.SubscriptionEventData
import com.duckduckgo.malicioussiteprotection.api.MaliciousSiteProtection.Feed
import com.duckduckgo.mobile.android.app.tracking.ui.AppTrackingProtectionScreens.AppTrackerOnboardingActivityWithEmptyParamsParams
import com.duckduckgo.navigation.api.GlobalActivityStarter
import com.duckduckgo.navigation.api.GlobalActivityStarter.DeeplinkActivityParams
import com.duckduckgo.networkprotection.api.NetworkProtectionScreens.NetworkProtectionManagementScreenNoParams
import com.duckduckgo.newtabpage.api.NewTabPageProvider
import com.duckduckgo.newtabpage.api.NtpAfterIdleManager
import com.duckduckgo.pagetranslation.api.PageTranslation
import com.duckduckgo.pagetranslation.api.TabContent
import com.duckduckgo.pdfviewer.api.PdfViewer
import com.duckduckgo.privacy.dashboard.api.ui.DashboardOpener
import com.duckduckgo.privacy.dashboard.api.ui.PrivacyDashboardHybridScreenParams.BrokenSiteForm
import com.duckduckgo.privacy.dashboard.api.ui.PrivacyDashboardHybridScreenParams.BrokenSiteForm.BrokenSiteFormReportFlow
import com.duckduckgo.privacy.dashboard.api.ui.PrivacyDashboardHybridScreenParams.PrivacyDashboardPrimaryScreen
import com.duckduckgo.privacy.dashboard.api.ui.PrivacyDashboardHybridScreenParams.PrivacyDashboardToggleReportScreen
import com.duckduckgo.privacy.dashboard.api.ui.PrivacyDashboardHybridScreenResult
import com.duckduckgo.remote.messaging.api.SharePromoLinkIntentFactory
import com.duckduckgo.savedsites.api.models.SavedSite
import com.duckduckgo.savedsites.api.models.SavedSite.Bookmark
import com.duckduckgo.savedsites.api.models.SavedSitesNames
import com.duckduckgo.savedsites.impl.bookmarks.FaviconPromptSheet
import com.duckduckgo.savedsites.impl.dialogs.EditSavedSiteDialogFragment
import com.duckduckgo.serp.logos.api.SerpLogo
import com.duckduckgo.serp.logos.api.SerpLogoScreens.EasterEggLogoScreen
import com.duckduckgo.serp.logos.api.SerpLogos
import com.duckduckgo.settings.api.IncognitoKeyboard
import com.duckduckgo.site.permissions.api.SitePermissionsDialogLauncher
import com.duckduckgo.site.permissions.api.SitePermissionsGrantedListener
import com.duckduckgo.site.permissions.api.SitePermissionsManager.SitePermissions
import com.duckduckgo.subscriptions.api.Subscriptions
import com.duckduckgo.sync.api.SyncActivityStartSyncFlow
import com.duckduckgo.user.agent.api.ClientBrandHintProvider
import com.duckduckgo.user.agent.api.UserAgentProvider
import com.duckduckgo.voice.api.VoiceSearchLauncher
import com.duckduckgo.voice.api.VoiceSearchLauncher.Source.BROWSER
import com.duckduckgo.voice.api.VoiceSearchLauncher.VoiceSearchMode
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import logcat.LogPriority.ERROR
import logcat.LogPriority.INFO
import logcat.LogPriority.VERBOSE
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import okio.ByteString.Companion.encode
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Named
import kotlin.coroutines.CoroutineContext
import kotlin.getValue
import kotlin.time.Duration.Companion.seconds
import com.duckduckgo.mobile.android.R as CommonR

@InjectWith(FragmentScope::class)
class BrowserTabFragment :
    DuckDuckGoFragment(R.layout.fragment_browser_tab),
    FindListener,
    CoroutineScope,
    DownloadConfirmationDialogListener,
    SitePermissionsGrantedListener,
    AutofillEventListener,
    EmailProtectionUserPromptListener {
    private val supervisorJob = SupervisorJob()

    private var duckAiContextualFragment: Fragment? = null
    private var removeContextualSheetWhenHidden = false
    private var duckChatButtonAnchor: View? = null
    private var contextualSheetLayoutChangeListener: View.OnLayoutChangeListener? = null
    private var contextualSheetBottomSheetCallback: BottomSheetBehavior.BottomSheetCallback? = null

    private var voiceActiveOnThisTab: Boolean = false

    @Inject
    lateinit var nativeInputManager: NativeInputManager

    @Inject
    lateinit var browserInteractionsPlugins: PluginPoint<BrowserInteractionsPlugin>

    @Inject
    lateinit var fireDialogProvider: FireDialogProvider

    @Inject
    lateinit var pageTranslation: PageTranslation

    override val coroutineContext: CoroutineContext
        get() = supervisorJob + dispatchers.main()

    @Inject
    lateinit var dispatchers: DispatcherProvider

    @Inject
    lateinit var webViewClient: BrowserWebViewClient

    @Inject
    lateinit var webChromeClient: BrowserChromeClient

    @Inject
    lateinit var webViewModeInitializer: WebViewModeInitializer

    @Inject
    lateinit var viewModelFactory: FragmentViewModelFactory

    @Inject
    lateinit var fileChooserIntentBuilder: FileChooserIntentBuilder

    @Inject
    lateinit var fileDownloader: FileDownloader

    @Inject
    lateinit var shortcutBuilder: ShortcutBuilder

    @Inject
    lateinit var clipboardManager: ClipboardManager

    @Inject
    lateinit var pixel: Pixel

    @Inject
    lateinit var ntpAfterIdleManager: NtpAfterIdleManager

    @Inject
    lateinit var vpnMenuStore: VpnMenuStore

    @Inject
    lateinit var ctaViewModel: CtaViewModel

    @Inject
    lateinit var previewGenerator: WebViewPreviewGenerator

    @Inject
    lateinit var pdfPreviewGenerator: PdfPreviewGenerator

    @Inject
    lateinit var pdfViewer: PdfViewer

    @Inject
    lateinit var internalFeedbackScreenshotCapturer: InternalFeedbackScreenshotCapturer

    @Inject
    lateinit var previewPersister: WebViewPreviewPersister

    @Inject
    lateinit var loginDetector: DOMLoginDetector

    @Inject
    lateinit var blobConverterInjector: BlobConverterInjector

    @Inject
    lateinit var clipboardImageInjector: ClipboardImageInjector

    @Inject
    lateinit var bookmarkAddedConfirmationDialogFactory: BookmarkAddedConfirmationDialogFactory

    val tabId get() = requireArguments()[TAB_ID_ARG] as String
    private val customTabToolbarColor get() = requireArguments().getInt(CUSTOM_TAB_TOOLBAR_COLOR_ARG)
    private val tabDisplayedInCustomTabScreen get() = requireArguments().getBoolean(TAB_DISPLAYED_IN_CUSTOM_TAB_SCREEN_ARG)
    private val customTabClientPackage get() = requireArguments().getString(CLIENT_PACKAGE_ARG)
    private val customTabReferrerPackage get() = requireArguments().getString(REFERRER_PACKAGE_ARG)
    private val launchingAppPackage get() = requireArguments().getString(LAUNCHING_APP_PACKAGE_ARG)

    private val isLaunchedFromExternalApp get() = requireArguments().getBoolean(LAUNCH_FROM_EXTERNAL_EXTRA)

    @Inject
    lateinit var browserMode: BrowserMode

    @Inject
    lateinit var incognitoKeyboard: IncognitoKeyboard

    @Inject
    lateinit var userAgentProvider: UserAgentProvider

    @Inject
    lateinit var webViewHttpAuthStore: WebViewHttpAuthStore

    @Inject
    lateinit var thirdPartyCookieManager: ThirdPartyCookieManager

    @Inject
    lateinit var emailInjector: EmailInjector

    @Inject
    lateinit var browserAutofill: BrowserAutofill

    @Inject
    lateinit var serpLogos: SerpLogos

    @Inject
    lateinit var faviconManager: FaviconManager

    @Inject
    lateinit var topInContextSections: PluginPoint<TopInContextSection>

    @Inject
    lateinit var gridViewColumnCalculator: GridViewColumnCalculator

    @Inject
    lateinit var appTheme: BrowserAppTheme

    @Inject
    lateinit var accessibilitySettingsDataStore: AccessibilitySettingsDataStore

    @Inject
    lateinit var playStoreUtils: PlayStoreUtils

    @Inject
    @AppCoroutineScope
    lateinit var appCoroutineScope: CoroutineScope

    @Inject
    lateinit var switcherOpenCapturer: SwitcherOpenCapturer

    @Inject
    lateinit var newTabTransitionConfigProvider: NewTabTransitionConfigProvider

    @Inject
    lateinit var appBuildConfig: AppBuildConfig

    @Inject
    lateinit var downloadsFileActions: DownloadsFileActions

    @Inject
    lateinit var urlExtractingWebViewClient: () -> UrlExtractingWebViewClient

    @Inject
    lateinit var urlExtractor: () -> DOMUrlExtractor

    @Inject
    lateinit var urlExtractorUserAgent: () -> UserAgentProvider

    @Inject
    lateinit var voiceSearchLauncher: VoiceSearchLauncher

    @Inject
    lateinit var printInjector: PrintInjector

    @Inject
    lateinit var credentialAutofillDialogFactory: CredentialAutofillDialogFactory

    @Inject
    lateinit var duckAddressInjectedResultHandler: DuckAddressLoginCreator

    @Inject
    lateinit var existingCredentialMatchDetector: ExistingCredentialMatchDetector

    @Inject
    lateinit var autoconsent: Autoconsent

    @Inject
    lateinit var autofillCapabilityChecker: AutofillCapabilityChecker

    @Inject
    lateinit var sitePermissionsDialogLauncher: SitePermissionsDialogLauncher

    @Inject
    lateinit var duckAiToolPermissionPrompts: DuckAiToolPermissionPrompts

    @Inject
    lateinit var globalActivityStarter: GlobalActivityStarter

    @Inject
    @Named("ContentScopeScripts")
    lateinit var contentScopeScripts: JsMessaging

    @Inject
    @Named("DuckPlayer")
    lateinit var duckPlayerScripts: JsMessaging

    @Inject
    lateinit var webContentDebugging: WebContentDebugging

    @Inject
    lateinit var externalCameraLauncher: UploadFromExternalMediaAppLauncher

    @Inject
    lateinit var downloadConfirmation: DownloadConfirmation

    @Inject
    lateinit var appLinksSnackBarConfigurator: AppLinksSnackBarConfigurator

    @Inject
    lateinit var appLinksLauncher: AppLinksLauncher

    @Inject
    lateinit var appLinksHandler: AppLinksHandler

    @Inject
    lateinit var clientBrandHintProvider: ClientBrandHintProvider

    @Inject
    lateinit var subscriptions: Subscriptions

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    @Inject
    lateinit var webViewVersionProvider: WebViewVersionProvider

    @Inject
    lateinit var webViewBlobDownloadFeature: WebViewBlobDownloadFeature

    @Inject
    lateinit var newTabPageProvider: NewTabPageProvider

    @Inject
    lateinit var duckPlayer: DuckPlayer

    @Inject
    lateinit var duckChat: DuckChat

    @Inject
    lateinit var termsConsent: DuckAiTermsConsent

    @Inject
    lateinit var duckChatContextual: DuckChatContextual

    @Inject
    lateinit var duckAiFeatureState: DuckAiFeatureState

    @Inject
    lateinit var fireModeAvailability: FireModeAvailability

    @Inject
    lateinit var duckAiAskActions: DuckAiAskActions

    @Inject
    lateinit var tabManagerFeatureFlags: TabManagerFeatureFlags

    @Inject
    lateinit var webViewCapabilityChecker: WebViewCapabilityChecker

    @Inject
    lateinit var swipingTabsFeature: SwipingTabsFeatureProvider

    @Inject
    lateinit var androidBrowserConfigFeature: AndroidBrowserConfigFeature

    @Inject
    lateinit var passkeyInitializer: WebViewPasskeyInitializer

    @Inject
    lateinit var webViewCompatWrapper: WebViewCompatWrapper

    @Inject
    lateinit var omnibarRepository: OmnibarRepository

    @Inject
    lateinit var webViewCompatTestHelper: WebViewCompatTestHelper

    @Inject
    lateinit var browserMenuViewStateFactory: BrowserMenuViewStateFactory

    @Inject
    lateinit var addressDisplayFormatter: AddressDisplayFormatter

    @Inject
    lateinit var clipboardInteractor: ClipboardInteractor

    @Inject
    lateinit var edgeToEdgeHandler: EdgeToEdgeHandler

    /**
     * We use this to monitor whether the user was seeing the in-context Email Protection signup prompt
     * This is needed because the activity stack will be cleared if an external link is opened in our browser
     * We need to be able to determine if inContextEmailProtection view was showing. If it was, it will consume email verification links.
     */
    var inContextEmailProtectionShowing: Boolean = false

    private var urlExtractingWebView: UrlExtractingWebView? = null

    var messageFromPreviousTab: Message? = null

    // One-shot input-screen mode this tab should land on (e.g. "New Tab" → Search), set by whoever
    // opened the tab and handed to the viewmodel in loadData. Not persisted: only meaningful for the
    // tab's initial launch within this process.
    var inputModeTarget: InputMode? = null

    // One-shot native input instructions for this tab's first Duck.ai show (e.g. from a home-screen widget).
    // Not persisted, for the same reason as inputModeTarget.
    var nativeInputLaunch: NativeInputLaunch? = null

    private val initialUrl get() = requireArguments().getString(URL_EXTRA_ARG)

    private val skipHome get() = requireArguments().getBoolean(SKIP_HOME_ARG)

    private var bottomSheetMenu: BrowserMenuBottomSheet? = null
    private var pdfDownloadTooltipPopup: PdfDownloadTooltipPopup? = null
    private var privacyProSkippedOnboardingBottomSheet: PrivacyProSkippedOnboardingBottomSheetDialog? = null

    private lateinit var autoCompleteSuggestionsAdapter: BrowserAutoCompleteSuggestionsAdapter
    private val autoCompleteKeyboardDismissScrollListener =
        object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(
                recyclerView: RecyclerView,
                newState: Int,
            ) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    hideKeyboardImmediatelyRetainFocus()
                }
            }
        }

    // Used to represent a file to download, but may first require permission
    private var pendingFileDownload: PendingFileDownload? = null

    private var pendingUploadTask: ValueCallback<Array<Uri>>? = null

    private lateinit var renderer: BrowserTabFragmentRenderer

    @Inject
    lateinit var autofillFragmentResultListeners: PluginPoint<AutofillFragmentResultsPlugin>

    @Inject
    lateinit var systemAutofillEngagement: SystemAutofillEngagement

    @Inject
    lateinit var sharePromoLinkIntentFactory: SharePromoLinkIntentFactory

    @Inject
    lateinit var swipeUpNewChatFeature: SwipeUpNewChatFeature

    @Inject
    lateinit var nativeInputStateProvider: NativeInputStateProvider

    private var isActiveTab: Boolean = false

    private val downloadMessagesJob = ConflatedJob()

    private val viewModel: BrowserTabViewModel by lazy {
        val viewModel = ViewModelProvider(this, viewModelFactory)[BrowserTabViewModel::class.java]
        viewModel.loadData(tabId, initialUrl, skipHome, isLaunchedFromExternalApp, inputModeTarget)
        viewModel
    }

    private val sharedContextualViewModel: DuckChatContextualSharedViewModel by viewModels()

    private val tabNextStepsState: TabNextStepsState by viewModels()

    private val binding: FragmentBrowserTabBinding by viewBinding()

    private lateinit var browserNavigationBarIntegration: BrowserNavigationBarViewIntegration

    private lateinit var omnibar: Omnibar

    private lateinit var webViewContainer: FrameLayout

    private var autocompleteItemOffsetTop: Int = 0
    private var autocompleteFirstVisibleItemPosition: Int = 0

    private val newBrowserTab
        get() = binding.includeNewBrowserTab

    private val errorView
        get() = binding.includeErrorView

    private val maliciousWarningViewIfInflated: MaliciousSiteBlockedWarningLayout?
        get() = binding.rootView.findViewById(R.id.maliciousSiteWarningLayout)

    private val maliciousWarningView: MaliciousSiteBlockedWarningLayout
        get() = maliciousWarningViewIfInflated
            ?: (binding.maliciousSiteWarningLayoutStub.inflate() as MaliciousSiteBlockedWarningLayout).also {
                if (viewStateSavingDisabled) it.disableViewStateSaving()
            }

    private val sslErrorViewIfInflated: SslWarningLayout?
        get() = binding.rootView.findViewById(R.id.sslErrorWarningLayout)

    private val sslErrorView: SslWarningLayout
        get() = sslErrorViewIfInflated
            ?: (binding.sslErrorWarningLayoutStub.inflate() as SslWarningLayout).also {
                if (viewStateSavingDisabled) it.disableViewStateSaving()
            }

    private val swipeUpNewChatIndicatorIfInflated: SwipeUpNewChatIndicator?
        get() = binding.rootView.findViewById(R.id.swipeUpNewChatIndicator)

    private val swipeUpNewChatIndicator: SwipeUpNewChatIndicator
        get() = swipeUpNewChatIndicatorIfInflated
            ?: (binding.swipeUpNewChatIndicatorStub.inflate() as SwipeUpNewChatIndicator).also {
                it.content = binding.webViewContainer
            }

    private var viewStateSavingDisabled = false

    private val daxDialogIntroBubble
        get() = binding.includeNewBrowserTab.includeOnboardingDaxDialogBubble

    private val brandDesignDialogScrollView
        get() = binding.includeNewBrowserTab.brandDesignDialogScrollView

    private val daxDialogInContextBrandDesign
        get() = binding.includeOnboardingInContextDaxDialogBrandDesign

    private var lastOrientation: Int = Configuration.ORIENTATION_UNDEFINED

    private val newTabReturnHatchView
        get() = binding.includeNewBrowserTab.newTabReturnHatchView

    // Optimization to prevent against excessive work generating WebView previews; an existing job will be cancelled if a new one is launched
    private var bitmapGeneratorJob: Job? = null
    private var tabSwitcherPreviewSaveJob: Job? = null
    private var tabPreviewFrame: TabPreviewFrame? = null

    private class TabPreviewFrame(var rendered: Boolean = false)

    private val browserActivity
        get() = activity as? BrowserActivity

    // Duck.ai "+" popup menu, anchored to the omnibar + button (see popup_chat_menu.xml).
    private val chatMenuPopup by lazy {
        PopupMenu(layoutInflater, com.duckduckgo.duckchat.impl.R.layout.popup_chat_menu).apply {
            onMenuItemClicked(contentView.findViewById(com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewChat)) {
                viewModel.openNewDuckChatFromChatMenu()
            }
            onMenuItemClicked(contentView.findViewById(com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewVoiceChat)) {
                viewModel.openNewVoiceChatFromChatMenu()
            }
            onMenuItemClicked(contentView.findViewById(com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewImage)) {
                viewModel.openNewImageDuckChatFromChatMenu()
            }
            onMenuItemClicked(contentView.findViewById(com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewTab)) {
                // With the native sidebar this entry opens the new tab with its
                // input screen surfaced on the Search tab. The target is threaded to the new tab itself rather than
                // armed globally, so it can't be consumed by another tab. The
                // entry stays in the current mode (Regular vs Fire tab).
                val plusMenuUpdateEnabled = tabManagerFeatureFlags.duckAiPlusMenuUpdate().isEnabled()
                viewModel.onNewTabFromChatMenuSelected()
                browserActivity?.let { activity ->
                    activity.launchNewTab(
                        browserMode = if (plusMenuUpdateEnabled) activity.currentBrowserMode else BrowserMode.REGULAR,
                        inputModeTarget = if (plusMenuUpdateEnabled || duckAiFeatureState.nativeDuckAiSidebar.value) {
                            InputMode.SEARCH
                        } else {
                            null
                        },
                        animated = true,
                    )
                }
            }
            onMenuItemClicked(contentView.findViewById(com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewFireTab)) {
                viewModel.onNewFireTabFromChatMenuSelected()
                browserActivity?.launchNewTab(browserMode = BrowserMode.FIRE, animated = true)
            }
        }
    }

    private var webView: DuckDuckGoWebView? = null
    private var isWebViewGestureInProgress = false
    private val webViewListenerRegistration = WebViewListenerRegistration()
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var lastLongPressUrl: String? = null
    private var hideNativeInputForTabSwitcher = false
    private var switcherOpenMotion: SwitcherOpenMotion? = null
    private var tabSwitcherLaunchJob: Job? = null
    private var isTabSwitcherOpen = false

    private val tabSwitcherActivityResult =
        registerForActivityResult(StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                // Handle any result data if needed
                result.data?.let { intent ->
                    intent.getStringExtra(TabSwitcherActivity.EXTRA_KEY_SELECTED_TAB_ID)?.let { browserActivity?.requestNativeInputFocus(it) }
                    intent.extras?.let { extras ->
                        val deletedTabIds = extras.getStringArrayList(TabSwitcherActivity.EXTRA_KEY_DELETED_TAB_IDS)
                        if (!deletedTabIds.isNullOrEmpty()) {
                            (activity as? BrowserActivity?)?.onTabsDeletedInTabSwitcher(deletedTabIds)
                        }
                    }
                }
            }
        }

    private val activityResultHandlerEmailProtectionInContextSignup =
        registerForActivityResult(StartActivityForResult()) { result: ActivityResult ->
            when (result.resultCode) {
                EmailProtectionInContextSignUpScreenResult.SUCCESS -> {
                    browserAutofill.inContextEmailProtectionFlowFinished()
                    inContextEmailProtectionShowing = false
                }

                EmailProtectionInContextSignUpScreenResult.CANCELLED -> {
                    browserAutofill.inContextEmailProtectionFlowFinished()
                    inContextEmailProtectionShowing = false
                }

                else -> {
                    // we don't set inContextEmailProtectionShowing to false here because the system is cancelling it
                    // this is likely because of an external link being clicked (e.g., the email protection verification link)
                }
            }
        }

    private val activityResultPrivacyDashboard =
        registerForActivityResult(StartActivityForResult()) { result: ActivityResult ->
            if (result.resultCode == PrivacyDashboardHybridScreenResult.REPORT_SUBMITTED) {
                binding.rootView
                    .makeSnackbarWithNoBottomInset(
                        resId = string.brokenSiteSubmittedReportMessage,
                        duration = Snackbar.LENGTH_LONG,
                    ).show()
            }
        }

    private val errorSnackbar: Snackbar by lazy {
        binding.browserLayout
            .makeSnackbarWithNoBottomInset(R.string.crashedWebViewErrorMessage, Snackbar.LENGTH_INDEFINITE)
            .setBehavior(NonDismissibleBehavior())
    }

    private val autoconsentCallback =
        object : AutoconsentCallback {
            override fun onFirstPopUpHandled() {}

            override fun onPopUpHandled(isCosmetic: Boolean) {
                viewModel.onAutoConsentPopUpHandled(isCosmetic)
            }

            override fun onResultReceived(result: AutoconsentResult) {
                viewModel.onAutoconsentResultReceived(result)
            }
        }

    private val autofillCallback =
        object : Callback {
            override suspend fun onCredentialsAvailableToInject(
                originalUrl: String,
                credentials: List<LoginCredentials>,
                triggerType: LoginTriggerType,
            ) {
                withContext(dispatchers.main()) {
                    showAutofillDialogChooseCredentials(originalUrl, credentials, triggerType)
                }
            }

            override suspend fun onGeneratedPasswordAvailableToUse(
                originalUrl: String,
                username: String?,
                generatedPassword: String,
            ) {
                // Fire mode never offers to use or save a generated password — its session leaves no trace.
                if (browserMode == BrowserMode.FIRE) {
                    return
                }

                // small delay added to let keyboard disappear if it was present; helps avoid jarring transition
                delay(KEYBOARD_DELAY)

                withContext(dispatchers.main()) {
                    showUserAutoGeneratedPasswordDialog(originalUrl, username, generatedPassword)
                }
            }

            override fun noCredentialsAvailable(originalUrl: String) {
                viewModel.returnNoCredentialsWithPage(originalUrl)
            }

            override fun onCredentialsSaved(savedCredentials: LoginCredentials) {
                viewModel.onShowUserCredentialsSaved(savedCredentials)
            }

            override suspend fun promptUserToImportPassword(originalUrl: String) {
                withContext(dispatchers.main()) {
                    showDialogHidingPrevious(
                        credentialAutofillDialogFactory.autofillImportPasswordsPromoDialog(
                            importSource = InBrowserPromo,
                            tabId = tabId,
                            url = originalUrl,
                        ),
                        tabId,
                        requiredUrl = originalUrl,
                    )
                }
            }

            override suspend fun onCredentialsAvailableToSave(
                currentUrl: String,
                credentials: LoginCredentials,
            ) {
                // Fire mode never offers to save or update logins — its session leaves no trace.
                if (browserMode == BrowserMode.FIRE) {
                    return
                }

                val username = credentials.username
                val password = credentials.password

                if (username == null && password == null) {
                    logcat(WARN) { "Not saving credentials with null username and password" }
                    return
                }

                val matchType = existingCredentialMatchDetector.determine(currentUrl, username, password)
                logcat(VERBOSE) { "MatchType is ${matchType.javaClass.simpleName}" }

                // we need this delay to ensure web navigation / form submission events aren't blocked
                delay(NAVIGATION_DELAY)

                withContext(dispatchers.main()) {
                    when (matchType) {
                        ExactMatch -> logcat(WARN) { "Credentials already exist for $currentUrl" }
                        UsernameMatchMissingPassword, UsernameMatchDifferentPassword -> showAutofillDialogUpdatePassword(currentUrl, credentials)
                        UsernameMissing -> showAutofillDialogUpdateUsername(currentUrl, credentials)
                        NoMatch -> showAutofillDialogSaveCredentials(currentUrl, credentials)
                        UrlOnlyMatch -> showAutofillDialogSaveCredentials(currentUrl, credentials)
                    }
                }
            }

            private fun showUserAutoGeneratedPasswordDialog(
                originalUrl: String,
                username: String?,
                generatedPassword: String,
            ) {
                val url = webView?.url ?: return
                if (url != originalUrl) {
                    logcat(WARN) { "WebView url has changed since autofill request; bailing" }
                    return
                }
                val dialog = credentialAutofillDialogFactory.autofillGeneratePasswordDialog(url, username, generatedPassword, tabId)
                showDialogHidingPrevious(dialog, UseGeneratedPasswordDialog.TAG, originalUrl)
            }

            private fun showAutofillDialogChooseCredentials(
                originalUrl: String,
                credentials: List<LoginCredentials>,
                triggerType: LoginTriggerType,
            ) {
                val url = webView?.url ?: return
                if (url != originalUrl) {
                    logcat(WARN) { "WebView url has changed since autofill request; bailing" }
                    return
                }
                val dialog = credentialAutofillDialogFactory.autofillSelectCredentialsDialog(url, credentials, triggerType, tabId)
                showDialogHidingPrevious(dialog, CredentialAutofillPickerDialog.TAG, originalUrl)
            }
        }

    private val ctaViewStateObserver =
        Observer<CtaViewState> {
            it?.let { renderer.renderCtaViewState(it) }
        }

    private var alertDialog: DaxAlertDialog? = null

    private var appLinksSnackBar: Snackbar? = null

    private var loginDetectionDialog: DaxAlertDialog? = null

    private var automaticFireproofDialog: DaxAlertDialog? = null

    private var webShareRequest =
        registerForActivityResult(WebShareChooser()) {
            contentScopeScripts.onResponse(it)
        }

    private var currentWebShareReplyCallback: (suspend (JSONObject) -> Unit)? = null

    private val webViewCompatWebShareLauncher =
        registerForActivityResult(WebViewCompatWebShareChooser()) { result ->
            lifecycleScope.launch {
                currentWebShareReplyCallback?.invoke(result)
                currentWebShareReplyCallback = null
            }
        }

    // Instantiating a private class that contains an implementation detail of BrowserTabFragment but is separated for tidiness
    // see discussion in https://github.com/duckduckgo/Android/pull/4027#discussion_r1433373625
    private val jsOrientationHandler = JsOrientationHandler()

    private var isSwipeUpNewChatEnabled: Boolean = false

    private val swipeUpNewChatListener = object : BottomPullListener {
        override fun canStartPull(): Boolean = isSwipeUpNewChatEnabled &&
            omnibar.viewMode == DuckAI &&
            !voiceActiveOnThisTab &&
            !nativeInputStateProvider.stateForTab(tabId).value.isChatStreaming &&
            // The frontend hides the input for screens that take over the chat.
            binding.rootView.findViewById<View?>(R.id.inputModeRoot)?.isShown != false &&
            webView?.url?.toUri()?.isDuckAiConversation(duckChat) == true

        override fun onPull(distancePx: Int) {
            swipeUpNewChatIndicator.onPull(distancePx)
        }

        override fun onPullReleased(velocityPxPerSec: Float) {
            val releasedOnUrl = webView?.url
            swipeUpNewChatIndicator.onRelease(velocityPxPerSec) {
                if (!isAdded) return@onRelease
                if (webView?.url == releasedOnUrl) {
                    viewModel.openNewDuckChatFromSwipeUp()
                } else {
                    swipeUpNewChatIndicator.reset()
                }
            }
        }

        override fun onPullCancelled() {
            swipeUpNewChatIndicatorIfInflated?.springBack()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logcat { "onCreate called for tabId=$tabId" }

        lastOrientation = resources.configuration.orientation
        removeDaxDialogFromActivity()
        renderer = BrowserTabFragmentRenderer()
        voiceSearchLauncher.registerResultsCallback(this, requireActivity(), BROWSER) {
            when (it) {
                is VoiceSearchLauncher.Event.VoiceRecognitionSuccess -> {
                    when (val result = it.result) {
                        is VoiceSearchLauncher.VoiceRecognitionResult.SearchResult -> {
                            nativeInputManager.hideNativeInput(animate = false, isNavigation = true)
                            omnibar.setText(result.query)
                            userEnteredQuery(result.query)
                        }

                        is VoiceSearchLauncher.VoiceRecognitionResult.DuckAiResult -> {
                            nativeInputManager.handleDuckAiVoiceResult(result.query)
                        }
                    }
                    resumeWebView()
                }

                is VoiceSearchLauncher.Event.SearchCancelled -> resumeWebView()
                is VoiceSearchLauncher.Event.VoiceSearchDisabled -> {
                    omnibar.voiceSearchDisabled(viewModel.url)
                    resumeWebView()
                }
            }
        }
        sitePermissionsDialogLauncher.registerPermissionLauncher(this)
        duckAiToolPermissionPrompts.register(this, tabId)
        externalCameraLauncher.registerForResult(this) {
            when (it) {
                is MediaCaptured -> pendingUploadTask?.onReceiveValue(arrayOf(Uri.fromFile(it.file)))
                is CouldNotCapturePermissionDenied -> {
                    pendingUploadTask?.onReceiveValue(null)
                    activity?.let { activity ->
                        externalCameraLauncher.showPermissionRationaleDialog(activity, it.inputAction)
                    }
                }

                is NoMediaCaptured -> pendingUploadTask?.onReceiveValue(null)
                is ErrorAccessingMediaApp -> {
                    pendingUploadTask?.onReceiveValue(null)
                    Snackbar.make(binding.root, it.messageId, BaseTransientBottomBar.LENGTH_SHORT).show()
                }
            }
            pendingUploadTask = null
        }
        viewModel.handleExternalLaunch(isLaunchedFromExternalApp)

        observeSubscriptionEventDataChannel()
        observeDuckChatJsResponseChannel()
    }

    private fun observeSubscriptionEventDataChannel() {
        viewModel.subscriptionEventDataFlow.onEach { subscriptionEventData ->
            contentScopeScripts.sendSubscriptionEvent(subscriptionEventData)
        }.launchIn(lifecycleScope)
    }

    // On the Fragment's own lifecycleScope (not viewLifecycleOwner's), so a DuckChat reply held open
    // while this fragment is stopped (e.g. EditPromptActivity in front) is still delivered rather than
    // dropped or delayed until the view is recreated.
    private fun observeDuckChatJsResponseChannel() {
        viewModel.duckChatJsResponseFlow.onEach { response ->
            contentScopeScripts.onResponse(response)
        }.launchIn(lifecycleScope)
    }

    private fun resumeWebView() {
        logcat { "Resuming webview: $tabId" }

        if (omnibar.viewMode == ViewMode.DuckAI) {
            val returningFromAttachmentPicker = nativeInputManager.isPickingAttachment()
            logcat { "Duck.ai: resume in Duck.ai mode" }
            appCoroutineScope.launch(dispatchers.main()) {
                delay(100)
                webView?.onResume()
                // The native input restores its own focus after the attachment picker; taking it here would close the keyboard.
                if (!returningFromAttachmentPicker && !nativeInputManager.hasInputFocus()) webView?.requestFocus()
            }
        }

        webView?.let { webView ->
            if (webView.isShown) {
                webView.onResume()
            } else if (swipingTabsFeature.isEnabled) {
                // Sometimes a tab is brought back from the background but the WebView is not shown yet due to
                // ViewPager page change delay; this makes sure the WebView is resumed when it is shown.
                webView.post {
                    if (webView.isShown) {
                        webView.ensureVisible()
                        webView.onResume()
                    }
                }
            } else {
                logcat { "WebView is not shown, not resuming" }
            }
        }
    }

    // This is a hack to make sure the WebView content is always rendered when the fragment is resumed
    private fun DuckDuckGoWebView.ensureVisible() =
        postDelayed(100) {
            if (swipingTabsFeature.isEnabled) {
                wiggle()
            }
        }

    // This is a hack to make sure the WebView content is always rendered when the fragment is resumed
    private fun DuckDuckGoWebView.wiggle() {
        scrollBy(0, 1)
        scrollBy(0, -1)
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        val omnibarType = settingsDataStore.omnibarType
        omnibar = Omnibar(
            omnibarType = omnibarType,
            binding = binding,
        )
        omnibar.viewModeFlow
            .onEach {
                viewModel.onBrowserMenuViewModeChanged(if (tabDisplayedInCustomTabScreen) BrowserViewMode.CustomTab else it.toBrowserViewMode())
                reportTranslationTabState(isTabVisible())
            }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        nativeInputManager.init(omnibar, binding.rootView, viewLifecycleOwner)

        webViewContainer = binding.webViewContainer
        configureObservers()
        viewModel.registerWebViewListener(webViewClient, webChromeClient)
        configureWebView()
        configureSwipeRefresh()
        configureSwipeUpNewChat()
        configureAutoComplete()
        configureNewTab()

        configureNavigationBar()
        configureOmnibar()
        configureTranslationBanner()
        configureBrowserTabKeyboardListener()

        disableViewStateSaving()

        edgeToEdgeHandler.applyNavigationBarInsetsAsMargin(binding.rootView)
        val hasBottomBar = !tabDisplayedInCustomTabScreen &&
            (omnibar.omnibarType == OmnibarType.SPLIT || omnibar.omnibarType == OmnibarType.SINGLE_BOTTOM)
        if (hasBottomBar) {
            edgeToEdgeHandler.applyNavigationBarScrim(
                binding.rootView,
                requireContext().getColorFromAttr(com.duckduckgo.mobile.android.R.attr.preferredNavigationBarColor),
                coverGestureNav = true,
            )
        }

        if (savedInstanceState == null) {
            viewModel.setIsCustomTab(tabDisplayedInCustomTabScreen, customTabClientPackage, customTabReferrerPackage)
            viewModel.setLaunchingAppPackage(launchingAppPackage)
            messageFromPreviousTab?.let {
                processMessage(it)
            }
            viewModel.onViewReady()
        } else {
            viewModel.onViewRecreated()
        }

        childFragmentManager.findFragmentByTag(ADD_SAVED_SITE_FRAGMENT_TAG)?.let { dialog ->
            (dialog as EditSavedSiteDialogFragment).listener = viewModel
            dialog.deleteBookmarkListener = viewModel
        }

        if (swipingTabsFeature.isEnabled) {
            disableSwipingOutsideTheOmnibar()
        }

        launchDownloadMessagesJob()
    }

    private fun configureTranslationBanner() {
        val container = if (omnibar.omnibarType == OmnibarType.SINGLE_BOTTOM) binding.translationBannerBottom else binding.translationBannerTop
        container.removeAllViews()
        container.addView(pageTranslation.getBannerView(requireContext()))

        val updateVisibility = {
            container.isVisible = !omnibar.omnibarTextInput.isFocused && !nativeInputManager.isNativeInputShown()
        }
        omnibar.omnibarTextInput.setOnFocusChangeListener { _, _ -> container.post(updateVisibility) }
        // The native input is added to and removed from rootView without moving the omnibar focus.
        binding.rootView.setOnHierarchyChangeListener(
            object : ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: View?, child: View?) {
                    container.post(updateVisibility)
                }

                override fun onChildViewRemoved(parent: View?, child: View?) {
                    container.post(updateVisibility)
                }
            },
        )
    }

    private fun disableViewStateSaving() {
        viewLifecycleOwner.lifecycleScope.launch {
            val reduceBundleSize = withContext(dispatchers.io()) {
                androidBrowserConfigFeature.reduceBrowserTabBundleSize().isEnabled()
            }
            if (reduceBundleSize) {
                // Disable view state saving to prevent BrowserActivity's bundle size from increasing too much
                binding.swipeRefreshContainer.isSaveEnabled = false

                navigationBar.disableViewStateSaving()

                newBrowserTab.newTabContainerScrollView.isSaveEnabled = false

                daxDialogIntroBubble.brandDesignTitle.isSaveEnabled = false
                daxDialogIntroBubble.brandDesignHiddenTitle.isSaveEnabled = false
                daxDialogIntroBubble.brandDesignDescription.isSaveEnabled = false
                daxDialogIntroBubble.brandDesignDismissButton.isSaveEnabled = false
                daxDialogIntroBubble.optionsContent.brandDesignOption1.isSaveEnabled = false
                daxDialogIntroBubble.optionsContent.brandDesignOption2.isSaveEnabled = false
                daxDialogIntroBubble.optionsContent.brandDesignOption3.isSaveEnabled = false
                daxDialogIntroBubble.optionsContent.brandDesignOption4.isSaveEnabled = false
                daxDialogIntroBubble.primaryCta.isSaveEnabled = false

                daxDialogIntroBubble.brandDesignHeaderImage.isSaveEnabled = false

                binding.autoCompleteSuggestionsList.isSaveEnabled = false
                binding.daxDialogOnboardingCtaContent.isSaveEnabled = false

                errorView.errorLayout.isSaveEnabled = false
                errorView.yetiIcon.isSaveEnabled = false
                errorView.errorTitle.isSaveEnabled = false
                errorView.errorMessage.isSaveEnabled = false
                errorView.redirectSuggestionMessage.isSaveEnabled = false

                omnibar.disableViewStateSaving()
                viewStateSavingDisabled = true
                sslErrorViewIfInflated?.disableViewStateSaving()
                maliciousWarningViewIfInflated?.disableViewStateSaving()

                binding.includeBrokenSitePromptDialog.titleText.isSaveEnabled = false
                binding.includeBrokenSitePromptDialog.bodyText.isSaveEnabled = false
                binding.includeBrokenSitePromptDialog.reportButton.isSaveEnabled = false
                binding.includeBrokenSitePromptDialog.dismissButton.isSaveEnabled = false
            }
        }
    }

    private fun updateOrDeleteWebViewPreview() {
        val url = viewModel.url
        logcat { "Updating or deleting WebView preview for $url" }
        if (url == null) {
            bitmapGeneratorJob?.cancel()
            tabSwitcherPreviewSaveJob?.cancel()
            viewModel.deleteTabPreview(tabId)
        } else {
            generateWebViewPreviewImage()
        }
    }

    private fun canUpdateTabPreviewOnExit(): Boolean =
        isVisible && !isTabSwitcherOpen && viewModel.browserViewState.value?.maliciousSiteBlocked != true

    @SuppressLint("ClickableViewAccessibility")
    private fun disableSwipingOutsideTheOmnibar() {
        newBrowserTab.newTabLayout.setOnTouchListener { v, _ ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            true
        }
        binding.autoCompleteSuggestionsList.setOnTouchListener { v, _ ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            false
        }
        binding.includeErrorView.root.setOnTouchListener { v, _ ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            false
        }
    }

    private fun configureOmnibar() {
        configureFindInPage()
        configureOmnibarTextInput()
        configureItemPressedListener()
        configureCustomTab()
        configureNativeInputLauncher()
        configureLogoClickListener()
    }

    private fun configureLogoClickListener() {
        omnibar.configureLogoClickListener(
            object : LogoClickListener {
                override fun onClick(url: String) {
                    viewModel.onDynamicLogoClicked(url)
                }
            },
        )
    }

    private fun configureNativeInputLauncher() {
        omnibar.configureNativeInputLaunchListener { query ->
            removeDuckChatContextualSheet()
            showNativeInput(query)
        }
    }

    private fun showNativeInput(
        query: String = "",
        launch: DuckChatLaunch = DuckChatLaunch.Open(),
        textSelection: String? = null,
        files: List<Uri> = emptyList(),
    ) {
        viewModel.onSearchInputOpened(prefill = query.ifEmpty { omnibar.getText() })
        nativeInputManager.showNativeInput(
            tabId = tabId,
            layoutInflater = layoutInflater,
            lifecycleOwner = viewLifecycleOwner,
            tabs = viewModel.tabs,
            currentTabUrl = viewModel.siteLiveData.asFlow().map { it?.url },
            query = query,
            onSearchResultsPage = viewModel.isOnSearchResultsPage(),
            initialInputMode = viewModel.consumeInitialInputMode(),
            launch = launch,
            textSelection = textSelection,
            files = files,
            callbacks = NativeInputCallbacks(
                onSearchTextChanged = { text -> onUserEnteredText(text) },
                onClearAutocomplete = {
                    if (binding.autoCompleteSuggestionsList.isVisible) {
                        viewModel.autoCompleteSuggestionsGone()
                    }
                    val fireTabsAvailable = fireModeAvailability.isAvailable()
                    viewModel.triggerAutocomplete("", hasFocus = fireTabsAvailable, hasQueryChanged = true)
                    binding.autoCompleteSuggestionsList.gone()
                    // With Fire tabs off, keep the pre-Fire-tabs behaviour of hiding the focused view on clear.
                    if (!fireTabsAvailable) {
                        binding.focusedView.gone()
                    }
                },
                onSearchSubmitted = { query -> onUserSubmittedText(query) },
                onDuckAiChatSubmitted = { query, modelId, reasoningEffort, selectedTool, imagesJson, filesJson, selectionsJson, pastedJson ->
                    viewModel.onDuckAiChatPromptSubmitted()
                    contentScopeScripts.sendSubscriptionEvent(
                        SubscriptionEventData(
                            featureName = "aiChat",
                            subscriptionName = "submitAIChatNativePrompt",
                            params = JSONObject().apply {
                                put("platform", "android")
                                put("tool", "query")
                                put(
                                    "query",
                                    JSONObject().apply {
                                        put("prompt", query)
                                        put("autoSubmit", true)
                                        if (modelId != null) {
                                            put("modelId", modelId)
                                        }
                                        if (reasoningEffort != null) {
                                            put("reasoningEffort", reasoningEffort)
                                        }
                                        if (selectedTool != null) {
                                            put("toolChoice", JSONArray().apply { put(selectedTool) })
                                        }
                                        if (imagesJson != null) {
                                            put("images", imagesJson)
                                        }
                                        if (filesJson != null) {
                                            put("files", filesJson)
                                        }
                                        if (pastedJson != null) {
                                            put("textPasted", pastedJson)
                                        }
                                    },
                                )
                                if (selectionsJson != null) {
                                    put("selections", selectionsJson)
                                }
                                termsConsent.carry(this, browserMode)
                            },
                        ),
                    )
                },
                onChatSuggestionSelected = { chatUrl -> viewModel.openDuckAiChatById(chatUrl) },
                duckAiEntryPointResolver = viewModel::resolveDuckAiEntryPoint,
                onDuckAiQuerySubmitted = { query, entryPoint, voice ->
                    viewModel.openDuckAiQuery(query, autoPrompt = true, entryPoint = entryPoint, voice = voice)
                },
                onChatUrlSuggestionClicked = { suggestion -> viewModel.userSelectedAutocomplete(suggestion, firePixel = false) },
                onChatHistoryShortcutClicked = {
                    pixel.fire(DuckChatPixelName.DUCK_CHAT_SETTINGS_SIDEBAR_TAPPED)
                    viewModel.openDuckChatHistory(DuckChatHistorySource.ADDRESS_BAR)
                },
                onChatSuggestionDelete = { chatUrl -> showChatSuggestionFireDialog(chatUrl) },
                onStopTapped = {
                    contentScopeScripts.sendSubscriptionEvent(
                        SubscriptionEventData(
                            featureName = "aiChat",
                            subscriptionName = "submitPromptInterruption",
                            params = JSONObject("{}"),
                        ),
                    )
                },
                onInputFocusChanged = { focused ->
                    // The widget also runs on regular pages; only Duck.ai should receive the event.
                    if (omnibar.viewMode == ViewMode.DuckAI) {
                        contentScopeScripts.sendSubscriptionEvent(
                            SubscriptionEventData(
                                featureName = "aiChat",
                                subscriptionName = "submitNativeInputFocused",
                                params = JSONObject().put("focused", focused),
                            ),
                        )
                    }
                },
                onChangeModelSubmitted = { modelId ->
                    contentScopeScripts.sendSubscriptionEvent(
                        SubscriptionEventData(
                            featureName = "aiChat",
                            subscriptionName = "submitChangeModelAction",
                            params = JSONObject().apply {
                                put("platform", "android")
                                put("modelId", modelId)
                            },
                        ),
                    )
                },
                onStartUsingWeeklyLimit = {
                    contentScopeScripts.sendSubscriptionEvent(
                        SubscriptionEventData(
                            featureName = "aiChat",
                            subscriptionName = "submitStartUsingWeeklyLimitAction",
                            params = JSONObject().apply { put("platform", "android") },
                        ),
                    )
                },
                onDefaultModelSettingsRequested = { viewModel.onDefaultModelSettingsRequested() },
                onCustomizeResponsesClicked = { viewModel.onCustomizeResponsesClicked() },
                onFireButtonPressed = { onFireButtonPressed() },
                onTabSwitcherPressed = { onTabsButtonPressed() },
                onBrowserMenuPressed = { onBrowserMenuButtonPressed() },
                onVoiceSearchPressed = { isChatTab ->
                    val mode = if (isChatTab) VoiceSearchMode.DUCK_AI else VoiceSearchMode.SEARCH
                    webView?.onPause()
                    hideKeyboard()
                    voiceSearchLauncher.launch(requireActivity(), mode)
                },
                onCameraCaptureRequested = { callback ->
                    launchCameraCapture(callback)
                },
                onFilePickerRequested = { callback, mimeTypes ->
                    launchFilePicker(callback, mimeTypes)
                },
                restoreOmnibarAutocomplete = { forQuery -> restoreOmnibarAutocomplete(forQuery) },
            ),
        )
    }

    private fun configureNavigationBar() {
        val observer =
            object : BrowserNavigationBarObserver {
                override fun onFireButtonClicked() {
                    onFireButtonPressed()
                }

                override fun onTabsButtonClicked() {
                    onTabsButtonPressed()
                }

                override fun onTabsButtonLongClicked() {
                    onTabsButtonLongPressed()
                }

                override fun onMenuButtonClicked() {
                    onBrowserMenuButtonPressed()
                }

                override fun onNewTabButtonClicked() {
                    viewModel.onNavigationBarNewTabButtonClicked()
                }

                override fun onAutofillButtonClicked() {
                    viewModel.onNavigationBarAutofillButtonClicked()
                }

                override fun onBookmarksButtonClicked() {
                    viewModel.onNavigationBarBookmarksButtonClicked()
                }
            }

        browserNavigationBarIntegration = BrowserNavigationBarViewIntegration(
            lifecycleScope = lifecycleScope,
            browserTabFragmentBinding = binding,
            isEnabled = omnibarRepository.omnibarType == OmnibarType.SPLIT,
            omnibar = omnibar,
            browserNavigationBarObserver = observer,
        )
    }

    private fun onTabsButtonPressed() {
        val isFocusedNtp = isFocusedNtp()
        launch { viewModel.userLaunchingTabSwitcher(omnibar.viewMode, isFocusedNtp) }
    }

    private fun isFocusedNtp(): Boolean = omnibar.viewMode == ViewMode.NewTab && nativeInputManager.hasInputFocus()

    private fun onTabsButtonLongPressed(): Boolean {
        return viewModel.onNewTabMenuItemClicked(longPress = true)
    }

    private fun onUserSubmittedText(text: String) {
        pixel.fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_LEGACY_OMNIBAR_QUERY_SUBMITTED)
        pixel.fire(DuckChatPixelName.DUCK_CHAT_EXPERIMENTAL_LEGACY_OMNIBAR_QUERY_SUBMITTED_DAILY, type = Daily())
        userEnteredQuery(text)
    }

    private fun onUserEnteredText(
        text: String,
        hasFocus: Boolean = true,
    ) {
        viewModel.triggerAutocomplete(text, hasFocus, true)
    }

    private fun restoreOmnibarAutocomplete(forQuery: String): Boolean {
        val cached = viewModel.restoreOmnibarAutocomplete(forQuery) ?: return false
        autoCompleteSuggestionsAdapter.updateData(cached.query, cached.suggestions)
        return true
    }

    private fun onOmnibarCustomTabClosed() {
        requireActivity().finish()
    }

    private fun showChatSuggestionFireDialog(chatUrl: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            parentFragmentManager.findFragmentByTag(CHAT_DELETE_DIALOG_TAG)?.let { existing ->
                parentFragmentManager.commitNow(allowStateLoss = true) { remove(existing) }
            }

            val dialog = fireDialogProvider.createFireDialog(FireDialogOrigin.ChatAutocomplete(chatUrl))
            dialog.show(parentFragmentManager, CHAT_DELETE_DIALOG_TAG)
        }
    }

    private fun onOmnibarCustomTabPrivacyDashboardPressed() {
        val params = PrivacyDashboardPrimaryScreen(tabId)
        val intent = globalActivityStarter.startIntent(requireContext(), params)
        contentScopeScripts.sendSubscriptionEvent(createBreakageReportingEventData())
        intent?.let { activityResultPrivacyDashboard.launch(intent) }
        pixel.fire(CustomTabPixelNames.CUSTOM_TABS_PRIVACY_DASHBOARD_OPENED)
    }

    private fun onFireButtonPressed() {
        val cta = viewModel.ctaViewState.value?.cta
        val isDuckAiOnboarding = cta is DaxDuckAiFireButtonContextualCta
        browserActivity?.launchFire(launchedFromFocusedNtp = isFocusedNtp(), isDuckAiOnboarding = isDuckAiOnboarding)
        viewModel.onFireMenuSelected(omnibar.viewMode)
    }

    private fun onBrowserMenuButtonPressed() {
        contentScopeScripts.sendSubscriptionEvent(createBreakageReportingEventData())
        viewModel.onBrowserMenuClicked(isCustomTab = isActiveCustomTab())

        lifecycleScope.launch {
            webViewCompatTestHelper.onBrowserMenuButtonPressed(webView)
        }
    }

    private fun onPageStarted() {
        uiLockChanged(false)
        lifecycleScope.launch {
            webViewCompatTestHelper.onPageStarted(webView)
        }
    }

    private fun onOmnibarPrivacyShieldButtonPressed() {
        contentScopeScripts.sendSubscriptionEvent(createBreakageReportingEventData())
        viewModel.onPrivacyShieldSelected()
        launchPrivacyDashboard(toggle = false)
    }

    private fun onOmnibarVoiceSearchPressed() {
        webView?.onPause()
        hideKeyboard()
        voiceSearchLauncher.launch(requireActivity())
    }

    private fun configureCustomTab() {
        if (tabDisplayedInCustomTabScreen) {
            omnibar.configureCustomTab(
                customTabToolbarColor,
            )

            // Update status bar icon colors based on toolbar color luminance
            updateStatusBarIconColors(customTabToolbarColor)

            browserNavigationBarIntegration.configureCustomTab()
        }
    }

    @Suppress("DEPRECATION")
    private fun updateStatusBarIconColors(backgroundColor: Int) {
        val window = requireActivity().window
        val decorView = window.decorView

        // Calculate luminance to determine if background is light or dark
        val luminance = androidx.core.graphics.ColorUtils.calculateLuminance(backgroundColor)
        val isLightBackground = luminance > 0.5

        if (Build.VERSION.SDK_INT >= 30) {
            // Use WindowInsetsController for Android R and above
            window.insetsController?.let { controller ->
                controller.setSystemBarsAppearance(
                    if (isLightBackground) {
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    } else {
                        0
                    },
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                )
            }
        } else {
            // Use systemUiVisibility for Android M to Q
            var flags = decorView.systemUiVisibility
            flags = if (isLightBackground) {
                flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else {
                flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            }
            decorView.systemUiVisibility = flags
        }
    }

    private fun recreateBrowserMenu() {
        dismissBrowserMenu()
        createBrowserMenu()
    }

    private fun createBrowserMenu() {
        createBottomSheetMenu()
    }

    private fun renderBrowserMenu(
        viewState: BrowserViewState,
        omnibarViewMode: Omnibar.ViewMode = omnibar.viewMode,
    ) {
        val menu = bottomSheetMenu ?: return
        val currentSite = viewModel.siteLiveData.value
        val omnibarState = viewModel.omnibarViewState.value
        val serpLogoUrl = (omnibarState?.serpLogo as? SerpLogo.EasterEgg)?.logoUrl
        val browseMenuState = browserMenuViewStateFactory.create(
            omnibarViewMode = omnibarViewMode,
            viewState = viewState,
            customTabsMode = tabDisplayedInCustomTabScreen,
            title = currentSite?.title,
            siteUrl = currentSite?.url,
            shortUrl = currentSite?.url?.let { addressDisplayFormatter.getShortUrl(it) },
            tabId = tabId,
            omnibarText = omnibarState?.omnibarText,
            serpLogoUrl = serpLogoUrl,
        )
        logcat { "BrowserMenu: viewMode ${omnibar.viewMode} render browseMenuState $browseMenuState" }
        menu.render(viewState = browseMenuState)
    }

    private fun launchBrowserMenu(addExtraDelay: Boolean = false) {
        recreateBrowserMenu()
        viewModel.browserViewState.value?.let { viewState ->
            renderBrowserMenu(viewState = viewState, omnibarViewMode = omnibar.viewMode)
        }
        launchBottomSheetMenu(addExtraDelay)
    }

    private fun createBottomSheetMenu() {
        bottomSheetMenu = BrowserMenuBottomSheet(
            context = requireContext(),
            faviconManager = faviconManager,
            onDismissListener = {
                pixel.fire(AppPixelName.BROWSING_MENU_DISMISSED)
            },
            onMenuItemClickListener = {
                pixel.fire(AppPixelName.BROWSING_MENU_USED_DAILY, type = Daily())
                pixel.fire(AppPixelName.BROWSING_MENU_USED_UNIQUE, type = Unique())
                pixel.fire(AppPixelName.BROWSING_MENU_USED, type = Count)
            },
            topInContextSections = topInContextSections.getPlugins(),
            currentUrl = viewModel.url?.toUri(),
        )

        when (browserMode) {
            BrowserMode.FIRE -> {
                bottomSheetMenu?.newTabMenuItem?.label(getString(string.fireTabsNewTabButton))
            }

            BrowserMode.REGULAR -> {
                bottomSheetMenu?.newTabMenuItem?.label(getString(string.newTabMenuItem))
            }
        }

        bottomSheetMenu?.apply {
            onMenuItemClicked(backMenuItem) {
                onBackArrowClicked()
            }
            onMenuItemLongClicked(backMenuItem) {
                onBackArrowLongClicked()
            }
            onMenuItemClicked(forwardMenuItem) {
                onForwardArrowClicked()
            }
            onMenuItemClicked(refreshMenuItem) {
                onRefreshClicked()
            }
            onMenuItemClicked(refreshActionMenuItem) {
                onRefreshClicked()
            }
            onMenuItemClicked(newTabMenuItem) {
                viewModel.onNewTabMenuItemClicked()
            }
            onMenuItemClicked(bookmarksMenuItem) {
                viewModel.onBookmarksMenuItemClicked()
            }
            onMenuItemClicked(fireproofWebsiteMenuItem) {
                viewModel.onFireproofWebsiteMenuClicked()
            }
            onMenuItemClicked(addBookmarksMenuItem) {
                viewModel.onBookmarkMenuClicked()
            }
            onMenuItemClicked(findInPageMenuItem) {
                pixel.fire(AppPixelName.MENU_ACTION_FIND_IN_PAGE_PRESSED)
                viewModel.onFindInPageSelected()
            }
            onMenuItemClicked(privacyProtectionMenuItem) {
                viewModel.onPrivacyProtectionMenuClicked(clickedFromCustomTab = isActiveCustomTab())
            }
            onMenuItemClicked(brokenSiteMenuItem) {
                pixel.fire(AppPixelName.MENU_ACTION_REPORT_BROKEN_SITE_PRESSED)
                viewModel.onBrokenSiteSelected()
            }
            onMenuItemClicked(downloadsMenuItem) {
                pixel.fire(AppPixelName.MENU_ACTION_DOWNLOADS_PRESSED)
                browserActivity?.launchDownloads()
            }
            onMenuItemClicked(settingsMenuItem) {
                pixel.fire(AppPixelName.MENU_ACTION_SETTINGS_PRESSED)
                pixel.fire(AppPixelName.SHEET_MENU_SETTINGS)
                browserActivity?.launchSettings()
            }
            onMenuItemClicked(changeBrowserModeMenuItem) {
                viewModel.onChangeBrowserModeClicked()
            }
            onMenuItemClicked(defaultBrowserMenuItem) {
                viewModel.onSetDefaultBrowserSelected()
            }
            onMenuItemClicked(sharePageMenuItem) {
                pixel.fire(AppPixelName.MENU_ACTION_SHARE_PRESSED)
                viewModel.onShareSelected()
            }
            onMenuItemClicked(downloadPdfMenuItem) {
                pixel.fire(PdfPixelName.PDF_DOWNLOAD_MENU_ITEM_PRESSED)
                viewModel.onDownloadPdfMenuItemClicked()
            }
            onMenuItemClicked(addToHomeMenuItem) {
                pixel.fire(AppPixelName.MENU_ACTION_ADD_TO_HOME_PRESSED)
                viewModel.onPinPageToHomeSelected()
            }
            onMenuItemClicked(createAliasMenuItem) {
                pixel.fire(AppPixelName.SHEET_MENU_NEW_DUCK_ADDRESS)
                viewModel.consumeAliasAndCopyToClipboard()
            }
            onMenuItemClicked(openInAppMenuItem) {
                pixel.fire(AppPixelName.MENU_ACTION_APP_LINKS_OPEN_PRESSED)
                viewModel.openAppLink()
            }
            onMenuItemClicked(printPageMenuItem) {
                viewModel.onPrintSelected()
            }
            onMenuItemClicked(autofillMenuItem) {
                pixel.fire(AppPixelName.MENU_ACTION_AUTOFILL_PRESSED)
                pixel.fire(AppPixelName.SHEET_MENU_PASSWORDS)
                viewModel.onAutofillMenuSelected()
            }
            onMenuItemClicked(openInDdgBrowserMenuItem) {
                viewModel.url?.let {
                    launchCustomTabUrlInDdg(it)
                    pixel.fire(CustomTabPixelNames.CUSTOM_TABS_OPEN_IN_DDG)
                }
            }
            onMenuItemClicked(vpnMenuItem) {
                pixel.fire(AppPixelName.SHEET_MENU_VPN)
                viewModel.onVpnMenuClicked(omnibar.viewMode)
            }
            onMenuItemClicked(newDuckChatMenuItem) {
                pixel.fire(AppPixelName.SHEET_MENU_AICHAT)
                activity?.currentFocus?.let {
                    it.hideKeyboard()
                    it.clearFocus()
                }
                viewModel.openNewDuckChat(omnibar.viewMode)
            }
            onMenuItemClicked(duckAiNewChatMenuItem) {
                pixel.fire(AppPixelName.SHEET_MENU_AICHAT)
                viewModel.openNewDuckChat(omnibar.viewMode)
            }
            onMenuItemClicked(duckAiNewVoiceChatMenuItem) {
                pixel.fire(DuckChatPixelName.DUCK_CHAT_VOICE_ENTRY_TAPPED_COUNT)
                pixel.fire(DuckChatPixelName.DUCK_CHAT_VOICE_ENTRY_TAPPED_DAILY, type = Daily())
                viewModel.openNewVoiceChat(omnibar.viewMode)
            }
            onMenuItemClicked(duckChatHistoryMenuItem) {
                pixel.fire(DuckChatPixelName.DUCK_CHAT_SETTINGS_SIDEBAR_TAPPED)
                viewModel.openDuckChatHistory(DuckChatHistorySource.BROWSER_MENU)
            }
            onMenuItemClicked(duckChatSettingsMenuItem) {
                viewModel.openDuckChatSettings(omnibar.viewMode)
            }
            onMenuItemClicked(fireMenuItem) {
                onFireButtonPressed()
            }
            onMenuItemClicked(internalFeedbackMenuItem) {
                launch {
                    internalFeedbackScreenshotCapturer.capture(requireActivity().window)
                    viewModel.onInternalFeedbackSelected()
                }
            }
        }
        if (!tabDisplayedInCustomTabScreen) {
            bottomSheetMenu?.placeDuckAiSection(atTop = omnibar.viewMode == DuckAI)
        }
    }

    private fun onForwardArrowClicked() {
        pixel.fire(AppPixelName.MENU_ACTION_NAVIGATE_FORWARD_PRESSED)
        nativeInputManager.hideNativeInput(animate = false, isNavigation = true)
        viewModel.onUserPressedForward()
    }

    private fun onBackArrowLongClicked() {
        viewModel.onUserLongPressedBack()
    }

    private fun onBackArrowClicked() {
        pixel.fire(AppPixelName.MENU_ACTION_NAVIGATE_BACK_PRESSED)
        activity?.onBackPressed()
    }

    private fun onRefreshClicked() {
        viewModel.onRefreshRequested(triggeredByUser = true)
        if (isActiveCustomTab()) {
            viewModel.fireCustomTabRefreshPixel()
        } else {
            viewModel.handleMenuRefreshAction()
        }
    }

    private fun launchCustomTabUrlInDdg(url: String) {
        val intent =
            Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(url)
                setPackage(requireContext().packageName)
            }

        if (requireActivity().packageManager.resolveActivity(intent, 0) != null) {
            startActivity(intent)
            (activity as? CustomTabActivity)?.finishIfOutsideBrowserTask()
        } else {
            showToast(R.string.unableToOpenLink)
        }
    }

    private fun launchBottomSheetMenu(addExtraDelay: Boolean) {
        val isFocusedNtp = isFocusedNtp()
        val delay = if (addExtraDelay) BOTTOM_SHEET_MENU_DELAY * 2 else BOTTOM_SHEET_MENU_DELAY
        // small delay added to let keyboard disappear and avoid jarring transition
        binding.rootView.postDelayed(delay) {
            if (isAdded) {
                bottomSheetMenu?.show()
                if (bottomSheetMenu?.isShowing != true) {
                    return@postDelayed
                }
                viewModel.onBrowserMenuLaunched(omnibar.viewMode)
                val viewState = viewModel.browserViewState.value
                if (viewState != null) {
                    val shouldShowVpnMenuItem = !viewState.browserShowing && !isActiveCustomTab()
                    if (viewState.vpnMenuState == VpnMenuState.NotSubscribed && shouldShowVpnMenuItem) {
                        vpnMenuStore.incrementVpnMenuShownCount()
                    }
                }
                if (isActiveCustomTab()) {
                    pixel.fire(AppPixelName.BROWSING_MENU_DISPLAYED_CUSTOMTABS)
                } else if (omnibar.viewMode == ViewMode.DuckAI) {
                    pixel.fire(AppPixelName.BROWSING_MENU_DISPLAYED_AICHAT)
                } else if (omnibar.viewMode == ViewMode.NewTab) {
                    pixel.fire(AppPixelName.BROWSING_MENU_DISPLAYED_NTP)
                } else if (viewState != null && (viewState.sslError != NONE || viewState.browserError != OMITTED)) {
                    pixel.fire(AppPixelName.BROWSING_MENU_DISPLAYED_ERROR)
                } else {
                    pixel.fire(AppPixelName.BROWSING_MENU_DISPLAYED)
                }
                fireMenuOpenedPixels(isFocusedNtp, viewState)
            }
        }
    }

    private fun fireMenuOpenedPixels(
        isFocusedNtp: Boolean,
        viewState: BrowserViewState?,
    ) {
        if (isActiveCustomTab()) {
            pixel.fire(CustomTabPixelNames.CUSTOM_TABS_MENU_OPENED)
        } else if (omnibar.viewMode == ViewMode.DuckAI) {
            pixel.fire(DuckChatPixelName.DUCK_CHAT_SETTINGS_MENU_OPEN.pixelName)
        } else {
            val vpnStatus = viewState?.vpnMenuState?.pixelParam.toString()
            val params = mapOf(
                PixelParameter.FROM_FOCUSED_NTP to isFocusedNtp.toString(),
                PixelParameter.STATUS to vpnStatus,
                PixelParameter.BROWSER_MODE to browserMode.name.lowercase(),
            )
            pixel.fire(AppPixelName.MENU_ACTION_POPUP_OPENED.pixelName, params)
            pixel.fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_MENU_OPENED.pixelName)
            pixel.fire(AppPixelName.PRODUCT_TELEMETRY_SURFACE_MENU_OPENED_DAILY.pixelName, type = Daily())
        }
    }

    private fun getDaxDialogFromActivity(): Fragment? = activity?.supportFragmentManager?.findFragmentByTag(DAX_DIALOG_DIALOG_TAG)

    private fun removeDaxDialogFromActivity() {
        val fragment = getDaxDialogFromActivity()
        fragment?.let {
            activity?.supportFragmentManager?.transaction { remove(it) }
        }
    }

    private fun processMessage(message: Message) {
        val transport = message.obj as WebView.WebViewTransport
        transport.webView = webView

        viewModel.onMessageReceived()
        message.sendToTarget()

        viewLifecycleOwner.lifecycleScope.launch {
            delay(CHECK_IF_ABOUT_BLANK_DELAY)
            if (isAdded && view != null) {
                viewModel.handleNewTabIfEmptyUrl()
            }
        }

        viewModel.onMessageProcessed()
    }

    private fun launchTabSwitcher() {
        val activity = activity ?: return
        if (tabSwitcherLaunchJob != null) return
        // Dismissed once the switcher covers this tab, so the input doesn't collapse on screen just before it opens.
        hideNativeInputForTabSwitcher = true
        val intent = TabSwitcherActivity.intent(activity)
        val webView = webView
        if (webView == null || !canZoomIntoTabSwitcher(webView)) {
            tabSwitcherActivityResult.launch(intent)
            return
        }
        tabSwitcherLaunchJob = launch {
            val capture = switcherOpenCapturer.capture(activity.window, webView, tabId, isInputCoveringPage())
            isTabSwitcherOpen = capture?.cardPreview != null
            val options = if (capture != null) ActivityOptionsCompat.makeCustomAnimation(activity, 0, 0) else null
            tabSwitcherActivityResult.launch(intent, options)
            capture?.cardPreview?.let { saveTabPreviewLater(it) }
        }
    }

    private fun canZoomIntoTabSwitcher(webView: DuckDuckGoWebView): Boolean =
        switcherOpenMotion != null &&
            ValueAnimator.areAnimatorsEnabled() &&
            viewModel.url != null &&
            !isPdfVisible() &&
            omnibar.viewMode != ViewMode.DuckAI &&
            viewModel.browserViewState.value?.maliciousSiteBlocked != true &&
            webView.isShown

    private fun isInputCoveringPage(): Boolean = binding.focusedView.isVisible || binding.autoCompleteSuggestionsList.isVisible

    private fun saveTabPreviewLater(preview: Bitmap) {
        val tabId = tabId
        val viewModel = viewModel
        tabSwitcherPreviewSaveJob?.cancel()
        tabSwitcherPreviewSaveJob = appCoroutineScope.launch(dispatchers.main()) {
            delay(TAB_SWITCHER_PREVIEW_SAVE_DELAY)
            try {
                val fileName = previewPersister.save(preview, tabId)
                viewModel.updateTabPreview(tabId, fileName)
            } catch (e: Exception) {
                logcat { "Failed to save tab switcher preview: ${e.asLog()}" }
            }
        }
    }

    /**
     * Dismisses the native input (no-op when it isn't shown) so a browser-input widget doesn't linger behind the switcher
     * and leave the omnibar and widget both visible on return. Skip Duck.ai: there the widget is the persistent chat
     * input, and hideNativeInput would restore the default omnibar and tear it down.
     */
    private fun hideNativeInputLeftForTabSwitcher() {
        if (!hideNativeInputForTabSwitcher) return
        hideNativeInputForTabSwitcher = false
        if (omnibar.viewMode != ViewMode.DuckAI) {
            nativeInputManager.hideNativeInput(animate = false)
        }
    }

    override fun onStart() {
        super.onStart()
        if (fragmentIsVisible()) webViewClient.onTabForegrounded()
    }

    override fun onResume() {
        super.onResume()
        // Normally done in onStop. This covers the edge case where we come back from the tab switcher before onStop had a chance to run.
        hideNativeInputLeftForTabSwitcher()
        isTabSwitcherOpen = false
        launch { switcherOpenMotion = newTabTransitionConfigProvider.switcherOpenMotion() }

        // we need to prevent new tab initialization while clearing data, because it can mess up onboarding state after the process is restarted
        if (swipingTabsFeature.isEnabled && (requireActivity() as? BrowserActivity)?.isDataClearingInProgress == true) {
            return
        }

        if (viewModel.hasOmnibarTypeChanged(omnibar.omnibarType)) {
            viewModel.resetTrackersCount()
            if (swipingTabsFeature.isEnabled && requireActivity() is BrowserActivity) {
                (requireActivity() as BrowserActivity).clearTabsAndRecreate()
            } else {
                requireActivity().recreate()
            }
            return
        }

        omnibar.setExpanded(true)

        updateNativeInputTabVisibility()
        viewModel.onViewResumed()

        // onResume can be called for a hidden/backgrounded fragment, ensure this tab is visible and Duck.ai is not
        if (fragmentIsVisible() && (requireActivity() as? BrowserActivity)?.isDuckChatVisible == false) {
            viewModel.onViewVisible()
        }

        resumeWebView()
        trackTabPreviewFrame()
    }

    override fun onPause() {
        // The window can lose its last rendered frame before onStop.
        if (bitmapGeneratorJob?.isActive != true && canUpdateTabPreviewOnExit() && viewModel.url != null && !isPdfVisible()) {
            generateWebViewPreviewImage()
        }
        // With swiping tabs, a tab is paused when another one shows.
        if (tabSwitcherLaunchJob?.isActive == true) {
            tabSwitcherLaunchJob?.cancel()
            hideNativeInputForTabSwitcher = false
        }
        tabSwitcherLaunchJob = null
        removeContextualSheetIfWaitingForHide()
        if (view != null) swipeUpNewChatIndicatorIfInflated?.reset()
        nativeInputManager.onTabVisibilityChanged(false)
        reportTranslationTabState(false)
        pdfDownloadTooltipPopup?.dismiss()
        pdfDownloadTooltipPopup = null
        dismissDownloadFragment()
        super.onPause()
    }

    override fun onStop() {
        if (canUpdateTabPreviewOnExit() && (viewModel.url == null || isPdfVisible())) {
            updateOrDeleteWebViewPreview()
        }
        isTabSwitcherOpen = false
        hideNativeInputLeftForTabSwitcher()
        viewModel.onViewStopped()
        webViewClient.onTabBackgrounded()
        alertDialog?.dismiss()
        super.onStop()
    }

    override fun onDestroyView() {
        tabPreviewFrame = null
        binding.swipeRefreshContainer.removeCanChildScrollUpCallback()
        binding.autoCompleteSuggestionsList.removeOnScrollListener(autoCompleteKeyboardDismissScrollListener)
        webView?.removeEnableSwipeRefreshCallback()
        webView?.removeBottomPullListener()
        webView?.stopNestedScroll()
        webView?.stopLoading()
        hidePdf()
        contextualSheetLayoutChangeListener?.let { binding.rootView.removeOnLayoutChangeListener(it) }
        contextualSheetLayoutChangeListener = null
        contextualSheetBottomSheetCallback?.let {
            BottomSheetBehavior.from(binding.duckAiContextualFragmentContainer).removeBottomSheetCallback(it)
        }
        contextualSheetBottomSheetCallback = null
        duckChatButtonAnchor = null
        browserNavigationBarIntegration.onDestroyView()
        renderer.removeBrandDesignFitListener()
        super.onDestroyView()
    }

    private fun dismissDownloadFragment() {
        val fragment = fragmentManager?.findFragmentByTag(DOWNLOAD_CONFIRMATION_TAG) as? BottomSheetDialogFragment
        fragment?.dismiss()
    }

    private fun showYouTubeShortcutPrompt() {
        val context = context ?: return
        YouTubeShortcutBottomSheetDialog(context) { viewModel.onYouTubeShortcutAddClicked() }.show()
    }

    private fun addHomeShortcut(
        homeShortcut: Command.AddHomeShortcut,
        context: Context,
    ) {
        shortcutBuilder.requestPinShortcut(context, homeShortcut)
    }

    private fun configureObservers() {
        browserActivity?.newTabTransitionState?.isRunning?.let { transitionRunning ->
            viewLifecycleOwner.lifecycleScope.launch {
                transitionRunning.collect { running ->
                    if (running) {
                        tabPreviewFrame = null
                    } else if (isResumed && !isHidden) {
                        trackTabPreviewFrame()
                    }
                }
            }
        }

        viewModel.autoCompleteViewState.observe(
            viewLifecycleOwner,
            Observer {
                it?.let { renderer.renderAutocomplete(it) }
            },
        )

        viewModel.globalLayoutState.observe(
            viewLifecycleOwner,
            Observer {
                it?.let { renderer.renderGlobalViewState(it) }
            },
        )

        viewModel.browserViewState.observe(
            viewLifecycleOwner,
            Observer {
                it?.let { renderer.renderBrowserViewState(it) }
            },
        )

        viewModel.loadingViewState.observe(
            viewLifecycleOwner,
            Observer {
                it?.let { renderer.renderLoadingIndicator(it) }
            },
        )

        viewModel.omnibarViewState.observe(
            viewLifecycleOwner,
            Observer {
                it?.let {
                    renderer.renderOmnibar(it)
                    viewModel.onOmnibarTextRendered(it.omnibarText)
                }
            },
        )

        viewModel.findInPageViewState.observe(
            viewLifecycleOwner,
            Observer {
                it?.let { renderer.renderFindInPageState(it) }
            },
        )

        viewModel.accessibilityViewState.observe(
            viewLifecycleOwner,
            Observer {
                it?.let { renderer.applyAccessibilitySettings(it) }
            },
        )

        viewModel.ctaViewState.observe(viewLifecycleOwner, ctaViewStateObserver)

        viewModel.command.observe(
            viewLifecycleOwner,
            Observer {
                processCommand(it)
            },
        )

        sharedContextualViewModel.commands
            .onEach { command ->
                when (command) {
                    is DuckChatContextualSharedViewModel.Command.CollectPageContext -> {
                        if (isHidden) return@onEach
                        viewModel.collectPageContext()
                    }

                    is DuckChatContextualSharedViewModel.Command.ShowSheet -> {
                        showDuckChatContextualSheet(command.tabId)
                    }

                    else -> {}
                }
            }.launchIn(viewLifecycleOwner.lifecycleScope)

        viewModel.privacyShieldViewState.observe(
            viewLifecycleOwner,
            Observer {
                it.let { renderer.renderPrivacyShield(it) }
            },
        )

        lifecycleScope.launch {
            viewModel.areFavoritesDisplayed
                .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
                .collectLatest { hasFavorites ->
                    // The native input hides this stroke while it is open, and favorites can load after
                    // that, so honour the hide here instead of drawing a divider over the input's edge.
                    if (!nativeInputManager.isNativeInputShown()) {
                        binding.includeNewBrowserTab.topNtpOutlineStroke.isVisible = hasFavorites
                    }
                    binding.includeNewBrowserTab.bottomNtpOutlineStroke.isVisible = hasFavorites && omnibarRepository.omnibarType != OmnibarType.SPLIT
                }
        }

        addTabsObserver()
    }

    private fun processFileDownloadedCommand(command: DownloadCommand) {
        when (command) {
            is DownloadCommand.ShowDownloadStartedMessage -> downloadStarted(command)
            is DownloadCommand.ShowDownloadFailedMessage -> downloadFailed(command)
            is DownloadCommand.ShowDownloadSuccessMessage -> downloadSucceeded(command)
        }
    }

    @SuppressLint("WrongConstant")
    private fun downloadStarted(command: DownloadCommand.ShowDownloadStartedMessage) {
        view?.makeSnackbarWithNoBottomInset(getString(command.messageId, command.fileName), DOWNLOAD_SNACKBAR_LENGTH)?.show()
    }

    private fun downloadFailed(command: DownloadCommand.ShowDownloadFailedMessage) {
        val downloadFailedSnackbar = view?.makeSnackbarWithNoBottomInset(getString(command.messageId), Snackbar.LENGTH_LONG)
        view?.postDelayed({ downloadFailedSnackbar?.show() }, DOWNLOAD_SNACKBAR_DELAY)
    }

    private fun downloadSucceeded(command: DownloadCommand.ShowDownloadSuccessMessage) {
        val downloadSucceededSnackbar =
            view
                ?.makeSnackbarWithNoBottomInset(
                    getString(command.messageId, command.fileName),
                    Snackbar.LENGTH_LONG,
                )?.apply {
                    this.setAction(R.string.downloadsDownloadFinishedActionName) {
                        activity?.let {
                            val result = downloadsFileActions.openFile(it, File(command.filePath))
                            if (!result) {
                                view
                                    .makeSnackbarWithNoBottomInset(
                                        text = getString(R.string.downloadsCannotOpenFileErrorMessage),
                                        duration = Snackbar.LENGTH_LONG,
                                    ).show()
                            }
                        }
                    }
                }
        view?.postDelayed({ downloadSucceededSnackbar?.show() }, DOWNLOAD_SNACKBAR_DELAY)
    }

    private fun addTabsObserver() {
        viewModel.liveSelectedTab.distinctUntilChanged().observe(
            viewLifecycleOwner,
            Observer {
                it?.let {
                    val wasActive = isActiveTab
                    isActiveTab = it.tabId == tabId
                    updateNativeInputTabVisibility()
                    if (wasActive && !isActiveTab) {
                        logcat { "Tab $tabId is newly inactive" }

                        // want to ensure that we aren't offering to inject credentials from an inactive tab
                        hideDialogWithTag(CredentialAutofillPickerDialog.TAG)
                    }
                }
            },
        )
    }

    private fun isActiveCustomTab(): Boolean = tabId.startsWith(CUSTOM_TAB_NAME_PREFIX) && fragmentIsVisible()

    // The platform keeps only the first call, so later tabs and content changes are no-ops.
    private fun reportFullyDrawnIfSelected() {
        if (isFullyDrawnReported()) return
        if (viewModel.liveSelectedTab.value?.tabId != tabId) return
        try {
            activity?.reportFullyDrawn()
        } catch (e: SecurityException) {
            // Some Android 9 OEM builds broadcast to all users from inside reportFullyDrawn without the
            // required permission and throw back into the app. The report is diagnostic only, so drop it.
            logcat(WARN) { "reportFullyDrawn rejected by the platform: ${e.asLog()}" }
        }
    }

    private fun isFullyDrawnReported(): Boolean = (activity as? ComponentActivity)?.fullyDrawnReporter?.isFullyDrawnReported == true

    private fun fragmentIsVisible(): Boolean {
        // using isHidden rather than isVisible, as isVisible will incorrectly return false when windowToken is not yet initialized.
        // changes on isHidden will be received in onHiddenChanged
        return !isHidden
    }

    private fun showHome() {
        viewModel.onHomeShown()
        dismissAppLinkSnackBar()
        errorSnackbar.dismiss()
        renderer.recreateNewTabPageContent()
        newBrowserTab.newTabLayout.show()
        newBrowserTab.newTabRootLayout.show()
        binding.browserLayout.gone()
        webViewContainer.gone()
        omnibar.setViewMode(ViewMode.NewTab)
        webView?.stopLoading()
        webView?.onPause()
        webView?.hide()
        errorView.errorLayout.gone()
        sslErrorViewIfInflated?.gone()
        maliciousWarningViewIfInflated?.gone()
        hidePdf()

        browserNavigationBarIntegration.configureNewTabViewMode()
    }

    private fun showBrowser() {
        val wasWebViewShown = webView?.isShown == true
        newBrowserTab.newTabLayout.gone()
        newBrowserTab.newTabRootLayout.gone()
        binding.browserLayout.show()
        webViewContainer.show()
        webView?.show()
        webView?.onResume()
        errorView.errorLayout.gone()
        sslErrorViewIfInflated?.gone()
        maliciousWarningViewIfInflated?.gone()
        hidePdf()
        omnibar.setViewMode(ViewMode.Browser(viewModel.url))
        browserNavigationBarIntegration.configureBrowserViewMode()
        if (!wasWebViewShown) trackTabPreviewFrame()
    }

    private fun showPdfDownloadTooltip() {
        val omnibarType = omnibarRepository.omnibarType
        val isBottomAnchored = omnibarType == OmnibarType.SPLIT || omnibarType == OmnibarType.SINGLE_BOTTOM
        val anchor: View = if (omnibarType == OmnibarType.SPLIT) {
            browserNavigationBarIntegration.navigationBarView.popupMenuAnchor
        } else {
            view?.findViewById(R.id.browserMenu) ?: return
        }
        val wavePosition = if (isBottomAnchored) {
            BubbleTooltipDrawable.WavePosition.BOTTOM
        } else {
            BubbleTooltipDrawable.WavePosition.TOP
        }
        pdfDownloadTooltipPopup?.dismiss()
        pdfDownloadTooltipPopup = PdfDownloadTooltipPopup(requireContext(), wavePosition).also { popup ->
            popup.show(anchor)
        }
    }

    private fun showPdf(
        url: String,
        cachedFileUri: Uri,
    ) {
        newBrowserTab.newTabLayout.gone()
        newBrowserTab.newTabRootLayout.gone()
        binding.browserLayout.show()
        webViewContainer.gone()
        webView?.onPause()
        webView?.hide()
        errorView.errorLayout.gone()
        sslErrorViewIfInflated?.gone()
        maliciousWarningViewIfInflated?.gone()

        binding.pdfViewerContainer.show()
        childFragmentManager.beginTransaction()
            .replace(R.id.pdfViewerContainer, pdfViewer.createFragment(cachedFileUri), PDF_VIEWER_FRAGMENT_TAG)
            .commitNowAllowingStateLoss()

        binding.swipeRefreshContainer.isEnabled = false
        omnibar.setViewMode(ViewMode.Pdf(url))
        browserNavigationBarIntegration.configureBrowserViewMode()
    }

    private fun hidePdf() {
        // Most callers (showHome / showBrowser / showError / NewTab navigation) invoke this
        // defensively even when no PDF is showing. Skip the inset re-dispatch and other work
        // unless there's actually a PDF fragment to remove.
        val pdfFragment = childFragmentManager.findFragmentByTag(PDF_VIEWER_FRAGMENT_TAG) ?: return
        childFragmentManager.beginTransaction()
            .remove(pdfFragment)
            .commitAllowingStateLoss()
        binding.pdfViewerContainer.gone()
        binding.swipeRefreshContainer.isEnabled = true
        viewModel.onPdfHidden(
            currentWebViewUrl = webView?.url,
            currentWebViewTitle = webView?.title,
            currentWebViewCertificate = webView?.certificate,
        )
        // The PDF viewer dispatches window insets to handle edge-to-edge, which can
        // leave a bottom padding on the WebView. Re-dispatch so siblings recompute insets.
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun isPdfVisible(): Boolean {
        return childFragmentManager.findFragmentByTag(PDF_VIEWER_FRAGMENT_TAG) != null
    }

    private fun showError(
        errorType: WebViewErrorResponse,
        url: String?,
    ) {
        webViewContainer.gone()
        newBrowserTab.newTabLayout.gone()
        newBrowserTab.newTabRootLayout.gone()
        sslErrorViewIfInflated?.gone()
        maliciousWarningViewIfInflated?.gone()
        renderRedirectSuggestion(viewModel.browserViewState.value?.redirectSuggestion)
        hidePdf()
        omnibar.setViewMode(ViewMode.Error)
        webView?.onPause()
        webView?.hide()
        errorView.errorMessage.text = getString(errorType.errorId, url).html(requireContext())
        if (appTheme.isLightModeEnabled()) {
            errorView.yetiIcon.setImageResource(com.duckduckgo.mobile.android.R.drawable.dax_accident_light)
        } else {
            errorView.yetiIcon.setImageResource(com.duckduckgo.mobile.android.R.drawable.dax_accident_dark)
        }
        errorView.errorLayout.show()

        browserNavigationBarIntegration.configureBrowserViewMode()
    }

    private fun renderRedirectSuggestion(suggestion: RedirectSuggestion?) {
        if (suggestion == null) {
            errorView.redirectSuggestionMessage.gone()
            return
        }
        // Use expandTemplate(), getString() would otherwise strip the annotation altogether
        val message = SpannedString(TextUtils.expandTemplate(getText(R.string.webViewErrorRedirectSuggestionMessage), suggestion.domain))
        with(errorView.redirectSuggestionMessage) {
            addClickableLink("redirect_link", message) {
                viewModel.onRedirectSuggestionClicked(suggestion.url)
            }
            show()
        }
    }

    // Pinch and double-tap zoom distort the Duck.ai chat layout, so zoom is only supported off Duck.ai.
    private fun setWebViewZoomSupported(supported: Boolean) {
        webView?.settings?.setSupportZoom(supported)
    }

    private fun showDuckAI(browserViewState: BrowserViewState) {
        renderBrowserMenu(viewState = browserViewState, omnibarViewMode = ViewMode.DuckAI)
        omnibar.setViewMode(ViewMode.DuckAI)
        browserNavigationBarIntegration.configureDuckAIViewMode()
        val forceImageGeneration = !nativeInputManager.isNativeInputShown() &&
            (browserActivity?.consumeDuckChatForceImageGeneration() ?: false)
        val pendingLaunch = nativeInputLaunch.also { nativeInputLaunch = null }
        val (textSelection, files) = browserActivity?.consumeDuckChatAttachmentsForTab(tabId) ?: (null to emptyList())
        val overrideModelId = if (nativeInputManager.isNativeInputShown()) null else browserActivity?.consumeDuckChatOverrideModelId()
        val attachments = browserActivity?.consumeDuckChatAttachmentsLaunchForTab(tabId)
        showNativeInput(
            launch = when {
                forceImageGeneration -> DuckChatLaunch.ImageGeneration()
                else -> pendingLaunch?.toDuckChatLaunch() ?: attachments ?: DuckChatLaunch.Open(overrideModelId = overrideModelId)
            },
            textSelection = textSelection,
            files = files,
        )
    }

    private fun showMaliciousWarning(
        siteUrl: Uri,
        feed: Feed,
        clientSideHit: Boolean,
        isMainframe: Boolean,
        onMaliciousWarningShown: (errorNavigationState: ErrorNavigationState) -> Unit,
    ) {
        webViewContainer.gone()
        newBrowserTab.newTabLayout.gone()
        newBrowserTab.newTabRootLayout.gone()
        sslErrorViewIfInflated?.gone()
        errorView.errorLayout.gone()
        binding.browserLayout.gone()
        omnibar.setViewMode(ViewMode.MaliciousSiteWarning)
        webView?.onPause()
        webView?.hide()
        webView?.stopLoading()
        maliciousWarningView.bind(feed) { action ->
            viewModel.onMaliciousSiteUserAction(action, siteUrl, feed, isActiveCustomTab())
        }
        bitmapGeneratorJob?.cancel()
        tabSwitcherPreviewSaveJob?.cancel()
        viewModel.deleteTabPreview(tabId)
        lifecycleScope.launch(dispatchers.main()) {
            viewModel.updateTabTitle(tabId, newTitle = SITE_SECURITY_WARNING)
        }
        maliciousWarningView.show()
        binding.focusDummy.requestFocus()
        val navigationList = webView?.safeCopyBackForwardList() ?: return
        onMaliciousWarningShown(
            ErrorNavigationState(
                navigationList,
                maliciousSiteUrl = siteUrl,
                SITE_SECURITY_WARNING,
                clientSideHit = clientSideHit,
                isMainframe = isMainframe,
            ),
        )

        browserNavigationBarIntegration.configureBrowserViewMode()
    }

    private fun hideMaliciousWarning(canGoBack: Boolean) {
        val navList = webView?.safeCopyBackForwardList()
        val currentIndex = navList?.currentIndex ?: 0

        if (currentIndex >= 0) {
            viewModel.recoverFromWarningPage(true)
            if (webView?.canGoBack() == true && canGoBack) {
                webViewClient.onUserInitiatedLoad()
                webView?.goBack()
            } else {
                refresh()
            }
        } else {
            logcat { "MaliciousSite: no previous page to load, showing home" }
            viewModel.recoverFromWarningPage(false)
            renderer.showNewTab()
            maliciousWarningViewIfInflated?.gone()
        }
    }

    private fun onEscapeMaliciousSite() {
        maliciousWarningViewIfInflated?.gone()
    }

    private fun closeCustomTab() {
        (activity as? CustomTabActivity)?.finishAndRemoveOwnTask()
    }

    private fun finishCustomTab() {
        (activity as? CustomTabActivity)?.finish()
    }

    private fun leaveTabAfterHandoff() {
        if (tabDisplayedInCustomTabScreen) finishCustomTab() else viewModel.closeCurrentTab()
    }

    private fun onBypassMaliciousWarning(
        url: Uri,
        feed: Feed,
    ) {
        webViewClient.addExemptedMaliciousSite(url, feed)
        webView?.loadUrl(url.toString())
    }

    private fun openBrokenSiteLearnMore(url: String) {
        globalActivityStarter.start(
            this.requireContext(),
            WebViewActivityWithParams(
                url = url,
                getString(R.string.maliciousSiteLearnMoreTitle),
            ),
        )
    }

    private fun openBrokenSiteReportError(url: String) {
        globalActivityStarter.start(
            this.requireContext(),
            WebViewActivityWithParams(
                url = url,
                getString(R.string.maliciousSiteReportErrorTitle),
            ),
        )
    }

    private fun showSSLWarning(
        handler: SslErrorHandler,
        errorResponse: SslErrorResponse,
    ) {
        webViewContainer.gone()
        newBrowserTab.newTabLayout.gone()
        newBrowserTab.newTabRootLayout.gone()
        webView?.onPause()
        webView?.hide()
        omnibar.setViewMode(ViewMode.SSLWarning)
        errorView.errorLayout.gone()
        binding.browserLayout.gone()
        maliciousWarningViewIfInflated?.gone()
        sslErrorView.bind(handler, errorResponse) { action ->
            viewModel.onSSLCertificateWarningAction(action, errorResponse.url, isActiveCustomTab())
        }
        sslErrorView.show()

        browserNavigationBarIntegration.configureBrowserViewMode()
    }

    private fun hideSSLWarning() {
        val navList = webView?.safeCopyBackForwardList()
        val currentIndex = navList?.currentIndex ?: 0

        if (currentIndex >= 0) {
            logcat { "SSLError: hiding warning page and triggering a reload of the previous" }
            viewModel.recoverFromWarningPage(true)
            refresh()
        } else {
            logcat { "SSLError: no previous page to load, showing home" }
            viewModel.recoverFromWarningPage(false)
        }
    }

    fun openSavedSite(url: String) {
        viewModel.onUserSubmittedQuery(url, QueryOrigin.FromBookmark)
    }

    /** Makes the next input this tab opens land on [target], for a tab that is already loaded. */
    fun armInputModeTarget(target: InputMode) {
        viewModel.armInputModeTarget(target)
    }

    fun applyNativeInputLaunch(launch: NativeInputLaunch) {
        if (nativeInputManager.isNativeInputShown()) {
            nativeInputManager.applyLaunch(tabId = tabId, launch = launch.toDuckChatLaunch())
        } else {
            nativeInputLaunch = launch
        }
    }

    fun submitQuery(query: String) {
        nativeInputManager.hideNativeInput(animate = false, isNavigation = true)
        viewModel.onUserSubmittedQuery(query)
    }

    private fun navigate(
        url: String,
        headers: Map<String, String>,
    ) {
        clientBrandHintProvider.setOn(webView?.safeSettings, url)
        hideKeyboard()
        omnibar.hideFindInPage()
        webViewClient.onUserInitiatedLoad()
        webView?.loadUrl(url, headers)
    }

    private fun onRefreshRequested() {
        viewModel.onRefreshRequested(triggeredByUser = true)
    }

    override fun onAutofillStateChange() {
        viewModel.onRefreshRequested(triggeredByUser = false)
    }

    override fun onRejectGeneratedPassword(originalUrl: String) {
        rejectGeneratedPassword(originalUrl)
    }

    override fun onAcceptGeneratedPassword(originalUrl: String) {
        acceptGeneratedPassword(originalUrl)
    }

    override fun onUseEmailProtectionPrivateAlias(
        originalUrl: String,
        duckAddress: String,
    ) {
        viewModel.usePrivateDuckAddress(originalUrl, duckAddress)
    }

    override fun onUseEmailProtectionPersonalAddress(
        originalUrl: String,
        duckAddress: String,
    ) {
        viewModel.usePersonalDuckAddress(originalUrl, duckAddress)
    }

    override fun onSelectedToSignUpForInContextEmailProtection() {
        showEmailProtectionInContextWebFlow()
    }

    override fun onEndOfEmailProtectionInContextSignupFlow() {
        webView?.let {
            browserAutofill.inContextEmailProtectionFlowFinished()
        }
    }

    override fun onSavedCredentials(credentials: LoginCredentials) {
        viewModel.onShowUserCredentialsSaved(credentials)
    }

    override fun onUpdatedCredentials(credentials: LoginCredentials) {
        viewModel.onShowUserCredentialsUpdated(credentials)
    }

    override fun onNoCredentialsChosenForAutofill(originalUrl: String) {
        viewModel.returnNoCredentialsWithPage(originalUrl)
    }

    override fun onShareCredentialsForAutofill(
        originalUrl: String,
        selectedCredentials: LoginCredentials,
    ) {
        injectAutofillCredentials(originalUrl, selectedCredentials)
    }

    fun refresh() {
        webViewClient.onUserInitiatedLoad()
        webView?.reload()
        viewModel.onWebViewRefreshed()
        viewModel.resetErrors()
    }

    fun dismissBrowserMenu() {
        bottomSheetMenu?.dismiss()
    }

    fun getOmnibar(): Omnibar? {
        return if (this::omnibar.isInitialized) {
            omnibar
        } else {
            null
        }
    }

    val navigationBar: BrowserNavigationBarView
        get() = binding.navigationBar

    private fun processCommand(it: Command?) {
        if (it is NavigationCommand) {
            omnibar.cancelTrackersAnimation()
        }

        when (it) {
            is NavigationCommand.Refresh -> refresh()
            is Command.OpenInNewTab -> {
                // The new tab opens within the same activity, so the unified-input overlay
                // and autocomplete list (which live on this fragment) would otherwise stay
                // visible on top of it. Mirror Command.SwitchToTab and dismiss them first.
                binding.focusedView.gone()
                if (binding.autoCompleteSuggestionsList.isVisible) {
                    viewModel.autoCompleteSuggestionsGone()
                }
                binding.autoCompleteSuggestionsList.gone()
                // Skip Duck.ai for the same reason hideNativeInputLeftForTabSwitcher does: the widget is that tab's
                // persistent chat input, and tearing it down restores the default omnibar, so the
                // chat would be sitting behind an address bar when the user comes back to it.
                if (omnibar.viewMode != DuckAI) {
                    nativeInputManager.hideNativeInput(animate = false, isNavigation = true)
                }

                if (swipingTabsFeature.isEnabled) {
                    browserActivity?.launchNewTab(it.query, it.sourceTabId, animated = true)
                } else {
                    browserActivity?.openInNewTab(it.query, it.sourceTabId, animated = true)
                }
            }

            is Command.OpenInFireTab -> {
                binding.focusedView.gone()
                if (binding.autoCompleteSuggestionsList.isVisible) {
                    viewModel.autoCompleteSuggestionsGone()
                }
                binding.autoCompleteSuggestionsList.gone()
                nativeInputManager.hideNativeInput(animate = false, isNavigation = true)
                browserActivity?.launchNewTab(it.query, it.sourceTabId, browserMode = BrowserMode.FIRE, animated = true)
            }

            is Command.OpenMessageInNewTab -> {
                if (isActiveCustomTab()) {
                    (activity as CustomTabActivity).openMessageInNewFragmentInCustomTab(
                        it.message,
                        this,
                        customTabToolbarColor,
                        isLaunchedFromExternalApp,
                    )
                } else {
                    browserActivity?.openMessageInNewTab(it.message, it.sourceTabId)
                }
            }

            is Command.OpenInNewBackgroundTab -> {
                openInNewBackgroundTab()
            }

            is Command.LaunchNewTab -> {
                browserActivity?.launchNewTab(animated = true)
            }

            is Command.NavigateBackInCustomTab -> {
                if (isActiveCustomTab() && parentFragmentManager.backStackEntryCount > 0) {
                    parentFragmentManager.popBackStack()
                }
            }

            is Command.ShowSavedSiteAddedConfirmation -> savedSiteAdded(it.savedSiteChangedViewState)
            is Command.ShowEditSavedSiteDialog -> editSavedSite(it.savedSiteChangedViewState)
            is Command.DeleteFavoriteConfirmation ->
                confirmDeleteSavedSite(
                    it.savedSite,
                    getString(string.favoriteDeleteConfirmationMessage).toSpannable(),
                ) {
                    viewModel.onDeleteFavoriteSnackbarDismissed(it)
                }

            is Command.DeleteSavedSiteConfirmation ->
                confirmDeleteSavedSite(
                    it.savedSite,
                    getString(com.duckduckgo.saved.sites.impl.R.string.bookmarkDeleteConfirmationMessage, it.savedSite.title).html(requireContext()),
                ) {
                    viewModel.onDeleteSavedSiteSnackbarDismissed(it)
                }

            is Command.ShowFireproofWebSiteConfirmation -> fireproofWebsiteConfirmation(it.fireproofWebsiteEntity)
            is Command.DeleteFireproofConfirmation -> removeFireproofWebsiteConfirmation(it.fireproofWebsiteEntity)
            is Command.RefreshAndShowPrivacyProtectionEnabledConfirmation -> {
                lifecycleScope.launch {
                    if (isPdfVisible()) {
                        viewModel.onPrivacyProtectionToggledForPdf()
                    } else {
                        webView?.let { refresh() }
                    }
                    privacyProtectionEnabledConfirmation(it.domain)
                }
            }

            is Command.RefreshAndShowPrivacyProtectionDisabledConfirmation -> {
                lifecycleScope.launch {
                    if (isPdfVisible()) {
                        viewModel.onPrivacyProtectionToggledForPdf()
                    } else {
                        webView?.let { refresh() }
                    }
                    privacyProtectionDisabledConfirmation(it.domain)
                }
            }

            is NavigationCommand.Navigate -> {
                dismissAppLinkSnackBar()
                if (isPdfVisible()) showBrowser()
                webViewListenerRegistration.whenRegistered(lifecycleScope) { navigate(it.url, it.headers) }
            }

            is NavigationCommand.NavigateBack -> {
                dismissAppLinkSnackBar()
                val navList = webView?.safeCopyBackForwardList()
                val currentIndex = navList?.currentIndex ?: 0
                clientBrandHintProvider.setOn(webView?.safeSettings, navList?.getItemAtIndex(currentIndex - 1)?.url.toString())
                viewModel.refreshBrowserError()
                webViewClient.onUserInitiatedLoad()
                webView?.goBackOrForward(-it.steps)
            }

            is NavigationCommand.NavigateForward -> {
                dismissAppLinkSnackBar()
                val navList = webView?.safeCopyBackForwardList()
                val currentIndex = navList?.currentIndex ?: 0
                clientBrandHintProvider.setOn(webView?.safeSettings, navList?.getItemAtIndex(currentIndex + 1)?.url.toString())
                viewModel.refreshBrowserError()
                webViewClient.onUserInitiatedLoad()
                webView?.goForward()
            }

            is Command.ResetHistory -> {
                resetWebView()
            }

            is Command.LaunchSubscription -> {
                activity?.let { context ->
                    subscriptions.launchSubscription(context, it.uri)
                }
            }

            is Command.LaunchVpnManagement -> {
                globalActivityStarter.start(requireContext(), NetworkProtectionManagementScreenNoParams)
            }

            is Command.LaunchSyncSetup -> {
                globalActivityStarter.start(requireContext(), SyncActivityStartSyncFlow(source = "promotion_device_transfer"))
            }

            is Command.LaunchSyncPairing -> {
                globalActivityStarter.start(
                    requireContext(),
                    SyncActivityStartSyncFlow(source = it.launchSource, joinExistingAccount = true),
                )
            }

            is Command.DialNumber -> {
                val intent = Intent(Intent.ACTION_DIAL)
                intent.data = Uri.parse("tel:${it.telephoneNumber}")
                handleExternalIntent(intent = intent, fallbackUrl = null, fallbackIntent = null, useFirstActivityFound = false)
            }

            is Command.SendEmail -> {
                val intent = Intent(Intent.ACTION_SENDTO)
                intent.data = Uri.parse(it.emailAddress)
                handleExternalIntent(intent)
            }

            is Command.SendSms -> {
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${it.telephoneNumber}"))
                handleExternalIntent(intent)
            }

            is Command.ShowKeyboard -> {
                // Surface the native input widget so its onEnterComplete focuses the input
                // and brings up the keyboard via the same path as a manual omnibar tap.
                // Skip if the widget is already attached — Command.ShowKeyboard can fire
                // multiple times per session (e.g. CTA refresh / tab swipe back to NTP) and
                // showNativeInput() tears down and re-animates the widget on each call.
                // isNativeInputShown checks the single inputModeRoot across both positions; a
                // top-only check re-opened UTI on every swipe and stacked NTP content insets.
                if (!nativeInputManager.isNativeInputShown()) {
                    showNativeInput()
                } else {
                    // A hidden tab can keep its input from the way back through the tab switcher. Apply a target armed
                    // since then here, once the tab is showing: switching while it is off screen cuts the mode animation
                    // short, and rebuilding the input leaves its enter morph stuck.
                    viewModel.consumeInputModeTarget()?.let(nativeInputManager::selectInputMode)
                }
            }

            is Command.HideKeyboard -> {
                hideKeyboard()
            }

            is Command.DropAddressBarFocus -> {
                nativeInputManager.hideNativeInput()
            }

            is Command.ShowToast -> {
                Toast.makeText(requireActivity(), it.textResId, Toast.LENGTH_LONG).show()
            }

            is Command.ShowSnackbar -> {
                binding.rootView.makeSnackbarWithNoBottomInset(it.textResId, Snackbar.LENGTH_LONG).show()
            }

            is Command.HideKeyboardForChat -> {
                hideKeyboardForChat()
            }

            is Command.BrokenSiteFeedback -> {
                launchBrokenSiteFeedback(it.data)
            }

            is Command.ToggleReportFeedback -> {
                launchToggleReportFeedback(it.opener)
            }

            is Command.ShowFullScreen -> {
                binding.webViewFullScreenContainer.addView(
                    it.view,
                    LayoutParams(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.MATCH_PARENT,
                    ),
                )
            }

            is Command.DownloadImage -> requestImageDownload(it.url, it.requestUserConfirmation)
            is Command.FindInPageCommand -> webView?.findAllAsync(it.searchTerm)
            is Command.DismissFindInPage -> webView?.findAllAsync("")
            is Command.ShareLink -> launchSharePageChooser(it.url, it.title)
            is Command.SharePromoLinkRMF -> launchSharePromoRMFPageChooser(it.url, it.shareTitle)
            is Command.CopyLink -> clipboardManager.setPrimaryClip(ClipData.newPlainText(null, it.url))
            is Command.ShowFileChooser -> launchFilePicker(it.filePathCallback, it.fileChooserParams)
            is Command.ShowExistingImageOrCameraChooser -> launchImageOrCameraChooser(it.fileChooserParams, it.filePathCallback, it.inputAction)
            is Command.ShowImageCamera -> launchCameraCapture(it.filePathCallback, it.fileChooserParams, MediaStore.ACTION_IMAGE_CAPTURE)
            is Command.ShowVideoCamera -> launchCameraCapture(it.filePathCallback, it.fileChooserParams, MediaStore.ACTION_VIDEO_CAPTURE)
            is Command.ShowSoundRecorder -> launchCameraCapture(it.filePathCallback, it.fileChooserParams, MediaStore.Audio.Media.RECORD_SOUND_ACTION)

            is Command.ShowYouTubeShortcutPrompt -> showYouTubeShortcutPrompt()

            is Command.AddHomeShortcut -> {
                context?.let { context ->
                    addHomeShortcut(it, context)
                }
            }

            is Command.ShowAppLinkPrompt -> {
                showAppLinkSnackBar(it.appLink)
            }

            is Command.OpenAppLink -> {
                val launched = openAppLink(it.appLink)
                if (launched) {
                    if (it.leaveTabOnLaunch) leaveTabAfterHandoff()
                }
            }

            is Command.HandleNonHttpAppLink -> {
                handleExternalIntent(
                    intent = it.nonHttpAppLink.intent,
                    fallbackUrl = it.nonHttpAppLink.fallbackUrl,
                    fallbackIntent = it.nonHttpAppLink.fallbackIntent,
                    useFirstActivityFound = false,
                    headers = it.headers,
                    showConfirmation = it.showConfirmation,
                    trustedCallerPackage = it.trustedCallerPackage,
                    trustedCallerOnly = it.trustedCallerOnly,
                    leaveTabOnTrustedCallerLaunch = it.leaveTabOnTrustedCallerLaunch,
                )
            }

            is Command.ExtractUrlFromCloakedAmpLink -> {
                extractUrlFromAmpLink(it.initialUrl)
            }

            is Command.LoadExtractedUrl -> {
                webView?.loadUrl(it.extractedUrl)
                destroyUrlExtractingWebView()
            }

            is Command.LaunchPlayStore -> launchPlayStore(it.appPackage)
            is Command.SubmitUrl -> submitQuery(it.url)
            is Command.LaunchDefaultBrowser -> launchDefaultBrowser()
            is Command.LaunchAppTPOnboarding -> launchAppTPOnboardingScreen()
            is Command.RequiresAuthentication -> showAuthenticationDialog(it.request)
            is Command.SaveCredentials -> saveBasicAuthCredentials(it.request, it.credentials)
            is Command.GenerateWebViewPreviewImage -> generateWebViewPreviewImage()
            is Command.LaunchTabSwitcher -> launchTabSwitcher()
            is Command.ShowErrorWithAction -> showErrorSnackbar(it)
            is Command.HideWebContent -> webView?.hide()
            is Command.ShowWebContent -> webView?.show()
            is Command.RefreshUserAgent -> refreshUserAgent(it.url, it.isDesktop)
            is Command.AskToFireproofWebsite -> askToFireproofWebsite(requireContext(), it.fireproofWebsite)
            is Command.AskToAutomateFireproofWebsite -> askToAutomateFireproofWebsite(requireContext(), it.fireproofWebsite)
            is Command.AskToDisableLoginDetection -> askToDisableLoginDetection(requireContext())
            is Command.ShowDomainHasPermissionMessage -> showDomainHasLocationPermission(it.domain)
            is Command.ConvertBlobToDataUri -> convertBlobToDataUri(it)
            is Command.RequestFileDownload -> requestFileDownload(it.url, it.contentDisposition, it.mimeType, it.requestUserConfirmation)
            is Command.ChildTabClosed -> processUriForThirdPartyCookies()
            is Command.CopyAliasToClipboard -> copyAliasToClipboard(it.alias)
            is Command.InjectEmailAddress ->
                injectEmailAddress(
                    alias = it.duckAddress,
                    originalUrl = it.originalUrl,
                    autoSaveLogin = it.autoSaveLogin,
                )

            is Command.ShowEmailProtectionChooseEmailPrompt -> showEmailProtectionChooseEmailDialog(it.address)
            is Command.ShowEmailProtectionInContextSignUpPrompt -> showNativeInContextEmailProtectionSignupPrompt()

            is Command.CancelIncomingAutofillRequest -> injectAutofillCredentials(it.url, null)
            is Command.LaunchAutofillSettings -> launchAutofillManagementScreen(it.privacyProtectionEnabled)
            is Command.EditWithSelectedQuery -> {
                nativeInputManager.setText(it.query)
            }

            is ShowBackNavigationHistory -> showBackNavigationHistory(it)
            is NavigationCommand.NavigateToHistory -> navigateBackHistoryStack(it.historyStackIndex)
            is Command.EmailSignEvent -> {
                notifyEmailSignEvent()
            }

            is Command.PrintLink -> launchPrint(it.documentName, it.mediaSize)
            is Command.ShowSitePermissionsDialog -> showSitePermissionsDialog(it.permissionsToRequest, it.request)
            is Command.ShowUserCredentialSavedOrUpdatedConfirmation ->
                showAuthenticationSavedOrUpdatedSnackbar(
                    loginCredentials = it.credentials,
                    messageResourceId = it.messageResourceId,
                    includeShortcutToViewCredential = it.includeShortcutToViewCredential,
                )

            is Command.WebViewError -> showError(it.errorType, it.url)
            is Command.ShowWarningMaliciousSite ->
                showMaliciousWarning(
                    it.siteUrl,
                    it.feed,
                    it.clientSideHit,
                    it.isMainFrame,
                    it.onMaliciousWarningShown,
                )

            is Command.HideWarningMaliciousSite -> hideMaliciousWarning(it.canGoBack)
            is Command.EscapeMaliciousSite -> onEscapeMaliciousSite()
            is Command.CloseCustomTab -> closeCustomTab()
            is Command.FinishCustomTab -> finishCustomTab()
            is Command.BypassMaliciousSiteWarning -> onBypassMaliciousWarning(it.url, it.feed)
            is OpenBrokenSiteLearnMore -> openBrokenSiteLearnMore(it.url)
            is ReportBrokenSiteError -> openBrokenSiteReportError(it.url)
            is Command.SendResponseToJs -> contentScopeScripts.onResponse(it.data)
            is Command.SendResponseToDuckPlayer -> duckPlayerScripts.onResponse(it.data)
            is Command.WebShareRequest -> webShareRequest.launch(it.data)
            is Command.WebViewCompatWebShareRequest -> {
                currentWebShareReplyCallback = it.onResponse
                webViewCompatWebShareLauncher.launch(it.data)
            }

            is Command.ScreenLock -> screenLock(it.data)
            is Command.WebViewCompatScreenLock -> webViewCompatScreenLock(it.data, it.onResponse)
            is Command.ScreenUnlock -> screenUnlock()
            is Command.UiLockChanged -> uiLockChanged(it.locked)
            is Command.SetContentAllowsSwipeToRefresh -> webView?.setContentAllowsSwipeToRefresh(it.allowed)
            is Command.ShowFaviconsPrompt -> showFaviconsPrompt()
            is Command.ShowWebPageTitle -> showWebPageTitleInCustomTab(it.title)
            is Command.ShowSSLError -> showSSLWarning(it.handler, it.error)
            is Command.HideSSLError -> hideSSLWarning()
            is Command.LaunchScreen -> launchScreen(it.screen, it.payload)
            is Command.HideOnboardingDaxDialog -> hideOnboardingDaxDialog(it.onboardingCta)
            is Command.HideBrokenSitePromptCta -> hideBrokenSitePromptCta(it.brokenSitePromptDialogCta)
            is Command.HideOnboardingDaxBubbleCta -> hideOnboardingDaxBubbleCta(it.daxBubbleCta)
            is Command.ShowRemoveSearchSuggestionDialog -> showRemoveSearchSuggestionDialog(it.suggestion)
            is Command.AutocompleteItemRemoved -> autocompleteItemRemoved()
            is Command.OpenDuckPlayerSettings -> globalActivityStarter.start(binding.root.context, DuckPlayerSettingsNoParams)
            is Command.OpenDuckPlayerPageInfo -> {
                context?.resources?.configuration?.let {
                    duckPlayer.showDuckPlayerPrimeModal(it, childFragmentManager, fromDuckPlayerPage = true)
                }
            }

            is Command.OpenDuckPlayerOverlayInfo -> {
                context?.resources?.configuration?.let {
                    duckPlayer.showDuckPlayerPrimeModal(it, childFragmentManager, fromDuckPlayerPage = false)
                }
            }

            is Command.SendSubscriptions -> {
                contentScopeScripts.sendSubscriptionEvent(it.cssData)
                duckPlayerScripts.sendSubscriptionEvent(it.duckPlayerData)
            }

            is Command.SetBrowserBackground -> {
                setBrowserBackgroundRes(it.backgroundRes, it.useRebrandBackground, it.fillHeightDp, it.fillMaxHeightFraction)
                if (it.backgroundColorAttr != 0) {
                    setNewTabBackgroundColor(it.backgroundColorAttr)
                }
            }

            is Command.ReinflateBrandDesignContextualDialog -> renderer.reinflateContextualBrandDesignDialog()
            is Command.LaunchFireDialogFromOnboardingDialog -> {
                hideOnboardingDaxDialog(it.onboardingCta)
                browserActivity?.launchFire()
            }

            is Command.LaunchDuckAiOnboardingFireDialog -> browserActivity?.launchFire(isDuckAiOnboarding = true)

            is Command.SwitchToTab -> {
                binding.focusedView.gone()
                if (binding.autoCompleteSuggestionsList.isVisible) {
                    viewModel.autoCompleteSuggestionsGone()
                }
                binding.autoCompleteSuggestionsList.gone()

                browserActivity?.openExistingTab(it.tabId)
            }

            is Command.FocusEmptyDuckAiChat -> {
                if (it.tabId != tabId) browserActivity?.openExistingTab(it.tabId)
                browserActivity?.requestNativeInputFocus(it.tabId)
            }

            is Command.ShowAutoconsentAnimation -> showAutoconsentAnimation(it.isCosmetic)

            is Command.LaunchPopupMenu -> {
                launchBrowserMenu()
                hideKeyboard()
            }

            is Command.LaunchBookmarksActivity -> {
                browserActivity?.launchBookmarks()
            }

            is Command.RefreshOmnibar -> renderer.refreshOmnibar()
            is Command.LaunchDuckChatHistory -> globalActivityStarter.start(requireContext(), DuckChatHistoryParams(it.source))

            is Command.ExtractSerpLogo -> extractSerpLogo(webView, it.currentUrl)
            is Command.ShowSerpEasterEggLogo -> launchSerpEasterEggLogoActivity(it.logoUrl)
            null -> {
                // NO OP
            }

            is Command.EnqueueCookiesAnimation -> enqueueCookiesAnimation(it.isCosmetic)
            is Command.PageStarted -> onPageStarted()
            is Command.PageCommitVisible -> reportFullyDrawnIfSelected()
            is Command.EnableDuckAIFullScreen -> {
                setWebViewZoomSupported(false)
                showDuckAI(it.browserViewState)
            }

            is Command.DuckAIFullScreenDisabled -> {
                setWebViewZoomSupported(true)
                if (omnibar.viewMode == DuckAI) {
                    nativeInputManager.hideNativeInput()
                }
                omnibar.setViewMode(omnibar.viewMode.afterDuckAiFullScreenDisabled(it.url))
                sharedContextualViewModel.onMainBrowserPageFinished(it.url, androidBrowserConfigFeature.storePageContext().isEnabled())
            }

            is Command.ShowDuckAIContextualMode -> {
                val tabId = it.tabId
                val sourceUrl = it.sourceUrl
                val anchor = duckChatButtonAnchor
                duckChatButtonAnchor = null
                viewLifecycleOwner.lifecycleScope.launch(dispatchers.main()) {
                    duckChatContextual.launch(tabId, sourceUrl, anchor) {
                        if (sourceUrl == null) {
                            viewModel.openDuckChatFromOmnibar(query = null)
                        } else {
                            showDuckChatContextualSheet(tabId)
                        }
                    }
                }
            }
            is Command.LaunchDuckAIContextualSheet -> launchContextualDuckAi()
            is Command.StartAddressBarTrackersAnimation -> {
                omnibar.startTrackersAnimation(it.trackerEntities)
            }

            is Command.StartAdBlockingAnimation -> {
                omnibar.cancelTrackersAnimation()
                omnibar.createAdBlockingAnimation(it.icon, it.text)
            }

            is Command.PdfPageContextReceived -> {
                sharedContextualViewModel.onPdfPageContextReceived(it.tabId, it.metadata)
            }

            is Command.PageContextReceived -> {
                sharedContextualViewModel.onPageContextReceived(it.tabId, it.pageContext, androidBrowserConfigFeature.storePageContext().isEnabled())
            }

            is Command.ShowPdfInTab -> {
                showPdf(it.url, it.cachedFileUri)
            }

            is Command.ShowPdfDownloadTooltip -> showPdfDownloadTooltip()

            is Command.ExpandOmnibar -> {
                omnibar.setExpanded(true)
            }
        }
    }

    private fun extractSerpLogo(
        webView: WebView?,
        url: String,
    ) {
        lifecycleScope.launch {
            webView?.let {
                val serpLogo = serpLogos.extractSerpLogo(webView = webView)
                logcat { "Serp logo extracted: $serpLogo" }
                viewModel.onLogoReceived(serpLogo)
            }
        }
    }

    private fun showAutoconsentAnimation(isCosmetic: Boolean) {
        launch {
            if (isCosmetic) {
                delay(COOKIES_ANIMATION_DELAY)
            }
            context?.let {
                omnibar.createCookiesAnimation(isCosmetic)
            }
        }
    }

    private fun enqueueCookiesAnimation(isCosmetic: Boolean) {
        launch {
            if (isCosmetic) {
                delay(COOKIES_ANIMATION_DELAY)
            }
            context?.let {
                omnibar.enqueueCookiesAnimation(isCosmetic)
            }
        }
    }

    private fun setBrowserBackgroundRes(
        @DrawableRes backgroundRes: Int,
        useRebrandBackground: Boolean,
        fillHeightDp: Float = 0f,
        fillMaxHeightFraction: Float = 1f,
    ) {
        if (useRebrandBackground) {
            newBrowserTab.browserBackground.apply {
                setImageResource(0)
                isGone = true
            }
            newBrowserTab.rebrandBrowserBackground.apply {
                setImageResource(backgroundRes)
                isVisible = true
                if (fillHeightDp > 0f) {
                    setFillHeight(fillHeightDp.toPx(context).toInt(), fillMaxHeightFraction)
                } else {
                    clearFill()
                }
            }
        } else {
            newBrowserTab.rebrandBrowserBackground.gone()
            newBrowserTab.browserBackground.apply {
                setImageResource(backgroundRes)
                isVisible = true
            }
        }
    }

    private fun setNewTabBackgroundColor(
        @AttrRes colorAttr: Int,
    ) {
        val onboardingContext = resolveOnboardingContext(requireContext())
        newBrowserTab.newTabLayout.setBackgroundColor(onboardingContext.getColorFromAttr(colorAttr))
    }

    private fun resolveOnboardingContext(context: Context): Context {
        val themeRes = if (appTheme.isLightModeEnabled()) {
            com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Light_Onboarding
        } else {
            com.duckduckgo.mobile.android.R.style.Theme_DuckDuckGo_Dark_Onboarding
        }
        return ContextThemeWrapper(context, themeRes)
    }

    private fun showRemoveSearchSuggestionDialog(suggestion: AutoCompleteSuggestion) {
        storeAutocompletePosition()
        hideKeyboardRetainFocus()

        TextAlertDialogBuilder(requireContext())
            .setTitle(R.string.autocompleteRemoveItemTitle)
            .setCancellable(true)
            .setPositiveButton(R.string.autocompleteRemoveItemRemove)
            .setNegativeButton(R.string.autocompleteRemoveItemCancel)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onRemoveSearchSuggestionConfirmed(suggestion, omnibar.getText())
                    }

                    override fun onNegativeButtonClicked() {
                        showKeyboardAndRestorePosition(autocompleteFirstVisibleItemPosition, autocompleteItemOffsetTop)
                    }

                    override fun onDialogCancelled() {
                        showKeyboardAndRestorePosition(autocompleteFirstVisibleItemPosition, autocompleteItemOffsetTop)
                    }
                },
            ).show()
    }

    private fun storeAutocompletePosition() {
        val layoutManager = binding.autoCompleteSuggestionsList.layoutManager as LinearLayoutManager
        autocompleteFirstVisibleItemPosition = layoutManager.findFirstVisibleItemPosition()
        autocompleteItemOffsetTop = layoutManager.findViewByPosition(autocompleteFirstVisibleItemPosition)?.top ?: 0
    }

    private fun autocompleteItemRemoved() {
        showKeyboardAndRestorePosition(autocompleteFirstVisibleItemPosition, autocompleteItemOffsetTop)
    }

    private fun showKeyboardAndRestorePosition(
        position: Int,
        offset: Int,
    ) {
        val rootView = omnibar.textInputRootView
        val keyboardVisibilityUtil = KeyboardVisibilityUtil(rootView)
        keyboardVisibilityUtil.addKeyboardVisibilityListener {
            scrollToPositionWithOffset(position, offset)
        }
        showKeyboard()
    }

    private fun scrollToPositionWithOffset(
        position: Int,
        offset: Int,
    ) {
        if (!isAdded || view == null) return
        val layoutManager = binding.autoCompleteSuggestionsList.layoutManager as LinearLayoutManager
        layoutManager.scrollToPositionWithOffset(position, offset - AUTOCOMPLETE_PADDING_DP.toPx())
    }

    private fun launchScreen(
        screen: String,
        payload: String,
    ) {
        context?.let {
            globalActivityStarter.start(it, DeeplinkActivityParams(screenName = screen, jsonArguments = payload), null)
        }
    }

    private fun showWebPageTitleInCustomTab(
        title: String,
    ) {
        if (isActiveCustomTab()) {
            omnibar.showWebPageTitleInCustomTab(title)
        }
    }

    private fun extractUrlFromAmpLink(initialUrl: String) {
        context?.let {
            val client = urlExtractingWebViewClient()
            client.urlExtractionListener = viewModel

            logcat { "AMP link detection: Creating WebView for URL extraction" }
            urlExtractingWebView =
                UrlExtractingWebView(requireContext(), client, urlExtractorUserAgent(), urlExtractor(), webViewModeInitializer, browserMode)

            urlExtractingWebView?.urlExtractionListener = viewModel

            logcat { "AMP link detection: Loading AMP URL for extraction" }
            urlExtractingWebView?.loadUrl(initialUrl)
        }
    }

    private fun destroyUrlExtractingWebView() {
        urlExtractingWebView?.destroyWebView()
        urlExtractingWebView = null
    }

    private fun injectEmailAddress(
        alias: String,
        originalUrl: String,
        autoSaveLogin: Boolean,
    ) {
        webView?.let {
            if (it.url != originalUrl) {
                logcat(WARN) { "WebView url has changed since autofill request; bailing" }
                return
            }

            emailInjector.injectAddressInEmailField(it, alias, it.url)

            if (autoSaveLogin) {
                duckAddressInjectedResultHandler.createLoginForPrivateDuckAddress(
                    duckAddress = alias,
                    tabId = tabId,
                    originalUrl = originalUrl,
                )
            }
        }
    }

    private fun notifyEmailSignEvent() {
        webView?.let {
            emailInjector.notifyWebAppSignEvent(it, it.url)
        }
    }

    private fun copyAliasToClipboard(alias: String) {
        context?.let {
            val clipboard: ClipboardManager? = ContextCompat.getSystemService(it, ClipboardManager::class.java)
            val clip: ClipData = ClipData.newPlainText("Alias", alias)
            clipboard?.setPrimaryClip(clip)
            binding.rootView
                .makeSnackbarWithNoBottomInset(
                    getString(R.string.aliasToClipboardMessage),
                    Snackbar.LENGTH_LONG,
                ).show()
        }
    }

    private fun processUriForThirdPartyCookies() {
        webView?.let {
            val url = it.url ?: return
            launch {
                thirdPartyCookieManager.processUriForThirdPartyCookies(it, url.toUri(), browserMode)
            }
        }
    }

    private fun launchPrivacyDashboard(toggle: Boolean) {
        val params =
            if (toggle) {
                PrivacyDashboardToggleReportScreen(tabId, opener = DashboardOpener.DASHBOARD)
            } else {
                PrivacyDashboardPrimaryScreen(tabId)
            }
        globalActivityStarter
            .startIntent(requireContext(), params)
            ?.let { activityResultPrivacyDashboard.launch(it) }
    }

    private fun launchBrokenSiteFeedback(data: BrokenSiteData) {
        val context = context ?: return

        val reportFlow =
            when (data.reportFlow) {
                RELOAD_THREE_TIMES_WITHIN_20_SECONDS -> BrokenSiteFormReportFlow.RELOAD_THREE_TIMES_WITHIN_20_SECONDS
                else -> BrokenSiteFormReportFlow.MENU
            }
        globalActivityStarter
            .startIntent(context, BrokenSiteForm(tabId = tabId, reportFlow = reportFlow))
            ?.let { activityResultPrivacyDashboard.launch(it) }
    }

    private fun launchToggleReportFeedback(opener: DashboardOpener) {
        globalActivityStarter
            .startIntent(requireContext(), PrivacyDashboardToggleReportScreen(tabId, opener))
            ?.let { startActivity(it) }
    }

    private fun showErrorSnackbar(command: Command.ShowErrorWithAction) {
        // Snackbar is global and it should appear only the foreground fragment
        if (!errorSnackbar.view.isAttachedToWindow && isVisible) {
            errorSnackbar.setText(command.textResId)
            errorSnackbar.setAction(R.string.crashedWebViewErrorAction) { command.action() }.show()
        }
    }

    private fun showDomainHasLocationPermission(domain: String) {
        val snackbar =
            binding.rootView.makeSnackbarWithNoBottomInset(
                getString(R.string.preciseLocationSnackbarMessage, domain.websiteFromGeoLocationsApiOrigin()),
                Snackbar.LENGTH_SHORT,
            )
        snackbar.view.setOnClickListener {
            browserActivity?.launchSitePermissionsSettings()
        }
        snackbar.show()
    }

    private fun trackTabPreviewFrame() {
        val root = view ?: return
        val frame = TabPreviewFrame()
        tabPreviewFrame = frame
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && root.isHardwareAccelerated) {
            root.doOnPreDraw { root.viewTreeObserver.registerFrameCommitCallback { frame.rendered = true } }
        } else {
            root.doOnAttach {
                val observer = root.viewTreeObserver
                observer.addOnDrawListener(
                    object : ViewTreeObserver.OnDrawListener {
                        private var posted = false

                        override fun onDraw() {
                            if (posted) return
                            posted = true
                            // Pre-draw can be cancelled. Run after a traversal that did draw.
                            root.post {
                                if (observer.isAlive) observer.removeOnDrawListener(this)
                                frame.rendered = true
                            }
                        }
                    },
                )
            }
        }
        root.invalidate()
    }

    private fun generateWebViewPreviewImage() {
        val viewToCapture: android.view.View? = if (isPdfVisible()) {
            binding.pdfViewerContainer
        } else {
            webView
        }

        viewToCapture?.let { view ->
            val frame = if (view is WebView) {
                if (!canSaveWebViewPreview(view)) return
                tabPreviewFrame
            } else {
                null
            }
            // if there's an existing job for generating a preview, cancel that in favor of the new request
            bitmapGeneratorJob?.cancel()
            tabSwitcherPreviewSaveJob?.cancel()

            bitmapGeneratorJob =
                viewLifecycleOwner.lifecycleScope.launch {
                    logcat { "Generating preview (pdf=${isPdfVisible()})" }
                    try {
                        val preview = if (view is WebView) {
                            val window = activity?.window ?: return@launch
                            previewGenerator.generatePreview(window, view)?.takeIf {
                                frame === tabPreviewFrame && canSaveWebViewPreview(view)
                            }
                        } else {
                            pdfPreviewGenerator.generatePreview(view)
                        }
                        if (preview == null) {
                            logcat { "No preview captured, keeping the previous one" }
                            return@launch
                        }
                        val fileName = previewPersister.save(preview, tabId)
                        viewModel.updateTabPreview(tabId, fileName)
                        logcat { "Saved and updated tab preview" }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat { "Failed to generate preview: ${e.asLog()}" }
                    }
                }
        }
    }

    private fun canSaveWebViewPreview(view: WebView): Boolean =
        tabPreviewFrame?.rendered == true &&
            webView === view &&
            view.isShown &&
            (isActiveCustomTab() || viewModel.isTabInForeground()) &&
            viewModel.url != null &&
            browserActivity?.newTabTransitionState?.isRunning?.value != true &&
            !isInputCoveringPage() &&
            !nativeInputOverlapsPreview(view) &&
            !binding.webViewFullScreenContainer.isVisible &&
            !binding.duckAiContextualFragmentContainer.isVisible

    private fun nativeInputOverlapsPreview(view: WebView): Boolean {
        if (!nativeInputManager.isNativeInputShown()) return false
        if (omnibar.viewMode != ViewMode.DuckAI) return true
        // The persistent Duck.ai input can sit outside the WebView's viewport.
        val input = binding.rootView.findViewById<View>(R.id.inputModeRoot) ?: return true
        val pageBounds = Rect()
        val inputBounds = Rect()
        return !view.getGlobalVisibleRect(pageBounds) ||
            !input.getGlobalVisibleRect(inputBounds) ||
            Rect.intersects(pageBounds, inputBounds)
    }

    private fun openInNewBackgroundTab() {
        viewModel.tabs.removeObservers(this)
    }

    private fun showAppLinkSnackBar(appLink: SpecialUrlDetector.UrlType.AppLink) {
        appLinksSnackBar = appLinksSnackBarConfigurator.configureAppLinkSnackBar(view = view, appLink = appLink, viewModel = viewModel)
        appLinksSnackBar?.show()
    }

    private fun openAppLink(appLink: SpecialUrlDetector.UrlType.AppLink): Boolean {
        return appLinksLauncher.openAppLink(context = context, appLink = appLink, viewModel = viewModel)
    }

    private fun dismissAppLinkSnackBar() {
        appLinksSnackBar?.dismiss()
        appLinksSnackBar = null
    }

    private fun handleExternalIntent(
        intent: Intent,
        fallbackUrl: String? = null,
        fallbackIntent: Intent? = null,
        useFirstActivityFound: Boolean = true,
        headers: Map<String, String> = emptyMap(),
        showConfirmation: Boolean = true,
        trustedCallerPackage: String? = null,
        trustedCallerOnly: Boolean = false,
        leaveTabOnTrustedCallerLaunch: Boolean = false,
    ) {
        context?.let {
            val pm = it.packageManager
            val activities = pm.queryIntentActivities(intent, 0)

            if (activities.isEmpty()) {
                if (trustedCallerOnly) {
                    viewModel.onTrustedCallerLaunchUnavailable(fallbackUrl)
                    return
                }
                when {
                    fallbackIntent == null && fallbackUrl == null && androidBrowserConfigFeature.handleIntentScheme().isEnabled() -> {
                        intent.`package`?.let { pkg ->
                            val playIntent =
                                Intent(
                                    Intent.ACTION_VIEW,
                                    "$STORE_PREFIX$pkg".toUri(),
                                ).apply { addCategory(Intent.CATEGORY_BROWSABLE) }

                            if (pm.resolveActivity(playIntent, 0) != null) {
                                launchExternalIntent(
                                    it,
                                    pm,
                                    playIntent,
                                    activities,
                                    useFirstActivityFound,
                                    viewModel.linkOpenedInNewTab(),
                                    showConfirmation,
                                )
                                return
                            }
                        }
                    }

                    fallbackIntent != null -> {
                        val fallbackActivities = pm.queryIntentActivities(fallbackIntent, 0)
                        launchExternalIntent(
                            it,
                            pm,
                            fallbackIntent,
                            fallbackActivities,
                            useFirstActivityFound,
                            viewModel.linkOpenedInNewTab(),
                            showConfirmation,
                        )
                    }

                    fallbackUrl != null -> {
                        webView?.let { webView ->
                            if (viewModel.linkOpenedInNewTab()) {
                                webView.post {
                                    webView.loadUrl(fallbackUrl, headers)
                                }
                            } else {
                                webView.loadUrl(fallbackUrl, headers)
                            }
                        }
                    }

                    else -> {
                        showToast(R.string.unableToOpenLink)
                    }
                }
            } else {
                launchExternalIntent(
                    it,
                    pm,
                    intent,
                    activities,
                    useFirstActivityFound,
                    viewModel.linkOpenedInNewTab(),
                    showConfirmation,
                    trustedCallerPackage,
                    trustedCallerOnly,
                    fallbackUrl,
                    leaveTabOnTrustedCallerLaunch,
                )
            }
        }
    }

    private fun launchExternalIntent(
        context: Context,
        pm: PackageManager,
        intent: Intent,
        activities: List<ResolveInfo>,
        useFirstActivityFound: Boolean,
        isOpenedInNewTab: Boolean,
        showConfirmation: Boolean = true,
        trustedCallerPackage: String? = null,
        trustedCallerOnly: Boolean = false,
        fallbackUrl: String? = null,
        leaveTabOnTrustedCallerLaunch: Boolean = false,
    ) {
        if (!isActiveCustomTab() && !isActiveTab && !isOpenedInNewTab) {
            logcat(VERBOSE) { "Will not launch an intent for an inactive tab" }
            return
        }

        runCatching {
            val trustedCallerIntent = appLinksHandler.trustedCallerIntent(intent, trustedCallerPackage) {
                pm.queryIntentActivities(it, PackageManager.MATCH_DEFAULT_ONLY)
            }
            if (trustedCallerOnly && trustedCallerIntent == null) {
                viewModel.onTrustedCallerLaunchUnavailable(fallbackUrl)
                return
            }
            val launch = planExternalAppLaunch(
                intent = intent,
                activities = activities,
                useFirstActivityFound = useFirstActivityFound,
                showConfirmation = showConfirmation,
                trustedCallerIntent = trustedCallerIntent,
                finishCustomTabOnTrustedCallerLaunch = leaveTabOnTrustedCallerLaunch,
            )

            val resolvedIntent = if (launch.useChooser) {
                Intent.createChooser(launch.intent, getString(R.string.openExternalApp))
            } else {
                val appTitle = launch.activities.first().loadLabel(pm)
                logcat(INFO) { "Exactly one app available for intent: $appTitle" }
                launch.intent
            }

            if (launch.showConfirmation) {
                launchExternalAppDialog(context) { context.startActivity(resolvedIntent) }
            } else {
                context.startActivity(resolvedIntent)
                if (launch.finishCustomTab) leaveTabAfterHandoff()
            }
        }.onFailure { exception ->
            logcat(ERROR) { "Failed to launch external app: ${exception.asLog()}" }
            showToast(R.string.unableToOpenLink)
        }
    }

    private fun askToFireproofWebsite(
        context: Context,
        fireproofWebsite: FireproofWebsiteEntity,
    ) {
        if (!isActiveTab) {
            logcat(VERBOSE) { "Will not launch a dialog for an inactive tab" }
            return
        }

        val isShowing = loginDetectionDialog?.isShowing()

        if (isShowing != true) {
            loginDetectionDialog =
                TextAlertDialogBuilder(context)
                    .setTitle(getString(R.string.fireproofWebsiteLoginDialogTitle, fireproofWebsite.website()))
                    .setMessage(R.string.fireproofWebsiteLoginDialogDescription)
                    .setPositiveButton(R.string.fireproofWebsiteLoginDialogPositive)
                    .setNegativeButton(R.string.fireproofWebsiteLoginDialogNegative)
                    .addEventListener(
                        object : TextAlertDialogBuilder.EventListener() {
                            override fun onPositiveButtonClicked() {
                                viewModel.onUserConfirmedFireproofDialog(fireproofWebsite.domain)
                            }

                            override fun onNegativeButtonClicked() {
                                viewModel.onUserDismissedFireproofLoginDialog()
                            }

                            override fun onDialogShown() {
                                viewModel.onFireproofLoginDialogShown()
                            }
                        },
                    ).build()
            loginDetectionDialog!!.show()
        }
    }

    private fun askToAutomateFireproofWebsite(
        context: Context,
        fireproofWebsite: FireproofWebsiteEntity,
    ) {
        if (!isActiveTab) {
            logcat(VERBOSE) { "Will not launch a dialog for an inactive tab" }
            return
        }

        val isShowing = automaticFireproofDialog?.isShowing()

        if (isShowing != true) {
            automaticFireproofDialog =
                StackedAlertDialogBuilder(context)
                    .setTitle(R.string.automaticFireproofWebsiteLoginDialogTitle)
                    .setMessage(getString(R.string.automaticFireproofWebsiteLoginDialogDescription))
                    .apply {
                        if (context.isRebrandAreaEnabled(CommonR.attr.daxRebrandDialogButtons)) {
                            setStackedButtons(AutomaticFireproofDialogOptions.asOptions().map { StackedButton(it, SECONDARY) })
                        } else {
                            setStackedButtons(AutomaticFireproofDialogOptions.asOptions())
                        }
                    }
                    .addEventListener(
                        object : StackedAlertDialogBuilder.EventListener() {
                            override fun onButtonClicked(position: Int) {
                                when (AutomaticFireproofDialogOptions.getOptionFromPosition(position)) {
                                    AutomaticFireproofDialogOptions.ALWAYS -> {
                                        viewModel.onUserEnabledAutomaticFireproofLoginDialog(fireproofWebsite.domain)
                                    }

                                    AutomaticFireproofDialogOptions.FIREPROOF_THIS_SITE -> {
                                        viewModel.onUserFireproofSiteInAutomaticFireproofLoginDialog(fireproofWebsite.domain)
                                    }

                                    AutomaticFireproofDialogOptions.NOT_NOW -> {
                                        viewModel.onUserDismissedAutomaticFireproofLoginDialog()
                                    }
                                }
                            }

                            override fun onDialogShown() {
                                viewModel.onFireproofLoginDialogShown()
                            }
                        },
                    ).build()
            automaticFireproofDialog!!.show()
        }
    }

    private fun askToDisableLoginDetection(context: Context) {
        TextAlertDialogBuilder(context)
            .setTitle(getString(R.string.disableLoginDetectionDialogTitle))
            .setMessage(R.string.disableLoginDetectionDialogDescription)
            .setPositiveButton(R.string.disableLoginDetectionDialogPositive)
            .setNegativeButton(R.string.disableLoginDetectionDialogNegative)
            .addEventListener(
                object : TextAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.onUserConfirmedDisableLoginDetectionDialog()
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.onUserDismissedDisableLoginDetectionDialog()
                    }

                    override fun onDialogShown() {
                        viewModel.onDisableLoginDetectionDialogShown()
                    }
                },
            ).show()
    }

    private fun launchExternalAppDialog(
        context: Context,
        onClick: () -> Unit,
    ) {
        val isShowing = alertDialog?.isShowing()

        if (isShowing != true) {
            alertDialog =
                StackedAlertDialogBuilder(context)
                    .setTitle(R.string.launchingExternalApp)
                    .setMessage(getString(R.string.confirmOpenExternalApp))
                    .apply {
                        val options = LaunchInExternalAppOptions.asOptions()
                        if (context.isRebrandAreaEnabled(CommonR.attr.daxRebrandDialogButtons)) {
                            setStackedButtons(options.map { StackedButton(it, SECONDARY) })
                        } else {
                            setStackedButtons(options)
                        }
                    }
                    .addEventListener(
                        object : StackedAlertDialogBuilder.EventListener() {
                            override fun onButtonClicked(position: Int) {
                                when (LaunchInExternalAppOptions.getOptionFromPosition(position)) {
                                    LaunchInExternalAppOptions.OPEN -> {
                                        runCatching {
                                            onClick()
                                        }.onFailure { exception ->
                                            logcat(ERROR) { "Failed to launch external app: ${exception.asLog()}" }
                                            showToast(R.string.unableToOpenLink)
                                        }
                                    }

                                    LaunchInExternalAppOptions.CLOSE_TAB -> {
                                        launch {
                                            viewModel.closeCurrentTab()
                                            destroyWebView()
                                        }
                                    }

                                    LaunchInExternalAppOptions.CANCEL -> {} // no-op
                                }
                            }
                        },
                    ).build()
            alertDialog!!.show()
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        if (requestCode == REQUEST_CODE_CHOOSE_FILE) {
            handleFileUploadResult(resultCode, data)
        }
    }

    private fun handleFileUploadResult(
        resultCode: Int,
        intent: Intent?,
    ) {
        if (resultCode != RESULT_OK || intent == null) {
            logcat(INFO) { "Received resultCode $resultCode (or received null intent) indicating user did not select any files" }
            pendingUploadTask?.onReceiveValue(null)
            return
        }

        val uris = fileChooserIntentBuilder.extractSelectedFileUris(intent)
        pendingUploadTask?.onReceiveValue(uris)
    }

    private fun showToast(
        @StringRes messageId: Int,
        length: Int = Toast.LENGTH_LONG,
    ) {
        Toast.makeText(context?.applicationContext, messageId, length).show()
    }

    private fun showAuthenticationDialog(request: BasicAuthenticationRequest) {
        if (!isActiveCustomTab() && !isActiveTab) {
            logcat(VERBOSE) { "Will not launch a dialog for an inactive tab" }
            return
        }

        val authDialogBinding = HttpAuthenticationBinding.inflate(layoutInflater)
        authDialogBinding.httpAuthInformationText.text = getString(R.string.authenticationDialogMessage, request.site)
        CustomAlertDialogBuilder(requireActivity())
            .setPositiveButton(R.string.authenticationDialogPositiveButton)
            .setNegativeButton(R.string.authenticationDialogNegativeButton)
            .setView(authDialogBinding)
            .addEventListener(
                object : CustomAlertDialogBuilder.EventListener() {
                    override fun onPositiveButtonClicked() {
                        viewModel.handleAuthentication(
                            request,
                            BasicAuthenticationCredentials(
                                username = authDialogBinding.usernameInput.text,
                                password = authDialogBinding.passwordInput.text,
                            ),
                        )
                    }

                    override fun onNegativeButtonClicked() {
                        viewModel.cancelAuthentication(request)
                    }

                    override fun onDialogShown() {
                        authDialogBinding.usernameInput.showKeyboardDelayed()
                    }
                },
            ).show()
    }

    private fun saveBasicAuthCredentials(
        request: BasicAuthenticationRequest,
        credentials: BasicAuthenticationCredentials,
    ) {
        webView?.let {
            webViewHttpAuthStore.setHttpAuthUsernamePassword(
                it,
                host = request.host,
                realm = request.realm,
                username = credentials.username,
                password = credentials.password,
            )
        }
    }

    private fun configureAutoComplete() {
        val context = context ?: return
        binding.autoCompleteSuggestionsList.layoutManager = LinearLayoutManager(context)
        autoCompleteSuggestionsAdapter =
            BrowserAutoCompleteSuggestionsAdapter(
                immediateSearchClickListener = {
                    nativeInputManager.hideNativeInput(animate = false, isNavigation = true)
                    viewModel.userSelectedAutocomplete(it)
                },
                editableSearchClickListener = {
                    viewModel.onUserSelectedToEditQuery(it.phrase)
                },
                autoCompleteDeleteClickListener = {
                    storeAutocompletePosition()
                    viewModel.onUserRequestedToDeleteAutocompleteItem(it)
                },
                omnibarType = settingsDataStore.omnibarType,
            )
        binding.autoCompleteSuggestionsList.adapter = autoCompleteSuggestionsAdapter
        viewLifecycleOwner.lifecycleScope.launch {
            autoCompleteSuggestionsAdapter.setDeleteButtonVisible(viewModel.isAutocompleteHistoryDeleteButtonEnabled())
            autoCompleteSuggestionsAdapter.setAskDuckAiHighlightEnabled(viewModel.isAskDuckAiSuggestionHighlightEnabled())
        }
        binding.autoCompleteSuggestionsList.removeOnScrollListener(autoCompleteKeyboardDismissScrollListener)
        binding.autoCompleteSuggestionsList.addOnScrollListener(
            autoCompleteKeyboardDismissScrollListener,
        )
    }

    private fun configureNewTab() {
        binding.focusedView.setOnScrollChangeListener {
            hideKeyboardRetainFocus()
        }

        if (!androidBrowserConfigFeature.showNTPAfterIdleReturn().isEnabled()) {
            newTabReturnHatchView.gone()
        }

        newTabReturnHatchView.setHatchListener(
            object : NewTabReturnHatchView.HatchListener {
                override fun onHatchPressed() {
                    hideKeyboard()
                    ntpAfterIdleManager.onReturnToPageTapped()
                    if (newTabReturnHatchView.isDuckChat) {
                        duckChat.reportDuckChatEntry(DuckChatEntryPoint.RETURN_TO_CHAT_CARD, opensNewTab = false, hasPrompt = false)
                    }
                    viewLifecycleOwner.lifecycleScope.launch {
                        viewModel.returnToHatch(
                            tabId,
                            newTabReturnHatchView.targetMode,
                            newTabReturnHatchView.tabId,
                        ) { targetMode, targetTabId ->
                            browserActivity?.openExistingTabInMode(
                                targetMode,
                                targetTabId,
                                BrowserModeSwitchSource.ESCAPE_HATCH,
                            )
                        }
                    }
                }

                override fun onIdleReturnSettled() {
                    browserActivity?.onIdleReturnHatchSettled(tabId)
                }

                override fun onTabClosed(
                    tabId: String,
                    onUndo: () -> Unit,
                    onCommit: () -> Unit,
                ) {
                    browserActivity?.showUndoableSnackbar(
                        message = getString(com.duckduckgo.browser.ui.R.string.newTabReturnHatchTabClosed),
                        actionLabel = getString(com.duckduckgo.browser.ui.R.string.newTabReturnHatchUndo),
                        onAction = onUndo,
                        onDismiss = onCommit,
                    )
                }

                override fun onBurnTabPressed() {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val dialog = fireDialogProvider.createFireDialog(FireDialogOrigin.Hatch(newTabReturnHatchView.tabId))
                        dialog.show(parentFragmentManager)
                    }
                }

                override fun onAfterInactivityPressed() {
                    globalActivityStarter.start(requireContext(), ShowOnAppLaunchScreenNoParams, requireContext().fadeTransitionConfig())
                }
            },
        )
    }

    private fun configureFindInPage() {
        omnibar.configureFindInPage(
            object : FindInPageListener {
                override fun onFocusChanged(
                    hasFocus: Boolean,
                    query: String,
                ) {
                    if (hasFocus && query != viewModel.findInPageViewState.value?.searchTerm) {
                        onFindInPageInputChanged(query)
                    }
                }

                override fun onPreviousSearchItemPressed() {
                    onFindInPagePreviousTermPressed()
                }

                override fun onNextSearchItemPressed() {
                    onFindInPageNextTermPressed()
                }

                override fun onClosePressed() {
                    onFindInPageDismissed()
                }

                override fun onFindInPageTextChanged(query: String) {
                    onFindInPageInputChanged(query)
                }
            },
            isIncognitoKeyboardEnabled = { incognitoKeyboard.shouldRequestIncognitoKeyboard(browserMode) },
        )
    }

    private fun setChatMenuItemText(@IdRes itemId: Int, @StringRes textRes: Int) {
        chatMenuPopup.contentView.findViewById<PopupMenuItemView>(itemId).setPrimaryText(getString(textRes))
    }

    private fun configureItemPressedListener() {
        omnibar.configureItemPressedListeners(
            object : ItemPressedListener {
                override fun onTabsButtonPressed() {
                    this@BrowserTabFragment.onTabsButtonPressed()
                }

                override fun onTabsButtonLongPressed(): Boolean {
                    return this@BrowserTabFragment.onTabsButtonLongPressed()
                }

                override fun onFireButtonPressed() {
                    this@BrowserTabFragment.onFireButtonPressed()
                }

                override fun onPlusButtonPressed(anchor: View) {
                    val activity = activity ?: return
                    val plusMenuUpdateEnabled = tabManagerFeatureFlags.duckAiPlusMenuUpdate().isEnabled()
                    chatMenuPopup.contentView
                        .findViewById<View>(com.duckduckgo.duckchat.impl.R.id.chatMenuPopupHeader)
                        .isVisible = plusMenuUpdateEnabled
                    chatMenuPopup.contentView
                        .findViewById<View>(com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewFireTab)
                        .isVisible = !plusMenuUpdateEnabled && fireModeAvailability.isAvailable()
                    val nativeSidebarEnabled = duckAiFeatureState.nativeDuckAiSidebar.value
                    chatMenuPopup.contentView
                        .findViewById<View>(com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewImage)
                        .isVisible = nativeSidebarEnabled
                    setChatMenuItemText(
                        com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewChat,
                        if (plusMenuUpdateEnabled) {
                            com.duckduckgo.browser.ui.R.string.chatMenuPopupChat
                        } else {
                            com.duckduckgo.browser.ui.R.string.browserMenuNewChat
                        },
                    )
                    setChatMenuItemText(
                        com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewVoiceChat,
                        if (plusMenuUpdateEnabled) {
                            com.duckduckgo.duckchat.impl.R.string.duckAiVoiceChatVisibilitySetting
                        } else {
                            com.duckduckgo.browser.ui.R.string.chatMenuPopupNewVoiceChat
                        },
                    )
                    setChatMenuItemText(
                        com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewImage,
                        if (plusMenuUpdateEnabled) {
                            com.duckduckgo.browser.ui.R.string.chatMenuPopupImage
                        } else {
                            com.duckduckgo.browser.ui.R.string.chatMenuPopupNewImage
                        },
                    )
                    setChatMenuItemText(
                        com.duckduckgo.duckchat.impl.R.id.chatMenuPopupNewTab,
                        if (plusMenuUpdateEnabled) {
                            com.duckduckgo.mobile.android.R.string.search
                        } else {
                            com.duckduckgo.browser.ui.R.string.chatMenuPopupNewTab
                        },
                    )
                    chatMenuPopup.showAnchoredView(activity, binding.rootView, anchor)
                }

                override fun onBrowserMenuPressed() {
                    onBrowserMenuButtonPressed()
                }

                override fun onPrivacyShieldPressed() {
                    onOmnibarPrivacyShieldButtonPressed()
                }

                override fun onCustomTabClosePressed() {
                    onOmnibarCustomTabClosed()
                }

                override fun onCustomTabPrivacyDashboardPressed() {
                    onOmnibarCustomTabPrivacyDashboardPressed()
                }

                override fun onVoiceSearchPressed() {
                    onOmnibarVoiceSearchPressed()
                }

                override fun onDuckChatButtonPressed(anchor: View) {
                    duckChatButtonAnchor = anchor
                    val isNtp = omnibar.viewMode == ViewMode.NewTab
                    viewModel.onDuckChatOmnibarButtonClicked(query = omnibar.getText(), isNtp = isNtp)
                }

                override fun onDuckAISidebarButtonPressed() {
                    pixel.fire(DuckChatPixelName.DUCK_CHAT_OMNIBAR_SIDEBAR_TAPPED)
                    viewModel.onDuckChatSidebarButtonPressed()
                }

                override fun onDuckAiBackButtonPressed() {
                    browserActivity?.openSearchNewTabPage()
                }
            },
        )
    }

    fun launchContextualDuckAi(textSelection: String? = null) {
        viewLifecycleOwner.lifecycleScope.launch(dispatchers.main()) {
            duckChatContextual.launch(tabId, webView?.url, webView, textSelection) { showDuckChatContextualSheet(tabId) }
        }
    }

    private fun showDuckChatContextualSheet(tabId: String) {
        binding.duckAiContextualFragmentContainer.show()
        viewModel.onDuckAiContextualSheetVisibilityChanged(true)

        setupContextualSheetHeightSync()

        duckAiContextualFragment?.let { fragment ->
            openExistingContextualFragment(fragment)
        } ?: run {
            createNewContextualFragment(tabId)
        }

        reactToDuckChatContextualSheetResult()
        ensureBrowserIsCompatibleWithContextualSheetState()

        omnibar.setExpanded(false)
    }

    private fun createNewContextualFragment(tabId: String) {
        logcat { "Duck.ai Contextual: createNewContextualFragment" }
        val fragment = duckChatContextual.createChatSurface(tabId)

        duckAiContextualFragment = fragment
        val transaction = childFragmentManager.beginTransaction()
        transaction.replace(binding.duckAiContextualFragmentContainer.id, fragment)
        transaction.commit()

        val bottomSheetBehavior = BottomSheetBehavior.from(binding.duckAiContextualFragmentContainer)
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN
    }

    private fun openExistingContextualFragment(fragment: Fragment) {
        logcat { "Duck.ai Contextual: openExistingContextualFragment" }
        val transaction = childFragmentManager.beginTransaction()
        transaction.show(fragment)
        transaction.commit()

        sharedContextualViewModel.onReloadChatRequested()
    }

    private fun reactToDuckChatContextualSheetResult() {
        childFragmentManager.setFragmentResultListener(DuckChatContextual.RESULT_KEY, viewLifecycleOwner) { _, bundle ->
            val contextualChatUrl = bundle.getString(DuckChatContextual.RESULT_URL)
            // The sheet stays until the new tab replaces this one, so the page behind it doesn't show while the tab opens.
            // While it waits, another full-screen tap would open a second tab.
            if (contextualChatUrl != null && !removeContextualSheetWhenHidden) {
                // Outside BrowserActivity (a custom tab) no tab opens here to hide this one, so the sheet hides directly.
                if (browserActivity == null) removeDuckChatContextualSheet() else removeContextualSheetWhenHidden = true
                viewModel.openLinkInNewTab(contextualChatUrl.toUri())
            }
        }
    }

    private fun removeContextualSheetIfWaitingForHide() {
        if (!removeContextualSheetWhenHidden) return
        removeContextualSheetWhenHidden = false
        removeDuckChatContextualSheet()
    }

    private fun ensureBrowserIsCompatibleWithContextualSheetState() {
        val bottomSheetBehavior = BottomSheetBehavior.from(binding.duckAiContextualFragmentContainer)
        contextualSheetBottomSheetCallback?.let { bottomSheetBehavior.removeBottomSheetCallback(it) }
        val callback =
            contextualSheetBottomSheetCallback ?: object : BottomSheetBehavior.BottomSheetCallback() {
                override fun onStateChanged(
                    bottomSheet: View,
                    newState: Int,
                ) {
                    if (newState == BottomSheetBehavior.STATE_HIDDEN) {
                        omnibar.setExpanded(true)
                        binding.duckAiContextualFragmentContainer.gone()
                        viewModel.onDuckAiContextualSheetVisibilityChanged(false)
                        hideKeyboard()
                        browserActivity?.onEditModeChanged(false)
                    }
                    if (newState == BottomSheetBehavior.STATE_HALF_EXPANDED || newState == BottomSheetBehavior.STATE_EXPANDED) {
                        browserActivity?.onEditModeChanged(true)
                    }
                }

                override fun onSlide(
                    bottomSheet: View,
                    slideOffset: Float,
                ) {
                }
            }.also { contextualSheetBottomSheetCallback = it }
        bottomSheetBehavior.addBottomSheetCallback(callback)
    }

    private fun removeDuckChatContextualSheet() {
        viewModel.onDuckAiContextualSheetVisibilityChanged(false)
        duckAiContextualFragment?.let { fragment ->
            val transaction = childFragmentManager.beginTransaction()
            transaction.remove(fragment)
            transaction.commit()
        }
        duckAiContextualFragment = null
    }

    private fun configureOmnibarTextInput() {
        omnibar.addTextListener(
            object : TextListener {
                override fun onTrackersCountFinished() {
                    // no-op
                }

                override fun onAdBlockingAnimationSuppressed() {
                    viewModel.onAdBlockingAnimationSuppressed()
                }
            },
        )
    }

    private fun onFindInPageDismissed() {
        viewModel.dismissFindInView()
    }

    private fun onFindInPageNextTermPressed() {
        webView?.findNext(true)
    }

    private fun onFindInPagePreviousTermPressed() {
        webView?.findNext(false)
    }

    private fun onFindInPageInputChanged(query: String) {
        viewModel.userFindingInPage(query)
    }

    private fun userEnteredQuery(query: String) {
        viewModel.onUserSubmittedQuery(query)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        binding.daxDialogOnboardingCtaContent.layoutTransition = LayoutTransition()
        binding.daxDialogOnboardingCtaContent.layoutTransition.enableTransitionType(LayoutTransition.CHANGING)

        if (swipingTabsFeature.isEnabled) {
            binding.daxDialogOnboardingCtaContent.layoutTransition.setAnimateParentHierarchy(false)
        }

        val webViewLayout = R.layout.include_duckduckgo_browser_webview
        webView =
            layoutInflater
                .inflate(
                    webViewLayout,
                    binding.webViewContainer,
                    true,
                ).findViewById<DuckDuckGoWebView>(R.id.browserWebView)

        webView?.let {
            val bindResult = webViewModeInitializer.bind(it, browserMode)
            if (bindResult.isFailure) {
                if (browserMode != BrowserMode.REGULAR) {
                    bindResult.exceptionOrNull()?.message?.let { message ->
                        logcat(ERROR) { message }
                    }
                    this.closeCurrentTab()
                    destroyWebView()
                    return
                }
            }

            pageTranslation.attach(tabId, it)

            it.webViewClient = webViewClient
            it.webChromeClient = webChromeClient
            MainFrameCommitNavigationClient.install(it, viewModel::onMainFrameCommitted)
            it.clearSslPreferences()

            it.settings.apply {
                clientBrandHintProvider.setDefault(this)
                webViewClient.clientProvider = clientBrandHintProvider
                userAgentString = userAgentProvider.userAgent()
                javaScriptEnabled = true
                domStorageEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                javaScriptCanOpenWindowsAutomatically = appBuildConfig.isTest // only allow when running tests
                setSupportMultipleWindows(true)
                setSupportZoom(true)
                if (accessibilitySettingsDataStore.overrideSystemFontSize) {
                    textZoom = accessibilitySettingsDataStore.fontSize.toInt()
                }
                setAlgorithmicDarkeningAllowed(this)
            }

            lifecycleScope.launch {
                val stripImeInsets = withContext(dispatchers.io()) { androidBrowserConfigFeature.stripWebViewImeInsets().isEnabled() }
                it.setStripImeInsetsEnabled(stripImeInsets)
            }

            it.setDownloadListener { url, _, contentDisposition, mimeType, _ ->
                webViewClient.onDownloadStarted()
                lifecycleScope.launch(dispatchers.main()) {
                    viewModel.requestFileDownload(it, url, contentDisposition, mimeType, true, isBlobDownloadWebViewFeatureEnabled(it))
                }
            }

            it.setOnTouchListener { webView, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        isWebViewGestureInProgress = true
                        lastTouchX = event.x
                        lastTouchY = event.y
                        browserInteractionsPlugins.getPlugins().forEach { it.onWebViewEngaged() }
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isWebViewGestureInProgress = false
                    }
                }

                dismissAppLinkSnackBar()
                false
            }
            it.setOnScrollChangeListener { v, _, _, _, _ ->
                if (!v.canScrollVertically(-1) && !isWebViewGestureInProgress) {
                    // Automatically expand the omnibar when the web view is at the top, but only if the user isn't actively scrolling.
                    // Expanding the omnibar changes the web view's offset, which could otherwise be misinterpreted by the framework
                    // as a fling gesture in the opposite direction and cause unintended content shifting.
                    omnibar.setExpanded(true)
                }
            }

            it.setEnableSwipeRefreshCallback { enable ->
                binding.swipeRefreshContainer?.isEnabled = enable
            }
            it.setBottomPullListener(swipeUpNewChatListener)

            registerForContextMenu(it)

            it.setOnLongClickListener { _ ->
                showFireModeLongPressMenuIfAvailable()
            }

            it.setFindListener(this)
            loginDetector.addLoginDetection(it) { viewModel.loginDetected() }
            emailInjector.addJsInterface(
                it,
                onSignedInEmailProtectionPromptShown = { viewModel.showEmailProtectionChooseEmailPrompt() },
                onInContextEmailProtectionSignupPromptShown = { showNativeInContextEmailProtectionSignupPrompt() },
            )
            webViewListenerRegistration.track(
                configureWebViewForBlobDownload(it),
                configureWebViewForClipboard(it),
                lifecycleScope.launch {
                    webViewCompatTestHelper.configureWebViewForWebViewCompatTest(
                        it,
                        isBlobDownloadWebViewFeatureEnabled(it),
                    )
                },
            )
            configureWebViewForAutofill(it)
            printInjector.addJsInterface(it) { viewModel.printFromWebView() }
            autoconsent.addJsInterface(it, autoconsentCallback)
            contentScopeScripts.register(
                it,
                object : JsMessageCallback() {
                    override fun process(
                        featureName: String,
                        method: String,
                        id: String?,
                        data: JSONObject?,
                    ) {
                        viewModel.processJsCallbackMessage(featureName, method, id, data, isActiveCustomTab(), context = requireActivity()) {
                            it.url
                        }
                    }
                },
            )
            duckPlayerScripts.register(
                it,
                object : JsMessageCallback() {
                    override fun process(
                        featureName: String,
                        method: String,
                        id: String?,
                        data: JSONObject?,
                    ) {
                        viewModel.processJsCallbackMessage(featureName, method, id, data, isActiveCustomTab()) {
                            it.url
                        }
                    }
                },
            )
        }

        WebView.setWebContentsDebuggingEnabled(webContentDebugging.isEnabled())

        lifecycleScope.launch {
            webView?.let { passkeyInitializer.configurePasskeySupport(it) }
        }
    }

    private fun screenLock(data: JsCallbackData) {
        val returnData = jsOrientationHandler.updateOrientation(data, this)
        contentScopeScripts.onResponse(returnData)
    }

    private fun webViewCompatScreenLock(
        data: JsCallbackData,
        onResponse: suspend (JSONObject) -> Unit,
    ) {
        val returnData = jsOrientationHandler.updateOrientation(data, this)
        lifecycleScope.launch {
            onResponse(returnData.params)
        }
    }

    private fun screenUnlock() {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private fun uiLockChanged(locked: Boolean) {
        omnibar.isUiLocked = locked
        if (locked) {
            omnibar.setExpanded(true)
        }
        webView?.setContentAllowsSwipeToRefresh(!locked)
    }

    private fun showFaviconsPrompt() {
        val faviconPrompt =
            FaviconPromptSheet
                .Builder(requireContext())
                .addEventListener(
                    object : FaviconPromptSheet.EventListener() {
                        override fun onFaviconsFetchingPromptDismissed(fetchingEnabled: Boolean) {
                            viewModel.onFaviconsFetchingEnabled(fetchingEnabled)
                        }
                    },
                )
        faviconPrompt.show()
    }

    private fun hideOnboardingDaxDialog(onboardingCta: ContextualDaxDialogCta) {
        onboardingCta.hideOnboardingCta(binding)
    }

    private fun hideBrokenSitePromptCta(brokenSitePromptDialogCta: BrokenSitePromptDialogCta) {
        brokenSitePromptDialogCta.hideOnboardingCta(binding)
    }

    private fun hideOnboardingDaxBubbleCta(cta: DaxBubbleCta?) {
        hideDaxBubbleCta(cta)
        renderer.showNewTab()
    }

    private fun hideDaxBubbleCta(cta: DaxBubbleCta?) {
        (cta as? DaxBubbleCta)?.cancelRunningAnimations()
        renderer.removeBrandDesignFitListener()
        newBrowserTab.browserBackground.setImageResource(0)
        val wasBrandDesign = newBrowserTab.rebrandBrowserBackground.isVisible
        newBrowserTab.rebrandBrowserBackground.apply {
            setImageResource(0)
            gone()
        }
        if (wasBrandDesign) {
            newBrowserTab.newTabLayout.setBackgroundColor(0)
        }
        daxDialogIntroBubble.root.gone()
        brandDesignDialogScrollView.gone()
    }

    private fun hideIfDaxBubble(cta: Cta?) {
        if (cta is DaxBubbleCta) hideDaxBubbleCta(cta)
    }

    @SuppressLint("AddDocumentStartJavaScriptUsage")
    private fun configureWebViewForBlobDownload(webView: DuckDuckGoWebView): Job {
        return lifecycleScope.launch(dispatchers.main()) {
            if (isBlobDownloadWebViewFeatureEnabled(webView)) {
                val webViewCompatUsesBlobDownloadsMessageListener = webViewCompatTestHelper.useBlobDownloadsMessageListener()

                val script = if (!webViewCompatUsesBlobDownloadsMessageListener) {
                    blobDownloadScript()
                } else {
                    webViewCompatTestHelper.blobDownloadScriptForWebViewCompatTest()
                }
                WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))

                webViewCompatWrapper.addWebMessageListener(
                    webView,
                    "ddgBlobDownloadObj",
                    setOf("*"),
                    object : WebViewCompat.WebMessageListener {
                        override fun onPostMessage(
                            view: WebView,
                            message: WebMessageCompat,
                            sourceOrigin: Uri,
                            isMainFrame: Boolean,
                            replyProxy: JavaScriptReplyProxy,
                        ) {
                            if (message.data?.startsWith("data:") == true) {
                                requestFileDownload(message.data!!, null, "", true)
                            } else if (message.data?.startsWith("Ping:") == true) {
                                val locationRef =
                                    message.data
                                        .toString()
                                        .encode()
                                        .md5()
                                        .toString()
                                viewModel.saveReplyProxyForBlobDownload(sourceOrigin.toString(), replyProxy, locationRef)
                            } else if (webViewCompatUsesBlobDownloadsMessageListener && message.data?.startsWith("webViewCompat") == true) {
                                lifecycleScope.launch {
                                    webViewCompatTestHelper.handleWebViewCompatMessage(
                                        message = message,
                                        replyProxy = replyProxy,
                                        isMainFrame = isMainFrame,
                                    )
                                }
                            }
                        }
                    },
                )
            } else {
                blobConverterInjector.addJsInterface(webView) { url, mimeType ->
                    viewModel.requestFileDownload(
                        webView = webView,
                        url = url,
                        contentDisposition = null,
                        mimeType = mimeType,
                        requestUserConfirmation = true,
                        isBlobDownloadWebViewFeatureEnabled = false,
                    )
                }
            }
        }
    }

    private fun blobDownloadScript(): String {
        val script =
            """
            window.__url_to_blob_collection = {};

            const original_createObjectURL = URL.createObjectURL;

            URL.createObjectURL = function () {
                const blob = arguments[0];
                const url = original_createObjectURL.call(this, ...arguments);
                if (blob instanceof Blob) {
                    __url_to_blob_collection[url] = blob;
                }
                return url;
            }

            function blobToBase64DataUrl(blob) {
                return new Promise((resolve, reject) => {
                    const reader = new FileReader();
                    reader.onloadend = function() {
                        resolve(reader.result);
                    }
                    reader.onerror = function() {
                        reject(new Error('Failed to read Blob object'));
                    }
                    reader.readAsDataURL(blob);
                });
            }

            const pingMessage = 'Ping:' + window.location.href
            ddgBlobDownloadObj.postMessage(pingMessage)

            ddgBlobDownloadObj.onmessage = function(event) {
                if (event.data.startsWith('blob:')) {
                    const blob = window.__url_to_blob_collection[event.data];
                    if (blob) {
                        blobToBase64DataUrl(blob).then((dataUrl) => {
                            ddgBlobDownloadObj.postMessage(dataUrl);
                        });
                    }
                }
            }
            """.trimIndent()

        return script
    }

    private suspend fun isBlobDownloadWebViewFeatureEnabled(webView: DuckDuckGoWebView): Boolean =
        withContext(dispatchers.io()) { webViewBlobDownloadFeature.self().isEnabled() } &&
            webViewCapabilityChecker.isSupported(WebViewCapability.WebMessageListener) &&
            webViewCapabilityChecker.isSupported(WebViewCapability.DocumentStartJavaScript)

    private fun configureWebViewForClipboard(webView: DuckDuckGoWebView): Job {
        return lifecycleScope.launch(dispatchers.main()) {
            clipboardImageInjector.configureWebViewForClipboard(webView)
        }
    }

    private fun configureWebViewForAutofill(it: DuckDuckGoWebView) {
        it.setSystemAutofillCallback {
            systemAutofillEngagement.onSystemAutofillEvent()
        }

        browserAutofill.addJsInterface(it, autofillCallback, this, null, tabId, browserMode)

        autofillFragmentResultListeners.getPlugins().forEach { plugin ->
            setFragmentResultListener(plugin.resultKey(tabId)) { _, result ->
                context?.let {
                    lifecycleScope.launch {
                        plugin.processResult(
                            result = result,
                            context = it,
                            tabId = tabId,
                            fragment = this@BrowserTabFragment,
                            autofillCallback = this@BrowserTabFragment,
                            webView = webView,
                        )
                    }
                }
            }
        }
    }

    private fun injectAutofillCredentials(
        url: String,
        credentials: LoginCredentials?,
    ) {
        webView?.let {
            if (it.url != url) {
                logcat(WARN) { "WebView url has changed since autofill request; bailing" }
                return
            }
            browserAutofill.injectCredentials(credentials)
        }
    }

    private fun acceptGeneratedPassword(url: String) {
        webView?.let {
            if (it.url != url) {
                logcat(WARN) { "WebView url has changed since autofill request; bailing" }
                return
            }
            browserAutofill.acceptGeneratedPassword()
        }
    }

    private fun rejectGeneratedPassword(url: String) {
        webView?.let {
            if (it.url != url) {
                logcat(WARN) { "WebView url has changed since autofill request; bailing" }
                return
            }
            browserAutofill.rejectGeneratedPassword()
        }
    }

    private fun showAutofillDialogSaveCredentials(
        currentUrl: String,
        credentials: LoginCredentials,
    ) {
        val dialog = credentialAutofillDialogFactory.autofillSavingCredentialsDialog(currentUrl, credentials, tabId)
        showDialogHidingPrevious(dialog, CredentialSavePickerDialog.TAG)
    }

    private fun showAutofillDialogUpdatePassword(
        currentUrl: String,
        credentials: LoginCredentials,
    ) {
        val dialog = credentialAutofillDialogFactory.autofillSavingUpdatePasswordDialog(currentUrl, credentials, tabId)
        showDialogHidingPrevious(dialog, CredentialUpdateExistingCredentialsDialog.TAG)
    }

    private fun showAutofillDialogUpdateUsername(
        currentUrl: String,
        credentials: LoginCredentials,
    ) {
        val dialog = credentialAutofillDialogFactory.autofillSavingUpdateUsernameDialog(currentUrl, credentials, tabId)
        showDialogHidingPrevious(dialog, CredentialUpdateExistingCredentialsDialog.TAG)
    }

    private fun showAuthenticationSavedOrUpdatedSnackbar(
        loginCredentials: LoginCredentials,
        @StringRes messageResourceId: Int,
        includeShortcutToViewCredential: Boolean,
        delay: Long = 200,
    ) {
        lifecycleScope.launch(dispatchers.main()) {
            delay(delay)
            val snackbar = binding.browserLayout.makeSnackbarWithNoBottomInset(messageResourceId, Snackbar.LENGTH_LONG)
            if (includeShortcutToViewCredential) {
                snackbar.setAction(R.string.autofillSnackbarAction) {
                    context?.let {
                        val screen =
                            AutofillPasswordsManagementViewCredential(
                                loginCredentials = loginCredentials,
                                source = AutofillScreenLaunchSource.BrowserSnackbar,
                            )
                        globalActivityStarter.start(it, screen)
                    }
                }
            }
            snackbar.show()
        }
    }

    private fun launchAutofillManagementScreen(privacyProtectionEnabled: Boolean) {
        val screen =
            AutofillPasswordsManagementScreenWithSuggestions(
                currentUrl = webView?.url,
                source = AutofillScreenLaunchSource.BrowserOverflow,
                privacyProtectionEnabled = privacyProtectionEnabled,
            )
        globalActivityStarter.start(requireContext(), screen)
    }

    private fun showDialogHidingPrevious(
        dialog: DialogFragment,
        tag: String,
        requiredUrl: String? = null,
    ) {
        // want to ensure lifecycle is at least resumed before attempting to show dialog
        lifecycleScope.launchWhenResumed {
            hideDialogWithTag(tag)

            val currentUrl = webView?.url
            val urlMatch = requiredUrl == null || requiredUrl == currentUrl
            if ((isActiveCustomTab() || isActiveTab) && urlMatch) {
                logcat(INFO) { "Showing dialog ($tag), hidden=$isHidden, requiredUrl=$requiredUrl, currentUrl=$currentUrl, tabId=$tabId" }
                dialog.show(childFragmentManager, tag)
            } else {
                logcat(WARN) { "Not showing dialog ($tag), hidden=$isHidden, requiredUrl=$requiredUrl, currentUrl=$currentUrl, tabId=$tabId" }
            }
        }
    }

    private fun hideDialogWithTag(tag: String) {
        childFragmentManager.findFragmentByTag(tag)?.let {
            logcat(INFO) { "Found existing dialog for $tag; removing it now" }
            if (it is DaxDialog) {
                it.setDaxDialogListener(null) // Avoids calling onDaxDialogDismiss()
            }
            childFragmentManager.commitNow(allowStateLoss = true) { remove(it) }
        }
    }

    private fun showDialogIfNotExist(
        dialog: DialogFragment,
        tag: String,
    ) {
        childFragmentManager.findFragmentByTag(tag)?.let {
            return
        }
        dialog.show(childFragmentManager, tag)
    }

    private fun configureSwipeRefresh() {
        val metrics = resources.displayMetrics
        val distanceToTrigger = (DEFAULT_CIRCLE_TARGET_TIMES_1_5 * metrics.density).toInt()
        binding.swipeRefreshContainer.setDistanceToTriggerSync(distanceToTrigger)
        binding.swipeRefreshContainer.setColorSchemeColors(
            requireContext().getColorFromAttr(com.duckduckgo.mobile.android.R.attr.daxColorOmnibarAccent),
        )

        binding.swipeRefreshContainer.setOnRefreshListener {
            onRefreshRequested()
            viewModel.handlePullToRefreshAction()
        }

        binding.swipeRefreshContainer.setCanChildScrollUpCallback {
            voiceActiveOnThisTab || (webView?.canScrollVertically(-1) ?: false)
        }

        // avoids progressView from showing under toolbar
        binding.swipeRefreshContainer.progressViewStartOffset -= 15

        duckChat.activeVoiceChatSessions
            .map { tabId in it }
            .distinctUntilChanged()
            .flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .onEach { voiceActiveOnThisTab = it }
            .launchIn(viewLifecycleOwner.lifecycleScope)
    }

    private fun configureSwipeUpNewChat() {
        viewLifecycleOwner.lifecycleScope.launch {
            isSwipeUpNewChatEnabled = withContext(dispatchers.io()) { swipeUpNewChatFeature.self().isEnabled() }
        }
    }

    @Suppress("NewApi") // This API and the behaviour described only apply to apps with targetSdkVersion ≥ TIRAMISU.
    private fun setAlgorithmicDarkeningAllowed(settings: WebSettings) {
        // https://developer.android.com/reference/androidx/webkit/WebSettingsCompat#setAlgorithmicDarkeningAllowed(android.webkit.WebSettings,boolean)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, settingsDataStore.experimentalWebsiteDarkMode)
        }
    }

    override fun onCreateContextMenu(
        menu: ContextMenu,
        view: View,
        menuInfo: ContextMenu.ContextMenuInfo?,
    ) {
        webView?.safeHitTestResult?.let {
            val target = getLongPressTarget(it) ?: return
            lastLongPressUrl = target.url
            viewModel.userLongPressedInWebView(target, menu)
        }
    }

    /**
     * Use requestFocusNodeHref to get the a tag url for the touched image.
     */
    private fun getTargetUrlForImageSource(): String? {
        val handler = Handler()
        val message = handler.obtainMessage()

        webView?.requestFocusNodeHref(message)

        return message.data.getString(URL_BUNDLE_KEY)
    }

    private fun getLongPressTarget(hitTestResult: HitTestResult): LongPressTarget? {
        return when {
            hitTestResult.extra == null -> null
            hitTestResult.type == UNKNOWN_TYPE -> null
            hitTestResult.type == IMAGE_TYPE ->
                LongPressTarget(
                    url = hitTestResult.extra,
                    imageUrl = hitTestResult.extra,
                    type = hitTestResult.type,
                )

            hitTestResult.type == SRC_IMAGE_ANCHOR_TYPE ->
                LongPressTarget(
                    url = getTargetUrlForImageSource(),
                    imageUrl = hitTestResult.extra,
                    type = hitTestResult.type,
                )

            else -> LongPressTarget(
                url = hitTestResult.extra,
                type = hitTestResult.type,
            )
        }
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        if (this.isResumed) {
            if (item.itemId == WebViewLongPressHandler.CONTEXT_MENU_ID_COPY_TEXT) {
                copyLinkTextFromLongPress()
                return true
            }

            runCatching {
                webView?.safeHitTestResult?.let {
                    val target = getLongPressTarget(it)
                    if (target != null && viewModel.userSelectedItemFromLongPressMenu(target, item)) {
                        return true
                    }
                }
            }.onFailure { exception ->
                logcat(ERROR) { "Failed to get HitTestResult: ${exception.asLog()}" }
            }
        }
        return super.onContextItemSelected(item)
    }

    private fun copyLinkTextFromLongPress() {
        pixel.fire(AppPixelName.LONG_PRESS_COPY_LINK_TEXT)
        viewLifecycleOwner.lifecycleScope.launch {
            val text = extractLinkText()
            if (text.isNullOrEmpty()) {
                viewModel.onLinkTextCopyFailed()
            } else {
                val wasNotificationShown = clipboardInteractor.copyToClipboard(text, false)
                viewModel.onLinkTextCopied(wasNotificationShown)
            }
        }
    }

    /**
     * When Fire Mode is available, intercepts the WebView long-press and shows the branded
     * popup at the touch point, consuming the event so the native context menu is suppressed.
     * Returns false otherwise so the native [onCreateContextMenu] path runs unchanged.
     */
    private fun showFireModeLongPressMenuIfAvailable(): Boolean {
        if (!fireModeAvailability.isAvailable()) return false
        // Custom tabs keep the native context menu (which restricts open-in-tab actions); the
        // branded popup is for the main browser only.
        if (isActiveCustomTab()) return false
        val wv = webView ?: return false
        val target = runCatching { wv.safeHitTestResult?.let { getLongPressTarget(it) } }.getOrNull() ?: return false
        // Mirror WebViewLongPressHandler.isLinkSupported: only network/data URLs get a menu, so
        // tel:/mailto:/javascript: anchors fall through to native handling (which shows nothing) as before.
        if (!URLUtil.isNetworkUrl(target.url) && !URLUtil.isDataUrl(target.url)) return false
        val canAskAboutImage = canAskDuckAiAboutImageAt(target.imageUrl) && duckAiAskActions.canAskAboutImage()
        val config = longPressMenuConfigFor(target.type, browserMode == BrowserMode.FIRE, canAskAboutImage) ?: return false

        lastLongPressUrl = target.url

        val location = IntArray(2)
        wv.getLocationOnScreen(location)
        val screenX = location[0] + lastTouchX.toInt()
        val screenY = location[1] + lastTouchY.toInt()

        val shown = LongPressPopupMenu(
            layoutInflater = layoutInflater,
            target = target,
            isFireMode = browserMode == BrowserMode.FIRE,
            canAskAboutImage = canAskAboutImage,
            listener = longPressMenuListener,
        ).show(binding.rootView, screenX, screenY)
        if (shown) {
            // Parity with the native long-press menu, which fires LONG_PRESS when the menu is shown.
            pixel.fire(AppPixelName.LONG_PRESS, mapOf(PixelParameter.BROWSER_MODE to browserMode.name.lowercase()))
            config.askDuckAiTarget?.let { pixel.fire(AppPixelName.LONG_PRESS_ASK_DUCK_AI_SHOWN, it.pixelParams()) }
        }
        return shown
    }

    private val longPressMenuListener = object : LongPressPopupMenu.Listener {
        override fun onOpenInNewTab(url: String) = dispatchLongPress(AppPixelName.LONG_PRESS_NEW_TAB, RequiredAction.OpenInNewTab(url))
        override fun onOpenInFireTab(url: String) = dispatchLongPress(AppPixelName.LONG_PRESS_NEW_FIRE_TAB, RequiredAction.OpenInFireTab(url))
        override fun onOpenInBackgroundTab(url: String) =
            dispatchLongPress(AppPixelName.LONG_PRESS_NEW_BACKGROUND_TAB, RequiredAction.OpenInNewBackgroundTab(url))

        override fun onCopyLinkAddress(url: String) = dispatchLongPress(AppPixelName.LONG_PRESS_COPY_URL, RequiredAction.CopyLink(url))
        override fun onShareLink(url: String) = dispatchLongPress(AppPixelName.LONG_PRESS_SHARE, RequiredAction.ShareLink(url))
        override fun onDownloadImage(
            imageUrl: String,
        ) = dispatchLongPress(AppPixelName.LONG_PRESS_DOWNLOAD_IMAGE, RequiredAction.DownloadFile(imageUrl))

        override fun onOpenImageInNewTab(imageUrl: String) =
            dispatchLongPress(AppPixelName.LONG_PRESS_OPEN_IMAGE_IN_BACKGROUND_TAB, RequiredAction.OpenInNewBackgroundTab(imageUrl))

        override fun onAskDuckAi(imageUrl: String, target: AskDuckAiTarget) =
            dispatchLongPress(AppPixelName.LONG_PRESS_ASK_DUCK_AI_CLICKED, RequiredAction.AskDuckAiAboutImage(imageUrl), target.pixelParams())

        override fun onCopyLinkText() = copyLinkTextFromLongPress()
    }

    /**
     * Fires the per-row pixel and dispatches the action through the shared
     * [BrowserTabViewModel.onLongPressRequiredAction] path used by the native context menu. The
     * action already carries its target url/imageUrl, and the view model keys solely off the
     * [RequiredAction]; the [LongPressTarget] is a required-but-ignored parameter we reconstruct
     * from the action's url.
     */
    private fun dispatchLongPress(
        pixelName: AppPixelName,
        action: RequiredAction,
        rowParams: Map<String, String> = emptyMap(),
    ) {
        val params = when (pixelName) {
            AppPixelName.LONG_PRESS_NEW_TAB, AppPixelName.LONG_PRESS_NEW_FIRE_TAB, AppPixelName.LONG_PRESS_NEW_BACKGROUND_TAB ->
                mapOf(PixelParameter.BROWSER_MODE to browserMode.name.lowercase())
            else -> emptyMap()
        }
        pixel.fire(pixelName, params + rowParams)
        val actionUrl = when (action) {
            is RequiredAction.OpenInNewTab -> action.url
            is RequiredAction.OpenInFireTab -> action.url
            is RequiredAction.OpenInNewBackgroundTab -> action.url
            is RequiredAction.CopyLink -> action.url
            is RequiredAction.ShareLink -> action.url
            is RequiredAction.DownloadFile -> action.url
            is RequiredAction.AskDuckAiAboutImage -> action.url
            RequiredAction.None -> null
        }
        val target = LongPressTarget(url = actionUrl ?: lastLongPressUrl, type = HitTestResult.SRC_ANCHOR_TYPE)
        viewModel.onLongPressRequiredAction(target, action)
    }

    private suspend fun extractLinkText(): String? {
        val wv = webView ?: return null
        val density = wv.resources.displayMetrics.density.takeIf { it > 0f } ?: 1f
        val pageScale = wv.scale.takeIf { it > 0f } ?: 1f
        val escapedUrl = lastLongPressUrl
            ?.replace("\\", "\\\\")
            ?.replace("'", "\\'")
            ?.replace("\n", "\\n")
            ?.replace("\r", "\\r")
        val urlParam = if (escapedUrl != null) "'$escapedUrl'" else "null"
        return suspendCancellableCoroutine { continuation ->
            val js = String.format(Locale.US, JS_EXTRACT_LINK_TEXT, lastTouchX, lastTouchY, density, pageScale, urlParam)
            wv.evaluateJavascript(js) { result ->
                val text = decodeJavascriptStringResult(result)
                continuation.resume(text) { _, _, _ -> }
            }
        }
    }

    /** Decodes JSON-encoded string from [WebView.evaluateJavascript] (escapes quotes, newlines, etc.). */
    private fun decodeJavascriptStringResult(encoded: String?): String? {
        if (encoded == null) return null
        val trimmed = encoded.trim()
        if (trimmed.isEmpty() || trimmed == "null") return null
        return try {
            when (val value = JSONTokener(trimmed).nextValue()) {
                is String -> value.takeIf { it.isNotEmpty() }
                else -> null
            }
        } catch (_: Exception) {
            trimmed.trim('"').takeIf { it.isNotEmpty() && it != "null" }
        }
    }

    private fun savedSiteAdded(savedSiteChangedViewState: SavedSiteChangedViewState) {
        activity?.let { activity ->
            val dialog = bookmarkAddedConfirmationDialogFactory.create(activity, savedSiteChangedViewState.bookmarkFolder)
            dialog.addEventListener(
                object : BookmarkAddedConfirmationDialog.EventListener() {
                    override fun onFavoriteStateChangeClicked(isFavorited: Boolean) {
                        viewModel.onFavoriteMenuClicked()
                    }

                    override fun onEditBookmarkClicked() {
                        if (savedSiteChangedViewState.savedSite is Bookmark) {
                            pixel.fire(AppPixelName.ADD_BOOKMARK_CONFIRM_EDITED)
                            editSavedSite(
                                savedSiteChangedViewState.copy(
                                    savedSite = savedSiteChangedViewState.savedSite.copy(
                                        isFavorite = viewModel.browserViewState.value?.favorite != null,
                                    ),
                                ),
                            )
                        }
                    }
                },
            )
            dialog.show()
        }
    }

    private fun editSavedSite(savedSiteChangedViewState: SavedSiteChangedViewState) {
        val addBookmarkDialog =
            EditSavedSiteDialogFragment.instance(
                savedSiteChangedViewState.savedSite,
                savedSiteChangedViewState.bookmarkFolder?.id ?: SavedSitesNames.BOOKMARKS_ROOT,
                savedSiteChangedViewState.bookmarkFolder?.name,
            )
        addBookmarkDialog.show(childFragmentManager, ADD_SAVED_SITE_FRAGMENT_TAG)
        addBookmarkDialog.listener = viewModel
        addBookmarkDialog.deleteBookmarkListener = viewModel
    }

    private fun confirmDeleteSavedSite(
        savedSite: SavedSite,
        message: Spanned,
        onDeleteSnackbarDismissed: (SavedSite) -> Unit,
    ) {
        binding.rootView
            .makeSnackbarWithNoBottomInset(
                message,
                Snackbar.LENGTH_LONG,
            ).setAction(R.string.fireproofWebsiteSnackbarAction) {
                viewModel.undoDelete(savedSite)
            }.addCallback(
                object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    override fun onDismissed(
                        transientBottomBar: Snackbar?,
                        event: Int,
                    ) {
                        if (event != DISMISS_EVENT_ACTION) {
                            onDeleteSnackbarDismissed(savedSite)
                        }
                    }
                },
            ).show()
    }

    private fun fireproofWebsiteConfirmation(entity: FireproofWebsiteEntity) {
        binding.rootView
            .makeSnackbarWithNoBottomInset(
                HtmlCompat.fromHtml(getString(R.string.fireproofWebsiteSnackbarConfirmation, entity.website()), FROM_HTML_MODE_LEGACY),
                Snackbar.LENGTH_LONG,
            ).setAction(R.string.fireproofWebsiteSnackbarAction) {
                viewModel.onFireproofWebsiteSnackbarUndoClicked(entity)
            }.show()
    }

    private fun removeFireproofWebsiteConfirmation(entity: FireproofWebsiteEntity) {
        binding.rootView
            .makeSnackbarWithNoBottomInset(
                getString(R.string.fireproofDeleteConfirmationMessage),
                Snackbar.LENGTH_LONG,
            ).apply {
                setAction(R.string.fireproofWebsiteSnackbarAction) {
                    viewModel.onRemoveFireproofWebsiteSnackbarUndoClicked(entity)
                }
                show()
            }
    }

    private fun privacyProtectionEnabledConfirmation(domain: String) {
        binding.rootView
            .makeSnackbarWithNoBottomInset(
                HtmlCompat.fromHtml(getString(R.string.privacyProtectionEnabledConfirmationMessage, domain), FROM_HTML_MODE_LEGACY),
                Snackbar.LENGTH_LONG,
            ).show()
    }

    private fun privacyProtectionDisabledConfirmation(domain: String) {
        binding.rootView
            .makeSnackbarWithNoBottomInset(
                HtmlCompat.fromHtml(getString(R.string.privacyProtectionDisabledConfirmationMessage, domain), FROM_HTML_MODE_LEGACY),
                Snackbar.LENGTH_LONG,
            ).show()
    }

    private fun launchSharePageChooser(
        url: String,
        title: String,
    ) {
        val intent =
            Intent(Intent.ACTION_SEND).also {
                it.type = "text/plain"
                it.putExtra(Intent.EXTRA_TEXT, url)
                it.putExtra(Intent.EXTRA_SUBJECT, title)
                it.putExtra(Intent.EXTRA_TITLE, title)
            }
        try {
            startActivity(Intent.createChooser(intent, null))
        } catch (e: ActivityNotFoundException) {
            logcat(WARN) { "Activity not found: ${e.asLog()}" }
        }
    }

    private fun launchSharePromoRMFPageChooser(
        url: String,
        shareTitle: String,
    ) {
        val share =
            Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, url)
                putExtra(Intent.EXTRA_TITLE, shareTitle)
                type = "text/plain"
            }

        val pi = sharePromoLinkIntentFactory.pendingIntent(requireContext())
        try {
            startActivity(Intent.createChooser(share, null, pi.intentSender))
        } catch (e: ActivityNotFoundException) {
            logcat(WARN) { "Activity not found: ${e.asLog()}" }
        }
    }

    override fun onFindResultReceived(
        activeMatchOrdinal: Int,
        numberOfMatches: Int,
        isDoneCounting: Boolean,
    ) {
        viewModel.onFindResultsReceived(activeMatchOrdinal, numberOfMatches)
    }

    private fun hideKeyboard() {
        if (!isHidden) {
            logcat(VERBOSE) { "Keyboard now hiding" }
            hideKeyboard(omnibar.omnibarTextInput)
            binding.focusDummy.requestFocus()
        }
    }

    private fun hideKeyboardForChat() {
        if (!isHidden) {
            logcat(VERBOSE) { "Keyboard for chat now hiding" }
            activity?.currentFocus?.let {
                it.hideKeyboard()
                it.clearFocus()
            }
        }
    }

    private fun hideKeyboardRetainFocus() {
        if (!isHidden) {
            logcat(VERBOSE) { "Keyboard now hiding" }
            omnibar.omnibarTextInput.postDelayed(KEYBOARD_DELAY) { omnibar.omnibarTextInput.hideKeyboard() }
        }
    }

    private fun hideKeyboardImmediatelyRetainFocus() {
        if (!isHidden) {
            logcat(VERBOSE) { "Keyboard now hiding" }
            omnibar.omnibarTextInput.hideKeyboard()
        }
    }

    private fun showKeyboard() {
        if (!isHidden) {
            logcat(VERBOSE) { "Keyboard now showing" }
            showKeyboard(omnibar.omnibarTextInput)
        }
    }

    private fun refreshUserAgent(
        url: String?,
        isDesktop: Boolean,
    ) {
        val currentAgent = webView?.safeSettings?.userAgentString
        val newAgent = userAgentProvider.userAgent(url, isDesktop)
        if (newAgent != currentAgent) {
            webView?.safeSettings?.userAgentString = newAgent
        }
        logcat(INFO) { "User Agent is $newAgent" }
    }

    /**
     * Attempting to save the WebView's state can result in a TransactionTooLargeException being thrown.
     * This will only happen if the bundle size is too large - but the exact size is undefined.
     * Instead of saving using normal Android state mechanism - use our own implementation instead.
     */
    override fun onSaveInstanceState(bundle: Bundle) {
        viewModel.saveWebViewState(webView, tabId)
        if (isPdfVisible()) {
            bundle.putString("pdfContextUrl", viewModel.url)
            bundle.putString("pdfContextTitle", viewModel.browserViewState.value?.currentPdfFileName)
            bundle.putString("pdfContextUri", viewModel.browserViewState.value?.currentPdfCachedUri?.toString())
        }
        super.onSaveInstanceState(bundle)
    }

    override fun onViewStateRestored(bundle: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            webViewListenerRegistration.awaitRegistered()
            viewModel.restoreWebViewState(webView, omnibar.getText())
            val pdfUrl = bundle?.getString("pdfContextUrl")
            if (pdfUrl != null) {
                val uri = bundle.getString("pdfContextUri")?.let { Uri.parse(it) }
                val title = bundle.getString("pdfContextTitle").orEmpty()
                if (viewModel.restorePdfPageContext(uri, title, pdfUrl) && uri != null) {
                    showPdf(pdfUrl, uri)
                }
            }
        }
        viewModel.determineShowBrowser()
        super.onViewStateRestored(bundle)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        when {
            hidden -> onTabHidden()
            else -> onTabVisible()
        }
    }

    private fun updateNativeInputTabVisibility() {
        val isVisible = isTabVisible()
        nativeInputManager.onTabVisibilityChanged(isVisible)
        reportTranslationTabState(isVisible)
    }

    private fun isTabVisible() = isNativeInputTabVisible(
        isResumed = isResumed,
        isHidden = isHidden,
        isSelected = viewModel.liveSelectedTab.value?.tabId == tabId,
        isCustomTab = isActiveCustomTab(),
    )

    private fun reportTranslationTabState(isVisible: Boolean) {
        val content = if (::omnibar.isInitialized) omnibar.viewMode.toTabContent() else TabContent.Other
        pageTranslation.onTabStateChanged(isVisible, content)
    }

    fun requestNativeInputFocus() {
        nativeInputManager.requestTabInputFocus()
    }

    private fun onTabHidden() {
        if (!isAdded) return
        tabPreviewFrame = null
        removeContextualSheetIfWaitingForHide()
        if (view != null) swipeUpNewChatIndicatorIfInflated?.reset()
        nativeInputManager.onTabVisibilityChanged(false)
        reportTranslationTabState(false)
        viewModel.onViewHidden()
        webViewClient.onTabBackgrounded()
        downloadMessagesJob.cancel()
        webView?.onPause()
    }

    private fun onTabVisible() {
        if (!isAdded) return
        updateNativeInputTabVisibility()
        webViewClient.onTabForegrounded()
        webView?.onResume()
        // ViewPager2 can keep neighbors STARTED/RESUMED; expand so a bottom omnibar that was scrolled
        // away on a previous visit isn't left as an icons-only strip.
        omnibar.setExpanded(true)
        launchDownloadMessagesJob()
        viewModel.onViewVisible(reportLandingFocus = false)
        trackTabPreviewFrame()
    }

    private fun launchDownloadMessagesJob() {
        downloadMessagesJob +=
            lifecycleScope.launch {
                merge(viewModel.downloadCommands(), viewModel.pdfDownloadCommands())
                    .cancellable()
                    .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
                    .collectLatest {
                        processFileDownloadedCommand(it)
                    }
            }
    }

    /**
     * We don't destroy the activity on config changes like orientation, so we need to ensure we update resources which might change based on config
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        val orientationChanged = lastOrientation != newConfig.orientation
        lastOrientation = newConfig.orientation

        dismissBrowserMenu()
        viewModel.onConfigurationChanged(orientationChanged)
        if (orientationChanged) {
            renderer.reapplyBubbleForOrientation()
        }
    }

    fun onBackPressed(isCustomTab: Boolean = false): Boolean {
        if (!isAdded) return false
        // During the locked Duck.ai onboarding demo, don't navigate within the app — returning false
        // lets BrowserActivity exit (close the app). The user progresses by tapping the fire button.
        if (viewModel.isOmnibarLockedForOnboarding()) return false
        if (nativeInputManager.hideNativeInput()) {
            viewModel.onBackInteraction()
            return true
        }
        if (isPdfVisible()) {
            hidePdf()
            val currentUrl = webView?.url
            // WebView lost its content after process death
            if (currentUrl.isNullOrBlank() || currentUrl == "about:blank") {
                viewModel.onUserPressedBack(isCustomTab)
            } else {
                viewModel.onBackInteraction()
                showBrowser()
            }
            return true
        }
        return viewModel.onUserPressedBack(isCustomTab)
    }

    fun isInDuckAiMode(): Boolean = getOmnibar()?.viewMode == ViewMode.DuckAI

    fun closeCurrentTab() {
        if (!isAdded) return
        viewModel.closeCurrentTab()
    }

    private fun resetWebView() {
        logcat { "Duck.ai: resetWebView" }
        destroyWebView()
        configureWebView()
    }

    override fun onDestroy() {
        logcat { "Duck.ai: onDestroy" }
        dismissAppLinkSnackBar()
        supervisorJob.cancel()
        dismissBrowserMenu()
        loginDetectionDialog?.dismiss()
        automaticFireproofDialog?.dismiss()
        privacyProSkippedOnboardingBottomSheet?.dismiss()
        browserAutofill.removeJsInterface()
        destroyWebView()
        webViewClient.destroy()
        super.onDestroy()
    }

    private fun destroyWebView() {
        if (::webViewContainer.isInitialized) webViewContainer.removeAllViews()
        webView?.let {
            pageTranslation.detach(it)
            it.removeSystemAutofillCallback()
            it.destroy()
        }
        webView = null
    }

    private fun convertBlobToDataUri(blob: Command.ConvertBlobToDataUri) {
        webView?.let {
            blobConverterInjector.convertBlobIntoDataUriAndDownload(it, blob.url, blob.mimeType)
        }
    }

    private fun requestFileDownload(
        url: String,
        contentDisposition: String?,
        mimeType: String,
        requestUserConfirmation: Boolean,
    ) {
        pendingFileDownload =
            PendingFileDownload(
                url = url,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
                subfolder = Environment.DIRECTORY_DOWNLOADS,
                browserMode = browserMode,
                userAgent = webView?.safeSettings?.userAgentString,
            )

        if (hasWriteStoragePermission()) {
            downloadFile(requestUserConfirmation)
        } else {
            requestWriteStoragePermission()
        }
    }

    private fun requestImageDownload(
        url: String,
        requestUserConfirmation: Boolean,
    ) {
        pendingFileDownload =
            PendingFileDownload(
                url = url,
                subfolder = Environment.DIRECTORY_DOWNLOADS,
                browserMode = browserMode,
                userAgent = webView?.safeSettings?.userAgentString,
            )

        if (hasWriteStoragePermission()) {
            downloadFile(requestUserConfirmation)
        } else {
            requestWriteStoragePermission()
        }
    }

    @AnyThread
    private fun downloadFile(requestUserConfirmation: Boolean) {
        val pendingDownload = pendingFileDownload ?: return

        pendingFileDownload = null

        if (requestUserConfirmation) {
            requestDownloadConfirmation(pendingDownload)
        } else {
            continueDownload(pendingDownload)
        }
    }

    private fun requestDownloadConfirmation(pendingDownload: PendingFileDownload) {
        if (isStateSaved) return

        val downloadConfirmationFragment = downloadConfirmation.instance(pendingDownload)
        showDialogHidingPrevious(downloadConfirmationFragment, DOWNLOAD_CONFIRMATION_TAG)
    }

    private fun launchFilePicker(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserRequestedParams,
    ) {
        pendingUploadTask = filePathCallback
        val canChooseMultipleFiles = fileChooserParams.filePickingMode == FileChooserParams.MODE_OPEN_MULTIPLE
        val intent = fileChooserIntentBuilder.intent(fileChooserParams.acceptMimeTypes.toTypedArray(), canChooseMultipleFiles)
        startActivityForResult(intent, REQUEST_CODE_CHOOSE_FILE)
    }

    private fun launchCameraCapture(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserRequestedParams,
        inputAction: String,
    ) {
        if (Intent(inputAction).resolveActivity(requireContext().packageManager) == null) {
            launchFilePicker(filePathCallback, fileChooserParams)
            return
        }

        pendingUploadTask = filePathCallback
        externalCameraLauncher.launch(inputAction)
    }

    private fun launchImageOrCameraChooser(
        fileChooserParams: FileChooserRequestedParams,
        filePathCallback: ValueCallback<Array<Uri>>,
        inputAction: String,
    ) {
        context?.let {
            val cameraString = getString(R.string.imageCaptureCameraGalleryDisambiguationCameraOption)
            val cameraIcon = com.duckduckgo.mobile.android.R.drawable.ic_camera_24

            val galleryString = getString(R.string.imageCaptureCameraGalleryDisambiguationGalleryOption)
            val galleryIcon = com.duckduckgo.mobile.android.R.drawable.ic_image_24

            ActionBottomSheetDialog
                .Builder(it)
                .setTitle(getString(R.string.imageCaptureCameraGalleryDisambiguationTitle))
                .setPrimaryItem(galleryString, galleryIcon)
                .setSecondaryItem(cameraString, cameraIcon)
                .addEventListener(
                    object : ActionBottomSheetDialog.EventListener() {
                        override fun onPrimaryItemClicked() {
                            launchFilePicker(filePathCallback, fileChooserParams)
                        }

                        override fun onSecondaryItemClicked() {
                            launchCameraCapture(filePathCallback, fileChooserParams, inputAction)
                        }

                        override fun onBottomSheetDismissed() {
                            filePathCallback.onReceiveValue(null)
                            pendingUploadTask = null
                        }
                    },
                ).show()
        }
    }

    private fun launchCameraCapture(callback: ValueCallback<Array<Uri>>) {
        nativeInputManager.setPickingImage(true)
        val fileChooserParams = FileChooserRequestedParams(
            filePickingMode = FileChooserParams.MODE_OPEN_MULTIPLE,
            acceptMimeTypes = listOf("image/*"),
        )
        launchCameraCapture(callback, fileChooserParams, MediaStore.ACTION_IMAGE_CAPTURE)
    }

    private fun launchFilePicker(
        callback: ValueCallback<Array<Uri>>,
        mimeTypes: List<String>,
    ) {
        nativeInputManager.setPickingImage(true)
        val fileChooserParams = FileChooserRequestedParams(
            filePickingMode = FileChooserParams.MODE_OPEN_MULTIPLE,
            acceptMimeTypes = mimeTypes.ifEmpty { listOf("*/*") },
        )
        launchFilePicker(callback, fileChooserParams)
    }

    private fun minSdk30(): Boolean = appBuildConfig.sdkInt >= Build.VERSION_CODES.R

    @Suppress("NewApi") // we use appBuildConfig
    private fun hasWriteStoragePermission(): Boolean =
        minSdk30() ||
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun requestWriteStoragePermission() {
        requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        when (requestCode) {
            PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    logcat(INFO) { "Write external storage permission granted" }
                    downloadFile(requestUserConfirmation = true)
                } else {
                    logcat(INFO) { "Write external storage permission refused" }
                    omnibar.toolbar.makeSnackbarWithNoBottomInset(R.string.permissionRequiredToDownload, Snackbar.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun launchPlayStore(appPackage: String) {
        playStoreUtils.launchPlayStore(appPackage)
    }

    private fun launchDefaultBrowser() {
        requireActivity().launchDefaultAppActivity()
    }

    private fun launchAppTPOnboardingScreen() {
        globalActivityStarter.start(requireContext(), AppTrackerOnboardingActivityWithEmptyParamsParams)
    }

    private fun showBackNavigationHistory(history: ShowBackNavigationHistory) {
        activity?.let { context ->
            NavigationHistorySheet(
                context,
                viewLifecycleOwner,
                faviconManager,
                tabId,
                history,
                object : NavigationHistorySheetListener {
                    override fun historicalPageSelected(stackIndex: Int) {
                        viewModel.historicalPageSelected(stackIndex)
                    }
                },
            ).show()
        }
    }

    private fun navigateBackHistoryStack(index: Int) {
        val stepsToMove = (index + 1) * -1
        val navList = webView?.safeCopyBackForwardList()
        val currentIndex = navList?.currentIndex ?: 0

        clientBrandHintProvider.setOn(webView?.safeSettings, navList?.getItemAtIndex(currentIndex + stepsToMove)?.url.toString())
        webViewClient.onUserInitiatedLoad()
        webView?.goBackOrForward(stepsToMove)
    }

    fun onLongPressBackButton() {
        /*
         It is possible that this can be invoked before Fragment is attached
         If viewModelFactory isn't initialized, ignore long press
         */
        if (this::viewModelFactory.isInitialized) {
            viewModel.onUserLongPressedBack()
        }
    }

    private fun showEmailProtectionChooseEmailDialog(address: String) {
        context?.let {
            val url = webView?.url ?: return

            val dialog =
                credentialAutofillDialogFactory.autofillEmailProtectionEmailChooserDialog(
                    url = url,
                    personalDuckAddress = address,
                    tabId = tabId,
                )
            showDialogHidingPrevious(dialog, EmailProtectionChooseEmailDialog.TAG, url)
        }
    }

    override fun showNativeInContextEmailProtectionSignupPrompt() {
        context?.let {
            val url = webView?.url ?: return

            val dialog =
                credentialAutofillDialogFactory.emailProtectionInContextSignUpDialog(
                    tabId = tabId,
                )
            showDialogHidingPrevious(dialog, EmailProtectionInContextSignUpDialog.TAG, url)
        }
    }

    fun showEmailProtectionInContextWebFlow(verificationUrl: String? = null) {
        context?.let {
            val params =
                if (verificationUrl == null) {
                    EmailProtectionInContextSignUpScreenNoParams
                } else {
                    EmailProtectionInContextSignUpHandleVerificationLink(verificationUrl)
                }
            val intent = globalActivityStarter.startIntent(it, params)
            activityResultHandlerEmailProtectionInContextSignup.launch(intent)
            inContextEmailProtectionShowing = true
        }
    }

    override fun showNativeChooseEmailAddressPrompt() {
        viewModel.showEmailProtectionChooseEmailPrompt()
    }

    companion object {
        private const val CUSTOM_TAB_TOOLBAR_COLOR_ARG = "CUSTOM_TAB_TOOLBAR_COLOR_ARG"
        private const val TAB_DISPLAYED_IN_CUSTOM_TAB_SCREEN_ARG = "TAB_DISPLAYED_IN_CUSTOM_TAB_SCREEN_ARG"
        private const val TAB_ID_ARG = "TAB_ID_ARG"
        private const val URL_EXTRA_ARG = "URL_EXTRA_ARG"
        private const val SKIP_HOME_ARG = "SKIP_HOME_ARG"
        private const val LAUNCH_FROM_EXTERNAL_EXTRA = "LAUNCH_FROM_EXTERNAL_EXTRA"
        private const val CLIENT_PACKAGE_ARG = "CLIENT_PACKAGE_ARG"
        private const val REFERRER_PACKAGE_ARG = "REFERRER_PACKAGE_ARG"
        private const val LAUNCHING_APP_PACKAGE_ARG = "LAUNCHING_APP_PACKAGE_ARG"

        const val ADD_SAVED_SITE_FRAGMENT_TAG = "ADD_SAVED_SITE"
        private const val PDF_VIEWER_FRAGMENT_TAG = "PDF_VIEWER"
        private val TAB_SWITCHER_PREVIEW_SAVE_DELAY = 1.seconds
        const val KEYBOARD_DELAY = 200L
        private const val NAVIGATION_DELAY = 100L
        private const val BOTTOM_SHEET_MENU_DELAY = 300L
        private const val CHECK_IF_ABOUT_BLANK_DELAY = 200L

        private const val REQUEST_CODE_CHOOSE_FILE = 100
        private const val PERMISSION_REQUEST_WRITE_EXTERNAL_STORAGE = 200

        private const val URL_BUNDLE_KEY = "url"

        private const val DOWNLOAD_CONFIRMATION_TAG = "DOWNLOAD_CONFIRMATION_TAG"
        private const val DAX_DIALOG_DIALOG_TAG = "DAX_DIALOG_TAG"
        private const val CHAT_DELETE_DIALOG_TAG = "CHAT_DELETE_DIALOG_TAG"

        private const val MAX_PROGRESS = 100
        private const val TRACKERS_INI_DELAY = 500L
        private const val TRACKERS_SECONDARY_DELAY = 200L

        private const val DEFAULT_CIRCLE_TARGET_TIMES_1_5 = 96

        private const val COOKIES_ANIMATION_DELAY = 400L

        private const val AUTOCOMPLETE_PADDING_DP = 6

        private const val SITE_SECURITY_WARNING = "Warning: Security Risk"

        private const val STORE_PREFIX = "market://details?id="

        private const val JS_EXTRACT_LINK_TEXT = """
            (function() {
                var rawPointX = %s;
                var rawPointY = %s;
                var density = %s;
                var pageScale = %s;
                var targetUrl = %s;

                function normalizeWhitespace(value) {
                    return (value || '').replace(/\s+/g, ' ').trim();
                }

                function normalizeUrl(url) {
                    if (!url) return '';
                    try {
                        var parsedUrl = new URL(url, document.baseURI);
                        parsedUrl.hash = '';
                        var normalizedPath = parsedUrl.pathname.replace(/\/+$/g, '');
                        parsedUrl.pathname = normalizedPath === '' ? '/' : normalizedPath;
                        return parsedUrl.toString();
                    } catch (_) {
                        return String(url);
                    }
                }

                function isVisible(element) {
                    if (!element) return false;
                    if (element.getAttribute('aria-hidden') === 'true') return false;

                    var style = window.getComputedStyle(element);
                    if (!style) return true;

                    if (style.display === 'none') return false;
                    if (style.visibility === 'hidden') return false;
                    if (style.opacity === '0') return false;
                    return element.getClientRects().length > 0;
                }

                function extractVisibleText(link) {
                    var text = normalizeWhitespace(link.innerText);
                    if (text) return text;

                    // Some links render text through nested elements where innerText can be empty.
                    var visibleText = '';
                    var walker = document.createTreeWalker(link, NodeFilter.SHOW_TEXT);
                    while (walker.nextNode()) {
                        var textNode = walker.currentNode;
                        var parentElement = textNode && textNode.parentElement;
                        if (!parentElement || !isVisible(parentElement)) continue;
                        var piece = normalizeWhitespace(textNode.textContent);
                        if (!piece) continue;
                        visibleText = visibleText ? visibleText + ' ' + piece : piece;
                    }
                    return normalizeWhitespace(visibleText);
                }

                function isUrlOrBreadcrumbLine(text) {
                    var t = normalizeWhitespace(text);
                    if (!t) return true;
                    if (/^https?:\/\//i.test(t)) return true;
                    if (/^www\.[a-z0-9.-]+\.[a-z]{2,}/i.test(t)) return true;
                    // SERP URL lines: "host › path" or "https://... > wiki > ..."
                    if ((/\s[›>]\s/.test(t) || /\s>\s/.test(t)) && /(\.[a-z]{2,}\/|wikipedia|\.org|\.com)/i.test(t)) {
                        return true;
                    }
                    return false;
                }

                function scoreText(text) {
                    if (!text) return -1;
                    // Strongly prefer human titles over URL / breadcrumb lines
                    return (isUrlOrBreadcrumbLine(text) ? 0 : 10000) + text.length;
                }

                function distancePointToRect(px, py, rect) {
                    if (!rect || !rect.width || !rect.height) return Infinity;
                    var cx = Math.min(Math.max(px, rect.left), rect.right);
                    var cy = Math.min(Math.max(py, rect.top), rect.bottom);
                    var dx = px - cx;
                    var dy = py - cy;
                    return Math.sqrt(dx * dx + dy * dy);
                }

                function isRelatedToAnchor(el, anchor) {
                    if (!el || !anchor) return false;
                    return el === anchor || el.contains(anchor) || anchor.contains(el);
                }

                function pickBestTitleInBlock(card, anchor, px, py) {
                    if (!card) return '';
                    var selectors = '[data-testid="result-title-a"], h2 a[href], h3 a[href], [class*="result__title"] a[href], [class*="result-title"] a[href]';
                    var nodes = card.querySelectorAll(selectors);
                    var bestText = '';
                    var bestKey = Infinity;
                    for (var i = 0; i < nodes.length; i++) {
                        var node = nodes[i];
                        if (!isVisible(node)) continue;
                        var t = extractVisibleText(node);
                        if (!t || isUrlOrBreadcrumbLine(t)) continue;
                        var rect = node.getBoundingClientRect();
                        var dist = distancePointToRect(px, py, rect);
                        if (isRelatedToAnchor(node, anchor)) dist -= 0.5;
                        var key = dist * 1000 - scoreText(t);
                        if (key < bestKey) {
                            bestKey = key;
                            bestText = t;
                        }
                    }
                    return bestText;
                }

                function pickBestLinkInBlock(card, anchor, px, py, targetUrlForMatch) {
                    if (!card) return '';
                    var bestText = '';
                    var bestKey = Infinity;
                    var links = card.querySelectorAll('a[href]');
                    for (var i = 0; i < links.length; i++) {
                        var link = links[i];
                        if (!isVisible(link)) continue;
                        if (targetUrlForMatch && !urlsMatchLongPress(link.href, targetUrlForMatch)) continue;
                        var t = extractVisibleText(link);
                        if (!t) continue;
                        var rect = link.getBoundingClientRect();
                        var dist = distancePointToRect(px, py, rect);
                        if (isRelatedToAnchor(link, anchor)) dist -= 0.5;
                        var st = scoreText(t);
                        var key = dist * 10000 - st;
                        if (key < bestKey) {
                            bestKey = key;
                            bestText = t;
                        }
                    }
                    return bestText;
                }

                function findAnchorAtPoint(x, y) {
                    var topElement = null;
                    if (document.elementsFromPoint) {
                        var elements = document.elementsFromPoint(x, y);
                        for (var i = 0; i < elements.length; i++) {
                            if (elements[i] && elements[i].tagName === 'A' && elements[i].href) {
                                topElement = elements[i];
                                break;
                            }
                            if (!topElement && elements[i]) {
                                var ancestor = elements[i].closest && elements[i].closest('a[href]');
                                if (ancestor) {
                                    topElement = ancestor;
                                    break;
                                }
                            }
                        }
                    }
                    if (topElement) return topElement;

                    var element = document.elementFromPoint(x, y);
                    while (element) {
                        if (element.tagName === 'A' && element.href) return element;
                        element = element.parentElement;
                    }
                    return null;
                }

                function addCoordinateCandidate(candidates, value) {
                    if (!isFinite(value) || value <= 0) return;
                    for (var i = 0; i < candidates.length; i++) {
                        if (Math.abs(candidates[i] - value) < 0.5) return;
                    }
                    candidates.push(value);
                }

                function buildCoordinateCandidates(raw, densityValue, scaleValue) {
                    var candidates = [];
                    addCoordinateCandidate(candidates, raw);
                    addCoordinateCandidate(candidates, raw / scaleValue);
                    addCoordinateCandidate(candidates, raw / densityValue);
                    addCoordinateCandidate(candidates, raw / (densityValue * scaleValue));
                    return candidates;
                }

                function minDistancePointToRect(xs, ys, rect) {
                    var best = Infinity;
                    for (var xi = 0; xi < xs.length; xi++) {
                        for (var yi = 0; yi < ys.length; yi++) {
                            var d = distancePointToRect(xs[xi], ys[yi], rect);
                            if (d < best) best = d;
                        }
                    }
                    return best;
                }

                function findSearchResultCard(startEl) {
                    var el = startEl;
                    for (var depth = 0; depth < 8 && el; depth++) {
                        if (el.querySelectorAll) {
                            var n = el.querySelectorAll('a[href]').length;
                            if (n >= 2) return el;
                        }
                        el = el.parentElement;
                    }
                    return null;
                }

                function findTightBlock(anchor) {
                    if (!anchor) return null;
                    var byTestId = anchor.closest('[data-testid="web-result"], [data-testid*="web-result"], [data-testid*="result"]');
                    if (byTestId) return byTestId;
                    return anchor.closest('article, [role="article"], li') || findSearchResultCard(anchor);
                }

                function findLargestFontTextNode(anchor) {
                    if (!anchor || !anchor.querySelectorAll) return null;
                    var nodes = anchor.querySelectorAll('*');
                    var best = null;
                    var bestFs = 0;
                    var bestLen = 0;
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        if (!isVisible(el)) continue;
                        var directLen = 0;
                        for (var j = 0; j < el.childNodes.length; j++) {
                            var n = el.childNodes[j];
                            if (n.nodeType === 3) {
                                var piece = normalizeWhitespace(n.textContent);
                                if (piece) directLen += piece.length;
                            }
                        }
                        if (directLen < 8) continue;
                        var style = window.getComputedStyle(el);
                        if (!style) continue;
                        var fs = parseFloat(style.fontSize);
                        if (!isFinite(fs) || fs <= 0) continue;
                        if (fs > bestFs + 0.5 || (Math.abs(fs - bestFs) < 0.5 && directLen > bestLen)) {
                            bestFs = fs;
                            bestLen = directLen;
                            best = el;
                        }
                    }
                    return best;
                }

                function getBestTextAroundAnchor(anchor, targetUrlForMatch, px, py) {
                    if (!anchor || !isVisible(anchor)) return '';

                    var heading = anchor.querySelector('h1, h2, h3, h4, h5, h6');
                    if (heading && isVisible(heading)) {
                        var headingText = extractVisibleText(heading);
                        if (headingText && !isUrlOrBreadcrumbLine(headingText)) return headingText;
                    }

                    var direct = extractVisibleText(anchor);

                    if (direct && !isUrlOrBreadcrumbLine(direct) && direct.length <= 120) {
                        return direct;
                    }

                    var largest = findLargestFontTextNode(anchor);
                    if (largest) {
                        var largestText = extractVisibleText(largest);
                        if (largestText && !isUrlOrBreadcrumbLine(largestText)) return largestText;
                    }

                    if (direct && !isUrlOrBreadcrumbLine(direct)) return direct;

                    var card = findTightBlock(anchor);

                    var titleNear = pickBestTitleInBlock(card, anchor, px, py);
                    if (titleNear) return titleNear;

                    var linkNear = pickBestLinkInBlock(card, anchor, px, py, targetUrlForMatch);
                    if (linkNear) return linkNear;

                    return direct;
                }

                function urlsMatchLongPress(linkHref, longPressUrl) {
                    if (!longPressUrl) return true;
                    if (!linkHref) return false;
                    var want = normalizeUrl(longPressUrl);
                    var have = normalizeUrl(linkHref);
                    if (have === want) return true;
                    try {
                        var u = new URL(linkHref, document.baseURI);
                        var raw = u.searchParams.get('uddg') || u.searchParams.get('u');
                        if (raw) {
                            try {
                                var decoded = decodeURIComponent(raw);
                                if (normalizeUrl(decoded) === want) return true;
                            } catch (_) {}
                        }
                    } catch (_) {}
                    return false;
                }

                var normalizedTargetUrl = targetUrl ? normalizeUrl(targetUrl) : '';
                var xCandidates = buildCoordinateCandidates(rawPointX, density, pageScale);
                var yCandidates = buildCoordinateCandidates(rawPointY, density, pageScale);
                var bestPointText = '';
                var bestPointScore = -1;

                for (var xIndex = 0; xIndex < xCandidates.length; xIndex++) {
                    for (var yIndex = 0; yIndex < yCandidates.length; yIndex++) {
                        var px = xCandidates[xIndex];
                        var py = yCandidates[yIndex];
                        var anchorAtPoint = findAnchorAtPoint(px, py);
                        if (!anchorAtPoint) continue;
                        if (normalizedTargetUrl && !urlsMatchLongPress(anchorAtPoint.href, targetUrl)) continue;

                        var anchorText = getBestTextAroundAnchor(anchorAtPoint, targetUrl, px, py);
                        var anchorScore = scoreText(anchorText);
                        if (anchorScore > bestPointScore) {
                            bestPointText = anchorText;
                            bestPointScore = anchorScore;
                        }
                        if (anchorScore >= 10000) {
                            return anchorText;
                        }
                    }
                }

                var links = document.querySelectorAll('a[href]');
                var bestText = '';
                var bestScore = bestPointScore;
                var bestDistanceKey = Infinity;
                if (bestPointText) {
                    bestText = bestPointText;
                }
                if (!normalizedTargetUrl) {
                    return bestText;
                }
                if (bestScore >= 10000 && bestText) {
                    return bestText;
                }
                var maxFallbackDist = 220;
                for (var i = 0; i < links.length; i++) {
                    var link = links[i];
                    if (!isVisible(link)) continue;

                    if (urlsMatchLongPress(link.href, targetUrl)) {
                        var visibleText = extractVisibleText(link);
                        var candidateScore = scoreText(visibleText);
                        var rect = link.getBoundingClientRect();
                        var dist = minDistancePointToRect(xCandidates, yCandidates, rect);
                        if (dist > maxFallbackDist) continue;
                        var distKey = dist * 10000 - candidateScore;
                        if (distKey < bestDistanceKey || (distKey === bestDistanceKey && candidateScore > bestScore)) {
                            bestText = visibleText;
                            bestScore = candidateScore;
                            bestDistanceKey = distKey;
                        }
                    }
                }
                return bestText;
            })()
        """

        fun newInstance(
            tabId: String,
            query: String? = null,
            skipHome: Boolean,
            isExternal: Boolean,
            launchingAppPackage: String? = null,
        ): BrowserTabFragment {
            val fragment = BrowserTabFragment()
            val args = Bundle()
            args.putString(TAB_ID_ARG, tabId)
            args.putBoolean(SKIP_HOME_ARG, skipHome)
            args.putBoolean(LAUNCH_FROM_EXTERNAL_EXTRA, isExternal)
            launchingAppPackage?.let {
                args.putString(LAUNCHING_APP_PACKAGE_ARG, it)
            }
            query.let {
                args.putString(URL_EXTRA_ARG, query)
            }
            fragment.arguments = args
            return fragment
        }

        fun newInstanceForCustomTab(
            tabId: String,
            query: String? = null,
            skipHome: Boolean,
            toolbarColor: Int,
            isExternal: Boolean,
            clientPackage: String? = null,
            referrerPackage: String? = null,
        ): BrowserTabFragment {
            val fragment = BrowserTabFragment()
            val args = Bundle()
            args.putString(TAB_ID_ARG, tabId)
            args.putBoolean(SKIP_HOME_ARG, skipHome)
            args.putInt(CUSTOM_TAB_TOOLBAR_COLOR_ARG, toolbarColor)
            args.putBoolean(TAB_DISPLAYED_IN_CUSTOM_TAB_SCREEN_ARG, true)
            args.putBoolean(LAUNCH_FROM_EXTERNAL_EXTRA, isExternal)
            clientPackage?.let {
                args.putString(CLIENT_PACKAGE_ARG, it)
            }
            referrerPackage?.let {
                args.putString(REFERRER_PACKAGE_ARG, it)
            }
            query.let {
                args.putString(URL_EXTRA_ARG, query)
            }
            fragment.arguments = args
            return fragment
        }
    }

    inner class BrowserTabFragmentRenderer {
        private var lastSeenOmnibarViewState: OmnibarViewState? = null
        private var lastSeenLoadingViewState: LoadingViewState? = null
        private var lastSeenFindInPageViewState: FindInPageViewState? = null
        private var lastSeenBrowserViewState: BrowserViewState? = null
        private var lastSeenGlobalViewState: GlobalLayoutViewState? = null
        private var lastSeenAutoCompleteViewState: AutoCompleteViewState? = null
        private var lastSeenCtaViewState: CtaViewState? = null
        private var lastSeenPrivacyShieldViewState: PrivacyShieldViewState? = null
        private var brandDesignFitLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
        private var brandDesignKeyboardCallback: KeyboardFollowingCallback? = null

        fun renderPrivacyShield(viewState: PrivacyShieldViewState) {
            renderIfChanged(viewState, lastSeenPrivacyShieldViewState) {
                if (viewState.privacyShield != UNKNOWN) {
                    lastSeenPrivacyShieldViewState = viewState
                    omnibar.setPrivacyShield(viewState.privacyShield)
                }
            }
        }

        fun renderAutocomplete(viewState: AutoCompleteViewState) {
            // Chat never shows the focused NTP overlay. With Fire tabs on, clearing can leave it visible,
            // so hide it here; with Fire tabs off it was already hidden on clear (pre-existing behaviour).
            if (nativeInputManager.isChatTabSelected()) {
                lastSeenAutoCompleteViewState = null
                if (fireModeAvailability.isAvailable()) {
                    hideFocusedView()
                }
                return
            }
            renderIfChanged(viewState, lastSeenAutoCompleteViewState) {
                lastSeenAutoCompleteViewState = viewState

                // viewState.showFocusedView needs to be moved to FocusedViewModel
                if (viewState.showSuggestions || viewState.showFocusedView) {
                    if (viewState.showFocusedView) {
                        showFocusedView(viewState.favorites.isNotEmpty())
                        if (binding.autoCompleteSuggestionsList.isVisible) {
                            viewModel.autoCompleteSuggestionsGone()
                        }
                        binding.autoCompleteSuggestionsList.gone()
                    } else {
                        if (!binding.autoCompleteSuggestionsList.isVisible) autoCompleteSuggestionsAdapter.onListShown()
                        binding.autoCompleteSuggestionsList.show()
                        autoCompleteSuggestionsAdapter.updateData(viewState.searchResults.query, viewState.searchResults.suggestions)
                        hideFocusedView()
                    }
                } else {
                    if (binding.autoCompleteSuggestionsList.isVisible) {
                        viewModel.autoCompleteSuggestionsGone()
                    }
                    binding.autoCompleteSuggestionsList.gone()
                    hideFocusedView()
                }
            }
        }

        private fun showFocusedView(hasFavorites: Boolean = true) {
            binding.focusedView.show(isLogoVisible = !hasFavorites, browserMode)
        }

        private fun hideFocusedView() {
            binding.focusedView.gone()
        }

        fun renderOmnibar(viewState: OmnibarViewState) {
            renderIfChanged(viewState, lastSeenOmnibarViewState) {
                lastSeenOmnibarViewState = viewState

                omnibar.renderOmnibarViewState(viewState)
            }
        }

        fun refreshOmnibar() {
            lastSeenOmnibarViewState?.let {
                omnibar.renderOmnibarViewState(it, true)
            }
        }

        @SuppressLint("SetTextI18n")
        fun renderLoadingIndicator(viewState: LoadingViewState) {
            renderIfChanged(viewState, lastSeenLoadingViewState) {
                lastSeenLoadingViewState = viewState

                if (viewState.progress == MAX_PROGRESS) {
                    if (lastSeenBrowserViewState?.browserError == LOADING) {
                        showBrowser()
                        viewModel.resetBrowserError()
                    }
                    webView?.setBottomMatchingBehaviourEnabled(true)
                }
                omnibar.renderLoadingViewState(viewState)

                if (viewState.trackersAnimationEnabled) {
                    if (viewState.progress == MAX_PROGRESS) {
                        createTrackersAnimation()
                    }
                } else {
                    if (viewState.progress == MAX_PROGRESS) {
                        lifecycleScope.launch {
                            viewModel.refreshCta()
                        }
                    }
                }

                if (!viewState.isLoading && lastSeenBrowserViewState?.browserShowing == true) {
                    binding.swipeRefreshContainer.isRefreshing = false
                }
            }
        }

        private fun createTrackersAnimation() {
            launch {
                delay(TRACKERS_INI_DELAY)
                viewModel.refreshCta()
                delay(TRACKERS_SECONDARY_DELAY)
                if (isHidden) {
                    return@launch
                }
                /*
                 * Since we introduce a delay on trackers animation, we need to make sure the conditions
                 * haven't changed between the time trackers animation was emitted, and the time it'll
                 * be started
                 */
                if (
                    lastSeenBrowserViewState?.browserShowing == true &&
                    lastSeenBrowserViewState?.maliciousSiteBlocked == false
                ) {
                    if (activity != null) {
                        viewModel.onStartTrackersAnimation()
                    }
                }
            }
        }

        fun renderGlobalViewState(viewState: GlobalLayoutViewState) {
            if (lastSeenGlobalViewState is GlobalLayoutViewState.Invalidated &&
                viewState is GlobalLayoutViewState.Browser
            ) {
                throw IllegalStateException("Invalid state transition")
            }

            renderIfChanged(viewState, lastSeenGlobalViewState) {
                lastSeenGlobalViewState = viewState

                when (viewState) {
                    is GlobalLayoutViewState.Browser -> {
                        if (viewState.isNewTabState) {
                            binding.browserLayout.hide()
                        } else {
                            binding.browserLayout.show()
                        }
                    }

                    is GlobalLayoutViewState.Invalidated -> destroyWebView()
                }
            }
        }

        fun renderBrowserViewState(viewState: BrowserViewState) {
            renderIfChanged(viewState, lastSeenBrowserViewState) {
                val browserShowing = viewState.browserShowing
                val browserShowingChanged = viewState.browserShowing != lastSeenBrowserViewState?.browserShowing
                val errorChanged = viewState.browserError != lastSeenBrowserViewState?.browserError
                val redirectSuggestionChanged = viewState.redirectSuggestion != lastSeenBrowserViewState?.redirectSuggestion
                val sslErrorChanged = viewState.sslError != lastSeenBrowserViewState?.sslError

                lastSeenBrowserViewState = viewState
                if (browserShowingChanged) {
                    if (browserShowing) {
                        showBrowser()
                    } else if (viewModel.isNewTabPageShowing(viewState)) {
                        showHome()
                    }
                } else if (errorChanged) {
                    if (viewState.browserError != OMITTED) {
                        showError(viewState.browserError, webView?.url)
                    } else {
                        if (browserShowing) {
                            showBrowser()
                        } else if (viewModel.isNewTabPageShowing(viewState)) {
                            showHome()
                        }
                    }
                } else if (sslErrorChanged) {
                    if (viewState.sslError == NONE) {
                        if (browserShowing) {
                            showBrowser()
                        } else if (viewModel.isNewTabPageShowing(viewState)) {
                            showHome()
                        }
                    }
                } else if (redirectSuggestionChanged) {
                    renderRedirectSuggestion(viewState.redirectSuggestion)
                }

                omnibar.renderBrowserViewState(viewState)
                if (omnibar.isPulseAnimationPlaying()) {
                    webView?.setBottomMatchingBehaviourEnabled(true) // only execute if animation is playing
                }

                browserNavigationBarIntegration.configureFireButtonHighlight(highlighted = viewState.fireButton.isHighlighted())
                browserNavigationBarIntegration.configureMenuHighlight(highlighted = viewState.showBrowserMenuHighlight)
                omnibar.setMenuHighlighted(viewState.showBrowserMenuHighlight)
                browserNavigationBarIntegration.configureLockForOnboarding(locked = viewState.isOmnibarLockedForOnboarding)
                nativeInputManager.setInteractionLock(
                    when {
                        !viewState.isOmnibarLockedForOnboarding -> InteractionLock.Unlocked
                        viewState.fireButton.isHighlighted() -> InteractionLock.LockedExceptDuckAiFireButton
                        else -> InteractionLock.Locked
                    },
                )
                nativeInputManager.setDuckAiFireButtonHighlighted(highlighted = viewState.fireButton.isHighlighted())
                nativeInputManager.setDuckAiTierVisible(visible = !viewState.isOmnibarLockedForOnboarding)

                renderBrowserMenu(viewState)

                renderFullscreenMode(viewState)

                val bookmark =
                    viewModel.browserViewState.value
                        ?.bookmark
                        ?.copy(isFavorite = viewState.favorite != null)
                viewModel.browserViewState.value = viewModel.browserViewState.value?.copy(bookmark = bookmark)
            }
        }

        private fun renderFullscreenMode(viewState: BrowserViewState) {
            if (!this@BrowserTabFragment.isVisible) return
            activity?.isImmersiveModeEnabled()?.let {
                if (viewState.isFullScreen) {
                    if (!it) goFullScreen()
                } else {
                    if (it) exitFullScreen()
                }
            }
        }

        fun applyAccessibilitySettings(viewState: AccessibilityViewState) {
            logcat(INFO) { "Accessibility: render state applyAccessibilitySettings $viewState" }
            val webView = webView ?: return

            // Apply the text size in place. Reloading the page so the layout reflows with the new zoom is
            // handled by AccessibilityRefreshTriggerPlugin (a debounced refresh, deferred until visible).
            val fontSizeChanged = webView.settings.textZoom != viewState.fontSize.toInt()
            if (fontSizeChanged) {
                logcat(INFO) { "Accessibility: textZoom from ${webView.settings.textZoom} to ${viewState.fontSize.toInt()}" }
                webView.settings.textZoom = viewState.fontSize.toInt()
            }
        }

        fun renderFindInPageState(viewState: FindInPageViewState) {
            renderIfChanged(viewState, lastSeenFindInPageViewState) {
                lastSeenFindInPageViewState = viewState

                if (viewState.visible) {
                    omnibar.showFindInPageView(viewState)
                } else {
                    omnibar.hideFindInPage()
                }
            }
        }

        fun renderCtaViewState(viewState: CtaViewState) {
            if (isHidden || isActiveCustomTab()) {
                return
            }

            renderIfChanged(viewState, lastSeenCtaViewState) {
                val previousCta = lastSeenCtaViewState?.cta
                lastSeenCtaViewState = viewState
                when {
                    viewState.cta != null -> {
                        hideNewTab()
                        // Bubble lives inside newTabLayout, which is shown outside this renderer.
                        // Hiding the parent doesn't reset the bubble's visibility, so we clear it here.
                        hideIfDaxBubble(previousCta)

                        // Non-bubble CTAs paint outside newTabLayout, so they're never at risk of leaking.
                        // If we're on the NTP, the bubbles paint normally.
                        if (viewState.cta !is DaxBubbleCta || !viewState.isBrowserShowing) {
                            showCta(viewState.cta)
                        }
                    }

                    viewState.isBrowserShowing -> {
                        hideIfDaxBubble(previousCta)
                        hideNewTab()
                    }

                    viewState.isOnboardingCompleteInNewTabPage && !viewState.isErrorShowing -> {
                        hideIfDaxBubble(previousCta)
                        tabNextStepsState.onNewTabPageShownAfterOnboarding()
                        showNewTab()
                    }
                }
            }
        }

        fun reinflateContextualBrandDesignDialog() {
            if (!isAdded) return
            val cta = lastSeenCtaViewState?.cta as? ContextualDaxDialogCta ?: return

            val existingRoot = daxDialogInContextBrandDesign.root
            if (!existingRoot.isVisible) return
            val parent = existingRoot.parent as? ViewGroup ?: return
            val fresh = LayoutInflater.from(requireContext())
                .inflate(R.layout.include_onboarding_in_context_dax_dialog, parent, false)
                as? ViewGroup ?: return

            existingRoot.setPadding(fresh.paddingLeft, fresh.paddingTop, fresh.paddingRight, fresh.paddingBottom)

            existingRoot.setOnClickListener(null)
            existingRoot.removeAllViews()
            while (fresh.childCount > 0) {
                val child = fresh.getChildAt(0)
                fresh.removeViewAt(0)
                existingRoot.addView(child)
            }

            showCta(cta, instantShow = true)
        }

        private fun showCta(
            configuration: Cta,
            instantShow: Boolean = false,
        ) {
            when (configuration) {
                is SubscriptionPromoModalCta -> showPrivacyProSkippedOnboardingBottomSheet(configuration)
                is DaxBubbleCta -> showDaxOnboardingBubbleCta(configuration)
                is ContextualDaxDialogCta ->
                    showOnboardingDialogCta(configuration, instantShow = instantShow)
                is BrokenSitePromptDialogCta -> showBrokenSitePromptCta(configuration)
            }
        }

        private fun showDaxOnboardingBubbleCta(configuration: DaxBubbleCta) {
            hideNewTab()
            brandDesignDialogScrollView.show()
            val container = daxDialogIntroBubble.daxCtaContainer
            configuration.apply {
                showCta(container) {
                    setOnOptionClicked { option, _ ->
                        submitQuery(option.link)
                    }
                }

                setOnPrimaryCtaClicked {
                    viewModel.onUserClickCtaOkButton(configuration)
                }
                setOnSecondaryCtaClicked {
                    viewModel.onUserClickCtaSecondaryButton(configuration)
                }

                setOnDismissCtaClicked {
                    viewModel.onUserClickCtaDismissButton(configuration)
                }
            }

            setBrowserBackgroundRes(
                configuration.backgroundRes,
                useRebrandBackground = true,
                fillHeightDp = configuration.backgroundFillSpec?.heightDpFor(configuration.deviceInfo.isTablet()) ?: 0f,
                fillMaxHeightFraction = configuration.backgroundFillSpec?.maxHeightFraction ?: 1f,
            )
            setNewTabBackgroundColor(com.duckduckgo.mobile.android.R.attr.onboardingSurfaceBackdrop)
            configureBrandDesignFitListener()
            brandDesignDialogScrollView.post { configuration.applyFit() }
            tabNextStepsState.onOnboardingBubbleShown()
            viewModel.onCtaShown()
        }

        fun configureBrandDesignFitListener() {
            removeBrandDesignFitListener()
            val listener = ViewTreeObserver.OnGlobalLayoutListener {
                (lastSeenCtaViewState?.cta as? DaxBubbleCta)?.applyFit()
                if (brandDesignKeyboardCallback?.isAnimating != true) clipWavingDaxAtCover()
            }
            brandDesignFitLayoutListener = listener
            requireActivity().window.decorView.viewTreeObserver.addOnGlobalLayoutListener(listener)
            var imeCta: DaxBubbleCta? = null
            // The tab shrinks before the keyboard arrives, briefly uncovering what's behind it.
            var restoreBehindTab: (() -> Unit)? = null
            val callback = KeyboardFollowingCallback(
                views = {
                    listOfNotNull<View>(
                        brandDesignDialogScrollView.findViewById(R.id.wavingDax),
                        newBrowserTab.rebrandBrowserBackground,
                    )
                },
                layoutBottomInset = { (binding.rootView.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0 },
                onStarted = {
                    nativeInputManager.onKeyboardAnimationChanged(true)
                    imeCta = (lastSeenCtaViewState?.cta as? DaxBubbleCta)?.also { it.onImeAnimationStarted() }
                    val behindTab = binding.rootView.parent as? View
                    val fill = newBrowserTab.newTabLayout.background as? ColorDrawable
                    val insets = ViewCompat.getRootWindowInsets(binding.rootView)
                    if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == false && behindTab != null && fill != null) {
                        val previous = behindTab.background
                        val gestureBar = insets.getInsets(
                            WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout(),
                        ).bottom
                        val layers = listOfNotNull(previous, ColorDrawable(fill.color))
                        behindTab.background = LayerDrawable(layers.toTypedArray()).apply {
                            setLayerInset(layers.lastIndex, 0, 0, 0, gestureBar)
                        }
                        restoreBehindTab = { behindTab.background = previous }
                    }
                },
                onEnded = {
                    nativeInputManager.onKeyboardAnimationChanged(false)
                    imeCta?.onImeAnimationEnded()
                    imeCta = null
                    restoreBehindTab?.invoke()
                    restoreBehindTab = null
                    clipWavingDaxAtCover()
                },
            )
            brandDesignKeyboardCallback = callback
            ViewCompat.setWindowInsetsAnimationCallback(brandDesignDialogScrollView, callback)
        }

        fun removeBrandDesignFitListener() {
            brandDesignFitLayoutListener?.let {
                requireActivity().window.decorView.viewTreeObserver.removeOnGlobalLayoutListener(it)
            }
            brandDesignFitLayoutListener = null
            brandDesignKeyboardCallback?.restore()
            brandDesignKeyboardCallback = null
            ViewCompat.setWindowInsetsAnimationCallback(brandDesignDialogScrollView, null)
            brandDesignDialogScrollView.findViewById<View>(R.id.wavingDax)?.clipBounds = null
        }

        // Dax is pushed below the content so his legs sit under the bottom bar, or under the gesture bar scrim with the
        // address bar at the top. Neither covers him, so cut him off where they start. The clip moves with Dax, so it
        // also holds while he rides the keyboard and the bar jumps ahead of him.
        private fun clipWavingDaxAtCover() {
            val dax = brandDesignDialogScrollView.findViewById<View>(R.id.wavingDax) ?: return
            val coverTop = if (omnibar.omnibarType == OmnibarType.SINGLE_BOTTOM) {
                val bar = binding.rootView.rootView.findViewById<View>(R.id.inputModeWidgetCard)?.takeIf { it.isShown }
                    ?: omnibar.omnibarView as? View ?: return
                bar.windowY()
            } else {
                binding.rootView.windowY() + binding.rootView.height
            }
            val visibleHeight = coverTop - dax.windowY()
            dax.clipBounds = if (visibleHeight in 0 until dax.height) Rect(0, 0, dax.width, visibleHeight) else null
        }

        private fun View.windowY(): Int = IntArray(2).also(::getLocationInWindow)[1]

        fun reapplyBubbleForOrientation() {
            (lastSeenCtaViewState?.cta as? DaxBubbleCta)?.onOrientationChanged()
            (lastSeenCtaViewState?.cta as? BrokenSitePromptDialogCta)?.onOrientationChanged(binding)
        }

        private fun showPrivacyProSkippedOnboardingBottomSheet(configuration: SubscriptionPromoModalCta) {
            if (privacyProSkippedOnboardingBottomSheet?.isShowing == true) return

            privacyProSkippedOnboardingBottomSheet = PrivacyProSkippedOnboardingBottomSheetDialog(
                context = requireContext(),
                isFreeTrialCopy = configuration.isFreeTrialCopy,
            ).also { dialog ->
                dialog.eventListener = object : PrivacyProSkippedOnboardingBottomSheetDialog.EventListener {
                    override fun onShown() {
                        viewModel.onCtaShown()
                    }

                    override fun onPrimaryButtonClicked() {
                        dialog.dismiss()
                        showNewTab()
                        viewModel.onUserClickCtaOkButton(configuration)
                    }

                    override fun onNotNowButtonClicked() {
                        dialog.dismiss()
                        showNewTab()
                        viewModel.onUserClickCtaSecondaryButton(configuration)
                    }

                    override fun onCanceled() {
                        dialog.dismiss()
                        showNewTab()
                        viewModel.onUserClickCtaDismissButton(configuration)
                    }
                }
                dialog.show()
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        private fun showOnboardingDialogCta(
            configuration: ContextualDaxDialogCta,
            instantShow: Boolean = false,
        ) {
            hideNewTab()
            binding.daxDialogOnboardingCtaContent.layoutTransition.apply {
                disableTransitionType(LayoutTransition.APPEARING)
                disableTransitionType(LayoutTransition.DISAPPEARING)
            }
            configuration.showOnboardingCta(
                binding = binding,
                onPrimaryCtaClicked = { viewModel.onUserClickCtaOkButton(configuration) },
                onSecondaryCtaClicked = { viewModel.onUserClickCtaSecondaryButton(configuration) },
                // The base class invokes onTypingAnimationSettled exactly once.
                // CTA-type-specific notifications (e.g. DaxTrackersBlocked) live on the
                // subclass override, not on the fragment.
                onTypingAnimationFinished = { viewModel.onOnboardingDaxTypingAnimationFinished() },
                onSuggestedOptionClicked = { option: DaxDialogIntroOption -> submitQuery(option.link) },
                onDismissCtaClicked = { viewModel.onUserClickCtaDismissButton(configuration) },
                instantShow = instantShow,
            )
            if (!instantShow) {
                viewModel.onCtaShown()
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        private fun showBrokenSitePromptCta(configuration: BrokenSitePromptDialogCta) {
            hideNewTab()
            configuration.showBrokenSitePromptCta(
                binding,
                onReportBrokenSiteClicked = { viewModel.onUserClickCtaOkButton(configuration) },
                onDismissCtaClicked = { viewModel.onUserClickCtaSecondaryButton(configuration) },
                onCtaShown = { viewModel.onCtaShown() },
            )
        }

        fun recreateNewTabPageContent() {
            newBrowserTab.newTabContainerLayout.removeAllViews()
            addNewTabPageContent()
        }

        fun addNewTabPageContent() {
            newTabPageProvider
                .provideNewTabPageVersion()
                .onEach { newTabPage ->
                    if (newBrowserTab.newTabContainerLayout.childCount == 0) {
                        newBrowserTab.newTabContainerLayout.addView(
                            newTabPage.getView(requireContext()),
                            LayoutParams(
                                LayoutParams.MATCH_PARENT,
                                LayoutParams.MATCH_PARENT,
                            ),
                        )
                        if (!isFullyDrawnReported()) {
                            newBrowserTab.newTabContainerLayout.doOnPreDraw { reportFullyDrawnIfSelected() }
                        }
                    }
                }.launchIn(viewLifecycleOwner.lifecycleScope)
        }

        fun showNewTab() {
            logcat { "New tab: Show new tab" }
            addNewTabPageContent()
            newBrowserTab.newTabRootLayout.show()
            newBrowserTab.newTabLayout.show()
            binding.browserLayout.gone()
            webViewContainer.gone()

            omnibar.setViewMode(ViewMode.NewTab)
            omnibar.isScrollingEnabled = false

            browserNavigationBarIntegration.configureNewTabViewMode()

            viewModel.onNewTabShown()
        }

        private fun hideNewTab() {
            newBrowserTab.newTabRootLayout.gone()
        }

        private fun hideDaxCta() {
            val cta = lastSeenCtaViewState?.cta as? ContextualDaxDialogCta
            if (cta != null) {
                cta.hideOnboardingCta(binding)
            } else {
                ContextualDaxDialogCta.hideContainer(binding)
            }
        }

        private fun goFullScreen() {
            omnibar.hide()
            binding.webViewFullScreenContainer.show()
            (activity as? DuckDuckGoActivity)?.toggleFullScreen()
            showToast(R.string.fullScreenMessage, Toast.LENGTH_SHORT)
        }

        private fun exitFullScreen() {
            omnibar.show()
            binding.webViewFullScreenContainer.removeAllViews()
            binding.webViewFullScreenContainer.gone()
            (activity as? DuckDuckGoActivity)?.toggleFullScreen()
            binding.focusDummy.requestFocus()
            trackTabPreviewFrame()
        }
    }

    private fun launchPrint(
        documentName: String,
        defaultMediaSize: PrintAttributes.MediaSize,
    ) {
        if (viewModel.isPrinting()) return

        val printManager = activity?.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val sourceAdapter = pdfPrintDocumentAdapterOrNull() ?: webView?.createSafePrintDocumentAdapter(documentName) ?: return
        val printAdapter = PrintDocumentAdapterFactory.createPrintDocumentAdapter(
            sourceAdapter,
            onStartCallback = { viewModel.onStartPrint() },
            onFinishCallback = { viewModel.onFinishPrint() },
        )
        printManager.print(
            documentName,
            printAdapter,
            PrintAttributes.Builder().setMediaSize(defaultMediaSize).build(),
        )
    }

    /**
     * If an inline PDF is currently showing, build an adapter that prints the cached PDF
     * file directly instead of routing through the WebView (which is still on the page that
     * linked to the PDF — printing it would emit the parent page).
     */
    private fun pdfPrintDocumentAdapterOrNull(): PrintDocumentAdapter? {
        val state = viewModel.browserViewState.value ?: return null
        val pdfPath = state.currentPdfCachedUri?.path ?: return null
        val pdfFile = File(pdfPath).takeIf { it.exists() } ?: return null
        val displayName = state.currentPdfFileName ?: pdfFile.name
        return CachedPdfPrintDocumentAdapter(pdfFile, displayName, dispatchers)
    }

    private fun showSitePermissionsDialog(
        permissionsToRequest: SitePermissions,
        request: PermissionRequest,
    ) {
        // Use liveSelectedTab.value, not isActiveTab — the latter lags the observer dispatch
        // and the permission command can land before it updates, opening on the wrong tab.
        val activeTabId = viewModel.liveSelectedTab.value?.tabId
        if (!isActiveCustomTab() && tabId != activeTabId) {
            logcat(INFO) { "Will not launch a dialog for an inactive tab" }
            request.deny()
            return
        }

        activity?.let {
            sitePermissionsDialogLauncher.askForSitePermission(it, request.origin.toString(), tabId, permissionsToRequest, request, this)
        }
    }

    override fun continueDownload(pendingFileDownload: PendingFileDownload) {
        viewModel.download(pendingFileDownload)
    }

    override fun cancelDownload() {
        viewModel.closeAndReturnToSourceIfBlankTab()
    }

    fun onFireDialogVisibilityChanged(isVisible: Boolean) {
        if (!isAdded) return

        if (isVisible) {
            viewModel.ctaViewState.removeObserver(ctaViewStateObserver)
        } else {
            viewModel.ctaViewState.observe(viewLifecycleOwner, ctaViewStateObserver)
        }
    }

    fun onContextualSheetFireComplete() {
        sharedContextualViewModel.onContextualFireConfirmed()
    }

    private fun createBreakageReportingEventData(): SubscriptionEventData =
        SubscriptionEventData(
            featureName = "breakageReporting",
            subscriptionName = "getBreakageReportValues",
            params = JSONObject("""{ }"""),
        )

    override fun permissionsGrantedOnWhereby() {
        val roomParameters = "?skipMediaPermissionPrompt"
        webView?.loadUrl("${webView?.url.orEmpty()}$roomParameters")
    }

    fun onTabSwipeStarted() {
        if (isVisible && !isPdfVisible()) generateWebViewPreviewImage()
    }

    fun onTabSwipedAway() {
        // Dismiss browser UTI when leaving the tab so the omnibar is restored and we don't leave a
        // half-hidden address field / leftover nav chrome for the next visit. Skip Duck.ai: the
        // widget is the persistent chat input there.
        if (omnibar.viewMode != ViewMode.DuckAI) {
            nativeInputManager.hideNativeInput(animate = false)
        }
        viewModel.onTabSwipedAway()
        if (isPdfVisible()) generateWebViewPreviewImage()
    }

    fun launchTabSwitcherAfterTabsUndeleted() {
        viewModel.onLaunchTabSwitcherAfterTabsUndeletedRequest()
    }

    private fun launchSerpEasterEggLogoActivity(logoUrl: String) {
        omnibar.cancelEasterEggLogoAnimation()

        ViewCompat.setTransitionName(omnibar.daxIcon, logoUrl)
        val activityOptions =
            ActivityOptionsCompat
                .makeSceneTransitionAnimation(
                    requireActivity(),
                    omnibar.daxIcon,
                    logoUrl,
                ).toBundle()
        globalActivityStarter.start(
            context = requireContext(),
            params = EasterEggLogoScreen(logoUrl = logoUrl, transitionName = logoUrl),
            options = activityOptions,
        )
    }

    private fun configureBrowserTabKeyboardListener() {
        binding.root.rootView.keyboardVisibilityFlow()
            .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
            .distinctUntilChanged()
            .onEach { isVisible ->
                if (isVisible) {
                    viewModel.sendKeyboardFocusedPixel()
                }
                nativeInputManager.onKeyboardVisibilityChanged(isVisible)
            }
            .launchIn(lifecycleScope)
    }

    private fun setupContextualSheetHeightSync() {
        val container = binding.duckAiContextualFragmentContainer
        val browserLayout = binding.rootView

        fun updateContainerHeight(newHeight: Int) {
            if (newHeight <= 0) return
            val params = container.layoutParams
            if (params.height != newHeight) {
                params.height = newHeight
                container.layoutParams = params
            }
        }

        contextualSheetLayoutChangeListener?.let { browserLayout.removeOnLayoutChangeListener(it) }
        val layoutChangeListener =
            contextualSheetLayoutChangeListener ?: View.OnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                if (binding.duckAiContextualFragmentContainer.isVisible) {
                    val newHeight = bottom - top
                    val oldHeight = oldBottom - oldTop
                    if (newHeight != oldHeight) {
                        updateContainerHeight(newHeight)
                    }
                }
            }.also { contextualSheetLayoutChangeListener = it }
        browserLayout.addOnLayoutChangeListener(layoutChangeListener)

        browserLayout.post {
            updateContainerHeight(browserLayout.height)
        }
    }

    fun dismissDuckAiFireOnboardingCta() {
        viewModel.dismissDuckAiFireOnboardingCta()
    }

    fun refreshAutoComplete() {
        nativeInputManager.refreshChatSuggestions()
    }

    fun onChatDeleteConfirmed() {
        nativeInputManager.onChatDeleteConfirmed()
    }

    fun onChatDeleteCancelled() {
        nativeInputManager.onChatDeleteCancelled()
    }
}

private class JsOrientationHandler {
    /**
     * Updates the activity's orientation based on provided JS data
     *
     * @return response data
     */
    fun updateOrientation(
        data: JsCallbackData,
        browserTabFragment: BrowserTabFragment,
    ): JsCallbackData {
        val activity = browserTabFragment.activity
        val response =
            if (activity == null) {
                NO_ACTIVITY_ERROR
            } else if (!activity.isFullScreen()) {
                NOT_FULL_SCREEN_ERROR
            } else {
                val requestedOrientation = data.params.optString("orientation")
                val matchedOrientation = JsToNativeScreenOrientationMap.entries.find { it.jsValue == requestedOrientation }

                if (matchedOrientation == null) {
                    String.format(TYPE_ERROR, requestedOrientation)
                } else {
                    activity.requestedOrientation = matchedOrientation.nativeValue
                    EMPTY
                }
            }

        return JsCallbackData(
            JSONObject(response),
            data.featureName,
            data.method,
            data.id,
        )
    }

    private enum class JsToNativeScreenOrientationMap(
        val jsValue: String,
        val nativeValue: Int,
    ) {
        ANY("any", ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED),
        NATURAL("natural", ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED),
        LANDSCAPE("landscape", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE),
        PORTRAIT("portrait", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
        PORTRAIT_PRIMARY("portrait-primary", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
        PORTRAIT_SECONDARY("portrait-secondary", ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT),
        LANDSCAPE_PRIMARY("landscape-primary", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE),
        LANDSCAPE_SECONDARY("landscape-secondary", ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE),
    }

    companion object {
        const val EMPTY = """{}"""
        const val NOT_FULL_SCREEN_ERROR = """{"failure":{"name":"InvalidStateError","message":
            "The page needs to be fullscreen in order to call screen.orientation.lock()"}}"""
        const val TYPE_ERROR = """{"failure":{"name":"TypeError","message":
            "Failed to execute 'lock' on 'ScreenOrientation': The provided value '%s' is not a valid enum value of type OrientationLockType."}}"""
        const val NO_ACTIVITY_ERROR = """{"failure":{"name":"InvalidStateError","message":"The page is not tied to an activity"}}"""
    }
}

internal fun isNativeInputTabVisible(isResumed: Boolean, isHidden: Boolean, isSelected: Boolean, isCustomTab: Boolean): Boolean =
    isResumed && !isHidden && (isSelected || isCustomTab)

internal fun ViewMode.toTabContent(): TabContent = when (this) {
    is Pdf -> TabContent.Pdf
    ViewMode.NewTab, ViewMode.DuckAI, ViewMode.Error, ViewMode.SSLWarning, ViewMode.MaliciousSiteWarning -> TabContent.Other
    is Browser, is CustomTab -> TabContent.WebPage
}

/**
 * The mode after the tab navigated to a non Duck.ai url. This runs on every such navigation, so it must not turn
 * a mode that is not a web page (error, warning, new tab, PDF) into [Browser].
 */
internal fun ViewMode.afterDuckAiFullScreenDisabled(url: String): ViewMode = when (this) {
    ViewMode.Error, ViewMode.SSLWarning, ViewMode.MaliciousSiteWarning, ViewMode.NewTab, is Pdf -> this
    is Browser, is CustomTab, ViewMode.DuckAI -> Browser(url)
}
