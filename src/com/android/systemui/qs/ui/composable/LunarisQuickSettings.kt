/*
 * Copyright (C) 2026 The LunarisAOSP Project
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.ui.composable

import android.content.BroadcastReceiver
import com.android.systemui.qs.composefragment.lunarisPageOverflow
import com.android.systemui.qs.composefragment.lunarisPagerOverflow
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Vibrator
import android.service.quicksettings.Tile
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.gesture.gesturesDisabled
import com.android.compose.modifiers.thenIf
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.media.remedia.ui.compose.Media
import com.android.systemui.penguin.CosShadeSwitch
import com.android.systemui.qs.composefragment.BrightnessLayout
import com.android.systemui.qs.composefragment.LocalQsTileDetails
import com.android.systemui.qs.composefragment.PenguinMediaCard
import com.android.systemui.qs.composefragment.detailsOrPrimary
import com.android.systemui.qs.composefragment.detailsOrSettings
import com.android.systemui.qs.composefragment.glassSurface
import com.android.systemui.qs.composefragment.primaryAction
import com.android.systemui.qs.composefragment.rememberTileState
import com.android.systemui.qs.composefragment.ui.GridAnchor
import com.android.systemui.qs.panels.ui.compose.TileListener
import com.android.systemui.qs.panels.ui.compose.infinitegrid.SmallTileContent
import com.android.systemui.qs.panels.ui.compose.toolbar.EditModeButton
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.shared.ui.QuickSettings.Elements
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.res.R
import com.android.systemui.scene.shared.model.Overlays
import kotlinx.coroutines.flow.filterNotNull

/*
 * The Lunaris (Modular QS) style: a media card beside tall brightness and ringer sliders, two wide
 * connectivity tiles, then round toggles. Rows move with Lunaris' motion: they fade and drop in one
 * after another as the panel opens, and lag behind by depth while swiping between Quick Settings and
 * the notifications.
 */

private val LunarisGap = 12.dp
private val LunarisCorner = 26.dp
private const val LunarisColumns = 4
private const val LunarisRows = 4
private const val LunarisControlRows = 2
private val LunarisWideSpecs = listOf("cell", "internet", "wifi")
private const val LunarisBluetoothSpec = "bt"

/** How Lunaris rows move: [expansion] for opening, [swipe] for the panel switch. */
private class LunarisMotion(
    val expansion: () -> Float,
    /** Progress of a Quick Settings / notifications swipe, or < 0 when not swiping. */
    val swipe: () -> Float,
    /** +1 when the panel moves towards the end edge during the swipe, -1 towards the start. */
    val direction: () -> Float,
    val width: () -> Float,
    val rows: Int,
)

private val LocalLunarisMotion = compositionLocalOf<LunarisMotion?> { null }

/** Lunaris' QS motion curves (LunarisQsMotion). */
private object LunarisCurves {
    fun smoothStep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    fun entranceAlpha(expansion: Float, depth: Float): Float {
        val delay = 0.04f + 0.14f * depth.coerceIn(0f, 1f)
        return smoothStep((expansion - delay) / 0.62f)
    }

    /** In dp, negative is up. */
    fun entranceTranslation(expansion: Float, depth: Float): Float {
        val remaining = 1f - expansion.coerceIn(0f, 1f)
        return -(56f + 32f * depth.coerceIn(0f, 1f)) * remaining * remaining
    }

    fun panelRowOffset(progress: Float, depth: Float, width: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return width.coerceAtLeast(0f) * 0.22f * depth.coerceIn(0f, 1f) * 4f * p * (1f - p)
    }
}

/** Moves one Lunaris row: [row] 0 is the top of the panel, deeper rows move more. */
private fun Modifier.lunarisRow(motion: LunarisMotion?, row: Int): Modifier {
    if (motion == null) return this
    val depth = ((row + 1f) / (motion.rows + 1f)).coerceIn(0f, 1f)
    return graphicsLayer {
        val expansion = motion.expansion()
        alpha = LunarisCurves.entranceAlpha(expansion, depth)
        translationY =
            (LunarisCurves.entranceTranslation(expansion, depth) -
                    LunarisCurves.entranceTranslation(expansion, 0f))
                .dp
                .toPx()
        val swipe = motion.swipe()
        translationX =
            if (swipe >= 0f) {
                motion.direction() * LunarisCurves.panelRowOffset(swipe, depth, motion.width())
            } else {
                0f
            }
    }
}

@Composable
private fun ContentScope.rememberLunarisMotion(rows: Int, widthPx: Float): LunarisMotion {
    val state = layoutState
    val key = contentKey
    val host = qsHostTransition()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val width by androidx.compose.runtime.rememberUpdatedState(widthPx)
    return remember(state, key, host, rows, rtl) {
        fun switch(): TransitionState.Transition? =
            (state.transitionState as? TransitionState.Transition)?.takeIf {
                it.key == CosShadeSwitch && (it.fromContent == key || it.toContent == key)
            }
        LunarisMotion(
            expansion = { host.shownProgress() },
            swipe = { switch()?.progress ?: -1f },
            direction = {
                // Quick Settings slides out towards the end edge and comes back from it.
                val leaving = switch()?.fromContent == key
                val sign = if (leaving) 1f else -1f
                if (rtl) -sign else sign
            },
            width = { width },
            rows = rows,
        )
    }
}

@Composable
internal fun ContentScope.LunarisQuickSettingsContent(
    viewModel: QuickSettingsContainerViewModel,
    modifier: Modifier = Modifier,
) {
    val allTiles = viewModel.tileGridViewModel.tileViewModels
    val bySpec = remember(allTiles) { allTiles.associateBy { it.spec.spec } }
    val data = LunarisWideSpecs.firstNotNullOfOrNull { bySpec[it] }
    val bluetooth = bySpec[LunarisBluetoothSpec]
    val gridTiles =
        remember(allTiles, data, bluetooth) { allTiles.filter { it != data && it != bluetooth } }
    var interactable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { Elements.QuickSettingsContent.currentAlpha() }
            .filterNotNull()
            .collect { interactable = it >= .5f }
    }
    var listening by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
        listening = true
        onStopOrDispose { listening = false }
    }
    TileListener(allTiles) { listening }

    val showMedia =
        viewModel.showMedia && viewModel.hasMediaCards && isAlwaysComposedContentVisible()
    BoxWithConstraints(
        modifier =
            modifier
                .element(Elements.QuickSettingsContent)
                .padding(horizontal = dimensionResource(id = R.dimen.qs_horizontal_margin))
                .sysuiResTag("quick_settings_panel")
    ) {
        val column = (maxWidth - LunarisGap * (LunarisColumns - 1)) / LunarisColumns
        val controlHeight = (column * 1.75f).coerceIn(140.dp, 200.dp)
        val wideHeight = (column * 0.8f).coerceIn(56.dp, 72.dp)
        val gridRows =
            minOf(LunarisRows, (gridTiles.size + LunarisColumns - 1) / LunarisColumns).coerceAtLeast(1)
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val motion = rememberLunarisMotion(LunarisControlRows + gridRows, widthPx)
        CompositionLocalProvider(LocalLunarisMotion provides motion) {
            Column(verticalArrangement = spacedBy(LunarisGap)) {
                // Media, brightness and ringer.
                Row(
                    Modifier.lunarisRow(motion, 0).fillMaxWidth().height(controlHeight),
                    spacedBy(LunarisGap),
                ) {
                    Box(Modifier.width(column * 2 + LunarisGap).fillMaxHeight()) {
                        if (showMedia) {
                            Element(key = Media.Elements.MediaCarousel, modifier = Modifier) {
                                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(LunarisCorner))) {
                                    PenguinMediaCard(
                                        viewModelFactory = viewModel.mediaViewModelFactory,
                                        behavior = QuickSettingsContainerViewModel.mediaUiBehavior,
                                        square = false,
                                        height = controlHeight,
                                    )
                                }
                            }
                        } else {
                            LunarisIdleMedia()
                        }
                    }
                    Element(key = Elements.BrightnessSlider, modifier = Modifier) {
                        Box(Modifier.thenIf(!interactable) { Modifier.gesturesDisabled() }) {
                            BrightnessLayout(
                                enable = interactable,
                                horizontal = false,
                                verticalWidth = column,
                                sliderHeight = controlHeight,
                            )
                        }
                    }
                    LunarisRingerColumn(Modifier.width(column).fillMaxHeight())
                }
                // Mobile data and Bluetooth.
                Row(
                    Modifier.lunarisRow(motion, 1).fillMaxWidth().height(wideHeight),
                    spacedBy(LunarisGap),
                ) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { data?.let { LunarisWideTile(it) } }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        bluetooth?.let { LunarisWideTile(it) }
                    }
                }
                Box(Modifier.element(Elements.QuickSettingsTiles)) {
                    GridAnchor()
                    LunarisCircleGrid(gridTiles, column, gridRows)
                }
                if (contentKey != Overlays.QuickSettingsShade) {
                    val editButtonViewModel =
                        rememberViewModel(traceName = "LunarisQuickSettings-editButton") {
                            viewModel.editModeButtonViewModelFactory.create()
                        }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        EditModeButton(viewModel = editButtonViewModel, isVisible = interactable)
                    }
                }
            }
        }
    }
}

@Composable
private fun lunarisSurface(): Color = glassSurface()

@Composable
private fun LunarisIdleMedia() {
    Column(
        modifier =
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(LunarisCorner))
                .background(lunarisSurface())
                .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.harmony_not_playing),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(R.drawable.ic_media_prev, R.drawable.ic_penguin_media_play, R.drawable.ic_media_next)
                .forEach { res ->
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(res),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp),
                    )
                }
        }
    }
}

private class LunarisRingerStage(
    val mode: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private val LunarisRingerStages =
    listOf(
        LunarisRingerStage(AudioManager.RINGER_MODE_NORMAL, Icons.Filled.Notifications),
        LunarisRingerStage(AudioManager.RINGER_MODE_VIBRATE, Icons.Filled.Vibration),
        LunarisRingerStage(AudioManager.RINGER_MODE_SILENT, Icons.Filled.NotificationsOff),
    )

/** A tall ringer control: the selected mode sits in an accent circle, the others are dots. */
@Composable
private fun LunarisRingerColumn(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    var mode by remember { mutableIntStateOf(audio.ringerModeInternal) }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    mode = audio.ringerModeInternal
                }
            }
        context.registerReceiver(
            receiver,
            IntentFilter(AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION),
            Context.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    val canVibrate =
        remember(context) { context.getSystemService(Vibrator::class.java)?.hasVibrator() == true }
    val stages =
        remember(canVibrate) {
            LunarisRingerStages.filter { canVibrate || it.mode != AudioManager.RINGER_MODE_VIBRATE }
        }
    val selected = stages.indexOfFirst { it.mode == mode }.coerceAtLeast(0)
    BoxWithConstraints(
        modifier = modifier.clip(RoundedCornerShape(percent = 50)).background(lunarisSurface()),
        contentAlignment = Alignment.TopCenter,
    ) {
        val inset = 6.dp
        val indicator = maxWidth - inset * 2
        val slot = (maxHeight - inset * 2 - indicator) / (stages.size - 1).coerceAtLeast(1)
        val indicatorY by
            animateDpAsState(
                inset + slot * selected,
                spring(dampingRatio = 0.75f, stiffness = 500f),
                label = "lunarisRinger",
            )
        Box(
            Modifier.offset(y = indicatorY)
                .size(indicator)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = stages[selected].icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(indicator * 0.45f),
            )
        }
        stages.forEachIndexed { index, stage ->
            Box(
                Modifier.offset(y = inset + slot * index)
                    .size(indicator)
                    .clip(CircleShape)
                    .clickable { audio.ringerModeInternal = stage.mode; mode = stage.mode },
                contentAlignment = Alignment.Center,
            ) {
                if (index != selected) {
                    Box(
                        Modifier.size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }
        }
    }
}

/** A wide tile: icon circle that toggles, label and status that open details. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LunarisWideTile(tile: TileViewModel) {
    val (uiState, icon) = rememberTileState(tile)
    val details = LocalQsTileDetails.current
    val active = uiState.visualState == Tile.STATE_ACTIVE
    val container = if (active) MaterialTheme.colorScheme.primary else lunarisSurface()
    val content =
        if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier =
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(percent = 50))
                .background(container)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { tile.detailsOrPrimary(uiState, details) },
                    onLongClick = { tile.detailsOrSettings(uiState, details) },
                )
                .padding(start = 12.dp, end = 14.dp),
        horizontalArrangement = spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).clickable { tile.primaryAction(uiState) },
            contentAlignment = Alignment.Center,
        ) {
            SmallTileContent(iconProvider = { icon }, color = content, size = { 22.dp })
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = uiState.label,
                color = content,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (uiState.secondaryLabel.isNotBlank()) {
                Text(
                    text = uiState.secondaryLabel,
                    color = content.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Round toggles, four to a row; more than one page pages sideways. */
@Composable
private fun LunarisCircleGrid(tiles: List<TileViewModel>, column: Dp, rows: Int) {
    val motion = LocalLunarisMotion.current
    val pages = remember(tiles) { tiles.chunked(LunarisColumns * LunarisRows) }
    if (pages.isEmpty()) return
    val pager = rememberPagerState { pages.size }
    val circle = (column * 0.78f).coerceIn(48.dp, 64.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pager,
            // A single page has nothing to scroll; leave sideways swipes to the panel switch.
            userScrollEnabled = pages.size > 1,
            modifier =
                Modifier.fillMaxWidth()
                    .lunarisPagerOverflow()
                    .height(column * rows + LunarisGap * (rows - 1)),
            verticalAlignment = Alignment.Top,
        ) { page ->
            Column(Modifier.lunarisPageOverflow(), verticalArrangement = spacedBy(LunarisGap)) {
                pages[page].chunked(LunarisColumns).forEachIndexed { rowIndex, row ->
                    Row(
                        Modifier.lunarisRow(motion, LunarisControlRows + rowIndex)
                            .fillMaxWidth()
                            .height(column),
                        horizontalArrangement = spacedBy(LunarisGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        row.forEach {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                LunarisCircle(it, circle)
                            }
                        }
                        repeat(LunarisColumns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (pages.size > 1) {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = spacedBy(6.dp)) {
                repeat(pages.size) { index ->
                    Box(
                        Modifier.size(6.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = if (index == pager.currentPage) 0.9f else 0.3f
                                )
                            )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LunarisCircle(tile: TileViewModel, size: Dp) {
    val (uiState, icon) = rememberTileState(tile)
    val details = LocalQsTileDetails.current
    val active = uiState.visualState == Tile.STATE_ACTIVE
    val container = if (active) MaterialTheme.colorScheme.primary else lunarisSurface()
    val content =
        if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        modifier =
            Modifier.size(size)
                .clip(CircleShape)
                .background(container)
                .combinedClickable(
                    onClick = { tile.primaryAction(uiState, details) },
                    onLongClick = { tile.detailsOrSettings(uiState, details) },
                    onClickLabel = uiState.label,
                ),
        contentAlignment = Alignment.Center,
    ) {
        SmallTileContent(iconProvider = { icon }, color = content, size = { size * 0.42f })
    }
}
