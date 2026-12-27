/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.popups.ui.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal object CosIsland {
    val MinHeight = 30.dp
    val MaxWidth = 202.dp
    val MinWidth = 100.dp
    val Padding = 5.dp
    val IconSize = 20.dp
    val TextSize = 12.sp
    val TextColor = Color(0xE6FFFFFF)

    val ExtraWidth = 16.dp

    val SwitchWidth = 80.dp

    val StrokeWidth = 1.3.dp
    val StrokeColor = Color(0x40959595)
    val ContentBlur = 9.dp

    val Move = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
    val SwitchGrow = CubicBezierEasing(0.17f, 0.23f, 0.83f, 0.95f)
    val SwitchSettle = CubicBezierEasing(0.17f, 0.56f, 0.1f, 1f)
    private val PressDown = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    private val PressUp = CubicBezierEasing(0f, 0f, 0.2f, 1f)

    /** Calls get a bigger pill, so a tap lands away from the proximity sensor. */
    val CallExtraHeight = 10.dp
    val CallMinWidth = 150.dp
    val CallMaxWidth = 244.dp

    /** An iPhone's call island is this many times as wide as it is tall. */
    private const val IosCallAspect = 6.2f

    /** The iPhone island height for this screen while the iOS height setting is on, else null. */
    var iosHeight by mutableStateOf<Dp?>(null)

    /** The tallest island that keeps clear of the status bar's edges, which clip it. */
    var maxHeight by mutableStateOf(IosMaxHeight)

    fun height(hole: Dp, tall: Boolean = false): Dp {
        val base = maxOf(MinHeight, hole + 4.dp, iosHeight ?: 0.dp)
        if (!tall || iosHeight != null) return base
        return (base + CallExtraHeight).coerceAtMost(maxOf(base, maxHeight))
    }

    /** The fixed width of a call's island at the iPhone height, else null. */
    val iosCallWidth: Dp?
        get() = iosHeight?.let { it * IosCallAspect }

    fun maxHeightFor(statusBarHeight: Dp): Dp = statusBarHeight - IosStatusBarMargin

    /** iPhone: a 37.33pt island on a 393pt wide screen, so it keeps that share of the width. */
    fun iosHeightFor(smallestWidth: Dp, statusBarHeight: Dp): Dp =
        (smallestWidth * (37.33f / 393f))
            .coerceAtMost(statusBarHeight - IosStatusBarMargin)
            .coerceIn(MinHeight, IosMaxHeight)

    /** A taller island keeps the iPhone's proportions, so it grows wider with its height. */
    val iosWidthScale: Float
        get() = ((iosHeight ?: MinHeight) / MinHeight).coerceAtLeast(1f)

    private val IosStatusBarMargin = 4.dp

    private val IosMaxHeight
        get() = 48.dp

    internal suspend fun press(scale: Animatable<Float, *>, down: Boolean) {
        if (down) scale.animateTo(0.98f, tween(200, easing = PressDown))
        else scale.animateTo(1f, tween(340, easing = PressUp))
    }
}

@Composable
internal fun CosIslandShell(
    key: Any,
    visible: Boolean,
    hole: Dp,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
    tall: Boolean = false,
    /**
     * Fluid motion: the card grows out of this capsule and shrinks back into it, so the capsule
     * steps aside at once instead of folding into the camera, and comes back at full size.
     */
    morph: Boolean = false,
    rim: IslandRim? = null,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val rimStrokePx = with(density) { IslandRimStroke.toPx() }
    // Read through updated state: the motion runs in effects started once, and the island height
    // setting changes these while the island is shown.
    val holePx by rememberUpdatedState(with(density) { hole.toPx() })
    val heightPx by rememberUpdatedState(with(density) { CosIsland.height(hole, tall).toPx() })
    val extraPx by rememberUpdatedState(with(density) { CosIsland.ExtraWidth.toPx() })
    val switchPx by rememberUpdatedState(with(density) { CosIsland.SwitchWidth.toPx() })
    // The Penguin island width setting lets the chip inside grow past the usual maximum.
    val widthScale = rememberPenguinIslandWidthScale()
    val maxWidthPx =
        with(density) {
            val scaled = CosIsland.MaxWidth * widthScale
            (if (tall) maxOf(scaled, CosIsland.CallMaxWidth, CosIsland.iosCallWidth ?: 0.dp)
                else scaled)
                .roundToPx()
        }
    val blurPx by rememberUpdatedState(with(density) { CosIsland.ContentBlur.toPx() })

    val width = remember { Animatable(0f) }
    val height = remember { Animatable(0f) }
    val scale = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    val blur = remember { Animatable(blurPx) }
    val press = remember { Animatable(1f) }

    var natural by remember { mutableStateOf(IntSize.Zero) }
    var shownKey by remember { mutableStateOf(key) }
    var busy by remember { mutableStateOf(true) }
    var shownContent by remember { mutableStateOf(content) }
    if (key == shownKey) {
        SideEffect { shownContent = content }
    }
    val body = if (key == shownKey) content else shownContent
    val currentKey by rememberUpdatedState(key)
    val currentVisible by rememberUpdatedState(visible)
    val currentOnGone by rememberUpdatedState(onGone)
    val currentMorph by rememberUpdatedState(morph)
    var handedToCard by remember { mutableStateOf(false) }

    suspend fun nextNatural(): IntSize {
        withFrameNanos {}
        withFrameNanos {}
        return snapshotFlow { natural }.first { it.width > 0 }
    }

    suspend fun appear() = coroutineScope {
        val target = nextNatural().width.toFloat()
        launch { width.animateTo(holePx, tween(50, easing = CosIsland.Move)) }
        height.animateTo(holePx, tween(50, easing = CosIsland.Move))
        launch { width.animateTo(target + extraPx, tween(300, easing = CosIsland.Move)) }
        launch { height.animateTo(heightPx, tween(300, easing = CosIsland.Move)) }
        launch { alpha.animateTo(1f, tween(250, delayMillis = 50, easing = CosIsland.Move)) }
        launch { blur.animateTo(0f, tween(250, delayMillis = 50, easing = CosIsland.Move)) }
        scale.animateTo(1.1f, tween(300, easing = CosIsland.Move))
        launch { width.animateTo(target, tween(500, easing = CosIsland.Move)) }
        scale.animateTo(1f, tween(500, easing = CosIsland.Move))
    }

    suspend fun disappear() = coroutineScope {
        val linear300 = tween<Float>(300, easing = LinearEasing)
        val linear200 = tween<Float>(200, easing = LinearEasing)
        launch { width.animateTo(holePx, linear300) }
        launch { height.animateTo(holePx, linear300) }
        launch { alpha.animateTo(0f, linear200) }
        launch { blur.animateTo(blurPx, linear200) }
        scale.animateTo(0.1f, linear300)
        launch { width.animateTo(0f, tween(50, easing = LinearEasing)) }
        height.animateTo(0f, tween(50, easing = LinearEasing))
    }

    // The card covers the capsule as it opens; drop it once the card is drawn over it.
    suspend fun handToCard() {
        delay(MorphHandOverMillis)
        width.snapTo(0f)
        height.snapTo(0f)
        alpha.snapTo(0f)
        blur.snapTo(blurPx)
        handedToCard = true
    }

    // The card shrinks back into the capsule's shape and the capsule takes over at full size. It
    // lands still moving inwards, so it squeezes a little and springs back, and its content
    // sharpens in a beat later, like the iPhone.
    suspend fun takeFromCard() = coroutineScope {
        // The card is still shrinking over the capsule; land when it gets here.
        delay(MorphTakeOverMillis)
        handedToCard = false
        val target = nextNatural().width.toFloat()
        width.snapTo(target)
        height.snapTo(heightPx)
        scale.snapTo(1f)
        launch {
            width.animateTo(target, MorphLanding, initialVelocity = -target * MorphLandingSqueeze)
        }
        launch {
            height.animateTo(heightPx, MorphLanding, initialVelocity = -heightPx * MorphLandingSqueeze)
        }
        launch { alpha.animateTo(1f, tween(220, delayMillis = MorphContentDelayMillis)) }
        blur.animateTo(0f, tween(260, delayMillis = MorphContentDelayMillis))
    }

    suspend fun switchTo(newKey: Any) = coroutineScope {
        val old = natural.width.toFloat().coerceAtLeast(1f)
        val close = tween<Float>(200, easing = LinearEasing)
        launch { width.animateTo(switchPx, close) }
        launch { height.animateTo(heightPx, close) }
        launch { blur.animateTo(blurPx, close) }
        launch { scale.animateTo((switchPx / old).coerceAtMost(1f), close) }
        alpha.animateTo(0f, close)
        shownKey = newKey
        val target = nextNatural().width.toFloat()
        scale.snapTo((switchPx / target).coerceAtMost(1f))
        launch { alpha.animateTo(1f, tween(200, easing = CosIsland.SwitchGrow)) }
        launch { blur.animateTo(0f, tween(200, easing = CosIsland.SwitchGrow)) }
        launch { scale.animateTo(1.1f, tween(200, easing = CosIsland.SwitchGrow)) }
        width.animateTo(target + extraPx, tween(200, easing = CosIsland.SwitchGrow))
        launch { scale.animateTo(1f, tween(500, easing = CosIsland.SwitchSettle)) }
        width.animateTo(target, tween(500, easing = CosIsland.SwitchSettle))
    }

    LaunchedEffect(Unit) {
        snapshotFlow { currentVisible to currentKey }
            .collectLatest { (shown, newKey) ->
                busy = true
                when {
                    !shown -> {
                        if (currentMorph && alpha.value > 0.5f) handToCard() else disappear()
                        currentOnGone()
                    }
                    newKey != shownKey && alpha.value > 0.5f -> switchTo(newKey)
                    else -> {
                        shownKey = newKey
                        if (handedToCard && currentMorph) takeFromCard()
                        else if (alpha.value < 1f || width.value < 1f) appear()
                    }
                }
                busy = false
            }
    }

    // A chip that changes between a call and anything else changes height in place.
    LaunchedEffect(heightPx) {
        if (height.value > 0f && alpha.value > 0.5f) {
            height.animateTo(heightPx, tween(300, easing = CosIsland.Move))
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { natural.width to busy }
            .collectLatest { (w, isBusy) ->
                if (!isBusy && w > 0 && currentVisible) {
                    width.animateTo(w.toFloat(), tween(300, easing = CosIsland.Move))
                }
            }
    }

    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(50)
    Box(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = press.value
                    scaleY = press.value
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        scope.launch { CosIsland.press(press, true) }
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                        scope.launch { CosIsland.press(press, false) }
                    }
                }
    ) {
        Layout(
            content = {
                Box(
                    Modifier.wrapContentSize()
                        // The content lambda already shows the new chip while the old one
                        // closes, so its size has to be taken whatever the shown key is.
                        .onSizeChanged { natural = it }
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                            this.alpha = alpha.value
                            val radius = blur.value
                            renderEffect =
                                if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal)
                                else null
                        }
                ) {
                    body()
                }
            },
            modifier =
                Modifier.graphicsLayer {
                        this.shape = shape
                        clip = true
                    }
                    .drawWithContent {
                        drawRoundRect(
                            Color.Black,
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                        // Pitch black to hide the camera; only progress draws a rim.
                        drawContent()
                        rim?.let { drawIslandRim(it, rimStrokePx, alpha.value) }
                    },
        ) { measurables, _ ->
            val placeable =
                measurables.first().measure(Constraints(maxWidth = maxWidthPx))
            val w = width.value.roundToInt().coerceAtLeast(0)
            val h = height.value.roundToInt().coerceAtLeast(0)
            layout(w, h) {
                placeable.place((w - placeable.width) / 2, (h - placeable.height) / 2)
            }
        }
    }
}

private const val MorphHandOverMillis = 80L
private const val MorphContentDelayMillis = 60
private const val MorphTakeOverMillis = FluidCardCloseMillis - 160L
private val MorphLanding = spring<Float>(dampingRatio = 0.5f, stiffness = 420f)
/** Landing speed, in island sizes per second: a squeeze of about 8% before it settles. */
private const val MorphLandingSqueeze = 1.7f
