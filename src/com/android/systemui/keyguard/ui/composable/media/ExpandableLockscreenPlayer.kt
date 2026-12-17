/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.composable.media

import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.android.systemui.media.remedia.ui.compose.MediaUiBehavior
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.notifications.ui.composable.LocalLockscreenStackTopListener
import com.android.systemui.penguin.LockscreenPlayer
import com.android.systemui.penguin.LockscreenStack
import com.android.systemui.penguin.NowBarStack
import com.android.systemui.res.R
import com.android.systemui.statusbar.notification.icon.domain.interactor.NotificationIconsInteractor
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

private val PillMargin = 16.dp

// The gap ConstrainedNotificationStack keeps under the stack, above the lock icon.
private val StackBottomGap = 16.dp

// Space kept between the clock and the media card under it.
private val ClockMediaGap = 12.dp

// A tall clock is never scaled below this, however little room is left.
private const val MinClockFit = 0.45f

/** How quickly the clock eases to its fit, in ms (about 95% in three of these). */
private const val ClockFitTauMs = 55f

class ExpandableLockscreenPlayer
@Inject
constructor(iconsInteractor: NotificationIconsInteractor) : LockscreenPlayer {

    private val nowBarNotifications =
        iconsInteractor
            .filteredNotifSet(showDismissed = false, showRepliedMessages = false)
            .map { icons ->
                icons.map { icon ->
                    // Pipeline keys are "user|package|id|tag|uid".
                    NowBarNotification(
                        key = icon.notifKey,
                        packageName = icon.notifKey.split('|').getOrElse(1) { icon.notifKey },
                        icon = icon.shelfIcon ?: icon.statusBarIcon,
                    )
                }
            }

    override val isEnabled: Boolean
        get() = LockscreenMediaExpansion.artEnabled

    override val expansion: Float
        get() = LockscreenMediaExpansion.fraction

    override val nowBarFraction: Float
        get() = LockscreenMediaExpansion.nowBarFraction

    override val canFoldIntoNowBar: Boolean
        get() =
            with(LockscreenMediaExpansion) {
                nowBarEnabled && mediaVisible && artwork != null && !minimized
            }

    override fun foldIntoNowBar() {
        LockscreenMediaExpansion.minimize()
    }

    override val replacesAodIcons: Boolean
        get() = LockscreenMediaExpansion.replacesAodIcons

    override val nowBarCover: Float
        get() = LockscreenMediaExpansion.nowBarCover

    override fun setDozing(dozing: Boolean) {
        LockscreenMediaExpansion.dozing = dozing
    }

    @Composable
    override fun DozingMedia(viewModelFactory: MediaViewModel.Factory, behavior: MediaUiBehavior) {
        LockscreenDozingMedia(viewModelFactory, behavior)
    }

    @Composable
    override fun ArtGestures() {
        LockscreenArtGestures()
    }

    @Composable
    override fun NowBar(modifier: Modifier) {
        // Not tied to the lifecycle: arrivals on the ambient display show in the now bar.
        val notifications by
            nowBarNotifications
                .collectAsState<List<NowBarNotification>, List<NowBarNotification>?>(null)
        val state = LockscreenMediaExpansion
        // Collected here, not read in a side effect: the pill changes without a recomposition.
        LaunchedEffect(Unit) {
            combine(NowBarStack.pillKeys, LockscreenStack.expanded) { keys, expanded ->
                    if (expanded) emptyList() else keys
                }
                .collect { state.pillKeys = it }
        }
        LaunchedEffect(Unit) { NowBarStack.landing.collect { state.landing = it } }
        LaunchedEffect(Unit) {
            snapshotFlow { state.nowBarEnabled && state.nowBarPillEnabled }
                .collect { NowBarStack.updateFoldsPill(it) }
        }
        DisposableEffect(Unit) { onDispose { NowBarStack.updateFoldsPill(false) } }
        LockscreenNowBar(notifications, modifier)
    }

    @Composable
    override fun AmbientNotificationPulse(pulse: NowBarStack.AmbientPulse, modifier: Modifier) {
        NowBarAmbientNotification(pulse, modifier)
    }

    @Composable
    override fun ObserveSettings() {
        LockscreenMediaExpansion.ObserveSettings()
    }

    override fun setMediaVisible(visible: Boolean) {
        LockscreenMediaExpansion.mediaVisible = visible
    }

    @Composable
    override fun Card(
        viewModelFactory: MediaViewModel.Factory,
        behavior: MediaUiBehavior,
        modifier: Modifier,
    ) {
        LockscreenMediaCard(
            viewModelFactory = viewModelFactory,
            behavior = behavior,
            modifier = modifier,
        )
    }

    @Composable
    override fun ShadeCard(
        viewModelFactory: MediaViewModel.Factory,
        behavior: MediaUiBehavior,
        modifier: Modifier,
    ) {
        ShadeMediaCard(viewModelFactory = viewModelFactory, behavior = behavior, modifier = modifier)
    }

    @Composable
    override fun ExpandedArt(
        alpha: () -> Float,
        covered: () -> Float,
        unlocking: () -> Float,
        cardAlpha: () -> Float,
    ) {
        LockscreenExpandedMediaArt(alpha = alpha, covered = covered, unlocking = unlocking)
        DisposableEffect(cardAlpha) {
            LockscreenMediaExpansion.cardAlphaSource = cardAlpha
            onDispose {
                if (LockscreenMediaExpansion.cardAlphaSource === cardAlpha) {
                    LockscreenMediaExpansion.cardAlphaSource = { 1f }
                }
            }
        }
        val latestCovered by rememberUpdatedState(covered)
        LaunchedEffect(Unit) {
            snapshotFlow { latestCovered().coerceIn(0f, 1f) }
                .collect { LockscreenMediaExpansion.overlayCover = it }
        }
    }

    @Composable
    override fun ColumnScope.SmallClockColumn(
        notificationsActive: Boolean,
        clock: @Composable () -> Unit,
        media: @Composable ColumnScope.() -> Unit,
        notifications: @Composable (Modifier) -> Unit,
    ) {
        DisposableEffect(Unit) {
            LockscreenMediaExpansion.supported = true
            onDispose { LockscreenMediaExpansion.supported = false }
        }
        SideEffect { LockscreenMediaExpansion.notificationsShowing = notificationsActive }
        val expansion = LockscreenMediaExpansion.fraction
        val notifications by
            animateFloatAsState(
                if (notificationsActive) 1f else 0f,
                animationSpec = spring(stiffness = 620f),
                label = "ExpandedMediaNotifications",
            )
        // Like iOS, the expanded player sits at the bottom with the notifications collapsed into
        // the minimized pill below it: their share of the weighted height is just the pill slot.
        var artHeight by remember { mutableFloatStateOf(0f) }
        var notificationsHeight by remember { mutableFloatStateOf(0f) }
        val pillSlot =
            with(LocalDensity.current) {
                (dimensionResource(R.dimen.notification_shelf_height) + PillMargin).toPx()
            }
        val weighted = notificationsHeight + if (expansion > 0f) artHeight else 0f
        val pillShare = if (weighted > 0f) (pillSlot / weighted).coerceIn(0f, 0.5f) else 0.22f
        val folded by remember { derivedStateOf { LockscreenMediaExpansion.nowBarFolded } }
        val artWeight = expansion * (1f - pillShare * notifications * if (folded) 0f else 1f)
        val collapseOnTap =
            Modifier.pointerInput(Unit) { detectTapGestures { LockscreenMediaExpansion.collapse() } }
        // A tall clock (the dynamic or a custom one) shrinks to leave the card and a row of
        // notifications their room under it, instead of the card running into its digits.
        var mediaHeight by remember { mutableFloatStateOf(0f) }
        val clockReserve =
            with(LocalDensity.current) {
                ClockMediaGap.toPx() +
                    if (notificationsActive) pillSlot else StackBottomGap.toPx()
            }
        Box(
            Modifier.collapsible { 1f - LockscreenMediaExpansion.fraction.within(0f, 0.6f) }
                .fitClockAbove { mediaHeight + clockReserve }
        ) {
            clock()
        }
        if (expansion > 0f) {
            LockscreenExpandedClock(
                Modifier.collapsible { LockscreenMediaExpansion.fraction.within(0.3f, 1f) }
                    .then(collapseOnTap)
                    .padding(top = 8.dp, bottom = 16.dp)
            )
        }
        if (artWeight > 0.001f) {
            Spacer(
                Modifier.weight(artWeight)
                    .fillMaxWidth()
                    .onSizeChanged { artHeight = it.height.toFloat() }
                    .onGloballyPositioned {
                        LockscreenMediaExpansion.artSlotBounds =
                            Rect(it.positionInWindow(), it.size.toSize())
                    }
                    .then(collapseOnTap)
                    // Pulled down again, the folded artwork goes and leaves the wallpaper.
                    .onPullDown({ LockscreenMediaExpansion.nowBarShowsArt }) {
                        LockscreenMediaExpansion.dismissArt()
                    }
            )
        }
        // The collapsed player sits on the notifications, or where they would be.
        var stackTop by remember { mutableFloatStateOf(Float.NaN) }
        var slotTop by remember { mutableFloatStateOf(Float.NaN) }
        val stackBottomGap = with(LocalDensity.current) { StackBottomGap.toPx() }
        // The card is moved down onto the stack, over the notifications laid out after it, so it is
        // raised above them: otherwise their pull down handler takes every touch on its controls.
        Column(
            Modifier.fillMaxWidth()
                .zIndex(1f)
                .onSizeChanged { mediaHeight = it.height.toFloat() }
                .offset {
                val alone = (notificationsHeight - stackBottomGap).coerceAtLeast(0f)
                val onStack =
                    if (stackTop.isNaN() || slotTop.isNaN()) alone
                    else (stackTop - slotTop).coerceAtLeast(0f)
                val drop = alone + (onStack - alone) * notifications
                IntOffset(0, (drop * (1f - expansion)).roundToInt())
            }
        ) {
            media()
        }
        CompositionLocalProvider(LocalLockscreenStackTopListener provides { stackTop = it }) {
            notifications(
                Modifier.weight(maxOf(1f - artWeight, 0.001f))
                    .onSizeChanged { notificationsHeight = it.height.toFloat() }
                    .onGloballyPositioned { slotTop = it.positionInWindow().y }
            )
        }
    }
}

/**
 * Scales the clock down, from its top centre, so that it and [reserve] pixels under it fit the
 * height the column has left. The scale springs to its new value, so the clock eases out of the
 * card's way as it appears.
 */
private fun Modifier.fitClockAbove(reserve: () -> Float): Modifier = composed {
    var scale by remember { mutableFloatStateOf(1f) }
    var target by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        // One frame loop eases the clock to the latest target. Restarting an animation for each
        // new target, while the card grows, lost a frame each time: the clock moved at half the
        // frame rate and trailed the card.
        var last = 0L
        while (true) {
            if (scale == target) {
                snapshotFlow { target }.first { it != scale }
                last = 0L
            }
            withFrameNanos { now ->
                val dt = if (last == 0L) 8f else ((now - last) / 1_000_000f).coerceIn(1f, 48f)
                last = now
                val next = scale + (target - scale) * (1f - exp(-dt / ClockFitTauMs))
                scale = if (abs(target - next) < 0.001f) target else next
            }
        }
    }
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0))
        target =
            if (!constraints.hasBoundedHeight || placeable.height <= 0) 1f
            else
                ((constraints.maxHeight - reserve()) / placeable.height).coerceIn(MinClockFit, 1f)
        val fit = scale
        layout(placeable.width, (placeable.height * fit).roundToInt()) {
            placeable.placeWithLayer(0, 0) {
                scaleX = fit
                scaleY = fit
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
        }
    }
}
