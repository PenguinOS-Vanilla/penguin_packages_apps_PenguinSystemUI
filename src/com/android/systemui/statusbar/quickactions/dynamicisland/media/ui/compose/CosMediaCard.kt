/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.dynamicisland.media.ui.compose

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.android.systemui.common.shared.model.Icon as UiIcon
import com.android.systemui.common.ui.compose.Icon as UiIconView
import com.android.systemui.media.controls.shared.MediaSeekBarStyle
import com.android.systemui.media.controls.shared.model.MediaAction
import com.android.systemui.media.controls.ui.composable.StyledMediaSeekBar
import com.android.systemui.statusbar.quickactions.dynamicisland.media.shared.model.MediaControlChipModel
import com.android.systemui.statusbar.quickactions.popups.ui.compose.CosVoicePrint
import com.android.systemui.statusbar.quickactions.popups.ui.compose.LocalIslandCardPadding
import com.android.systemui.statusbar.quickactions.popups.ui.compose.PopupSurface
import com.android.systemui.statusbar.quickactions.popups.ui.compose.islandGlassCards
import com.android.systemui.statusbar.quickactions.popups.ui.compose.rememberCosArtTint
import com.android.systemui.statusbar.quickactions.popups.ui.compose.rememberVoicePrintTint
import kotlinx.coroutines.launch

private object CosMediaCard {
    val Corner = 50.dp
    val ArtSize = 66.dp
    val ArtCorner = 12.dp
    val Margin = 20.dp
    val Secondary = Color.White.copy(alpha = 0.55f)
    val ButtonArea = 48.dp
    val CustomIconSize = 25.dp
    val Track = Color.White.copy(alpha = 0.2f)
    val Progress = Color.White.copy(alpha = 0.6f)

    val Move = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
    val PressDown = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val PressUp = CubicBezierEasing(0f, 0f, 0.2f, 1f)
}

@Composable
fun CosMediaCard(
    model: MediaControlChipModel,
    modifier: Modifier = Modifier,
    seekBarStyle: MediaSeekBarStyle = MediaSeekBarStyle.DEFAULT,
) {
    val artwork = remember(model.artworkIcon) { (model.artworkIcon as? UiIcon.Loaded)?.drawable }
    val tint = rememberCosArtTint(artwork)
    val shape = RoundedCornerShape(CosMediaCard.Corner)
    if (islandGlassCards()) {
        PopupSurface(shape = shape, modifier = modifier.widthIn(min = 320.dp, max = 400.dp)) {
            CosMediaCardContent(model, artwork, Modifier.background(lowerHalf(tint)), seekBarStyle)
        }
        return
    }
    CosMediaCardContent(
        model,
        artwork,
        modifier
            .widthIn(min = 320.dp, max = 400.dp)
            .clip(shape)
            .background(Color.Black)
            .background(lowerHalf(tint))
            .padding(LocalIslandCardPadding.current),
        seekBarStyle,
    )
}

/** The artwork tint below the middle; the top stays the island's black. */
private fun lowerHalf(tint: Color): Brush =
    Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Transparent, 1f to tint)

@Composable
private fun CosMediaCardContent(
    model: MediaControlChipModel,
    artwork: android.graphics.drawable.Drawable?,
    modifier: Modifier,
    seekBarStyle: MediaSeekBarStyle = MediaSeekBarStyle.DEFAULT,
) {
    Column(modifier = modifier.padding(bottom = 19.dp)) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = CosMediaCard.Margin, end = 27.dp, top = 24.dp)
                    .pointerInput(model.openApp) { detectTapGestures { model.openApp?.invoke() } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CosCardArtwork(model)
            Row(Modifier.weight(1f).padding(start = 16.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    CosSwitchText(
                        text = model.songName?.toString().orEmpty(),
                        color = Color.White,
                        bold = true,
                    )
                    CosSwitchText(
                        text = model.artistName?.toString().orEmpty(),
                        color = CosMediaCard.Secondary,
                        bold = false,
                    )
                }
                Box(Modifier.height(22.dp), contentAlignment = Alignment.Center) {
                    CosVoicePrint(
                        playing = model.isPlaying,
                        size = 26.dp,
                        colors = rememberVoicePrintTint(artwork),
                    )
                }
            }
        }

        if (model.durationMs > 0L) {
            CosSeekBar(
                model = model,
                style = seekBarStyle,
                artwork = artwork,
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 23.dp)
                        .padding(top = 16.dp),
            )
        }

        val custom = model.customActions.take(2)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            /** Five equal slots inside 95% of the width put their centers at 12/31/50/69/88%. */
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = maxWidth * 0.025f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(5) { index ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        when (index) {
                            0 -> CosCustomButton(custom.getOrNull(0))
                            1 -> CosTransportButton(model.previousAction, forward = false)
                            2 -> CosPlayPause(model)
                            3 -> CosTransportButton(model.nextAction, forward = true)
                            4 -> CosCustomButton(custom.getOrNull(1))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CosCardArtwork(model: MediaControlChipModel) {
    val angle = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(model.artworkIcon) }
    LaunchedEffect(model.artworkIcon) {
        if (shown == model.artworkIcon) return@LaunchedEffect
        shown = model.artworkIcon
        angle.snapTo(0f)
        angle.animateTo(
            0f,
            spring(dampingRatio = 0.5f, stiffness = 93.4f),
            initialVelocity = -3140f,
        )
    }
    val artwork = model.artworkIcon ?: model.appIcon
    Box(
        Modifier.size(CosMediaCard.ArtSize)
            .graphicsLayer { rotationZ = angle.value }
            .clip(RoundedCornerShape(CosMediaCard.ArtCorner))
            .background(Color.White.copy(alpha = 0.08f))
    ) {
        if (artwork != null) {
            UiIconView(icon = artwork, modifier = Modifier.size(CosMediaCard.ArtSize), tint = Color.Unspecified)
        }
    }
}

@Composable
private fun CosSwitchText(text: String, color: Color, bold: Boolean) {
    Crossfade(
        targetState = text,
        animationSpec = tween(300, easing = CosMediaCard.Move),
        label = "cos_media_text",
    ) { words ->
        Text(
            text = words,
            color = color,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 22.dp),
        )
    }
}

/** An empty custom action still occupies its slot so the transport stays centered. */
@Composable
private fun CosCustomButton(action: MediaAction?) {
    if (action == null) return
    val icon = action.icon
    val painter =
        remember(icon) {
            icon?.let {
                BitmapPainter(
                    (it.constantState?.newDrawable() ?: it).mutate().toBitmap().asImageBitmap()
                )
            }
        }
    val enabled = action.action != null
    Box(
        Modifier.size(CosMediaCard.ButtonArea)
            .graphicsLayer { alpha = if (enabled) 1f else 0.3f }
            .semantics { action.contentDescription?.let { contentDescription = it.toString() } }
            .cosPress(enabled) { action.action?.run() },
        contentAlignment = Alignment.Center,
    ) {
        if (painter != null) {
            Image(
                painter = painter,
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.6f)),
                modifier = Modifier.size(CosMediaCard.CustomIconSize),
            )
        }
    }
}

@Composable
private fun CosSeekBar(
    model: MediaControlChipModel,
    modifier: Modifier = Modifier,
    style: MediaSeekBarStyle = MediaSeekBarStyle.DEFAULT,
    artwork: android.graphics.drawable.Drawable? = null,
) {
    if (style != MediaSeekBarStyle.DEFAULT) {
        var scrubbing by remember { mutableStateOf(false) }
        val seekTo = model.seekTo
        Row(modifier.heightIn(min = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            CosTime(model.positionMs)
            StyledMediaSeekBar(
                style = style,
                artwork = artwork,
                positionMs = model.positionMs,
                durationMs = model.durationMs,
                isPlaying = model.isPlaying,
                isScrubbing = scrubbing,
                modifier = Modifier.weight(1f).height(34.dp).padding(horizontal = 8.dp),
                interactive = model.canBeScrubbed && seekTo != null,
                onScrubStart = { scrubbing = true },
                onScrubStop = { scrubbing = false },
                onSeek = { seekTo?.invoke(it) },
            )
            CosTime(model.durationMs - model.positionMs, remaining = true)
        }
        return
    }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val seekTo by rememberUpdatedState(model.seekTo)
    val duration = model.durationMs.coerceAtLeast(1L)
    val interactive = model.canBeScrubbed && model.seekTo != null
    val shownPosition =
        if (dragging) (dragFraction * duration).toLong() else model.positionMs.coerceIn(0L, duration)
    val shownFraction =
        if (dragging) dragFraction else (shownPosition.toFloat() / duration).coerceIn(0f, 1f)
    Row(modifier.heightIn(min = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        CosTime(shownPosition)
        Canvas(
            Modifier.weight(1f)
                .height(18.dp)
                .padding(horizontal = 8.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(shownFraction, 0f..1f)
                    if (interactive) {
                        setProgress { fraction ->
                            seekTo?.invoke((fraction.coerceIn(0f, 1f) * duration).toLong())
                            true
                        }
                    }
                }
                .then(
                    if (interactive) {
                        Modifier.pointerInput(duration) {
                                detectTapGestures { offset ->
                                    seekTo?.invoke(
                                        ((offset.x / size.width).coerceIn(0f, 1f) * duration).toLong()
                                    )
                                }
                            }
                            .pointerInput(duration) {
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        dragging = true
                                        dragFraction = (it.x / size.width).coerceIn(0f, 1f)
                                    },
                                    onDragEnd = {
                                        seekTo?.invoke((dragFraction * duration).toLong())
                                        dragging = false
                                    },
                                    onDragCancel = { dragging = false },
                                    onHorizontalDrag = { change, _ ->
                                        dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                                    },
                                )
                            }
                    } else {
                        Modifier
                    }
                )
        ) {
            val height = 6.dp.toPx()
            val top = (size.height - height) / 2f
            val radius = CornerRadius(height / 2f)
            drawRoundRect(CosMediaCard.Track, Offset(0f, top), Size(size.width, height), radius)
            if (shownFraction > 0f) {
                drawRoundRect(
                    CosMediaCard.Progress,
                    Offset(0f, top),
                    Size(size.width * shownFraction, height),
                    radius,
                )
            }
        }
        CosTime(duration - shownPosition, remaining = true)
    }
}

@Composable
private fun CosTime(ms: Long, remaining: Boolean = false) {
    val seconds = (ms / 1000).coerceAtLeast(0)
    Text(
        text = (if (remaining) "-" else "") + "%d:%02d".format(seconds / 60, seconds % 60),
        color = CosMediaCard.Secondary,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
        style = TextStyle(fontFeatureSettings = "tnum"),
        maxLines = 1,
    )
}

@Composable
private fun Modifier.cosPress(enabled: Boolean, onClickAction: () -> Unit): Modifier {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClickAction)
    return this.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .semantics {
            role = Role.Button
            if (enabled) {
                onClick {
                    currentOnClick()
                    true
                }
            } else {
                disabled()
            }
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onPress = {
                    scope.launch { scale.animateTo(0.92f, tween(200, easing = CosMediaCard.PressDown)) }
                    tryAwaitRelease()
                    scope.launch { scale.animateTo(1f, tween(340, easing = CosMediaCard.PressUp)) }
                },
                onTap = { currentOnClick() },
            )
        }
}

@Composable
private fun CosTransportButton(action: MediaAction?, forward: Boolean) {
    val enabled = action?.action != null
    Box(
        Modifier.size(CosMediaCard.ButtonArea)
            .graphicsLayer { alpha = if (enabled) 1f else 0.3f }
            .semantics { action?.contentDescription?.let { contentDescription = it.toString() } }
            .cosPress(enabled) { action?.action?.run() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 36.dp, height = 20.dp)) {
            val triangle = roundedTriangle(size.width / 2f, size.height)
            scale(scaleX = if (forward) 1f else -1f, scaleY = 1f) {
                drawPath(triangle, Color.White)
                translate(left = size.width / 2f) { drawPath(triangle, Color.White) }
            }
        }
    }
}

@Composable
private fun CosPlayPause(model: MediaControlChipModel) {
    val action = model.playOrPause
    Box(
        Modifier.size(CosMediaCard.ButtonArea)
            .semantics { action?.contentDescription?.let { contentDescription = it.toString() } }
            .cosPress(action?.action != null) { action?.action?.run() },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(
            targetState = model.isPlaying,
            animationSpec = tween(180, easing = CosMediaCard.Move),
            label = "cos_media_play_pause",
        ) { playing ->
            Canvas(Modifier.size(width = 26.dp, height = 33.dp)) {
                if (playing) {
                    val width = size.width * (10f / 26f)
                    val radius = CornerRadius(width * 0.23f)
                    drawRoundRect(Color.White, Offset.Zero, Size(width, size.height), radius)
                    drawRoundRect(
                        Color.White,
                        Offset(size.width - width, 0f),
                        Size(width, size.height),
                        radius,
                    )
                } else {
                    drawPath(roundedTriangle(size.width, size.height), Color.White)
                }
            }
        }
    }
}

private fun roundedTriangle(width: Float, height: Float): Path =
    Path().apply {
        moveTo(0f, height * 0.13f)
        cubicTo(0f, height * 0.02f, width * 0.07f, 0f, width * 0.17f, height * 0.06f)
        lineTo(width * 0.92f, height * 0.4f)
        cubicTo(
            width * 1.02f,
            height * 0.45f,
            width * 1.02f,
            height * 0.55f,
            width * 0.92f,
            height * 0.6f,
        )
        lineTo(width * 0.17f, height * 0.94f)
        cubicTo(width * 0.07f, height, 0f, height * 0.98f, 0f, height * 0.87f)
        close()
    }
