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

package com.android.systemui.qs.ui.composable

import android.content.res.Configuration
import com.android.systemui.penguin.LocalLunarisSwitchArc
import com.android.systemui.penguin.lunarisSwitchRow
import com.android.systemui.qs.composefragment.lunarisPageOverflow
import com.android.systemui.qs.composefragment.lunarisPagerOverflow
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ContextThemeWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.LifecycleStartEffect
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.OverlayKey
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.Scenes
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.animation.scene.ElementKey
import com.android.compose.gesture.gesturesDisabled
import com.android.compose.modifiers.padding as dynamicPadding
import com.android.compose.modifiers.thenIf
import com.android.compose.theme.PlatformTheme
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.qs.composefragment.BrightnessLayout
import com.android.systemui.qs.shared.style.LocalGlassBlurAlpha
import com.android.systemui.qs.shared.style.LocalGlassClipTop
import com.android.systemui.qs.shared.style.LocalGlassClipWindow
import com.android.systemui.qs.shared.style.liquidGlassEnabled
import com.android.systemui.qs.composefragment.ConnectivityFolder
import com.android.systemui.qs.composefragment.ConnectivityFolderExpansion
import com.android.systemui.qs.composefragment.ControlCentreNotPlaying
import com.android.systemui.qs.composefragment.OneUiExtraDimButton
import com.android.systemui.qs.composefragment.OneUiSoundModeButton
import com.android.systemui.qs.composefragment.OneUiTileControl
import com.android.systemui.qs.composefragment.OneUiTogglesCard
import com.android.systemui.qs.composefragment.OneUiVolumePanelButton
import com.android.systemui.qs.composefragment.PenguinMediaCard
import com.android.systemui.qs.composefragment.VolumeLayout
import com.android.systemui.qs.composefragment.connectivityFolderEnabled
import com.android.systemui.qs.composefragment.connectivityFolderSpecs
import com.android.systemui.qs.panels.ui.compose.FOLDER_SPEC
import com.android.systemui.qs.panels.ui.compose.MEDIA_SPEC
import com.android.systemui.qs.panels.ui.compose.PenguinGrid
import com.android.systemui.qs.panels.ui.compose.TileGrid
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.ui.QuickSettings.Elements
import com.android.systemui.qs.shared.ui.slider.SharedSliderKey
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.res.R
import androidx.compose.foundation.shape.CircleShape
import com.android.systemui.scene.ui.composable.LocalSceneContainerPreloadedResources
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterNotNull

object PenguinMediaExpansion {
    var expanded by mutableStateOf(false)
}

private object PenguinGridOrigin {
    var bounds by mutableStateOf<Rect?>(null)
}

internal val PageIconSize = 18.dp
private val PageIconSpacing = 36.dp
private val PageDotSize = 8.dp
private val PageIconEdgeOffset = 6.dp

internal val PenguinGridMargin = 24.dp

internal val PenguinGridGap = 16.dp

@Composable
internal fun penguinModuleHeight(rows: Int): Dp {
    val row = penguinCell()
    return row * rows + PenguinGridGap * (rows - 1).coerceAtLeast(0)
}

internal val LocalPenguinGridFlavor = compositionLocalOf { PenguinGrid.Flavor.ControlCentre }

internal val LocalPenguinCell = compositionLocalOf<Dp?> { null }

private val LocalPenguinExpandRequest = compositionLocalOf<(() -> Unit)?> { null }

internal val LocalPenguinQsArrival = compositionLocalOf<() -> Float> { { 1f } }

internal const val QQS_ROWS = 2

@Composable
fun ContentScope.PenguinQuickQuickSettings(
    viewModel: QuickSettingsContainerViewModel,
    onExpandRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PenguinGridTheme {
        val model = rememberPenguinGridModel(viewModel)
        val items =
            remember(model.pages) {
                model.pages.firstOrNull().orEmpty().filter { it.bottom <= QQS_ROWS }
            }
        var listening by remember { mutableStateOf(false) }
        LifecycleStartEffect(Unit) {
            listening = true
            onStopOrDispose { listening = false }
        }
        val mediaShown = viewModel.showMedia && viewModel.hasMediaCards
        CompositionLocalProvider(
            LocalPenguinGridLoose provides model.loose,
            LocalPenguinExpandRequest provides onExpandRequest,
        ) {
            // The glass is a window blur region, so it fades with QQS as the shade closes.
            val shadeGlass = LocalGlassBlurAlpha.current
            val outerGlass =
                remember(shadeGlass) {
                    {
                        shadeGlass() *
                            (Elements.QuickQuickSettingsAndMedia.currentAlpha() ?: 1f)
                    }
                }
            ControlGrid(items, modifier = modifier.fillMaxWidth()) { item ->
                val cardKey = penguinCardKey(item)
                CompositionLocalProvider(
                    LocalGlassBlurAlpha provides
                        if (isSharedTile(item)) {
                            rememberSharedCardGlass(shadeGlass, outerGlass, null, tile = true)
                        } else {
                            rememberCardGlass(outerGlass, cardKey)
                        }
                ) {
                GridItemContent(
                    viewModel = viewModel,
                    item = item,
                    mediaShown = mediaShown,
                    interactable = true,
                    listening = { listening },
                    modifier = if (cardKey != null) Modifier.element(cardKey) else Modifier,
                )
                }
            }
        }
    }
}

private val WideReservedHeight = 96.dp

@Composable
internal fun penguinCell(): Dp =
    LocalPenguinCell.current ?: dimensionResource(id = R.dimen.common_tile_default_tile_height)

private val MinWideCell = 40.dp

@Composable
private fun wideCell(): Dp {
    val tile = dimensionResource(id = R.dimen.common_tile_default_tile_height)
    val rows = PenguinGrid.WIDE_ROWS
    // Size the rows to the height the landscape column really has left under its header and
    // above the footer; the screen height alone leaves the last row under the footer on phones.
    val available = LocalQsWideFit.current?.availableBodyPx
    val space =
        if (available != null) with(LocalDensity.current) { available.toDp() }
        else LocalConfiguration.current.screenHeightDp.dp - WideReservedHeight
    return minOf(tile, (space - PenguinGridGap * (rows - 1)) / rows).coerceAtLeast(MinWideCell)
}

internal val LocalPenguinGridLoose = compositionLocalOf { emptyList<TileSpec>() }

internal class PenguinGridModel(
    val modules: Set<TileSpec>,
    val tiles: List<TileSpec>,
    val largeTiles: Set<TileSpec>,
    val saved: List<List<PenguinGrid.Item>>?,
    val pages: List<List<PenguinGrid.Item>>,
) {
    val loose: List<TileSpec> =
        pages.flatten().map { it.spec }.toSet().let { placed -> tiles.filterNot { it in placed } }
}

@Composable
internal fun rememberPenguinGridModel(viewModel: QuickSettingsContainerViewModel): PenguinGridModel {
    val flavor = LocalPenguinGridFlavor.current
    val oneUi = flavor == PenguinGrid.Flavor.OneUi
    val folderEnabled = !oneUi && connectivityFolderEnabled()
    val folderMemberSpecs = if (folderEnabled) connectivityFolderSpecs() else emptyList()
    val largeTiles = viewModel.tileGridViewModel.largeTiles
    val tileViewModels = viewModel.tileGridViewModel.tileViewModels
    val modules =
        remember(folderEnabled, flavor) {
            flavor.moduleSpecs.filter { folderEnabled || it != FOLDER_SPEC }.toSet()
        }
    val tiles =
        remember(tileViewModels, folderMemberSpecs) {
            tileViewModels.map { it.spec }.filterNot { it.spec in folderMemberSpecs }
        }
    val raw = secureStringSetting(flavor.setting)
    val roundTiles = !oneUi && liquidGlassEnabled()
    return remember(raw, modules, tiles, largeTiles, flavor, roundTiles) {
        val saved = PenguinGrid.parse(raw)
        val resolved =
            saved?.let {
                PenguinGrid.resolve(
                    it,
                    modules,
                    tiles,
                    largeTiles,
                    flavor = flavor,
                    legacy = PenguinGrid.isLegacy(raw),
                )
            }
                ?: PenguinGrid.defaults(modules, tiles, largeTiles, flavor)
        PenguinGridModel(
            modules = modules,
            tiles = tiles,
            largeTiles = largeTiles,
            saved = saved,
            pages =
                if (!roundTiles) resolved
                else
                    resolved.map { page ->
                        page.map { item ->
                            val grown = item.copy(h = 6)
                            if (
                                item.spec == FOLDER_SPEC && item.w == 4 && item.h == 4 &&
                                    page.none { it !== item && it.overlaps(grown) }
                            ) grown
                            else item
                        }
                    },
        )
    }
}

/** Rows that fit a scrolling host column, or null when the whole page fits. */
@Composable
private fun fittingRows(): Int? {
    val available =
        LocalQsWideFit.current?.availableBodyPx
            ?: return penguinPanelRows().takeIf { it < PenguinGrid.MAX_ROWS }
    val cell = with(LocalDensity.current) { penguinCell().toPx() }
    val gap = with(LocalDensity.current) { PenguinGridGap.toPx() }
    val rows = ((available + gap) / (cell + gap)).toInt()
    return rows.coerceAtLeast(QQS_ROWS).takeIf { it < PenguinGrid.MAX_ROWS }
}

/** Height the panel keeps for its header, brightness slider, footer and the system bars. */
private val PanelChromeHeight = 280.dp

/** Rows a full Control Centre page shows at the current display size. */
@Composable
internal fun penguinPanelRows(): Int {
    if (LocalPenguinGridFlavor.current != PenguinGrid.Flavor.ControlCentre) {
        return LocalPenguinGridFlavor.current.maxRows
    }
    val cell = penguinCell()
    val space = LocalConfiguration.current.screenHeightDp.dp - PanelChromeHeight
    val rows = ((space + PenguinGridGap) / (cell + PenguinGridGap)).toInt()
    return if (rows >= PenguinGrid.MAX_ROWS) PenguinGrid.MAX_ROWS else PenguinGrid.MAX_ROWS - 1
}

@Composable
internal fun wideControlCentre(): Boolean =
    LocalQsWide.current ||
        LocalPenguinGridFlavor.current == PenguinGrid.Flavor.ControlCentre &&
            LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            !largeScreenControlCentre()

/** Large screens show the panel as a four-column card in the corner. */
@Composable
internal fun largeScreenControlCentre(): Boolean =
    LocalConfiguration.current.smallestScreenWidthDp >= 600

/** The shade floats beside the notifications instead of filling the screen. */
@Composable
internal fun floatingShade(): Boolean =
    !LocalSceneContainerPreloadedResources.current.isFullWidthShade

/** Width of the compact large-screen panel: four tile columns and the grid margins. */
@Composable
internal fun compactPanelWidth(): Dp {
    val cell = dimensionResource(id = R.dimen.common_tile_default_tile_height)
    val columns = PenguinGrid.COLUMNS
    return cell * columns + PenguinGridGap * (columns - 1) + PenguinGridMargin * 2
}

@Composable
internal fun wideGridWidth(): Dp {
    val cell = wideCell()
    val columns = PenguinGrid.COLUMNS * 2
    return cell * columns + PenguinGridGap * (columns - 1) + PenguinGridMargin * 2
}

@Composable
internal fun penguinPageHeight(pages: List<List<PenguinGrid.Item>>, extraRows: Int = 0): Dp =
    penguinModuleHeight(max((pages.maxOfOrNull { PenguinGrid.rows(it) } ?: 0) + extraRows, 4))

@Composable
fun ContentScope.PenguinGridQuickSettings(
    viewModel: QuickSettingsContainerViewModel,
    modifier: Modifier = Modifier,
) {
    PenguinGridTheme { PenguinGridQuickSettingsContent(viewModel, modifier) }
}

@Composable
fun ContentScope.OneUiGridQuickSettings(
    viewModel: QuickSettingsContainerViewModel,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalPenguinGridFlavor provides PenguinGrid.Flavor.OneUi) {
        PenguinGridTheme { PenguinGridQuickSettingsContent(viewModel, modifier) }
    }
}

@Composable
private fun ContentScope.PenguinGridQuickSettingsContent(
    viewModel: QuickSettingsContainerViewModel,
    modifier: Modifier,
) {
    val model = rememberPenguinGridModel(viewModel)
    val wide = wideControlCentre() && contentKey is OverlayKey
    val cell = if (wide) wideCell() else null
    CompositionLocalProvider(
        LocalPenguinGridLoose provides model.loose,
        LocalPenguinCell provides cell,
    ) {
        PenguinGridPages(viewModel, model, wide, modifier)
    }
}

@Composable
private fun ContentScope.PenguinGridPages(
    viewModel: QuickSettingsContainerViewModel,
    model: PenguinGridModel,
    wide: Boolean,
    modifier: Modifier,
) {
    val combined = contentKey != Overlays.QuickSettingsShade
    val fitRows = if (wide) null else fittingRows()
    val pages = remember(model.pages, wide, combined, fitRows) {
        val shown =
            if (combined) model.pages.filterIndexed { i, page -> i == 0 || !isModulePage(page) }
            else model.pages
        when {
            wide -> PenguinGrid.foldWidePages(shown)
            fitRows != null -> PenguinGrid.paginate(shown, fitRows)
            else -> shown
        }.let { if (wide) it else fillModulePages(it) }
    }
    val columns = if (wide) PenguinGrid.COLUMNS * 2 else PenguinGrid.COLUMNS

    val panelVisible = isAlwaysComposedContentVisible()
    val own = qsHostTransition()
    val host = LocalQsHostTransition.current ?: own
    // An open folder or sheet leaves with the panel (a home swipe, a collapse) and closes once
    // the panel is gone; closing it as the panel starts to leave cross-faded the grid back in
    // over the app.
    LaunchedEffect(panelVisible) { if (!panelVisible) closeExpansions() }

    var listening by remember { mutableStateOf(false) }
    LifecycleStartEffect(Unit) {
        listening = true
        onStopOrDispose {
            listening = false
            closeExpansions()
        }
    }
    var interactable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { Elements.QuickSettingsContent.currentAlpha() }
            .filterNotNull()
            .collect { interactable = it >= .5f }
    }

    val pageHeight = penguinPageHeight(pages)
    val mediaShown = viewModel.showMedia && viewModel.hasMediaCards
    val pagerState = rememberPagerState(pageCount = { pages.size })
    // Keep the page while the panel leaves, so a close that is pulled back returns to it; the
    // panel reopens on the first page.
    val hostNow by rememberUpdatedState(host)
    LaunchedEffect(panelVisible) { if (!panelVisible) pagerState.scrollToPage(0) }
    // A close that is pulled back, or a drag the shade takes over, can leave the pager between
    // pages; the page above then sits under the pager's top edge and its first row is cut off.
    LaunchedEffect(pagerState) {
        snapshotFlow {
                !pagerState.isScrollInProgress && !hostNow.leaving &&
                    abs(pagerState.currentPageOffsetFraction) > 0.001f
            }
            .collect { between -> if (between) pagerState.animateScrollToPage(pagerState.currentPage) }
    }

    val expanded =
        ConnectivityFolderExpansion.expanded ||
            PenguinMediaExpansion.expanded ||
            PenguinSliderExpansion.sheet != PenguinSliderSheet.None ||
            PenguinTilePanelExpansion.spec != null
    val progress = remember { Animatable(0f) }
    LaunchedEffect(expanded) {
        // No overshoot, and a fine threshold: the default 0.01 ends the spring early and the
        // scaled sheet then jumps its last few pixels into place.
        progress.animateTo(
            if (expanded) 1f else 0f,
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
                visibilityThreshold = 0.0005f,
            ),
        )
    }
    val sheetShowing = expanded || progress.value > 0.01f
    // Back closes the open sheet, folder or media card, not the whole panel.
    BackHandler(enabled = expanded) { closeExpansions() }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(500)
        settled = true
    }
    val horizontalMargin = PenguinGridMargin

    val wideFit = LocalQsWideFit.current
    Box(
        modifier =
            modifier
                .element(Elements.QuickSettingsContent)
                .then(
                    if (wide) Modifier.fillMaxWidth().wrapContentWidth().width(wideGridWidth())
                    else Modifier.fillMaxWidth()
                )
                .thenIf(wideFit != null) { Modifier.onSizeChanged { wideFit?.bodyPx = it.height } }
                .sysuiResTag("quick_settings_panel")
    ) {
        // The grid's height follows a sheet, folder or media card opening over it without
        // clipping to the animated height, which cut the opening sheet flat at its bottom edge.
        Box(
            Modifier.fillMaxWidth()
                .lunarisPagerOverflow()
                .dynamicPadding(top = { -GridTopOverflow.roundToPx() })
                .then(if (settled) Modifier.animateHeightUnclipped() else Modifier)
                .lunarisPageOverflow()
                .padding(top = GridTopOverflow)
        ) {
        val panelBlurAlpha = LocalGlassBlurAlpha.current
        val gridBlurAlpha =
            remember(panelBlurAlpha) { { panelBlurAlpha() * (1f - progress.value) } }
        // A card shared with the shade is drawn once, at its moving place; its glass must not
        // wait for the grid to fade in, or it loses its blur halfway through the switch.
        val unfadedGlass = LocalPanelGlassUnfaded.current
        val sharedCardGlass =
            remember(unfadedGlass, gridBlurAlpha) {
                unfadedGlass?.let { { it() * (1f - progress.value) } } ?: gridBlurAlpha
            }
        val arrival = LocalPenguinQsArrival.current
        val arrivingGlass =
            remember(gridBlurAlpha, arrival) {
                {
                    val shown = Elements.QuickSettingsContent.currentAlpha() ?: 1f
                    gridBlurAlpha() * minOf(arrival().coerceIn(0f, 1f), shown)
                }
            }
        // The tiles' glass stops where the pager really clips, not at the layouts around it.
        val pagerWindow = remember { mutableStateOf<Rect?>(null) }
        val pagerClip = remember { { pagerWindow.value } }
        CompositionLocalProvider(
            LocalGlassBlurAlpha provides gridBlurAlpha,
            LocalGlassClipTop provides false,
            LocalGlassClipWindow provides pagerClip,
        ) {
        VerticalPager(
            state = pagerState,
            userScrollEnabled = !sheetShowing,
            pageSpacing = PenguinPageSpacing,
            modifier =
                Modifier.fillMaxWidth()
                    .height(pageHeight)
                    .dynamicPadding(top = { -GridTopOverflow.roundToPx() })
                    .onGloballyPositioned {
                        pagerWindow.value =
                            Rect(it.positionInWindow(), it.size.toSize())
                    }
                    .padding(horizontal = horizontalMargin)
                    .lunarisPagerOverflow()
                    .graphicsLayer {
                        val f = progress.value
                        alpha = 1f - f
                        scaleX = 1f - 0.06f * f
                        scaleY = scaleX
                    }
                    .thenIf(!interactable || sheetShowing) { Modifier.gesturesDisabled() },
        ) { page ->
            val pageFade = remember(pagerState, page) { { penguinPageFade(pagerState, page) } }
            ControlGrid(
                pages[page],
                columns = columns,
                modifier =
                    Modifier.padding(top = GridTopOverflow)
                        .lunarisPageOverflow()
                        .graphicsLayer {
                            val offset = pagerOffset(pagerState, page)
                            alpha = pageFade()
                            if (offset > 0f) {
                                scaleX = 1f - PageLeaveScale * offset.coerceAtMost(1f)
                                scaleY = scaleX
                            }
                        }
                        .pointerInput(Unit) {
                        detectTapGestures(
                            onLongPress = {
                                closeExpansions()
                                viewModel.editModeViewModel.startEditing()
                            }
                        )
                    },
                minHeight = pageHeight,
            ) { item ->
                val inQqs = page == 0 && item.bottom <= QQS_ROWS
                val cardKey = if (page == 0) penguinCardKey(item) else null
                val baseGlass = if (combined && !inQqs) arrivingGlass else gridBlurAlpha
                val itemPlaced = remember { arrayOfNulls<LayoutCoordinates>(1) }
                val edgeFade =
                    remember(pagerState, pagerWindow) {
                        { pagerEdgeFade(pagerState, itemPlaced[0], pagerWindow.value) }
                    }
                val pageGlass =
                    remember(baseGlass, pageFade, edgeFade) {
                        { baseGlass() * pageFade() * edgeFade() }
                    }
                CompositionLocalProvider(
                    LocalGlassBlurAlpha provides
                        rememberSharedCardGlass(
                            sharedCardGlass,
                            pageGlass,
                            cardKey,
                            tile = inQqs && isSharedTile(item),
                        )
                ) {
                GridItemContent(
                    viewModel = viewModel,
                    item = item,
                    mediaShown = mediaShown,
                    interactable = interactable,
                    listening = { listening },
                    modifier =
                        (if (cardKey != null) Modifier.element(cardKey) else Modifier)
                            .onGloballyPositioned { itemPlaced[0] = it }
                            .graphicsLayer {
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                alpha = edgeFade()
                            },
                )
                }
            }
        }
        }


        if (sheetShowing) {
            Box(
                Modifier.matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        closeExpansions()
                    }
            )
            ExpandedSheet(
                viewModel = viewModel,
                mediaShown = mediaShown,
                progress = { progress.value },
                horizontalMargin = horizontalMargin,
            )
        }
        }

        if (pages.size > 1 && !combined) {
            PageIcons(
                pages = pages,
                current = pagerState.currentPage,
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .offset(x = PageIconEdgeOffset)
                        .padding(top = pageHeight / 2)
                        .graphicsLayer { alpha = 1f - progress.value },
            )
        }
    }
}

@Composable
private fun ExpandedSheet(
    viewModel: QuickSettingsContainerViewModel,
    mediaShown: Boolean,
    progress: () -> Float,
    horizontalMargin: Dp,
) {
    var sheetBounds by remember { mutableStateOf<Rect?>(null) }
    var showingMedia by remember { mutableStateOf(PenguinMediaExpansion.expanded) }
    // The sheet keeps its content while it shrinks away after closing.
    var sliderSheet by remember { mutableStateOf(PenguinSliderExpansion.sheet) }
    var tilePanel by remember { mutableStateOf(PenguinTilePanelExpansion.spec) }
    if (PenguinMediaExpansion.expanded) {
        showingMedia = true
        sliderSheet = PenguinSliderSheet.None
        tilePanel = null
    } else if (ConnectivityFolderExpansion.expanded) {
        showingMedia = false
        sliderSheet = PenguinSliderSheet.None
        tilePanel = null
    } else if (PenguinSliderExpansion.sheet != PenguinSliderSheet.None) {
        showingMedia = false
        sliderSheet = PenguinSliderExpansion.sheet
        tilePanel = null
    } else if (PenguinTilePanelExpansion.spec != null) {
        showingMedia = false
        sliderSheet = PenguinSliderSheet.None
        tilePanel = PenguinTilePanelExpansion.spec
    }

    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth()
                .padding(horizontal = horizontalMargin)
                .onGloballyPositioned { sheetBounds = it.boundsInRoot() }
                .graphicsLayer {
                    val f = progress()
                    val from = PenguinGridOrigin.bounds
                    val to = sheetBounds
                    alpha = (f * 1.6f).coerceIn(0f, 1f)
                    if (from != null && to != null && to.width > 0f && to.height > 0f) {
                        transformOrigin =
                            TransformOrigin(
                                ((from.center.x - to.left) / to.width).coerceIn(0f, 1f),
                                ((from.center.y - to.top) / to.height).coerceIn(0f, 1f),
                            )
                        val start = (from.width / to.width).coerceIn(0.2f, 1f)
                        scaleX = start + (1f - start) * f
                        scaleY = scaleX
                    } else {
                        scaleX = 0.9f + 0.1f * f
                        scaleY = scaleX
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {},
            contentAlignment = Alignment.TopCenter,
        ) {
          val panelBlurAlpha = LocalGlassBlurAlpha.current
          val sheetBlurAlpha =
              remember(panelBlurAlpha) {
                  { panelBlurAlpha() * (progress() * 1.6f).coerceIn(0f, 1f) }
              }
          CompositionLocalProvider(LocalGlassBlurAlpha provides sheetBlurAlpha) {
            val panelSpec = tilePanel
            if (panelSpec != null) {
                PenguinTilePanelContent(panelSpec)
            } else if (sliderSheet != PenguinSliderSheet.None) {
                PenguinSliderSheetContent(sliderSheet)
            } else if (showingMedia) {
                if (mediaShown) {
                    PenguinMediaCard(
                        viewModelFactory = viewModel.mediaViewModelFactory,
                        behavior = QuickSettingsContainerViewModel.mediaUiBehavior,
                        expanded = true,
                    )
                }
            } else {
                ConnectivityFolder(
                    tiles = viewModel.tileGridViewModel.tileViewModels,
                    expanded = true,
                    showHeader = false,
                    carded = false,
                )
            }
          }
        }
    }
}

@Composable
internal fun PenguinGridTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val darkContext =
        remember(context, configuration) {
            val night =
                Configuration(configuration).apply {
                    uiMode =
                        (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                            Configuration.UI_MODE_NIGHT_YES
                }
            ContextThemeWrapper(context.createConfigurationContext(night), R.style.Theme_SystemUI)
        }
    CompositionLocalProvider(LocalContext provides darkContext) {
        PlatformTheme(isDarkTheme = true, content = content)
    }
}

/** The element a grid card shares with the other shade content, if any. */
private fun penguinCardKey(item: PenguinGrid.Item): ElementKey? =
    when (item.spec) {
        FOLDER_SPEC -> Elements.ConnectivityFolder
        MEDIA_SPEC -> PenguinMediaElement
        PenguinGrid.BRIGHTNESS_SPEC -> SharedSliderKey.Brightness
        PenguinGrid.VOLUME_SPEC -> SharedSliderKey.Volume
        else -> null
    }

/** Fades the card's glass with it, or the glass stays as an empty outline. */
@Composable
private fun ContentScope.rememberCardGlass(base: () -> Float, key: ElementKey?): () -> Float =
    remember(base, key) {
        if (key == null) base else { { base() * (key.currentAlpha() ?: 1f) } }
    }

/** The panel's glass alpha before it is faded with the grid content, if a panel provides it. */
internal val LocalPanelGlassUnfaded = compositionLocalOf<(() -> Float)?> { null }

/** A plain tile, which TileGrid shares between the shade and QS like the cards. */
@Composable
private fun isSharedTile(item: PenguinGrid.Item): Boolean =
    !PenguinGrid.isModule(item.spec) &&
        LocalPenguinGridFlavor.current != PenguinGrid.Flavor.OneUi

/**
 * Like [rememberCardGlass], but while the shade and QS share this card or [tile] (one copy drawn
 * at its moving place) its glass follows [shared] instead of the grid's fade.
 */
@Composable
private fun ContentScope.rememberSharedCardGlass(
    shared: () -> Float,
    base: () -> Float,
    key: ElementKey?,
    tile: Boolean = false,
): () -> Float {
    val state = layoutState
    return remember(shared, base, key, state, tile) {
        if (key == null && !tile) base
        else {
            {
                val t = state.transitionState as? TransitionState.Transition
                val sharing =
                    t != null &&
                        (key == null || key !in PenguinCrossFadeCards) &&
                        !penguinExpansionOpen() &&
                        ((t.fromContent == Scenes.Shade && t.toContent == Scenes.QuickSettings) ||
                            (t.fromContent == Scenes.QuickSettings && t.toContent == Scenes.Shade))
                (if (sharing) shared() else base()) * (key?.let { it.currentAlpha() } ?: 1f)
            }
        }
    }
}

/** Whether the connectivity folder, the media player or a slider sheet is open over the grid. */
internal fun penguinExpansionOpen(): Boolean =
    ConnectivityFolderExpansion.expanded ||
        PenguinMediaExpansion.expanded ||
        PenguinSliderExpansion.sheet != PenguinSliderSheet.None ||
        PenguinTilePanelExpansion.spec != null

internal fun closeExpansions() {
    ConnectivityFolderExpansion.expanded = false
    PenguinMediaExpansion.expanded = false
    PenguinSliderExpansion.sheet = PenguinSliderSheet.None
    PenguinTilePanelExpansion.spec = null
}

@Composable
internal fun ContentScope.GridItemContent(
    viewModel: QuickSettingsContainerViewModel,
    item: PenguinGrid.Item,
    mediaShown: Boolean,
    interactable: Boolean,
    listening: () -> Boolean,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
    height: Dp = penguinModuleHeight(item.h),
) {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val open = { PenguinGridOrigin.bounds = bounds }
    val expandRequest = LocalPenguinExpandRequest.current
    // Like iOS, a long press opens the brightness or volume module large with its options.
    val openSheet = { sheet: PenguinSliderSheet ->
        open()
        PenguinSliderExpansion.sheet = sheet
        expandRequest?.invoke()
        Unit
    }
    val oneUi = LocalPenguinGridFlavor.current == PenguinGrid.Flavor.OneUi
    val loose = LocalPenguinGridLoose.current
    Box(
        modifier
            .lunarisSwitchRow(LocalLunarisSwitchArc.current)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
    ) {
        when (item.spec) {
            PenguinGrid.ONEUI_TOGGLES_SPEC -> {
                val tiles = viewModel.tileGridViewModel.tileViewModels
                val shown =
                    remember(tiles, loose) {
                        val bySpec = tiles.associateBy { it.spec }
                        loose.mapNotNull { bySpec[it] }
                    }
                OneUiTogglesCard(
                    tiles = shown,
                    modifier = Modifier.height(height),
                    rows = item.h,
                    toggleSize = OneUiGridToggleSize,
                    interactive = !preview && interactable,
                    onEdit = if (preview) ({ OneUiToggleEditing.active = true }) else null,
                )
            }
            PenguinGrid.ONEUI_SOUND_SPEC ->
                Box(Modifier.height(height).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    OneUiSoundModeButton(height)
                }
            FOLDER_SPEC ->
                if (item.h >= 4) {
                    ConnectivityFolder(
                        tiles = viewModel.tileGridViewModel.tileViewModels,
                        interactive = !preview,
                        expanded = true,
                        showHeader = false,
                        modifier = Modifier.height(height),
                    )
                } else {
                    ConnectivityFolder(
                        tiles = viewModel.tileGridViewModel.tileViewModels,
                        interactive = !preview,
                        compactHeight = height,
                        onExpandedChange = {
                            open()
                            ConnectivityFolderExpansion.expanded = it
                            if (it) expandRequest?.invoke()
                        },
                    )
                }
            MEDIA_SPEC ->
                if (mediaShown) {
                    PenguinMediaCard(
                        viewModelFactory = viewModel.mediaViewModelFactory,
                        behavior = QuickSettingsContainerViewModel.mediaUiBehavior,
                        interactive = !preview,
                        square = item.w < 4,
                        large = item.h >= 4,
                        tall = item.h >= 6,
                        height = height,
                        controlCentre = true,
                        // A media page of its own is already the full player: a tap opens the
                        // app instead of growing it.
                        onExpand =
                            if (item.h >= 4) null
                            else {
                                {
                                    open()
                                    PenguinMediaExpansion.expanded = true
                                    expandRequest?.invoke()
                                }
                            },
                    )
                } else {
                    NotPlaying(
                        height,
                        large = item.h >= 4,
                        tall = item.h >= 6,
                        interactive = !preview,
                    )
                }
            PenguinGrid.BRIGHTNESS_SPEC ->
                OneUiSliderWithButton(
                    item = item,
                    height = height,
                    enabled = oneUi,
                    button = { OneUiExtraDimButton(it) },
                ) { sliderHeight ->
                    BrightnessLayout(
                        enable = interactable && !preview,
                        horizontal = item.w > item.h,
                        verticalWidth = null,
                        sliderHeight = sliderHeight,
                        capsule = true,
                        onLongPress =
                            if (preview) null else ({ openSheet(PenguinSliderSheet.Brightness) }),
                    )
                }
            PenguinGrid.VOLUME_SPEC ->
                OneUiSliderWithButton(
                    item = item,
                    height = height,
                    enabled = oneUi,
                    button = { OneUiVolumePanelButton(it) },
                ) { sliderHeight ->
                    VolumeLayout(
                        enable = interactable && !preview,
                        horizontal = item.w > item.h,
                        verticalWidth = null,
                        sliderHeight = sliderHeight,
                        capsule = true,
                        onLongPress =
                            if (preview) null else ({ openSheet(PenguinSliderSheet.Volume) }),
                    )
                }
            else ->
                if (oneUi) {
                    viewModel.tileGridViewModel.tileViewModels
                        .firstOrNull { it.spec == item.spec }
                        ?.let { tile ->
                            OneUiTileControl(
                                tile = tile,
                                wide = item.w > 1,
                                modifier = Modifier.height(height),
                                interactive = !preview,
                            )
                        }
                } else {
                    val tile: @Composable () -> Unit = {
                        TileGrid(
                            viewModel = viewModel.tileGridViewModel,
                            includeSpecs = listOf(item.spec),
                            columnsOverride = item.w,
                            listening = listening,
                        )
                    }
                    // An app tile with a panel opens it on a long press, like the sliders.
                    if (!preview && rememberTilePanel(item.spec.spec) != null) {
                        TilePanelLongPress(
                            onLongPress = {
                                open()
                                PenguinTilePanelExpansion.spec = item.spec.spec
                                expandRequest?.invoke()
                            },
                            content = tile,
                        )
                    } else {
                        tile()
                    }
                }
        }
    }
}

private val OneUiGridToggleSize = 52.dp

@Composable
private fun OneUiSliderWithButton(
    item: PenguinGrid.Item,
    height: Dp,
    enabled: Boolean,
    button: @Composable (Dp) -> Unit,
    slider: @Composable (Dp) -> Unit,
) {
    val row = penguinModuleHeight(1)
    when {
        enabled && item.w == 1 && item.h >= 3 ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                slider((height - row - PenguinGridGap).coerceAtLeast(row))
                Spacer(Modifier.height(PenguinGridGap))
                button(row)
            }
        else -> slider(height)
    }
}

object OneUiToggleEditing {
    var active by mutableStateOf(false)
}

@Composable
private fun NotPlaying(height: Dp, large: Boolean, tall: Boolean, interactive: Boolean) {
    ControlCentreNotPlaying(height, large = large, tall = tall, interactive = interactive)
}

@Composable
internal fun ControlGrid(
    items: List<PenguinGrid.Item>,
    modifier: Modifier = Modifier,
    columns: Int = PenguinGrid.COLUMNS,
    minHeight: Dp = 0.dp,
    content: @Composable (PenguinGrid.Item) -> Unit,
) {
    val rowHeight = penguinCell()
    val gap = PenguinGridGap
    // A grid narrower than its columns shrinks its cells.
    var shrunkCellPx by remember { mutableIntStateOf(0) }
    val cell =
        if (shrunkCellPx > 0) with(LocalDensity.current) { shrunkCellPx.toDp() } else rowHeight
    Layout(
        modifier = modifier,
        content = {
            CompositionLocalProvider(
                LocalPenguinCell provides cell,
                CommonTileDefaults.LocalTileHeight provides cell,
            ) {
                items.forEach { item -> key(item.spec) { Box { content(item) } } }
            }
        },
    ) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val cellPx =
            min(rowHeight.roundToPx(), (constraints.maxWidth - gapPx * (columns - 1)) / columns)
        if (!isLookingAhead) {
            shrunkCellPx = if (cellPx < rowHeight.roundToPx()) cellPx.coerceAtLeast(1) else 0
        }
        val gapXPx =
            if (columns > 1) (constraints.maxWidth - cellPx * columns) / (columns - 1) else 0
        val placeables =
            measurables.mapIndexed { index, measurable ->
                val item = items[index]
                measurable.measure(
                    Constraints.fixed(
                        width = cellPx * item.w + gapXPx * (item.w - 1),
                        height = cellPx * item.h + gapPx * (item.h - 1),
                    )
                )
            }
        val rows = PenguinGrid.rows(items)
        val height = (cellPx * rows + gapPx * (rows - 1)).coerceAtLeast(0)
        layout(constraints.maxWidth, max(height, minHeight.roundToPx())) {
            placeables.forEachIndexed { index, placeable ->
                val item = items[index]
                placeable.place(item.x * (cellPx + gapXPx), item.y * (cellPx + gapPx))
            }
        }
    }
}

internal val PenguinPageSpacing = PenguinGridGap * 2

// The grid and its pager clip this far above the first row, so a row pulled up a little while
// QS opens or a page starts to turn is not cut flat at the grid's top edge.
private val GridTopOverflow = 16.dp

private const val PageLeaveScale = 0.06f

/**
 * While a page turns, a tile crossing the pager's top or bottom edge fades out as the edge cuts
 * into it, instead of showing a flat cut at an invisible border. At rest every tile is solid.
 */
private fun pagerEdgeFade(
    state: PagerState,
    item: LayoutCoordinates?,
    window: Rect?,
): Float {
    if (state.currentPageOffsetFraction == 0f && !state.isScrollInProgress) return 1f
    if (item == null || !item.isAttached || window == null) return 1f
    val top = item.positionInWindow().y
    val height = item.size.height.toFloat()
    if (height <= 0f) return 1f
    // Positive once the pager edge cuts into the item, negative while it is still inside.
    val overlap = maxOf(window.top - top, top + height - window.bottom)
    // A tall slider is cut as soon as a square tile, so it fades by its width, not its height.
    val side = minOf(height, item.size.width.toFloat())
    val lead = side * EdgeFadeLead
    if (overlap <= -lead) return 1f
    // Fade out before the edge reaches the item, so the flat cut is never seen at full alpha.
    val faded = ((side * EdgeFadeEnd - overlap) / (side * EdgeFadeEnd + lead)).coerceIn(0f, 1f)
    // Ease in with the swipe so items resting near the edge do not jump when it starts.
    val swipe = (abs(state.currentPageOffsetFraction) * 5f).coerceIn(0f, 1f)
    return 1f - (1f - faded) * swipe
}

/** How far inside the pager edge, as a share of a tile's shorter side, the fade starts. */
private const val EdgeFadeLead = 0.5f

/** How much of a tile's shorter side the pager edge cuts off once it is fully faded. */
private const val EdgeFadeEnd = 0.2f

/** Animates the height like animateContentSize, but leaves the content unclipped. */
@Composable
private fun Modifier.animateHeightUnclipped(): Modifier {
    val height = remember { arrayOfNulls<Animatable<Int, AnimationVector1D>>(1) }
    val scope = rememberCoroutineScope()
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val target = placeable.height
        val anim = height[0] ?: Animatable(target, Int.VectorConverter).also { height[0] = it }
        if (anim.targetValue != target) {
            scope.launch {
                anim.animateTo(
                    target,
                    spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 1),
                )
            }
        }
        val shown = constraints.constrainHeight(anim.value)
        layout(placeable.width, shown) { placeable.place(0, 0) }
    }
}

/** How far [page] sits above the pager's rest position, in pages; negative below it. */
private fun pagerOffset(state: PagerState, page: Int): Float =
    state.currentPage - page + state.currentPageOffsetFraction

// As on iOS, the page scrolling off the top fades out well before it is gone, so its last row
// and the next page's first row do not read as one list; the page coming up stays solid.
private fun penguinPageFade(state: PagerState, page: Int): Float {
    val offset = pagerOffset(state, page)
    return if (offset <= 0f) 1f else (1f - offset * 1.6f).coerceIn(0f, 1f)
}

// As on iOS, the media player or the folder on a page of its own fills the page instead of
// leaving the rows under it empty.
private fun fillModulePages(pages: List<List<PenguinGrid.Item>>): List<List<PenguinGrid.Item>> {
    val rows = max(pages.maxOfOrNull { PenguinGrid.rows(it) } ?: 0, 4)
    return pages.map { fillModulePage(it, rows) }
}

internal fun fillModulePage(page: List<PenguinGrid.Item>, rows: Int): List<PenguinGrid.Item> {
    val only = page.singleOrNull()
    return if (only != null && isModulePage(page) && only.y == 0 && only.w == PenguinGrid.COLUMNS) {
        listOf(only.copy(h = rows))
    } else {
        page
    }
}

internal fun isModulePage(page: List<PenguinGrid.Item>): Boolean =
    page.singleOrNull()?.spec.let { it == MEDIA_SPEC || it == FOLDER_SPEC }

internal val PenguinMediaElement = ElementKey("PenguinGridMedia")

/** Cards the shade and QS each draw, cross-fading between them instead of sharing one copy. */
internal val PenguinCrossFadeCards = setOf(Elements.ConnectivityFolder, PenguinMediaElement)

internal fun pageIcon(page: List<PenguinGrid.Item>, first: Boolean): ImageVector? {
    val only = page.singleOrNull()
    return when (only?.spec) {
        MEDIA_SPEC -> Icons.Rounded.MusicNote
        FOLDER_SPEC -> Icons.Rounded.SettingsInputAntenna
        else -> if (first) Icons.Rounded.Favorite else null
    }
}

@Composable
internal fun PageIcons(
    pages: List<List<PenguinGrid.Item>>,
    current: Int,
    modifier: Modifier = Modifier,
) {
    val spacing = PageIconSpacing
    Column(
        modifier = modifier.offset(y = -((PageIconSize + spacing) * pages.size - spacing) / 2),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        pages.forEachIndexed { index, page ->
            val tint =
                MaterialTheme.colorScheme.onSurface.copy(alpha = if (index == current) 0.9f else 0.3f)
            val icon = pageIcon(page, first = index == 0)
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(PageIconSize),
                )
            } else {
                Box(Modifier.size(PageIconSize), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(PageDotSize).background(tint, CircleShape))
                }
            }
        }
    }
}

@Composable
internal fun secureStringSetting(key: String): String? {
    val resolver = LocalContext.current.contentResolver
    var value by remember(key) { mutableStateOf(Settings.Secure.getString(resolver, key)) }
    DisposableEffect(resolver, key) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    value = Settings.Secure.getString(resolver, key)
                }
            }
        resolver.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return value
}

