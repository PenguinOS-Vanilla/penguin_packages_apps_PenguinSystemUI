/*
 * Copyright (C) 2026 The PenguinOS Project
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

package com.android.systemui.keyguard.ui.composable.media

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.Expandable
import com.android.compose.animation.rememberExpandableController
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.common.shared.model.Icon as CommonIcon
import com.android.systemui.common.ui.compose.Icon
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.media.controls.shared.MediaSeekBarStyle
import com.android.systemui.media.controls.ui.compose.StyledNavigationSeekBar
import com.android.systemui.media.controls.ui.compose.rememberMediaSeekBarStyle
import com.android.systemui.media.remedia.shared.model.MediaSessionState
import com.android.systemui.media.remedia.ui.compose.MediaUiBehavior
import com.android.systemui.media.remedia.ui.viewmodel.MediaCardViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaNavigationViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaSecondaryActionViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.penguin.CosFeature
import com.android.systemui.penguin.LockscreenStack
import com.android.systemui.penguin.rememberCosFeature
import com.android.systemui.qs.composefragment.LocalCosSeekColor
import com.android.systemui.qs.composefragment.cosSeekGlow
import com.android.systemui.qs.composefragment.cosStatusGlow
import com.android.systemui.qs.composefragment.rememberCosMediaColor
import com.android.systemui.qs.shared.style.GlassBackdrop
import com.android.systemui.qs.shared.style.LiquidGlassSurface
import com.android.systemui.qs.shared.style.LiquidGlassTune
import com.android.systemui.qs.shared.style.glassBackdropRegion
import com.android.systemui.qs.shared.style.glassBlurRegion
import com.android.systemui.qs.shared.style.liquidGlassCosStyle
import com.android.systemui.qs.shared.style.liquidGlassEnabled
import com.android.systemui.qs.shared.style.liquidGlassRim
import com.android.systemui.res.R
import kotlin.math.min

private val CardCorner = 28.dp
private val CardPadding = 18.dp
private val ThumbnailSize = 64.dp
private val ThumbnailCorner = 10.dp
private val ControlSize = 44.dp
private val TrackHeight = 6.dp
private val CompactGlass = Color(0xFF3A3A3C).copy(alpha = 0.45f)
private val SmokyGlass = Color(0xFF1C1C1E).copy(alpha = 0.78f)
private val CardBorder = Color.White.copy(alpha = 0.18f)
private val Secondary = Color.White.copy(alpha = 0.6f)

@Composable
fun LockscreenMediaCard(
    viewModelFactory: MediaViewModel.Factory,
    behavior: MediaUiBehavior,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val viewModel =
        rememberViewModel("LockscreenMediaCard") {
            viewModelFactory.create(
                context = context,
                carouselVisibility = behavior.carouselVisibility,
            )
        }
    val cards = viewModel.cards
    if (cards.isEmpty()) return
    DisposableEffect(Unit) {
        LockscreenMediaExpansion.cardShown = true
        onDispose {
            LockscreenMediaExpansion.cardShown = false
            if (!LockscreenMediaExpansion.dozing) LockscreenMediaExpansion.card = null
        }
    }
    val pagerState = rememberPagerState(pageCount = { cards.size })
    LaunchedEffect(pagerState, cards.size) {
        snapshotFlow { pagerState.settledPage }
            .collect { if (it < cards.size) viewModel.onCardSelected(it) }
    }
    val selected = cards.getOrNull(pagerState.currentPage) ?: cards.first()
    SideEffect { LockscreenMediaExpansion.card = selected }
    LaunchedEffect(selected.background) { LockscreenMediaExpansion.artwork = selected.background }
    LaunchedEffect(selected.subtitle, selected.title) {
        LockscreenMediaExpansion.track = selected.subtitle to selected.title
    }
    HorizontalPager(
        state = pagerState,
        pageSpacing = 12.dp,
        userScrollEnabled = !LockscreenMediaExpansion.expanded,
        modifier = modifier,
    ) { page ->
        MediaCard(cards[page], isSelected = page == pagerState.currentPage)
    }
}

/**
 * The lock screen's player card in the notification shade. It leaves the lock screen's expansion
 * state alone: it does not expand, fold into the now bar or report its track, and it sits on the
 * shade's glass instead of blurring the wallpaper.
 */
@Composable
fun ShadeMediaCard(
    viewModelFactory: MediaViewModel.Factory,
    behavior: MediaUiBehavior,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val viewModel =
        rememberViewModel("ShadeMediaCard") {
            viewModelFactory.create(
                context = context,
                carouselVisibility = behavior.carouselVisibility,
            )
        }
    val cards = viewModel.cards
    if (cards.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { cards.size })
    LaunchedEffect(pagerState, cards.size) {
        snapshotFlow { pagerState.settledPage }
            .collect { if (it < cards.size) viewModel.onCardSelected(it) }
    }
    HorizontalPager(state = pagerState, pageSpacing = 12.dp, modifier = modifier) { page ->
        MediaCard(cards[page], isSelected = page == pagerState.currentPage, inShade = true)
    }
}

/** Keeps the media for the now bar while the card is hidden on the ambient display. */
@Composable
fun LockscreenDozingMedia(viewModelFactory: MediaViewModel.Factory, behavior: MediaUiBehavior) {
    val context = LocalContext.current
    val viewModel =
        rememberViewModel("LockscreenDozingMedia") {
            viewModelFactory.create(
                context = context,
                carouselVisibility = behavior.carouselVisibility,
            )
        }
    val folded by remember { derivedStateOf { LockscreenMediaExpansion.nowBarFolded } }
    val cards = viewModel.cards
    val card =
        cards.firstOrNull { it.playPauseAction?.state == MediaSessionState.Playing }
            ?: cards.firstOrNull().takeIf { folded }
    SideEffect {
        if (!LockscreenMediaExpansion.cardShown) LockscreenMediaExpansion.card = card
    }
    DisposableEffect(Unit) {
        onDispose {
            if (!LockscreenMediaExpansion.cardShown) LockscreenMediaExpansion.card = null
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCard(card: MediaCardViewModel, isSelected: Boolean, inShade: Boolean = false) {
    val seekColor = rememberCosMediaColor((card.background as? CommonIcon.Loaded)?.drawable)
    val style by rememberLockscreenMediaStyle()
    CompositionLocalProvider(LocalCosSeekColor provides seekColor) {
        MediaCardBody(card, isSelected, style, inShade)
    }
}

@Composable
private fun MediaCardBody(
    card: MediaCardViewModel,
    isSelected: Boolean,
    style: LockscreenMediaStyle,
    inShade: Boolean,
) {
    val density = LocalDensity.current
    // In the shade the card never expands.
    val f = if (inShade) 0f else LockscreenMediaExpansion.fraction
    val glass = liquidGlassEnabled()
    val cosGlass = liquidGlassCosStyle()
    val cos = rememberCosFeature(CosFeature.LockscreenMedia)
    val context = androidx.compose.ui.platform.LocalContext.current
    val lens = glass && com.android.systemui.qs.shared.style.LiquidGlass.lens(context).value
    val uiMode = androidx.compose.ui.platform.LocalConfiguration.current.uiMode
    val tuneGeneration = com.android.systemui.qs.shared.style.LiquidGlassTune.generation.value
    val cosShade = rememberCosFeature(CosFeature.ShadeLook)
    val notifLook =
        com.android.systemui.qs.shared.style.LiquidGlass.notifLookGeneration(context).value
    val lensFill =
        remember(context, glass, uiMode, tuneGeneration, notifLook) {
            Color(com.android.systemui.qs.shared.style.LiquidGlass.notificationCardFill(context))
        }
    val shadeCard =
        remember(context, glass, uiMode, tuneGeneration, cosShade, notifLook) {
            val lg = com.android.systemui.qs.shared.style.LiquidGlass
            // The card's text and buttons are always white.
            val dark =
                context.createConfigurationContext(
                    Configuration(context.resources.configuration).apply {
                        this.uiMode =
                            (this.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                                Configuration.UI_MODE_NIGHT_YES
                    }
                )
            Triple(
                Color(lg.shadeCardFill(dark)),
                lg.shadeCardMaterial(dark),
                lg.shadeCardBlurRadius(dark),
            )
        }
    val blurAlpha: () -> Float = remember {
        {
            val state = LockscreenMediaExpansion
            // The window blur is not part of the card's layer: it fades with the fold itself.
            val folding = (1f - state.nowBarFraction * 2f).coerceAtLeast(0f)
            if (state.fraction > 0f || !state.mediaVisible) 0f
            else min(state.lockscreenAlpha, state.cardAlpha) * folding * state.overlayBlurAlpha *
                // The clock region, and the card in it, fades as the expanded list covers it.
                (1f - LockscreenStack.clockCover)
        }
    }
    Expandable(
        controller = rememberExpandableController(color = Color.Transparent, shape = RoundedCornerShape(CardCorner)),
        useModifierBasedImplementation = true,
        defaultMinSize = false,
    ) { expandable ->
        Box(
            Modifier.fillMaxWidth()
                // Pulling the card down folds it and the notifications into the now bar.
                .onPullDown({ !inShade && LockscreenMediaExpansion.nowBarEnabled }) {
                    LockscreenMediaExpansion.minimize()
                }
                .clip(RoundedCornerShape(CardCorner))
                .then(
                    if (glass || lens || inShade) Modifier
                    else Modifier.border(1.dp, CardBorder, RoundedCornerShape(CardCorner))
                )
        ) {
        val immersive = cos && f > 0f
        if (immersive) {
            // The card scrolls up and fades with the clock region as the expanded notification
            // list scrolls, through a graphics layer the backdrop does not see.
            Box(
                Modifier.matchParentSize()
                    .glassBackdropRegion(
                        CardCorner,
                        motion =
                            GlassBackdrop.Motion(
                                { -LockscreenStack.coverScroll },
                                { 1f - LockscreenStack.clockCover },
                            ),
                    )
            )
        } else if (!inShade) {
            // The shade's glass is already blurred behind the card.
            WallpaperBlur(
                alpha = blurAlpha,
                corner = CardCorner,
                modifier = Modifier.matchParentSize(),
                radius =
                    if (lens) {
                        with(density) {
                            LiquidGlassTune.f("cos_blur", 62.0f).toInt().coerceAtLeast(1).toDp()
                        }
                    } else {
                        40.dp
                    },
                keepScrim = lens,
            )
        }
        Box(
            Modifier.matchParentSize()
                .background(
                    if (immersive) Color.Transparent
                    else if (inShade) shadeCard.first
                    else lerpColor(
                        when {
                            lens -> lensFill
                            glass -> LiquidGlassSurface
                            else -> CompactGlass
                        },
                        SmokyGlass,
                        f,
                    )
                )
                .then(
                    when {
                        immersive -> Modifier
                        inShade ->
                            if (shadeCard.third <= 0) Modifier
                            else Modifier.glassBlurRegion(
                                    RoundedCornerShape(CardCorner),
                                    material = shadeCard.second,
                                    radiusPx = shadeCard.third,
                                )
                                .then(
                                    if (shadeCard.second != 0) Modifier
                                    else Modifier.liquidGlassRim(RoundedCornerShape(CardCorner))
                                )
                        // The blur behind the card is WallpaperBlur's; a second would double it.
                        !glass || cosGlass -> Modifier
                        else -> Modifier.liquidGlassRim(RoundedCornerShape(CardCorner))
                    }
                )
                .cosStatusGlow(card.title to card.subtitle, CardCorner)
        )
        if (style != LockscreenMediaStyle.DEFAULT && !immersive && !lens && !inShade) {
            StyleBackdrop(card, style, Modifier.matchParentSize())
        }
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        if (!isSelected || inShade) return@onGloballyPositioned
                        val pad = with(density) { CardPadding.toPx() }
                        val size = with(density) { ThumbnailSize.toPx() }
                        val x =
                            if (style == LockscreenMediaStyle.ONE_UI) {
                                coordinates.size.width - pad - size
                            } else {
                                pad
                            }
                        val origin = coordinates.positionInWindow() + Offset(x, pad)
                        LockscreenMediaExpansion.thumbnailBounds = Rect(origin, Size(size, size))
                    }
                    .combinedClickable(
                        onClick = { card.onClick(expandable) },
                        onLongClick = card.onLongClick,
                    )
                    .semantics { contentDescription = card.contentDescription }
                    .padding(CardPadding),
        ) {
            // The album art style shows the artwork behind the card, except where that is off.
            val showThumbnail = style != LockscreenMediaStyle.ALBUM_ART || inShade || lens
            Header(card, f, style, showThumbnail, inShade)
            Spacer(Modifier.height(lerp(16f, 12f, f).dp))
            SeekBar(card)
            Spacer(Modifier.height(10.dp))
            Controls(card)
        }
        }
    }
}

@Composable
private fun Header(
    card: MediaCardViewModel,
    f: Float,
    style: LockscreenMediaStyle,
    showThumbnail: Boolean,
    inShade: Boolean,
) {
    val artAtEnd = style == LockscreenMediaStyle.ONE_UI
    Row(verticalAlignment = Alignment.CenterVertically) {
        val thumbnail = if (showThumbnail) lerp(ThumbnailSize.value, 0f, f).dp else 0.dp
        val art: @Composable () -> Unit = {
        Box(
            modifier =
                Modifier.size(thumbnail)
                    .graphicsLayer {
                        alpha = if (!inShade && LockscreenMediaExpansion.fraction > 0f) 0f else 1f
                    }
                    .clip(RoundedCornerShape(ThumbnailCorner))
                    .then(
                        if (inShade) {
                            Modifier
                        } else {
                            Modifier.clickable { LockscreenMediaExpansion.toggle() }
                                .semantics { contentDescription = "Expand media" }
                        }
                    )
        ) {
            Artwork(card.background, Modifier.fillMaxWidth().fillMaxHeight())
        }
        }
        val gap = if (showThumbnail) lerp(14f, 0f, f).dp else 0.dp
        if (!artAtEnd) {
            art()
            Spacer(Modifier.width(gap))
        }
        Column(
            modifier =
                Modifier.weight(1f)
                    .then(
                        if (!inShade && LockscreenMediaExpansion.expanded) {
                            Modifier.pointerInput(Unit) {
                                detectTapGestures { LockscreenMediaExpansion.collapse() }
                            }
                        } else {
                            Modifier
                        }
                    ),
            horizontalAlignment = BiasAlignment.Horizontal(lerp(-1f, 0f, f)),
        ) {
            Text(
                text = card.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = card.subtitle,
                color = Secondary,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (artAtEnd) {
            Spacer(Modifier.width(gap))
            art()
        } else {
            Icon(
                icon = card.icon,
                tint = Secondary,
                modifier = Modifier.padding(start = 8.dp).size(20.dp),
            )
        }
    }
}

/**
 * Background of the non-default player styles, on the card and on the expanded player. Expanded,
 * the album art style blurs its artwork, as the sharp cover already shows above the card.
 */
@Composable
private fun StyleBackdrop(card: MediaCardViewModel, style: LockscreenMediaStyle, modifier: Modifier) {
    val accent = LocalCosSeekColor.current
    Box(modifier) {
        when (style) {
            LockscreenMediaStyle.ALBUM_ART -> {
                // Read the expansion while drawing, so the card does not recompose every frame.
                Artwork(
                    card.background,
                    Modifier.matchParentSize().graphicsLayer {
                        val f = LockscreenMediaExpansion.fraction
                        scaleX = 1f + 0.3f * f
                        scaleY = 1f + 0.3f * f
                        val radius = 40.dp.toPx() * f
                        clip = true
                        renderEffect =
                            if (radius > 0f) BlurEffect(radius, radius, TileMode.Clamp) else null
                    },
                )
                Box(
                    Modifier.matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.7f))
                            )
                        )
                )
            }
            LockscreenMediaStyle.COS -> {
                Artwork(
                    card.background,
                    Modifier.matchParentSize()
                        .graphicsLayer {
                            scaleX = 1.3f
                            scaleY = 1.3f
                        }
                        .blur(40.dp),
                )
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.35f)))
            }
            LockscreenMediaStyle.ONE_UI -> {
                val tint = if (accent == 0) Color(0xFF2C2C2E) else Color(accent)
                Box(
                    Modifier.matchParentSize()
                        .background(lerpColor(tint, Color.Black, 0.55f).copy(alpha = 0.92f))
                )
            }
            LockscreenMediaStyle.DEFAULT -> Unit
        }
    }
}

@Composable
private fun SeekBar(card: MediaCardViewModel) {
    val showing = card.navigation as? MediaNavigationViewModel.Showing ?: return
    val current by rememberUpdatedState(showing)
    val progress = showing.progress.coerceIn(0f, 1f)
    val seekBarStyle by rememberMediaSeekBarStyle()
    Row(verticalAlignment = Alignment.CenterVertically) {
        TimeText(showing.progressText)
        if (seekBarStyle != MediaSeekBarStyle.DEFAULT) {
            StyledNavigationSeekBar(
                navigation = showing,
                style = seekBarStyle,
                artwork = (card.background as? CommonIcon.Loaded)?.drawable,
                isPlaying = card.playPauseAction?.state == MediaSessionState.Playing,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp).height(24.dp),
            )
        } else Box(
            modifier =
                Modifier.weight(1f)
                    .padding(horizontal = 10.dp)
                    .height(24.dp)
                    .cosSeekGlow(progress, showing.isSquiggly, showing.isScrubbing, LocalCosSeekColor.current)
                    .semantics { contentDescription = showing.contentDescription }
                    .then(
                        if (showing.onScrubChange != null) {
                            Modifier.pointerInput(Unit) {
                                var total = Offset.Zero
                                detectHorizontalDragGestures(
                                    onDragStart = { total = Offset.Zero },
                                    onDragEnd = { current.onScrubFinished?.invoke(total, true) },
                                    onDragCancel = {
                                        current.onScrubFinished?.invoke(Offset.Zero, false)
                                    },
                                ) { change, dragAmount ->
                                    total += Offset(dragAmount, 0f)
                                    current.onScrubChange?.invoke(
                                        (change.position.x / size.width).coerceIn(0f, 1f)
                                    )
                                }
                            }
                        } else {
                            Modifier
                        }
                    ),
            contentAlignment = Alignment.CenterStart,
        ) {
            val grow = if (showing.isScrubbing) 1.6f else 1f
            Box(
                Modifier.fillMaxWidth()
                    .height(TrackHeight * grow)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f))
            )
            Box(
                Modifier.fillMaxWidth(progress)
                    .height(TrackHeight * grow)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.72f))
            )
        }
        TimeText(showing.durationText)
    }
}

@Composable
private fun TimeText(text: String) {
    Text(text = text, color = Secondary, fontSize = 13.sp, maxLines = 1)
}

@Composable
private fun Controls(card: MediaCardViewModel) {
    val extras = card.additionalActions.filterIsInstance<MediaSecondaryActionViewModel.Action>()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SlotOrSpace(extras.getOrNull(0), ControlSize - 8.dp, Secondary)
        SlotOrSpace(
            card.navigation.left as? MediaSecondaryActionViewModel.Action,
            ControlSize,
            Color.White,
            R.drawable.ic_penguin_media_previous,
        )
        val play =
            card.playPauseAction?.let { action ->
                action.icon?.let { MediaSecondaryActionViewModel.Action(it, action.onClick) to action.state }
            }
        SlotOrSpace(
            play?.first,
            ControlSize + 12.dp,
            Color.White,
            play?.second?.let(::playPauseIcon),
        )
        SlotOrSpace(
            card.navigation.right as? MediaSecondaryActionViewModel.Action,
            ControlSize,
            Color.White,
            R.drawable.ic_penguin_media_next,
        )
        SlotOrSpace(card.outputSwitcherChipButton, ControlSize - 8.dp, Secondary)
    }
}

@Composable
private fun SlotOrSpace(
    action: MediaSecondaryActionViewModel.Action?,
    size: Dp,
    tint: Color,
    iconRes: Int? = null,
) {
    if (action == null) {
        Spacer(Modifier.size(size))
        return
    }
    Box(
        modifier =
            Modifier.size(size)
                .clip(CircleShape)
                .then(action.onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (iconRes == null) {
            Icon(icon = action.icon, tint = tint, modifier = Modifier.size(size * 0.6f))
        } else {
            M3Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(size * 0.66f),
            )
        }
    }
}

@Composable
internal fun Artwork(artwork: CommonIcon?, modifier: Modifier) {
    when (artwork) {
        is CommonIcon.Loaded ->
            Image(
                painter = rememberDrawablePainter(artwork.drawable),
                contentDescription = null,
                modifier = modifier,
                contentScale = ContentScale.Crop,
            )
        is CommonIcon.Resource ->
            Image(
                painter = painterResource(artwork.resId),
                contentDescription = null,
                modifier = modifier,
                contentScale = ContentScale.Crop,
            )
        null -> Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

internal fun playPauseIcon(state: MediaSessionState) =
    if (state == MediaSessionState.Playing) {
        R.drawable.ic_penguin_media_pause
    } else {
        R.drawable.ic_penguin_media_play
    }
