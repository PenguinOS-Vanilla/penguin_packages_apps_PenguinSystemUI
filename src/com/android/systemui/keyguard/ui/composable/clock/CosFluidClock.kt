/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.composable.clock

import android.app.WallpaperManager
import android.content.Context
import android.database.ContentObserver
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.modifiers.onUnplaced
import com.android.systemui.clocks.ClockStyle
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.keyguard.data.repository.InWindowLauncherUnlockAnimationRepository
import com.android.systemui.keyguard.domain.interactor.KeyguardTransitionInteractor
import com.android.systemui.keyguard.shared.model.Edge
import com.android.systemui.keyguard.shared.model.KeyguardState
import com.android.systemui.keyguard.shared.model.TransitionState
import com.android.systemui.keyguard.ui.view.CLOCK_GLASS_CLOCK_ONLY_SETTING
import com.android.systemui.keyguard.ui.view.CLOCK_GLASS_SETTING
import com.android.systemui.keyguard.data.repository.COS_CLOCK_STACKED_SETTING
import com.android.systemui.keyguard.ui.composable.media.LockscreenMediaExpansion
import com.android.systemui.penguin.CosFeature
import com.android.systemui.penguin.CosFeatures
import com.android.systemui.penguin.LockscreenClockFace
import com.android.systemui.penguin.LockscreenStack
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.statusbar.phone.DozeParameters
import com.android.systemui.shared.clocks.ClockRegistry
import com.android.systemui.shared.clocks.DEFAULT_CLOCK_ID
import com.android.systemui.shared.clocks.FluidDate
import com.android.systemui.shared.clocks.FluidDigits
import com.android.systemui.shared.clocks.FluidMorph
import com.android.systemui.shared.clocks.FluidStagger
import com.android.systemui.shared.system.smartspace.SmartspaceState
import com.android.systemui.weather.CosWeatherSource
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

@SysUISingleton
class CosFluidClockFace
@Inject
constructor(
    @Application context: Context,
    private val clockRegistry: ClockRegistry,
    private val launcherState: InWindowLauncherUnlockAnimationRepository,
    private val weatherSource: CosWeatherSource,
    // Lazy: the scene container config needs this face, and the transitions need the scenes.
    private val transitions: dagger.Lazy<KeyguardTransitionInteractor>,
    @Application private val scope: CoroutineScope,
    private val dozeParameters: dagger.Lazy<DozeParameters>,
) : LockscreenClockFace {
    private var settingOn by mutableStateOf(false)
    private var defaultFace by mutableStateOf(true)
    private var customStyle by mutableStateOf(0)
    private var handedOff by mutableStateOf(false)
    // Each nested scene owns its placeholder. Old/new scenes can coexist during a switch.
    private data class ClockRegion(
        val large: Boolean,
        val bounds: ComposeRect,
        val order: Int,
        val inset: Boolean,
    )
    private var regionOrder = 0
    private val regions = mutableStateMapOf<Any, ClockRegion>()
    private var screenOffset = Offset.Zero
    private var lastDigits: Rect? = null
    private var lastHeight = 0
    // The launcher's flight shows a few frames after the handoff, and tells us once it has drawn
    // by sending its clock state again. Until then this face keeps drawing the clock where it
    // left it, so the clock never blinks out. A short timeout covers a launcher that never says.
    private var stateAtHandoff: SmartspaceState? = null
    private var lastCells: List<FluidDigits.Cell>? = null
    private var lastTarget: List<FluidDigits.Cell>? = null
    private var lastLayout: ClockLayout? = null
    private var lastAlpha = 0f
    private val morph = FluidMorph(FluidStagger.Lock)
    private var morphStarts by mutableIntStateOf(0)
    private var morphFrame by mutableLongStateOf(0L)
    private var stackedOn by mutableStateOf(false)
    private var holdAlpha by mutableFloatStateOf(1f)
    // With the clock glass set to the time only, the date is drawn by Extras, outside the glass.
    private var dateApart by mutableStateOf(false)
    // The launcher is asked where its clock is; this face draws nothing until it answers.
    private var flyBackPending = false
    // A cancelled unlock swipe also ends in a transition to the lock screen.
    private var atHome = false
    private var leftHomeAt = 0L
    private var stateBeforeFlyBack: SmartspaceState? = null
    private var flyBackTick by mutableIntStateOf(0)
    private var flyingHome by mutableStateOf(false)
    // The launcher still draws its clock under this one, which has yet to start moving.
    private var hidePending = false
    override var launcherLink: LockscreenClockFace.LauncherLink? = null

    private data class ClockLayout(val size: Float, val stacked: Boolean, val colon: Boolean)

    init {
        FluidDigits.prepare(context)
        val resolver = context.contentResolver
        val read = {
            settingOn = CosFeatures.isOn(context, CosFeature.Clock)
            stackedOn = Settings.Secure.getInt(resolver, COS_CLOCK_STACKED_SETTING, 0) != 0
            customStyle = Settings.Secure.getInt(resolver, ClockStyle.CLOCK_STYLE_KEY, 0)
            dateApart = Settings.Secure.getInt(resolver, CLOCK_GLASS_SETTING, 0) != 0 &&
                Settings.Secure.getInt(resolver, CLOCK_GLASS_CLOCK_ONLY_SETTING, 0) != 0
        }
        read()
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = read()
            }
        resolver.registerContentObserver(Settings.Secure.getUriFor(CosFeature.ALL), false, observer)
        resolver.registerContentObserver(
            Settings.Secure.getUriFor(CosFeature.Clock.key),
            false,
            observer,
        )
        for (key in listOf(ClockStyle.CLOCK_STYLE_KEY, CLOCK_GLASS_SETTING,
                CLOCK_GLASS_CLOCK_ONLY_SETTING, COS_CLOCK_STACKED_SETTING)) {
            resolver.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
        }
        val face = { defaultFace = clockRegistry.currentClockId == DEFAULT_CLOCK_ID }
        face()
        clockRegistry.registerClockChangeListener(
            object : ClockRegistry.ClockChangeListener {
                override fun onCurrentClockChanged() = face()
            }
        )
        // After construction, once the graph that needs this face is built.
        Handler(Looper.getMainLooper()).post { watchLeavingHome() }
    }

    private fun watchLeavingHome() {
        val transitions = transitions.get()
        scope.launch {
            transitions.isFinishedIn(Scenes.Gone, KeyguardState.GONE).collect { home ->
                if (atHome && !home) leftHomeAt = android.os.SystemClock.uptimeMillis()
                atHome = home
                // A lock that was cancelled leaves the launcher in front, its clock hidden.
                if (home) launcherLink?.setClockHidden(false)
            }
        }
        scope.launch {
            merge(
                    transitions.transition(Edge.create(from = Scenes.Gone, to = KeyguardState.AOD)),
                    transitions.transition(
                        Edge.create(from = Scenes.Gone, to = KeyguardState.LOCKSCREEN)
                    ),
                    // With always-on off the ambient display can still show for a moment.
                    transitions
                        .transition(Edge.create(from = Scenes.Gone, to = KeyguardState.DOZING))
                        .filter { dozeParameters.get().shouldShowAodUi() },
                )
                .filter { it.transitionState == TransitionState.STARTED }
                .collect { leavingHome() }
        }
    }

    private fun leavingHome() {
        if (!isEnabled || flyBackPending) return
        if (!atHome && android.os.SystemClock.uptimeMillis() - leftHomeAt > HOME_RECENT_MS) return
        // With AOD off only the fingerprint icon shows: there is no clock to fly to.
        if (dozeParameters.get().udfpsIconOnly.value) return
        val before = launcherState.launcherSmartspaceState.value
        if (launcherLink?.requestClock() != true) return
        stateBeforeFlyBack = before
        flyBackPending = true
        flyBackTick++
    }

    override val cosUnlock: Boolean
        get() = settingOn

    override val launcherUnderneath: Boolean
        get() = launcherState.isLauncherUnderneath.value && !homeLacksClock()

    override val isEnabled: Boolean
        get() = cosUnlock && defaultFace && customStyle == 0

    @Composable
    override fun Placeholder(large: Boolean, modifier: Modifier) {
        val density = LocalDensity.current
        val owner = remember(large) { Any() }
        val order = remember(large) { ++regionOrder }
        DisposableEffect(owner) { onDispose { regions.remove(owner) } }
        val folded by remember {
            derivedStateOf {
                LockscreenMediaExpansion.nowBarFolded && !LockscreenMediaExpansion.target
            }
        }
        val tallHeight = LocalConfiguration.current.screenHeightDp.dp * TALL_SHARE
        val small = with(density) { smallHeight(this).toDp() }
        val tall = !large && folded && tallHeight > small * 2
        val sized =
            if (large) modifier
            else modifier.fillMaxWidth().height(if (tall) tallHeight else small)
        Box(
            sized.onPlaced { regions[owner] = ClockRegion(large || tall, it.boundsInWindow(), order, inset = large) }
                .onUnplaced { regions.remove(owner) }
        )
    }

    @Composable
    override fun Overlay(alpha: () -> Float, unlocking: () -> Float, glass: Modifier) {
        val context = LocalContext.current
        val density = LocalDensity.current
        val view = LocalView.current
        DisposableEffect(Unit) {
            handedOff = false
            onDispose {
                handedOff = false
                lastDigits = null
                lastCells = null
                lastLayout = null
                morph.stop()
            }
        }
        val now = rememberMinute()
        val colors = remember { wallpaperColors(context) }
        val weather by weatherSource.weather.collectAsState()
        val launcherNow by launcherState.launcherSmartspaceState.collectAsState()
        LaunchedEffect(handedOff) {
            holdAlpha = 1f
            if (handedOff) {
                delay(HANDOFF_TIMEOUT_MS)
                animate(1f, 0f, animationSpec = tween(HANDOFF_FADE_MS, easing = LinearEasing)) { v, _ ->
                    holdAlpha = v
                }
            }
        }
        LaunchedEffect(morphStarts) {
            if (hidePending) {
                // The launcher's clock goes once this one is on the screen over it, or it blinks.
                withTimeoutOrNull(FLY_BACK_WAIT_MS) { view.awaitFrameCommit() }
                hidePending = false
                launcherLink?.setClockHidden(true)
                withFrameNanos {}
            }
            var last = withFrameNanos { it }
            while (morph.running) {
                withFrameNanos {
                    morph.step((it - last) / 1e9f)
                    last = it
                    morphFrame = it
                }
            }
            flyingHome = false
        }
        LaunchedEffect(flyBackTick) {
            if (!flyBackPending) return@LaunchedEffect
            delay(FLY_BACK_WAIT_MS)
            if (flyBackPending) {
                flyBackPending = false
                flyBackTick++
            }
        }
        val time = remember(now) { timeText(context, now) }
        val date = remember(now) { FluidDate.text(now) }
        val digitPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
        val datePaint = remember { newDatePaint() }
        Canvas(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    this.alpha =
                        (if (handedOff) lastAlpha * holdAlpha
                            else if (flyingHome || launcherAnswered()) 1f
                            else alpha())
                            .coerceIn(0f, 1f)
                }
                .then(glass)
        ) {
            morphFrame
            if (handedOff) {
                val cells = lastCells ?: return@Canvas
                if (launcherNow !== stateAtHandoff) return@Canvas
                drawIntoCanvas {
                    FluidDigits.draw(it.nativeCanvas, cells, digitPaint, colors, 1f)
                    if (!dateApart) {
                        drawDate(it.nativeCanvas, date, weather, cells, 1f, datePaint, density)
                    }
                }
                return@Canvas
            }
            val selected = selectedRegion() ?: return@Canvas
            val location = IntArray(2).also { view.getLocationOnScreen(it) }
            screenOffset = Offset(location[0].toFloat(), location[1].toFloat())
            flyBackTick
            var fromHome = false
            if (flyBackPending) {
                // Waiting for the launcher, whose clock is still on the darkening screen.
                if (launcherNow === stateBeforeFlyBack) return@Canvas
                flyBackPending = false
                fromHome = landing() != null
            }
            val a = if (fromHome || flyingHome) 1f else alpha().coerceIn(0f, 1f)
            if (a <= 0f) {
                lastCells = null
                morph.stop()
                return@Canvas
            }
            val pose =
                pose(selected, size.width, size.height, time, density, unlocking().coerceIn(0f, 1f))
            val target = pose.cells(time, with(density) { DATE_GAP.toPx() })
            // At rest: the unlock flight resizes the digits on every frame.
            val rest = restPose(selected, time, density)
            val layout = ClockLayout(rest.size, rest.stacked, FluidDigits.showsColon(rest.stretch))
            if (fromHome) {
                landing()?.let { home ->
                    lastCells = home.cells(time, with(density) { DATE_GAP.toPx() })
                    lastLayout = null
                    flyingHome = true
                    hidePending = true
                }
            }
            val shown = lastCells
            if (shown != null && lastLayout != layout) {
                // The layout can change once more right after the clock has left home.
                morph.stagger =
                    if (fromHome || flyingHome) FluidStagger.Sleep else FluidStagger.Lock
                morph.start(shown, target)
                morphStarts++
            }
            val cells = morph.apply(target)
            lastDigits =
                Rect(
                    (pose.left + screenOffset.x).roundToInt(),
                    (pose.top + screenOffset.y).roundToInt(),
                    (pose.left + pose.width(time) + screenOffset.x).roundToInt(),
                    (pose.top + pose.height + screenOffset.y).roundToInt(),
                )
            lastHeight =
                pose.stretch.roundToInt().coerceIn(1, 1000) +
                    if (pose.stacked) FluidDigits.STACKED else 0
            lastCells = cells
            lastTarget = target
            lastLayout = layout
            lastAlpha = a

            drawIntoCanvas {
                FluidDigits.draw(it.nativeCanvas, cells, digitPaint, colors, 1f)
                if (!dateApart) drawDate(it.nativeCanvas, date, weather, cells, 1f, datePaint, density)
            }
        }
    }

    @Composable
    override fun Extras(alpha: () -> Float, unlocking: () -> Float) {
        if (!isEnabled || !dateApart) return
        val context = LocalContext.current
        val density = LocalDensity.current
        val now = rememberMinute()
        val time = remember(now) { timeText(context, now) }
        val date = remember(now) { FluidDate.text(now) }
        val weather by weatherSource.weather.collectAsState()
        val launcherNow by launcherState.launcherSmartspaceState.collectAsState()
        val datePaint = remember { newDatePaint() }
        Canvas(Modifier.fillMaxSize()) {
            morphFrame
            val cells: List<FluidDigits.Cell>
            val a: Float
            if (handedOff) {
                if (launcherNow !== stateAtHandoff) return@Canvas
                cells = lastCells ?: return@Canvas
                a = lastAlpha * holdAlpha
            } else {
                val selected = selectedRegion() ?: return@Canvas
                a = if (flyingHome) 1f else alpha().coerceIn(0f, 1f)
                cells =
                    // This can draw before the digits, whose cells would be a frame old.
                    lastTarget?.takeIf { flyingHome }?.let { morph.apply(it) } ?: morph.apply(
                        pose(
                                selected,
                                size.width,
                                size.height,
                                time,
                                density,
                                unlocking().coerceIn(0f, 1f),
                            )
                            .cells(time, with(density) { DATE_GAP.toPx() })
                    )
            }
            if (a <= 0f) return@Canvas
            drawIntoCanvas {
                drawDate(it.nativeCanvas, date, weather, cells, a, datePaint, density)
            }
        }
    }

    // The flight starts with the next draw: the layer must show already then.
    private fun launcherAnswered(): Boolean =
        flyBackPending &&
            launcherState.launcherSmartspaceState.value !== stateBeforeFlyBack &&
            landing() != null

    private suspend fun View.awaitFrameCommit() =
        suspendCancellableCoroutine { done ->
            val committed = Runnable { if (done.isActive) done.resume(Unit) }
            viewTreeObserver.registerFrameCommitCallback(committed)
            done.invokeOnCancellation { viewTreeObserver.unregisterFrameCommitCallback(committed) }
            invalidate()
        }

    @Composable
    private fun rememberMinute(): Long {
        val now by
            produceState(System.currentTimeMillis()) {
                while (true) {
                    value = System.currentTimeMillis()
                    delay(60_000 - value % 60_000)
                }
            }
        return now
    }

    private fun timeText(context: Context, now: Long): String =
        DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "hh:mm", now)
            .toString()

    private fun newDatePaint() =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

    // During a switch both scenes have a region; the last one is the target.
    private fun selectedRegion(): ClockRegion? =
        regions.values.filter { !it.bounds.isEmpty }.maxByOrNull { it.order }

    private fun pose(
        selected: ClockRegion,
        width: Float,
        height: Float,
        time: String,
        density: Density,
        unlocking: Float,
    ): FluidDigits.Pose {
        val rest = restPose(selected, time, density)
        if (unlocking == 0f) return rest
        val home = landing() ?: homePose(width, height, time, density)
        val end =
            if (!rest.stacked) home
            else {
                val stacked = home.copy(stacked = true)
                stacked.copy(left = home.left + (home.width(time) - stacked.width(time)) / 2f)
            }
        return rest.lerp(end, FOLLOW_HAND * unlocking)
    }

    private fun drawDate(
        canvas: android.graphics.Canvas,
        date: String,
        weather: FluidDate.Weather?,
        cells: List<FluidDigits.Cell>,
        alpha: Float,
        paint: Paint,
        density: Density,
    ) {
        paint.textSize = with(density) { DATE_SIZE.toPx() }
        paint.color = WHITE
        paint.alpha = (230 * alpha).roundToInt()
        val anchor = cells.last()
        FluidDate.draw(canvas, date, weather, anchor.left, anchor.top, paint)
    }

    override fun handoff(): LockscreenClockFace.Handoff? {
        if (!isEnabled || handedOff) return null
        val digits = lastDigits ?: return null
        return LockscreenClockFace.Handoff(Rect(digits), lastHeight)
    }

    override fun onHandedOff() {
        // Nothing takes the clock over: it fades with the lock screen instead of being held.
        if (!launcherUnderneath) return
        stateAtHandoff = launcherState.launcherSmartspaceState.value
        handedOff = true
    }

    override fun onHandoffFinished() {
        // The overlay can stay composed across unlock -> sleep -> AOD. Its draw suppression
        // must end with the handoff, rather than waiting for DisposableEffect to run again.
        handedOff = false
    }

    private fun smallHeight(density: Density): Float =
        with(density) {
            DATE_SIZE.toPx() +
                DATE_GAP.toPx() +
                SMALL_SIZE.toPx() * FluidDigits.heightEm(SMALL_STRETCH) +
                12.dp.toPx()
        }

    private fun restPose(
        selected: ClockRegion,
        time: String,
        density: Density,
    ): FluidDigits.Pose =
        with(density) {
            val region = selected.bounds
            val dateRow = DATE_SIZE.toPx() + DATE_GAP.toPx()
            if (!selected.large) {
                return centred(region, time, region.top + dateRow, SMALL_SIZE.toPx(), SMALL_STRETCH)
            }
            val top = region.top + (if (selected.inset) LARGE_INSET.toPx() else 0f) + dateRow
            // The digits get shorter to stay above the cards.
            val cardsTop = LockscreenStack.cardsTop
            val room =
                minOf(
                    region.bottom - 24.dp.toPx(),
                    if (cardsTop.isNaN()) Float.MAX_VALUE else cardsTop - CARDS_GAP.toPx(),
                ) - top
            if (stackedOn) {
                val size =
                    minOf(
                        STACKED_SIZE.toPx(),
                        region.width * 0.62f / FluidDigits.stackedWidth(1f),
                        room / FluidDigits.stackedHeight(1f, SMALL_STRETCH),
                    )
                if (size > SMALL_SIZE.toPx()) {
                    val stretch =
                        FluidDigits.stackedStretch(room, size)
                            .coerceIn(SMALL_STRETCH, STACKED_STRETCH)
                    return centred(region, time, top, size, stretch, stacked = true)
                }
            }
            val size =
                minOf(
                    LARGE_SIZE.toPx(),
                    region.width * 0.72f / FluidDigits.width(time, 1f, LARGE_STRETCH),
                )
            if (room < size * FluidDigits.heightEm(SMALL_STRETCH)) {
                return centred(region, time, top, SMALL_SIZE.toPx(), SMALL_STRETCH)
            }
            val stretch =
                FluidDigits.settledStretch(
                    FluidDigits.stretchFor(room, size).coerceIn(SMALL_STRETCH, LARGE_STRETCH)
                )
            centred(region, time, top, size, stretch)
        }

    /** The launcher has said that the page it shows has no clock. */
    private fun homeLacksClock(): Boolean =
        launcherState.launcherSmartspaceState.value?.let {
            !it.visibleOnScreen || it.boundsOnScreen.isEmpty
        } ?: false

    private fun landing(): FluidDigits.Pose? {
        val state = launcherState.launcherSmartspaceState.value ?: return null
        if (!state.visibleOnScreen || state.boundsOnScreen.isEmpty) return null
        val digits = state.boundsOnScreen
        val size = digits.width() / FluidDigits.width("00:00", 1f, FluidDigits.HOME_STRETCH)
        return FluidDigits.Pose(
            digits.left - screenOffset.x,
            digits.top - screenOffset.y,
            size,
            FluidDigits.stretchFor(digits.height().toFloat(), size).coerceIn(1f, 1000f),
        )
    }

    private fun homePose(width: Float, height: Float, time: String, density: Density) =
        centred(
            ComposeRect(0f, 0f, width, height),
            time,
            height * 0.57f,
            with(density) { HOME_SIZE.toPx() },
            FluidDigits.HOME_STRETCH,
        )

    private fun centred(
        region: ComposeRect,
        time: String,
        top: Float,
        size: Float,
        stretch: Float,
        stacked: Boolean = false,
    ): FluidDigits.Pose {
        val pose = FluidDigits.Pose(0f, top, size, stretch, stacked)
        return pose.copy(left = region.left + (region.width - pose.width(time)) / 2f)
    }

    private fun wallpaperColors(context: Context): FluidDigits.Colors {
        val manager = WallpaperManager.getInstance(context)
        return FluidDigits.colors(
            runCatching {
                    manager.getWallpaperColors(WallpaperManager.FLAG_LOCK)
                        ?: manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                }
                .getOrNull()
        )
    }

    private companion object {
        val LARGE_SIZE = 108.dp
        val LARGE_INSET = 64.dp
        val STACKED_SIZE = 176.dp
        val SMALL_SIZE = 56.dp
        val HOME_SIZE = 86.dp
        val DATE_SIZE = 17.sp
        val DATE_GAP = 10.dp
        val CARDS_GAP = 16.dp
        const val TALL_SHARE = 0.4f
        const val LARGE_STRETCH = 655f
        const val STACKED_STRETCH = 180f
        const val SMALL_STRETCH = 75f
        const val FOLLOW_HAND = 0.5f
        const val HANDOFF_TIMEOUT_MS = 150L
        const val HANDOFF_FADE_MS = 50
        const val FLY_BACK_WAIT_MS = 150L
        const val HOME_RECENT_MS = 1000L
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
