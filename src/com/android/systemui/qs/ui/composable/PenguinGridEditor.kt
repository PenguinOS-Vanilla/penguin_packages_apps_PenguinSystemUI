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

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.scene.ContentScope
import com.android.compose.gesture.gesturesDisabled
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.qs.panels.ui.compose.FOLDER_SPEC
import com.android.systemui.qs.panels.ui.compose.MEDIA_SPEC
import com.android.systemui.qs.panels.ui.compose.PenguinGrid
import com.android.systemui.qs.panels.ui.compose.PenguinGrid.Item
import com.android.systemui.qs.panels.ui.compose.infinitegrid.SmallTileContent
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.res.R
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private val BadgeSize = 24.dp

private val BadgeZone = 26.dp

private val EdgeZone = 36.dp
private const val EdgeDwellMillis = 550L

/** How long the pointer rests over a cell before the other tiles make room there. */
private const val SettleMillis = 300L

private const val AddedNoticeMillis = 1800L

private const val AutoScrollPx = 14f

private val OneUiCardCorner = 36.dp

private val AddButtonSpace = 60.dp

/** The editor's header row and the space under it, above the grid. */
private val WideEditorChrome = 64.dp

private val WideEditorReserved = 96.dp

private val MinWideEditCell = 40.dp

private class Drag(val item: Item, val fromPage: Int, val grab: Offset) {
    var pointer by mutableStateOf(Offset.Zero)
    /** Page, column and row the tile drops into: set once the pointer has rested over a cell. */
    var settled by mutableStateOf<Triple<Int, Int, Int>?>(null)
}

@Composable
fun ContentScope.PenguinGridEditor(viewModel: QuickSettingsContainerViewModel, modifier: Modifier = Modifier) {
    PenguinGridEditorHost(viewModel, modifier)
}

@Composable
fun ContentScope.OneUiGridEditor(viewModel: QuickSettingsContainerViewModel, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalPenguinGridFlavor provides PenguinGrid.Flavor.OneUi) {
        PenguinGridEditorHost(viewModel, modifier)
    }
}

@Composable
private fun ContentScope.PenguinGridEditorHost(
    viewModel: QuickSettingsContainerViewModel,
    modifier: Modifier,
) {
    val editViewModel = viewModel.editModeViewModel
    val gridLayout by editViewModel.gridLayout.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { closeExpansions() }
    BackHandler { editViewModel.stopEditing() }
    DisposableEffect(Unit) {
        onDispose { if (!OneUiToggleEditing.active) editViewModel.stopEditing() }
    }
    gridLayout.TileSizing { _, resize ->
        PenguinGridTheme {
            BoxWithConstraints(modifier) {
                val height = if (constraints.hasBoundedHeight) maxHeight else null
                PenguinGridEditorContent(viewModel, resize, Modifier.fillMaxWidth(), height)
            }
        }
    }
}

@Composable
private fun ContentScope.PenguinGridEditorContent(
    viewModel: QuickSettingsContainerViewModel,
    resizeTile: (TileSpec, Boolean) -> Unit,
    modifier: Modifier,
    maxHeight: Dp?,
) {
    val editViewModel = viewModel.editModeViewModel
    val resolver = LocalContext.current.contentResolver
    val flavor = LocalPenguinGridFlavor.current
    val oneUi = flavor == PenguinGrid.Flavor.OneUi
    val model = rememberPenguinGridModel(viewModel)
    val latestModel by rememberUpdatedState(model)
    var optimistic by remember { mutableStateOf<List<List<Item>>?>(null) }
    LaunchedEffect(model.pages) { optimistic = null }
    val combined = contentKey != Overlays.QuickSettingsShade
    val hiddenPage: (Int, List<Item>) -> Boolean = { index, page ->
        combined && index != 0 && page.singleOrNull()?.spec.let { it == MEDIA_SPEC || it == FOLDER_SPEC }
    }
    val fullPages = optimistic ?: model.pages
    val pages = fullPages.filterIndexed { index, page -> !hiddenPage(index, page) }
    fun expand(shown: List<List<Item>>): List<List<Item>> {
        if (!combined) return shown
        val remaining = shown.iterator()
        val out = mutableListOf<List<Item>>()
        fullPages.forEachIndexed { index, page ->
            if (hiddenPage(index, page)) out.add(page) else if (remaining.hasNext()) out.add(remaining.next())
        }
        while (remaining.hasNext()) out.add(remaining.next())
        return out
    }
    // Landscape: size the cells so the whole page, with its spare row, fits under the header,
    // as the panel itself does; at full tile height most of the page is out of reach.
    val wide = !oneUi && wideControlCentre()
    val tileHeight = dimensionResource(id = R.dimen.common_tile_default_tile_height)
    val budget = maxHeight ?: (LocalConfiguration.current.screenHeightDp.dp - WideEditorReserved)
    val editRows = maxOf((pages.maxOfOrNull { PenguinGrid.rows(it) } ?: 0) + 1, 4)
    val wideCell =
        if (!wide) null
        else
            minOf(tileHeight, (budget - WideEditorChrome - PenguinGridGap * (editRows - 1)) / editRows)
                .coerceAtLeast(MinWideEditCell)
    CompositionLocalProvider(
        LocalPenguinGridLoose provides model.loose,
        LocalPenguinCell provides (wideCell ?: LocalPenguinCell.current),
    ) {
    val mediaShown = viewModel.showMedia && viewModel.hasMediaCards
    val editTiles by editViewModel.tiles.collectAsStateWithLifecycle(emptyList())
    val tilesBySpec = remember(editTiles) { editTiles.associateBy { it.tileSpec } }

    fun commit(shownNext: List<List<Item>>) {
        val next = expand(shownNext)
        val shown = next.flatten().map { it.spec }.toSet()
        val pending =
            latestModel.saved.orEmpty().mapIndexed { index, page ->
                index to
                    page.filter {
                        !PenguinGrid.isModule(it.spec) &&
                            it.spec !in latestModel.tiles &&
                            it.spec !in shown
                    }
            }
        val merged = next.map { it.toMutableList() }.toMutableList()
        for ((index, items) in pending) {
            if (items.isEmpty()) continue
            while (merged.size <= index) merged.add(mutableListOf())
            for (item in items) {
                merged[index].add(
                    if (merged[index].none { it.overlaps(item) }) item
                    else PenguinGrid.firstFree(merged[index], item.spec, item.w, item.h)
                )
            }
        }
        val cleaned = merged.filterIndexed { index, page -> index == 0 || page.isNotEmpty() }
        optimistic = next.map(PenguinGrid::compact)
        Settings.Secure.putString(resolver, flavor.setting, PenguinGrid.serialize(cleaned))
    }

    var drag by remember { mutableStateOf<Drag?>(null) }
    var resizing by remember { mutableStateOf<Pair<Int, Item>?>(null) }
    var adding by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(added) {
        if (added != null) {
            delay(AddedNoticeMillis)
            added = null
        }
    }
    val dropFrom = remember { mutableMapOf<TileSpec, IntOffset>() }
    val haptics = LocalHapticFeedback.current
    val pageCount = pages.size + if (drag != null && !oneUi) 1 else 0
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val scope = rememberCoroutineScope()
    // The spare row to drop into is only offered while the panel can show it.
    val maxRows = penguinPanelRows()
    val spareRow = { page: List<Item> -> if (PenguinGrid.rows(page) < maxRows) 1 else 0 }
    val extraRows = if (pages.any { PenguinGrid.rows(it) >= maxRows }) 0 else 1
    val pageHeight = penguinPageHeight(pages, extraRows = extraRows)
    // The media player or folder on a page of its own fills it, as outside the editor; it takes
    // no other controls, so it gets no empty slots.
    val pageRows = maxOf((pages.maxOfOrNull { PenguinGrid.rows(it) } ?: 0) + extraRows, 4)
    val horizontalMargin = PenguinGridMargin
    val rowHeight = penguinCell()
    val gap = PenguinGridGap
    val density = LocalDensity.current

    val scroll = rememberScrollState()
    var viewport by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(adding) { if (adding) scroll.scrollTo(0) }
    var pageTop by remember { mutableStateOf(0f) }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (wideCell != null) {
                        val columns = PenguinGrid.COLUMNS
                        Modifier.wrapContentWidth()
                            .width(wideCell * columns + gap * (columns - 1) + horizontalMargin * 2)
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (oneUi) {
                        Modifier.onGloballyPositioned { viewport = it.boundsInRoot() }
                            .verticalScroll(scroll)
                    } else {
                        Modifier
                    }
                )
    ) {
        if (oneUi) {
            OneUiEditorHeader(
                onReset = { Settings.Secure.putString(resolver, flavor.setting, null) },
                onDone = { editViewModel.stopEditing() },
                modifier = Modifier.padding(horizontal = horizontalMargin),
            )
        } else Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(Icons.Rounded.Add, stringResource(R.string.penguin_cc_add_control)) {
                adding = true
            }
            Spacer(Modifier.weight(1f))
            EditorResetDone(
                onReset = { Settings.Secure.putString(resolver, flavor.setting, null) },
                onDone = { editViewModel.stopEditing() },
            )
        }
        Spacer(Modifier.height(12.dp))

        if (adding) {
            AddControlSheet(
                modifier = Modifier.height(pageHeight + AddButtonSpace),
                viewModel = viewModel,
                modules = model.modules,
                currentPage = pages.getOrNull(pagerState.currentPage).orEmpty(),
                loose = if (oneUi) model.loose.toSet() else emptySet(),
                onAddModule = { spec, label ->
                    val index = pagerState.currentPage.coerceIn(0, pages.lastIndex)
                    val (w, h) = PenguinGrid.sizes(spec, flavor).first()
                    val next = pages.map { it.toMutableList() }
                    next[index] += PenguinGrid.firstFree(next[index], spec, w, h)
                    commit(next)
                    adding = false
                    added = label
                },
                onAddTile = { spec, label ->
                    if (oneUi && spec !in model.loose) {
                        editViewModel.addTile(spec)
                        adding = false
                        added = label
                        return@AddControlSheet
                    }
                    val index = pagerState.currentPage.coerceIn(0, pages.lastIndex)
                    val next = pages.map { it.toMutableList() }
                    next[index] += PenguinGrid.firstFree(next[index], spec, 1, 1)
                    Settings.Secure.putString(
                        resolver,
                        flavor.setting,
                        PenguinGrid.serialize(expand(next)),
                    )
                    if (spec !in model.loose) editViewModel.addTile(spec)
                    adding = false
                    added = label
                },
                onDismiss = { adding = false },
            )
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gridWidth = maxWidth - horizontalMargin * 2
                // Cells as wide as they are tall, like the panel itself; stretched to the width
                // the sliders and tiles came out wider than outside the editor.
                val columnWidth =
                    minOf(rowHeight, (gridWidth - gap * (PenguinGrid.COLUMNS - 1)) / PenguinGrid.COLUMNS)
                val gridLeft =
                    horizontalMargin +
                        (gridWidth - columnWidth * PenguinGrid.COLUMNS - gap * (PenguinGrid.COLUMNS - 1)) / 2
                val metrics =
                    remember(columnWidth, rowHeight, gap, gridLeft, density) {
                        with(density) {
                            CellMetrics(
                            column = columnWidth.toPx(),
                            row = rowHeight.toPx(),
                            gap = gap.toPx(),
                            left = gridLeft.toPx(),
                            top = EditTopInset.toPx(),
                            badge = BadgeZone.toPx(),
                            )
                        }
                    }
                val currentMetrics by rememberUpdatedState(metrics)
                val pageHeightPx = with(density) { pageHeight.toPx() }
                val edgePx = with(density) { EdgeZone.toPx() }

                val currentPages by rememberUpdatedState(pages)
                val activeDrag = drag
                val targetPage = pagerState.currentPage
                val overToggles =
                    oneUi &&
                        activeDrag != null &&
                        !PenguinGrid.isModule(activeDrag.item.spec) &&
                        pages.getOrNull(targetPage).orEmpty().any {
                            it.spec == PenguinGrid.ONEUI_TOGGLES_SPEC &&
                                metrics.contains(it, activeDrag.pointer)
                        }
                val preview: (Int) -> List<Item> = { index ->
                    val page = pages.getOrNull(index).orEmpty()
                    val sized = resizing?.takeIf { it.first == index }?.second
                    val original = sized?.let { target -> page.firstOrNull { it.spec == target.spec } }
                    if (activeDrag == null && sized != null && original != null) {
                        PenguinGrid.place(page, original, original.x, original.y, sized.w, sized.h)
                    } else if (activeDrag == null) {
                        page
                    } else {
                        val without =
                            if (index == activeDrag.fromPage) page.filter { it != activeDrag.item }
                            else page
                        val settled = activeDrag.settled
                        if (index == targetPage && !overToggles && settled?.first == index) {
                            dropOnto(without, activeDrag.item, settled.second, settled.third)
                        } else {
                            without
                        }
                    }
                }

                LaunchedEffect(activeDrag) {
                    val held = activeDrag ?: return@LaunchedEffect
                    // Like the stock editor, the tiles only make room once the dragged tile has
                    // rested over a cell, so passing over them on the way does not reshuffle them.
                    snapshotFlow {
                            Triple(
                                pagerState.currentPage,
                                currentMetrics.cellFor(held.pointer - held.grab),
                                pagerState.isScrollInProgress,
                            )
                        }
                        .distinctUntilChanged()
                        .collectLatest { (page, cell, scrolling) ->
                            if (scrolling) return@collectLatest
                            delay(SettleMillis)
                            val next = Triple(page, cell.first, cell.second)
                            if (held.settled != next) {
                                held.settled = next
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                }

                LaunchedEffect(activeDrag) {
                    val held = activeDrag ?: return@LaunchedEffect
                    if (!oneUi) return@LaunchedEffect
                    var armed = false
                    while (true) {
                        withFrameNanos {}
                        val y = pageTop + held.pointer.y
                        val speed =
                            when {
                                y < viewport.top + edgePx * 2 -> -AutoScrollPx
                                y > viewport.bottom - edgePx * 2 -> AutoScrollPx
                                else -> 0f
                            }
                        if (speed == 0f) armed = true
                        if (speed == 0f || !armed) continue
                        val moved = scroll.scrollBy(speed)
                        held.pointer += Offset(0f, moved)
                    }
                }

                LaunchedEffect(activeDrag) {
                    val held = activeDrag ?: return@LaunchedEffect
                    if (oneUi) return@LaunchedEffect
                    var dwell = 0L
                    while (true) {
                        delay(50)
                        val y = held.pointer.y
                        val direction =
                            when {
                                y < edgePx -> -1
                                y > pageHeightPx + metrics.top - edgePx -> 1
                                else -> 0
                            }
                        val next = pagerState.currentPage + direction
                        if (direction != 0 && next in 0 until pagerState.pageCount) {
                            dwell += 50
                            if (dwell >= EdgeDwellMillis) {
                                dwell = 0
                                pagerState.animateScrollToPage(next)
                            }
                        } else {
                            dwell = 0
                        }
                    }
                }

                Box(
                    Modifier.fillMaxWidth()
                        .height(pageHeight + EditTopInset)
                        .onGloballyPositioned { pageTop = it.positionInRoot().y }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down =
                                    awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    )
                                val page = pagerState.currentPage
                                val hit =
                                    currentMetrics.hit(
                                        currentPages.getOrNull(page).orEmpty(),
                                        down.position,
                                        flavor,
                                    ) ?: return@awaitEachGesture
                                try {
                                    var started: Drag? = null
                                    // A tile lifts after a short hold; a swipe before that
                                    // turns the page instead of moving the tile.
                                    var last = down.position
                                    val moved =
                                        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                            while (true) {
                                                val event =
                                                    awaitPointerEvent(PointerEventPass.Initial)
                                                val change =
                                                    event.changes.firstOrNull { it.id == down.id }
                                                if (change == null || !change.pressed) break
                                                last = change.position
                                                if (
                                                    (last - down.position).getDistance() >
                                                        viewConfiguration.touchSlop
                                                ) {
                                                    break
                                                }
                                            }
                                            true
                                        }
                                    if (moved != null) return@awaitEachGesture
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    started =
                                        Drag(hit, page, down.position - currentMetrics.origin(hit))
                                            .also {
                                                it.pointer = last
                                                drag = it
                                            }
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        if (
                                            started == null &&
                                                (change.position - down.position).getDistance() >
                                                    viewConfiguration.touchSlop
                                        ) {
                                            started =
                                                Drag(hit, page, down.position - currentMetrics.origin(hit)).also {
                                                    it.pointer = change.position
                                                    drag = it
                                                }
                                        }
                                        if (started != null) {
                                            change.consume()
                                            started.pointer = change.position
                                        }
                                    }
                                    val held = started ?: return@awaitEachGesture
                                    val target = pagerState.currentPage
                                    val letGo = held.pointer - held.grab
                                    dropFrom[held.item.spec] =
                                        IntOffset(letGo.x.roundToInt(), letGo.y.roundToInt())
                                    val next = currentPages.map { it.toMutableList() }.toMutableList()
                                    while (next.size <= target) next.add(mutableListOf())
                                    next[held.fromPage].remove(held.item)
                                    val toggles =
                                        next[target].firstOrNull {
                                            it.spec == PenguinGrid.ONEUI_TOGGLES_SPEC
                                        }
                                    if (
                                        oneUi &&
                                            toggles != null &&
                                            !PenguinGrid.isModule(held.item.spec) &&
                                            currentMetrics.contains(toggles, held.pointer)
                                    ) {
                                        dropFrom.remove(held.item.spec)
                                        commit(next)
                                        return@awaitEachGesture
                                    }
                                    // Let go before resting over a cell: the tile goes back.
                                    val settled = held.settled
                                    if (settled == null || settled.first != target) {
                                        dropFrom.remove(held.item.spec)
                                        return@awaitEachGesture
                                    }
                                    next[target] =
                                        dropOnto(next[target], held.item, settled.second, settled.third)
                                            .toMutableList()
                                    commit(next)
                                } finally {
                                    drag = null
                                }
                            }
                        }
                ) {
                    VerticalPager(
                        state = pagerState,
                        userScrollEnabled = activeDrag == null,
                        pageSpacing = PenguinPageSpacing,
                        modifier = Modifier.fillMaxSize(),
                    ) { index ->
                        EditPage(
                            items =
                                preview(index).let {
                                    if (oneUi || wideCell != null) it else fillModulePage(it, pageRows)
                                },
                            rows =
                                pages.getOrNull(index).orEmpty().let {
                                    if (!oneUi && wideCell == null && isModulePage(it)) pageRows
                                    else PenguinGrid.rows(it) + spareRow(it)
                                },
                            metrics = metrics,
                            columnWidth = columnWidth,
                            rowHeight = rowHeight,
                            gap = gap,
                            dragged =
                                activeDrag?.item?.spec?.takeIf {
                                    index == activeDrag.fromPage || index == targetPage
                                },
                            active = activeDrag != null || resizing != null,
                            highlighted =
                                PenguinGrid.ONEUI_TOGGLES_SPEC.takeIf {
                                    overToggles && index == targetPage
                                },
                            dropFrom = dropFrom,
                            onRemove = { item ->
                                val next = pages.map { it.toMutableList() }
                                next.getOrNull(index)?.remove(item)
                                commit(next)
                                if (!PenguinGrid.isModule(item.spec) && !oneUi) {
                                    editViewModel.removeTile(item.spec)
                                }
                            },
                            onResizePreview = { spec, w, h ->
                                resizing = index to Item(spec, 0, 0, w, h)
                            },
                            onResize = { spec, w, h ->
                                resizing = null
                                val latest = currentPages
                                val item = latest.getOrNull(index)?.firstOrNull { it.spec == spec }
                                if (item != null && (item.w != w || item.h != h)) {
                                    val next = latest.map { it.toMutableList() }.toMutableList()
                                    next[index] =
                                        PenguinGrid.place(next[index], item, item.x, item.y, w, h)
                                            .toMutableList()
                                    commit(next)
                                    if (!PenguinGrid.isModule(spec)) resizeTile(spec, w > 1)
                                }
                            },
                        ) { item, height ->
                            EditItem(viewModel, item, mediaShown, tilesBySpec, height)
                        }
                    }

                    if (!combined || pageCount > 1) {
                        PageIcons(
                            pages = List(pageCount) { pages.getOrNull(it).orEmpty() },
                            current = pagerState.currentPage,
                            modifier =
                                Modifier.align(Alignment.TopEnd)
                                    .offset(x = -(horizontalMargin - PageIconSize) / 2)
                                    .padding(top = EditTopInset + pageHeight / 2),
                        )
                    }

                    activeDrag?.let { held ->
                        val topLeft = held.pointer - held.grab
                        val lift = remember(held) { Animatable(1f) }
                        LaunchedEffect(held) {
                            lift.animateTo(1.06f, spring(dampingRatio = 0.6f, stiffness = 500f))
                        }
                        Box(
                            Modifier.offset {
                                    IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt())
                                }
                                .size(
                                    columnWidth * held.item.w + gap * (held.item.w - 1),
                                    rowHeight * held.item.h + gap * (held.item.h - 1),
                                )
                                .graphicsLayer {
                                    scaleX = lift.value
                                    scaleY = lift.value
                                    alpha = 0.94f
                                }
                                .gesturesDisabled()
                        ) {
                            EditItem(
                                viewModel,
                                held.item,
                                mediaShown,
                                tilesBySpec,
                                penguinModuleHeight(held.item.h),
                            )
                        }
                    }
                }
            }

            if (wideCell == null) Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (wideCell != null) {
                    // No room under the grid in landscape: the header has the add button.
                } else if (
                    !oneUi && isModulePage(pages.getOrNull(pagerState.currentPage).orEmpty())
                ) {
                    // The media and connectivity pages take no other controls.
                } else if (oneUi) {
                    Row(
                        modifier =
                            Modifier.clip(CircleShape)
                                .clickable { adding = true }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddCircleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.penguin_cc_add_control),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.penguin_cc_add_control),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        modifier =
                            Modifier.clip(CircleShape)
                                .background(editorGlass())
                                .clickable { adding = true }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
                AddedNotice(added)
            }

        }
    }
    }
}

@Composable
private fun ContentScope.EditItem(
    viewModel: QuickSettingsContainerViewModel,
    item: Item,
    mediaShown: Boolean,
    tiles: Map<TileSpec, EditTileViewModel>,
    height: Dp,
) {
    if (
        PenguinGrid.isModule(item.spec) ||
            LocalPenguinGridFlavor.current == PenguinGrid.Flavor.OneUi
    ) {
        GridItemContent(
            viewModel = viewModel,
            item = item,
            mediaShown = mediaShown,
            interactable = false,
            listening = { false },
            preview = true,
            height = height,
        )
        return
    }
    val tile = tiles[item.spec]
    Row(
        modifier =
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(percent = 50))
                .background(editorGlass())
                .padding(horizontal = if (item.w > 1) 16.dp else 0.dp),
        horizontalArrangement = if (item.w > 1) Arrangement.Start else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tile?.let {
            SmallTileContent(
                iconProvider = { it.icon },
                color = MaterialTheme.colorScheme.onSurface,
                size = { 24.dp },
            )
            if (item.w > 1) {
                Text(
                    text = it.label.text,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
    }
}

private fun dropOnto(page: List<Item>, item: Item, x: Int, y: Int): List<Item> {
    val others = page.filter { it.spec != item.spec }
    return PenguinGrid.place(others + item, item, x, y)
}

private val EditTopInset = 10.dp

private class CellMetrics(
    val column: Float,
    val row: Float,
    val gap: Float,
    val left: Float,
    val top: Float,
    val badge: Float,
) {
    fun origin(item: Item) = Offset(left + item.x * (column + gap), top + item.y * (row + gap))

    fun size(w: Int, h: Int) = Size(w * column + (w - 1) * gap, h * row + (h - 1) * gap)

    fun contains(item: Item, position: Offset): Boolean {
        val origin = origin(item)
        val size = size(item.w, item.h)
        return position.x in origin.x..origin.x + size.width &&
            position.y in origin.y..origin.y + size.height
    }

    fun cellFor(topLeft: Offset): Pair<Int, Int> =
        ((topLeft.x - left) / (column + gap)).roundToInt().coerceIn(0, PenguinGrid.COLUMNS - 1) to
            ((topLeft.y - top) / (row + gap)).roundToInt().coerceAtLeast(0)

    fun hit(page: List<Item>, position: Offset, flavor: PenguinGrid.Flavor): Item? {
        val onControl =
            page.any {
                val origin = origin(it)
                val size = size(it.w, it.h)
                val grip =
                    when (gripFor(it, flavor)) {
                        Grip.Side -> origin + Offset(size.width, size.height / 2)
                        Grip.Bottom -> origin + Offset(size.width / 2, size.height)
                        else -> origin + Offset(size.width, size.height)
                    }
                (position - origin).getDistance() < badge || (position - grip).getDistance() < badge
            }
        if (onControl) return null
        return page.firstOrNull {
            val origin = origin(it)
            val right = origin.x + it.w * column + (it.w - 1) * gap
            val bottom = origin.y + it.h * row + (it.h - 1) * gap
            position.x in origin.x..right && position.y in origin.y..bottom
        }
    }
}

@Composable
private fun EditPage(
    items: List<Item>,
    rows: Int,
    metrics: CellMetrics,
    columnWidth: Dp,
    rowHeight: Dp,
    gap: Dp,
    dragged: TileSpec?,
    active: Boolean,
    highlighted: TileSpec?,
    dropFrom: MutableMap<TileSpec, IntOffset>,
    onRemove: (Item) -> Unit,
    onResizePreview: (TileSpec, Int, Int) -> Unit,
    onResize: (TileSpec, Int, Int) -> Unit,
    content: @Composable (Item, Dp) -> Unit,
) {
    val flavor = LocalPenguinGridFlavor.current
    val oneUi = flavor == PenguinGrid.Flavor.OneUi
    val density = LocalDensity.current
    var live by remember { mutableStateOf<Pair<TileSpec, Size>?>(null) }
    val cellColor = editorGlass(0.4f)
    val dotColor = MaterialTheme.colorScheme.onSurface
    val highlightColor = MaterialTheme.colorScheme.primary
    val loose = LocalPenguinGridLoose.current
    val dots by animateFloatAsState(if (active || live != null) 0.5f else 0f, label = "EditDots")
    Box(Modifier.fillMaxSize()) {
        val occupied =
            remember(items, dragged) {
                buildSet {
                    for (item in items) {
                        if (item.spec == dragged) continue
                        for (dy in 0 until item.h) {
                            for (dx in 0 until item.w) add((item.x + dx) to (item.y + dy))
                        }
                    }
                }
            }
        Canvas(Modifier.fillMaxSize()) {
            if (oneUi) {
                if (dots == 0f) return@Canvas
                val dot = 1.5.dp.toPx()
                for (y in 0..rows) {
                    for (x in 0..PenguinGrid.COLUMNS) {
                        val free =
                            listOf(x - 1 to y - 1, x to y - 1, x - 1 to y, x to y).any { (cx, cy) ->
                                cx in 0 until PenguinGrid.COLUMNS &&
                                    cy in 0 until rows &&
                                    (cx to cy) !in occupied
                            }
                        if (!free) continue
                        val center =
                            Offset(
                                metrics.left + x * (metrics.column + metrics.gap) - metrics.gap / 2,
                                metrics.top + y * (metrics.row + metrics.gap) - metrics.gap / 2,
                            )
                        drawCircle(dotColor, dot, center, alpha = dots)
                    }
                }
                return@Canvas
            }
            val radius = minOf(metrics.column, metrics.row) * 0.36f
            for (y in 0 until rows) {
                for (x in 0 until PenguinGrid.COLUMNS) {
                    if ((x to y) in occupied) continue
                    val center =
                        Offset(
                            metrics.left + x * (metrics.column + metrics.gap) + metrics.column / 2,
                            metrics.top + y * (metrics.row + metrics.gap) + metrics.row / 2,
                        )
                    drawRoundRect(
                        color = cellColor,
                        topLeft = center - Offset(radius, radius),
                        size = Size(radius * 2, radius * 2),
                        cornerRadius = CornerRadius(radius),
                    )
                }
            }
        }
        items.forEach { item ->
            if (item.spec == dragged) return@forEach
            key(item.spec) {
                val origin = metrics.origin(item)
                val target = IntOffset(origin.x.roundToInt(), origin.y.roundToInt())
                val offset = remember {
                    Animatable(dropFrom.remove(item.spec) ?: target, IntOffset.VectorConverter)
                }
                LaunchedEffect(target) { offset.animateTo(target, ReflowSpring) }
                val snapped = metrics.size(item.w, item.h)
                val stretched = live?.takeIf { it.first == item.spec }?.second
                val width = remember { Animatable(snapped.width) }
                val height = remember { Animatable(snapped.height) }
                LaunchedEffect(snapped, stretched) {
                    if (stretched != null) {
                        width.snapTo(stretched.width)
                        height.snapTo(stretched.height)
                    } else {
                        launch { width.animateTo(snapped.width, SizeSpring) }
                        height.animateTo(snapped.height, SizeSpring)
                    }
                }
                val heightDp = with(density) { height.value.toDp() }
                val lit by
                    animateFloatAsState(
                        if (item.spec == highlighted) 1f else 0f,
                        label = "EditHighlight",
                    )
                Box(
                    Modifier.offset { offset.value }
                        .size(with(density) { width.value.toDp() }, heightDp)
                        .graphicsLayer {
                            scaleX = 1f + lit * 0.03f
                            scaleY = 1f + lit * 0.03f
                        }
                ) {
                    if (oneUi) {
                        Box(Modifier.fillMaxSize()) { content(item, heightDp) }
                        Box(
                            Modifier.fillMaxSize().pointerInput(item.spec) {
                                detectTapGestures {
                                    if (
                                        item.spec == PenguinGrid.ONEUI_TOGGLES_SPEC &&
                                            loose.isNotEmpty()
                                    ) {
                                        OneUiToggleEditing.active = true
                                    }
                                }
                            }
                        )
                    } else {
                        Box(Modifier.fillMaxSize()) { content(item, heightDp) }
                        // Keeps presses off the tile without consuming them: gesturesDisabled()
                        // consumed the swipe too, so the pager only turned from the screen edge.
                        Box(
                            Modifier.fillMaxSize().pointerInput(Unit) {
                                awaitPointerEventScope { while (true) awaitPointerEvent() }
                            }
                        )
                    }
                    if (lit > 0f) {
                        Box(
                            Modifier.fillMaxSize()
                                .border(
                                    2.dp,
                                    highlightColor.copy(alpha = lit),
                                    RoundedCornerShape(OneUiCardCorner),
                                )
                        )
                    }
                    Badge(
                        Icons.Rounded.Remove,
                        stringResource(R.string.penguin_cc_remove),
                        Modifier.align(Alignment.TopStart).offset(x = -6.dp, y = -6.dp),
                    ) {
                        onRemove(item)
                    }
                    gripFor(item, flavor)?.let { grip ->
                        ResizeHandle(
                            item = item,
                            grip = grip,
                            metrics = metrics,
                            onLive = { size -> live = size?.let { item.spec to it } },
                            onPreview = onResizePreview,
                            onResize = onResize,
                            modifier = Modifier.align(grip.alignment).offset(grip.offsetX, grip.offsetY),
                        )
                    }
                }
            }
        }
    }
}

private val ReflowSpring =
    spring<IntOffset>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

private val SizeSpring = spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

private enum class Grip(val alignment: Alignment, val offsetX: Dp, val offsetY: Dp) {
    Corner(Alignment.BottomEnd, 6.dp, 6.dp),

    Side(Alignment.CenterEnd, 14.dp, 0.dp),

    Bottom(Alignment.BottomCenter, 0.dp, 14.dp),
}

private fun gripFor(item: Item, flavor: PenguinGrid.Flavor): Grip? {
    val sizes = PenguinGrid.sizes(item.spec, flavor)
    return when {
        sizes.size < 2 -> null
        flavor != PenguinGrid.Flavor.OneUi -> Grip.Corner
        sizes.all { it.first == item.w } -> Grip.Bottom
        sizes.all { it.second == 1 } && item.h == 1 -> Grip.Side
        else -> Grip.Corner
    }
}

@Composable
private fun ResizeHandle(
    item: Item,
    grip: Grip,
    metrics: CellMetrics,
    onLive: (Size?) -> Unit,
    onPreview: (TileSpec, Int, Int) -> Unit,
    onResize: (TileSpec, Int, Int) -> Unit,
    modifier: Modifier,
) {
    val oneUi = LocalPenguinGridFlavor.current == PenguinGrid.Flavor.OneUi
    val sizes = PenguinGrid.sizes(item.spec, LocalPenguinGridFlavor.current)
    val current by rememberUpdatedState(item)
    val currentMetrics by rememberUpdatedState(metrics)
    val currentOnLive by rememberUpdatedState(onLive)
    val currentOnPreview by rememberUpdatedState(onPreview)
    val currentOnResize by rememberUpdatedState(onResize)
    val haptics = LocalHapticFeedback.current
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val gripColor = MaterialTheme.colorScheme.onSurface
    Box(
        modifier =
            modifier
                .size(
                    when (grip) {
                        Grip.Corner -> BadgeSize + 12.dp
                        Grip.Side -> 28.dp
                        Grip.Bottom -> 56.dp
                    },
                    when (grip) {
                        Grip.Corner -> BadgeSize + 12.dp
                        Grip.Side -> 44.dp
                        Grip.Bottom -> 28.dp
                    },
                )
                .onGloballyPositioned { coordinates = it }
                .pointerInput(item.spec) {
                    detectTapGestures {
                        val next = sizes[(sizes.indexOf(current.w to current.h) + 1) % sizes.size]
                        currentOnResize(current.spec, next.first, next.second)
                    }
                }
                .pointerInput(item.spec) {
                    var start = current
                    var from = Offset.Zero
                    var target = start.w to start.h
                    val m = currentMetrics
                    val smallest = sizes.fold(Size(Float.MAX_VALUE, Float.MAX_VALUE)) { acc, (w, h) ->
                        val size = m.size(w, h)
                        Size(minOf(acc.width, size.width), minOf(acc.height, size.height))
                    }
                    val largest = sizes.fold(Size.Zero) { acc, (w, h) ->
                        val size = m.size(w, h)
                        Size(maxOf(acc.width, size.width), maxOf(acc.height, size.height))
                    }
                    detectDragGestures(
                        onDragStart = { position ->
                            start = current
                            from = coordinates?.localToRoot(position) ?: position
                            target = start.w to start.h
                        },
                        onDragEnd = {
                            currentOnLive(null)
                            currentOnResize(start.spec, target.first, target.second)
                        },
                        onDragCancel = {
                            currentOnLive(null)
                            currentOnResize(start.spec, start.w, start.h)
                        },
                    ) { change, _ ->
                        change.consume()
                        val now = coordinates?.localToRoot(change.position) ?: return@detectDragGestures
                        val total = now - from
                        val base = m.size(start.w, start.h)
                        val stretched =
                            Size(
                                if (grip == Grip.Bottom) base.width
                                else (base.width + total.x).coerceIn(smallest.width, largest.width),
                                if (grip == Grip.Side) base.height
                                else (base.height + total.y).coerceIn(smallest.height, largest.height),
                            )
                        currentOnLive(stretched)
                        val w = (stretched.width + m.gap) / (m.column + m.gap)
                        val h = (stretched.height + m.gap) / (m.row + m.gap)
                        val nearest =
                            sizes.minBy { (sw, sh) -> (sw - w) * (sw - w) + (sh - h) * (sh - h) }
                        if (nearest != target) {
                            target = nearest
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnPreview(start.spec, nearest.first, nearest.second)
                        }
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        if (!oneUi) {
            Box(
                Modifier.size(BadgeSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = stringResource(R.string.penguin_cc_resize),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(14.dp).rotate(90f),
                )
            }
            return@Box
        }
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            when (grip) {
                Grip.Corner -> {
                    val corner = Offset(size.width - 6.dp.toPx(), size.height - 6.dp.toPx())
                    val radius =
                        if (item.h == 1) metrics.row / 2 else OneUiCardCorner.toPx()
                    val ring = radius + 5.dp.toPx()
                    drawArc(
                        color = gripColor,
                        startAngle = 12f,
                        sweepAngle = 66f,
                        useCenter = false,
                        topLeft = corner - Offset(radius + ring, radius + ring),
                        size = Size(ring * 2, ring * 2),
                        style = stroke,
                    )
                }
                Grip.Side -> {
                    val edge = size.width - 14.dp.toPx()
                    val radius = 14.dp.toPx()
                    val center = Offset(edge + 5.dp.toPx() - radius, size.height / 2)
                    drawArc(
                        color = gripColor,
                        startAngle = -48f,
                        sweepAngle = 96f,
                        useCenter = false,
                        topLeft = center - Offset(radius, radius),
                        size = Size(radius * 2, radius * 2),
                        style = stroke,
                    )
                }
                Grip.Bottom -> {
                    val y = size.height - 14.dp.toPx() + 6.dp.toPx()
                    drawLine(
                        color = gripColor,
                        start = Offset(size.width / 2 - 12.dp.toPx(), y),
                        end = Offset(size.width / 2 + 12.dp.toPx(), y),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddedNotice(added: String?) {
    AnimatedVisibility(
        visible = added != null,
        enter = fadeIn() + scaleIn(initialScale = 0.9f),
        exit = fadeOut(),
    ) {
        var shown by remember { mutableStateOf("") }
        added?.let { shown = it }
        Text(
            text = stringResource(R.string.penguin_cc_added, shown),
            color = MaterialTheme.colorScheme.inverseOnSurface,
            style = MaterialTheme.typography.labelLarge,
            modifier =
                Modifier.clip(CircleShape)
                    .background(MaterialTheme.colorScheme.inverseSurface)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun OneUiEditorHeader(onReset: () -> Unit, onDone: () -> Unit, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(
                    modifier =
                        Modifier.clip(CircleShape)
                            .clickable { menu = true }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.penguin_oneui_panel_settings),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.penguin_oneui_reset_layout)) },
                        onClick = {
                            menu = false
                            onReset()
                        },
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            EditorResetDone(onReset = onReset, onDone = onDone)
        }
        Text(
            text = stringResource(R.string.penguin_oneui_edit_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun editorGlass(alpha: Float = 0.7f): Color =
    LocalAndroidColorScheme.current.surfaceEffect1.copy(alpha = alpha)

@Composable
private fun Badge(
    icon: ImageVector,
    description: String,
    modifier: Modifier,
    rotation: Float = 0f,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            modifier
                .size(BadgeSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp).rotate(rotation),
        )
    }
}

/** Edit mode actions as in stock: Reset as text, Done as a filled pill. */
@Composable
private fun EditorResetDone(onReset: () -> Unit, onDone: () -> Unit) {
    val label = MaterialTheme.typography.titleSmall
    Text(
        text = stringResource(R.string.penguin_cc_reset),
        color = MaterialTheme.colorScheme.onSurface,
        style = label.copy(shadow = Shadow(Color.Black.copy(alpha = 0.35f), blurRadius = 8f)),
        modifier =
            Modifier.heightIn(min = 40.dp)
                .clip(CircleShape)
                .clickable(onClick = onReset)
                .wrapContentHeight(Alignment.CenterVertically)
                .padding(horizontal = 12.dp),
    )
    Spacer(Modifier.width(4.dp))
    Text(
        text = stringResource(R.string.quick_settings_done),
        color = MaterialTheme.colorScheme.onSurface,
        style = label,
        modifier =
            Modifier.heightIn(min = 40.dp)
                .clip(CircleShape)
                .background(editorGlass(0.85f))
                .clickable(onClick = onDone)
                .wrapContentHeight(Alignment.CenterVertically)
                .padding(horizontal = 20.dp),
    )
}

@Composable
private fun CircleButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier =
            Modifier.size(40.dp)
                .clip(CircleShape)
                .background(editorGlass())
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun AddControlSheet(
    viewModel: QuickSettingsContainerViewModel,
    modules: Set<TileSpec>,
    currentPage: List<Item>,
    loose: Set<TileSpec>,
    onAddModule: (TileSpec, String) -> Unit,
    onAddTile: (TileSpec, String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onDismiss() }
    val tiles by viewModel.editModeViewModel.tiles.collectAsStateWithLifecycle(emptyList())
    var query by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { viewModel.setTextInputActive(false) } }
    val moduleNames =
        mapOf(
            MEDIA_SPEC to stringResource(R.string.penguin_cc_media),
            FOLDER_SPEC to stringResource(R.string.quick_settings_connectivity_folder_title),
            PenguinGrid.BRIGHTNESS_SPEC to stringResource(R.string.penguin_cc_brightness),
            PenguinGrid.VOLUME_SPEC to stringResource(R.string.penguin_cc_volume),
            PenguinGrid.ONEUI_TOGGLES_SPEC to stringResource(R.string.oneui_toggles),
            PenguinGrid.ONEUI_SOUND_SPEC to stringResource(R.string.oneui_sound_mode),
        )
    val moduleIcons =
        mapOf(
            MEDIA_SPEC to Icons.Rounded.MusicNote,
            FOLDER_SPEC to Icons.Rounded.Wifi,
            PenguinGrid.BRIGHTNESS_SPEC to Icons.Rounded.BrightnessHigh,
            PenguinGrid.VOLUME_SPEC to Icons.AutoMirrored.Rounded.VolumeUp,
            PenguinGrid.ONEUI_TOGGLES_SPEC to Icons.Rounded.Apps,
            PenguinGrid.ONEUI_SOUND_SPEC to Icons.Rounded.Vibration,
        )
    val onPage = currentPage.map { it.spec }.toSet()
    val availableModules =
        LocalPenguinGridFlavor.current.moduleSpecs.filter { it in modules && it !in onPage }
            .filter { moduleNames[it].orEmpty().contains(query, ignoreCase = true) }
    val availableTiles =
        tiles
            .filter { !it.isCurrent || it.tileSpec in loose }
            .filter { it.label.text.contains(query, ignoreCase = true) }
            .sortedBy { it.label.text.lowercase() }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = dimensionResource(id = R.dimen.qs_horizontal_margin))
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier =
                    Modifier.weight(1f)
                        .clip(CircleShape)
                        .background(editorGlass(0.4f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Box(Modifier.weight(1f).padding(start = 8.dp)) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.penguin_cc_search),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle =
                            MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier =
                            Modifier.fillMaxWidth().onFocusChanged {
                                viewModel.setTextInputActive(it.isFocused)
                            },
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.quick_settings_done),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleSmall,
                modifier =
                    Modifier.clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(8.dp),
            )
        }
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            if (availableModules.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.penguin_cc_modules)) }
                items(availableModules, key = { it.spec }) { spec ->
                    ControlRow(
                        icon = { tint ->
                            Icon(
                                imageVector = moduleIcons.getValue(spec),
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        label = moduleNames.getValue(spec),
                        onClick = { onAddModule(spec, moduleNames.getValue(spec)) },
                    )
                }
            }
            if (availableTiles.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.penguin_cc_controls)) }
                items(availableTiles, key = { it.tileSpec.spec }) { tile ->
                    ControlRow(
                        icon = { tint ->
                            SmallTileContent(
                                iconProvider = { tile.icon },
                                color = tint,
                                size = { 20.dp },
                            )
                        },
                        label = tile.label.text,
                        onClick = { onAddTile(tile.tileSpec, tile.label.text) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 6.dp),
    )
}

@Composable
private fun ControlRow(
    icon: @Composable (androidx.compose.ui.graphics.Color) -> Unit,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp)
                .clip(CircleShape)
                .background(editorGlass()),
            contentAlignment = Alignment.Center,
        ) {
            icon(MaterialTheme.colorScheme.onSurface)
        }
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}
