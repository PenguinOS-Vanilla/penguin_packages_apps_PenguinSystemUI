/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.popups.ui.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.random.Random

private const val Bars = 14
private const val StepSeconds = 0.09f
private val DotYellow = Color(0xFFFFFF54)
private val BarGreen = Color(0xFF5FF04A)

/** Call audio never reaches the output mix, so the waveform is made up. */
@Composable
internal fun CallWaveform(height: Dp, active: Boolean, modifier: Modifier = Modifier) {
    val levels = remember { FloatArray(Bars + 1) }
    // Advances from 0 to 1 while the levels move one bar along.
    var step by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) {
            levels.fill(0f)
            step = 0f
            return@LaunchedEffect
        }
        var stepsLeft = 0
        var speaking = false
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            var next = step + (now - previous) / 1_000_000_000f / StepSeconds
            previous = now
            if (next >= 1f) {
                next %= 1f
                if (stepsLeft-- <= 0) {
                    speaking = !speaking
                    stepsLeft = if (speaking) Random.nextInt(6, 22) else Random.nextInt(4, 14)
                }
                levels.copyInto(levels, destinationOffset = 1, startIndex = 0, endIndex = Bars)
                levels[0] = if (speaking) 0.2f + 0.8f * Random.nextFloat() else 0f
            }
            step = next
        }
    }
    Canvas(modifier.size(width = height * 1.05f, height = height * 0.42f)) {
        val progress = step
        val dot = size.width / (Bars + (Bars - 1) * 0.42f)
        val pitch = (size.width - dot) / (Bars - 1)
        for (i in 0 until Bars) {
            val falloff = 1f - 0.75f * i / (Bars - 1)
            val level = (levels[i + 1] + (levels[i] - levels[i + 1]) * progress) * falloff
            val x = if (layoutDirection == LayoutDirection.Rtl) {
                size.width - dot - pitch * i
            } else {
                pitch * i
            }
            val bar = dot + (size.height - dot) * level
            if (bar > dot * 1.15f) {
                drawRoundRect(
                    BarGreen,
                    topLeft = Offset(x, (size.height - bar) / 2f),
                    size = Size(dot, bar),
                    cornerRadius = CornerRadius(dot / 2f),
                )
            }
            drawCircle(DotYellow, dot / 2f, Offset(x + dot / 2f, size.height / 2f))
        }
    }
}
