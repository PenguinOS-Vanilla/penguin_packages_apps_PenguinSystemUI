/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.statusbar.quickactions.popups.ui.compose

import com.android.systemui.statusbar.quickactions.liveactivity.ui.compose.LiveActivityPopup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.android.systemui.res.R
import com.android.systemui.statusbar.quickactions.alarm.ui.compose.AlarmPopup
import com.android.systemui.statusbar.quickactions.av.ui.compose.AvControlsChipPopup
import com.android.systemui.statusbar.quickactions.flashlight.ui.compose.FlashlightPopup
import com.android.systemui.statusbar.quickactions.livescore.ui.compose.LiveScorePopup
import com.android.systemui.statusbar.quickactions.dynamicisland.media.ui.compose.MediaControlPopup
import com.android.systemui.statusbar.quickactions.dynamicisland.media.ui.compose.RedesignedMediaPopup
import com.android.systemui.statusbar.quickactions.dynamicisland.media.ui.compose.LyricsCard
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipId
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.screenrecord.ui.compose.ScreenRecordPopup
import com.android.systemui.statusbar.quickactions.sharescreen.ui.compose.ShareScreenPrivacyIndicatorPopup
import com.android.systemui.statusbar.quickactions.stopwatch.ui.compose.StopwatchPopup
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings.POPUP_COLOR_MODE_BLUR
import kotlinx.coroutines.launch

@Composable
fun StatusBarPopup(
    viewModel: PopupChipModel.Shown,
    isVisible: Boolean,
    chipBoundsInScreen: Rect? = null,
    canPage: Boolean = false,
    pageDirection: Int = 1,
    onPage: (Int) -> Unit = {},
    cos: Boolean = false,
    stackedChips: List<PopupChipModel.Shown>? = null,
) {
    val stacked = stackedChips != null
    val density = Density(LocalContext.current)
    val statusBarHeightPx =
        with(density) { dimensionResource(R.dimen.status_bar_height).roundToPx() }
    val edgePaddingPx = with(density) { PopupEdgePadding.roundToPx() }
    val cardLayout = rememberIslandCardLayout()
    val topOffsetPx = with(density) { cardLayout.topOffset.roundToPx() }
    val cameraBottomPx = LocalView.current.rootWindowInsets?.displayCutout?.let { cutout ->
        cutout.boundingRectTop.takeUnless { it.isEmpty }?.bottom
    }
    val popupTopPx = chipBoundsInScreen?.top?.toInt()
    // The capsule is drawn over the camera with a translation, away from where it is laid out.
    val chipCenterX = chipBoundsInScreen?.center?.x
    val positionProvider =
        remember(
            popupTopPx,
            chipCenterX,
            cameraBottomPx,
            statusBarHeightPx,
            edgePaddingPx,
            cardLayout.coverCutout,
            topOffsetPx,
        ) {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect,
                    windowSize: IntSize,
                    layoutDirection: LayoutDirection,
                    popupContentSize: IntSize,
                ): IntOffset =
                    IntOffset(
                        x =
                            if (chipCenterX != null) {
                                val maxX =
                                    (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                                (chipCenterX - popupContentSize.width / 2f)
                                    .roundToInt()
                                    .coerceIn(0, maxX)
                            } else {
                                anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
                            },
                        y =
                            if (popupTopPx != null) {
                                // Over the cutout the card opens from the top of the capsule.
                                val top = popupTopPx - edgePaddingPx
                                (if (cardLayout.coverCutout) top
                                    else top.coerceAtLeast(cameraBottomPx ?: 0))
                                    .plus(topOffsetPx)
                                    .coerceAtLeast(-edgePaddingPx)
                            } else anchorBounds.top + statusBarHeightPx + topOffsetPx,
                    )
            }
        }
    Popup(
        popupPositionProvider = positionProvider,
        properties =
            PopupProperties(
                focusable = true,
                dismissOnBackPress = true,
                dismissOnClickOutside = true,
            ),
        onDismissRequest = { viewModel.hidePopup() },
    ) {
        val popupView = LocalView.current
        DisposableEffect(popupView) {
            val root = popupView.rootView
            val lp = root.layoutParams as? WindowManager.LayoutParams
            if (lp != null && lp.layoutInDisplayCutoutMode != LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS) {
                lp.layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                root.context.getSystemService(WindowManager::class.java)?.updateViewLayout(root, lp)
            }
            onDispose {}
        }
        var popupBoundsInScreen by remember { mutableStateOf<Rect?>(null) }

        val transformOrigin by remember {
            derivedStateOf {
                val chip = chipBoundsInScreen
                val popup = popupBoundsInScreen
                if (chip == null || popup == null || popup.width <= 0f) {
                    TransformOrigin(0.5f, 0f)
                } else {
                    val pivotX =
                        ((chip.center.x - popup.left) / popup.width).coerceIn(0.05f, 0.95f)
                    val pivotY =
                        if (popup.height > 0f) {
                            ((chip.center.y - popup.top) / popup.height).coerceIn(0f, 0.3f)
                        } else {
                            0f
                        }
                    TransformOrigin(pivotX, pivotY)
                }
            }
        }

        val initialScaleFromChip by remember {
            derivedStateOf {
                val chip = chipBoundsInScreen
                val popup = popupBoundsInScreen
                if (chip == null || popup == null || popup.width <= 0f || popup.height <= 0f) {
                    Offset(0.4f, 0.4f)
                } else {
                    Offset(
                        x = (chip.width / popup.width).coerceIn(0.2f, 1f),
                        y = (chip.height / popup.height).coerceIn(0.15f, 1f),
                    )
                }
            }
        }

        val scaleX = remember { Animatable(initialScaleFromChip.x) }
        val scaleY = remember { Animatable(initialScaleFromChip.y) }
        val alpha = remember { Animatable(0f) }
        val translationY = remember { Animatable(-24f) }
        val cardShiftX = remember { Animatable(0f) }
        val reveal = remember { Animatable(1f) }
        val veil = remember { Animatable(0f) }
        val cosCornerPx = with(density) { CosCardCorner.toPx() }
        val blur = remember { Animatable(0f) }
        // Fluid motion: 0 is the island capsule, 1 the full card; the spring may pass 1.
        val morph = remember { Animatable(1f) }
        val fluidBlurPx = with(density) { FluidBlur.toPx() }
        val fluidCornerPx = with(density) { FluidCardCorner.toPx() }
        var stackTopCardHeight by remember { mutableFloatStateOf(0f) }
        // The window blur ignores the veil and the layer alpha, so it fades with them.
        val glassAlpha = remember { { alpha.value * (1f - veil.value) } }
        val fluid = rememberFluidIslandMotion()
        val colorMode = rememberPopupColorMode()
        val skipMotionOnDismiss = colorMode == POPUP_COLOR_MODE_BLUR

        LaunchedEffect(isVisible, popupBoundsInScreen != null) {
            if (cos && !fluid) {
                val chip = chipBoundsInScreen
                val popup = popupBoundsInScreen
                val fromX = if (chip != null && popup != null) chip.center.x - popup.center.x else 0f
                // A stack grows down from its top edge; a single card grows from its centre.
                val fromY =
                    when {
                        chip == null || popup == null -> 0f
                        stacked -> chip.center.y - popup.top - popup.width * 0.12f * 0.4f / 2f
                        else -> chip.center.y - popup.center.y
                    }
                if (isVisible && popup != null) {
                    scaleX.snapTo(0.4f)
                    scaleY.snapTo(0.4f)
                    cardShiftX.snapTo(fromX)
                    translationY.snapTo(fromY)
                    reveal.snapTo(0f)
                    veil.snapTo(1f)
                    blur.snapTo(0f)
                    alpha.snapTo(1f)
                    coroutineScope {
                        launch { cardShiftX.animateTo(0f, tween(300, easing = CosCardGrow)) }
                        launch { translationY.animateTo(0f, tween(300, easing = CosCardGrow)) }
                        launch { reveal.animateTo(1f, tween(300, easing = CosCardGrow)) }
                        launch { veil.animateTo(0f, tween(200, delayMillis = 100, easing = CosCardEase)) }
                        for (scale in listOf(scaleX, scaleY)) {
                            launch {
                                scale.animateTo(1.03f, tween(300, easing = CosCardGrow))
                                scale.animateTo(1f, tween(300, easing = CosCardEase))
                            }
                        }
                    }
                } else if (!isVisible) {
                    coroutineScope {
                        for (scale in listOf(scaleX, scaleY)) {
                            launch { scale.animateTo(0.4f, tween(400, easing = CosCardEase)) }
                        }
                        launch { cardShiftX.animateTo(fromX, tween(400, easing = CosCardMove)) }
                        launch { translationY.animateTo(fromY, tween(400, easing = CosCardMove)) }
                        launch { reveal.animateTo(0f, tween(400, easing = CosCardEase)) }
                        veil.animateTo(1f, tween(200, easing = CosCardEase))
                    }
                }
                return@LaunchedEffect
            }
            if (fluid) {
                if (isVisible && popupBoundsInScreen != null) {
                    // The island itself grows into the card: black at first, its content
                    // sharpening out of a blur as the spring settles.
                    scaleX.snapTo(1f)
                    scaleY.snapTo(1f)
                    translationY.snapTo(0f)
                    morph.snapTo(0f)
                    veil.snapTo(1f)
                    blur.snapTo(fluidBlurPx)
                    alpha.snapTo(1f)
                    coroutineScope {
                        launch { morph.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 320f)) }
                        launch {
                            veil.animateTo(0f, tween(240, delayMillis = 110, easing = FastOutSlowInEasing))
                        }
                        launch {
                            blur.animateTo(0f, tween(320, delayMillis = 60, easing = FastOutSlowInEasing))
                        }
                    }
                } else if (!isVisible) {
                    coroutineScope {
                        launch { veil.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) }
                        launch { blur.animateTo(fluidBlurPx, tween(160)) }
                        launch {
                            morph.animateTo(
                                0f,
                                spring(dampingRatio = 0.86f, stiffness = 420f, visibilityThreshold = 0.002f),
                            )
                        }
                    }
                }
                return@LaunchedEffect
            }
            if (isVisible && popupBoundsInScreen != null) {
                scaleX.snapTo(initialScaleFromChip.x)
                scaleY.snapTo(initialScaleFromChip.y)
                alpha.snapTo(0f)
                translationY.snapTo(-24f)
                coroutineScope {
                    launch {
                        scaleX.animateTo(
                            targetValue = 1f,
                            animationSpec =
                                spring(
                                    dampingRatio = 0.72f,
                                    stiffness = 520f,
                                ),
                        )
                    }
                    launch {
                        scaleY.animateTo(
                            targetValue = 1f,
                            animationSpec =
                                spring(
                                    dampingRatio = 0.76f,
                                    stiffness = 520f,
                                ),
                        )
                    }
                    launch {
                        translationY.animateTo(
                            targetValue = 0f,
                            animationSpec =
                                spring(
                                    dampingRatio = 0.72f,
                                    stiffness = 520f,
                                ),
                        )
                    }
                    launch {
                        alpha.animateTo(
                            1f,
                            animationSpec = tween(190, easing = FastOutSlowInEasing),
                        )
                    }
                }
            } else if (!isVisible) {
                if (skipMotionOnDismiss) {
                    coroutineScope {
                        launch {
                            scaleX.animateTo(
                                targetValue = 0.01f,
                                animationSpec = tween(130),
                            )
                        }
                        launch {
                            scaleY.animateTo(
                                targetValue = 0.01f,
                                animationSpec = tween(130),
                            )
                        }
                        launch { alpha.animateTo(0f, animationSpec = tween(120)) }
                    }
                } else {
                    coroutineScope {
                        launch {
                            scaleX.animateTo(
                                targetValue = initialScaleFromChip.x,
                                animationSpec =
                                    spring(
                                        dampingRatio = 0.8f,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                            )
                        }
                        launch {
                            scaleY.animateTo(
                                targetValue = initialScaleFromChip.y,
                                animationSpec =
                                    spring(
                                        dampingRatio = 0.8f,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                            )
                        }
                        launch {
                            translationY.animateTo(-16f, animationSpec = spring(stiffness = Spring.StiffnessMedium))
                        }
                        launch { alpha.animateTo(0f, animationSpec = tween(160)) }
                    }
                }
            }
        }

        DisposableEffect(popupView) {
            val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                if (!hasFocus) {
                    viewModel.hidePopup()
                }
            }
            popupView.viewTreeObserver.addOnWindowFocusChangeListener(listener)
            onDispose {
                popupView.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
            }
        }

        AnimatedVisibility(
            visible = isVisible,
            enter = if (cos || fluid) EnterTransition.None else fadeIn(animationSpec = tween(60)),
            exit =
                if (cos && !fluid) fadeOut(tween(50, delayMillis = CosCardCloseMillis - 50))
                else if (fluid) fadeOut(tween(50, delayMillis = FluidCardCloseMillis - 50))
                else fadeOut(animationSpec = tween(160)),
        ) {
            val pagerScope = rememberCoroutineScope()
            val pageFollow = remember { Animatable(0f) }
            var pageAccumulator by remember { mutableFloatStateOf(0f) }
            val pageThresholdPx = with(density) { 56.dp.toPx() }
            val maxFollowPx = with(density) { 40.dp.toPx() }
            val currentOnPage by rememberUpdatedState(onPage)

            Box(
                modifier =
                    Modifier.padding(horizontal = cardLayout.sideMargin, vertical = PopupEdgePadding)
                        .wrapContentSize()
                        .onGloballyPositioned { coordinates ->
                            popupBoundsInScreen = coordinates.boundsInScreen(popupView)
                        }
                        .graphicsLayer {
                            this.scaleX = scaleX.value
                            this.scaleY = scaleY.value
                            this.alpha = alpha.value
                            this.translationY = translationY.value
                            val radius = blur.value
                            renderEffect =
                                if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal)
                                else null
                            if (cos && !fluid) {
                                this.translationX = cardShiftX.value
                                this.transformOrigin =
                                    if (stacked) TransformOrigin(0.5f, 0f) else TransformOrigin.Center
                                val f = reveal.value
                                this.clip = f < 1f
                                if (this.clip) {
                                    this.shape =
                                        CosRevealShape(
                                            f,
                                            cosCornerPx,
                                            anchorTop = stacked,
                                            foldHeight =
                                                if (stacked && !isVisible) stackTopCardHeight
                                                else 0f,
                                        )
                                }
                            } else if (fluid) {
                                this.transformOrigin = transformOrigin
                                val f = morph.value
                                // Past 1 the spring swells the card a touch before it settles.
                                val swell = 1f + (f - 1f).coerceAtLeast(0f) * 0.5f
                                this.scaleX = swell
                                this.scaleY = swell
                                val chip = chipBoundsInScreen
                                val popup = popupBoundsInScreen
                                this.clip = f < 0.999f && chip != null && popup != null
                                if (this.clip && chip != null && popup != null) {
                                    this.shape =
                                        IslandMorphShape(
                                            chip.translate(-popup.left, -popup.top),
                                            f,
                                            fluidCornerPx,
                                        )
                                }
                            } else {
                                this.transformOrigin = transformOrigin
                            }
                        }
                        .then(
                            if (cos || fluid) {
                                Modifier.drawWithContent {
                                    drawContent()
                                    val v = veil.value
                                    if (v > 0f) {
                                        if (stacked) {
                                            // Only the top card comes out of the island; the
                                            // rest slide out from under it.
                                            drawRoundRect(
                                                Color.Black,
                                                size = Size(size.width, stackTopCardHeight),
                                                cornerRadius = CornerRadius(cosCornerPx),
                                                alpha = v,
                                            )
                                        } else {
                                            drawRect(Color.Black, alpha = v)
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
            ) {
                Box(
                    modifier =
                        Modifier.then(
                                if (canPage) {
                                    Modifier.pointerInput(canPage) {
                                        detectHorizontalDragGestures(
                                            onDragEnd = {
                                                val direction =
                                                    when {
                                                        pageAccumulator <= -pageThresholdPx -> 1
                                                        pageAccumulator >= pageThresholdPx -> -1
                                                        else -> 0
                                                    }
                                                pageAccumulator = 0f
                                                pagerScope.launch {
                                                    pageFollow.animateTo(
                                                        0f,
                                                        spring(
                                                            dampingRatio =
                                                                Spring.DampingRatioNoBouncy,
                                                            stiffness = Spring.StiffnessMedium,
                                                        ),
                                                    )
                                                }
                                                if (direction != 0) {
                                                    currentOnPage(direction)
                                                }
                                            },
                                            onDragCancel = {
                                                pageAccumulator = 0f
                                                pagerScope.launch {
                                                    pageFollow.animateTo(
                                                        0f,
                                                        spring(
                                                            dampingRatio =
                                                                Spring.DampingRatioMediumBouncy,
                                                            stiffness = Spring.StiffnessMedium,
                                                        ),
                                                    )
                                                }
                                            },
                                            onHorizontalDrag = { change, dragAmount ->
                                                pageAccumulator += dragAmount
                                                val target =
                                                    (pageAccumulator * 0.5f)
                                                        .coerceIn(-maxFollowPx, maxFollowPx)
                                                pagerScope.launch { pageFollow.snapTo(target) }
                                                change.consume()
                                            },
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .graphicsLayer { translationX = pageFollow.value }
                ) {
                    if (stackedChips != null) {
                        CompositionLocalProvider(
                            LocalIslandGlassAlpha provides glassAlpha,
                            LocalIslandCardPadding provides cardLayout.padding,
                        ) {
                            IslandCardStack(
                                chips = stackedChips,
                                isVisible = isVisible,
                                onTopCardHeight = { stackTopCardHeight = it },
                            )
                        }
                        return@Box
                    }
                    AnimatedContent(
                        targetState = viewModel,
                        contentAlignment = Alignment.TopCenter,
                        contentKey = { it.chipId },
                        transitionSpec = {
                            val dir = if (pageDirection >= 0) 1 else -1
                            (slideInHorizontally(animationSpec = tween(280)) { w -> dir * w } +
                                fadeIn(animationSpec = tween(200))) togetherWith
                                (slideOutHorizontally(animationSpec = tween(240)) { w -> -dir * w } +
                                    fadeOut(animationSpec = tween(140))) using
                                SizeTransform(clip = false) { _, _ ->
                                    spring(dampingRatio = 0.9f, stiffness = 380f)
                                }
                        },
                        label = "island_popup_pager",
                    ) { chip ->
                        CompositionLocalProvider(
                            LocalIslandGlassAlpha provides glassAlpha,
                            LocalIslandCardPadding provides cardLayout.padding,
                        ) {
                            IslandPopupContent(chip)
                        }
                    }
                }
            }
        }
    }
}

private fun LayoutCoordinates.boundsInScreen(view: android.view.View): Rect {
    val location = IntArray(2)
    view.getLocationOnScreen(location)
    return boundsInRoot().translate(Offset(location[0].toFloat(), location[1].toFloat()))
}

/** Renders the per-feature card for [viewModel]; the pager and the card stack show these. */
@Composable
internal fun IslandPopupContent(viewModel: PopupChipModel.Shown, fillWidth: Boolean = false) {
    val cardModifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier
    when (val popupContent = viewModel.popupContent) {
        is PopupContentModel.Media -> {
            val model = popupContent.model
            val seekBarStyle = popupContent.seekBarStyle
            val redesigned = popupContent.useRedesignedMedia
            val hasLyrics = !model.lyrics.isNullOrBlank() || !model.syncedLyrics.isNullOrBlank()
            if (hasLyrics) {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    if (redesigned) {
                        RedesignedMediaPopup(model = model, seekBarStyle = seekBarStyle, modifier = cardModifier)
                    } else {
                        MediaControlPopup(model = model, seekBarStyle = seekBarStyle, modifier = cardModifier)
                    }
                    LyricsCard(model = model, modifier = cardModifier, useRedesignedMedia = redesigned)
                }
            } else if (redesigned) {
                RedesignedMediaPopup(model = model, seekBarStyle = seekBarStyle)
            } else {
                MediaControlPopup(model = model, seekBarStyle = seekBarStyle)
            }
        }
        is PopupContentModel.ScreenRecord -> ScreenRecordPopup(model = popupContent.model)
        is PopupContentModel.LiveScore -> LiveScorePopup(model = popupContent.model)
        is PopupContentModel.Flashlight ->
            FlashlightPopup(
                model = popupContent.model,
                hapticsViewModelFactory = popupContent.hapticsViewModelFactory,
            )
        is PopupContentModel.Stopwatch -> StopwatchPopup(model = popupContent.model)
        is PopupContentModel.Alarm -> AlarmPopup(model = popupContent.model)
        is PopupContentModel.LiveActivity -> LiveActivityPopup(model = popupContent.model)
        is PopupContentModel.SystemEvent -> SystemEventPopup(model = popupContent)
        // The AOSP privacy popups take their own view models here, which the island does not
        // carry, so those chips open nothing from it.
        PopupContentModel.None -> Unit
    }
}

private val PopupEdgePadding = 8.dp

internal val CosCardEase = CubicBezierEasing(0.33f, 0f, 0.67f, 1f)
private val CosCardMove = CubicBezierEasing(0.6f, 0f, 0.1f, 1f)
internal val CosCardGrow = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
private val CosCardCorner = 32.dp
internal const val CosCardCloseMillis = 400

private val FluidBlur = 18.dp
private val FluidCardCorner = 32.dp
internal const val FluidCardCloseMillis = 380

/**
 * Whether the Penguin island morphs its cards out of the capsule. The Penguin island always
 * draws the ColorOS capsule, so this replaces the ColorOS card reveal when on.
 */
@Composable
internal fun rememberFluidIslandMotion(): Boolean =
    rememberIslandInt(DynamicIslandFeatureSettings.FLUID_MOTION, 1).value == 1

/** The card clipped to a rounded rect between the island capsule [from] (0) and itself (1). */
private class IslandMorphShape(
    private val from: Rect,
    private val fraction: Float,
    private val cornerPx: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val f = fraction.coerceIn(0f, 1f)
        fun mix(a: Float, b: Float) = a + (b - a) * f
        val left = mix(from.left, 0f)
        val top = mix(from.top, 0f)
        val right = mix(from.right, size.width)
        val bottom = mix(from.bottom, size.height)
        val r = minOf(mix(from.height / 2f, cornerPx), (right - left) / 2f, (bottom - top) / 2f)
        return Outline.Rounded(RoundRect(left, top, right, bottom, CornerRadius(r.coerceAtLeast(0f))))
    }
}

private class CosRevealShape(
    private val fraction: Float,
    private val cornerPx: Float,
    private val anchorTop: Boolean = false,
    /** A closing stack folds into its top card, so it ends in the island like a single card. */
    private val foldHeight: Float = 0f,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val start = size.width * 0.12f
        val w = start + (size.width - start) * fraction
        val full =
            if (foldHeight > 0f) foldHeight + (size.height - foldHeight) * fraction
            else size.height
        val h = start + (full - start) * fraction
        val left = (size.width - w) / 2f
        val top = if (anchorTop) 0f else (size.height - h) / 2f
        val r = minOf(cornerPx, w / 2f, h / 2f)
        return Outline.Rounded(RoundRect(left, top, left + w, top + h, CornerRadius(r)))
    }
}
