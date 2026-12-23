/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.android.internal.policy.SystemBarUtils
import com.android.systemui.common.ui.compose.Icon
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipModel
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val Bouncy = CubicBezierEasing(0.3f, 1.4f, 0.5f, 1f)
private const val LABEL_MILLIS = 5_000L
private const val SWITCH_MILLIS = 450
private const val LABEL_DELAY_MILLIS = 220L

/** The ambient ring around the lens, with a small label on either side of it. */
@Composable
internal fun LensRing(
    chip: PopupChipModel.Shown?,
    privacy: LensPrivacy,
    hidden: Boolean,
    onLight: Boolean,
    gestures: Modifier,
    onTap: () -> Unit,
    onLensBounds: (Rect) -> Unit,
    onVisibleBounds: (Rect) -> Unit,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(view.lensOrigin()) }
    val strokePx = with(density) { 2.5.dp.toPx() }
    // Without a hole to circle, a small ring sits between the labels.
    val radius =
        if (origin.virtual) with(density) { 7.dp.toPx() } else origin.radius * (16f / 11f)
    var barMiddle by remember { mutableStateOf(0f) }
    val centreY = if (origin.virtual) barMiddle else origin.y

    val privacyRing = rememberPrivacyRing(privacy)
    // Privacy speaks up first, then hands the ring back to the task and stays on as a glow.
    var announcing by remember { mutableStateOf(false) }
    LaunchedEffect(privacy) {
        announcing = privacy != LensPrivacy.None
        delay(LABEL_MILLIS)
        announcing = false
    }
    val chipRing = chip?.let { rememberChipRing(it) }
    val wanted = privacyRing?.takeIf { chipRing == null || announcing } ?: chipRing

    var shown by remember { mutableStateOf<LensRingModel?>(null) }
    var labelled by remember { mutableStateOf(false) }
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(wanted?.key) {
        labelled = false
        if (sweep.value > 0.01f) sweep.animateTo(0f, tween(SWITCH_MILLIS))
        shown = wanted
        if (wanted == null) return@LaunchedEffect
        delay(LABEL_DELAY_MILLIS)
        labelled = true
        if (!wanted.keepLabel) {
            delay(LABEL_MILLIS)
            labelled = false
        }
    }
    val current = shown?.key != null && shown?.key == wanted?.key
    LaunchedEffect(current, wanted?.progress) {
        if (current) {
            sweep.animateTo(
                wanted?.progress ?: 0f,
                spring(dampingRatio = 0.84f, stiffness = 90f),
            )
        }
    }
    val ring = if (current) wanted else shown
    val visible = ring != null && !hidden

    val color by animateColorAsState(ring?.color ?: Color.Transparent, tween(400), label = "ring")
    val glowColor = privacyRing?.color ?: Color.Transparent
    val glow by animateFloatAsState(if (privacyRing != null) 0.55f else 0f, tween(400), label = "glow")
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(200), label = "ringAlpha")

    if (alpha > 0f) {
        val half = radius + strokePx * 4f
        // The ring reaches below the status bar, which would cut it off.
        Popup(
            popupPositionProvider =
                remember(origin, centreY, half) {
                    object : PopupPositionProvider {
                        override fun calculatePosition(
                            anchorBounds: IntRect,
                            windowSize: IntSize,
                            layoutDirection: LayoutDirection,
                            popupContentSize: IntSize,
                        ) =
                            IntOffset(
                                (origin.x - half).roundToInt(),
                                (centreY - half).roundToInt(),
                            )
                    }
                },
            properties =
                PopupProperties(
                    flags =
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                ),
        ) {
            Canvas(Modifier.size(with(density) { (half * 2).toDp() })) {
                if (glow > 0f) {
                    drawCircle(
                        Brush.radialGradient(
                            0f to Color.Transparent,
                            (radius - strokePx * 2.5f) / half to Color.Transparent,
                            radius / half to glowColor.copy(alpha = glow),
                            1f to Color.Transparent,
                            center = center,
                            radius = half,
                        ),
                        half,
                        alpha = alpha,
                    )
                }
                drawCircle(
                    if (onLight) Color.Black.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.22f),
                    radius,
                    alpha = alpha,
                    style = Stroke(strokePx),
                )
                val degrees = 360f * sweep.value.coerceIn(0f, 1f)
                if (degrees > 0.5f) {
                    drawArc(
                        color,
                        -90f,
                        degrees,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2, radius * 2),
                        alpha = alpha,
                        style = Stroke(strokePx, cap = StrokeCap.Round),
                    )
                }
                if (!origin.virtual) drawCircle(Color.Black, origin.radius, alpha = alpha)
            }
        }
    }

    val gapPx = radius + with(density) { 8.dp.toPx() }
    val labelColor = if (onLight) lerp(color, Color.Black, 0.22f) else lerp(color, Color.White, 0.45f)
    val description = chip?.contentDescription ?: ring?.label.orEmpty()
    var top by remember { mutableStateOf(0f) }
    Layout(
        modifier =
            Modifier.then(
                    if (chip == null) {
                        Modifier
                    } else {
                        gestures
                            .semantics { contentDescription = description }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onTap()
                            }
                    }
                )
                .onGloballyPositioned {
                    origin = view.lensOrigin()
                    val bounds = it.boundsInWindow()
                    top = bounds.top
                    val at = IntArray(2)
                    view.rootView.getLocationOnScreen(at)
                    barMiddle = SystemBarUtils.getStatusBarHeight(view.context) / 2f
                    val y = if (origin.virtual) barMiddle else origin.y
                    onLensBounds(
                        Rect(
                            origin.x - origin.radius + at[0],
                            y - origin.radius + at[1],
                            origin.x + origin.radius + at[0],
                            y + origin.radius + at[1],
                        )
                    )
                },
        content = {
            Ear(visible && labelled && ring?.icon != null, start = true) {
                ring?.icon?.let { icon ->
                    Icon(
                        icon = icon,
                        modifier = Modifier.size(15.dp).clip(CircleShape),
                        tint = if (ring.tintIcon) labelColor else Color.Unspecified,
                    )
                }
            }
            Ear(visible && labelled && !ring?.label.isNullOrBlank(), start = false) {
                Text(
                    ring?.label.orEmpty(),
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style =
                        TextStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                    modifier = Modifier.widthIn(max = 92.dp),
                )
            }
        },
    ) { measurables, constraints ->
        val (left, right) = measurables.map { it.measure(Constraints()) }
        val gap = gapPx.roundToInt()
        val side = maxOf(left.width, right.width) + gap
        val height = maxOf(left.height, right.height, (origin.radius * 2).roundToInt())
        layout(side * 2, height.coerceAtMost(constraints.maxHeight)) {
            // The status bar is not centred on the lens, so line the labels up with it.
            val middle = centreY - top
            left.place(side - gap - left.width, (middle - left.height / 2f).roundToInt())
            right.place(side + gap, (middle - right.height / 2f).roundToInt())
            onVisibleBounds(
                if (!visible) {
                    Rect.Zero
                } else {
                    Rect(
                        origin.x - gapPx - left.width,
                        top,
                        origin.x + gapPx + right.width,
                        top + height,
                    )
                }
            )
        }
    }
}

@Composable
private fun Ear(visible: Boolean, start: Boolean, content: @Composable () -> Unit) {
    val origin = TransformOrigin(if (start) 1f else 0f, 0.5f)
    Box(contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(300)) + scaleIn(tween(400, easing = Bouncy), 0.6f, origin),
            exit = fadeOut(tween(300)) + scaleOut(tween(400), 0.6f, origin),
        ) {
            content()
        }
    }
}
