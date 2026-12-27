/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.scene.ui.composable.transitions

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.Edge
import com.android.compose.animation.scene.ElementKey
import com.android.compose.animation.scene.TransitionBuilder
import com.android.systemui.notifications.ui.composable.Notifications
import com.android.systemui.notifications.ui.composable.NotificationsShade
import com.android.systemui.penguin.PANEL_SWITCH_FADE_IN_START
import com.android.systemui.penguin.PANEL_SWITCH_FADE_OUT_END
import com.android.systemui.penguin.LunarisSettleSpec
import com.android.systemui.qs.ui.composable.QuickSettingsShade
import kotlin.math.PI

fun cosSpring(response: Double, durationScale: Double): SpringSpec<Float> =
    spring(
        dampingRatio = 1f,
        stiffness = ((2 * PI / (response * durationScale)).let { it * it }).toFloat(),
        visibilityThreshold = Spring.DefaultDisplacementThreshold,
    )

fun TransitionBuilder.cosNotificationsToQuickSettingsSwitch(headersInPanels: Boolean) {
    // A release settles in 180-420 ms with the finger's speed carried into the curve.
    spec = LunarisSettleSpec()
    releaseSpec = spec
    // The panels themselves stay: their content slides inside them (OverlayShade's
    // Panel), over a background that only fades, like Lunaris' shared shade background.
    keepStackInPlace()
    // A header inside its panel already slides with the panel's content.
    if (!headersInPanels) {
        translate(NotificationsShade.Elements.StatusBar, Edge.Start)
        translate(QuickSettingsShade.Elements.StatusBar, Edge.End)
    }
}

private fun TransitionBuilder.keepStackInPlace() {
    sharedElement(Notifications.Elements.StackPlaceholder, enabled = false)
}

/** Side-by-side panels fade instead of sliding into each other's place. */
fun TransitionBuilder.cosPanelSwitchFade(
    fromPanel: ElementKey,
    fromStatusBar: ElementKey,
    toPanel: ElementKey,
    toStatusBar: ElementKey,
) {
    spec = cosSpring(PANEL_SWITCH_RESPONSE, durationScale = 1.0)
    releaseSpec = spec
    keepStackInPlace()
    translate(fromPanel, y = PanelSwitchDrop)
    fractionRange(end = PANEL_SWITCH_FADE_OUT_END) { fade(fromPanel) }
    fractionRange(start = PANEL_SWITCH_FADE_IN_START) { fade(toPanel) }
    fade(fromStatusBar)
    fade(toStatusBar)
}

private const val PANEL_SWITCH_RESPONSE = 0.3
private val PanelSwitchDrop = 56.dp
