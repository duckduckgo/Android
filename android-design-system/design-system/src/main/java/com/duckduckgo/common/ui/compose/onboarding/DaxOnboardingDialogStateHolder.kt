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

package com.duckduckgo.common.ui.compose.onboarding

import android.view.animation.AccelerateDecelerateInterpolator
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * State for one content key of the dialog.
 *
 * [shell] outlives the content key so the card can morph between steps. Everything else is created per content key.
 */
@Stable
internal class DaxOnboardingDialogStateHolder(
    val shell: DaxOnboardingDialogShell,
    val intro: DaxOnboardingDialogIntro,
    private val scope: CoroutineScope,
    private val inputs: State<DaxOnboardingDialogInputs>,
) {
    val cardSizeTracker = CardSizeTracker()
    private var placedContentWidth: Int? = null
    val replacingEnteredShell = shell.entered
    val scrollState = ScrollState(0)
    val focusedContentRequester = BringIntoViewRequester()
    var focusedChild by mutableStateOf<LayoutCoordinates?>(null)
    var scrollingContent by mutableStateOf<LayoutCoordinates?>(null)

    val motionScale: Float get() = inputs.value.motionScale
    val dismissOffsetPx: Int get() = inputs.value.dismissOffsetPx
    val motionEnabled: Boolean get() = motionScale != 0f

    val measuredTailBandHeight: Int
        get() {
            val latest = inputs.value
            return if (intro.settled) latest.animatedTailBand?.value ?: latest.tailBandHeight else latest.tailBandHeight
        }

    private fun renderedCardSize(): DaxOnboardingCardSize? = shell.cardSize.value.takeIf {
        it.height > 0 && inputs.value.boundsAnimationDuration != Duration.ZERO &&
            ((intro.settled && cardSizeTracker.hasMeasured) || (replacingEnteredShell && intro.animate && cardSizeTracker.bounded))
    }

    fun animatedHeight(): Int? = if (inputs.value.animateContentSizeChanges || !intro.settled) renderedCardSize()?.height else null

    fun renderedTailBandHeight(): Int =
        if (!inputs.value.animateContentSizeChanges && intro.settled) {
            measuredTailBandHeight
        } else {
            renderedCardSize()?.tailBandHeight ?: inputs.value.tailBandHeight
        }

    val bubbleShape: () -> DaxSpeechBubbleShape = {
        val placement = renderedTailPlacement()
        DaxSpeechBubbleShape(
            cornerRadius = DaxOnboardingDialogDefaults.CornerRadius,
            tailPosition = DaxSpeechBubbleTailPosition.Interpolated(placement.x, placement.y),
            tailBandHeightPx = renderedTailBandHeight(),
            depth = renderedTailDepth(),
            mirrorFraction = renderedTailMirror(),
        )
    }
    val shellAlpha: () -> Float = { if (tailAtRest()) 1f else shell.cardAlpha.value }
    val dismissAlpha: () -> Float = { if (tailAtRest()) 1f else shell.dismissAlpha.value }

    fun onContentPlaced(size: IntSize) {
        val previousWidth = placedContentWidth
        if (previousWidth == size.width) return
        placedContentWidth = size.width
        if (previousWidth != null || cardSizeTracker.naturalSize?.height != size.height) onContentSizeChanged(size)
    }

    fun onContentSizeChanged(size: IntSize) {
        // View hosts may measure at widths they never place.
        if (placedContentWidth != null && placedContentWidth != size.width) return
        inputs.value.state.updateContentHeight(intro.requestSkip, size.height)
        updateCardSize(DaxOnboardingCardSize(size.height, measuredTailBandHeight))
    }

    val hostMaximumCardHeight: Int?
        get() {
            val latest = inputs.value
            return latest.state.availableHeightPx?.let { (it - latest.dismissOffsetPx).coerceAtLeast(0) }
        }

    private fun maximumCardHeight(parentMaximum: Int) = minOf(hostMaximumCardHeight ?: Constraints.Infinity, parentMaximum)

    suspend fun observeCardHeightLimit() {
        snapshotFlow { maximumCardHeight(cardSizeTracker.placedMaxHeight ?: Constraints.Infinity) }.collect { maximum ->
            val size = cardSizeTracker.naturalSize ?: return@collect
            if (size.height.coerceAtMost(maximum) != cardSizeTracker.lastSize?.height) updateCardSize(size, maximum)
        }
    }

    private fun updateCardSize(
        size: DaxOnboardingCardSize,
        maximum: Int = maximumCardHeight(cardSizeTracker.placedMaxHeight ?: cardSizeTracker.measuredMaxHeight),
    ) {
        val latest = inputs.value
        cardSizeTracker.naturalSize = size
        val target = size.copy(height = size.height.coerceAtMost(maximum))
        cardSizeTracker.lastSize = target
        val awaitingMorph = replacingEnteredShell && intro.animate && !cardSizeTracker.hasMeasured && !intro.settled
        if (awaitingMorph) return
        scope.launch {
            if (latest.animateContentSizeChanges && cardSizeTracker.hasMeasured && intro.settled && latest.animate && latest.motionScale != 0f) {
                if (!shell.cardSize.isRunning || shell.cardSize.targetValue != target) {
                    shell.cardSize.animateTo(target, boundsTween(latest.boundsAnimationDuration))
                }
            } else {
                cardSizeTracker.hasMeasured = true
                shell.cardSize.snapTo(target)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun morphEnteredShell(boundsAnimationDuration: Duration) {
        if (!replacingEnteredShell) return
        val sizes = snapshotFlow { cardSizeTracker.lastSize }.filterNotNull()
        if (cardSizeTracker.bounded) {
            // The height limit can change after the replacement is measured.
            sizes.mapLatest { shell.cardSize.animateTo(it, boundsTween(boundsAnimationDuration)) }.firstOrNull()
        } else {
            sizes.firstOrNull()?.let { shell.cardSize.snapTo(it) }
        }
        cardSizeTracker.hasMeasured = true
    }

    private fun tailAtRest() = !intro.animate && !intro.finished

    private fun renderedTailPlacement() = if (tailAtRest()) tailPlacementFor(inputs.value.tail).toOffset() else shell.tailPlacement.value

    private fun renderedTailDepth() = if (tailAtRest()) { if (inputs.value.tailExtended) 1f else 0f } else shell.tailDepth.value

    private fun renderedTailMirror() = if (tailAtRest()) tailPlacementFor(inputs.value.tail).mirrorFraction else shell.tailMirror.value
}

/** The caller's latest parameters, read by the holder during composition and when a layout, draw or effect callback runs. */
internal data class DaxOnboardingDialogInputs(
    val state: DaxOnboardingDialogStateImpl,
    val animate: Boolean,
    val tail: DaxOnboardingDialogTail,
    val tailExtended: Boolean,
    val boundsAnimationDuration: Duration,
    val dismissOffsetPx: Int,
    val motionScale: Float,
    val animateContentSizeChanges: Boolean,
    val tailBandHeight: Int,
    val animatedTailBand: State<Int>?,
)

internal class CardSizeTracker {
    var naturalSize: DaxOnboardingCardSize? = null
    var lastSize by mutableStateOf<DaxOnboardingCardSize?>(null)
    var hasMeasured = false
    var measuredMaxHeight = Int.MAX_VALUE
    var placedMaxHeight by mutableStateOf<Int?>(null)
    val bounded: Boolean get() = measuredMaxHeight != Int.MAX_VALUE
}

@Composable
internal fun rememberDaxOnboardingDialogStateHolder(
    contentKey: String,
    state: DaxOnboardingDialogStateImpl,
    animate: Boolean,
    entryDelay: Duration,
    tail: DaxOnboardingDialogTail,
    tailExtended: Boolean,
    boundsAnimationDuration: Duration,
    animateContentSizeChanges: Boolean,
): DaxOnboardingDialogStateHolder {
    val inInspectionMode = LocalInspectionMode.current
    val compositionScope = rememberCoroutineScope()
    val motionScale = compositionScope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val intro = remember(contentKey) { DaxOnboardingDialogIntro(animate && motionScale != 0f && !inInspectionMode, entryDelay) }
    val shell = remember { DaxOnboardingDialogShell(initiallyVisible = !intro.animate, tail = tail, tailExtended = tailExtended) }
    val density = LocalDensity.current
    val dismissOffsetPx = with(density) { DaxOnboardingDialogDefaults.DismissOffset.roundToPx() }
    val tailBandHeight = if (tail == DaxOnboardingDialogTail.None) 0 else with(density) { onboardingTailBandHeightPx() }
    val animatedTailBand = if (animateContentSizeChanges) {
        null
    } else {
        animateIntAsState(
            targetValue = tailBandHeight,
            animationSpec = if (intro.settled && animate && motionScale != 0f) boundsTween(boundsAnimationDuration) else snap(),
            label = "Onboarding tail band",
        )
    }
    val inputs = rememberUpdatedState(
        DaxOnboardingDialogInputs(
            state, animate, tail, tailExtended, boundsAnimationDuration, dismissOffsetPx, motionScale,
            animateContentSizeChanges, tailBandHeight, animatedTailBand,
        ),
    )
    return remember(intro) { DaxOnboardingDialogStateHolder(shell, intro, compositionScope, inputs) }
}

@Composable
internal fun DaxOnboardingDialogEffects(
    holder: DaxOnboardingDialogStateHolder,
    contentKey: String,
    state: DaxOnboardingDialogStateImpl,
    animate: Boolean,
    tail: DaxOnboardingDialogTail,
    tailExtended: Boolean,
    boundsAnimationDuration: Duration,
    hasHeader: Boolean,
    hasTitle: Boolean,
    onIntroFinished: (contentKey: String) -> Unit,
) {
    val intro = holder.intro
    val shell = holder.shell
    val motionScale = holder.motionScale
    val settled = intro.settled
    val requestSkip = intro.requestSkip
    val latestOnIntroFinished by rememberUpdatedState(onIntroFinished)
    val latestTail by rememberUpdatedState(tail)
    val latestTailExtended by rememberUpdatedState(tailExtended)
    val latestHasHeader by rememberUpdatedState(hasHeader)
    val latestHasTitle by rememberUpdatedState(hasTitle)

    DisposableEffect(state, contentKey) {
        state.attach(requestSkip, !settled)
        onDispose { state.detach(requestSkip) }
    }
    SideEffect { state.updateAnimating(requestSkip, !settled) }

    LaunchedEffect(intro, intro.phase, intro.skipRequested) {
        intro.runPhase(
            shell = shell,
            hasHeader = { latestHasHeader },
            morphEnteredShell = { holder.morphEnteredShell(boundsAnimationDuration) },
            settleShell = { shell.settle(latestTail, latestTailExtended, holder.cardSizeTracker.lastSize) },
            hasTitle = { latestHasTitle },
            onFinished = {
                state.updateAnimating(requestSkip, false)
                latestOnIntroFinished(contentKey)
            },
        )
    }

    LaunchedEffect(holder) {
        holder.observeCardHeightLimit()
    }

    val animateTailPosition = if (settled) animate else intro.animate
    LaunchedEffect(contentKey, tail, animateTailPosition, motionScale, boundsAnimationDuration) {
        val target = tailPlacementFor(tail)
        if (!target.present) {
            // Keep the position until the tail is out of sight, including during an interrupted retraction.
            snapshotFlow { holder.renderedTailBandHeight() }.firstOrNull { it == 0 } ?: return@LaunchedEffect
            shell.tailPlacement.snapTo(target.toOffset())
            shell.tailMirror.snapTo(target.mirrorFraction)
            return@LaunchedEffect
        }
        if (animateTailPosition && motionScale != 0f && shell.tailPlacement.value.y > 0f && holder.renderedTailBandHeight() > 0) {
            val duration = DaxOnboardingDialogDefaults.TailPositionDuration.inWholeMilliseconds.toInt()
            coroutineScope {
                launch { shell.tailPlacement.animateTo(target.toOffset(), tween(duration, easing = FastOutSlowInEasing)) }
                launch { shell.tailMirror.animateTo(target.mirrorFraction, tween(duration, easing = FastOutSlowInEasing)) }
            }
        } else {
            shell.tailPlacement.snapTo(target.toOffset())
            shell.tailMirror.snapTo(target.mirrorFraction)
        }
    }
    // The tail is already at depth when content introduces itself; only a settled change animates.
    LaunchedEffect(contentKey, tailExtended, animate, settled) {
        val target = if (tailExtended) 1f else 0f
        if (settled && animate && motionScale != 0f) {
            shell.tailDepth.animateTo(
                target,
                tween(DaxOnboardingDialogDefaults.ContentFadeDuration.inWholeMilliseconds.toInt(), easing = FastOutSlowInEasing),
            )
        } else {
            shell.tailDepth.snapTo(target)
        }
    }

    LaunchedEffect(contentKey, holder.scrollState) {
        snapshotFlow { Triple(holder.scrollState.viewportSize, holder.focusedChild, holder.scrollingContent) }
            .collectLatest { (viewportHeight, child, parent) ->
                if (viewportHeight > 0 && child?.isAttached == true && parent?.isAttached == true) {
                    holder.focusedContentRequester.bringIntoView(parent.localBoundingBoxOf(child, clipBounds = false))
                }
            }
    }
}

private val BoundsAnimationEasing = Easing(AccelerateDecelerateInterpolator()::getInterpolation)

private fun <T> boundsTween(duration: Duration) = tween<T>(duration.inWholeMilliseconds.toInt(), easing = BoundsAnimationEasing)
