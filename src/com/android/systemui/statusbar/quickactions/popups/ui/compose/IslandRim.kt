/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.statusbar.quickactions.popups.ui.compose

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.android.systemui.statusbar.quickactions.dynamicisland.media.shared.model.MediaControlChipModel
import com.android.systemui.statusbar.quickactions.liveactivity.shared.model.LiveActivityTime
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.SystemEventKind
import kotlin.math.abs
import kotlinx.coroutines.delay

internal val IslandRimStroke = 2.dp

/** [fraction] of the outline, clockwise from the top centre. */
class IslandRim(private val animated: Animatable<Float, *>, val color: Color) {
    val fraction: Float
        get() = animated.value
}

/** Null for chips without progress. */
@Composable
internal fun rememberIslandRim(chip: PopupChipModel.Shown?): IslandRim? {
    if (rememberIslandInt(DynamicIslandFeatureSettings.PROGRESS_RIM, 1).value != 1) return null
    val (target, color, tickMs) =
        when (val content = chip?.popupContent) {
            is PopupContentModel.Media ->
                Triple(rememberMediaProgress(content.model), IslandAccents.Music, 1000)
            is PopupContentModel.SystemEvent ->
                when {
                    content.kind == SystemEventKind.Timer ->
                        Triple(rememberTimerProgress(content), IslandAccents.Timer, 250)
                    (content.kind == SystemEventKind.Notification ||
                        content.kind == SystemEventKind.Ongoing) && !content.indeterminate ->
                        Triple(content.progress, IslandAccents.Notifications, 0)
                    else -> Triple(null, Color.Unspecified, 0)
                }
            is PopupContentModel.LiveActivity -> {
                val reported = content.model.progress.takeUnless { content.model.indeterminate }
                Triple(
                    reported ?: rememberCountdownProgress(content.model.key, content.model.time),
                    content.model.accent ?: IslandAccents.Timer,
                    if (reported == null) 250 else 0,
                )
            }
            else -> Triple(null, Color.Unspecified, 0)
        }
    if (target == null) return null
    val animated = remember(chip?.chipId) { Animatable(target) }
    LaunchedEffect(target) {
        val step = abs(target - animated.value)
        // Ticks run linearly into the next tick; seeks, new tracks and app updates spring.
        if (tickMs > 0 && step < 0.005f) {
            // Under 2 dp of the outline: animating it would redraw the island on every frame.
            animated.snapTo(target)
        } else if (tickMs > 0 && step < 0.05f) {
            animated.animateTo(target, tween(tickMs, easing = LinearEasing))
        } else {
            animated.animateTo(target, spring(stiffness = Spring.StiffnessLow))
        }
    }
    return remember(animated, color) { IslandRim(animated, color) }
}

/** The longest time left seen for [key] counts as the whole countdown. */
@Composable
private fun rememberCountdownProgress(key: String, time: LiveActivityTime?): Float? {
    val countdown = (time as? LiveActivityTime.Chronometer)?.takeIf { it.isCountDown } ?: return null
    var now by remember(countdown.elapsedRealtimeMs) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(countdown.elapsedRealtimeMs) {
        while (now < countdown.elapsedRealtimeMs) {
            delay(250L)
            now = SystemClock.elapsedRealtime()
        }
    }
    val remaining = (countdown.elapsedRealtimeMs - now).coerceAtLeast(0L)
    val whole = remember(key) { longArrayOf(0L) }
    whole[0] = maxOf(whole[0], remaining)
    return if (whole[0] > 0L) remaining.toFloat() / whole[0] else null
}

@Composable
private fun rememberMediaProgress(model: MediaControlChipModel): Float? {
    if (model.durationMs <= 0L) return null
    val anchor = remember(model.positionMs, model.isPlaying) { SystemClock.elapsedRealtime() }
    var now by remember(anchor) { mutableLongStateOf(anchor) }
    LaunchedEffect(anchor, model.isPlaying) {
        while (model.isPlaying) {
            delay(1000L)
            now = SystemClock.elapsedRealtime()
        }
    }
    val played = if (model.isPlaying) ((now - anchor) * model.playbackSpeed).toLong() else 0L
    return ((model.positionMs + played).toFloat() / model.durationMs).coerceIn(0f, 1f)
}

internal fun DrawScope.drawIslandRim(rim: IslandRim, strokeWidth: Float, alpha: Float) {
    val w = size.width
    val h = size.height
    if (alpha <= 0.01f || w < h || h <= strokeWidth * 2f) return
    val inset = strokeWidth / 2f
    val r = h / 2f - inset
    val outline =
        Path().apply {
            moveTo(w / 2f, inset)
            lineTo(w - inset - r, inset)
            arcTo(Rect(w - inset - 2f * r, inset, w - inset, h - inset), -90f, 180f, false)
            lineTo(inset + r, h - inset)
            arcTo(Rect(inset, inset, inset + 2f * r, h - inset), 90f, 180f, false)
            close()
        }
    drawPath(outline, rim.color.copy(alpha = 0.22f * alpha), style = Stroke(strokeWidth))
    val fraction = rim.fraction.coerceIn(0f, 1f)
    if (fraction <= 0f) return
    val measure = PathMeasure().apply { setPath(outline, false) }
    val progress = Path()
    measure.getSegment(0f, measure.length * fraction, progress, true)
    drawPath(
        progress,
        rim.color.copy(alpha = alpha),
        style = Stroke(strokeWidth, cap = StrokeCap.Round),
    )
}
