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

package com.duckduckgo.sync.impl.ui.pairing.read.camera

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewPropertyAnimator
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.core.os.BundleCompat
import androidx.core.os.bundleOf
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.doOnLayout
import androidx.core.view.doOnPreDraw
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.airbnb.lottie.LottieAnimationView
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoFragment
import com.duckduckgo.common.ui.view.toPx
import com.duckduckgo.common.utils.FragmentViewModelFactory
import com.duckduckgo.di.scopes.FragmentScope
import com.duckduckgo.sync.impl.R
import com.duckduckgo.sync.impl.databinding.FragmentReadSyncCodeCameraBinding
import com.duckduckgo.sync.impl.setup.SyncPairingUrl
import com.duckduckgo.sync.impl.setup.SyncPairingUrlFeature
import com.duckduckgo.sync.impl.ui.SyncEntryPoint
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel
import com.duckduckgo.sync.impl.ui.pairing.read.ReadSyncCodeViewModel.Page
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraIntroViewModel.Command
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraIntroViewModel.Command.ExpandScannerCutout
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraIntroViewModel.Command.OpenPermissionSettings
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraIntroViewModel.Command.PlayIntroAnimation
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraIntroViewModel.Command.RequestCameraPermission
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraIntroViewModel.Command.ResumeCamera
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraIntroViewModel.ViewMode
import com.duckduckgo.sync.impl.ui.pairing.read.camera.ReadSyncCodeCameraIntroViewModel.ViewState
import com.google.zxing.BarcodeFormat.QR_CODE
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@InjectWith(FragmentScope::class)
class ReadSyncCodeCameraFragment : DuckDuckGoFragment() {
    private var _binding: FragmentReadSyncCodeCameraBinding? = null
    private val binding
        get() = requireNotNull(_binding) {
            "Fragment $this tried to access ViewBinding outside of View's lifecycle."
        }

    private val entryPoint: SyncEntryPoint
        get() = requireNotNull(BundleCompat.getSerializable(requireArguments(), ENTRY_POINT_ARG, SyncEntryPoint::class.java)) {
            "Missing fragment argument: '$ENTRY_POINT_ARG'"
        }

    private val launchSource: String
        get() = requireNotNull(requireArguments().getString(LAUNCH_SOURCE_ARG)) {
            "Missing fragment argument: '$LAUNCH_SOURCE_ARG'"
        }

    @Inject
    lateinit var viewModelFactory: FragmentViewModelFactory

    @Inject
    lateinit var syncCodeViewModelFactory: ReadSyncCodeViewModel.Factory

    @Inject
    lateinit var syncPairingUrlFeature: SyncPairingUrlFeature

    private val animationViewModel by viewModels<ReadSyncCodeCameraIntroViewModel> { viewModelFactory }

    private val syncCodeViewModel by activityViewModels<ReadSyncCodeViewModel> {
        ReadSyncCodeViewModel.Factory.Provider(syncCodeViewModelFactory, entryPoint, launchSource)
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        RequestPermission(),
    ) {
        animationViewModel.onCameraPermissionResult()
    }

    private var resetAnimationListener: OneShotPreDrawListener? = null
    private var cutoutAnimator: ValueAnimator? = null
    private var introFadeOutAnimator: ViewPropertyAnimator? = null
    private val introCutoutBounds = RectF()

    private val introAnimation: LottieAnimationView
        get() = binding.includeIntro.introAnimation

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentReadSyncCodeCameraBinding.inflate(inflater)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)

        configureInstructions()
        configureIntroAnimation()
        configureIntroCardPosition()
        configureGotItButton()
        configureChangePermissionsButton()
        configureScanner()
        configureCutout()

        observeUiEvents()
    }

    private fun configureInstructions() {
        val hasQrCodeTab = Page.QR_CODE in syncCodeViewModel.pages
        if (hasQrCodeTab) {
            val headline = R.string.sync_simplified_scanner_camera_header_headline_v2
            binding.includeIntro.pairingHeader.setHeadline(headline)
            binding.includeCamera.scannerHeader.setHeadline(headline)
            binding.includeNoHardware.pairingHeader.setHeadline(headline)
        }
        if (!syncPairingUrlFeature.isEnabled) return
        val body = if (hasQrCodeTab) {
            R.string.sync_simplified_scanner_camera_header_body_pairing_url_v3
        } else {
            R.string.sync_simplified_scanner_camera_header_body_pairing_url_v2
        }
        binding.includeIntro.pairingHeader.setBody(body, SyncPairingUrl.INSTRUCTIONS_URL)
        binding.includeCamera.scannerHeader.setBody(body, SyncPairingUrl.INSTRUCTIONS_URL)
        binding.includeNoHardware.pairingHeader.setBody(body, SyncPairingUrl.INSTRUCTIONS_URL)
    }

    override fun onResume() {
        super.onResume()
        animationViewModel.refreshCameraPermissionState()
        animationViewModel.requestAnimationStart()
    }

    override fun onPause() {
        binding.includeCamera.barcodeView.pause()
        introAnimation.pauseAnimation()

        // onPause can fire while the view is still on screen so rewinding immediately
        // would show a visible jump. By the next pre-draw the view is guaranteed
        // to be off-screen, so the rewind is never seen.
        resetAnimationListener?.removeListener()
        resetAnimationListener = introAnimation.doOnPreDraw {
            resetAnimationListener = null
            if (_binding == null) return@doOnPreDraw
            if (!animationViewModel.viewState.value.animationFinished) {
                introAnimation.progress = 0f
            }
        }

        cutoutAnimator?.cancel()
        cutoutAnimator = null
        // Reset only on a pager page switch, which pauses just this fragment once its page is
        // already off-screen. Anything that pauses the whole activity (closing, minimizing,
        // system dialogs) keeps the view visible, where the resize would show as a jump.
        val isPageSwitch = requireActivity().lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (isPageSwitch) {
            binding.includeCamera.scannerOverlay.cutoutSizeFraction = CUTOUT_FRACTION_START
        }
        super.onPause()
    }

    override fun onDestroyView() {
        cutoutAnimator?.cancel()
        cutoutAnimator = null
        introFadeOutAnimator?.cancel()
        introFadeOutAnimator = null
        resetAnimationListener = null
        _binding = null
        super.onDestroyView()
    }

    private fun observeUiEvents() {
        animationViewModel
            .viewState
            .flowWithLifecycle(viewLifecycleOwner.lifecycle)
            .onEach { renderIntroAnimationViewState(it) }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        animationViewModel
            .commands
            .flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.CREATED)
            .onEach { processIntroAnimationCommand(it) }
            .launchIn(viewLifecycleOwner.lifecycleScope)
    }

    private fun renderIntroAnimationViewState(viewState: ViewState) {
        renderIntroOverCamera(isVisible = viewState.viewMode == ViewMode.Intro)

        binding.includeNoPermission.root.isVisible = viewState.viewMode == ViewMode.NoCameraPermission

        binding.includeNoHardware.root.isVisible = viewState.viewMode == ViewMode.NoCameraAvailable

        val isCameraMode = viewState.viewMode == ViewMode.Camera
        binding.includeCamera.root.isVisible = viewState.showCameraPreview
        binding.includeCamera.scannerHeader.isInvisible = !isCameraMode
        binding.includeCamera.scannerOverlay.isCutoutVisible = isCameraMode

        if (viewState.animationFinished) {
            introAnimation.progress = 1f
        }
    }

    private fun processIntroAnimationCommand(command: Command) {
        when (command) {
            PlayIntroAnimation -> {
                resetAnimationListener?.removeListener()
                resetAnimationListener = null
                introAnimation.playAnimation()
            }

            RequestCameraPermission -> {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }

            OpenPermissionSettings -> {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", requireContext().packageName, null),
                )
                startActivity(intent)
            }

            ResumeCamera -> {
                if (isResumed) binding.includeCamera.barcodeView.resume()
            }

            ExpandScannerCutout -> {
                runCutoutAnimation()
            }
        }
    }

    private fun renderIntroOverCamera(isVisible: Boolean) {
        val intro = binding.includeIntro.root
        when {
            isVisible -> {
                introFadeOutAnimator?.cancel()
                introFadeOutAnimator = null
                intro.alpha = 1f
                intro.isVisible = true
            }

            intro.isVisible && introFadeOutAnimator == null -> {
                introFadeOutAnimator = intro.animate()
                    .alpha(0f)
                    .setDuration(INTRO_FADE_OUT_DURATION_MS)
                    .withEndAction {
                        introFadeOutAnimator = null
                        intro.isGone = true
                        intro.alpha = 1f
                    }
                    .apply { start() }
            }
        }
    }

    private fun configureIntroCardPosition() {
        binding.includeIntro.root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            alignIntroCardWithCutout()
        }
    }

    private fun alignIntroCardWithCutout() {
        val intro = _binding?.includeIntro ?: return
        val frame = intro.root
        val card = intro.introCard
        if (frame.width == 0 || frame.height == 0) return

        val fraction = expandedCutoutFraction(frame.width, frame.height, intro.pairingHeader.bottom)
        CameraScannerOverlayView.setCutoutBounds(introCutoutBounds, frame.width, frame.height, fraction)
        card.translationY = introCutoutBounds.centerY() - (card.top + card.height / 2f)
    }

    private fun configureIntroAnimation() {
        introAnimation.addAnimatorListener(createIntroAnimationListener())
    }

    private fun createIntroAnimationListener(): Animator.AnimatorListener {
        return object : AnimatorListenerAdapter() {
            private var cancelled = false

            override fun onAnimationStart(animation: Animator) {
                cancelled = false
            }

            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (!cancelled) {
                    animationViewModel.onAnimationFinished()
                }
            }
        }
    }

    private fun configureGotItButton() {
        binding.includeIntro.gotItButton.setOnClickListener {
            if (introAnimation.isAnimating) {
                introAnimation.cancelAnimation()
            }
            animationViewModel.onScanButtonClicked()
        }
    }

    private fun configureChangePermissionsButton() {
        binding.includeNoPermission.changePermissionsButton.setOnClickListener {
            animationViewModel.onGoToPermissionSettingsClicked()
        }
    }

    private fun configureScanner() {
        viewLifecycleOwner.lifecycleScope.launch {
            binding.includeCamera.barcodeView.decoderFactory = DefaultDecoderFactory(listOf(QR_CODE))

            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                binding.includeCamera.barcodeView.decodeContinuous { barcode ->
                    // We run the camera behind the intro, but we don't want to pick up a code
                    // until the user has seen the instructions.
                    if (animationViewModel.viewState.value.viewMode != ViewMode.Camera) return@decodeContinuous
                    binding.includeCamera.barcodeView.stopDecoding()
                    syncCodeViewModel.processScannedCode(barcode.text)
                }
                try {
                    awaitCancellation()
                } finally {
                    binding.includeCamera.barcodeView.stopDecoding()
                }
            }
        }
    }

    private fun configureCutout() {
        binding.includeCamera.scannerOverlay.cutoutSizeFraction = CUTOUT_FRACTION_START
    }

    private fun runCutoutAnimation() {
        if (cutoutAnimator?.isStarted == true) return

        binding.includeCamera.scannerHeader.doOnLayout {
            val overlay = _binding?.includeCamera?.scannerOverlay ?: return@doOnLayout
            val header = _binding?.includeCamera?.scannerHeader ?: return@doOnLayout
            if (cutoutAnimator?.isStarted == true) return@doOnLayout

            val endFraction = expandedCutoutFraction(overlay.width, overlay.height, header.bottom)
            val startFraction = CUTOUT_FRACTION_START.coerceAtMost(endFraction)

            if (overlay.cutoutSizeFraction == endFraction) return@doOnLayout
            if (startFraction == endFraction) {
                overlay.cutoutSizeFraction = endFraction
                return@doOnLayout
            }

            cutoutAnimator = ValueAnimator.ofFloat(startFraction, endFraction).apply {
                startDelay = CUTOUT_ANIMATION_START_DELAY_MS // Short delay to let the camera initialize
                duration = CUTOUT_ANIMATION_DURATION_MS
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { animator ->
                    overlay.cutoutSizeFraction = animator.animatedValue as Float
                }
                start()
            }
        }
    }

    // On tall phone screens the expanded cutout never reaches the header. But on frames with
    // less free height (tablets, split screen, landscape, large fonts) the square would collide
    // with the text, so its size is capped instead.
    private fun expandedCutoutFraction(
        frameWidth: Int,
        frameHeight: Int,
        headerBottom: Int,
    ): Float {
        val minDimension = minOf(frameWidth, frameHeight).toFloat()
        val clearance = headerBottom + CUTOUT_HEADER_GAP_DP.toPx()
        val maxSide = frameHeight - clearance / CameraScannerOverlayView.CUTOUT_TOP_SPACE_FRACTION
        return CUTOUT_FRACTION_END
            .coerceAtMost(maxSide / minDimension)
            .coerceAtLeast(CUTOUT_MIN_SIDE_DP.toPx() / minDimension)
    }

    companion object {
        private const val ENTRY_POINT_ARG = "entry_point"
        private const val LAUNCH_SOURCE_ARG = "launch_source"

        fun instance(
            entryPoint: SyncEntryPoint,
            launchSource: String,
        ) = ReadSyncCodeCameraFragment().apply {
            arguments = bundleOf(
                ENTRY_POINT_ARG to entryPoint,
                LAUNCH_SOURCE_ARG to launchSource,
            )
        }

        private const val CUTOUT_FRACTION_START = 0.53f
        private const val CUTOUT_FRACTION_END = 0.72f
        private const val CUTOUT_HEADER_GAP_DP = 16
        private const val CUTOUT_MIN_SIDE_DP = 140f

        private const val CUTOUT_ANIMATION_START_DELAY_MS = 100L
        private const val CUTOUT_ANIMATION_DURATION_MS = 450L

        private const val INTRO_FADE_OUT_DURATION_MS = 200L
    }
}
