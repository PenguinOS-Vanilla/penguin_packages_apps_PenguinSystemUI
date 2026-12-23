/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import kotlin.math.abs

class LensSpring(value: Float, private val stiffness: Float = 170f, private val damping: Float = 22f) {
    var value = value
        private set

    var target = value
    private var velocity = 0f

    val settled: Boolean
        get() = abs(target - value) < 0.3f && abs(velocity) < 4f

    fun snapTo(to: Float) {
        value = to
        target = to
        velocity = 0f
    }

    fun step(seconds: Float) {
        velocity += (-stiffness * (value - target) - damping * velocity) * seconds
        value += velocity * seconds
    }
}
