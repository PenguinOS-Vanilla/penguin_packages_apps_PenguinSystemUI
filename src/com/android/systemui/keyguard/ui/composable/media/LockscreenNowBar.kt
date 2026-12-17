/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.composable.media

import android.graphics.drawable.Icon
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.media.remedia.ui.viewmodel.MediaCardViewModel
import com.android.systemui.penguin.LockscreenStack
import com.android.systemui.penguin.NowBarStack
import com.android.systemui.res.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private val PillHeight = 52.dp
private val PillMaxWidth = 260.dp
private val ThumbSize = 36.dp
private val PlaySize = 36.dp
private val AppIconSize = 22.dp
private const val MAX_APP_ICONS = 4
private const val PEEK_MS = 3000L
private const val SETTLE_MS = 2000L
private val Secondary = Color.White.copy(alpha = 0.6f)
private val PillShade = Color.Black.copy(alpha = 0.25f)
private val PillRim = Color.White.copy(alpha = 0.12f)

private const val PAGE_MEDIA = 0
private const val PAGE_NOTIFICATIONS = 1

/** One lock screen notification as the now bar shows it: its app and that app's icon. */
data class NowBarNotification(val key: String, val packageName: String, val icon: Icon?)

/**
 * The COS-style now bar: the player and notifications folded into one pill. Without the player it
 * holds the lock screen pill's notifications, and on the ambient display it shows while media plays
 * and when a notification comes in.
 */
@Composable
fun LockscreenNowBar(loaded: List<NowBarNotification>?, modifier: Modifier = Modifier) {
    val state = LockscreenMediaExpansion
    var page by remember { mutableIntStateOf(PAGE_MEDIA) }
    DisposableEffect(Unit) {
        onDispose {
            state.nowBarBounds = Rect.Zero
            state.peeking = false
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { state.nowBarShown }
            .collectLatest {
                state.nowBarShowProgress.animateTo(if (it) 1f else 0f, state.NowBarSpec)
            }
    }

    // Like COS, a notification that arrives while folded shows its app for a moment.
    // The list settles over the first moments after the pill appears; that is not an arrival.
    var known by remember { mutableStateOf<Set<String>?>(null) }
    val shownAt = remember { SystemClock.uptimeMillis() }
    var peeks by remember { mutableIntStateOf(0) }
    LaunchedEffect(loaded) {
        state.hasNotifications = !loaded.isNullOrEmpty()
        val keys = loaded?.map { it.key }?.toSet() ?: return@LaunchedEffect
        val previous = known
        known = keys
        val settled = SystemClock.uptimeMillis() - shownAt > SETTLE_MS
        if (settled && previous != null && (keys - previous).isNotEmpty()) peeks++
    }
    LaunchedEffect(peeks) {
        if (peeks == 0) return@LaunchedEffect
        page = PAGE_NOTIFICATIONS
        state.peeking = true
        try {
            delay(PEEK_MS)
        } finally {
            state.peeking = false
        }
        page = PAGE_MEDIA
    }

    val folded by remember { derivedStateOf { state.nowBarFolded } }
    val showing by remember { derivedStateOf { state.nowBarShowProgress.value > 0f } }
    val card = state.card
    val hasMedia = card != null && state.nowBarHasMedia
    if (!(folded && hasMedia) && !showing) return
    // Unfolded, the pill's own notifications; the whole list once the player folds or one comes in.
    val pillKeys = state.pillKeys
    val notifications =
        loaded.orEmpty().let { all ->
            if (hasMedia || state.peeking || state.dozing || pillKeys.isEmpty()) all
            else all.filter { it.key in pillKeys }
        }
    val hasNotifications = notifications.isNotEmpty()
    val shownPage =
        when {
            !hasMedia -> PAGE_NOTIFICATIONS
            hasNotifications -> page
            else -> PAGE_MEDIA
        }
    // Without the player, the pill opens the notifications like the lock screen pill did.
    val open = { if (hasMedia) state.restore() else LockscreenStack.expand() }
    // A swipe pages sideways; the player folding in or out comes down into the bar or leaves up.
    val swiped = remember { booleanArrayOf(false) }

    Box(
        modifier
            .graphicsLayer {
                val f = state.nowBarReveal
                // The bar opens out of what lands in it, overshooting a little like ColorOS.
                val grow = BarGrow.transform(f)
                alpha = f
                scaleX = 0.7f + 0.3f * grow
                scaleY = 0.8f + 0.2f * grow
            }
            .widthIn(max = PillMaxWidth)
            .fillMaxWidth()
            .height(PillHeight)
            .onGloballyPositioned {
                val bounds = it.boundsInWindow()
                state.nowBarBounds = bounds
                if (!bounds.isEmpty) {
                    NowBarStack.barCenterX = bounds.center.x
                    NowBarStack.barCenterY = bounds.center.y
                }
                if (!bounds.isEmpty) {
                    NowBarAnchor.update(bounds.center, it.size.width, it.findRootCoordinates().size)
                }
            }
            // After the bounds: the artwork and the pulse place themselves by the resting bar.
            .graphicsLayer {
                val give = state.nowBarCatch
                scaleX = 1f + 0.06f * give
                scaleY = 1f - 0.08f * give
            }
            .clip(CircleShape)
            .pointerInput(hasNotifications, hasMedia) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var total = Offset.Zero
                    val drag =
                        awaitTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            total = over
                        } ?: return@awaitEachGesture
                    drag(drag.id) { change ->
                        total += change.positionChange()
                        change.consume()
                    }
                    when {
                        abs(total.y) > abs(total.x) -> if (total.y < 0f) open()
                        hasMedia && hasNotifications -> {
                            swiped[0] = true
                            page = if (page == PAGE_MEDIA) PAGE_NOTIFICATIONS else PAGE_MEDIA
                        }
                    }
                }
            }
            .clickable { open() }
            .semantics {
                if (hasMedia && card != null) {
                    contentDescription = "${card.title}, ${card.subtitle}"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Frosted: the artwork behind is already blurred; the wallpaper gets a blur of its own.
        // The window blur sees the wallpaper, not the artwork drawn over it, so it fades out as
        // the artwork comes in instead of filling the bar with the hidden wallpaper.
        WallpaperBlur(
            alpha = {
                state.nowBarReveal * state.lockscreenAlpha * state.overlayBlurAlpha *
                    (1f - state.artCover)
            },
            corner = PillHeight / 2,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            Modifier.matchParentSize()
                .background(PillShade, CircleShape)
                .border(1.dp, PillRim, CircleShape)
        )
        AnimatedContent(
            modifier = Modifier.padding(horizontal = 8.dp),
            targetState = shownPage,
            transitionSpec = {
                val forward = targetState > initialState
                if (swiped[0]) {
                    swiped[0] = false
                    (slideInHorizontally { if (forward) it / 2 else -it / 2 } + fadeIn()) togetherWith
                        (slideOutHorizontally { if (forward) -it / 2 else it / 2 } + fadeOut())
                } else if (targetState == PAGE_MEDIA) {
                    // The player drops in from the card above; the notifications sink under it.
                    (slideInVertically { -it } + scaleIn(initialScale = 0.7f) + fadeIn()) togetherWith
                        (slideOutVertically { it / 2 } + scaleOut(targetScale = 0.85f) + fadeOut())
                } else {
                    (slideInVertically { it / 2 } + scaleIn(initialScale = 0.85f) + fadeIn()) togetherWith
                        (slideOutVertically { -it } + scaleOut(targetScale = 0.7f) + fadeOut())
                }
            },
            label = "NowBarPage",
        ) { shown ->
            if (shown == PAGE_MEDIA && card != null) MediaPage(card)
            else NotificationsPage(notifications)
        }
    }
}

private val BarGrow = CubicBezierEasing(0.34f, 1.4f, 0.64f, 1f)

private const val WaveStartDelayMs = 300L
private const val WaveDurationMs = 1400
private const val WaveGapMs = 500L
private const val WaveCount = 3
private val WaveReach = 40.dp
private val PulseFill = Color.White.copy(alpha = 0.1f)
private val PulseRim = Color.White.copy(alpha = 0.22f)

/**
 * Where the now bar last sat on the lock screen and how wide it was there (unscaled, as it
 * reveals with a scale), so a notification pulse lights the same bar in the same place.
 */
private object NowBarAnchor {
    var center by mutableStateOf(Offset.Unspecified)
        private set

    var width by mutableIntStateOf(0)
        private set

    var window by mutableStateOf(IntSize.Zero)
        private set

    fun update(center: Offset, width: Int, window: IntSize) {
        this.center = center
        this.width = width
        this.window = window
    }
}

/** The ambient notification pulse: the now bar lights up where it sits, with the app in it. */
@Composable
fun NowBarAmbientNotification(pulse: NowBarStack.AmbientPulse, modifier: Modifier) {
    val context = LocalContext.current
    val icon = remember(pulse.icon, context) { pulse.icon?.loadDrawable(context) }
    val wave = remember { Animatable(1f) }
    // The area the bar may sit in, in the window, and the window's size.
    var area by remember { mutableStateOf(Rect.Zero) }
    var window by remember { mutableStateOf(IntSize.Zero) }
    var bar by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    // Rotated since the bar was last laid out, or never shown: its place is not known.
    val anchored =
        NowBarAnchor.window == window &&
            NowBarAnchor.center.isSpecified &&
            NowBarAnchor.width > 0

    // Doze lights the panel only after the pulse starts, so wait for it and repeat the wave.
    LaunchedEffect(pulse.id) {
        delay(WaveStartDelayMs)
        repeat(WaveCount) {
            wave.snapTo(0f)
            wave.animateTo(1f, tween(durationMillis = WaveDurationMs, easing = LinearEasing))
            delay(WaveGapMs)
        }
    }

    Box(
        modifier
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
            .onGloballyPositioned {
                area = it.boundsInWindow()
                window = it.findRootCoordinates().size
            }
    ) {
        Canvas(Modifier.matchParentSize()) {
            val progress = wave.value
            if (progress >= 1f || bar.isEmpty) return@Canvas
            val reach = WaveReach.toPx()
            for (trail in 0..1) {
                val t = (progress - trail * 0.16f) / (1f - trail * 0.16f)
                if (t <= 0f) continue
                val strength = minOf(t * 7f, 1f) * (1f - t) * (1f - t)
                val grow = reach * t
                drawRoundRect(
                    color = Color.White.copy(alpha = strength * if (trail == 0) 0.7f else 0.35f),
                    topLeft = Offset(bar.left - grow, bar.top - grow),
                    size = Size(bar.width + 2 * grow, bar.height + 2 * grow),
                    cornerRadius = CornerRadius(bar.height / 2 + grow),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
        Row(
            Modifier.align(Alignment.TopCenter)
                .offset {
                    // Where the now bar sits on the lock screen; rotated since, or never shown,
                    // the bottom of the screen.
                    val height = PillHeight.toPx()
                    val anchor = NowBarAnchor.center.takeIf { anchored }
                    val bottom = (area.height - height).coerceAtLeast(0f)
                    if (anchor == null || area.isEmpty) {
                        IntOffset(0, bottom.roundToInt())
                    } else {
                        IntOffset(
                            (anchor.x - area.center.x).roundToInt(),
                            (anchor.y - area.top - height / 2)
                                .coerceIn(0f, bottom)
                                .roundToInt(),
                        )
                    }
                }
                .then(
                    if (anchored) Modifier.width(with(density) { NowBarAnchor.width.toDp() })
                    else Modifier.widthIn(max = PillMaxWidth).fillMaxWidth()
                )
                .height(PillHeight)
                .onGloballyPositioned { bar = it.boundsInParent() }
                .background(Color.Black, CircleShape)
                .background(PulseFill, CircleShape)
                .border(1.dp, PulseRim, CircleShape)
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(
                    painter = rememberDrawablePainter(icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier.size(AppIconSize),
                )
            } else {
                M3Icon(
                    painter = painterResource(R.drawable.ic_notifications_active),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(AppIconSize),
                )
            }
            if (pulse.sender != null || pulse.text != null) {
                Column(Modifier.weight(1f, fill = false)) {
                    pulse.sender?.let { sender ->
                        Text(
                            text = sender,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    pulse.text?.let { text ->
                        Text(
                            text = text,
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaPage(card: MediaCardViewModel) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Artwork(card.background, Modifier.size(ThumbSize).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = card.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.basicMarquee(),
            )
            Text(
                text = card.subtitle,
                color = Secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val play = card.playPauseAction
        if (play != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(PlaySize)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.15f))
                    .then(play.onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier),
                contentAlignment = Alignment.Center,
            ) {
                M3Icon(
                    painter = painterResource(playPauseIcon(play.state)),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(PlaySize * 0.6f),
                )
            }
        }
    }
}

@Composable
private fun NotificationsPage(notifications: List<NowBarNotification>) {
    val context = LocalContext.current
    val apps = notifications.distinctBy { it.packageName }.take(MAX_APP_ICONS)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        apps.forEach { app ->
            val drawable = remember(app.icon) { app.icon?.loadDrawable(context) }
            if (drawable != null) {
                Image(
                    painter = rememberDrawablePainter(drawable),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier.size(AppIconSize),
                )
            }
        }
        Text(
            text = notifications.size.toString(),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
