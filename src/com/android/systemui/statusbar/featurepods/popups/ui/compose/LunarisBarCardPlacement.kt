/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.featurepods.popups.ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings

/** The island card placement settings, shared with Lunaris Bar. */
internal data class LunarisBarCardPlacement(val coverCutout: Boolean, val topOffsetPx: Float)

@Composable
internal fun rememberLunarisBarCardPlacement(): LunarisBarCardPlacement {
    val context = LocalContext.current
    val cover by
        remember(context) {
                DynamicIslandFeatureSettings.observeDynamicIslandInt(
                    context,
                    DynamicIslandFeatureSettings.COVER_CUTOUT,
                    0,
                )
            }
            .collectAsState(initial = 0)
    val offset by
        remember(context) {
                DynamicIslandFeatureSettings.observeDynamicIslandInt(
                    context,
                    DynamicIslandFeatureSettings.CARD_TOP_OFFSET,
                    0,
                )
            }
            .collectAsState(initial = 0)
    val offsetPx =
        with(LocalDensity.current) {
            offset
                .coerceIn(
                    DynamicIslandFeatureSettings.CARD_TOP_OFFSET_MIN,
                    DynamicIslandFeatureSettings.CARD_TOP_OFFSET_MAX,
                )
                .dp
                .toPx()
        }
    return LunarisBarCardPlacement(cover != 0, offsetPx)
}
