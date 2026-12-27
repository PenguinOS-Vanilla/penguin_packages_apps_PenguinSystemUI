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

package com.android.systemui.keyguard.ui.composable.media

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import kotlin.math.roundToInt

@Composable
internal fun WallpaperBlur(
    alpha: () -> Float,
    corner: Dp,
    modifier: Modifier = Modifier,
    radius: Dp = 40.dp,
    keepScrim: Boolean = false,
) {
    val density = LocalDensity.current
    val cornerPx = with(density) { corner.toPx() }
    val radiusPx = with(density) { radius.roundToPx() }
    val host = remember { arrayOfNulls<BlurHost>(1) }
    val latestAlpha by rememberUpdatedState(alpha)
    AndroidView(
        factory = { context -> BlurHost(context) { latestAlpha() }.also { host[0] = it } },
        update = { it.configure(cornerPx, radiusPx, keepScrim) },
        modifier = modifier,
    )
    // The alpha is applied before every frame; this only asks for a frame when nothing else does.
    LaunchedEffect(Unit) { snapshotFlow { latestAlpha() }.collect { host[0]?.invalidate() } }
}

private class BlurHost(context: Context, private val alpha: () -> Float) :
    View(context), ViewTreeObserver.OnPreDrawListener {
    private var blur: BackgroundBlurDrawable? = null
    private var cornerPx = 0f
    private var radiusPx = 0
    private var keepScrim = false

    fun configure(corner: Float, radius: Int, keepScrim: Boolean) {
        cornerPx = corner
        radiusPx = radius
        this.keepScrim = keepScrim
        blur?.setCornerRadius(corner)
        blur?.setBlurRadius(radius)
        blur?.let(::applyBlend)
    }

    /** The drawable paints with SRC, which would cut the lock screen scrim out of the card. */
    private fun applyBlend(blur: BackgroundBlurDrawable) {
        blur.setXfermode(if (keepScrim) null else PorterDuffXfermode(PorterDuff.Mode.SRC))
    }

    /** Read the card's alpha on the frame being drawn. */
    override fun onPreDraw(): Boolean {
        applyAlpha()
        return true
    }

    private fun applyAlpha() {
        val blur = blur ?: return
        val value = (255 * alpha().coerceIn(0f, 1f)).roundToInt()
        if (blur.alpha != value) blur.alpha = value
        // Laid out while transparent, the drawable has an empty outline until its bounds are set
        // again.
        if (value > 0) blur.setBounds(0, 0, width, height)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val root = viewRootImpl ?: return
        blur =
            root.createBackgroundBlurDrawable().apply {
                setCornerRadius(cornerPx)
                setBlurRadius(radiusPx)
                applyBlend(this)
            }
        applyAlpha()
        background = blur
        viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(this)
        background = null
        blur = null
        super.onDetachedFromWindow()
    }
}
