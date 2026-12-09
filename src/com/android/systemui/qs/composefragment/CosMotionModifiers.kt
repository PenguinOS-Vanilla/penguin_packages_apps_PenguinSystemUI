/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.composefragment

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import kotlinx.coroutines.launch
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.android.compose.modifiers.padding as dynamicPadding
import com.android.systemui.penguin.CosFeature
import com.android.systemui.penguin.rememberCosFeature
import com.android.systemui.qs.shared.style.LocalGlassBlurAlpha
import com.android.systemui.qs.ui.composable.LocalQsHostTransition
import kotlin.math.PI
import kotlin.math.pow

private const val HIDE_RESPONSE = 0.1f

/** Part of the reveal by which each module starts after the one above it. */
private const val CASCADE_STEP = 0.07f

/** Modules the cascade is spread over; later ones start with the last. */
private const val CASCADE_MODULES = 8

private val CascadeDrop = 24.dp
private val CascadeDropStep = 8.dp

/**
 * The Control Centre unfolds as a cascade that follows the finger. [index] counts from 1 at the
 * top.
 */
@Composable
fun Modifier.cosModuleReveal(index: Int): Modifier {
    if (!rememberCosFeature(CosFeature.Shade)) return this
    val transition = LocalQsHostTransition.current ?: return this
    val drop = with(LocalDensity.current) { (CascadeDrop + CascadeDropStep * (index - 1)).toPx() }
    return graphicsLayer {
        val p = cascadeProgress(transition.shownProgress(), index)
        val eased = LinearOutSlowInEasing.transform(p)
        translationY = -drop * (1f - eased)
        val scale = 0.9f + 0.1f * eased
        scaleX = scale
        scaleY = scale
        alpha = cascadeAlpha(p)
    }
}

private fun cascadeProgress(shown: Float, index: Int): Float {
    val start = CASCADE_STEP * (index - 1).coerceIn(0, CASCADE_MODULES - 1)
    val span = 1f - CASCADE_STEP * (CASCADE_MODULES - 1)
    return ((shown - start) / span).coerceIn(0f, 1f)
}

private fun cascadeAlpha(p: Float): Float = (p * 1.6f).coerceAtMost(1f)

/** Fades the window blur under a module's tiles with the module. */
@Composable
fun CosModuleGlass(index: Int, content: @Composable () -> Unit) {
    val transition = LocalQsHostTransition.current
    if (!rememberCosFeature(CosFeature.Shade) || transition == null) {
        content()
        return
    }
    val outer = LocalGlassBlurAlpha.current
    CompositionLocalProvider(
        LocalGlassBlurAlpha provides
            remember(outer, transition, index) {
                { outer() * cascadeAlpha(cascadeProgress(transition.shownProgress(), index)) }
            },
        content = content,
    )
}

/** Fades the header out while its panel leaves; the glass is a blur region, so it fades too. */
@Composable
fun CosHeaderHide(leaving: Boolean, content: @Composable (Modifier) -> Unit) {
    if (!rememberCosFeature(CosFeature.Shade)) {
        content(Modifier)
        return
    }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(leaving) {
        alpha.animateTo(
            if (leaving) 0f else 1f,
            spring(dampingRatio = 1f, stiffness = (2 * PI / HIDE_RESPONSE).pow(2).toFloat()),
        )
    }
    val outer = LocalGlassBlurAlpha.current
    CompositionLocalProvider(
        LocalGlassBlurAlpha provides remember(outer) { { outer() * alpha.value } }
    ) {
        content(Modifier.graphicsLayer { this.alpha = alpha.value })
    }
}

/** Lunaris' qsPanelSwipeOverflow for a pager; pad its pages with [lunarisPageOverflow]. */
@Composable
fun Modifier.lunarisPagerOverflow(): Modifier {
    val overflow = com.android.systemui.penguin.lunarisSwipeOverflow()
    return if (overflow.value == 0f) this
    else dynamicPadding(horizontal = { -overflow.roundToPx() })
}

/** Pads a page of a pager widened by [lunarisPagerOverflow] back to the pager's own width. */
@Composable
fun Modifier.lunarisPageOverflow(): Modifier =
    padding(horizontal = com.android.systemui.penguin.lunarisSwipeOverflow())

/** How far, per side, a COS tile pager reaches past its own bounds to the window's edges. */
@Stable
class PagerEdges {
    var start by mutableIntStateOf(0)
    var end by mutableIntStateOf(0)
}

/** Widens the pager to the window's edges; pad its pages with [cosPageEdges]. */
@Composable
fun Modifier.cosPagerEdges(edges: PagerEdges): Modifier {
    val overflow = com.android.systemui.penguin.lunarisSwipeOverflow()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return onGloballyPositioned { coordinates ->
            // While the panels switch the rows bow sideways; keep the edges measured at rest.
            if (overflow.value != 0f) return@onGloballyPositioned
            val rootWidth = coordinates.findRootCoordinates().size.width
            val left = coordinates.positionInRoot().x.roundToInt().coerceAtLeast(0)
            val right = (rootWidth - left - coordinates.size.width).coerceAtLeast(0)
            edges.start = if (rtl) right else left
            edges.end = if (rtl) left else right
        }
        .dynamicPadding(
            start = { -maxOf(edges.start, overflow.roundToPx()) },
            end = { -maxOf(edges.end, overflow.roundToPx()) },
        )
}

/** Pages a COS tile pager by hand (userScrollEnabled = false), taking only drags it can follow. */
@Composable
fun Modifier.cosPagerDrag(pager: PagerState, enabled: Boolean = true): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fling = PagerDefaults.flingBehavior(pager)
    val scope = rememberCoroutineScope()
    if (!enabled) return this
    return pointerInput(pager, rtl, fling) {
        // The pager scrolls forward for a positive delta whichever way the layout runs.
        fun scrollDelta(dx: Float) = if (rtl) dx else -dx
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (pager.isScrollInProgress) scope.launch { pager.stopScroll() }
            val tracker = VelocityTracker()
            tracker.addPointerInputChange(down)
            var taken = false
            val start =
                awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                    val delta = scrollDelta(overSlop)
                    val canFollow =
                        if (delta < 0f) pager.canScrollBackward else pager.canScrollForward
                    if (canFollow) {
                        change.consume()
                        pager.dispatchRawDelta(delta)
                        taken = true
                    }
                }
            if (start == null || !taken) return@awaitEachGesture
            tracker.addPointerInputChange(start)
            val ended =
                horizontalDrag(start.id) { change ->
                    tracker.addPointerInputChange(change)
                    pager.dispatchRawDelta(scrollDelta(change.positionChange().x))
                    change.consume()
                }
            val velocity = if (ended) scrollDelta(tracker.calculateVelocity().x) else 0f
            scope.launch { pager.scroll { with(fling) { performFling(velocity) } } }
        }
    }
}

/** Pads a page of a pager widened by [cosPagerEdges] back to the pager's own width. */
@Composable
fun Modifier.cosPageEdges(edges: PagerEdges): Modifier {
    val overflow = com.android.systemui.penguin.lunarisSwipeOverflow()
    return dynamicPadding(
        start = { maxOf(edges.start, overflow.roundToPx()) },
        end = { maxOf(edges.end, overflow.roundToPx()) },
    )
}

