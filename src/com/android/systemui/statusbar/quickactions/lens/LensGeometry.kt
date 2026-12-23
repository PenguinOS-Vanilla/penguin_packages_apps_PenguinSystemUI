/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import android.content.Context
import android.graphics.Rect
import android.view.View
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings.readDynamicIslandInt
import com.android.systemui.statusbar.quickactions.popups.ui.compose.topBoundingRectOrNull

object LensSettings {
    /** Penguin island look: the capsule (0, default) or the lens (1). */
    const val STYLE = "status_bar_dynamic_island_style"
    const val STYLE_LENS = 1

    /** How a notification arrives in the lens look: a droplet card (0, default) or a pull cord (1). */
    const val ALERT = "status_bar_dynamic_island_lens_alert"
    const val ALERT_CORD = 1

    /** The notification ring around the camera on the always-on display (1, default). */
    const val AOD = "status_bar_dynamic_island_lens_aod"

    const val ENGINE = "status_bar_island_engine"
    const val ISLAND = "status_bar_show_dynamic_island"

    fun isLens(context: Context): Boolean =
        context.contentResolver.readDynamicIslandInt(STYLE, 0) == STYLE_LENS &&
            context.contentResolver.readDynamicIslandInt(ENGINE, 0) == 0
}

/** Where things come from: the punch hole, or a virtual point on the top edge without one. */
data class LensOrigin(val x: Float, val y: Float, val radius: Float, val virtual: Boolean)

fun View.lensOrigin(): LensOrigin {
    val density = resources.displayMetrics.density
    val hole = (rootWindowInsets?.displayCutout ?: display?.cutout)?.topBoundingRectOrNull()
    val width =
        if (rootView.width > 0) rootView.width
        else resources.configuration.windowConfiguration.maxBounds.width()
    return if (hole != null && hole.isPunchHole()) {
        LensOrigin(
            hole.exactCenterX(),
            hole.exactCenterY(),
            minOf(hole.width(), hole.height()) / 2f,
            virtual = false,
        )
    } else {
        LensOrigin(width / 2f, -4f * density, 14f * density, virtual = true)
    }
}

private fun Rect.isPunchHole() = width() < height() * 2
