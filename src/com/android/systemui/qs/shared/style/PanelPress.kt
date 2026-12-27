/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.shared.style

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

/** The press of the Penguin panel's controls; the other panel styles use [otherwise]. */
@Composable
internal fun Modifier.panelPress(
    shape: Shape,
    otherwise: @Composable Modifier.() -> Modifier = { this },
): Modifier =
    if (LocalQsPanelStyle.current == QsPanelStyle.Penguin) glassControlPress(shape) else otherwise()
