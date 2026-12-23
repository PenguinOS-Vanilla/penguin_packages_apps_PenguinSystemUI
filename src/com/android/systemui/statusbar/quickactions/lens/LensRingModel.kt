/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.statusbar.quickactions.liveactivity.shared.model.LiveActivityTime
import com.android.systemui.statusbar.quickactions.popups.ui.compose.IslandAccents
import com.android.systemui.statusbar.quickactions.popups.ui.compose.rememberChipText
import com.android.systemui.statusbar.quickactions.popups.ui.compose.rememberTimerProgress
import com.android.systemui.statusbar.quickactions.popups.ui.compose.rememberTimerText
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.SystemEventKind
import com.android.systemui.statusbar.quickactions.screenrecord.shared.model.ScreenRecordPopupModel
import com.penguin.systemui.R as PenguinR
import kotlinx.coroutines.delay

private val Charging = Color(0xFF1FB86A)
private val Timer = Color(0xFFF08A1C)
private val Music = Color(0xFFE0457B)
private val Camera = Color(0xFF22C55E)
private val Microphone = Color(0xFFF59E0B)

/** What the ring shows: how much of it is lit, its colour and the labels beside it. */
internal data class LensRingModel(
    val key: Any,
    val color: Color,
    val progress: Float = 1f,
    val icon: Icon? = null,
    val tintIcon: Boolean = true,
    val label: String? = null,
    /** Labels that keep counting stay; the others step back once read. */
    val keepLabel: Boolean = false,
)

@Composable
internal fun rememberPrivacyRing(privacy: LensPrivacy): LensRingModel? =
    when (privacy) {
        LensPrivacy.Camera ->
            LensRingModel(privacy, Camera, label = stringResource(PenguinR.string.lens_camera))
        LensPrivacy.Microphone ->
            LensRingModel(privacy, Microphone, label = stringResource(PenguinR.string.lens_mic))
        LensPrivacy.None -> null
    }

@Composable
internal fun rememberChipRing(chip: PopupChipModel.Shown): LensRingModel {
    val icon = chip.icons.firstOrNull()
    val base =
        LensRingModel(
            key = chip.chipId,
            color = IslandAccents.System,
            progress = rememberProgress(chip),
            icon = icon?.icon,
            tintIcon = icon?.tint ?: true,
            label = rememberChipText(chip),
        )
    return when (val content = chip.popupContent) {
        is PopupContentModel.Media ->
            base.copy(
                key = chip.chipId to content.model.songName?.toString(),
                color = Music,
                tintIcon = false,
                label = content.model.songName?.toString(),
            )
        is PopupContentModel.ScreenRecord ->
            base.copy(color = IslandAccents.Recording, keepLabel = true, label = chip.chipText)
        is PopupContentModel.Stopwatch ->
            base.copy(
                color = IslandAccents.Stopwatch,
                keepLabel = true,
                label = content.model.elapsedTimeText,
            )
        is PopupContentModel.Alarm -> base.copy(color = IslandAccents.Alarm)
        is PopupContentModel.Flashlight -> base.copy(color = IslandAccents.Flashlight)
        is PopupContentModel.LiveScore -> base.copy(color = IslandAccents.Score, keepLabel = true)
        is PopupContentModel.LiveActivity ->
            base.copy(
                color =
                    content.model.accent
                        ?: if ((content.model.time as? LiveActivityTime.Chronometer)?.isCountDown == true) {
                            Timer
                        } else {
                            IslandAccents.Notifications
                        },
                keepLabel = content.model.time != null || content.model.progress != null,
            )
        is PopupContentModel.SystemEvent ->
            base.copy(
                color = content.kind.color(),
                label =
                    if (content.kind == SystemEventKind.Timer) rememberTimerText(content)
                    else base.label,
                keepLabel =
                    content.kind == SystemEventKind.Timer ||
                        content.kind == SystemEventKind.Call ||
                        content.kind == SystemEventKind.Recording ||
                        content.kind != SystemEventKind.Charging && content.progress != null,
            )
        PopupContentModel.None -> base
    }
}

private fun SystemEventKind.color(): Color =
    when (this) {
        SystemEventKind.Charging -> Charging
        SystemEventKind.Timer -> Timer
        SystemEventKind.Call -> IslandAccents.Calls
        SystemEventKind.Recording -> IslandAccents.Recording
        SystemEventKind.NowPlaying -> Music
        SystemEventKind.Bluetooth,
        SystemEventKind.Hotspot,
        SystemEventKind.Vpn -> IslandAccents.Connectivity
        SystemEventKind.Notification,
        SystemEventKind.Ongoing -> IslandAccents.Notifications
        else -> IslandAccents.System
    }

@Composable
private fun rememberProgress(chip: PopupChipModel.Shown): Float =
    when (val content = chip.popupContent) {
        is PopupContentModel.Media -> {
            val model = content.model
            val since = remember(model.positionMs, model.isPlaying) { SystemClock.elapsedRealtime() }
            val now = rememberNow(model.isPlaying)
            val played = if (model.isPlaying) (now - since).coerceAtLeast(0) else 0L
            if (model.durationMs <= 0) 1f
            else (model.positionMs + played * model.playbackSpeed) / model.durationMs
        }
        is PopupContentModel.Stopwatch -> {
            val now = rememberNow(content.model.isRunning)
            if (!content.model.isRunning) 1f
            else ((now - content.model.baseElapsedRealtimeMs).coerceAtLeast(0) % 60_000) / 60_000f
        }
        is PopupContentModel.ScreenRecord ->
            if (content.model is ScreenRecordPopupModel.Recording) 1f else 0.25f
        is PopupContentModel.Flashlight -> {
            val level = content.model.level
            val max = content.model.maxLevel
            if (level != null && max != null && max > 0) level.toFloat() / max else 1f
        }
        is PopupContentModel.LiveActivity -> {
            val time = content.model.time
            val now = rememberNow(time is LiveActivityTime.Chronometer && time.isCountDown)
            val end = (time as? LiveActivityTime.Chronometer)?.takeIf { it.isCountDown }
            val total =
                remember(end) { end?.let { (it.elapsedRealtimeMs - now).coerceAtLeast(1) } ?: 1L }
            content.model.progress
                ?: end?.let { (it.elapsedRealtimeMs - now).toFloat() / total }
                ?: 1f
        }
        is PopupContentModel.SystemEvent ->
            if (content.kind == SystemEventKind.Timer) rememberTimerProgress(content) ?: 1f
            else content.progress ?: 1f
        else -> 1f
    }.coerceIn(0f, 1f)

@Composable
private fun rememberNow(running: Boolean): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(running) {
        now = SystemClock.elapsedRealtime()
        while (running) {
            delay(1_000)
            now = SystemClock.elapsedRealtime()
        }
    }
    return now
}
